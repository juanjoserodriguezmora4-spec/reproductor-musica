package com.bismopower.app.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger

/**
 * Guarda los últimos segundos del audio que va a sonar (en mono) para el visualizador.
 *
 * No usa el micrófono ni pide permisos: el audio se copia dentro de la cadena de ExoPlayer,
 * justo después del ecualizador (así el visualizador también muestra lo que cambiaste).
 * El audio sale por el parlante un poco después de procesarse (lo que tarda el búfer de
 * Android); quien lee compensa esa espera con [LATENCY_MS].
 *
 * Sin candados (`@Synchronized`) entre el hilo de audio en tiempo real y el dibujo a 60 fps:
 * un único escritor avanza [written] al final de cada bloque. Además, solo mezcla muestras
 * mientras el visualizador está visible con la pantalla encendida ([isObserved]).
 */
class AudioAnalyzer {
    private val ring = FloatArray(RING_SIZE)
    private val observers = AtomicInteger(0)

    /** Cuántas muestras se han escrito en total (no se reinicia; la posición en el anillo es esto & RING_MASK). */
    @Volatile var written = 0L
        private set

    /** Desde qué muestra es válido el anillo (al encender el visualizador se descartan restos viejos). */
    @Volatile private var validFrom = 0L

    @Volatile var sampleRate = 44_100
        private set

    /** true mientras hay un visualizador activo en pantalla. */
    val isObserved: Boolean
        get() = observers.get() > 0

    fun acquire() {
        if (observers.getAndIncrement() == 0) {
            validFrom = written
        }
    }

    fun release() {
        observers.updateAndGet { if (it > 0) it - 1 else 0 }
    }

    fun push(
        mono: FloatArray,
        count: Int,
        rate: Int,
    ) {
        sampleRate = rate
        var w = written
        for (i in 0 until count) {
            ring[(w and RING_MASK).toInt()] = mono[i]
            w++
        }
        written = w
    }

    /** Copia en [out] las muestras que terminan en la posición [end] (las más viejas primero). */
    fun copy(
        end: Long,
        out: FloatArray,
    ) {
        val w = written
        val oldest = maxOf(w - RING_SIZE + 1, validFrom, 0L)
        for (i in out.indices) {
            val pos = end - out.size + i
            out[i] = if (pos < oldest || pos >= w) 0f else ring[(pos and RING_MASK).toInt()]
        }
    }

    companion object {
        /**
         * 131 072 muestras (~683 ms a 192 kHz): alcanza para los 280 ms de latencia de salida
         * más las 16 384 muestras de la FFT de graves y notas sin truncar la ventana en Hi-Res.
         */
        const val RING_SIZE = 1 shl 17
        private const val RING_MASK = (RING_SIZE - 1).toLong()

        /** Lo que tarda el audio en salir por el parlante después de procesarse (búfer de ~250 ms + equipo). */
        const val LATENCY_MS = 280L
    }
}

/**
 * Procesador que deja pasar el audio sin cambiarlo y de paso le entrega una copia en mono
 * a [AudioAnalyzer] mientras el visualizador está visible. Acepta PCM de 16 bits y float.
 */
@UnstableApi
class AnalyzerTap(
    private val analyzer: AudioAnalyzer,
) : BaseAudioProcessor() {
    private var mono = FloatArray(4096)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        if (analyzer.isObserved) {
            val format = inputAudioFormat
            val channels = format.channelCount.coerceAtLeast(1)
            val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
            val bytesPerFrame = channels * (if (isFloat) 4 else 2)
            val frames = size / bytesPerFrame
            if (mono.size < frames) mono = FloatArray(frames)

            // Mezcla los canales en uno leyendo sin mover el búfer de entrada.
            val start = inputBuffer.position()
            val invCh = 1f / channels
            for (f in 0 until frames) {
                var sum = 0f
                val base = start + f * bytesPerFrame
                for (ch in 0 until channels) {
                    sum +=
                        if (isFloat) {
                            inputBuffer.getFloat(base + ch * 4)
                        } else {
                            inputBuffer.getShort(base + ch * 2) * (1f / 32768f)
                        }
                }
                mono[f] = sum * invCh
            }
            analyzer.push(mono, frames, format.sampleRate)
        }

        val out = replaceOutputBuffer(size)
        out.put(inputBuffer)
        out.flip()
    }
}
