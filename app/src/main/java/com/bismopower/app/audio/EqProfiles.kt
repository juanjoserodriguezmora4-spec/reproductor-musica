package com.bismopower.app.audio

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

const val PROFILE_FLAT = "Plano"
const val PROFILE_AK6 = "KZ AK6 (inicial)"
const val PROFILE_EDX = "KZ EDX Pro"
const val MAX_PROFILES = 40

/**
 * Un perfil con nombre: la "curva" del ecualizador (modo, bandas, preamp, graves y agudos).
 * Lo demás (volumen parejo, 3D, alta precisión) es global y no cambia con el perfil.
 * [note] es un aviso para el usuario (por ejemplo, un perfil vacío esperando AutoEQ).
 */
data class EqProfile(
    val name: String,
    val mode: String = MODE_GRAPHIC,
    val bands: List<EqBand> = EqSettings.defaultBands(),
    val preset: String = PROFILE_FLAT,
    val params: List<EqBand> = emptyList(),
    val preampDb: Float = 0f,
    val autoPreamp: Boolean = true,
    val bassDb: Float = 0f,
    val trebleDb: Float = 0f,
    val note: String? = null,
) {
    /** Esta curva puesta en [s] (sin tocar lo global). */
    fun applyTo(s: EqSettings): EqSettings =
        s.copy(
            mode = mode,
            bands = bands,
            preset = preset,
            params = params,
            preampDb = preampDb,
            autoPreamp = autoPreamp,
            bassDb = bassDb,
            trebleDb = trebleDb,
            profile = name,
        )

    /** Texto de una línea: "p1|nombre|modo|preset|preamp|auto|graves|agudos|bandas|paramétricas|aviso". */
    fun encode(): String =
        listOf(
            "p1",
            clean(name),
            mode,
            preset.replace("|", " "),
            fmt(preampDb),
            if (autoPreamp) "1" else "0",
            fmt(bassDb),
            fmt(trebleDb),
            EqSettings.encodeBands(bands),
            EqSettings.encodeBands(params),
            note?.replace("|", " ")?.replace("\n", " ") ?: "",
        ).joinToString("|")

    companion object {
        /** La curva de [s] guardada como el perfil [name]. */
        fun of(
            s: EqSettings,
            name: String = s.profile,
            note: String? = null,
        ) = EqProfile(
            name = name,
            mode = s.mode,
            bands = s.bands,
            preset = s.preset,
            params = s.params,
            preampDb = s.preampDb,
            autoPreamp = s.autoPreamp,
            bassDb = s.bassDb,
            trebleDb = s.trebleDb,
            note = note,
        )

        fun decode(line: String): EqProfile? {
            val p = line.split('|')
            if (p.size < 10 || p[0] != "p1") return null
            return runCatching {
                val bands = EqSettings.decodeBands(p[8])
                EqProfile(
                    name = p[1].ifBlank { return null },
                    mode = if (p[2] == MODE_PARAM) MODE_PARAM else MODE_GRAPHIC,
                    preset = p[3],
                    preampDb = p[4].toFloat().coerceIn(MIN_PREAMP_DB, 0f),
                    autoPreamp = p[5] == "1",
                    bassDb = p[6].toFloat().coerceIn(-MAX_TONE_DB, MAX_TONE_DB),
                    trebleDb = p[7].toFloat().coerceIn(-MAX_TONE_DB, MAX_TONE_DB),
                    bands = if (bands.size == EqSettings.FREQS.size) bands else EqSettings.defaultBands(),
                    params = EqSettings.decodeBands(p[9]).take(MAX_PARAM_BANDS),
                    note = p.getOrNull(10)?.takeIf { it.isNotBlank() },
                )
            }.getOrNull()
        }

        /** Nombre válido para guardar: sin "|" ni saltos de línea, máximo 40 letras. */
        fun clean(name: String): String = name.replace('|', ' ').replace('\n', ' ').replace('\t', ' ').trim().take(40)

        /** Los perfiles que trae la app la primera vez. */
        fun defaults(): List<EqProfile> =
            listOf(
                EqProfile(PROFILE_FLAT),
                // Leído a ojo de la gráfica de AutoEQ por el usuario; se reemplaza importando el oficial.
                EqProfile(
                    name = PROFILE_AK6,
                    mode = MODE_PARAM,
                    preampDb = -4f,
                    autoPreamp = false,
                    params =
                        listOf(
                            EqBand(105f, -3f, 0.7f, FilterType.LOW_SHELF),
                            EqBand(150f, -4f, 0.9f, FilterType.PEAK),
                            EqBand(850f, 3f, 1.0f, FilterType.PEAK),
                            EqBand(5000f, -5f, 4.0f, FilterType.PEAK),
                            EqBand(6200f, 2f, 3.0f, FilterType.PEAK),
                            EqBand(10000f, 3f, 0.7f, FilterType.HIGH_SHELF),
                        ),
                ),
                // A propósito sin valores: el usuario no quiere una curva inventada.
                EqProfile(
                    name = PROFILE_EDX,
                    mode = MODE_PARAM,
                    note = "Vacío: importa el ajuste de AutoEQ para este modelo",
                ),
            )

        private fun fmt(v: Float): String = String.format(Locale.US, "%.2f", v)
    }
}

