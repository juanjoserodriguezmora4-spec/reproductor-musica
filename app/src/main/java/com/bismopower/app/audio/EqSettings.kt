package com.bismopower.app.audio

import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/** Una banda del ecualizador: frecuencia central (Hz), ganancia (dB), ancho (Q) y forma. */
data class EqBand(
    val freq: Float,
    val gainDb: Float,
    val q: Float = DEFAULT_Q,
    val type: FilterType = FilterType.PEAK,
)

/** Q de una banda de una octava de ancho: así las 10 bandas cubren todo el espectro sin huecos. */
const val DEFAULT_Q = 1.41f
const val MAX_GAIN_DB = 15f
const val MAX_TONE_DB = 10f
const val MIN_FREQ = 20f
const val MAX_FREQ = 20000f
const val CUSTOM_PRESET = "Personalizado"

/** Todo lo que el usuario ajusta en el ecualizador. Es inmutable: cada cambio crea una copia. */
data class EqSettings(
    val enabled: Boolean = true,
    val preampDb: Float = 0f,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val limiter: Boolean = true,
    val bands: List<EqBand> = defaultBands(),
    val preset: String = "Plano",
    /** Baja el volumen lo justo para que las bandas subidas no se pasen del máximo. */
    val autoPreamp: Boolean = true,
    /** Entrega el audio a Android en 32 bits (float) en vez de recortarlo a 16 bits. */
    val hiRes: Boolean = true,
    /** Volumen parejo: sube o baja cada canción para que todas suenen igual de fuerte. */
    val normalize: Boolean = true,
    /** Sonido 3D: el id de un [SpatialMode] y su intensidad de 0 a 1. */
    val spatial: String = "OFF",
    val spatialAmount: Float = 0.7f,
) {
    /**
     * Cuántos dB sube, como mucho, la curva completa (bandas + graves + agudos). Es el espacio
     * que hay que dejar para que nada se pase del máximo. Nunca es negativo.
     */
    val headroomDb: Float by lazy {
        val fs = 48000.0
        val active =
            filters()
                .filter { abs(it.gainDb) >= 0.05f }
                .map { BiquadCoefs.design(it.type, it.freq.toDouble(), it.gainDb.toDouble(), it.q.toDouble(), fs) }
        var top = 0.0
        if (active.isNotEmpty()) {
            for (i in 0 until HEADROOM_POINTS) {
                val f = MIN_FREQ * (MAX_FREQ / MIN_FREQ).toDouble().pow(i / (HEADROOM_POINTS - 1.0))
                val db = active.sumOf { it.magnitudeDb(f, fs) }
                if (db > top) top = db
            }
        }
        top.toFloat()
    }

    /** El preamplificador que de verdad se aplica: el de la perilla menos el espacio automático. */
    val effectivePreampDb: Float
        get() = preampDb - (if (autoPreamp) headroomDb else 0f)

    /** Los filtros que se aplican al audio: las 10 bandas más las perillas de graves y agudos. */
    fun filters(): List<EqBand> =
        bands +
            listOf(
                EqBand(BASS_FREQ, bassDb, 0.7f, FilterType.LOW_SHELF),
                EqBand(TREBLE_FREQ, trebleDb, 0.7f, FilterType.HIGH_SHELF),
            )

    /** Texto de una línea para guardarlo en DataStore. */
    fun encode(): String =
        buildString {
            append("v1|")
            append(if (enabled) 1 else 0).append('|')
            append(fmt(preampDb)).append('|')
            append(fmt(bassDb)).append('|')
            append(fmt(trebleDb)).append('|')
            append(if (limiter) 1 else 0).append('|')
            append(preset).append('|')
            append(bands.joinToString(";") { "${fmt(it.freq)},${fmt(it.gainDb)},${fmt(it.q)},${it.type.name}" })
            // Campos nuevos al final: los ajustes guardados por versiones viejas se siguen leyendo.
            append('|').append(if (autoPreamp) 1 else 0)
            append('|').append(if (hiRes) 1 else 0)
            append('|').append(if (normalize) 1 else 0)
            append('|').append(spatial)
            append('|').append(fmt(spatialAmount))
        }

    companion object {
        val FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
        const val BASS_FREQ = 100f
        const val TREBLE_FREQ = 10000f
        private const val HEADROOM_POINTS = 160

        fun defaultBands(gains: FloatArray? = null): List<EqBand> = FREQS.mapIndexed { i, f -> EqBand(f, gains?.getOrNull(i) ?: 0f) }

        /** Lee lo que guardó [encode]. Si algo no cuadra devuelve null y se usan los valores por defecto. */
        fun decode(text: String): EqSettings? {
            val p = text.split('|')
            if (p.size < 8 || p[0] != "v1") return null
            return runCatching {
                val bands =
                    p[7].split(';').map { b ->
                        val v = b.split(',')
                        EqBand(
                            freq = v[0].toFloat().coerceIn(MIN_FREQ, MAX_FREQ),
                            gainDb = v[1].toFloat().coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB),
                            q = v[2].toFloat().coerceIn(0.3f, 8f),
                            type = FilterType.valueOf(v[3]),
                        )
                    }
                require(bands.size == FREQS.size)
                EqSettings(
                    enabled = p[1] == "1",
                    preampDb = p[2].toFloat().coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB),
                    bassDb = p[3].toFloat().coerceIn(-MAX_TONE_DB, MAX_TONE_DB),
                    trebleDb = p[4].toFloat().coerceIn(-MAX_TONE_DB, MAX_TONE_DB),
                    limiter = p[5] == "1",
                    preset = p[6],
                    bands = bands,
                    autoPreamp = p.getOrNull(8)?.let { it == "1" } ?: true,
                    hiRes = p.getOrNull(9)?.let { it == "1" } ?: true,
                    normalize = p.getOrNull(10)?.let { it == "1" } ?: true,
                    spatial = p.getOrNull(11) ?: "OFF",
                    spatialAmount = p.getOrNull(12)?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.7f,
                )
            }.getOrNull()
        }

        private fun fmt(v: Float): String = String.format(Locale.US, "%.2f", v)
    }
}

