package com.bismopower.app.ui.common

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.LocalSolid
import com.bismopower.app.ui.theme.LocalVisualStyle
import com.bismopower.app.ui.theme.VisualStyle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** Esquinas del sistema de diseño. */
object Corners {
    val card = RoundedCornerShape(20.dp)
    val button = RoundedCornerShape(14.dp)
    val bar = RoundedCornerShape(26.dp)
}

/** Lo que hay detrás de las barras flotantes; los paneles con `blur = true` lo desenfocan. */
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }

/**
 * Contenedor para barras flotantes (barra inferior, mini reproductor, barra de selección).
 *
 * En [VisualStyle.LIQUID] (Android 13+) separa el fondo óptico en su propia capa con el shader AGSL
 * de lente convexa: así curva y refracta en tiempo real las filas y ondas que pasan por debajo en
 * los bordes redondeados, manteniendo los íconos y textos de adelante totalmente nítidos.
 */
@Composable
fun FloatingGlass(
    shape: Shape = Corners.bar,
    cornerDp: Dp = 26.dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val style = LocalVisualStyle.current
    val solid = LocalSolid.current
    val haze = LocalHaze.current
    if (style != VisualStyle.LIQUID || solid || haze == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Box(modifier.glass(shape, strong = true, blur = true), content = content)
        return
    }
    val c = LocalBismo.current
    val dark = c.dark
    val contour = if (dark) Color.Black.copy(alpha = 0.50f) else Color(0xFF121826).copy(alpha = 0.11f)
    Box(
        modifier
            .shadow(
                if (dark) 10.dp else 12.dp,
                shape,
                ambientColor = if (dark) Color.Black else SHADOW,
                spotColor = if (dark) Color.Black else SHADOW,
            ).outerLine(shape, contour, if (dark) 1.dp else 0.6.dp),
    ) {
        LiquidRefractiveBackdrop(shape = shape, cornerDp = cornerDp, haze = haze)
        content()
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun BoxScope.LiquidRefractiveBackdrop(
    shape: Shape,
    cornerDp: Dp,
    haze: HazeState,
) {
    val c = LocalBismo.current
    val dark = c.dark
    val cornerPx = with(LocalDensity.current) { cornerDp.toPx() }
    val shader = remember { LiquidAgsl.createShader() }
    // Fase fluida continua para la refracción líquida en los biseles curvos.
    val fluid = rememberInfiniteTransition(label = "liquidFluid")
    val phase by
        fluid.animateFloat(
            initialValue = 0f,
            targetValue = 6.2831855f,
            animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
            label = "liquidPhase",
        )
    // Cristal húmedo muy transparente (oscuro y claro): deja ver y curvar las letras y portadas de atrás.
    val fill = if (dark) Color(0x08FFFFFF) else Color(0x1EFFFFFF)

    Box(
        Modifier
            .matchParentSize()
            .clip(shape)
            .then(
                if (shader != null) {
                    Modifier.graphicsLayer {
                        clip = true
                        this.shape = shape
                        if (size.width > 2f && size.height > 2f) {
                            shader.setFloatUniform("resolution", size.width, size.height)
                            shader.setFloatUniform("corner", cornerPx)
                            shader.setFloatUniform("tint", c.accent.red, c.accent.green, c.accent.blue)
                            shader.setFloatUniform("phase", phase)
                            renderEffect = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
                        }
                    }
                } else {
                    Modifier
                },
            ).hazeEffect(
                haze,
                HazeStyle(
                    backgroundColor = c.bg,
                    tints = listOf(HazeTint(fill)),
                    blurRadius = 3.5.dp,
                    noiseFactor = 0f,
                ),
            ),
    )
    // Labio fino de cristal y filo especular alrededor de la cápsula (centro 100 % limpio).
    Box(
        Modifier
            .matchParentSize()
            .clip(shape)
            .background(liquidMeniscusBrush(dark), shape)
            .border(1.15.dp, liquidFresnelRim(dark, c.accent), shape),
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
            if (blur) return floatingLiquidGlass(shape, shadow, solid, haze)
            if (solid) {
                return this
                    .clip(shape)
                    .background(c.solid, shape)
                    .border(1.dp, c.border, shape)
            }
            val base =
                this
                    .then(
                        if (shadow) {
                            Modifier.shadow(
                                if (c.dark) 6.dp else 8.dp,
                                shape,
                                ambientColor = if (c.dark) Color.Black.copy(alpha = 0.6f) else SHADOW,
                                spotColor = if (c.dark) Color.Black.copy(alpha = 0.6f) else SHADOW,
                            )
                        } else {
                            Modifier
                        },
                    ).clip(shape)
            return base
                .background(liquidCardBrush(c.dark, strong, c.accent), shape)
                .border(1.1.dp, liquidFresnelRim(c.dark, c.accent), shape)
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
    val fill = if (dark) Color(0x08FFFFFF) else Color(0x28FFFFFF)
    val contour = if (dark) Color.Black.copy(alpha = 0.45f) else Color(0xFF121826).copy(alpha = 0.10f)
    val base =
        this
            .then(
                if (shadow) {
                    Modifier.shadow(if (dark) 10.dp else 12.dp, shape, ambientColor = if (dark) Color.Black else SHADOW, spotColor = if (dark) Color.Black else SHADOW)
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
                    blurRadius = 3.5.dp,
                    noiseFactor = 0f,
                ),
            )
        } else {
            base.background(c.solid, shape)
        }
    return filled
        .background(liquidMeniscusBrush(dark), shape)
        .border(1.15.dp, liquidFresnelRim(dark, c.accent), shape)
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

/** Relleno muy transparente para tarjetas y cápsulas Liquid Glass (sin opacar el fondo). */
internal fun liquidCardBrush(
    dark: Boolean,
    strong: Boolean,
    accent: Color,
): Brush =
    if (dark) {
        val top = if (strong) 0.08f else 0.055f
        val mid = if (strong) 0.025f else 0.015f
        Brush.linearGradient(
            0f to Color.White.copy(alpha = top),
            0.50f to Color.White.copy(alpha = mid),
            1f to accent.copy(alpha = if (strong) 0.06f else 0.04f),
        )
    } else {
        val top = if (strong) 0.42f else 0.32f
        val mid = if (strong) 0.22f else 0.16f
        Brush.linearGradient(
            0f to Color.White.copy(alpha = top),
            0.55f to Color.White.copy(alpha = mid),
            1f to accent.copy(alpha = 0.07f),
        )
    }

/** Reflejo sutil solo en el labio superior e inferior de la cápsula; centro totalmente transparente. */
internal fun liquidMeniscusBrush(dark: Boolean): Brush =
    if (dark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.11f),
            0.18f to Color.Transparent,
            0.84f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.05f),
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.38f),
            0.20f to Color.Transparent,
            0.82f to Color.Transparent,
            1f to Color.White.copy(alpha = 0.20f),
        )
    }

