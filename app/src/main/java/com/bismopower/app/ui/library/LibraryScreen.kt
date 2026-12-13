package com.bismopower.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bismopower.app.container
import com.bismopower.app.data.db.AlbumRow
import com.bismopower.app.data.db.ArtistRow
import com.bismopower.app.data.db.FolderRow
import com.bismopower.app.data.db.TrackEntity
import com.bismopower.app.library.artUri
import com.bismopower.app.library.trackArtUri
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Corners
import com.bismopower.app.ui.common.EmptyState
import com.bismopower.app.ui.common.AlphabetIndex
import com.bismopower.app.ui.common.FastScroller
import com.bismopower.app.ui.common.INDEX_LETTERS
import com.bismopower.app.ui.common.IconChip
import com.bismopower.app.ui.common.ListRow
import com.bismopower.app.ui.common.LocalSelection
import com.bismopower.app.ui.common.PrimaryButton
import com.bismopower.app.ui.common.Segmented
import com.bismopower.app.ui.common.SelectCircle
import com.bismopower.app.ui.common.Thumb
import com.bismopower.app.ui.common.fmtDuration
import com.bismopower.app.ui.common.glass
import com.bismopower.app.ui.common.glassSegment
import com.bismopower.app.ui.common.nowPlaying
import com.bismopower.app.ui.common.plural
import com.bismopower.app.ui.common.rememberScrollSource
import com.bismopower.app.ui.sheets.LocalSheets
import com.bismopower.app.ui.sheets.Sheet
import com.bismopower.app.ui.sheets.TrackMoreButton
import com.bismopower.app.ui.sheets.toast
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import java.io.File
import java.text.Normalizer
import kotlinx.coroutines.launch

/** Espacio libre al final de las listas para que el mini reproductor y la barra no tapen nada. */
val BOTTOM_SPACE = 190.dp

private val SECTIONS = listOf("Canciones", "Álbumes", "Artistas", "Carpetas")

private sealed interface Detail {
    val title: String

    data class Album(
        val id: Long,
        override val title: String,
        val artist: String,
    ) : Detail

    data class Artist(
        override val title: String,
    ) : Detail

    data class Folder(
        val path: String,
    ) : Detail {
        override val title: String get() = File(path).name.ifBlank { path }
    }
}

@Composable
fun LibraryScreen(onOpenFolders: () -> Unit = {}) {
    val app = LocalContext.current.container
    val permission = rememberAudioPermission()
    var section by rememberSaveable { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val selection = LocalSelection.current
    // Las posiciones de cada lista viven aquí: al volver de un álbum sigues donde estabas.
    val lists = rememberLibraryLists()
    // Al cambiar de lista, la selección empieza de cero.
    LaunchedEffect(detail, searching, section) { selection.clear() }

    LaunchedEffect(permission.granted) {
        if (permission.granted) app.library.scanOnce()
    }
    BackHandler(enabled = searching && detail == null) {
        searching = false
        query = ""
    }
    BackHandler(enabled = detail != null) { detail = null }

    // Pedido desde el reproductor ("Abrir álbum", "Abrir artista", "Abrir carpeta").
    LaunchedEffect(Unit) {
        app.libraryTarget.collect { target ->
            if (target != null) {
                searching = false
                detail =
                    when (target) {
                        is LibraryTarget.Album -> Detail.Album(target.id, target.title, target.artist)
                        is LibraryTarget.Artist -> Detail.Artist(target.name)
                        is LibraryTarget.Folder -> Detail.Folder(target.path)
                    }
                app.libraryTarget.value = null
            }
        }
    }

    if (!permission.granted) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Text("Biblioteca", style = T.h1, color = LocalBismo.current.text)
            Spacer(Modifier.height(18.dp))
            EmptyState(
                icon = BI.Music,
                title = "Tu música, aquí",
                text = "BismoPower necesita permiso para leer las canciones guardadas en tu teléfono. Nada sale de tu dispositivo.",
                action = "Permitir acceso",
                onAction = permission.request,
            )
        }
        return
    }

    AnimatedContent(
        detail,
        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
        label = "detail",
    ) { d ->
        if (d == null) {
            if (searching) {
                SearchScreen(
                    query = query,
                    onQuery = { query = it },
                    onClose = {
                        searching = false
                        query = ""
                    },
                    onOpen = { detail = it },
                )
            } else {
                SectionsWithRefresh(
                    section,
                    { section = it },
                    lists,
                    onOpen = { detail = it },
                    onOpenFolders = onOpenFolders,
                    onSearch = { searching = true },
                )
            }
        } else {
            DetailScreen(d, onBack = { detail = null })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionsWithRefresh(
    section: Int,
    onSection: (Int) -> Unit,
    lists: LibraryLists,
    onOpen: (Detail) -> Unit,
    onOpenFolders: () -> Unit,
    onSearch: () -> Unit,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val app = context.container
    val scope = rememberCoroutineScope()
    val scanning by app.library.scanning.collectAsStateWithLifecycle()
    val state = rememberPullToRefreshState()

    // Deslizar hacia abajo desde arriba de la lista vuelve a buscar la música del teléfono.
    PullToRefreshBox(
        isRefreshing = scanning,
        onRefresh = {
            scope.launch {
                val found = app.library.scan()
                context.toast("Biblioteca al día: ${plural(found, "canción", "canciones")}")
            }
        },
        state = state,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = state,
                isRefreshing = scanning,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding(),
                containerColor = if (c.dark) Color(0xFF1C1C20) else Color.White,
                color = c.accent,
            )
        },
    ) {
        Sections(section, onSection, lists, onOpen, onOpenFolders, onSearch)
    }
}

