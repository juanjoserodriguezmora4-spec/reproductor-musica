package com.bismopower.app.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioRouting
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutput
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/** Un DAC USB conectado (por ejemplo un adaptador USB-C con salida de audífonos). */
data class UsbDac(
    val id: Int,
    val name: String,
    /** USB_HEADSET o USB_DEVICE (de `AudioDeviceInfo`). */
    val type: Int,
    /** Frecuencias que dice aceptar, de menor a mayor. Vacía = Android dice "cualquiera". */
    val rates: List<Int>,
    /** Formatos que dice aceptar (`AudioFormat.ENCODING_*`). Vacía = Android no lo dice. */
    val encodings: List<Int>,
    /** Canales que dice aceptar. Vacía = cualquiera. */
    val channels: List<Int>,
    /** La mayor resolución que dice aceptar: 16, 24 o 32 bits (0 = el sistema no lo dice). */
    val bits: Int,
    val float: Boolean,
    /** Android 14+: modos "bit perfect" que ofrece (frecuencia + formato). Vacía = ninguno o Android < 14. */
    val bitPerfect: List<MixerMode>,
)

/** Un modo del mezclador de Android para un DAC (Android 14+). */
data class MixerMode(
    val sampleRate: Int,
    val encoding: Int,
    val channels: Int,
)

/** El primer DAC USB entre las salidas de audio, o null. */
fun usbOutput(am: AudioManager): AudioDeviceInfo? =
    am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.isUsb() }

fun AudioDeviceInfo.isUsb() = type == AudioDeviceInfo.TYPE_USB_HEADSET || type == AudioDeviceInfo.TYPE_USB_DEVICE

/** Nombre que da el sistema, o "DAC USB" si no trae. */
fun AudioDeviceInfo.dacName(): String = productName?.toString()?.trim().orEmpty().ifEmpty { "DAC USB" }

private fun AudioDeviceInfo.toDac(am: AudioManager): UsbDac {
    val enc = encodings.toList().distinct()
    var bits = 0
    for (e in enc) bits = maxOf(bits, bitsOf(e))
    return UsbDac(
        id = id,
        name = dacName(),
        type = type,
        rates = sampleRates.filter { it > 0 }.distinct().sorted(),
        encodings = enc,
        channels = channelCounts.filter { it > 0 }.distinct().sorted(),
        bits = bits,
        float = AudioFormat.ENCODING_PCM_FLOAT in enc,
        bitPerfect = bitPerfectModes(am, this),
    )
}

fun bitsOf(encoding: Int): Int =
    when (encoding) {
        AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_8BIT -> 8
        else -> 0
    }

/** Android 14+: los modos bit perfect que ofrece el DAC (`getSupportedMixerAttributes`). */
fun bitPerfectModes(
    am: AudioManager,
    device: AudioDeviceInfo,
): List<MixerMode> {
    if (Build.VERSION.SDK_INT < 34) return emptyList()
    return runCatching {
        am
            .getSupportedMixerAttributes(device)
            .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            .map { MixerMode(it.format.sampleRate, it.format.encoding, it.format.channelCount) }
            .distinct()
            .sortedWith(compareBy({ it.sampleRate }, { bitsOf(it.encoding) }))
    }.getOrDefault(emptyList())
}

// ---------------------------------------------------------------- salida real (lo que dice Android)

/**
 * Lo que Android dice del AudioTrack del reproductor principal: a qué salida está enrutado
 * (`getRoutedDevice`) y con qué se abrió (`getSampleRate`, `getAudioFormat`). Es lo "seguro":
 * no dice a qué frecuencia trabaja el DAC por dentro (eso en Android 12 no se puede saber).
 */
data class RoutedTrack(
    /** null = todavía no se sabe (el AudioTrack aún no empezó a sonar). */
    val device: AudioDeviceInfo?,
    val sampleRate: Int,
    /** `AudioFormat.ENCODING_*`. */
    val encoding: Int,
    val channels: Int,
    /** Tamaño del búfer del AudioTrack en cuadros (solo lectura; 0 si no disponible). */
    val bufferFrames: Int = 0,
)

object RoutedOutput {
    private val _state = MutableStateFlow<RoutedTrack?>(null)
    val state: StateFlow<RoutedTrack?> = _state

    private var current: WeakReference<AudioTrack>? = null
    private val main = Handler(Looper.getMainLooper())