/**
 * El formato "ParametricEQ.txt" de AutoEQ (el de Equalizer APO):
 *
 *     Preamp: -6.2 dB
 *     Filter 1: ON LSC Fc 105 Hz Gain 4.5 dB Q 0.70
 *     Filter 2: ON PK Fc 160 Hz Gain -5.0 dB Q 0.80
 *
 * PK/PEQ = campana, LSC/LS = estante de graves, HSC/HS = estante de agudos. Los filtros en OFF se
 * importan apagados. Otros tipos (paso bajo, paso alto…) no se pueden y se cuentan como saltados.
 */
object AutoEq {
    data class Parsed(
        val preampDb: Float?,
        val bands: List<EqBand>,
        /** Filtros de un tipo que no se usa aquí. */
        val skipped: Int,
        /** Filtros de más (se toman los primeros 15). */
        val dropped: Int,
        /** Valores que se pasaban de los rangos y se ajustaron (±12 dB, Q 0,3–10, 20 Hz–20 kHz). */
        val clamped: Int,
    ) {
        val ok: Boolean get() = bands.isNotEmpty()

        /** Resumen para el usuario: "preamp −6,2 dB · 5 filtros (1 graves, 3 campana, 1 agudos)". */
        fun summary(): String {
            val low = bands.count { it.type == FilterType.LOW_SHELF }
            val peak = bands.count { it.type == FilterType.PEAK }
            val high = bands.count { it.type == FilterType.HIGH_SHELF }
            val parts = listOfNotNull(low.takeIf { it > 0 }?.let { "$it graves" }, peak.takeIf { it > 0 }?.let { "$it campana" }, high.takeIf { it > 0 }?.let { "$it agudos" })
            val pre = preampDb?.let { "preamp ${num(it)} dB · " } ?: ""
            val extra =
                listOfNotNull(
                    skipped.takeIf { it > 0 }?.let { "$it de otro tipo saltados" },
                    dropped.takeIf { it > 0 }?.let { "$it de más (máximo $MAX_PARAM_BANDS)" },
                    clamped.takeIf { it > 0 }?.let { "$it ajustados al rango" },
                )
            return pre + "${bands.size} filtros (${parts.joinToString(", ")})" + (if (extra.isEmpty()) "" else ". " + extra.joinToString(", "))
        }
    }

    private val PREAMP = Regex("""(?i)^\s*preamp\s*:\s*([+-]?\d+(?:[.,]\d+)?)\s*dB""")
    private val FILTER =
        Regex(
            """(?i)^\s*filter\s*\d*\s*:\s*(ON|OFF)\s+([A-Z]+)(?:\s+\d+\s*dB)?\s+Fc\s+([\d.,]+)\s*Hz(?:\s+Gain\s+([+-]?[\d.,]+)\s*dB)?(?:\s+Q\s+([\d.,]+))?""",
        )