/** Ajustes listos de fábrica: ganancia en dB de cada una de las 10 bandas. */
val EQ_PRESETS: List<Pair<String, FloatArray>> =
    listOf(
        "Plano" to FloatArray(10),
        "Rock" to floatArrayOf(5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 5f),
        "Pop" to floatArrayOf(-1f, 0f, 2f, 4f, 5f, 4f, 2f, 0f, -1f, -1f),
        "Jazz" to floatArrayOf(3f, 2f, 1f, 2f, -1f, -1f, 0f, 1f, 2f, 3f),
        "Clásica" to floatArrayOf(4f, 3f, 2f, 1f, -1f, -1f, 0f, 2f, 3f, 4f),
        "Electrónica" to floatArrayOf(5f, 4f, 1f, 0f, -2f, 1f, 0f, 1f, 4f, 5f),
        "Hip-hop" to floatArrayOf(5f, 4f, 1f, 3f, -1f, -1f, 1f, -1f, 2f, 3f),
        "Reguetón" to floatArrayOf(6f, 5f, 2f, 0f, -1f, 0f, 1f, 2f, 3f, 2f),
        "Más graves" to floatArrayOf(7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f),
        "Más agudos" to floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 3f, 5f, 6f, 7f),
        "Voz" to floatArrayOf(-3f, -2f, -1f, 1f, 3f, 4f, 4f, 3f, 1f, 0f),
        "Acústica" to floatArrayOf(4f, 3f, 2f, 1f, 2f, 2f, 3f, 3f, 2f, 1f),
        // Para los KZ EDX Pro (sonido en V): calma el bajo medio y los agudos de 4–8 kHz y adelanta
        // la voz. 31 Hz queda en 0 (la curva pedida empieza en 60 Hz; la banda de 62 Hz hace esa parte).
        "KZ EDX Pro (Hi-Res Vocal & Balance)" to floatArrayOf(0f, 1f, -1.5f, -2f, 0f, 2f, 2.5f, -2.5f, -2.5f, 1f),
    )