    /** Lo llama [SpyOutputProvider] cada vez que ExoPlayer crea un AudioTrack para el reproductor principal. */
    fun watch(track: AudioTrack) {
        current = WeakReference(track)
        read(track)
        runCatching {
            // Con la interfaz explícita: AudioTrack tiene otra versión vieja del mismo método.
            track.addOnRoutingChangedListener(
                AudioRouting.OnRoutingChangedListener { router -> if (current?.get() === track) read(track, router.routedDevice) },
                main,
            )
        }
    }

    private fun read(
        track: AudioTrack,
        device: AudioDeviceInfo? = runCatching { track.routedDevice }.getOrNull(),
    ) {
        runCatching {
            val frames = runCatching { track.bufferSizeInFrames }.getOrDefault(0)
            _state.value = RoutedTrack(device, track.sampleRate, track.audioFormat, track.channelCount, frames)
        }
    }

    /** Vuelve a preguntar a qué salida va (por si cambió sin aviso, por ejemplo al empezar a sonar). */
    fun refresh() {
        current?.get()?.let { read(it) }
    }
}

/**
 * Envuelve al que crea los AudioTrack de ExoPlayer solo para mirarlos (no cambia nada de cómo
 * se crean): así [RoutedOutput] sabe lo que de verdad se abrió.
 */
@OptIn(UnstableApi::class)
class SpyOutputProvider(
    context: Context,
    private val watch: Boolean,
) : ForwardingAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()) {
    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput {
        val out = super.getAudioOutput(config)
        if (watch) (out as? AudioTrackAudioOutput)?.let { RoutedOutput.watch(it.audioTrack) }
        return out
    }
}

// ---------------------------------------------------------------- salidas conectadas

/**
 * Avisa cuando se conecta o se desconecta un DAC USB y por dónde suena la música.
 * Usa `AudioDeviceCallback` (Android lo llama al conectar o quitar cualquier salida) y la salida
 * real del AudioTrack ([RoutedOutput]).
 */