/** Dónde va cada lista de la Biblioteca. Se crean una vez para que no pierdan su posición. */
private class LibraryLists(
    val songs: LazyListState,
    val albums: LazyGridState,
    val artists: LazyListState,
    val folders: LazyListState,
)

@Composable
private fun rememberLibraryLists() =
    LibraryLists(rememberLazyListState(), rememberLazyGridState(), rememberLazyListState(), rememberLazyListState())

/**
 * Las cuatro secciones de la Biblioteca. El encabezado queda fijo arriba y las secciones se
 * cambian tocando las pestañas o deslizando el dedo a los lados (← Álbumes, → Canciones).
 */
@Composable
private fun Sections(
    section: Int,
    onSection: (Int) -> Unit,
    lists: LibraryLists,
    onOpen: (Detail) -> Unit,
    onOpenFolders: () -> Unit,
    onSearch: () -> Unit,
) {
    val app = LocalContext.current.container
    val tracks by app.library.tracks.collectAsState(initial = null)
    val scanning by app.library.scanning.collectAsStateWithLifecycle()
    val list = tracks

    when {
        list == null -> Box(Modifier.fillMaxSize())
        list.isEmpty() ->
            Column(
                Modifier
                    .fillMaxSize()
                    // Con scroll para que también aquí funcione deslizar hacia abajo para actualizar.
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                LibraryHeader(section, onSection, 0, onOpenFolders, onSearch)
                Spacer(Modifier.height(14.dp))
                if (scanning) {
                    EmptyState(BI.Search, "Buscando música…", "Revisando las canciones de tu teléfono.")
                } else {
                    val scope = rememberCoroutineScope()
                    EmptyState(
                        BI.Music,
                        "No encontramos música",
                        "Copia canciones a tu teléfono (por ejemplo a la carpeta Música) o revisa qué carpetas elegiste.",
                        action = "Buscar de nuevo",
                        onAction = { scope.launch { app.library.scan() } },
                    )
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Elegir carpetas", onOpenFolders, Modifier.fillMaxWidth(), icon = BI.Folder)
                }
            }
        else -> {
            val pager = rememberPagerState(initialPage = section) { SECTIONS.size }
            val scope = rememberCoroutineScope()
            val current by app.player.state.collectAsStateWithLifecycle()
            // La canción que suena, para marcar su álbum, artista o carpeta.
            val playing = remember(list, current.currentId) { list.firstOrNull { it.id == current.currentId } }
            // Se guarda la sección cuando el deslizamiento termina.
            LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { onSection(it) } }
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                    LibraryHeader(
                        pager.currentPage,
                        { page -> scope.launch { pager.animateScrollToPage(page) } },
                        list.size,
                        onOpenFolders,
                        onSearch,
                    )
                }
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    key = { it },
                ) { page ->
                    when (page) {
                        0 -> SongsSection(list, lists.songs)
                        1 -> AlbumsSection(lists.albums, playing, onOpen)
                        2 -> ArtistsSection(lists.artists, playing, onOpen)
                        else -> FoldersSection(lists.folders, playing, onOpen)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryHeader(
    section: Int,
    onSection: (Int) -> Unit,
    total: Int,
    onOpenFolders: () -> Unit,
    onSearch: () -> Unit,
) {
    val c = LocalBismo.current
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Biblioteca", style = T.h1, color = c.text)
                Text(plural(total, "canción", "canciones"), style = T.small, color = c.muted)
            }
            IconChip(BI.Search, onSearch, size = 40.dp, description = "Buscar en la biblioteca")
            Spacer(Modifier.width(8.dp))
            IconChip(BI.Folder, onOpenFolders, size = 40.dp, description = "Elegir carpetas de música")
        }
        Spacer(Modifier.height(14.dp))
        Segmented(SECTIONS, section, onSection)
    }
}

