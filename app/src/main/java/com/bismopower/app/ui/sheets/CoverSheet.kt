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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.bismopower.app.container
import com.bismopower.app.data.db.TrackEntity
import com.bismopower.app.library.CoverSearch
import com.bismopower.app.library.CustomCovers
import com.bismopower.app.library.hasRealAlbum
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Corners
import com.bismopower.app.ui.common.glass
import com.bismopower.app.ui.common.plural
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import kotlinx.coroutines.launch

/**
 * Carátula de internet: busca en iTunes y Deezer ([CoverSearch]) con "artista título" (se puede
 * cambiar el texto, así sirve aunque la canción no tenga etiquetas) y pone la que se toque, en la
 * mayor calidad que haya, a la canción, a todo su álbum (interruptor) o a las seleccionadas.
 */
@Composable
internal fun ColumnScope.CoverSearchSheet(
    sheet: Sheet.CoverSearch,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val app = context.container
    val keyboard = LocalSoftwareKeyboardController.current
    val tracks = sheet.tracks
    val first = tracks.firstOrNull() ?: return
    val single = tracks.size == 1

    // Con una sola canción y un álbum de verdad, se puede poner en todo el álbum.
    val library by app.library.tracks.collectAsState(initial = emptyList())
    val albumMates =
        remember(library, first) {
            if (single && first.hasRealAlbum()) library.filter { it.albumId == first.albumId } else emptyList()
        }
    var wholeAlbum by remember(sheet) { mutableStateOf(true) }

    val start =
        remember(sheet) {
            if (!single && first.hasRealAlbum() && tracks.all { it.albumId == first.albumId }) {
                CoverSearch.queryFor(first.album, first.artist)
            } else {
                CoverSearch.queryFor(first.title, first.artist)
            }
        }
    var query by remember(sheet) { mutableStateOf(start) }
    var outcome by remember(sheet) { mutableStateOf<CoverSearch.Outcome?>(null) }
    var searching by remember(sheet) { mutableStateOf(false) }
    var busy by remember(sheet) { mutableIntStateOf(-1) }

    fun search() {
        keyboard?.hide()
        if (query.isBlank() || searching) return
        searching = true
        app.appScope.launch {
            outcome = CoverSearch.search(query)
            searching = false
        }
    }
    LaunchedEffect(sheet) { search() }

    fun use(
        i: Int,
        r: CoverSearch.Result,
    ) {
        if (busy >= 0) return
        busy = i
        val ids =
            if (single && wholeAlbum && albumMates.size > 1) albumMates.map { it.id } else tracks.map { it.id }
        // En el alcance de la app: si se cierra la hoja mientras baja, igual se termina de poner.
        app.appScope.launch {
            val bytes = CoverSearch.download(r)
            val size = bytes?.let { CustomCovers.setBytes(context, ids, it) }
            busy = -1
            if (size == null) {
                context.toast("No se pudo bajar esa carátula")
            } else {
                val where = if (ids.size > 1) " en ${plural(ids.size, "canción", "canciones")}" else ""
                context.toast("Carátula puesta$where · ${size.first} × ${size.second}")
                controller.close()
            }
        }
    }

    Text("Carátula de internet", style = T.h2, color = c.text, modifier = Modifier.padding(start = 6.dp))
    Text(
        if (single) "${first.title} · ${first.artist}" else plural(tracks.size, "canción seleccionada", "canciones seleccionadas"),
        style = T.small,
        color = c.muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 12.dp),
    )

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicTextField(
            value = query,
            onValueChange = { if (it.length <= 120) query = it },
            singleLine = true,
            textStyle = T.body.copy(color = c.text, fontSize = 16.sp),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glass(Corners.button, strong = true, shadow = false)
                        .padding(horizontal = 12.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BI.Search, null, tint = c.muted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Artista y canción o álbum", style = T.body.copy(fontSize = 16.sp), color = c.muted)
                        inner()
                    }
                }
            },
        )
        Box(
            Modifier
                .size(48.dp)
                .clip(Corners.button)
                .background(c.accent)
                .clickable { search() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(BI.Search, "Buscar", tint = c.onAccent, modifier = Modifier.size(20.dp))
        }
    }
    Spacer(Modifier.height(14.dp))

    val o = outcome
    when {
        searching || o == null ->
            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = c.accent, strokeWidth = 2.5.dp)
            }
        o is CoverSearch.Outcome.Failed -> Message("Sin conexión o el servicio no respondió. Toca la lupa para intentar otra vez.")
        o is CoverSearch.Outcome.Empty -> Message("No se encontró nada. Prueba con otras palabras, por ejemplo solo el artista y el álbum.")
        o is CoverSearch.Outcome.Found ->
            Column(
                Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                o.results.withIndex().chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (i, r) -> CoverCell(r, busy = busy == i, Modifier.weight(1f)) { use(i, r) } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
    }

    if (albumMates.size > 1) {
        Row(
            Modifier
                .padding(top = 14.dp)
                .fillMaxWidth()
                .glass(Corners.button, strong = true, shadow = false)
                .clickable { wholeAlbum = !wholeAlbum }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Usarla en todo el álbum", style = T.body, color = c.text)
                Text(
                    "${if (albumMates.size == 2) "Las 2 canciones" else "Las ${albumMates.size} canciones"} de «${first.album}»",
                    style = T.tiny,
                    color = c.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(
                checked = wholeAlbum,
                onCheckedChange = { wholeAlbum = it },
                colors =
                    SwitchDefaults.colors(
                        checkedTrackColor = c.accent,
                        checkedThumbColor = c.onAccent,
                        uncheckedTrackColor = c.track,
                        uncheckedBorderColor = Color.Transparent,
                    ),
            )
        }
    }
    Text(
        "Toca una para ponerla. Se baja en la mayor calidad que haya y se guarda en el teléfono; el archivo de música no cambia.",
        style = T.tiny,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 12.dp),
    )
}

@Composable
private fun Message(text: String) {
    val c = LocalBismo.current
    Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(text, style = T.small, color = c.muted)
    }
}

@Composable
private fun CoverCell(
    r: CoverSearch.Result,
    busy: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = LocalBismo.current
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.clickable(enabled = !busy) { onClick() }) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .then(if (busy) Modifier.border(2.5.dp, c.accent, shape) else Modifier)
                .padding(if (busy) 4.dp else 0.dp)
                .clip(shape)
                .background(c.track),
        ) {
            AsyncImage(model = r.thumb, contentDescription = r.album, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (busy) {
                Column(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(6.dp))
                    Text("Bajando…", style = T.tiny, color = Color.White)
                }
            }
        }
        Text(
            r.album,
            style = T.small.copy(fontWeight = FontWeight.SemiBold),
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            buildAnnotatedString {
                if (r.source == "iTunes") {
                    withStyle(SpanStyle(color = c.accent, fontWeight = FontWeight.Bold)) { append(r.sizeLabel) }
                } else {
                    append(r.sizeLabel)
                }
                append(" · ")
                append(r.source)
            },
            style = T.tiny,
            color = c.muted,
            maxLines = 1,
        )
    }
}
