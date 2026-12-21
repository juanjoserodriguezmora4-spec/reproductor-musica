package com.bismopower.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.LocalReduceTransparency
import com.bismopower.app.ui.theme.LocalSolid
import com.bismopower.app.ui.theme.LocalVisualStyle
import com.bismopower.app.ui.theme.VisualStyle
import com.bismopower.app.ui.theme.blurSupported
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.liquid
import io.github.fletchmckee.liquid.rememberLiquidState

/** Esquinas del sistema de diseño. */
object Corners {
    val card = RoundedCornerShape(20.dp)
    val button = RoundedCornerShape(14.dp)
    val bar = RoundedCornerShape(26.dp)
}

/** Lo que hay detrás de las barras flotantes; los paneles con `blur = true` lo desenfocan. */
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }

/** Fuente de píxeles de toda la pantalla para la refracción Liquid Glass de las barras flotantes. */
val LocalLiquid = staticCompositionLocalOf<LiquidState?> { null }

/** Fuente de píxeles del fondo aurora para tarjetas (Álbumes, Artistas, Carpetas, Ajustes y pestañas). */
val LocalBgLiquid = staticCompositionLocalOf<LiquidState?> { null }

/**
 * Contenedor para barras flotantes (barra inferior, mini reproductor, barra de selección).
 * En [VisualStyle.LIQUID] aplica refracción real de lente convexa con dispersión cromática
 * usando `io.github.fletchmckee.liquid` sobre toda la pantalla que se desliza por debajo.
 */
@Composable
fun FloatingGlass(
    shape: Shape = Corners.bar,
    cornerDp: Dp = 26.dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val style = LocalVisualStyle.current
    val reduceTransparency = LocalReduceTransparency.current
    val liquidState = LocalLiquid.current
    if (style != VisualStyle.LIQUID || reduceTransparency) {
        Box(modifier.glass(shape, strong = true, blur = true), content = content)
        return
    }
    val c = LocalBismo.current
    val dark = c.dark
    if (blurSupported && liquidState != null) {
        val tintColor = if (dark) Color(0x10080C18) else Color(0x14FFFFFF)
        Box(
            modifier
                .liquid(liquidState) {
                    this.shape = shape
                    frost = 2.5.dp
                    refraction = 0.42f
                    curve = 0.48f
                    edge = 0.09f
                    dispersion = 0.05f
                    saturation = 1.25f
                    contrast = 1.05f
                    tint = tintColor
                }.background(liquidMeniscusBrush(dark), shape)
                .border(1.2.dp, liquidFresnelRim(dark, c.accent), shape),
            content = content,
        )
        return
    }
    // Android 8–11 (ej. EMUI 12 / Android 10): cristal líquido 3D translúcido puro en Compose.
    val baseFill = if (dark) Color(0x52080C18) else Color(0x4DFFFFFF)
    Box(
        modifier
            .clip(shape)
            .background(baseFill, shape)
            .background(liquidMeniscusBrush(dark), shape)
            .border(2.2.dp, liquidInnerDepthRim(dark), shape)
            .border(1.3.dp, liquidFresnelRim(dark, c.accent), shape),
        content = content,
    )
}

/**
 * Panel adaptable al [VisualStyle] elegido:
 * - [VisualStyle.BRUMA]: vidrio esmerilado clásico con borde uniforme.
 * - [VisualStyle.LIQUID]: cristal translúcido con reflejo diagonal Fresnel y cáustica del acento.
 * - [VisualStyle.MINIMAL]: superficie mate plana sin sombras ni brillos, con línea fina de 1 dp.
 * - [VisualStyle.OLED]: obsidiana casi negra sobre fondo #000000 con filo sutil de 1 dp.
 */