/** Cápsula interior de vidrio líquido para la pestaña activa (desliza al ras dentro de la barra). */
internal fun liquidActivePillBrush(
    dark: Boolean,
    accent: Color,
): Brush =
    if (dark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.24f),
            0.45f to Color.White.copy(alpha = 0.10f),
            1f to accent.copy(alpha = 0.14f),
        )
    } else {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.88f),
            0.55f to Color.White.copy(alpha = 0.56f),
            1f to accent.copy(alpha = 0.12f),
        )
    }

/** Borde fino plateado-cristalino alrededor de las cápsulas Liquid Glass. */
internal fun liquidFresnelRim(
    dark: Boolean,
    accent: Color,
): Brush =
    if (dark) {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.56f),
            0.35f to Color.White.copy(alpha = 0.20f),
            0.70f to Color.White.copy(alpha = 0.16f),
            1f to Color.White.copy(alpha = 0.38f),
        )
    } else {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.95f),
            0.40f to Color.White.copy(alpha = 0.55f),
            0.75f to accent.copy(alpha = 0.22f),
            1f to Color.White.copy(alpha = 0.85f),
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
    val first = index == 0
    val last = index == count - 1
    val top = if (first) 20.dp else 0.dp
    val bottom = if (last) 20.dp else 0.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)

    val filled =
        if (style == VisualStyle.LIQUID && !solid) {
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
    val alpha =
        when {
            liquid && c.dark -> 0.56f
            liquid -> 0.98f
            c.dark -> 0.38f
            else -> 0.95f
        }
    Box(
        modifier
            .fillMaxSize()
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
                    val radius = 0.72f * w
                    val glow = c.accent.copy(alpha = if (c.dark) 0.22f else 0.26f)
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
        content = content,
    )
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

/**
 * Shader AGSL en GPU (Android 13+) que modela una cápsula de cristal líquido como lente convexa
 * mediante campo de distancia con signo (`sdRoundBox`), refractando el contenido en los biseles
 * curvos con dispersión cromática sutil y cáustica especular.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object LiquidAgsl {
    private const val SHADER_SRC =
        """
        uniform shader content;
        uniform float2 resolution;
        uniform float corner;
        uniform float3 tint;
        uniform float phase;

        float sdRoundBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + r;
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        half4 main(float2 fragCoord) {
            float2 halfSize = resolution * 0.5;
            float r = min(corner, min(halfSize.x, halfSize.y));
            float2 p = fragCoord - halfSize;

            float d = sdRoundBox(p, halfSize, r);
            float minHalf = min(halfSize.x, halfSize.y);
            // Bisel proporcional al tamaño de la cápsula (visible en pantallas 1080p/1440p de alta densidad).
            float bevel = minHalf * 0.88;
            float edge = smoothstep(-bevel, 0.0, d);
            float curve = edge * edge;

            float eps = 2.0;
            float dx = sdRoundBox(p + float2(eps, 0.0), halfSize, r) - sdRoundBox(p - float2(eps, 0.0), halfSize, r);
            float dy = sdRoundBox(p + float2(0.0, eps), halfSize, r) - sdRoundBox(p - float2(0.0, eps), halfSize, r);
            float2 normal = normalize(float2(dx, dy) + float2(0.0001, 0.0001));

            // Refracción líquida fluida y pronunciada tipo lente convexa con dispersión cromática RGB.
            float wave = sin(fragCoord.x * 0.016 + phase) * cos(fragCoord.y * 0.024 - phase * 0.7);
            float2 fluidRipple = float2(wave, cos(fragCoord.x * 0.014 - phase)) * (2.5 + curve * 7.0);

            float lensStrength = minHalf * 0.42;
            float2 shift = -normal * (curve * lensStrength) + fluidRipple;
            float2 disp = normal * (curve * 5.5);
            float2 minC = float2(1.0, 1.0);
            float2 maxC = max(resolution - 1.0, minC);

            half4 cR = content.eval(clamp(fragCoord + shift + disp, minC, maxC));
            half4 cG = content.eval(clamp(fragCoord + shift, minC, maxC));
            half4 cB = content.eval(clamp(fragCoord + shift - disp, minC, maxC));
            half3 col = half3(cR.r, cG.g, cB.b);

            float lightDir = dot(normal, normalize(float2(-0.65, -0.76)));
            float topSpec = max(lightDir, 0.0);
            float rimGlow = curve * curve;
            col += half3(1.0) * half(rimGlow * (0.09 + 0.24 * topSpec * topSpec));
            col += half3(tint) * half(rimGlow * (0.07 + 0.04 * (wave * 0.5 + 0.5)));

            return half4(col, cG.a);
        }
        """

    fun createShader(): RuntimeShader? = runCatching { RuntimeShader(SHADER_SRC) }.getOrNull()
}
