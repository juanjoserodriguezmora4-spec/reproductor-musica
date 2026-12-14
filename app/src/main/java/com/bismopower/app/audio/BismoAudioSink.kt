package com.bismopower.app.audio

import android.content.Context
import android.media.AudioDeviceInfo
import androidx.annotation.RequiresApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ToFloatPcmAudioProcessor
import androidx.media3.exoplayer.audio.TrimmingAudioProcessor
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer

/**
 * La salida de audio de la app. Tiene dos caminos y elige uno cada vez que la reproducción
 * arranca de cero (al abrir, al saltar o al cambiar "Alta precisión", que reinicia la canción):
 *
 * - **Clásico** ("Alta precisión" apagada): el `DefaultAudioSink` de ExoPlayer con nuestra cadena
 *   de efectos dentro, igual que siempre. ExoPlayer pasa a 16 bits todo lo que llega con más
 *   resolución ANTES de los efectos, y la cadena termina en 16 bits con dither.
 * - **Alta precisión**: el decodificador entrega float de 32 bits (o 24/32 bits enteros), [front]
 *   hace todo el trabajo en float (recorte de silencios del códec → a float → volumen parejo y
 *   preamp → ecualizador → Sonido 3D → limitador → copia para el visualizador) y le pasa float
 *   a un `DefaultAudioSink` con salida float y sin efectos propios. Nada se recorta a 16 bits.
 *
 * Por qué así: el `DefaultAudioSink` de Media3 1.11 se salta la cadena de efectos cuando la salida
 * float está encendida y llega audio de más de 16 bits; y cuando está apagada, lo baja a 16 bits
 * antes de los efectos. No hay forma de configurarlo para tener las dos cosas, por eso los efectos
 * van aquí, delante.
 *
 * El tramo de cada canción se procesa entero: cuando ExoPlayer anuncia la siguiente canción
 * (`configure` a mitad de la reproducción, sin cortes), [front] primero termina la anterior
 * (incluida la cola del limitador) y solo entonces se reconfigura. Igual que hace `DefaultAudioSink`.
 */