@Composable
fun Modifier.glass(
    shape: Shape = Corners.card,
    strong: Boolean = false,
    blur: Boolean = false,
    shadow: Boolean = true,
): Modifier {
    val c = LocalBismo.current
    val style = LocalVisualStyle.current
    val solid = LocalSolid.current
    val reduceTransparency = LocalReduceTransparency.current
    val haze = LocalHaze.current

    when (style) {
        VisualStyle.MINIMAL -> {
            val fill = if (strong) c.glassStrong else c.glass
            return this
                .clip(shape)
                .background(fill, shape)
                .border(1.dp, c.border, shape)
        }
        VisualStyle.OLED -> {
            val fill = if (blur) Color(0xFF050507) else if (strong) c.glassStrong else c.glass
            val rim = if (strong || blur) c.accent.copy(alpha = 0.28f) else c.border
            return this
                .clip(shape)
                .background(fill, shape)
                .border(1.dp, rim, shape)
        }
        VisualStyle.LIQUID -> {
            if (reduceTransparency) {
                return this
                    .clip(shape)
                    .background(c.solid, shape)
                    .border(1.dp, c.border, shape)
            }
            val source = if (blur) LocalLiquid.current else LocalBgLiquid.current
            if (blurSupported && source != null) {
                val tintColor =
                    if (c.dark) {
                        if (strong) Color(0x14080C18) else Color(0x0E080C18)
                    } else {
                        if (strong) Color(0x18FFFFFF) else Color(0x12FFFFFF)
                    }
                return this
                    .liquid(source) {
                        this.shape = shape
                        frost = if (blur) 2.5.dp else 4.dp
                        refraction = if (blur) 0.42f else 0.28f
                        curve = if (blur) 0.48f else 0.30f
                        edge = if (blur) 0.09f else 0.07f
                        dispersion = if (blur) 0.05f else 0.03f
                        saturation = 1.2f
                        tint = tintColor
                    }.background(liquidMeniscusBrush(c.dark), shape)
                    .border(1.15.dp, liquidFresnelRim(c.dark, c.accent), shape)
            }
            return this
                .clip(shape)
                .background(liquidCardBrush(c.dark, strong, c.accent), shape)
                .background(liquidMeniscusBrush(c.dark), shape)
                .border(2.dp, liquidInnerDepthRim(c.dark), shape)
                .border(1.25.dp, liquidFresnelRim(c.dark, c.accent), shape)
        }
        VisualStyle.BRUMA -> {
            if (blur) return floatingGlass(shape, shadow, solid, haze)
            val tint =
                when {
                    solid -> c.solid
                    strong -> c.glassStrong
                    else -> c.glass
                }
            val base =
                this
                    .then(if (shadow) Modifier.shadow(if (c.dark) 0.dp else 6.dp, shape, ambientColor = SHADOW, spotColor = SHADOW) else Modifier)
                    .clip(shape)
            return base.background(tint, shape).border(1.dp, if (solid) c.track else c.border, shape)
        }
    }
}

/** Respaldo de barra flotante Liquid Glass cuando se usa mediante `Modifier.glass(blur = true)` (ej. Android 12). */
@Composable
private fun Modifier.floatingLiquidGlass(
    shape: Shape,
    shadow: Boolean,
    solid: Boolean,
    haze: HazeState?,
): Modifier {
    val c = LocalBismo.current
    val dark = c.dark
    val fill = if (dark) Color(0x06FFFFFF) else Color(0x0CFFFFFF)
    val contour = if (dark) Color.Black.copy(alpha = 0.60f) else Color(0xFF0F172A).copy(alpha = 0.20f)
    val base =
        this
            .then(
                if (shadow) {
                    Modifier.shadow(if (dark) 10.dp else 12.dp, shape, ambientColor = if (dark) Color.Black else Color(0x400F172A), spotColor = if (dark) Color.Black else Color(0x400F172A))
                } else {
                    Modifier
                },
            ).outerLine(shape, contour, if (dark) 1.dp else 0.8.dp)
            .clip(shape)
    val filled =
        if (!solid && haze != null) {
            base.hazeEffect(
                haze,
                HazeStyle(
                    backgroundColor = Color.Transparent,
                    tints = listOf(HazeTint(fill)),
                    blurRadius = 2.5.dp,
                    noiseFactor = 0f,
                ),
            )
        } else {
            base.background(c.solid, shape)
        }
    return filled
        .background(liquidMeniscusBrush(dark), shape)
        .border(2.2.dp, liquidInnerDepthRim(dark), shape)
        .border(1.25.dp, liquidFresnelRim(dark, c.accent), shape)
}

/**
 * Vidrio clásico Bruma de las barras flotantes (barra inferior, mini reproductor, barra de selección).
 */