class OutputMonitor(
    context: Context,
    scope: CoroutineScope,
) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val _dac = MutableStateFlow<UsbDac?>(null)
    val dac: StateFlow<UsbDac?> = _dac

    private val _route = MutableStateFlow("")

    /** Por dónde suena la música ahora, en palabras ("Audífonos con cable", "Bluetooth: …", nombre del DAC). */
    val route: StateFlow<String> = _route

    private val _routeFromSystem = MutableStateFlow(false)

    /** true = [route] sale de lo que Android dice del AudioTrack; false = se dedujo por las salidas conectadas. */
    val routeFromSystem: StateFlow<Boolean> = _routeFromSystem

    private val _usbRoute = MutableStateFlow<String?>(null)

    /** El nombre del DAC USB si la música sale por él ahora; null si sale por otro lado. */
    val usbRoute: StateFlow<String?> = _usbRoute

    private val _activeDevice = MutableStateFlow<AudioDeviceInfo?>(null)

    /** Dispositivo de salida activo (enrutado por AudioTrack o deducido de las salidas conectadas). */
    val activeDevice: StateFlow<AudioDeviceInfo?> = _activeDevice

    init {
        if (am != null) {
            am.registerAudioDeviceCallback(
                object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = refresh()

                    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = refresh()
                },
                Handler(Looper.getMainLooper()),
            )
            refresh()
        }
        scope.launch { RoutedOutput.state.collect { refresh() } }
    }

    @Synchronized
    private fun refresh() {
        val m = am ?: return
        _dac.value = runCatching { usbOutput(m)?.toDac(m) }.getOrNull()
        val outs = runCatching { m.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        // La salida que dice Android, si todavía está conectada (si no, el dato es viejo).
        val routed = RoutedOutput.state.value?.device?.takeIf { d -> outs.any { it.id == d.id } }
        val device = routed ?: guess(outs)
        _activeDevice.value = device
        _routeFromSystem.value = routed != null
        _route.value = device?.let(::describe) ?: "Altavoz del teléfono"
        _usbRoute.value = device?.takeIf { it.isUsb() }?.dacName()
    }

    /**
     * Respaldo si Android todavía no dijo nada (nada sonando): la salida que suele elegir, en
     * orden: Bluetooth, USB, audífonos con cable y, si no hay nada conectado, el altavoz.
     */
    private fun guess(outs: List<AudioDeviceInfo>): AudioDeviceInfo? {
        fun find(vararg types: Int) = outs.firstOrNull { it.type in types }
        return find(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
            ?: find(AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE)
            ?: find(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)
            ?: find(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
    }

    /** Nombre de una salida para la pantalla (y para recordar el perfil de ecualizador de cada una). */
    private fun describe(d: AudioDeviceInfo): String =
        when (d.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26 /* TYPE_BLE_HEADSET */, 27 /* TYPE_BLE_SPEAKER */ -> {
                val name = d.productName?.toString()?.trim().orEmpty()
                if (name.isEmpty()) "Bluetooth" else "Bluetooth: $name"
            }
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> d.dacName()
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Audífonos con cable"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Altavoz del teléfono"
            else -> d.productName?.toString()?.trim().orEmpty().ifEmpty { "Otra salida" }
        }
}

// ---------------------------------------------------------------- mezclador (Android 14+)

/**
 * Solo hace algo en Android 14 en adelante (`setPreferredMixerAttributes`):
 * - [prefer]: modo normal a la frecuencia de la canción, así no se convierte (por ejemplo de
 *   96 a 48 kHz) antes del DAC. El volumen y los demás sonidos siguen funcionando.
 * - [preferBitPerfect]: modo "bit perfect": el audio llega al DAC tal cual, sin mezclar.
 * En Android 13 o menos no existe forma de pedirlo: el sistema decide.
 */
class UsbMixer(
    context: Context,
) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val attributes =
        android.media.AudioAttributes
            .Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    private var device: AudioDeviceInfo? = null
    private var rate = 0
    private var behavior = -1
    private var encoding = 0

    /** true si hay un DAC USB que ofrece bit perfect (y Android 14+). */
    fun bitPerfectAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        val m = am ?: return false
        val dac = runCatching { usbOutput(m) }.getOrNull() ?: return false
        return bitPerfectModes(m, dac).isNotEmpty()
    }

    /** Modo normal a [sampleRate]. Devuelve la frecuencia que quedó pedida, o null si no hay DAC USB o no la acepta. */
    fun prefer(sampleRate: Int): Int? =
        if (Build.VERSION.SDK_INT < 34) {
            null
        } else {
            pick(sampleRate, AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT, null)
        }

    /**
     * Bit perfect a [sampleRate] con [pcmEncoding] (el formato con que la app abre el AudioTrack:
     * tiene que coincidir exacto). Devuelve la frecuencia pedida, o null si el DAC no lo ofrece así.
     */
    fun preferBitPerfect(
        sampleRate: Int,
        pcmEncoding: Int,
    ): Int? =
        if (Build.VERSION.SDK_INT < 34) {
            null
        } else {
            pick(sampleRate, AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT, pcmEncoding)
        }

    private fun pick(
        sampleRate: Int,
        wanted: Int,
        pcmEncoding: Int?,
    ): Int? {
        if (Build.VERSION.SDK_INT < 34) return null
        return runCatching {
            val m = am ?: return@runCatching null
            val dac = usbOutput(m)
            if (dac == null) {
                clear()
                return@runCatching null
            }
            if (dac.id == device?.id && sampleRate == rate && wanted == behavior && (pcmEncoding ?: encoding) == encoding) return@runCatching rate
            val pick =
                m
                    .getSupportedMixerAttributes(dac)
                    .filter {
                        it.mixerBehavior == wanted &&
                            it.format.sampleRate == sampleRate &&
                            it.format.channelCount == 2 &&
                            (pcmEncoding == null || it.format.encoding == pcmEncoding)
                    }.maxByOrNull { rank(it.format.encoding) }
            if (pick == null) {
                clear()
                return@runCatching null
            }
            if (m.setPreferredMixerAttributes(attributes, dac, pick)) {
                device = dac
                rate = sampleRate
                behavior = wanted
                encoding = pick.format.encoding
                sampleRate
            } else {
                null
            }
        }.getOrNull()
    }

    fun clear() {
        if (Build.VERSION.SDK_INT < 34) return
        val d = device ?: return
        runCatching { am?.clearPreferredMixerAttributes(attributes, d) }
        device = null
        rate = 0
        behavior = -1
        encoding = 0
    }

    private fun rank(encoding: Int): Int =
        when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            AudioFormat.ENCODING_PCM_32BIT -> 3
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 2
            AudioFormat.ENCODING_PCM_16BIT -> 1
            else -> 0
        }
}
