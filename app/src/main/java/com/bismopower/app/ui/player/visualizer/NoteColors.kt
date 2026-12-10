package com.bismopower.app.ui.player.visualizer

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.bismopower.app.data.AppSettings
import kotlin.math.max
import kotlin.math.min

/**
 * Colores de las notas para los estilos de cromestesia (Río, Rueda y Prisma de notas).
 *
 * - Quintas: el círculo de quintas sobre el círculo de colores (Do rojo, Sol naranja, Re
 *   amarillo…). Las notas que suenan bien juntas quedan en colores vecinos.
 * - Cromático: los colores en el orden del piano (Do rojo, Do# rojo-naranja, Re naranja…).
 * - Scriabin: la tabla del compositor (publicada por Sabaneyev en 1911), con valores RGB propios.
 * - Mis colores: el usuario elige el tono de cada nota.
 * Encima se puede girar todo el círculo de colores y bajar la intensidad.
 */
enum class NotePreset(
    val id: String,
    val label: String,
) {
    FIFTHS("FIFTHS", "Quintas"),
    CHROMATIC("CHROMATIC", "Cromático"),
    SCRIABIN("SCRIABIN", "Scriabin"),
    CUSTOM("CUSTOM", "Mis colores"),
    ;

    companion object {
        fun of(id: String): NotePreset = entries.firstOrNull { it.id == id } ?: FIFTHS
    }
}

enum class NoteNames(
    val id: String,
    val label: String,
) {
    SOLFEGE("SOLFEGE", "Do Re Mi"),
    LETTERS("LETTERS", "C D E"),
    HIDDEN("HIDDEN", "Sin nombres"),
    ;

    companion object {
        fun of(id: String): NoteNames = entries.firstOrNull { it.id == id } ?: SOLFEGE
    }
}

val SOLFEGE_NAMES = listOf("Do", "Do#", "Re", "Re#", "Mi", "Fa", "Fa#", "Sol", "Sol#", "La", "La#", "Si")
val LETTER_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

/** Visible en el río: 0 lento (unos 4 s), 1 normal (2,7 s), 2 rápido (1,6 s). */
val RIVER_SPANS = intArrayOf(256, 160, 96)

fun isSharp(pc: Int): Boolean = pc == 1 || pc == 3 || pc == 6 || pc == 8 || pc == 10

/** Tono (grados) de cada nota en "Quintas": su lugar en el círculo de quintas × 30°. */
fun fifthsHue(pc: Int): Float = ((pc * 7) % 12) * 30f

private val SCRIABIN =
    listOf(
        Color(0xFFE8141B), // Do: rojo intenso
        Color(0xFF8B2BE2), // Do#: violeta
        Color(0xFFF5E61B), // Re: amarillo
        Color(0xFF9AA5B8), // Re#: acero
        Color(0xFF7EC8F2), // Mi: azul cielo
        Color(0xFF9E1B32), // Fa: rojo oscuro
        Color(0xFF2F5BFF), // Fa#: azul brillante
        Color(0xFFFF8A1F), // Sol: naranja
        Color(0xFFB05CE0), // Sol#: lila
        Color(0xFF27C24C), // La: verde
        Color(0xFFE88AB0), // La#: rosa
        Color(0xFF4D7BFF), // Si: azul
    )

/** Tonos (0–360) de la base de cada preset; para Scriabin, el tono de su color. */
fun presetHues(
    preset: NotePreset,
    custom: List<Float>,
): List<Float> =
    when (preset) {
        NotePreset.FIFTHS -> List(12) { fifthsHue(it) }
        NotePreset.CHROMATIC -> List(12) { it * 30f }
        NotePreset.SCRIABIN -> SCRIABIN.map { hsvOf(it)[0] }
        NotePreset.CUSTOM -> custom
    }