@Composable
private fun Modifier.floatingGlass(
    shape: Shape,
    shadow: Boolean,
    solid: Boolean,
    haze: HazeState?,
): Modifier {
    val c = LocalBismo.current
    val dark = c.dark
    val fill = if (dark) Color(0x14FFFFFF) else Color(0x85FFFFFF)
    val sheen =
        if (dark) {
            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.10f), 0.55f to Color.Transparent)
        } else {
            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f), 0.55f to Color.Transparent)
        }
    val rim =
        if (dark) {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.42f),
                0.35f to Color.White.copy(alpha = 0.12f),
                0.65f to Color.White.copy(alpha = 0.05f),
                1f to Color.White.copy(alpha = 0.16f),
            )
        } else {
            Brush.verticalGradient(
                0f to Color.White,
                0.4f to Color.White.copy(alpha = 0.75f),
                0.75f to Color.White.copy(alpha = 0.35f),
                1f to Color.White.copy(alpha = 0.9f),
            )
        }
    val contour = if (dark) Color.Black.copy(alpha = 0.55f) else Color(0xFF121826).copy(alpha = 0.10f)
    val base =
        this
            .then(
                if (shadow) {
                    Modifier.shadow(if (dark) 6.dp else 8.dp, shape, ambientColor = if (dark) Color.Black else SHADOW, spotColor = if (dark) Color.Black else SHADOW)
                } else {
                    Modifier
                },
            ).outerLine(shape, contour, if (dark) 1.dp else 0.6.dp)
            .clip(shape)
    val filled =
        if (!solid && haze != null) {
            base.hazeEffect(
                haze,
                HazeStyle(
                    backgroundColor = c.bg,
                    tints = listOf(HazeTint(fill)),
                    blurRadius = 22.dp,
                    noiseFactor = 0f,
                ),
            )
        } else {
            base.background(c.solid, shape)
        }
    return filled.background(sheen, shape).border(1.dp, rim, shape)
}

/** Relleno cristalino muy transparente para tarjetas y cápsulas Liquid Glass (oscuro y claro). */
internal fun liquidCardBrush(
    dark: Boolean,
    strong: Boolean,
    accent: Color,
): Brush =
    if (dark) {
        val top = if (strong) 0.12f else 0.08f
        val mid = if (strong) 0.02f else 0.01f
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = top),
            0.22f to Color.White.copy(alpha = mid),
            0.82f to Color.Black.copy(alpha = 0.08f),
            1f to Color.White.copy(alpha = 0.07f),
        )
    } else {
        // En tema claro: centro casi transparente (10-14 %) para que no se vea blanco opaco, con brillo tubular arriba/abajo.
        val top = if (strong) 0.34f else 0.24f
        val mid = if (strong) 0.10f else 0.07f
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = top),
            0.22f to Color.White.copy(alpha = mid),
            0.80f to Color(0xFF0F172A).copy(alpha = 0.04f),
            1f to Color.White.copy(alpha = 0.22f),
        )
    }

/** Reflejo tubular muy sutil solo en el labio superior e inferior; centro 100 % transparente en claro y oscuro. */
internal fun liquidMeniscusBrush(dark: Boolean): Brush =
    if (dark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.16f),
            0.12f to Color.Transparent,
            0.88f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.10f),
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.24f),
            0.12f to Color.Transparent,
            0.88f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.14f),
        )
    }

/** Anillo interno de profundidad que da volumen 3D al vidrio (clave en tema claro para que el cristal destaque). */
internal fun liquidInnerDepthRim(dark: Boolean): Brush =
    if (dark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.20f),
            0.5f to Color.Black.copy(alpha = 0.22f),
            1f to Color.Black.copy(alpha = 0.42f),
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.45f),
            0.5f to Color(0xFF0F172A).copy(alpha = 0.14f),
            1f to Color(0xFF0F172A).copy(alpha = 0.24f),
        )
    }

/** Cápsula interior de vidrio líquido para la pestaña activa (desliza al ras dentro de la barra). */
internal fun liquidActivePillBrush(
    dark: Boolean,
    accent: Color,
): Brush =
    if (dark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.28f),
            0.45f to Color.White.copy(alpha = 0.10f),
            1f to accent.copy(alpha = 0.16f),
        )
    } else {
        // En tema claro: lente ahumada translúcida con reflejo superior (como el mockup Liquid Glass) para alto contraste.
        Brush.verticalGradient(
            0f to Color(0xFF0F172A).copy(alpha = 0.10f),
            0.45f to Color(0xFF0F172A).copy(alpha = 0.16f),
            1f to Color(0xFF0F172A).copy(alpha = 0.12f),
        )
    }

