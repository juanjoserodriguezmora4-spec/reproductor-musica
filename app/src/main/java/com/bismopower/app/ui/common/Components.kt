package com.bismopower.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bismopower.app.ui.theme.BismoColors
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.LocalReduceTransparency
import com.bismopower.app.ui.theme.LocalSolid
import com.bismopower.app.ui.theme.LocalVisualStyle
import com.bismopower.app.ui.theme.T
import com.bismopower.app.ui.theme.VisualStyle
import com.bismopower.app.ui.theme.blurSupported
import io.github.fletchmckee.liquid.liquid
import java.util.Locale

@Composable
fun Segmented(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalBismo.current
    val liquid = LocalVisualStyle.current == VisualStyle.LIQUID
    val outerShape = if (liquid) CircleShape else Corners.button
    val pillShape = if (liquid) CircleShape else RoundedCornerShape(10.dp)
    val count = options.size.coerceAtLeast(1)
    val slideIdx by animateFloatAsState(
        targetValue = selected.coerceIn(0, count - 1).toFloat(),
        animationSpec = spring(dampingRatio = 0.74f, stiffness = 440f),
        label = "segSlide",
    )
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .glass(outerShape, shadow = false)
            .padding(4.dp),
    ) {
        val slotW = maxWidth / count
        // Cápsula interior deslizante con física spring (vidrio líquido en Liquid Glass, sólida en el resto).
        Box(
            Modifier
                .matchParentSize(),
        ) {
            Box(
                Modifier
                    .offset(x = slotW * slideIdx)
                    .width(slotW)
                    .fillMaxHeight()
                    .clip(pillShape)
                    .then(
                        if (liquid) {
                            Modifier
                                .background(liquidActivePillBrush(c.dark, c.accent), pillShape)
                                .border(1.dp, liquidFresnelRim(c.dark, c.accent), pillShape)
                        } else {
                            Modifier.background(c.selected, pillShape)
                        },
                    ),
            )
        }
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                val labelColor by animateColorAsState(
                    targetValue = if (on) c.text else c.muted,
                    label = "segColor",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .clickable { onSelect(i) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = T.label, color = labelColor, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun IconChip(
    icon: ImageVector,
    onClick: () -> Unit,
    tint: Color? = null,
    size: Dp = 36.dp,
    description: String? = null,
) {
    val c = LocalBismo.current
    val shape = if (LocalVisualStyle.current == VisualStyle.LIQUID) CircleShape else RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(size)
            .glass(shape, strong = true, shadow = false)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint ?: c.text, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = LocalBismo.current
    val liquid = LocalVisualStyle.current == VisualStyle.LIQUID && !LocalSolid.current && enabled
    Row(
        modifier
            .clip(Corners.button)
            .background(if (enabled) c.accent else c.track)
            .then(
                if (liquid) {
                    Modifier
                        .background(
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.28f),
                                0.45f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.12f),
                            ),
                            Corners.button,
                        ).border(
                            1.dp,
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.65f),
                                1f to Color.White.copy(alpha = 0.15f),
                            ),
                            Corners.button,
                        )
                } else {
                    Modifier
                },
            ).clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = c.onAccent, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, style = T.label, color = if (enabled) c.onAccent else c.muted)
    }
}

@Composable
fun ProgressLine(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
) {
    val c = LocalBismo.current
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height))
            .background(c.track),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(height))
                .background(color),
        )
    }
}