@UnstableApi
class BismoAudioSink(
    context: Context,
    private val effects: AudioEffects,
    private val analyze: Boolean,
) : AudioSink {
    // Cada salida crea sus AudioTrack con un [SpyOutputProvider]: no cambia nada, solo deja que
    // [RoutedOutput] lea lo que de verdad abrió Android (salida, frecuencia y formato).
    private val classic: AudioSink =
        DefaultAudioSink
            .Builder(context)
            .setEnableFloatOutput(false)
            .setAudioProcessorChain(effects.newChain(analyze))
            .setAudioOutputProvider(SpyOutputProvider(context, analyze))
            .build()

    private val direct: AudioSink =
        DefaultAudioSink
            .Builder(context)
            .setEnableFloatOutput(true)
            .setAudioProcessorChain(EffectChain(emptyArray()))
            .setAudioOutputProvider(SpyOutputProvider(context, analyze))
            .build()

    /**
     * Bit perfect (Android 14+ con DAC USB que lo ofrezca): sin efectos de ningún tipo y en 16 bits
     * enteros, para que el AudioTrack tenga exactamente el formato que el DAC acepta en ese modo.
     * Con audio de 16 bits no se cambia ni una muestra (solo se recorta el relleno del códec).
     */
    private val pure: AudioSink =
        DefaultAudioSink
            .Builder(context)
            .setEnableFloatOutput(false)
            .setAudioProcessorChain(EffectChain(emptyArray()))
            .setAudioOutputProvider(SpyOutputProvider(context, analyze))
            .build()

    private val trimming = TrimmingAudioProcessor()
    private val front =
        AudioProcessingPipeline(
            ImmutableList.copyOf(listOf<AudioProcessor>(trimming, ToFloatPcmAudioProcessor()) + effects.newChain(analyze).audioProcessors),
        )

    /** Pide al sistema (Android 14+) que el DAC USB trabaje a la frecuencia de la canción. Solo el reproductor principal. */
    private val mixer: UsbMixer? = if (analyze) UsbMixer(context.applicationContext) else null

    private var active: AudioSink = classic

    // true = el audio pasa por [front] y luego por [direct].
    private var processing = false

    // Nada escrito desde el último flush/reset: se puede cambiar de camino sin cortar nada.
    private var fresh = true
    private var config: AudioSink.AudioSinkConfig? = null
    private var pendingConfig: AudioSink.AudioSinkConfig? = null

    // Lo que sale de [front] con la configuración pendiente (ya pedida a [front], todavía sin activar).
    private var pendingOutFormat = AudioProcessor.AudioFormat.NOT_SET

    // Salida de [front] que [direct] todavía no aceptó entera (hay que volver a pasarle el MISMO buffer).
    private var pendingOut: ByteBuffer? = null
    private var endQueued = false
    private var lastTimeUs = 0L

    private fun wanted(): AudioSink =
        when {
            bitPerfectWanted() -> pure
            effects.settings.hiRes -> direct
            else -> classic
        }

    // Solo el reproductor principal, con el interruptor encendido y un DAC que lo ofrezca (Android 14+).
    private fun bitPerfectWanted(): Boolean = analyze && effects.settings.bitPerfect && mixer?.bitPerfectAvailable() == true

    // El camino con el que se van a configurar los próximos datos.
    private fun target(): AudioSink = if (fresh) wanted() else active

    // ---------------------------------------------------------------- formato y configuración

    override fun supportsFormat(format: Format): Boolean = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int {
        val sink = target()
        if (sink !== direct || !Util.isEncodingLinearPcm(format.pcmEncoding)) return sink.getFormatSupport(format)
        // [front] convierte cualquier PCM a float; lo que importa es si la salida float sirve.
        // Al responder "directo" para float, ExoPlayer le pide al decodificador que entregue float.
        if (format.pcmEncoding == C.ENCODING_PCM_FLOAT) return direct.getFormatSupport(format)
        val asFloat = format.buildUpon().setPcmEncoding(C.ENCODING_PCM_FLOAT).build()
        return if (direct.getFormatSupport(asFloat) == AudioSink.SINK_FORMAT_UNSUPPORTED) {
            AudioSink.SINK_FORMAT_UNSUPPORTED
        } else {
            AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
        }
    }

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport = target().getFormatOffloadSupport(format)

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        if (fresh && active !== wanted()) {
            active.reset()
            active = wanted()
        }
        val format = audioSinkConfig.format
        val pcm = MimeTypes.AUDIO_RAW == format.sampleMimeType && Util.isEncodingLinearPcm(format.pcmEncoding)
        if (active !== direct || !pcm) {
            if (processing) dropFront()
            processing = false
            pendingConfig = null
            if (active === pure && pcm) {
                // Bit perfect de verdad solo si el audio ya viene en 16 bits (MP3, AAC, Opus, FLAC
                // de CD): así el AudioTrack y el DAC trabajan con las mismas muestras del archivo.
                // Un archivo de más de 16 bits (FLAC de 24) aquí llega recortado a 16: no se llama bit perfect.
                val sourceBits = trackIdOf(audioSinkConfig)?.let { runCatching { effects.sourceBitsOf(it) }.getOrDefault(0) } ?: 0
                val exact = format.pcmEncoding == C.ENCODING_PCM_16BIT && sourceBits <= 16
                val bp = if (exact) mixer?.preferBitPerfect(format.sampleRate, C.ENCODING_PCM_16BIT) else null
                val normal = if (bp == null) mixer?.prefer(format.sampleRate) else null
                active.configure(audioSinkConfig)
                report(
                    format,
                    C.ENCODING_PCM_16BIT,
                    format.sampleRate,
                    false,
                    bp ?: normal,
                    bitPerfect = bp != null,
                    pure = true,
                    sourceBits = sourceBits,
                )
                return
            }
            if (active === classic) mixer?.clear()
            active.configure(audioSinkConfig)
            if (pcm) report(format, if (effects.settings.hiRes) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT, format.sampleRate, false, null)
            return
        }
        prepare(audioSinkConfig)
        if (processing && !fresh) {
            // La canción anterior todavía está sonando: el tramo nuevo empieza cuando [front]
            // la termine (así su cola y el relleno final del códec se tratan con SU configuración).
            pendingConfig = audioSinkConfig
            return
        }
        processing = true
        pendingOut = null
        activate(audioSinkConfig)
    }

    /**
     * Le pide a [front] el formato nuevo. Todavía no lo usa: los procesadores siguen con el tramo
     * actual hasta [activate] (igual que hace `DefaultAudioSink`).
     */
    private fun prepare(cfg: AudioSink.AudioSinkConfig) {
        val format = cfg.format
        // El relleno del códec (MP3/AAC) se quita aquí, antes de los efectos, y no en [direct].
        trimming.setTrimFrameCount(format.encoderDelay, format.encoderPadding)
        pendingOutFormat =
            try {
                front.configure(AudioProcessor.AudioFormat(format))
            } catch (e: AudioProcessor.UnhandledAudioFormatException) {
                throw AudioSink.ConfigurationException(e, format)
            }
    }

    /** Empieza el tramo nuevo en [front] y configura [direct] con lo que va a salir de él. */
    private fun activate(cfg: AudioSink.AudioSinkConfig) {
        val format = cfg.format
        val out = pendingOutFormat
        front.flush(metadataOf(cfg))
        endQueued = false
        config = cfg
        val inner =
            format
                .buildUpon()
                .setPcmEncoding(out.encoding)
                .setSampleRate(out.sampleRate)
                .setChannelCount(out.channelCount)
                .setEncoderDelay(0)
                .setEncoderPadding(0)
                .build()
        val mixerRate = mixer?.prefer(out.sampleRate)
        direct.configure(
            AudioSink.AudioSinkConfig
                .Builder(inner)
                .setOutputChannelMapping(cfg.outputChannelMapping)
                .setTimeline(cfg.timeline)
                .setMediaPeriodId(cfg.mediaPeriodId)
                .build(),
        )
        report(format, out.encoding, out.sampleRate, true, mixerRate)
    }

    private fun metadataOf(cfg: AudioSink.AudioSinkConfig): AudioProcessor.StreamMetadata =
        AudioProcessor.StreamMetadata
            .Builder()
            .setTimeline(cfg.timeline)
            .setPeriodUid(cfg.mediaPeriodId?.periodUid)
            .build()

    private fun report(
        format: Format,
        outEncoding: Int,
        sampleRate: Int,
        hiResPath: Boolean,
        mixerRate: Int?,
        bitPerfect: Boolean = false,
        pure: Boolean = false,
        sourceBits: Int = 0,
    ) {
        if (!analyze) return
        effects.output.value =
            OutputInfo(
                sampleRate = sampleRate,
                channels = format.channelCount,
                decodedEncoding = format.pcmEncoding,
                outEncoding = outEncoding,
                hiResPath = hiResPath,
                mixerRate = mixerRate,
                bitPerfect = bitPerfect,
                pure = pure,
                sourceBits = sourceBits,
            )
    }

    /** El id de la canción (el `mediaId`) del tramo que se configura, o null si ExoPlayer no lo dice. */
    private fun trackIdOf(cfg: AudioSink.AudioSinkConfig): Long? =
        runCatching {
            val uid = cfg.mediaPeriodId?.periodUid ?: return@runCatching null
            val timeline = cfg.timeline
            if (timeline.isEmpty) return@runCatching null
            val index = timeline.getIndexOfPeriod(uid)
            if (index == C.INDEX_UNSET) return@runCatching null
            val window = timeline.getPeriod(index, Timeline.Period()).windowIndex
            timeline.getWindow(window, Timeline.Window()).mediaItem.mediaId.toLongOrNull()
        }.getOrNull() ?: effects.currentTrackId

    // ---------------------------------------------------------------- datos

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        fresh = false
        if (!processing) return active.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)

        pendingConfig?.let { next ->
            if (!finishFront()) return false
            pendingConfig = null
            activate(next)
        }
        if (!sendPending()) return false
        if (!buffer.hasRemaining()) return true
        lastTimeUs = presentationTimeUs
        if (!front.isOperational) return direct.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        front.queueInput(buffer)
        // Lo que [direct] no alcance a tomar queda en [pendingOut] para la próxima vez.
        sendPending()
        return !buffer.hasRemaining()
    }

    /**
     * Le pasa a [direct] todo lo que [front] tiene listo. Devuelve false si [direct] está lleno.
     * El tiempo que se informa es el del último buffer que entró: el retraso del limitador
     * (1 ms) queda muy por debajo de los 200 ms a partir de los que ExoPlayer corrige la hora.
     */
    private fun sendPending(): Boolean {
        while (true) {
            val out = pendingOut ?: front.getOutput().takeIf { it.hasRemaining() } ?: return true
            pendingOut = out
            direct.handleBuffer(out, lastTimeUs, 1)
            if (out.hasRemaining()) return false
            pendingOut = null
        }
    }

    /** Termina el tramo actual: saca lo que quedó dentro de [front] (la cola del limitador). */
    private fun finishFront(): Boolean {
        if (!front.isOperational) return sendPending()
        if (!sendPending()) return false
        if (!endQueued) {
            front.queueEndOfStream()
            endQueued = true
        }
        if (!sendPending()) return false
        return front.isEnded
    }

    private fun dropFront() {
        pendingOut = null
        endQueued = false
        config?.let { front.flush(metadataOf(it)) }
    }

    override fun playToEndOfStream() {
        if (processing && !finishFront()) return
        active.playToEndOfStream()
    }

    override fun isEnded(): Boolean {
        if (processing && front.isOperational && (!front.isEnded || pendingOut != null)) return false
        return active.isEnded()
    }

    override fun hasPendingData(): Boolean = active.hasPendingData() || pendingOut?.hasRemaining() == true

    override fun flush() {
        pendingOut = null
        endQueued = false
        active.flush()
        if (processing) {
            val next = pendingConfig
            pendingConfig = null
            if (next != null) activate(next) else config?.let { front.flush(metadataOf(it)) }
        }
        fresh = true
    }

    override fun reset() {
        classic.reset()
        direct.reset()
        pure.reset()
        front.reset()
        processing = false
        config = null
        pendingConfig = null
        pendingOutFormat = AudioProcessor.AudioFormat.NOT_SET
        pendingOut = null
        endQueued = false
        fresh = true
    }

    override fun release() {
        classic.release()
        direct.release()
        pure.release()
        mixer?.clear()
    }

    // ---------------------------------------------------------------- lo demás va al camino activo

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = active.getCurrentPositionUs(sourceEnded)

    override fun play() = active.play()

    override fun pause() = active.pause()

    override fun handleDiscontinuity() = active.handleDiscontinuity()

    override fun getPlaybackParameters(): PlaybackParameters = active.playbackParameters

    override fun getSkipSilenceEnabled(): Boolean = active.skipSilenceEnabled

    override fun getAudioAttributes(): AudioAttributes? = active.audioAttributes

    override fun getAudioCapabilities(): AudioCapabilities? = active.audioCapabilities

    override fun getAudioTrackBufferSizeUs(): Long = active.audioTrackBufferSizeUs

    // ---------------------------------------------------------------- y los ajustes, a los dos

    // A las tres salidas (el nombre viene de cuando eran dos).
    private inline fun both(block: (AudioSink) -> Unit) {
        block(classic)
        block(direct)
        block(pure)
    }

    override fun setListener(listener: AudioSink.Listener) = both { it.setListener(listener) }

    override fun setPlayerId(playerId: PlayerId?) = both { it.setPlayerId(playerId) }

    override fun setClock(clock: Clock) = both { it.setClock(clock) }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) = both { it.playbackParameters = playbackParameters }

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) = both { it.skipSilenceEnabled = skipSilenceEnabled }

    override fun setAudioAttributes(audioAttributes: AudioAttributes) = both { it.setAudioAttributes(audioAttributes) }

    override fun setAudioSessionId(audioSessionId: Int) = both { it.setAudioSessionId(audioSessionId) }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) = both { it.setAuxEffectInfo(auxEffectInfo) }

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) = both { it.setPreferredDevice(audioDeviceInfo) }

    override fun setVirtualDeviceId(virtualDeviceId: Int) = both { it.setVirtualDeviceId(virtualDeviceId) }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) = both { it.setOutputStreamOffsetUs(outputStreamOffsetUs) }

    override fun enableTunnelingV21() = both { it.enableTunnelingV21() }

    override fun disableTunneling() = both { it.disableTunneling() }

    @RequiresApi(29)
    override fun setOffloadMode(offloadMode: Int) = both { it.setOffloadMode(offloadMode) }

    @RequiresApi(29)
    override fun setOffloadDelayPadding(
        delayInFrames: Int,
        paddingInFrames: Int,
    ) = both { it.setOffloadDelayPadding(delayInFrames, paddingInFrames) }

    override fun setAudioOutputProvider(audioOutputProvider: AudioOutputProvider) = both { it.setAudioOutputProvider(audioOutputProvider) }

    override fun setVolume(volume: Float) = both { it.setVolume(volume) }
}

/**
 * Lo que la app le está mandando a Android ahora (para el aviso de la tarjeta "Calidad").
 * Las codificaciones son las de `C.ENCODING_PCM_*`.
 */
data class OutputInfo(
    val sampleRate: Int,
    val channels: Int,
    /** Cómo entregó el audio el decodificador (16 bits, 24 bits, float…). */
    val decodedEncoding: Int,
    /** Cómo sale hacia Android. */
    val outEncoding: Int,
    /** true = camino de alta precisión: nada se recortó a 16 bits por el camino. */
    val hiResPath: Boolean,
    /** Android 14+ con DAC USB: frecuencia a la que el sistema dejó el DAC (null = no se pudo pedir). */
    val mixerRate: Int?,
    /** true = bit perfect activo con esta canción (Android 14+): el DAC recibe las muestras tal cual. */
    val bitPerfect: Boolean = false,
    /** true = camino sin efectos (el interruptor de bit perfect está encendido). */
    val pure: Boolean = false,
    /** Bits del archivo según la biblioteca (0 = no se sabe o con pérdida). */
    val sourceBits: Int = 0,
)
