package com.bismopower.app.ui.player.visualizer

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Cómo se muestra la carátula. NONE/CIRCLE/SQUARE van detrás del dibujo; BALL va encima, en el
 * centro de la Bola, y crece con el bajo ([ballRadius]).
 */
enum class CoverMode { NONE, CIRCLE, SQUARE, BALL }

/**
 * Estilos del visualizador. [coverSize] es el tamaño de la carátula respecto al lado menor del
 * área (en los círculos, el diámetro) y [scrim] cuánto se oscurece para que el dibujo resalte.
 */
enum class VizStyle(
    val id: String,
    val label: String,
    val cover: CoverMode,
    val coverSize: Float = 0f,
    val scrim: Float = 0f,
    /** true = usa el bajo medido con la FFT grande ([VizFrame.bassAt], [VizFrame.beat], [VizFrame.rush]). */
    val bass: Boolean = false,
    /** true = usa las notas ([VizFrame.notes]): estilos de cromestesia, con los ajustes de [NoteLook]. */
    val notes: Boolean = false,
) {
    HALO("HALO", "Halo", CoverMode.CIRCLE, coverSize = 0.52f),
    ECLIPSE("ECLIPSE", "Eclipse", CoverMode.NONE, bass = true),
    PRISM("PRISM", "Prisma", CoverMode.NONE, bass = true),
    BALL("BALL", "Bola", CoverMode.BALL, bass = true),
    NOTE_PRISM("NOTE_PRISM", "Prisma de notas", CoverMode.NONE, bass = true, notes = true),
    RIVER("RIVER", "Río de notas", CoverMode.NONE, notes = true),
    WHEEL("WHEEL", "Rueda de notas", CoverMode.NONE, notes = true),
    AURA("AURA", "Aura", CoverMode.CIRCLE, coverSize = 0.44f),
    LINE("LINE", "Línea", CoverMode.SQUARE, coverSize = 1f, scrim = 0.35f),
    BARS("BARS", "Barras", CoverMode.SQUARE, coverSize = 1f, scrim = 0.45f),
    LED("LED", "LED", CoverMode.NONE),
    PULSE("PULSE", "Pulso", CoverMode.NONE),
    PEAKS("PEAKS", "Cordillera", CoverMode.NONE),
    GLOW("GLOW", "Brillo", CoverMode.NONE),
    MIRROR("MIRROR", "Espejo", CoverMode.NONE),
    ;

    companion object {
        fun of(id: String): VizStyle = entries.firstOrNull { it.id == id } ?: HALO
    }
}

/** Paletas de color. "Carátula" toma los colores de la canción que suena. */
enum class VizPalette(
    val id: String,
    val label: String,
    val fixed: List<Color>?,
) {
    ARTWORK("ARTWORK", "Carátula", null),
    NEON("NEON", "Neón", listOf(Color(0xFF9B2CF5), Color(0xFF4A3AFF), Color(0xFF00C8FF), Color(0xFF3CF5D6))),
    LAVENDER("LAVENDER", "Lavanda", listOf(Color(0xFF5B1F8C), Color(0xFF9F4FD8), Color(0xFFD9A6F5), Color(0xFFFBEFFF))),
    FIRE("FIRE", "Fuego", listOf(Color(0xFFB3122E), Color(0xFFFF3D00), Color(0xFFFF9100), Color(0xFFFFE066))),
    AURORA("AURORA", "Aurora", listOf(Color(0xFF00E5A0), Color(0xFF00C2E0), Color(0xFF5B6CFF), Color(0xFFC04BFF))),
    ICE("ICE", "Hielo", listOf(Color(0xFF0A4BFF), Color(0xFF2D9CFF), Color(0xFF8FE3FF), Color(0xFFEFFBFF))),
    SUNSET("SUNSET", "Atardecer", listOf(Color(0xFFFF2E7E), Color(0xFFFF6A5C), Color(0xFFFFA94D), Color(0xFFFFD86B))),
    MONO("MONO", "Blanco", listOf(Color(0xFF8A93A6), Color(0xFFC9CFDB), Color(0xFFFFFFFF), Color(0xFFFFFFFF))),

    /** Un color que elige el usuario con las barras de tono e intensidad. */
    CUSTOM("CUSTOM", "Mi color", null),
    ;

    /**
     * Los colores de la paleta. Con "Carátula" se arman a partir del color de la canción
     * ([accent]); con "Mi color", a partir del tono ([customHue], 0 a 360) y la intensidad
     * ([customSat], 0 = blanco, 1 = color puro) guardados en Ajustes.
     */
    fun colors(
        accent: Color,
        customHue: Float = DEFAULT_HUE,
        customSat: Float = DEFAULT_SAT,
    ): List<Color> =
        fixed ?: if (this == CUSTOM) {
            customColors(customHue, customSat)
        } else {
            listOf(
                lerp(accent, Color.Black, 0.25f),
                accent,
                lerp(accent, Color.White, 0.45f),
                lerp(accent, Color.White, 0.8f),
            )
        }

    companion object {
        const val DEFAULT_HUE = 265f
        const val DEFAULT_SAT = 0.75f

        fun of(id: String): VizPalette = entries.firstOrNull { it.id == id } ?: ARTWORK
    }
}

/** El color elegido: [hue] de 0 a 360 y [sat] de 0 (blanco) a 1 (color puro). */
fun customColor(
    hue: Float,
    sat: Float,
): Color = Color.hsv(((hue % 360f) + 360f) % 360f, sat.coerceIn(0f, 1f), 1f)

/** Cuatro tonos alrededor del color elegido, de oscuro a casi blanco, como las otras paletas. */
fun customColors(
    hue: Float,
    sat: Float,
): List<Color> {
    val s = sat.coerceIn(0f, 1f)
    fun hsv(
        h: Float,
        sa: Float,
        v: Float,
    ) = Color.hsv(((h % 360f) + 360f) % 360f, sa.coerceIn(0f, 1f), v)
    return listOf(
        hsv(hue - 18f, s, 0.7f),
        hsv(hue, s, 1f),
        hsv(hue + 14f, s * 0.55f, 1f),
        hsv(hue + 24f, s * 0.2f, 1f),
    )
}

/** Color de la paleta en la posición [t] (0 a 1), pasando suave entre sus colores. */
fun List<Color>.at(t: Float): Color {
    val x = t.coerceIn(0f, 1f) * (size - 1)
    val i = x.toInt().coerceAtMost(size - 2)
    return lerp(this[i], this[i + 1], x - i)
}

/** Valor de las bandas en una posición continua [t] (0 = graves, 1 = agudos), interpolado. */
private fun FloatArray.sample(t: Float): Float {
    val x = t.coerceIn(0f, 1f) * (size - 1)
    val i = x.toInt().coerceAtMost(size - 2)
    val f = x - i
    return this[i] * (1 - f) + this[i + 1] * f
}

/**
 * Dibuja un estilo. [time] en segundos (para movimientos suaves), [dp] = píxeles por dp.
 * Las carátulas las pone la pantalla por debajo; aquí solo va el dibujo.
 */
fun DrawScope.drawViz(
    style: VizStyle,
    f: VizFrame,
    colors: List<Color>,
    time: Float,
    light: Boolean = false,
    notes: NoteLook = NoteLook.DEFAULT,
) {
    if (light) {
        // Tema claro: todo se dibuja igual que en oscuro dentro de una capa que lo invierte.
        drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), LightPaint) }
        drawStyle(style, f, colors, time, light = true, notes)
        drawIntoCanvas { it.restore() }
    } else {
        drawStyle(style, f, colors, time, light = false, notes)
    }
}

/**
 * Inversión "inteligente" para el tema claro: invierte el brillo y gira el tono 180°, así lo
 * blanco queda negro, lo negro blanco y cada color conserva su tono (el morado sigue morado).
 * Es la matriz de `invert(1) hue-rotate(180deg)` de CSS: salida = 1 − H·color, con H la matriz
 * de giro de tono de 180°. El alfa no cambia (lo transparente sigue transparente).
 */
private val LightPaint =
    Paint().apply {
        colorFilter =
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.574f, -1.43f, -0.144f, 0f, 255f,
                        -0.426f, -0.43f, -0.144f, 0f, 255f,
                        -0.426f, -1.43f, 0.856f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
    }