private val listPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = BOTTOM_SPACE)

/** Las listas de las pestañas: el encabezado ya está arriba, fijo. */
private val pagePadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = BOTTOM_SPACE)

/** Igual, pero con lugar a la derecha para el índice A–Z. */
private val pagePaddingWithIndex = PaddingValues(start = 16.dp, end = 26.dp, top = 4.dp, bottom = BOTTOM_SPACE)

/** Dónde va la barra rápida: entre el encabezado y el mini reproductor. */
private fun Modifier.scrollerPlace(top: androidx.compose.ui.unit.Dp = 8.dp): Modifier = this.padding(top = top, bottom = BOTTOM_SPACE - 22.dp, end = 2.dp)

/** Primera letra para la burbuja de la barra rápida ("#" si empieza con número o símbolo). */
private fun initial(text: String): String {
    val first = fold(text.trim()).firstOrNull() ?: return "#"
    return if (first.isLetter()) first.uppercaseChar().toString() else "#"
}

private val monthYear = java.text.SimpleDateFormat("MMM yyyy", java.util.Locale.forLanguageTag("es-CO"))

@Composable
private fun SongsSection(
    tracks: List<TrackEntity>,
    state: LazyListState,
) {
    val app = LocalContext.current.container
    val scope = rememberCoroutineScope()
    val current by app.player.state.collectAsStateWithLifecycle()
    val settings by app.settings.flow.collectAsState(initial = null)
    val sort = SongSort.of(settings?.songSort ?: "TITLE")
    val seed = settings?.shuffleSeed ?: 0L
    // La lista en el orden elegido: tocar una canción o "Reproducir" sigue este mismo orden.
    val sorted = remember(tracks, sort, seed) { tracks.sortedFor(sort, seed) }
    // Si lo que suena salió de esta lista, la cola sigue el orden nuevo (por ejemplo al mezclar).
    // Se espera a tener los ajustes: con el orden por defecto se desordenaría la cola al abrir.
    LaunchedEffect(sorted, settings != null) { if (settings != null) app.player.followSongOrder(sorted) }
    val selection = LocalSelection.current
    SideEffect { selection.visible = sorted }
    val playingAt = remember(sorted, current.currentId) { sorted.indexOfFirst { it.id == current.currentId } }
    // Índice A–Z solo con el orden por nombre (en los demás órdenes las letras no sirven).
    val alphabetic = sort == SongSort.TITLE
    val firstByLetter = remember(sorted, alphabetic) { if (alphabetic) firstPositions(sorted) else emptyMap() }
    val topLetter by remember(sorted, alphabetic) {
        derivedStateOf { if (alphabetic) sorted.getOrNull((state.firstVisibleItemIndex - 1).coerceAtLeast(0))?.let { initial(it.title) } else null }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = state,
            contentPadding = if (alphabetic) pagePaddingWithIndex else pagePadding,
        ) {
            item(key = "actions") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Siempre en orden (sin el modo aleatorio del reproductor): primero la 1, luego la 2…
                    PrimaryButton("Reproducir", { app.player.play(sorted, 0, songsTab = true) }, Modifier.weight(1f), icon = BI.Play)
                    SortButton(sort, onPick = { scope.launch { app.settings.setSongSort(it.id) } })
                }
            }
            trackItems(sorted, current.currentId, songsTab = true)
        }
        if (alphabetic) {
            AlphabetIndex(
                current = topLetter,
                onLetter = { l ->
                    val target = letterTarget(l, firstByLetter)
                    // La fila 0 es la de "Reproducir"; las canciones empiezan en la 1.
                    if (target != null) scope.launch { state.scrollToItem(target + 1) }
                },
                modifier = Modifier.align(Alignment.TopEnd).scrollerPlace(),
            )
        } else {
            // La fila 0 es la de "Reproducir"; las canciones empiezan en la 1.
            FastScroller(
                rememberScrollSource(state),
                Modifier.align(Alignment.TopEnd).scrollerPlace(),
                label = { i ->
                    val t = sorted.getOrNull(i - 1)
                    when {
                        t == null -> null
                        sort == SongSort.TITLE -> initial(t.title)
                        sort == SongSort.ARTIST -> t.artist
                        sort == SongSort.ALBUM -> t.album
                        sort == SongSort.DATE -> monthYear.format(java.util.Date(t.dateAdded * 1000L))
                        sort == SongSort.DURATION -> fmtDuration(t.durationMs)
                        sort == SongSort.RATE ->
                            when {
                                t.sampleRate <= 0 -> "Sin dato"
                                t.sampleRate % 1000 == 0 -> "${t.sampleRate / 1000} kHz"
                                else -> "%.1f kHz".format(java.util.Locale.US, t.sampleRate / 1000f).replace('.', ',')
                            }
                        else -> "$i de ${sorted.size}"
                    }
                },
                marker = if (playingAt >= 0) playingAt + 1 else null,
            )
        }
    }
}