/** Borde fino plateado-cristalino alrededor de las cápsulas Liquid Glass. */
internal fun liquidFresnelRim(
    dark: Boolean,
    accent: Color,
): Brush =
    if (dark) {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.82f),
            0.32f to Color.White.copy(alpha = 0.24f),
            0.68f to Color.White.copy(alpha = 0.18f),
            1f to Color.White.copy(alpha = 0.65f),
        )
    } else {
        Brush.linearGradient(
            0f to Color.White,
            0.35f to Color.White.copy(alpha = 0.72f),
            0.70f to Color(0xFF0F172A).copy(alpha = 0.18f),
            1f to Color.White.copy(alpha = 0.95f),
        )
    }

/** Línea fina por FUERA de la forma (no tapa nada de lo de adentro). */
private fun Modifier.outerLine(
    shape: Shape,
    color: Color,
    width: Dp,
): Modifier =
    drawBehind {
        val w = width.toPx()
        val outline = shape.createOutline(Size(size.width + w, size.height + w), layoutDirection, this)
        translate(-w / 2f, -w / 2f) { drawOutline(outline, color, style = Stroke(w)) }
    }

private val SHADOW = Color(0x2E1B2440)

/**
 * Trozo de una tarjeta larga dentro de una lista perezosa: la fila [index] de [count].
 * Solo la primera y la última tienen esquinas, así las filas se ven como una sola tarjeta.
 */
@Composable
fun Modifier.glassSegment(
    index: Int,
    count: Int,
): Modifier {
    val c = LocalBismo.current
    val style = LocalVisualStyle.current
    val solid = LocalSolid.current
    val reduceTransparency = LocalReduceTransparency.current
    val first = index == 0
    val last = index == count - 1
    val top = if (first) 20.dp else 0.dp
    val bottom = if (last) 20.dp else 0.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)

    val bgLiquid = LocalBgLiquid.current
    val filled =
        if (style == VisualStyle.LIQUID && !reduceTransparency && blurSupported && bgLiquid != null) {
            this.liquid(bgLiquid) {
                this.shape = shape
                frost = 4.dp
                refraction = 0.20f
                curve = 0.22f
                edge = 0.05f
                dispersion = 0.02f
                saturation = 1.15f
                tint = if (c.dark) Color(0x10080C18) else Color(0x14FFFFFF)
            }
        } else if (style == VisualStyle.LIQUID && !reduceTransparency) {
            this.background(liquidCardBrush(c.dark, strong = false, accent = c.accent), shape)
        } else {
            this.background(if (solid) c.solid else c.glass, shape)
        }

    if (style == VisualStyle.BRUMA) return filled

    // En Minimalista, OLED Puro y Liquid Glass dibujamos el filo continuo exterior del grupo.
    val rimColor =
        when (style) {
            VisualStyle.LIQUID -> if (c.dark) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.85f)
            else -> c.border
        }
    return filled.segmentBorder(first = first, last = last, corner = 20.dp, color = rimColor)
}

/** Dibuja el borde exterior continuo de una fila perteneciente a una tarjeta agrupada. */
private fun Modifier.segmentBorder(
    first: Boolean,
    last: Boolean,
    corner: Dp,
    color: Color,
): Modifier =
    drawBehind {
        val stroke = 1.dp.toPx()
        val half = stroke / 2f
        val r = corner.toPx()
        when {
            first && last -> {
                val path =
                    Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(half, half, size.width - half, size.height - half),
                                cornerRadius = CornerRadius(r, r),
                            ),
                        )
                    }
                drawPath(path, color, style = Stroke(stroke))
            }
            first -> {
                clipRect(0f, 0f, size.width, size.height) {
                    val path =
                        Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(half, half, size.width - half, size.height + r + stroke),
                                    cornerRadius = CornerRadius(r, r),
                                ),
                            )
                        }
                    drawPath(path, color, style = Stroke(stroke))
                }
            }
            last -> {
                clipRect(0f, 0f, size.width, size.height) {
                    val path =
                        Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(half, -r - stroke, size.width - half, size.height - half),
                                    cornerRadius = CornerRadius(r, r),
                                ),
                            )
                        }
                    drawPath(path, color, style = Stroke(stroke))
                }
            }
            else -> {
                drawLine(color, Offset(half, 0f), Offset(half, size.height), stroke)
                drawLine(color, Offset(size.width - half, 0f), Offset(size.width - half, size.height), stroke)
            }
        }
    }