private fun DrawScope.drawStyle(
    style: VizStyle,
    f: VizFrame,
    colors: List<Color>,
    time: Float,
    light: Boolean,
    notes: NoteLook,
) {
    when (style) {
        VizStyle.NOTE_PRISM -> notePrism(f, time, notes)
        VizStyle.RIVER -> river(f, notes)
        VizStyle.WHEEL -> wheel(f, notes)
        VizStyle.HALO -> halo(f, colors, time, ball = light)
        VizStyle.ECLIPSE -> eclipse(f, colors, time)
        VizStyle.PRISM -> prism(f, time)
        VizStyle.BALL -> ball(f)
        VizStyle.AURA -> aura(f, colors, time)
        VizStyle.LINE -> line(f, colors)
        VizStyle.BARS -> bars(f, colors)
        VizStyle.LED -> led(f, colors)
        VizStyle.PULSE -> pulse(f, colors, time)
        VizStyle.PEAKS -> peaks(f, colors)
        VizStyle.GLOW -> glow(f, colors, time)
        VizStyle.MIRROR -> mirror(f, colors, time)
    }
}

private fun DrawScope.sweep(colors: List<Color>): Brush = Brush.sweepGradient(colors + colors.reversed().drop(1), center)

// ---------------------------------------------------------------- Halo

/**
 * Aro de luz con anillos de puntos que la música empuja hacia afuera, como un eclipse.
 * Con [ball] (tema claro) en el centro va una bola en vez de la carátula: se dibuja negra y la
 * capa invertida la vuelve blanca, como el Eclipse.
 */
private fun DrawScope.halo(
    f: VizFrame,
    colors: List<Color>,
    time: Float,
    ball: Boolean = false,
) {
    val m = min(size.width, size.height)
    val r0 = m * VizStyle.HALO.coverSize / 2f + 4.dp.toPx()
    val room = m / 2f - r0
    if (ball) drawCircle(Color(0xFF020306), radius = r0 * (1f + f.energy * 0.04f))
    // Luz blanca pegada al aro (como la del Eclipse) y partículas como en Aura.
    rimLight(r0, f.energy)
    particles(r0, f, time, alpha = 0.8f, dotSize = 1f)
    val brush = sweep(colors)
    // Aro brillante: varias pasadas anchas y transparentes debajo de una fina y clara.
    for (k in 4 downTo 1) {
        drawCircle(brush, radius = r0, style = Stroke((k * 5).dp.toPx()), alpha = 0.07f + f.energy * 0.05f)
    }
    drawCircle(brush, radius = r0, style = Stroke(2.5.dp.toPx()), alpha = 0.95f)
    drawCircle(Color.White, radius = r0, style = Stroke(0.8.dp.toPx()), alpha = 0.6f)

    val rings = 11
    val points = 150
    val pts = ArrayList<Offset>(points)
    for (k in 1..rings) {
        pts.clear()
        val depth = k / rings.toFloat()
        for (j in 0 until points) {
            val a = (2 * PI * j / points).toFloat()
            // Simétrico de izquierda a derecha, con una ondulación lenta para que se vea vivo.
            val t = abs(((a / (2 * PI).toFloat()) * 2f) - 1f)
            val v = f.bands.sample(0.05f + t * 0.75f)
            val wobble = sin(a * 3 + time * 0.8f + k * 0.45f) * 0.5f + 0.5f
            val r = r0 + depth * room * 0.28f + v * depth * room * 0.72f * (0.75f + 0.25f * wobble)
            pts += Offset(center.x + cos(a - PI.toFloat() / 2) * r, center.y + sin(a - PI.toFloat() / 2) * r)
        }
        drawPoints(
            pts,
            PointMode.Points,
            brush,
            strokeWidth = (2.1f - depth * 1.1f).dp.toPx(),
            cap = StrokeCap.Round,
            alpha = (1f - depth * 0.8f),
        )
    }
}

// ---------------------------------------------------------------- Línea