/** Primera posición de cada letra en una lista ordenada por nombre ("#" = números y símbolos). */
private fun firstPositions(sorted: List<TrackEntity>): Map<String, Int> {
    val out = HashMap<String, Int>()
    sorted.forEachIndexed { i, t -> out.getOrPut(initial(t.title)) { i } }
    return out
}

/** A dónde saltar con una letra: su primera canción o, si no hay, la de la letra siguiente que sí tenga. */
private fun letterTarget(
    letter: String,
    first: Map<String, Int>,
): Int? {
    first[letter]?.let { return it }
    if (letter == "#") return null
    val from = INDEX_LETTERS.indexOf(letter)
    for (k in from + 1 until INDEX_LETTERS.size - 1) first[INDEX_LETTERS[k]]?.let { return it }
    return first.values.maxOrNull()
}

@Composable
internal fun PlayButtons(
    tracks: List<TrackEntity>,
    modifier: Modifier = Modifier,
) {
    val c = LocalBismo.current
    val player = LocalContext.current.container.player
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton("Reproducir", { player.play(tracks, 0) }, Modifier.weight(1f), icon = BI.Play)
        Row(
            Modifier
                .weight(1f)
                .glass(Corners.button, strong = true, shadow = false)
                .clickable { player.play(tracks, 0, shuffle = true) }
                .padding(vertical = 13.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.material3.Icon(BI.Shuffle, null, tint = c.accent, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
            Text("Aleatorio", style = T.label, color = c.text)
        }
    }
}

/** Filas de canciones sin carátula, separadas por una línea fina (ver [SongRow]). */
private fun LazyListScope.trackItems(
    tracks: List<TrackEntity>,
    currentId: Long?,
    numbered: Boolean = false,
    songsTab: Boolean = false,
) {
    itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
        val app = LocalContext.current.container
        val selection = LocalSelection.current
        val haptic = LocalHapticFeedback.current
        val picking = selection.active
        val chosen = selection.isSelected(t.id)
        Column {
            // Línea fina entre canciones (no junto a la que suena, que ya tiene su borde).
            if (i > 0 && t.id != currentId && tracks[i - 1].id != currentId) SongDivider()
            SongRow(
                track = t,
                selected = chosen,
                highlight = currentId == t.id,
                // Mantener presionada una canción empieza a seleccionar; luego cada toque marca o desmarca.
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    selection.toggle(t)
                },
                number = if (numbered) (if (t.trackNumber > 0) "${t.trackNumber}" else "·") else null,
                trailing = {
                    if (picking) {
                        SelectCircle(chosen, Modifier.padding(horizontal = 8.dp))
                    } else {
                        TrackMoreButton(t)
                    }
                },
                onClick = { if (picking) selection.toggle(t) else app.player.play(tracks, i, songsTab = songsTab) },
            )
        }
    }
}