/**
 * Fondo de la app:
 * - En [VisualStyle.MINIMAL] y [VisualStyle.OLED] es plano puro (cero manchas, máximo contraste y ahorro).
 * - En [VisualStyle.LIQUID] añade una onda aurora central del color de acento para dar vida a la refracción.
 * - En [VisualStyle.BRUMA] mantiene las 4 manchas suaves de siempre.
 */
@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    seed: Int = 0,
    colors: List<Color>? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = LocalBismo.current
    val style = LocalVisualStyle.current
    val blobs = colors ?: c.blobs
    if (blobs.isEmpty()) {
        Box(
            modifier
                .fillMaxSize()
                .background(c.bg),
            content = content,
        )
        return
    }
    val liquid = style == VisualStyle.LIQUID
    val bgLiquid = rememberLiquidState()
    val alpha =
        when {
            liquid && c.dark -> 0.68f
            liquid -> 0.98f
            c.dark -> 0.38f
            else -> 0.95f
        }
    Box(modifier.fillMaxSize()) {
        // Capa de fondo aurora etiquetada como liquefiable: las tarjetas (Álbumes, Artistas, Carpetas, Ajustes)
        // refractan estos colores en vivo sin interferir con el contenido interactivo.
        Box(
            Modifier
                .fillMaxSize()
                .then(if (liquid) Modifier.liquefiable(bgLiquid) else Modifier)
                .background(c.bg)
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    SPOTS.forEachIndexed { i, (x, y, r) ->
                        val color = blobs[(i + seed) % blobs.size]
                        val center = Offset(x * w, y * h)
                        val radius = r * w
                        drawCircle(
                            brush =
                                Brush.radialGradient(
                                    colors = listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
                                    center = center,
                                    radius = radius,
                                ),
                            radius = radius,
                            center = center,
                        )
                    }
                    if (liquid) {
                        val center = Offset(0.52f * w, 0.56f * h)
                        val radius = 0.78f * w
                        val glow = c.accent.copy(alpha = if (c.dark) 0.28f else 0.32f)
                        drawCircle(
                            brush =
                                Brush.radialGradient(
                                    colors = listOf(glow, glow.copy(alpha = 0f)),
                                    center = center,
                                    radius = radius,
                                ),
                            radius = radius,
                            center = center,
                        )
                    }
                },
        )
        CompositionLocalProvider(LocalBgLiquid provides if (liquid) bgLiquid else null) {
            Box(Modifier.fillMaxSize(), content = content)
        }
    }
}

private val SPOTS =
    listOf(
        Triple(0.05f, 0.04f, 0.85f),
        Triple(1.02f, 0.30f, 0.80f),
        Triple(-0.05f, 0.72f, 0.75f),
        Triple(0.95f, 0.98f, 0.70f),
    )

/**
 * Degradado de respaldo cuando no hay carátula: siempre el mismo para el mismo nombre, pero
 * distinto entre nombres distintos (el tono sale del nombre, así hay cientos de combinaciones).
 */
fun gradientFor(key: String): List<Color> {
    val h = key.hashCode()
    val hue = ((h ushr 1) % 360).toFloat()
    val shift = 30f + ((h ushr 9) % 60)
    return listOf(
        Color.hsv(hue, 0.42f, 0.98f),
        Color.hsv((hue + shift) % 360f, 0.58f, 0.90f),
    )
}

/** Miniatura o carátula; si no hay imagen (o no carga) se ve el degradado. */
@Composable
fun Thumb(
    model: Any?,
    key: String,
    modifier: Modifier,
    corner: Dp = 12.dp,
    icon: ImageVector? = null,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(gradientFor(key))),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Icon(icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(18.dp))
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