    fun parse(text: String): Parsed {
        var preamp: Float? = null
        val bands = ArrayList<EqBand>()
        var skipped = 0
        var dropped = 0
        var clamped = 0
        for (raw in text.lines()) {
            val pm = PREAMP.find(raw)
            if (pm != null) {
                preamp = num(pm.groupValues[1])
                continue
            }
            val m = FILTER.find(raw) ?: continue
            val type =
                when (m.groupValues[2].uppercase()) {
                    "PK", "PEQ", "PEAK" -> FilterType.PEAK
                    "LSC", "LS", "LSQ", "LOWSHELF" -> FilterType.LOW_SHELF
                    "HSC", "HS", "HSQ", "HIGHSHELF" -> FilterType.HIGH_SHELF
                    else -> null
                }
            if (type == null) {
                skipped++
                continue
            }
            if (bands.size >= MAX_PARAM_BANDS) {
                dropped++
                continue
            }
            // En la frecuencia "1,800" es mil ochocientos (separador de miles), no 1,8.
            val fcText = m.groupValues[3].let { if (Regex("""^\d{1,3}(,\d{3})+$""").matches(it)) it.replace(",", "") else it }
            val fc = num(fcText) ?: continue
            val gain = m.groupValues[4].takeIf { it.isNotEmpty() }?.let { num(it) } ?: 0f
            // Sin Q, los estantes usan 0,71 (pendiente normal) y las campanas una octava.
            val q = m.groupValues[5].takeIf { it.isNotEmpty() }?.let { num(it) } ?: if (type == FilterType.PEAK) DEFAULT_Q else 0.71f
            val f2 = fc.coerceIn(MIN_FREQ, MAX_FREQ)
            val g2 = gain.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB)
            val q2 = q.coerceIn(MIN_Q, MAX_Q)
            if (f2 != fc || g2 != gain || q2 != q) clamped++
            bands += EqBand(f2, g2, q2, type, on = m.groupValues[1].equals("ON", ignoreCase = true))
        }
        return Parsed(preamp?.coerceIn(MIN_PREAMP_DB, 0f), bands, skipped, dropped, clamped)
    }

    /** El perfil importado: paramétrico con el preamp del archivo (o automático si no trae). */
    fun toProfile(
        name: String,
        parsed: Parsed,
    ) = EqProfile(
        name = EqProfile.clean(name),
        mode = MODE_PARAM,
        params = parsed.bands,
        preampDb = parsed.preampDb ?: 0f,
        autoPreamp = parsed.preampDb == null,
    )

    /**
     * La curva en el mismo formato. En modo gráfico salen las 10 bandas como campanas y, si se
     * usan, los graves y agudos como estantes. El preamp es el que de verdad se aplica.
     */
    fun export(s: EqSettings): String =
        buildString {
            append("Preamp: ").append(fmt1(s.effectivePreampDb)).append(" dB\n")
            val list =
                s.editable() +
                    listOfNotNull(
                        EqBand(EqSettings.BASS_FREQ, s.bassDb, 0.7f, FilterType.LOW_SHELF).takeIf { abs(s.bassDb) >= 0.05f },
                        EqBand(EqSettings.TREBLE_FREQ, s.trebleDb, 0.7f, FilterType.HIGH_SHELF).takeIf { abs(s.trebleDb) >= 0.05f },
                    )
            list.forEachIndexed { i, b ->
                val type =
                    when (b.type) {
                        FilterType.PEAK -> "PK"
                        FilterType.LOW_SHELF -> "LSC"
                        FilterType.HIGH_SHELF -> "HSC"
                    }
                append("Filter ${i + 1}: ${if (b.on) "ON" else "OFF"} $type Fc ${b.freq.roundToInt()} Hz Gain ${fmt1(b.gainDb)} dB Q ${String.format(Locale.US, "%.2f", b.q)}\n")
            }
        }

    private fun fmt1(v: Float) = String.format(Locale.US, "%.1f", if (abs(v) < 0.05f) 0f else v)

    private fun num(s: String): Float? = s.replace(',', '.').toFloatOrNull()

    private fun num(v: Float): String = String.format(Locale.forLanguageTag("es"), "%.1f", v).replace("-", "−")
}
