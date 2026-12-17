package com.bismopower.app.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bismopower.app.container
import com.bismopower.app.library.WAVEFORM_BARS
import com.bismopower.app.ui.common.fmtDuration
import com.bismopower.app.ui.theme.T
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Barra de progreso con la forma de onda real del archivo de audio ([com.bismopower.app.library.WaveformStore]).
 *
 * Mientras extrae una canción por primera vez muestra la línea base de puntos y despliega la onda
 * real apenas termina (~100 ms); en las siguientes reproducciones aparece al instante desde caché.
 *
 * Gestos: tocar en cualquier punto salta ahí; arrastrar muestra el tiempo en una burbuja
 * y salta al soltar.
 */
@Composable
fun WaveSeekBar(
    trackKey: Long?,
    fraction: Float,
    durationMs: Long,
    accent: Color,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    barHeight: Dp = 56.dp,
    onPreviewFraction: ((Float?) -> Unit)? = null,
) {
    val store = LocalContext.current.container.waveforms
    val density = LocalDensity.current
    val ink = LocalPlayerInk.current
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnPreview by rememberUpdatedState(onPreviewFraction)

    // Parte que falta por sonar: tenue sobre el fondo (blanca en oscuro, oscura en claro).
    val rest = ink.text.copy(alpha = if (ink.dark) 0.28f else 0.2f)
    val cached = remember(trackKey) { trackKey?.let { store[it] } }
    var heights by remember(trackKey) { mutableStateOf(cached) }
    var dragging by remember(trackKey) { mutableStateOf(false) }
    var dragFraction by remember(trackKey) { mutableFloatStateOf(0f) }
    val shown = if (dragging) dragFraction else fraction.coerceIn(0f, 1f)

    DisposableEffect(trackKey) {
        onDispose { currentOnPreview?.invoke(null) }
    }

    // Al cargar o cambiar de canción las barras crecen desde la línea central.
    val grow = remember { Animatable(0f) }
    LaunchedEffect(trackKey) {
        val fast = trackKey?.let { store[it] }
        if (fast != null) {
            heights = fast
            grow.snapTo(0f)
            grow.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
        } else if (trackKey != null) {
            heights = null
            grow.snapTo(0f)
            val real = store.getOrExtract(trackKey, durationMs)
            heights = real ?: fallbackWave(trackKey)
            grow.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        } else {
            heights = fallbackWave(null)
            grow.snapTo(1f)
        }
    }

    // Mientras se arrastra la onda se hace un poco más alta, para que se note qué se está tocando.
    val lift by animateFloatAsState(if (dragging) 1.15f else 1f, tween(160), label = "lift")

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widthPx = with(density) { maxWidth.toPx() }
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
                .padding(top = 10.dp, bottom = 2.dp)
                .pointerInput(Unit) {
                    detectTapGestures { pos -> currentOnSeek((pos.x / size.width).coerceIn(0f, 1f)) }
                }.pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { pos ->
                            val f = (pos.x / size.width).coerceIn(0f, 1f)
                            dragging = true
                            dragFraction = f
                            currentOnPreview?.invoke(f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val f = (change.position.x / size.width).coerceIn(0f, 1f)
                            dragFraction = f
                            currentOnPreview?.invoke(f)
                        },
                        onDragEnd = {
                            val f = dragFraction
                            dragging = false
                            currentOnPreview?.invoke(null)
                            currentOnSeek(f)
                        },
                        onDragCancel = {
                            dragging = false
                            currentOnPreview?.invoke(null)
                        },
                    )
                },
        ) {
            val gap = 2.5.dp.toPx()
            val barW = ((size.width - gap * (WAVEFORM_BARS - 1)) / WAVEFORM_BARS).coerceAtLeast(1.5f)
            val mid = size.height / 2f
            val played = shown * size.width
            val bars = heights
            for (i in 0 until WAVEFORM_BARS) {
                val x = i * (barW + gap)
                val target = bars?.getOrElse(i) { 0.1f } ?: 0f
                val h = (target * size.height * grow.value * lift).coerceAtLeast(barW)
                val color =
                    when {
                        x + barW <= played -> accent
                        x < played -> lerpColor(rest, accent, (played - x) / barW)
                        else -> rest
                    }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, mid - h / 2f),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }

        // Burbuja con el tiempo mientras se arrastra.
        if (dragging) {
            val bubbleW = with(density) { 64.dp.toPx() }
            val x = (dragFraction * widthPx - bubbleW / 2f).coerceIn(0f, widthPx - bubbleW)
            Box(
                Modifier
                    .offset { IntOffset(x.roundToInt(), with(density) { (-14).dp.roundToPx() }) }
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(fmtDuration((dragFraction * durationMs).toLong()), style = T.label, color = ink.onAccent)
            }
        }
    }
}

private fun lerpColor(
    a: Color,
    b: Color,
    t: Float,
): Color = androidx.compose.ui.graphics.lerp(a, b, t.coerceIn(0f, 1f))

/** Respaldo solo cuando el archivo no pudo decodificarse. */
private fun fallbackWave(key: Long?): FloatArray {
    val r = Random(key ?: 7L)
    val raw = FloatArray(WAVEFORM_BARS) { 0.25f + r.nextFloat() * 0.75f }
    return FloatArray(WAVEFORM_BARS) { i ->
        val prev = raw[(i - 1).coerceAtLeast(0)]
        val next = raw[(i + 1).coerceAtMost(WAVEFORM_BARS - 1)]
        val smooth = (prev + raw[i] * 2f + next) / 4f
        val edge = (minOf(i, WAVEFORM_BARS - 1 - i) / 6f).coerceAtMost(1f)
        (smooth * (0.45f + 0.55f * edge)).coerceIn(0.12f, 1f)
    }
}
