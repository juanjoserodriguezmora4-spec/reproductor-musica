package com.bismopower.app.ui.player

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.bismopower.app.ui.common.gradientFor
import com.bismopower.app.ui.theme.LocalBismo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Colores del reproductor sacados de la carátula: el acento de los controles y dos brillos para el fondo. */
@Immutable
data class PlayerColors(
    val accent: Color,
    val glowTop: Color,
    val glowBottom: Color,
)

/**
 * Colores fijos del reproductor según el tema: oscuro (fondo casi negro, texto blanco) o claro
 * (fondo claro, texto casi negro). El color de la canción va aparte, en [PlayerColors].
 */
@Immutable
data class PlayerInk(
    val dark: Boolean,
    /** Fondo base, debajo de la carátula desenfocada. */
    val bg: Color,
    /** Texto e íconos (las versiones tenues se sacan con alpha). */
    val text: Color,
    /** Velo encima de la carátula desenfocada (negro en oscuro, blanco en claro). */
    val veil: Color,
    /** Fondo de los botones redondos pequeños. */
    val chip: Color,
    /** Ícono encima del botón grande de reproducir (sobre el acento). */
    val onAccent: Color,
    /** Hoja de la cola y fila que se está arrastrando. */
    val sheet: Color,
    val lifted: Color,
)

val DarkInk =
    PlayerInk(
        dark = true,
        bg = Color(0xFF050507),
        text = Color.White,
        veil = Color.Black,
        chip = Color.White.copy(alpha = 0.1f),
        onAccent = Color(0xFF0B0F1A),
        sheet = Color(0xF2121622),
        lifted = Color(0xFF232A3B),
    )

val LightInk =
    PlayerInk(
        dark = false,
        bg = Color(0xFFEEF1F7),
        text = Color(0xFF121826),
        veil = Color.White,
        chip = Color(0xFF121826).copy(alpha = 0.07f),
        onAccent = Color.White,
        sheet = Color(0xF5F8F9FC),
        lifted = Color(0xFFE3E7F0),
    )

/** Los colores del reproductor que está abierto (los pone [PlayerScreen]). */
val LocalPlayerInk = staticCompositionLocalOf { DarkInk }

/**
 * Como en los reproductores grandes, cada canción tiñe la pantalla con su carátula.
 * El acento se ajusta si hace falta para que siempre se lea: en el tema oscuro se aclara si es
 * muy oscuro y en el claro se oscurece si es muy claro.
 * Sin carátula se usan los degradados de Bruma según el nombre del álbum.
 */
@Composable
fun rememberPlayerColors(
    artwork: String?,
    albumKey: String,
    dark: Boolean = LocalBismo.current.dark,
): PlayerColors {
    val context = LocalContext.current
    val raw by produceState<List<Color>?>(null, artwork) {
        value =
            if (artwork == null) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val request =
                            ImageRequest
                                .Builder(context)
                                .data(artwork)
                                .size(96)
                                .allowHardware(false)
                                .build()
                        val result = context.imageLoader.execute(request) as? SuccessResult
                        val bitmap = (result?.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                        val p = Palette.from(bitmap).maximumColorCount(16).generate()
                        val main = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.dominantSwatch ?: return@runCatching null
                        val top = p.darkVibrantSwatch ?: p.mutedSwatch ?: main
                        val bottom = p.darkMutedSwatch ?: p.mutedSwatch ?: main
                        listOf(Color(main.rgb), Color(top.rgb), Color(bottom.rgb))
                    }.getOrNull()
                }
            }
    }

    val fallback = gradientFor(albumKey)
    val base = raw ?: listOf(fallback[0], fallback[1], fallback[0])

    // El acento tiene que verse sobre el fondo: casi negro (se aclara si es muy oscuro) o claro
    // (se oscurece si es muy claro, para que el texto blanco del botón grande se lea).
    val accentTarget =
        base[0].let {
            when {
                dark && it.luminance() < 0.35f -> lerp(it, Color.White, 0.45f)
                !dark && it.luminance() > 0.4f -> lerp(it, Color.Black, 0.38f)
                else -> it
            }
        }
    val accent by animateColorAsState(accentTarget, tween(500), label = "accent")
    val top by animateColorAsState(base[1], tween(700), label = "glowTop")
    val bottom by animateColorAsState(base[2], tween(700), label = "glowBottom")
    return PlayerColors(accent, top, bottom)
}
