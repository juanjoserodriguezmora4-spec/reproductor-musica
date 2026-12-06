package com.bismopower.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import kotlin.math.roundToInt

/** Letras del índice, en el orden en que se muestran. "#" = números y símbolos. */
val INDEX_LETTERS: List<String> = ("ABCDEFGHIJKLMNOPQRSTUVWXYZ".map { it.toString() }) + "#"

private val LetterStyle = T.tiny.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)

/**
 * Índice A–Z a la derecha de una lista ordenada por nombre (como Poweramp). Tocar o arrastrar
 * sobre las letras llama a [onLetter]; mientras el dedo está encima sale una burbuja grande con la
 * letra a la izquierda. [current] es la letra de lo que se ve arriba de la lista (va en acento).
 */
@Composable
fun AlphabetIndex(
    current: String?,
    onLetter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalBismo.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val pick by rememberUpdatedState(onLetter)
    var heightPx by remember { mutableIntStateOf(1) }
    var touching by remember { mutableStateOf(false) }
    var touchY by remember { mutableFloatStateOf(0f) }
    var touched by remember { mutableStateOf<String?>(null) }

    fun at(y: Float) {
        touchY = y.coerceIn(0f, heightPx.toFloat())
        val i = (touchY / heightPx * INDEX_LETTERS.size).toInt().coerceIn(0, INDEX_LETTERS.lastIndex)
        val letter = INDEX_LETTERS[i]
        if (letter != touched) {
            touched = letter
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            pick(letter)
        }
    }

    Box(modifier.width(22.dp).fillMaxHeight()) {
        Column(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth()
                .onSizeChanged { heightPx = it.height.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        touching = true
                        touched = null
                        at(down.position.y)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) break
                            change.consume()
                            at(change.position.y)
                        }
                        touching = false
                    }
                },
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            INDEX_LETTERS.forEach { l ->
                val on = if (touching) l == touched else l == current
                Text(
                    l,
                    style = LetterStyle,
                    color = if (on) c.accent else c.muted.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        // Burbuja con la letra mientras se toca el índice.
        val letter = touched
        if (touching && letter != null) {
            val half = with(density) { 28.dp.toPx() }
            Box(
                Modifier
                    .offset { IntOffset(with(density) { (-66).dp.roundToPx() }, (touchY - half).roundToInt()) }
                    .size(56.dp)
                    .shadow(8.dp, CircleShape)
                    .background(c.accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(letter, style = T.big, color = c.onAccent)
            }
        }
    }
}