@Composable
fun Badge(
    text: String,
    color: Color? = null,
) {
    val c = LocalBismo.current
    val col = color ?: c.accent
    Text(
        text,
        style = T.tiny,
        color = col,
        modifier =
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(col.copy(alpha = 0.14f))
                .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val c = LocalBismo.current
    Column(
        modifier
            .fillMaxWidth()
            .glass()
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(c.accentSoft),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = c.accent, modifier = Modifier.size(22.dp)) }
        Spacer(Modifier.height(12.dp))
        Text(title, style = T.title, color = c.text)
        Spacer(Modifier.height(4.dp))
        Text(text, style = T.small, color = c.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            PrimaryButton(action, onAction)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    title: String,
    subtitle: String,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    onClick: (() -> Unit)? = null,
    highlight: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
) {
    val c = LocalBismo.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (highlight) Modifier.nowPlaying(c) else Modifier)
            .then(if (selected) Modifier.background(c.accentSoft) else Modifier)
            .then(
                when {
                    onLongClick != null -> Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick)
                    onClick != null -> Modifier.clickable { onClick() }
                    else -> Modifier
                },
            )
            .padding(vertical = 7.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = T.title, color = if (highlight) c.accent else c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = T.tiny, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/**
 * Marca la fila de la canción que suena: en Liquid Glass usa una cápsula de cristal translúcido
 * con filo especular brillante; en el resto, un brillo suave del color de acento.
 */
@Composable
fun Modifier.nowPlaying(
    c: BismoColors,
    shape: Shape = RoundedCornerShape(12.dp),
): Modifier {
    val liquid = LocalVisualStyle.current == VisualStyle.LIQUID && !LocalReduceTransparency.current
    if (liquid) {
        val bgLiquid = LocalBgLiquid.current
        val base =
            if (blurSupported && bgLiquid != null) {
                this.liquid(bgLiquid) {
                    this.shape = shape
                    frost = 3.dp
                    refraction = 0.28f
                    curve = 0.30f
                    edge = 0.08f
                    dispersion = 0.03f
                    saturation = 1.25f
                    tint = c.accent.copy(alpha = if (c.dark) 0.14f else 0.12f)
                }
            } else {
                this.background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (c.dark) 0.18f else 0.34f),
                        0.35f to c.accent.copy(alpha = if (c.dark) 0.16f else 0.14f),
                        1f to c.accent.copy(alpha = if (c.dark) 0.08f else 0.06f),
                    ),
                    shape,
                ).border(2.dp, liquidInnerDepthRim(c.dark), shape)
            }
        return base.border(
            1.25.dp,
            Brush.linearGradient(
                0f to Color.White.copy(alpha = if (c.dark) 0.80f else 0.98f),
                0.45f to c.accent.copy(alpha = 0.65f),
                1f to Color.White.copy(alpha = if (c.dark) 0.55f else 0.90f),
            ),
            shape,
        )
    }
    return this
        .background(
            Brush.horizontalGradient(
                0f to c.accent.copy(alpha = if (c.dark) 0.26f else 0.18f),
                0.55f to c.accent.copy(alpha = if (c.dark) 0.10f else 0.07f),
                1f to c.accent.copy(alpha = if (c.dark) 0.05f else 0.03f),
            ),
            shape,
        ).border(
            1.5.dp,
            Brush.horizontalGradient(
                0f to c.accent,
                0.6f to c.accent.copy(alpha = 0.55f),
                1f to c.accent.copy(alpha = 0.22f),
            ),
            shape,
        )
}

/** Carátula pequeña de una fila; si es la canción que suena, encima va el ícono de ondas. */
@Composable
fun RowArt(
    playing: Boolean,
    corner: Dp,
    content: @Composable () -> Unit,
) {
    Box(contentAlignment = Alignment.Center) {
        content()
        if (playing) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(corner))
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(BI.Wave, "Sonando ahora", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
fun RadioDot(on: Boolean) {
    val c = LocalBismo.current
    Box(
        Modifier
            .size(18.dp)
            .clip(CircleShape)
            .border(if (on) 5.dp else 2.dp, if (on) c.accent else c.muted, CircleShape),
    )
}

private val es = Locale.forLanguageTag("es-CO")

fun fmtDuration(ms: Long): String {
    val sec = ms / 1000
    if (sec <= 0) return "0:00"
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) String.format(es, "%d:%02d:%02d", h, m, s) else String.format(es, "%d:%02d", m, s)
}

fun plural(
    n: Int,
    one: String,
    many: String,
): String = if (n == 1) "1 $one" else "$n $many"
