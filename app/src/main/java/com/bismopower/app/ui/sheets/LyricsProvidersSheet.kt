package com.bismopower.app.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bismopower.app.container
import com.bismopower.app.library.LyricsRepository
import com.bismopower.app.library.LyricsSources
import com.bismopower.app.library.Lrclib
import com.bismopower.app.library.artKey
import com.bismopower.app.library.artUri
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Thumb
import com.bismopower.app.ui.common.glass
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import kotlinx.coroutines.launch

/**
 * Elegir proveedor de letras (como en ReChord, con el estilo de BismoPower): al abrirse busca en
 * todos a la vez ([LyricsSources]); cada fila dice si encontró letra y si viene sincronizada.
 * Tocar una fila con letra la usa para esta canción.
 */
@Composable
internal fun ColumnScope.LyricsProvidersSheet(
    sheet: Sheet.LyricsProviders,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val app = context.container
    val t = sheet.track
    val changes by app.lyrics.changes.collectAsState()
    val current by produceState<com.bismopower.app.library.Lyrics?>(null, t.id, changes) { value = app.lyrics.forTrack(t.id) }
    val currentProvider = current?.takeIf { it.source == LyricsRepository.ONLINE }?.provider

    val results = remember(sheet) { mutableStateMapOf<LyricsSources.Source, Lrclib.Result>() }
    var hasVideo by remember(sheet) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(sheet) {
        hasVideo = app.lyrics.hasVideoId(t.id)
        LyricsRepository.AUTO_ORDER.forEach { source ->
            if (source == LyricsSources.Source.SIMPMUSIC && hasVideo == false) return@forEach
            launch { results[source] = app.lyrics.searchIn(source, t.id) }
        }
    }

    Row(Modifier.padding(start = 2.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(t.artUri(), t.artKey(), Modifier.size(48.dp), corner = 10.dp, icon = BI.Music)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = T.title, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, style = T.small, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    Text("Elegir proveedor de letras", style = T.h2, color = c.text, modifier = Modifier.padding(start = 6.dp))
    Text(
        current?.takeIf { it.source != LyricsRepository.ONLINE }?.let { "Ahora usa la letra ${it.source}. Toca un proveedor para cambiarla." }
            ?: "Busca en todos a la vez. Toca uno con letra para usarla.",
        style = T.small,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 12.dp),
    )

    val maxH = (LocalConfiguration.current.screenHeightDp * 0.62f).dp
    Column(
        Modifier
            .heightIn(max = maxH)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LyricsRepository.AUTO_ORDER.forEach { source ->
            val r = results[source]
            val isCurrent = currentProvider == source.label
            val noVideo = source == LyricsSources.Source.SIMPMUSIC && hasVideo == false
            ProviderRow(
                name = source.label,
                state =
                    when {
                        noVideo -> RowState.Unavailable
                        r == null -> RowState.Searching
                        r is Lrclib.Result.Found -> RowState.Found(r.synced)
                        r == Lrclib.Result.Instrumental -> RowState.Instrumental
                        r == Lrclib.Result.Failed -> RowState.Failed
                        else -> RowState.NotFound
                    },
                current = isCurrent,
            ) {
                if (r != null && (r is Lrclib.Result.Found || r == Lrclib.Result.Instrumental)) {
                    app.appScope.launch { app.lyrics.useOnline(t.id, source, r) }
                    context.toast("Letra de ${source.label}")
                    controller.close()
                }
            }
        }
    }
    Text(
        "SimpMusic busca con el enlace de YouTube que Bruma guarda en la canción. Musixmatch, NetEase, KuGou y QQ Music no tienen API pública: pueden dejar de funcionar sin aviso.",
        style = T.tiny,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp),
    )
}

private sealed interface RowState {
    data object Searching : RowState

    data class Found(
        val synced: Boolean,
    ) : RowState

    data object Instrumental : RowState

    data object NotFound : RowState

    data object Failed : RowState

    data object Unavailable : RowState
}

@Composable
private fun ProviderRow(
    name: String,
    state: RowState,
    current: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalBismo.current
    val shape = RoundedCornerShape(16.dp)
    val usable = state is RowState.Found || state == RowState.Instrumental
    Row(
        Modifier
            .fillMaxWidth()
            .glass(shape, strong = true, shadow = false)
            .then(if (current) Modifier.border(1.5.dp, c.accent, shape) else Modifier)
            .clip(shape)
            .clickable(enabled = usable && !current) { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (usable) c.accent else c.muted.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                state == RowState.Searching -> CircularProgressIndicator(Modifier.size(20.dp), color = c.accent, strokeWidth = 2.dp)
                usable -> Icon(BI.Check, null, tint = c.onAccent, modifier = Modifier.size(20.dp))
                else -> Icon(BI.Close, null, tint = c.muted, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = T.body.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold), color = c.text)
            Text(
                when {
                    current -> "Proveedor actual"
                    state == RowState.Searching -> "Buscando…"
                    state is RowState.Found -> "Encontrada · toca para usarla"
                    state == RowState.Instrumental -> "Dice que es instrumental · toca para usarlo"
                    state == RowState.Failed -> "No respondió (sin internet o cambió)"
                    state == RowState.Unavailable -> "Esta canción no trae enlace de YouTube"
                    else -> "No se encontró la letra"
                },
                style = T.small,
                color = if (current) c.accent else c.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (state is RowState.Found) {
            Spacer(Modifier.width(8.dp))
            val synced = state.synced
            Text(
                if (synced) "Sincronizada" else "Sin tiempos",
                style = T.tiny.copy(fontWeight = FontWeight.Bold),
                color = if (synced) c.onAccent else c.muted,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .then(if (synced) Modifier.background(c.accent) else Modifier.border(1.dp, c.muted.copy(alpha = 0.4f), RoundedCornerShape(7.dp)))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
    }
}