@Composable
private fun AlbumsSection(
    state: LazyGridState,
    playing: TrackEntity?,
    onOpen: (Detail) -> Unit,
) {
    val app = LocalContext.current.container
    val albums by app.library.albums.collectAsState(initial = emptyList())
    val playingAt = remember(albums, playing) { albums.indexOfFirst { it.albumId == playing?.albumId } }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = listPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(albums, key = { _, a -> a.albumId }) { i, a ->
                AlbumCard(a, playing = i == playingAt) { onOpen(Detail.Album(a.albumId, a.album, a.artist)) }
            }
        }
        FastScroller(
            rememberScrollSource(state),
            Modifier.align(Alignment.TopEnd).scrollerPlace(),
            minItems = 16,
            label = { i -> albums.getOrNull(i)?.let { initial(it.album) } },
            marker = playingAt.takeIf { it >= 0 },
        )
    }
}

@Composable
private fun AlbumCard(
    a: AlbumRow,
    playing: Boolean,
    onClick: () -> Unit,
) {
    val c = LocalBismo.current
    Column(
        Modifier
            .glass()
            .then(if (playing) Modifier.nowPlaying(c, Corners.card) else Modifier)
            .clickable { onClick() }
            .padding(8.dp),
    ) {
        Thumb(
            trackArtUri(a.firstTrackId, a.albumId),
            a.album,
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            corner = 14.dp,
            icon = BI.Disc,
        )
        Spacer(Modifier.height(8.dp))
        Text(a.album, style = T.title, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
        Text(
            "${a.artist} · ${a.count}",
            style = T.tiny,
            color = c.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        )
    }
}

@Composable
private fun ArtistsSection(
    state: LazyListState,
    playing: TrackEntity?,
    onOpen: (Detail) -> Unit,
) {
    val app = LocalContext.current.container
    val artists by app.library.artists.collectAsState(initial = emptyList())
    val playingAt = remember(artists, playing) { artists.indexOfFirst { it.artist == playing?.artist } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = state,
            contentPadding = listPadding,
        ) {
            itemsIndexed(artists, key = { _, a -> a.artist }) { i, a ->
                ArtistRowItem(a, i, artists.size, playing = i == playingAt) { onOpen(Detail.Artist(a.artist)) }
            }
        }
        FastScroller(
            rememberScrollSource(state),
            Modifier.align(Alignment.TopEnd).scrollerPlace(),
            label = { i -> artists.getOrNull(i)?.let { initial(it.artist) } },
            marker = playingAt.takeIf { it >= 0 },
        )
    }
}

@Composable
private fun ArtistRowItem(
    a: ArtistRow,
    index: Int,
    count: Int,
    playing: Boolean = false,
    onClick: () -> Unit,
) {
    ListRow(
        highlight = playing,
        title = a.artist,
        subtitle = "${plural(a.albums, "álbum", "álbumes")} · ${plural(a.count, "canción", "canciones")}",
        leading = { Thumb(trackArtUri(a.firstTrackId, a.albumId), a.artist, Modifier.size(44.dp), corner = 22.dp, icon = BI.User) },
        trailing = { androidx.compose.material3.Icon(BI.Chevron, null, tint = LocalBismo.current.muted, modifier = Modifier.size(16.dp)) },
        onClick = onClick,
        modifier =
            Modifier
                .glassSegment(index, count)
                .padding(horizontal = 6.dp, vertical = if (index == 0 || index == count - 1) 4.dp else 0.dp),
    )
}

@Composable
private fun FoldersSection(
    state: LazyListState,
    playing: TrackEntity?,
    onOpen: (Detail) -> Unit,
) {
    val app = LocalContext.current.container
    val folders by app.library.folders.collectAsState(initial = emptyList())
    val playingAt = remember(folders, playing) { folders.indexOfFirst { it.folder == playing?.folder } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = state,
            contentPadding = listPadding,
        ) {
            itemsIndexed(folders, key = { _, f -> f.folder }) { i, f ->
                FolderRowItem(f, i, folders.size, playing = i == playingAt) { onOpen(Detail.Folder(f.folder)) }
            }
        }
        FastScroller(
            rememberScrollSource(state),
            Modifier.align(Alignment.TopEnd).scrollerPlace(),
            label = { i -> folders.getOrNull(i)?.let { initial(File(it.folder).name.ifBlank { it.folder }) } },
            marker = playingAt.takeIf { it >= 0 },
        )
    }
}