/** Los 12 tonos de "Mis colores" guardados ("h0,h1,…"); si falta algo, los de Quintas. */
fun parseNoteHues(text: String): List<Float> {
    val parts = text.split(',').mapNotNull { it.trim().toFloatOrNull() }
    return if (parts.size == 12) parts.map { ((it % 360f) + 360f) % 360f } else List(12) { fifthsHue(it) }
}

/** Colores finales de las 12 notas (con el giro y la intensidad elegidos). */
fun noteColors(
    preset: NotePreset,
    custom: List<Float>,
    rotate: Float,
    sat: Float,
): List<Color> =
    List(12) { pc ->
        if (preset == NotePreset.SCRIABIN) {
            val hsv = hsvOf(SCRIABIN[pc])
            Color.hsv(((hsv[0] + rotate) % 360f + 360f) % 360f, (hsv[1] * sat).coerceIn(0f, 1f), hsv[2])
        } else {
            val h = presetHues(preset, custom)[pc]
            Color.hsv(((h + rotate) % 360f + 360f) % 360f, 0.88f * sat, 0.98f)
        }
    }

/** Tono, saturación y brillo de un color (0–360, 0–1, 0–1). */
fun hsvOf(c: Color): FloatArray {
    val mx = max(c.red, max(c.green, c.blue))
    val mn = min(c.red, min(c.green, c.blue))
    val d = mx - mn
    val h =
        when {
            d == 0f -> 0f
            mx == c.red -> 60f * (((c.green - c.blue) / d) % 6f)
            mx == c.green -> 60f * ((c.blue - c.red) / d + 2f)
            else -> 60f * ((c.red - c.green) / d + 4f)
        }
    return floatArrayOf((h + 360f) % 360f, if (mx == 0f) 0f else d / mx, mx)
}

/** Todo lo que necesitan los estilos de notas para dibujarse. */
@Immutable
data class NoteLook(
    val colors: List<Color>,
    val sharps: Boolean = true,
    val names: NoteNames = NoteNames.SOLFEGE,
    val riverSpan: Int = RIVER_SPANS[1],
) {
    fun name(pc: Int): String? =
        when (names) {
            NoteNames.SOLFEGE -> SOLFEGE_NAMES[pc]
            NoteNames.LETTERS -> LETTER_NAMES[pc]
            NoteNames.HIDDEN -> null
        }

    /** Notas de la rueda y del prisma, en orden del círculo de quintas (sin sostenidos: las 7 naturales). */
    val order: IntArray = if (sharps) IntArray(12) { (it * 7) % 12 } else intArrayOf(0, 7, 2, 9, 4, 11, 5)

    /**
     * Copia las 12 notas en [out]; sin sostenidos, cada sostenido reparte la mitad de su valor a
     * cada nota natural vecina (así no se pierde lo que suena) y queda en 0.
     */
    fun fold(
        v: FloatArray,
        out: FloatArray,
    ) {
        if (sharps) {
            v.copyInto(out)
            return
        }
        for (pc in 0 until 12) out[pc] = if (isSharp(pc)) 0f else v[pc]
        for (pc in 0 until 12) {
            if (!isSharp(pc)) continue
            out[(pc + 11) % 12] += v[pc] * 0.5f
            out[(pc + 1) % 12] += v[pc] * 0.5f
        }
        for (pc in 0 until 12) out[pc] = min(1f, out[pc])
    }

    companion object {
        val DEFAULT = NoteLook(noteColors(NotePreset.FIFTHS, emptyList(), 0f, 1f))

        fun from(s: AppSettings?): NoteLook {
            if (s == null) return DEFAULT
            return NoteLook(
                colors = noteColors(NotePreset.of(s.notePreset), parseNoteHues(s.noteHues), s.noteRotate, s.noteSat),
                sharps = s.noteSharps,
                names = NoteNames.of(s.noteNames),
                riverSpan = RIVER_SPANS[s.riverSpeed.coerceIn(0, 2)],
            )
        }
    }
}
