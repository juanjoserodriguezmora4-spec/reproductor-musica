package com.bismopower.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bismopower.app.player.PlayerConnection
import com.bismopower.app.player.PlayerUiState
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.LocalVisualStyle
import com.bismopower.app.ui.theme.T
import com.bismopower.app.ui.theme.VisualStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

data class Tab(
    val label: String,
    val icon: ImageVector,
)

val TABS =
    listOf(
        Tab("Biblioteca", BI.Music),
        Tab("Listas", BI.ListMusic),
        Tab("Ecualizador", BI.Sliders),
        Tab("Ajustes", BI.Gear),
    )

/** Barra de navegación inferior flotante de vidrio (cápsula 100 % redondeada en Liquid Glass). */
@Composable
fun BottomNav(
    current: Int,
    onSelect: (Int) -> Unit,
) {
    val c = LocalBismo.current
    val liquid = LocalVisualStyle.current == VisualStyle.LIQUID
    FloatingGlass(
        shape = if (liquid) CircleShape else Corners.bar,
        cornerDp = if (liquid) 36.dp else 26.dp,
        modifier =
            Modifier
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .fillMaxWidth(),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = if (liquid) 6.dp else 6.dp, vertical = 6.dp),
        ) {
            val slotW = maxWidth / TABS.size
            val slideIdx by animateFloatAsState(
                targetValue = current.toFloat(),
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 420f),
                label = "navSlide",
            )
            if (liquid) {
                // Cápsula de vidrio interior que se desliza suavemente al cambiar de pestaña.
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(vertical = 0.dp),
                ) {
                    Box(
                        Modifier
                            .offset(x = slotW * slideIdx)
                            .width(slotW)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(liquidActivePillBrush(c.dark, c.accent), CircleShape)
                            .border(1.dp, liquidFresnelRim(c.dark, c.accent), CircleShape),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
            ) {
                TABS.forEachIndexed { i, t ->
                    val on = current == i
                    val tint by animateColorAsState(
                        targetValue =
                            when {
                                liquid && on -> c.text
                                on -> c.accent
                                else -> c.muted
                            },
                        label = "tab",
                    )
                    val itemShape = if (liquid) CircleShape else Corners.button
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(itemShape)
                            .background(if (!liquid && on) c.accentSoft else Color.Transparent)
                            .clickable { onSelect(i) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(t.icon, t.label, tint = tint, modifier = Modifier.size(22.dp))
                        Text(t.label, style = T.tiny, color = tint, maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * Mini reproductor de vidrio que flota encima de la barra inferior.
 *
 * Gestos: tocar o deslizar hacia arriba = abrir el reproductor;
 * deslizar a la izquierda / derecha = siguiente / anterior (la tarjeta sigue al dedo).
 */
@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    connection: PlayerConnection,
    onOpen: () -> Unit,
) {
    val c = LocalBismo.current
    val scope = rememberCoroutineScope()
    val s by rememberUpdatedState(state)
    val open by rememberUpdatedState(onOpen)
    var position by remember { mutableLongStateOf(0L) }
    val dragX = remember { Animatable(0f) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(state.currentId, state.isPlaying, state.durationMs) {
        position = connection.position()
        while (state.isPlaying) {
            delay(1000)
            position = connection.position()
        }
    }

    /** La tarjeta sale hacia un lado, cambia la canción y vuelve a entrar por el otro. */
    fun swipeTo(dir: Int) =
        scope.launch {
            dragX.animateTo(-dir * widthPx, tween(150))
            if (dir > 0) connection.nextTrack() else connection.previousTrack()
            dragX.snapTo(dir * widthPx * 0.6f)
            dragX.animateTo(0f, spring(dampingRatio = 0.75f, stiffness = 420f))
        }

    val liquid = LocalVisualStyle.current == VisualStyle.LIQUID
    FloatingGlass(
        shape = if (liquid) CircleShape else Corners.card,
        cornerDp = if (liquid) 34.dp else 20.dp,
        modifier =
            Modifier
                .padding(horizontal = 14.dp)
                .fillMaxWidth()
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .graphicsLayer {
                    translationX = dragX.value
                    alpha = 1f - (abs(dragX.value) / widthPx).coerceIn(0f, 1f) * 0.7f
                },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                var axis = 0
                var totalY = 0f
                detectDragGestures(
                    onDragStart = {
                        axis = 0
                        totalY = 0f
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        if (axis == 0) axis = if (abs(amount.x) >= abs(amount.y)) 1 else 2
                        if (axis == 1) {
                            val towardNext = dragX.value + amount.x < 0f
                            val free = if (towardNext) s.hasNext else s.hasPrevious
                            scope.launch { dragX.snapTo(dragX.value + amount.x * if (free) 1f else 0.25f) }
                        } else {
                            totalY += amount.y
                        }
                    },
                    onDragEnd = {
                        if (axis == 1) {
                            val threshold = widthPx * 0.3f
                            when {
                                dragX.value < -threshold && s.hasNext -> swipeTo(1)
                                dragX.value > threshold && s.hasPrevious -> swipeTo(-1)
                                else -> scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 500f)) }
                            }
                        } else if (axis == 2 && totalY < -24.dp.toPx()) {
                            open()
                        }
                    },
                    onDragCancel = { scope.launch { dragX.animateTo(0f) } },
                )
            }.clickable { onOpen() }
            .padding(horizontal = if (liquid) 14.dp else 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(state.artwork, state.artKey, Modifier.size(40.dp), corner = 10.dp, icon = BI.Music)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(state.title, style = T.small, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (state.artist.isNotBlank()) {
                    Text(state.artist, style = T.tiny, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(
                if (state.isPlaying) BI.Pause else BI.Play,
                if (state.isPlaying) "Pausar" else "Reproducir",
                tint = c.text,
                modifier =
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { connection.toggle() }
                        .padding(8.dp),
            )
            Icon(
                BI.Next,
                "Siguiente",
                tint = c.text,
                modifier =
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { connection.next() }
                        .padding(9.dp),
            )
        }
        val fraction = if (state.durationMs > 0) position.toFloat() / state.durationMs else 0f
        ProgressLine(
            fraction,
            c.accent,
            Modifier.padding(top = 6.dp, start = if (liquid) 10.dp else 0.dp, end = if (liquid) 10.dp else 0.dp),
            height = if (liquid) 2.5.dp else 3.dp,
        )
        }
    }
}