@Composable
private fun FolderRowItem(
    f: FolderRow,
    index: Int,
    count: Int,
    playing: Boolean = false,
    onClick: () -> Unit,
) {
    val name = File(f.folder).name.ifBlank { f.folder }
    ListRow(
        highlight = playing,
        title = name,
        subtitle = "${plural(f.count, "canción", "canciones")} · ${f.folder}",
        leading = { Thumb(null, name, Modifier.size(44.dp), corner = 10.dp, icon = BI.Folder) },
        trailing = { androidx.compose.material3.Icon(BI.Chevron, null, tint = LocalBismo.current.muted, modifier = Modifier.size(16.dp)) },
        onClick = onClick,
        modifier =
            Modifier
                .glassSegment(index, count)
                .padding(horizontal = 6.dp, vertical = if (index == 0 || index == count - 1) 4.dp else 0.dp),
    )
}

@Composable
private fun DetailScreen(
    d: Detail,
    onBack: () -> Unit,
) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val flow =
        remember(d) {
            when (d) {
                is Detail.Album -> app.library.album(d.id)
                is Detail.Artist -> app.library.artist(d.title)
                is Detail.Folder -> app.library.folder(d.path)
            }
        }
    val tracks by flow.collectAsState(initial = emptyList())
    val total = tracks.sumOf { it.durationMs }
    val selection = LocalSelection.current
    SideEffect { selection.visible = tracks }
    val current by app.player.state.collectAsStateWithLifecycle()
    val state = rememberLazyListState()
    val playingAt = remember(tracks, current.currentId) { tracks.indexOfFirst { it.id == current.currentId } }

    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            state = state,
            contentPadding = listPadding,
        ) {
            item(key = "top") {
                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconChip(BI.Back, onBack, description = "Volver")
                        Spacer(Modifier.weight(1f))
                        // En un álbum: traer canciones que quedaron en otro (por ejemplo en "Música").
                        if (d is Detail.Album) {
                            val sheets = LocalSheets.current
                            IconChip(BI.Plus, { sheets.open(Sheet.AddToAlbum(d.id, d.title, d.artist)) }, description = "Añadir canciones a este álbum")
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val art = tracks.firstOrNull()?.artUri()
                        val icon =
                            when (d) {
                                is Detail.Album -> BI.Disc
                                is Detail.Artist -> BI.User
                                is Detail.Folder -> BI.Folder
                            }
                        Thumb(
                            if (d is Detail.Folder) null else art,
                            d.title,
                            Modifier.size(112.dp),
                            corner = if (d is Detail.Artist) 56.dp else 20.dp,
                            icon = icon,
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.title, style = T.big, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (d is Detail.Album) Text(d.artist, style = T.body, color = c.muted, maxLines = 1)
                            Spacer(Modifier.height(4.dp))
                            Text("${plural(tracks.size, "canción", "canciones")} · ${fmtDuration(total)}", style = T.small, color = c.muted)
                        }
                    }
                    PlayButtons(tracks, Modifier.padding(vertical = 16.dp))
                }
            }
            trackItems(tracks, current.currentId, numbered = d is Detail.Album)
        }
        // La fila 0 es la cabecera; las canciones empiezan en la 1.
        FastScroller(
            rememberScrollSource(state),
            Modifier.align(Alignment.TopEnd).scrollerPlace(top = 150.dp),
            label = { i -> tracks.getOrNull(i - 1)?.let { initial(it.title) } },
            marker = if (playingAt >= 0) playingAt + 1 else null,
        )
    }
}

// ---------------------------------------------------------------- búsqueda

/** Quita tildes y pasa a minúsculas: así "cancion" encuentra "Canción". */
private fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

private val MARKS = Regex("\\p{Mn}+")

/** true si todas las palabras de la búsqueda aparecen en el texto (en cualquier orden). */
private fun matches(
    haystack: String,
    words: List<String>,
): Boolean = words.all { haystack.contains(it) }

