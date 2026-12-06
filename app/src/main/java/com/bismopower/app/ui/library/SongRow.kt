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
import com.bismopower.app.ui.common.nowPlaying
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T

private val RowShape = RoundedCornerShape(12.dp)
private val BadgeShape = RoundedCornerShape(4.dp)
private val BadgeText = T.tiny.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp, lineHeight = 11.sp)
private val SongTitle = T.title.copy(fontSize = 16.5.sp, fontWeight = FontWeight.Medium)
private val SongInfo = T.small.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal)

/** Escala del nombre de las canciones (Ajustes → Biblioteca → Tamaño de los nombres). */
val LocalSongTextScale = staticCompositionLocalOf { 1f }
private val HiResGold = Brush.linearGradient(listOf(Color(0xFFF4D27A), Color(0xFFD9A441)))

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
        }
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = titleStyle,
                color = if (highlight) c.accent else c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                QualityBadges(track)
                Text(
                    songInfo(track),
                    style = infoStyle,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

/** "Artista - Álbum" (sin el álbum si no se conoce). */
private fun songInfo(t: TrackEntity): String = if (t.album.isBlank() || t.album == UNKNOWN_ALBUM) t.artist else "${t.artist} - ${t.album}"

/** Etiquetas de formato (MP3, FLAC…) y de calidad (HQ, SQ, HI-RES), con su espacio a la derecha. */
@Composable
fun QualityBadges(t: TrackEntity) {
    val c = LocalBismo.current
    if (t.format.isNotEmpty()) {
        Text(
            t.format,
            style = BadgeText,
            color = c.muted,
            maxLines = 1,
            modifier =
                Modifier
                    .border(1.dp, c.muted.copy(alpha = 0.55f), BadgeShape)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(5.dp))
    }
    val q = AudioFormat.quality(t.format, t.bitrate, t.bits, t.sampleRate)
    if (q != AudioQuality.NONE) {
        val m =
            when (q) {
                AudioQuality.HQ -> Modifier.border(1.dp, c.accent.copy(alpha = 0.8f), BadgeShape)
                AudioQuality.SQ -> Modifier.background(c.accent, BadgeShape)
                else -> Modifier.background(HiResGold, BadgeShape)
            }
        Text(
            q.label,
            style = BadgeText,
            color =
                when (q) {
                    AudioQuality.HQ -> c.accent
                    AudioQuality.SQ -> c.onAccent
                    else -> Color(0xFF2A1D00)
                },
            maxLines = 1,
            modifier = m.padding(horizontal = 4.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(6.dp))
    } else if (t.format.isNotEmpty()) {
        Spacer(Modifier.width(1.dp))
    }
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
