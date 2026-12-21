package com.bismopower.app.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bismopower.app.data.db.TrackEntity
import com.bismopower.app.library.AudioFormat
import com.bismopower.app.library.AudioQuality
import com.bismopower.app.library.UNKNOWN_ALBUM
import com.bismopower.app.library.artKey
import com.bismopower.app.library.artUri
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.RowArt
import com.bismopower.app.ui.common.Thumb
import com.bismopower.app.ui.common.nowPlaying
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T

private val RowShape = RoundedCornerShape(14.dp)
private val BadgeShape = RoundedCornerShape(6.dp)
private val BadgeText = T.tiny.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, lineHeight = 11.sp)
private val SongTitle = T.title.copy(fontSize = 16.5.sp, fontWeight = FontWeight.Medium)
private val SongInfo = T.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal)

/** Escala del nombre de las canciones (Ajustes → Biblioteca → Tamaño de los nombres). */
val LocalSongTextScale = staticCompositionLocalOf { 1f }
private val HiResColor = Color(0xFFF4D27A)
private val HiResLight = Color(0xFFB77908)
private val LosslessColor = Color(0xFF4CC9F0)
private val LosslessLight = Color(0xFF0A7FBF)
private val SqColor = Color(0xFF3CCFB4)
private val SqLight = Color(0xFF0D8A7E)

/**
 * Fila de canción sin carátula (como Poweramp): título grande y debajo el formato, la calidad y
 * "artista - álbum". La canción que suena se marca con el brillo de acento ([nowPlaying]).
 * [number] es opcional (en un álbum va el número de pista a la izquierda).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    track: TrackEntity,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    number: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = LocalBismo.current
    val scale = LocalSongTextScale.current
    // El nombre crece con la escala; la línea de abajo crece menos para que no se amontone.
    val titleStyle = remember(scale) { SongTitle.copy(fontSize = 16.5.sp * scale, lineHeight = 22.sp * scale) }
    val infoStyle = remember(scale) { SongInfo.copy(fontSize = 13.sp * (1f + (scale - 1f) * 0.6f)) }
    val padV = (11f * (0.85f + 0.15f * scale)).dp
    Row(
        modifier
            .fillMaxWidth()
            .clip(RowShape)
            .then(if (highlight) Modifier.nowPlaying(c) else Modifier)
            .then(if (selected) Modifier.background(c.accentSoft) else Modifier)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable(onClick = onClick)
                },
            ).padding(start = 10.dp, end = 2.dp, top = padV, bottom = padV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                Text(number, style = T.small, color = c.muted)
            }
            Spacer(Modifier.width(8.dp))
        } else {
            RowArt(playing = highlight, corner = 10.dp) {
                Thumb(track.artUri(), track.artKey(), Modifier.size(44.dp), corner = 10.dp, icon = BI.Music)
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    track.title,
                    style = titleStyle,
                    color = if (highlight) c.accent else c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                QualityBadges(track)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                songInfo(track),
                style = infoStyle,
                color = c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

/** "Artista - Álbum" (sin el álbum si no se conoce). */
private fun songInfo(t: TrackEntity): String = if (t.album.isBlank() || t.album == UNKNOWN_ALBUM) t.artist else "${t.artist} - ${t.album}"

/** Etiqueta refinada de calidad (HI-RES dorado, FLAC/WAV azul-cian, SQ verde agua, HQ acento) junto al título. */
@Composable
fun QualityBadges(t: TrackEntity) {
    val c = LocalBismo.current
    val q = AudioFormat.quality(t.format, t.bitrate, t.bits, t.sampleRate)
    val isLossless = AudioFormat.isLossless(t.format, t.bitrate)
    val label: String
    val tint: Color
    when {
        q == AudioQuality.HIRES -> {
            label = "HI-RES"
            tint = if (c.dark) HiResColor else HiResLight
        }
        isLossless && t.format.isNotEmpty() -> {
            label = t.format
            tint = if (c.dark) LosslessColor else LosslessLight
        }
        q == AudioQuality.SQ -> {
            label = "SQ"
            tint = if (c.dark) SqColor else SqLight
        }
        q == AudioQuality.HQ -> {
            label = "HQ"
            tint = c.accent
        }
        else -> return
    }
    Spacer(Modifier.width(7.dp))
    Text(
        label,
        style = BadgeText,
        color = tint,
        maxLines = 1,
        modifier =
            Modifier
                .clip(BadgeShape)
                .background(tint.copy(alpha = if (c.dark) 0.13f else 0.10f), BadgeShape)
                .border(1.dp, tint.copy(alpha = if (c.dark) 0.62f else 0.55f), BadgeShape)
                .padding(horizontal = 5.dp, vertical = 1.5.dp),
    )
}

/** Línea fina entre dos filas de canciones. */
@Composable
fun SongDivider() {
    val c = LocalBismo.current
    Box(
        Modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(c.text.copy(alpha = if (c.dark) 0.07f else 0.08f)),
    )
}