/**
 * Busca mientras escribes en canciones, artistas y álbumes. Varias palabras se buscan
 * todas a la vez: "shakira loba" encuentra "Loba" de Shakira.
 */
@Composable
private fun SearchScreen(
    query: String,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    onOpen: (Detail) -> Unit,
) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val tracks by app.library.tracks.collectAsState(initial = emptyList())
    val albums by app.library.albums.collectAsState(initial = emptyList())
    val artists by app.library.artists.collectAsState(initial = emptyList())
    val current by app.player.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // El texto de cada canción se prepara una sola vez, no en cada letra.
    val index = remember(tracks) { tracks.map { it to fold("${it.title} ${it.artist} ${it.album}") } }
    val words = remember(query) { fold(query).split(' ').filter { it.isNotBlank() } }
    val songs = remember(index, words) { if (words.isEmpty()) emptyList() else index.filter { matches(it.second, words) }.map { it.first } }
    val selection = LocalSelection.current
    SideEffect { selection.visible = songs }
    val foundArtists = remember(artists, words) { if (words.isEmpty()) emptyList() else artists.filter { matches(fold(it.artist), words) }.take(4) }
    val foundAlbums =
        remember(albums, words) {
            if (words.isEmpty()) emptyList() else albums.filter { matches(fold("${it.album} ${it.artist}"), words) }.take(4)
        }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconChip(BI.Back, onClose, size = 40.dp, description = "Cerrar la búsqueda")
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = T.body.copy(color = c.text, fontSize = 16.sp),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focus),
                decorationBox = { inner ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .glass(Corners.button, strong = true, shadow = false)
                            .padding(start = 12.dp, end = 6.dp)
                            .height(44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.Icon(BI.Search, null, tint = c.muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Text("Canción, artista o álbum", style = T.body.copy(fontSize = 16.sp), color = c.muted)
                            inner()
                        }
                        if (query.isNotEmpty()) {
                            androidx.compose.material3.Icon(
                                BI.Close,
                                "Borrar",
                                tint = c.muted,
                                modifier =
                                    Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable { onQuery("") }
                                        .padding(8.dp),
                            )
                        }
                    }
                },
            )
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding) {
            when {
                words.isEmpty() ->
                    item(key = "hint") {
                        Text(
                            "Escribe para buscar entre ${plural(tracks.size, "canción", "canciones")}.",
                            style = T.small,
                            color = c.muted,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                songs.isEmpty() && foundArtists.isEmpty() && foundAlbums.isEmpty() ->
                    item(key = "empty") {
                        EmptyState(BI.Search, "Nada para «$query»", "Prueba con otra palabra o revisa qué carpetas elegiste.")
                    }
                else -> {
                    if (foundArtists.isNotEmpty()) {
                        item(key = "h-artists") { SearchHeading("Artistas") }
                        itemsIndexed(foundArtists, key = { _, a -> "artist-${a.artist}" }) { i, a ->
                            ArtistRowItem(a, i, foundArtists.size) { onOpen(Detail.Artist(a.artist)) }
                        }
                    }
                    if (foundAlbums.isNotEmpty()) {
                        item(key = "h-albums") { SearchHeading("Álbumes") }
                        itemsIndexed(foundAlbums, key = { _, a -> "album-${a.albumId}" }) { i, a ->
                            ListRow(
                                title = a.album,
                                subtitle = "${a.artist} · ${plural(a.count, "canción", "canciones")}",
                                leading = { Thumb(trackArtUri(a.firstTrackId, a.albumId), a.album, Modifier.size(44.dp), corner = 10.dp, icon = BI.Disc) },
                                onClick = { onOpen(Detail.Album(a.albumId, a.album, a.artist)) },
                                modifier =
                                    Modifier
                                        .glassSegment(i, foundAlbums.size)
                                        .padding(horizontal = 6.dp, vertical = if (i == 0 || i == foundAlbums.size - 1) 4.dp else 0.dp),
                            )
                        }
                    }
                    if (songs.isNotEmpty()) {
                        item(key = "h-songs") { SearchHeading(plural(songs.size, "canción", "canciones")) }
                        trackItems(songs, current.currentId)
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchHeading(text: String) {
    Text(
        text,
        style = T.h2,
        color = LocalBismo.current.text,
        modifier = Modifier.padding(start = 6.dp, top = 14.dp, bottom = 8.dp),
    )
}