/** Una línea de luz que cruza la carátula y se mueve con la forma de la onda. */
private fun DrawScope.line(
    f: VizFrame,
    colors: List<Color>,
) {
    val side = min(size.width, size.height)
    val left = center.x - side / 2f + 10.dp.toPx()
    val width = side - 20.dp.toPx()
    val n = f.wave.size
    val path = Path()
    for (i in 0 until n) {
        val t = i / (n - 1f)
        val taper = sin(PI * t).toFloat().pow(0.6f) // quieta en las puntas, viva en el centro
        val x = left + t * width
        val y = center.y + f.wave[i] * side * 0.24f * taper
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    val brush = Brush.horizontalGradient(colors, startX = left, endX = left + width)
    drawPath(path, brush, alpha = 0.12f, style = Stroke(14.dp.toPx(), cap = StrokeCap.Round))
    drawPath(path, brush, alpha = 0.3f, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
    drawPath(path, brush, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
    drawPath(path, Color.White, alpha = 0.55f, style = Stroke(0.8.dp.toPx(), cap = StrokeCap.Round))
}

// ---------------------------------------------------------------- Barras

/** Barras verticales sobre la carátula, con la marquita de pico que cae despacio. */
private fun DrawScope.bars(
    f: VizFrame,
    colors: List<Color>,
) {
    val side = min(size.width, size.height)
    val left = center.x - side / 2f + 14.dp.toPx()
    val bottom = center.y + side / 2f - 14.dp.toPx()
    val width = side - 28.dp.toPx()
    val maxH = side * 0.78f
    val n = 32
    val slot = width / n
    val barW = slot * 0.62f
    val brush = Brush.verticalGradient(colors, startY = bottom, endY = bottom - maxH)
    for (i in 0 until n) {
        val t = i / (n - 1f)
        val v = f.bands.sample(t * 0.9f)
        val h = 3.dp.toPx() + v * maxH
        val x = left + i * slot + (slot - barW) / 2f
        drawRoundRect(brush, Offset(x, bottom - h), Size(barW, h), CornerRadius(barW / 2f))
        val p = f.peaks.sample(t * 0.9f)
        val py = bottom - 3.dp.toPx() - p * maxH - 5.dp.toPx()
        drawRoundRect(colors.last(), Offset(x, py), Size(barW, 2.5.dp.toPx()), CornerRadius(1.dp.toPx()))
    }
}

// ---------------------------------------------------------------- LED

/** Cuadritos que se encienden como el visor de un equipo de sonido. */
private fun DrawScope.led(
    f: VizFrame,
    colors: List<Color>,
) {
    val cols = 20
    val rows = 18
    val gap = 3.dp.toPx()
    val cell = min((size.width - gap * (cols - 1)) / cols, (size.height - gap * (rows - 1)) / rows)
    val totalW = cell * cols + gap * (cols - 1)
    val totalH = cell * rows + gap * (rows - 1)
    val left = center.x - totalW / 2f
    val top = center.y - totalH / 2f
    val radius = CornerRadius(cell * 0.22f)
    for (c in 0 until cols) {
        val t = c / (cols - 1f)
        val lit = (f.bands.sample(t * 0.9f) * rows).toInt()
        val peak = (f.peaks.sample(t * 0.9f) * rows).toInt().coerceAtMost(rows - 1)
        for (r in 0 until rows) {
            val x = left + c * (cell + gap)
            val y = top + (rows - 1 - r) * (cell + gap)
            val on = r < lit || (r == peak && peak > 0)
            val color = colors.at(r / (rows - 1f))
            drawRoundRect(color, Offset(x, y), Size(cell, cell), radius, alpha = if (on) 1f else 0.07f)
        }
    }
}

// ---------------------------------------------------------------- Pulso

/** Ondas suaves en forma de lente, hechas de líneas finas, de un color a otro (de graves a agudos). */
private fun DrawScope.pulse(
    f: VizFrame,
    colors: List<Color>,
    time: Float,
) {
    val n = 140
    val margin = 8.dp.toPx()
    val width = size.width - margin * 2
    val maxA = size.height * 0.42f
    val stroke = 1.1.dp.toPx()
    drawLine(colors.at(0.5f), Offset(margin, center.y), Offset(margin + width, center.y), strokeWidth = 1.dp.toPx(), alpha = 0.35f)
    for (i in 0 until n) {
        val t = i / (n - 1f)
        val v = f.bands.sample(t * 0.88f)
        // "Lentes": la amplitud se agrupa en bultos que se desplazan despacio.
        val lens = abs(sin(t * PI.toFloat() * 7f + time * 0.6f)).pow(1.4f)
        val a = (1.2.dp.toPx() + v * maxA * (0.1f + 0.9f * lens))
        val x = margin + t * width
        val color = colors.at(t)
        drawLine(color, Offset(x, center.y - a), Offset(x, center.y + a), strokeWidth = stroke * 4f, alpha = 0.08f, cap = StrokeCap.Round)
        drawLine(color, Offset(x, center.y - a), Offset(x, center.y + a), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

// ---------------------------------------------------------------- Cordillera

/** Espectros anteriores en capas hacia el fondo: montañas que avanzan con la música. */
private fun DrawScope.peaks(
    f: VizFrame,
    colors: List<Color>,
) {
    val layers = f.historySize
    val w = size.width
    val h = size.height
    val path = Path()
    for (age in layers - 1 downTo 0) {
        val d = age / (layers - 1f) // 1 = la más lejana
        val baseY = h * 0.9f - d * h * 0.4f
        val ww = w * (0.96f - d * 0.36f)
        val x0 = (w - ww) / 2f
        val amp = h * 0.55f * (1f - d * 0.5f)
        val data = f.historyAt(age)
        path.reset()
        path.moveTo(x0, baseY)
        val n = 48
        for (i in 0 until n) {
            val t = i / (n - 1f)
            val spike = 0.65f + 0.35f * NOISE[(i + age * 7) % NOISE.size]
            val v = data.sample(t * 0.88f).pow(1.5f) * spike
            path.lineTo(x0 + t * ww, baseY - v * amp)
        }
        path.lineTo(x0 + ww, baseY)
        path.close()
        val near = 1f - d
        drawPath(
            path,
            Brush.verticalGradient(listOf(colors.at(0.6f + near * 0.4f), colors.at(0.1f)), startY = baseY - amp, endY = baseY),
            alpha = 0.18f + near * 0.82f,
        )
        drawPath(path, colors.last(), alpha = 0.1f + near * 0.5f, style = Stroke(0.8.dp.toPx()))
    }
}

private val NOISE = FloatArray(64) { i -> ((sin(i * 12.9898f) * 43758.547f) % 1f).let { abs(it) } }

// ---------------------------------------------------------------- Eclipse

private const val TWO_PI = 6.2831855f

/**
 * Disco negro con luz de verdad alrededor, como un eclipse: muy fuerte y casi blanca pegada al
 * borde, y que se va apagando poco a poco hasta mezclarse con el fondo negro.
 * Se pinta en una capa aparte: primero los colores de la paleta alrededor (dos o tres tonos
 * grandes que giran despacio y brillan más donde empuja la música), encima un núcleo blanco, y
 * al final una máscara redonda ([BlendMode.DstIn]) que decide cuánta luz queda a cada distancia.
 */
private fun DrawScope.eclipse(
    f: VizFrame,
    colors: List<Color>,
    time: Float,
) {
    val m = min(size.width, size.height)
    // El disco late con el bajo (crece hasta un 7 %).
    val r0 = m * 0.27f * (1f + 0.07f * f.beat)
    val out = m / 2f
    // Graves con más "golpe": a la fuerza de los graves se suma cuánto suben sobre su promedio
    // lento, así cada bombo se nota aunque la canción sea fuerte todo el tiempo; y encima, la
    // fuerza del bajo medida con la FFT grande ([VizFrame.beat]), que sigue mejor cada golpe.
    var slowBass = 0f
    for (i in 0 until 8) slowBass += f.slow[i]
    slowBass /= 8f
    val kick = (f.energy - slowBass).coerceAtLeast(0f)
    val bass = min(1.35f, min(1.3f, f.energy * 1.15f + kick * 1.6f) * 0.75f + f.beat * 0.55f)
    drawIntoCanvas { it.saveLayer(Rect(center.x - out, center.y - out, center.x + out, center.y + out), Paint()) }
    // 1) Colores alrededor.
    val hues =
        Array(37) { i ->
            val a = TWO_PI * i / 36f
            val turned = ((a + f.spin * 0.35f) % TWO_PI + TWO_PI) % TWO_PI
            val v = f.bands.sample(0.03f + abs(turned / PI.toFloat() - 1f) * 0.75f)
            val u = 0.5f + 0.42f * sin(a - f.spin * 0.3f) + 0.12f * sin(2f * a + time * 0.4f)
            val alpha = (0.45f + v * 0.6f + 0.12f * sin(a * 3f + time * 0.7f)).coerceIn(0f, 1f)
            i / 36f to lerp(colors.at(u), Color.White, 0.08f).copy(alpha = alpha)
        }
    drawCircle(Brush.sweepGradient(*hues, center = center), radius = out)
    // 2) Núcleo blanco pegado al borde.
    val core = r0 * 1.35f
    val coreA = (0.72f + bass * 0.2f).coerceAtMost(1f)
    drawCircle(
        Brush.radialGradient(
            0f to Color.White.copy(alpha = coreA),
            r0 / core to Color.White.copy(alpha = coreA),
            (r0 * 1.07f) / core to Color.White.copy(alpha = 0.3f),
            1f to Color.White.copy(alpha = 0f),
            center = center,
            radius = core,
        ),
        radius = core,
    )
    // 3) Máscara: cuánta luz queda a cada distancia del borde (suma de varias caídas suaves).
    val l1 = r0 * 0.05f
    val l2 = r0 * (0.3f + bass * 0.28f)
    val l3 = r0 * (0.75f + bass * 0.45f)
    val l4 = r0 * (1.6f + bass * 0.6f)
    val steps = 40
    val mask = ArrayList<Pair<Float, Color>>(steps + 2)
    mask += 0f to Color.Black
    for (k in 0..steps) {
        val x = (k / steps.toFloat()).pow(1.5f)
        val d = x * (out - r0)
        val fade = (1f - x * x).let { it * it }
        val light =
            (0.75f * exp(-d / l1) + (0.4f + bass * 0.32f) * exp(-d / l2) + (0.3f + bass * 0.18f) * exp(-d / l3) + 0.22f * exp(-d / l4))
                .coerceAtMost(1f) * fade
        mask += (r0 + d) / out to Color.Black.copy(alpha = light)
    }
    drawCircle(Brush.radialGradient(*mask.toTypedArray(), center = center, radius = out), radius = out, blendMode = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }

    // Partículas que vienen hacia la pantalla, del color de la luz que tienen detrás.
    particles3d(r0, f) { a -> lerp(colors.at(0.5f + 0.42f * sin(a - f.spin * 0.3f)), Color.White, 0.35f) }
    drawCircle(Color(0xFF020306), radius = r0)
}

// ---------------------------------------------------------------- Prisma

/** Las 6 luces del Prisma: color, ángulo donde empiezan (grados) y qué parte de la música escuchan. */
private class PrismLight(
    val color: Color,
    val angle: Float,
    val from: Int,
    val to: Int,
    val gain: Float,
    /** true = además sigue los golpes del bombo (la luz blanca). */
    val kick: Boolean = false,
)

private val PRISM_LIGHTS =
    listOf(
        PrismLight(Color(0xFF3C78FF), 180f, 4, 10, 1.1f), // azul: graves altos
        PrismLight(Color(0xFFFF3C6E), 245f, 40, 56, 2.6f), // rosado: agudos
        PrismLight(Color(0xFF28E678), 300f, 28, 40, 2.1f), // verde: medios altos
        PrismLight(Color(0xFFFF4628), 345f, 18, 28, 1.6f), // rojo: voces
        PrismLight(Color.White, 35f, 0, 4, 1f, kick = true), // blanco: bombo y bajos
        PrismLight(Color(0xFFC83CFF), 105f, 10, 18, 1.3f), // morado: medios bajos
    ).map { PrismLight(lerp(it.color, Color.White, 0.08f), it.angle, it.from, it.to, it.gain, it.kick) }

/**
 * Como el Eclipse, pero la luz de atrás son 6 focos de colores separados (siempre con blanco)
 * que giran despacio. Cada foco escucha una parte de la música y brilla y se estira con ella;
 * el blanco sigue los golpes del bombo. Usa sus propios colores, no la paleta.
 */
private fun DrawScope.prism(
    f: VizFrame,
    time: Float,
) {
    val m = min(size.width, size.height)
    val r0 = m * 0.27f * (1f + 0.07f * f.beat)
    val out = m / 2f
    var slowBass = 0f
    for (i in 0 until 8) slowBass += f.slow[i]
    slowBass /= 8f
    val kick = (f.energy - slowBass).coerceAtLeast(0f)
    val bass = min(1.35f, min(1.3f, f.energy * 1.15f + kick * 1.6f) * 0.75f + f.beat * 0.55f)

    // Ángulo (radianes) e intensidad de cada foco en este cuadro.
    val n = PRISM_LIGHTS.size
    val angles = FloatArray(n)
    val power = FloatArray(n)
    PRISM_LIGHTS.forEachIndexed { k, l ->
        var v = 0f
        for (i in l.from until l.to) v += f.bands[i]
        v = min(1f, v / (l.to - l.from) * l.gain)
        // El blanco casi solo destella con el bombo (antes tapaba un tercio del aro todo el tiempo).
        if (l.kick) v = min(1f, v * 0.3f + kick * 2.5f)
        angles[k] = l.angle * PI.toFloat() / 180f + time * 0.2f + f.spin * 0.04f + 0.1f * sin(time * 0.5f + k * 1.7f)
        power[k] = if (l.kick) 0.3f + v * 0.7f else 0.5f + v * 0.55f
    }

    drawIntoCanvas { it.saveLayer(Rect(center.x - out, center.y - out, center.x + out, center.y + out), Paint()) }
    // 1) Colores alrededor: cada punto mezcla los focos cercanos (más peso al más cercano). La
    //    mezcla es angosta para que cada luz conserve su color (si no, rojo + verde daba oliva) y
    //    el blanco pesa menos para no lavar los colores.
    val steps = 96
    val ring =
        Array(steps + 1) { j ->
            val a = TWO_PI * j / steps
            var ws = 0f
            var r = 0f
            var g = 0f
            var b = 0f
            var p = 0f
            for (k in 0 until n) {
                val d = abs(((a - angles[k]) % TWO_PI + 3f * PI.toFloat()) % TWO_PI - PI.toFloat())
                val w = exp(-(d / 0.4f) * (d / 0.4f)).pow(1.25f) * (if (PRISM_LIGHTS[k].kick) 0.55f else 1f) + 1e-6f
                val c = PRISM_LIGHTS[k].color
                ws += w
                r += c.red * w
                g += c.green * w
                b += c.blue * w
                p += power[k] * w
            }
            j / steps.toFloat() to Color(r / ws, g / ws, b / ws, (p / ws * 1.05f).coerceIn(0f, 1f))
        }
    drawCircle(Brush.sweepGradient(*ring, center = center), radius = out)
    // 2) Focos detrás del disco, sumando luz: llegan más lejos cuando suena su parte.
    PRISM_LIGHTS.forEachIndexed { k, l ->
        val pw = power[k]
        val p = Offset(center.x + cos(angles[k]) * r0 * 0.8f, center.y + sin(angles[k]) * r0 * 0.8f)
        val reach = r0 * (if (l.kick) 0.4f + pw * 0.5f else 0.6f + pw * 0.55f)
        drawCircle(
            Brush.radialGradient(
                0f to lerp(l.color, Color.White, 0.12f).copy(alpha = (pw * 0.6f).coerceAtMost(1f)),
                0.45f to l.color.copy(alpha = (pw * 0.42f).coerceAtMost(1f)),
                1f to l.color.copy(alpha = 0f),
                center = p,
                radius = reach,
            ),
            radius = reach,
            center = p,
            blendMode = BlendMode.Plus,
        )
    }
    // 3) Filo blanco suave pegado al borde.
    val edge = r0 * 1.2f
    val edgeA = (0.55f + bass * 0.25f).coerceAtMost(1f)
    drawCircle(
        Brush.radialGradient(
            0f to Color.White.copy(alpha = edgeA),
            r0 / edge to Color.White.copy(alpha = edgeA),
            (r0 * 1.06f) / edge to Color.White.copy(alpha = 0.12f),
            1f to Color.White.copy(alpha = 0f),
            center = center,
            radius = edge,
        ),
        radius = edge,
        blendMode = BlendMode.Plus,
    )
    // 4) Máscara: la luz es muy fuerte pegada al disco y se apaga suave hasta el fondo.
    val l1 = r0 * 0.05f
    val l2 = r0 * (0.18f + bass * 0.2f)
    val l3 = r0 * (0.5f + bass * 0.35f)
    val l4 = r0 * (1.3f + bass * 0.5f)
    val maskSteps = 40
    val mask = ArrayList<Pair<Float, Color>>(maskSteps + 2)
    mask += 0f to Color.Black
    for (k in 0..maskSteps) {
        val x = (k / maskSteps.toFloat()).pow(1.5f)
        val d = x * (out - r0)
        val fade = (1f - x * x).let { it * it }
        val light =
            (0.9f * exp(-d / l1) + (0.6f + bass * 0.3f) * exp(-d / l2) + (0.32f + bass * 0.18f) * exp(-d / l3) + 0.17f * exp(-d / l4))
                .coerceAtMost(1f) * fade
        mask += (r0 + d) / out to Color.Black.copy(alpha = light)
    }
    drawCircle(Brush.radialGradient(*mask.toTypedArray(), center = center, radius = out), radius = out, blendMode = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }

    // Partículas del color del foco más cercano.
    particles3d(r0, f) { a ->
        var best = 0
        var bestD = 9f
        for (k in 0 until n) {
            val d = abs(((a - angles[k]) % TWO_PI + 3f * PI.toFloat()) % TWO_PI - PI.toFloat())
            if (d < bestD) {
                bestD = d
                best = k
            }
        }
        lerp(PRISM_LIGHTS[best].color, Color.White, 0.25f)
    }
    drawCircle(Color(0xFF020306), radius = r0)
}

// ---------------------------------------------------------------- Partículas 3D y Bola

/** Números al azar fijos por partícula (11 por cada una), calculados una sola vez. */
private const val P3D = 420
private val P3D_HASH by lazy { FloatArray(P3D * 11) { fract(sin((it / 11) * 12.9898f + (it % 11) * 78.233f) * 43758.547f) } }

/**
 * Partículas en un cono que viene hacia la pantalla: nacen lejos (chiquitas, cerca del centro) y
 * se agrandan y abren al acercarse. Avanzan con [VizFrame.rush], que crece más rápido cuando pega
 * el bajo: con cada golpe aceleran y en las partes suaves se frenan. Las que caen dentro del disco
 * de radio [r] no se dibujan. [colorAt] da el color según el ángulo (radianes, 0 = derecha).
 */
private inline fun DrawScope.particles3d(
    r: Float,
    f: VizFrame,
    count: Int = 260,
    colorAt: (Float) -> Color,
) {
    val m = min(size.width, size.height)
    val u = m / 1080f
    val screen = (m / 2f) / 0.41421357f // tan(22,5°): cámara de 45° de ángulo
    val h = P3D_HASH
    for (i in 0 until min(count, P3D)) {
        val o = i * 11
        val th = h[o + 1] * TWO_PI
        val rr = 10f + 110f * h[o + 2]
        val sp = 1.1f + 0.35f * h[o + 3]
        val z = (h[o + 4] * 200f + f.rush * sp) % 200f
        val dist = 200f - z
        if (dist < 3f) continue
        val ps = 0.1f + 0.15f * h[o + 5]
        val pa = 0.05f + 0.35f * h[o + 6]
        val wx = sin(TWO_PI * (h[o + 7] + f.wobble * ps)) * pa * 6f
        val wy = cos(TWO_PI * (h[o + 8] + f.wobble * ps)) * pa * 6f
        val x = rr * cos(th) / 200f * z + wx
        val y = rr * sin(th) / 200f * z + wy
        val sx = center.x + x / dist * screen
        val sy = center.y + y / dist * screen
        if (sx < -20f || sx > size.width + 20f || sy < -20f || sy > size.height + 20f) continue
        val dx = sx - center.x
        val dy = sy - center.y
        if (dx * dx + dy * dy < r * r) continue
        val dot = min(40f, 100f * (8f + 5f * h[o + 9]) / dist) * u * 0.55f
        val alpha = ((0.85f + 0.15f * h[o + 10]) * min(1f, z / 40f)).coerceIn(0f, 1f)
        val c = colorAt(atan2(dy, dx))
        val p = Offset(sx, sy)
        drawCircle(c, radius = dot, center = p, alpha = alpha * 0.3f)
        drawCircle(lerp(c, Color.White, 0.6f), radius = dot * 0.45f, center = p, alpha = alpha)
    }
}

/**
 * Radio de la bola en un área de lado [side]. Medido en el video de referencia (1080p): el
 * emblema mide unos 262 px de radio en reposo y llega a ~310–330 en los golpes. Crece con
 * [VizFrame.pulse], que casi no se mueve en las partes suaves.
 */
fun ballRadius(
    side: Float,
    pulse: Float,
): Float = side * (258f + pulse * 55f) / 1080f

/** La carátula ocupa el 93 % de la bola: queda un aro blanco alrededor, como el emblema del video. */
const val BALL_COVER = 0.93f

/** Radio de la bola con el bajo al máximo (para el tamaño de la carátula). */
fun ballMaxRadius(side: Float): Float = ballRadius(side, 1f)

/** Capas de la Bola, de adelante (blanca, la de ahora) hacia atrás (más atrasadas y estiradas). */
private val BALL_COLORS =
    listOf(
        Color.White,
        Color(0xFFFFE600),
        Color(0xFFFF2A2A),
        Color(0xFFFF5AD9),
        Color(0xFF6A3CFF),
        Color(0xFF1F5CFF),
        Color(0xFF2AD4FF),
        Color(0xFF2BFF6E),
    )
/** Cuánto más se estira cada capa de color en los picos (la verde, la de atrás, el doble). */
private val BALL_GROW = floatArrayOf(0f, 0.16f, 0.32f, 0.48f, 0.64f, 0.8f, 0.96f, 1.12f)
private val BALL_SMOOTH = intArrayOf(0, 1, 2, 2, 3, 3, 4, 5)
private val ballPath = Path()
private val ballValues = FloatArray(Spectrum.BASS_POINTS)
private val ballX = FloatArray(Spectrum.BASS_POINTS * 2)
private val ballY = FloatArray(Spectrum.BASS_POINTS * 2)

/**
 * Estilo de los videos de música electrónica (tipo Trap Nation, con código propio): una bola con
 * la carátula y alrededor la forma del bajo (20–130 Hz) en espejo, con el bajo más grave arriba
 * (las "orejas"). Detrás van 7 capas de colores, cada una un cuadro más atrasada, más suave y más
 * estirada en los picos, así el arcoíris se abre en cada golpe. Las partículas vienen hacia la
 * pantalla y aceleran con el bajo.
 */
private fun DrawScope.ball(f: VizFrame) {
    val m = min(size.width, size.height)
    val u = m / 1080f
    val r = ballRadius(m, f.pulse)
    particles3d(r, f, count = 420) { Color.White }
    for (s in BALL_COLORS.indices.reversed()) {
        smoothInto(f.bassAt(s), BALL_SMOOTH[s], ballValues)
        ballOutline(r, BALL_GROW[s], u)
        val c = BALL_COLORS[s]
        drawPath(ballPath, c, alpha = 0.10f, style = Stroke(26f * u, join = StrokeJoin.Round))
        drawPath(ballPath, c, alpha = 0.22f, style = Stroke(12f * u, join = StrokeJoin.Round))
        drawPath(ballPath, c)
    }
    // La carátula va encima (la pone el visualizador); esto se ve en las miniaturas. Entre la
    // carátula y el borde de la bola queda la capa blanca: el aro del emblema.
    drawCircle(Color(0xFF2A2A30), radius = r * BALL_COVER)
}

/** Promedio con pesos en triángulo de ±[width] puntos (0 = copia tal cual). */
private fun smoothInto(
    v: FloatArray,
    width: Int,
    out: FloatArray,
) {
    val n = v.size
    for (i in 0 until n) {
        if (width == 0) {
            out[i] = v[i]
            continue
        }
        var sum = 0f
        var ws = 0f
        for (k in -width..width) {
            val g = (width + 1 - abs(k)).toFloat()
            sum += v[(i + k).coerceIn(0, n - 1)] * g
            ws += g
        }
        out[i] = sum / ws
    }
}

/**
 * Contorno cerrado de una capa en [ballPath]: el lado derecho de arriba (20 Hz) a abajo (130 Hz)
 * y el izquierdo en espejo, unido con curvas que pasan por los puntos medios (queda redondeado).
 */
private fun DrawScope.ballOutline(
    r: Float,
    grow: Float,
    u: Float,
) {
    val v = ballValues
    val n = v.size
    // Hasta dónde puede llegar sin salirse del área: pasado el 80 % se frena suave.
    val limit = min(size.width, size.height) / 2f
    val knee = limit * 0.8f
    for (i in 0 until n) {
        val t = i / (n - 1f)
        // Como en el video, las ondas tiran hacia arriba: los graves (arriba) se estiran más que
        // los de abajo (×1,375 arriba, ×0,625 abajo) y los puntos se corren un poco hacia arriba.
        val a = PI.toFloat() * t.pow(1.1f) - PI.toFloat() / 2f
        val x = v[i] * (1f + 1.2f * (1f - t)) / 1.6f
        var rr = r + 4f * u + x * (1f + grow) * 140f * u + grow * 80f * u * x * x
        if (rr > knee) {
            val d = rr - knee
            rr = knee + d / (1f + d / (limit - knee))
        }
        ballX[i] = cos(a) * rr
        ballY[i] = sin(a) * rr
    }
    // Lado izquierdo: de abajo hacia arriba, sin repetir los dos extremos.
    var count = n
    for (i in n - 2 downTo 1) {
        ballX[count] = -ballX[i]
        ballY[count] = ballY[i]
        count++
    }
    val cx = center.x
    val cy = center.y
    ballPath.reset()
    for (j in 0..count) {
        val p = j % count
        val q = (j + 1) % count
        val mx = (ballX[p] + ballX[q]) / 2f
        val my = (ballY[p] + ballY[q]) / 2f
        if (j == 0) ballPath.moveTo(cx + mx, cy + my) else ballPath.quadraticTo(cx + ballX[p], cy + ballY[p], cx + mx, cy + my)
    }
    ballPath.close()
}

// ---------------------------------------------------------------- Aura

private fun fract(x: Float): Float = x - floor(x)

/** Resplandor blanco alrededor de un círculo de radio [r0] (transparente por dentro), crece con los graves. */
private fun DrawScope.whiteGlow(
    r0: Float,
    room: Float,
    bass: Float,
    tint: Color,
) {
    val glowR = r0 + room * (0.55f + bass * 0.45f)
    val glowA = (0.25f + bass * 0.45f).coerceAtMost(1f)
    drawCircle(
        Brush.radialGradient(
            0f to Color.Transparent,
            (r0 - 1f) / glowR to Color.Transparent,
            r0 / glowR to Color.White.copy(alpha = glowA),
            1f to tint.copy(alpha = 0f),
            center = center,
            radius = glowR,
        ),
        radius = glowR,
    )
}

/**
 * Luz blanca pegada a un círculo de radio [r0], como la del Eclipse: fuerte en el borde y que se
 * apaga rápido, sin llegar lejos. Crece un poco con los graves.
 */
private fun DrawScope.rimLight(
    r0: Float,
    bass: Float,
) {
    val out = min(size.width, size.height) / 2f
    if (out <= r0 + 1f) return
    val l1 = r0 * 0.04f
    val l2 = r0 * (0.12f + bass * 0.1f)
    val l3 = r0 * (0.35f + bass * 0.2f)
    val l4 = r0 * (0.9f + bass * 0.3f)
    val clear = Color.White.copy(alpha = 0f)
    val steps = 40
    val stops = ArrayList<Pair<Float, Color>>(steps + 3)
    stops += 0f to clear
    stops += (r0 - 1f) / out to clear
    for (k in 0..steps) {
        val x = (k / steps.toFloat()).pow(1.5f)
        val d = x * (out - r0)
        val fade = (1f - x * x).let { it * it }
        val light =
            (0.8f * exp(-d / l1) + (0.3f + bass * 0.25f) * exp(-d / l2) + (0.14f + bass * 0.1f) * exp(-d / l3) + 0.06f * exp(-d / l4))
                .coerceAtMost(1f) * fade
        stops += (r0 + d) / out to Color.White.copy(alpha = light * 0.8f)
    }
    drawCircle(Brush.radialGradient(*stops.toTypedArray(), center = center, radius = out), radius = out)
}

/** Partículas blancas que salen del borde del círculo y se desvanecen; más rápido con música fuerte. */
private fun DrawScope.particles(
    r0: Float,
    f: VizFrame,
    time: Float,
    alpha: Float,
    dotSize: Float,
) {
    val m = min(size.width, size.height)
    for (i in 0 until 46) {
        val h1 = fract(sin(i * 12.9898f) * 43758.547f)
        val h2 = fract(sin(i * 78.233f) * 12543.12f)
        val a = h1 * TWO_PI + time * 0.05f
        val prog = fract(f.spin * 0.07f * (0.5f + h2) + h2)
        val rr = r0 + prog * (m / 2f - r0)
        drawCircle(
            Color.White,
            radius = ((0.7f + h2 * 1.5f) * dotSize).dp.toPx(),
            center = Offset(center.x + cos(a) * rr, center.y + sin(a) * rr),
            alpha = ((1f - prog) * min(1f, prog * 6f) * alpha).coerceIn(0f, 1f),
        )
    }
}

/**
 * Estilo de los videos de NoCopyrightSounds: la carátula en un círculo y alrededor barras de
 * luz blanca que salen hacia afuera (iguales a izquierda y derecha), un resplandor que crece con
 * los graves y partículas que se alejan más rápido cuando la música está fuerte.
 */
private fun DrawScope.aura(
    f: VizFrame,
    colors: List<Color>,
    time: Float,
) {
    val m = min(size.width, size.height)
    val r0 = m * VizStyle.AURA.coverSize / 2f + 3.dp.toPx()
    val room = m / 2f - r0 - 4.dp.toPx()
    val bass = f.energy
    val tint = colors.at(0.5f)
    whiteGlow(r0, room, bass, tint)
    particles(r0, f, time, alpha = 0.8f, dotSize = 1f)

    // Barras blancas, simétricas (graves arriba, agudos abajo a los dos lados).
    val n = 120
    val barW = TWO_PI * r0 / n * 0.55f
    for (i in 0 until n) {
        val half = if (i < n / 2) i else n - 1 - i
        val t = half / (n / 2 - 1f)
        val v = f.bands.sample(0.02f + t * 0.7f)
        val len = 2.dp.toPx() + v.pow(1.2f) * room * 0.85f
        val a = -PI.toFloat() / 2f + TWO_PI * i / n
        val ca = cos(a)
        val sa = sin(a)
        val from = Offset(center.x + ca * (r0 + 2.dp.toPx()), center.y + sa * (r0 + 2.dp.toPx()))
        val to = Offset(center.x + ca * (r0 + 2.dp.toPx() + len), center.y + sa * (r0 + 2.dp.toPx() + len))
        drawLine(tint, from, to, strokeWidth = barW * 5f, alpha = 0.06f, cap = StrokeCap.Round)
        drawLine(Color.White, from, to, strokeWidth = barW * 2.4f, alpha = 0.16f, cap = StrokeCap.Round)
        drawLine(Color.White, from, to, strokeWidth = barW, cap = StrokeCap.Round)
    }

    // Aro blanco pegado a la carátula, que late con los graves.
    drawCircle(Color.White, radius = r0, style = Stroke(9.dp.toPx()), alpha = (0.12f + bass * 0.3f).coerceAtMost(1f))
    drawCircle(Color.White, radius = r0, style = Stroke(2.dp.toPx()), alpha = 0.95f)
}

// ---------------------------------------------------------------- Brillo

/** Barras que salen del centro hacia arriba y abajo, agrupadas en racimos y con un halo de luz. */
private fun DrawScope.glow(
    f: VizFrame,
    colors: List<Color>,
    time: Float,
) {
    val n = 52
    val margin = 14.dp.toPx()
    val width = size.width - margin * 2
    val slot = width / n
    val barW = slot * 0.42f
    val maxA = size.height * 0.36f
    for (i in 0 until n) {
        val t = i / (n - 1f)
        val v = f.bands.sample(t * 0.85f)
        // Racimos: la altura se agrupa en bultos que se desplazan muy despacio.
        val cluster = 0.3f + 0.7f * abs(sin(t * PI.toFloat() * 5f + time * 0.15f)).pow(1.3f)
        val a = 2.dp.toPx() + v * maxA * cluster
        val x = margin + i * slot + slot / 2f
        val color = colors.at(t)
        val top = Offset(x, center.y - a)
        val bottom = Offset(x, center.y + a)
        drawLine(color, top, bottom, strokeWidth = barW * 4.5f, alpha = 0.07f, cap = StrokeCap.Round)
        drawLine(color, top, bottom, strokeWidth = barW * 2f, alpha = 0.2f, cap = StrokeCap.Round)
        drawLine(color, top, bottom, strokeWidth = barW, cap = StrokeCap.Round)
        drawLine(Color.White, top, bottom, strokeWidth = barW * 0.35f, alpha = 0.45f, cap = StrokeCap.Round)
    }
}

// ---------------------------------------------------------------- Espejo

/** Barras redondeadas sobre una línea, con su reflejo más tenue debajo. */
private fun DrawScope.mirror(
    f: VizFrame,
    colors: List<Color>,
    time: Float,
) {
    val n = 60
    val margin = 16.dp.toPx()
    val width = size.width - margin * 2
    val slot = width / n
    val barW = slot * 0.5f
    val maxA = size.height * 0.36f
    val gap = 2.dp.toPx()
    for (i in 0 until n) {
        val t = i / (n - 1f)
        val v = f.bands.sample(t * 0.85f)
        val cluster = 0.2f + 0.8f * abs(sin(t * PI.toFloat() * 4.5f + time * 0.2f)).pow(1.5f)
        val a = 1.5.dp.toPx() + v * maxA * cluster
        val x = margin + i * slot + slot / 2f
        val color = colors.at(0.4f + t * 0.6f)
        drawLine(color, Offset(x, center.y - gap / 2f), Offset(x, center.y - gap / 2f - a), strokeWidth = barW, cap = StrokeCap.Round)
        drawLine(
            color,
            Offset(x, center.y + gap / 2f),
            Offset(x, center.y + gap / 2f + a * 0.6f),
            strokeWidth = barW,
            alpha = 0.35f,
            cap = StrokeCap.Round,
        )
    }
}


// ---------------------------------------------------------------- Notas (cromestesia)
// Río, Rueda y Prisma de notas: el color sale de las notas que suenan ([VizFrame.notes]) con los
// colores de [NoteLook]. Las vistas previas las aprobó el usuario con "arcoíris" de Ed Maverick.

private val noteTmp = FloatArray(12)
private val noteVals = FloatArray(12)

/** Texto de los nombres de las notas (DrawScope no dibuja texto sin un TextMeasurer). */
private val notePaint =
    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        textAlign = android.graphics.Paint.Align.CENTER
    }

private fun DrawScope.noteLabel(
    text: String,
    x: Float,
    y: Float,
    sizePx: Float,
    color: Color,
    align: android.graphics.Paint.Align = android.graphics.Paint.Align.CENTER,
) {
    drawIntoCanvas {
        notePaint.textSize = sizePx
        notePaint.textAlign = align
        notePaint.color = color.toArgb()
        it.nativeCanvas.drawText(text, x, y + sizePx * 0.36f, notePaint)
    }
}

/** Mezcla los colores de lo que suena: promedio de colores y "qué tan juntas" están en la rueda (0–1). */
private fun mixNotes(
    v: FloatArray,
    look: NoteLook,
): Pair<Color, Float> {
    var r = 0f
    var g = 0f
    var b = 0f
    var tot = 0f
    var sx = 0f
    var sy = 0f
    val order = look.order
    for (i in order.indices) {
        val pc = order[i]
        val w = v[pc]
        if (w <= 0f) continue
        val c = look.colors[pc]
        r += c.red * w
        g += c.green * w
        b += c.blue * w
        tot += w
        val a = TWO_PI * i / order.size
        sx += cos(a) * w
        sy += sin(a) * w
    }
    if (tot < 1e-4f) return Color(0.6f, 0.6f, 0.65f) to 0f
    val together = kotlin.math.sqrt(sx * sx + sy * sy) / tot
    // Notas vecinas en la rueda (un acorde consonante) dan un color vivo; muy separadas, grisáceo.
    val avg = Color((r / tot).coerceIn(0f, 1f), (g / tot).coerceIn(0f, 1f), (b / tot).coerceIn(0f, 1f))
    return lerp(Color(0.62f, 0.62f, 0.66f), avg, min(1f, together * 1.6f)) to tot
}

// ---- Río de notas

/** Imagen del río (una columna por paso del historial). Una por fuente de datos: el visualizador y las miniaturas. */
private class RiverBuffer {
    var bitmap: android.graphics.Bitmap? = null
    var image: androidx.compose.ui.graphics.ImageBitmap? = null
    var rows = 0
    var look: NoteLook? = null
    var steps = -1L
    val column = IntArray(NOTE_FINE)
    val fine = FloatArray(NOTE_FINE)
}

private val riverBuffers = java.util.WeakHashMap<VizFrame, RiverBuffer>()

/** Color de una celda: la nota con más opacidad cuanto más fuerte suena; muy fuerte, hacia el blanco. */
private fun riverColor(
    c: Color,
    v: Float,
): Int {
    val x = v.coerceIn(0f, 1f)
    if (x < 0.01f) return 0
    val wh = ((x - 0.75f) * 2.2f).coerceIn(0f, 1f)
    val a = x.pow(0.85f)
    val r = c.red + (1f - c.red) * wh
    val g = c.green + (1f - c.green) * wh
    val b = c.blue + (1f - c.blue) * wh
    return ((a * 255f).toInt() shl 24) or ((r * 255f).toInt() shl 16) or ((g * 255f).toInt() shl 8) or (b * 255f).toInt()
}

/** Escribe en la imagen la columna [col] del historial. */
private fun RiverBuffer.writeColumn(
    f: VizFrame,
    col: Int,
    look: NoteLook,
) {
    val bmp = bitmap ?: return
    f.noteHistory.copyInto(fine, 0, col * NOTE_FINE, col * NOTE_FINE + NOTE_FINE)
    if (look.sharps) {
        for (r in 0 until NOTE_FINE) {
            val pc = ((r + 1) / 3) % 12
            column[rows - 1 - r] = riverColor(look.colors[pc], min(1f, fine[r] * 1.15f))
        }
    } else {
        notes12(fine, noteTmp)
        look.fold(noteTmp, noteVals)
        NATURALS.forEachIndexed { r, pc -> column[rows - 1 - r] = riverColor(look.colors[pc], noteVals[pc]) }
    }
    bmp.setPixels(column, 0, 1, col, 0, 1, rows)
}

private val NATURALS = intArrayOf(0, 2, 4, 5, 7, 9, 11)

/**
 * Río de notas: cada fila es una nota (Do abajo, Si arriba) y la música entra por la derecha.
 * Con sostenidos son 36 filas (3 por semitono, se ve también lo que queda entre notas); sin
 * sostenidos, 7. La imagen es pequeña (256 columnas) y se estira con suavizado: por eso las
 * franjas se ven difuminadas. Solo se escriben las columnas nuevas de cada cuadro.
 */
private fun DrawScope.river(
    f: VizFrame,
    look: NoteLook,
) {
    val m = min(size.width, size.height)
    val rows = if (look.sharps) NOTE_FINE else 7
    val buf = riverBuffers.getOrPut(f) { RiverBuffer() }
    if (buf.bitmap == null || buf.rows != rows) {
        val bmp = android.graphics.Bitmap.createBitmap(NOTE_HISTORY, rows, android.graphics.Bitmap.Config.ARGB_8888)
        buf.bitmap = bmp
        buf.image = bmp.asImageBitmap()
        buf.rows = rows
        buf.steps = -1
    }
    val pending = f.noteSteps - buf.steps
    if (buf.look != look || buf.steps < 0 || pending >= NOTE_HISTORY || pending < 0) {
        for (col in 0 until NOTE_HISTORY) buf.writeColumn(f, col, look)
    } else {
        var s = buf.steps
        while (s < f.noteSteps) {
            buf.writeColumn(f, (s % NOTE_HISTORY).toInt(), look)
            s++
        }
    }
    buf.steps = f.noteSteps
    buf.look = look
    val image = buf.image ?: return

    val showNames = look.names != NoteNames.HIDDEN
    val left = if (showNames) m * 0.1f else m * 0.04f
    val right = m * 0.03f
    val top = m * 0.1f
    val bottom = m * 0.05f
    val w = size.width - left - right
    val h = size.height - top - bottom
    // Las [riverSpan] columnas más nuevas, de la más vieja (izquierda) a la más nueva (derecha).
    val span = look.riverSpan.coerceIn(8, NOTE_HISTORY)
    val start = ((f.noteHead - span) % NOTE_HISTORY + NOTE_HISTORY) % NOTE_HISTORY
    val first = min(span, NOTE_HISTORY - start)
    drawIntoCanvas { it.saveLayer(Rect(left, top, left + w, top + h), Paint()) }
    val w1 = w * first / span
    drawImage(
        image,
        srcOffset = IntOffset(start, 0),
        srcSize = IntSize(first, rows),
        dstOffset = IntOffset(left.toInt(), top.toInt()),
        dstSize = IntSize(w1.toInt().coerceAtLeast(1), h.toInt()),
        filterQuality = FilterQuality.Medium,
    )
    if (first < span) {
        drawImage(
            image,
            srcOffset = IntOffset(0, 0),
            srcSize = IntSize(span - first, rows),
            dstOffset = IntOffset((left + w1).toInt(), top.toInt()),
            dstSize = IntSize((w - w1).toInt().coerceAtLeast(1), h.toInt()),
            filterQuality = FilterQuality.Medium,
        )
    }
    // Lo que ya pasó se desvanece a la izquierda.
    drawRect(
        Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = left, endX = left + w * 0.2f),
        topLeft = Offset(left, top),
        size = Size(w * 0.2f, h),
        blendMode = BlendMode.DstOut,
    )
    drawIntoCanvas { it.restore() }

    if (showNames) {
        val textSize = m * 0.03f
        for (pc in 0 until 12) {
            if (!look.sharps && isSharp(pc)) continue
            val row = if (look.sharps) pc * 3 else NATURALS.indexOf(pc)
            val y = top + h - (row + 0.5f) / rows * h
            val name = look.name(pc) ?: continue
            noteLabel(
                name,
                left - m * 0.018f,
                y,
                textSize,
                look.colors[pc].copy(alpha = if (isSharp(pc)) 0.55f else 1f),
                android.graphics.Paint.Align.RIGHT,
            )
        }
    }
}

// ---- Rueda de notas

/**
 * Rueda de notas: las notas en círculo de quintas (Do arriba, Sol a la derecha…), que crecen y
 * brillan cuando suenan, con una línea desde el centro. El centro mezcla los colores de lo que
 * suena: un acorde consonante da un color vivo; uno disonante, grisáceo.
 */
private fun DrawScope.wheel(
    f: VizFrame,
    look: NoteLook,
) {
    val m = min(size.width, size.height)
    val u = m / 540f
    val cx = center.x
    val cy = center.y + 8f * u
    val rad = 168f * u
    notes12(f.notes, noteTmp)
    look.fold(noteTmp, noteVals)
    val v = noteVals
    val order = look.order
    val n = order.size

    drawCircle(Color.White.copy(alpha = 0.08f), radius = rad, center = Offset(cx, cy), style = Stroke(1.5f * u))
    val (mix, total) = mixNotes(v, look)
    val energy = min(1f, total / 3.2f)
    // Centro con el color de lo que suena.
    val cr = (60f + energy * 70f) * u * 1.8f
    drawCircle(
        Brush.radialGradient(
            0f to mix.copy(alpha = 0.85f * energy + 0.1f),
            0.45f to mix.copy(alpha = 0.35f * energy),
            1f to mix.copy(alpha = 0f),
            center = Offset(cx, cy),
            radius = cr,
        ),
        radius = cr,
        center = Offset(cx, cy),
        blendMode = BlendMode.Plus,
    )
    for (i in 0 until n) {
        val pc = order[i]
        val x = v[pc]
        if (x < 0.08f) continue
        val a = TWO_PI * i / n - PI.toFloat() / 2f
        val end = Offset(cx + cos(a) * rad, cy + sin(a) * rad)
        val c = look.colors[pc]
        drawLine(
            Brush.linearGradient(listOf(c.copy(alpha = 0f), c.copy(alpha = x * 0.55f)), start = Offset(cx, cy), end = end),
            Offset(cx, cy),
            end,
            strokeWidth = (2f + x * 6f) * u,
            blendMode = BlendMode.Plus,
        )
    }
    for (i in 0 until n) {
        val pc = order[i]
        val x = v[pc]
        val a = TWO_PI * i / n - PI.toFloat() / 2f
        val p = Offset(cx + cos(a) * rad, cy + sin(a) * rad)
        val c = look.colors[pc]
        val r = (12f + x * 34f) * u * 2.4f
        drawCircle(
            Brush.radialGradient(
                0f to c.copy(alpha = 0.25f + x * 0.75f),
                0.35f to c.copy(alpha = 0.12f + x * 0.45f),
                1f to c.copy(alpha = 0f),
                center = p,
                radius = r,
            ),
            radius = r,
            center = p,
            blendMode = BlendMode.Plus,
        )
    }
    for (i in 0 until n) {
        val pc = order[i]
        val x = v[pc]
        val a = TWO_PI * i / n - PI.toFloat() / 2f
        val c = look.colors[pc]
        val dot = lerp(c, Color.White, 0.65f * min(1f, x * 1.3f))
        drawCircle(lerp(c.copy(alpha = 1f), dot, 0.5f), radius = (5f + x * 7f) * u, center = Offset(cx + cos(a) * rad, cy + sin(a) * rad))
        val name = look.name(pc) ?: continue
        noteLabel(name, cx + cos(a) * (rad + 42f * u), cy + sin(a) * (rad + 42f * u), (12f + x * 4f) * u * 1.15f, Color.White.copy(alpha = 0.35f + x * 0.65f))
    }
}

// ---- Prisma de notas

/**
 * Prisma de notas: como el Prisma, pero cada nota es un foco de luz alrededor de la bola (en
 * círculo de quintas, girando muy despacio) que se enciende cuando suena; así cada acorde pinta
 * la luz de otro color. El resplandor de fondo toma el color del "tono" de la canción
 * ([VizFrame.key]: las notas de los últimos ~6 s). Partículas del color de la nota más cercana.
 */
private fun DrawScope.notePrism(
    f: VizFrame,
    time: Float,
    look: NoteLook,
) {
    val m = min(size.width, size.height)
    val r0 = m * 0.27f * (1f + 0.07f * f.beat)
    val out = m / 2f
    var slowBass = 0f
    for (i in 0 until 8) slowBass += f.slow[i]
    slowBass /= 8f
    val kick = (f.energy - slowBass).coerceAtLeast(0f)
    val bass = min(1.35f, min(1.3f, f.energy * 1.15f + kick * 1.6f) * 0.75f + f.beat * 0.55f)

    notes12(f.notes, noteTmp)
    look.fold(noteTmp, noteVals)
    val v = noteVals
    val order = look.order
    val n = order.size
    val angles = FloatArray(n) { i -> TWO_PI * i / n - PI.toFloat() / 2f + time * 0.06f }
    val sigma = if (n == 12) 0.34f else 0.5f
    // Color del tono de la canción.
    look.fold(f.key, noteTmp)
    val keyColor = mixNotes(noteTmp, look).first

    drawIntoCanvas { it.saveLayer(Rect(center.x - out, center.y - out, center.x + out, center.y + out), Paint()) }
    // 0) Resplandor del color de la canción.
    drawCircle(
        Brush.radialGradient(
            0f to keyColor.copy(alpha = 0.55f),
            r0 / out to keyColor.copy(alpha = 0.55f),
            1f to keyColor.copy(alpha = 0f),
            center = center,
            radius = out,
        ),
        radius = out,
    )
    // 1) Anillo: cada punto mezcla las notas cercanas, pesando por lo fuerte que suenan.
    val steps = 120
    val ring =
        Array(steps + 1) { j ->
            val a = TWO_PI * j / steps
            var ws = 0f
            var r = 0f
            var g = 0f
            var b = 0f
            var p = 0f
            for (i in 0 until n) {
                val pc = order[i]
                val d = abs(((a - angles[i]) % TWO_PI + 3f * PI.toFloat()) % TWO_PI - PI.toFloat())
                val w = exp(-(d / sigma) * (d / sigma)) * (0.05f + v[pc]) + 1e-6f
                val c = look.colors[pc]
                ws += w
                r += c.red * w
                g += c.green * w
                b += c.blue * w
                p += (0.12f + v[pc] * 0.95f) * w
            }
            val mixed = lerp(Color(r / ws, g / ws, b / ws), keyColor, 0.15f)
            j / steps.toFloat() to mixed.copy(alpha = (p / ws * 1.05f).coerceIn(0f, 1f))
        }
    drawCircle(Brush.sweepGradient(*ring, center = center), radius = out)
    // 2) Focos de las notas que suenan.
    for (i in 0 until n) {
        val pc = order[i]
        val x = v[pc]
        if (x < 0.04f) continue
        val c = look.colors[pc]
        val p = Offset(center.x + cos(angles[i]) * r0 * 0.8f, center.y + sin(angles[i]) * r0 * 0.8f)
        val reach = r0 * (0.45f + x * 0.75f)
        drawCircle(
            Brush.radialGradient(
                0f to lerp(c, Color.White, 0.12f).copy(alpha = x * 0.7f),
                0.45f to c.copy(alpha = x * 0.45f),
                1f to c.copy(alpha = 0f),
                center = p,
                radius = reach,
            ),
            radius = reach,
            center = p,
            blendMode = BlendMode.Plus,
        )
    }
    // 3) Filo blanco que destella con el bombo.
    val edge = r0 * 1.2f
    val edgeA = (0.5f + bass * 0.3f).coerceAtMost(1f)
    drawCircle(
        Brush.radialGradient(
            0f to Color.White.copy(alpha = edgeA),
            r0 / edge to Color.White.copy(alpha = edgeA),
            (r0 * 1.06f) / edge to Color.White.copy(alpha = 0.12f),
            1f to Color.White.copy(alpha = 0f),
            center = center,
            radius = edge,
        ),
        radius = edge,
        blendMode = BlendMode.Plus,
    )
    // 4) Máscara: fuerte pegada al disco y se apaga suave hasta el fondo.
    val l1 = r0 * 0.05f
    val l2 = r0 * (0.2f + bass * 0.2f)
    val l3 = r0 * (0.55f + bass * 0.35f)
    val l4 = r0 * (1.4f + bass * 0.5f)
    val maskSteps = 40
    val mask = ArrayList<Pair<Float, Color>>(maskSteps + 2)
    mask += 0f to Color.Black
    for (k in 0..maskSteps) {
        val x = (k / maskSteps.toFloat()).pow(1.5f)
        val d = x * (out - r0)
        val fade = (1f - x * x).let { it * it }
        val light =
            (0.9f * exp(-d / l1) + (0.6f + bass * 0.3f) * exp(-d / l2) + (0.34f + bass * 0.18f) * exp(-d / l3) + 0.2f * exp(-d / l4))
                .coerceAtMost(1f) * fade
        mask += (r0 + d) / out to Color.Black.copy(alpha = light)
    }
    drawCircle(Brush.radialGradient(*mask.toTypedArray(), center = center, radius = out), radius = out, blendMode = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }

    particles3d(r0, f) { a ->
        var best = order[0]
        var bestW = -1f
        for (i in 0 until n) {
            val d = abs(((a - angles[i]) % TWO_PI + 3f * PI.toFloat()) % TWO_PI - PI.toFloat())
            val w = (0.05f + v[order[i]]) * exp(-(d / 0.6f) * (d / 0.6f))
            if (w > bestW) {
                bestW = w
                best = order[i]
            }
        }
        lerp(look.colors[best], Color.White, 0.25f)
    }
    drawCircle(Color(0xFF020306), radius = r0)
}
