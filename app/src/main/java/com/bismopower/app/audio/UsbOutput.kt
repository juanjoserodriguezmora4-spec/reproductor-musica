package com.bismopower.app.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Un DAC USB conectado (por ejemplo un adaptador USB-C con salida de audífonos). */
data class UsbDac(
    val name: String,
    /** Frecuencias que dice aceptar, de menor a mayor (vacía = el sistema no lo dice). */
    val rates: List<Int>,
    /** La mayor resolución que dice aceptar: 16, 24 o 32 bits (0 = el sistema no lo dice). */
    val bits: Int,
    val float: Boolean,
)

/** El primer DAC USB entre las salidas de audio, o null. */
fun usbOutput(am: AudioManager): AudioDeviceInfo? =
    am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
        it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
    }

private fun AudioDeviceInfo.toDac(): UsbDac {
    val enc = encodings
    var bits = 0
    for (e in enc) {
        val b =
            when (e) {
                AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                AudioFormat.ENCODING_PCM_16BIT -> 16
                else -> 0
            }
        if (b > bits) bits = b
    }
    return UsbDac(
        name = productName?.toString()?.trim().orEmpty().ifEmpty { "DAC USB" },
        rates = sampleRates.filter { it > 0 }.distinct().sorted(),
        bits = bits,
        float = AudioFormat.ENCODING_PCM_FLOAT in enc,
    )
}

/**
 * Avisa cuando se conecta o se desconecta un DAC USB (para la tarjeta "Calidad").
 * Usa `AudioDeviceCallback`, que Android llama al conectar o quitar cualquier salida.
 */
class OutputMonitor(
    context: Context,
) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val _dac = MutableStateFlow<UsbDac?>(null)
    val dac: StateFlow<UsbDac?> = _dac

    private val _route = MutableStateFlow("")
    /** Por dónde suena la música ahora, en palabras ("Audífonos con cable", "Bluetooth: …"). */
    val route: StateFlow<String> = _route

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
    }

    private fun refresh() {
        _dac.value = am?.let { runCatching { usbOutput(it)?.toDac() }.getOrNull() }
        _route.value = am?.let { runCatching { routeOf(it) }.getOrNull() } ?: ""
    }

    /**
     * La salida que Android usa para la música, en el mismo orden en que la elige: Bluetooth,
     * USB, audífonos con cable y, si no hay nada conectado, el altavoz.
     */
    private fun routeOf(am: AudioManager): String {
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        fun find(vararg types: Int) = outs.firstOrNull { it.type in types }
        find(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)?.let { d ->
            val name = d.productName?.toString()?.trim().orEmpty()
            return if (name.isEmpty()) "Bluetooth" else "Bluetooth: $name"
        }
        find(AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE)?.let { return it.toDac().name }
        find(AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET)?.let { return "Audífonos con cable" }
        return "Altavoz del teléfono"
    }
}

/**
 * Solo hace algo en Android 14 en adelante: le pide al sistema que abra el DAC USB a la frecuencia de la canción
 * (`setPreferredMixerAttributes`), así no se convierte, por ejemplo, de 96 kHz a 48 kHz antes de
 * llegar al DAC. Usa el modo normal (no "bit-perfect"): el volumen y los demás sonidos siguen
 * funcionando. En Android 13 o menos no existe forma de pedirlo: el sistema decide.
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

    /** Devuelve la frecuencia que quedó pedida, o null si no hay DAC USB o no la acepta. */
    fun prefer(sampleRate: Int): Int? {
        if (Build.VERSION.SDK_INT < 34) return null
        return runCatching {
            val m = am ?: return@runCatching null
            val dac = usbOutput(m)
            if (dac == null) {
                clear()
                return@runCatching null
            }
            if (dac.id == device?.id && sampleRate == rate) return@runCatching rate
            val pick =
                m.getSupportedMixerAttributes(dac)
                    .filter {
                        it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT &&
                            it.format.sampleRate == sampleRate &&
                            it.format.channelCount == 2
                    }.maxByOrNull { rank(it.format.encoding) }
            if (pick == null) {
                clear()
                return@runCatching null
            }
            if (m.setPreferredMixerAttributes(attributes, dac, pick)) {
                device = dac
                rate = sampleRate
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
