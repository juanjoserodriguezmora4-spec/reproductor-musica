package com.bismopower.app.ui.player

import androidx.activity.compose.BackHandler
import com.bismopower.app.library.artUri
import com.bismopower.app.library.CustomCovers
import com.bismopower.app.library.Lyrics
import com.bismopower.app.library.AudioQuality
import com.bismopower.app.library.AudioFormat
import com.bismopower.app.data.db.TrackEntity
import com.bismopower.app.audio.OutputInfo
import androidx.media3.common.C
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.produceState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.bismopower.app.container
import com.bismopower.app.data.SettingsRepository
import com.bismopower.app.player.PlayerConnection
import com.bismopower.app.player.PlayerUiState
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Thumb
import com.bismopower.app.ui.common.fmtDuration
import com.bismopower.app.ui.player.visualizer.VisualizerView
import com.bismopower.app.ui.player.visualizer.NoteLook
import com.bismopower.app.ui.player.visualizer.VizPalette
import com.bismopower.app.ui.player.visualizer.VizStyle
import com.bismopower.app.ui.sheets.LocalSheets
import com.bismopower.app.ui.sheets.Sheet
import com.bismopower.app.ui.sheets.sleepLabel
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.LocalSolid
import com.bismopower.app.ui.theme.T
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Reproductor a pantalla completa, con los gestos de un reproductor avanzado:
 *
 * - Carátula: deslizar a la izquierda / derecha = siguiente / anterior (la carátula sigue al dedo).
 * - Carátula: deslizar hacia arriba = abrir la cola; hacia abajo = cerrar el reproductor.
 * - Carátula: un toque = pausa / reproducir; doble toque a la izquierda o derecha = −10 s / +10 s.
 * - Botones anterior / siguiente: tocar = cambiar de canción; mantener = retroceder / adelantar.
 * - Onda de progreso: tocar o arrastrar para saltar a otro punto.
 *
 * Sigue el tema de la app: oscuro (fondo casi negro) o claro (fondo claro con la carátula
 * desenfocada detrás). El visualizador siempre va sobre un visor oscuro.
 */
@Composable
fun PlayerScreen(
    onClose: () -> Unit,
    onOpenEqualizer: () -> Unit,
) {
    val appDark = LocalBismo.current.dark
    val ink = if (appDark) DarkInk else LightInk
    val player = LocalContext.current.container.player
    val live by player.state.collectAsStateWithLifecycle()
    val queue by player.queue.collectAsStateWithLifecycle()
    val app = LocalContext.current.container
    // La canción que suena tal como está en la biblioteca (formato, calidad, álbum, carpeta).
    val tracks by app.library.tracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val track = remember(tracks, live.currentId) { tracks.firstOrNull { it.id == live.currentId } }
    // Con carátula propia (menú ⋯ → "Cambiar carátula") la dirección cambia y se ve al momento.
    val coverVersion by CustomCovers.changes.collectAsStateWithLifecycle()
    val s = remember(live, track, coverVersion) { if (track != null) live.copy(artwork = track.artUri().toString()) else live }
    val sheets = LocalSheets.current
    // El botón del ecualizador abre la hoja rápida (A/B y perfiles); desde ahí, el completo.
    val openEqQuick = { sheets.open(Sheet.EqQuick(onOpenEqualizer)) }
    val favs by app.playlists.favoriteIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val sleep by app.sleepTimer.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val colors = rememberPlayerColors(s.artwork, s.artKey)
    var queueOpen by remember { mutableStateOf(false) }
    // Qué se ve en el centro (carátula, letra o visualizador). Se guarda para la próxima vez.
    val appSettings by app.settings.flow.collectAsStateWithLifecycle(initialValue = null)
    val view = appSettings?.playerView ?: "COVER"
    val vizStyle = VizStyle.of(appSettings?.vizStyle ?: "")
    val noteLook = remember(appSettings) { NoteLook.from(appSettings) }
    val vizColors =
        VizPalette.of(appSettings?.vizPalette ?: "").colors(
            colors.accent,
            appSettings?.vizCustomHue ?: VizPalette.DEFAULT_HUE,
            appSettings?.vizCustomSat ?: VizPalette.DEFAULT_SAT,
        )
    // Diseño del reproductor y barra de progreso (menú ⋯).
    val style = appSettings?.playerStyle ?: "PORTADA"
    val useWave =
        when (appSettings?.seekBarStyle ?: "AUTO") {
            "WAVE" -> true
            "LINE" -> false
            else -> style != "PORTADA"
        }
    fun setView(mode: String) {
        app.appScope.launch { app.settings.set(SettingsRepository.PLAYER_VIEW, mode) }
    }

    BackHandler(enabled = queueOpen) { queueOpen = false }

    var position by remember { mutableLongStateOf(0L) }
    LaunchedEffect(s.currentId, s.isPlaying, s.durationMs) {
        position = player.position()
        while (s.isPlaying) {
            delay(250)
            position = player.position()
        }
    }

    // Desplazamiento vertical de toda la pantalla al arrastrarla hacia abajo para cerrarla.
    val sheetY = remember { Animatable(0f) }

    CompositionLocalProvider(LocalPlayerInk provides ink) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .offset { IntOffset(0, sheetY.value.roundToInt()) }
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)),
        ) {
            val heightPx = with(density) { maxHeight.toPx() }
            val closeDrag: (Float) -> Unit = { d -> scope.launch { sheetY.snapTo((sheetY.value + d).coerceAtLeast(0f)) } }
            val closeEnd: () -> Unit = {
                scope.launch {
                    if (sheetY.value > heightPx * 0.2f) {
                        onClose()
                    } else {
                        sheetY.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 500f))
                    }
                }
            }

            PlayerBackdrop(s.artwork, colors)

            if (style == "PORTADA" && s.currentId != null) {
                val vizSlot: @Composable (Modifier) -> Unit = { m ->
                    VisualizerView(
                        artwork = s.artwork,
                        artKey = s.artKey,
                        isPlaying = s.isPlaying,
                        style = vizStyle,
                        colors = vizColors,
                        onStyle = { st -> app.appScope.launch { app.settings.set(SettingsRepository.VIZ_STYLE, st.id) } },
                        onTap = { player.toggle() },
                        onOpenSettings = { sheets.open(Sheet.Visualizer(colors.accent)) },
                        modifier = m,
                        notes = noteLook,
                        noteA4 = appSettings?.noteA4 ?: 440f,
                    )
                }
                val lyricsSlot: @Composable (Modifier) -> Unit = { m ->
                    LyricsView(
                        trackId = s.currentId,
                        positionMs = position,
                        accent = colors.accent,
                        onSeek = { ms ->
                            player.seek(ms)
                            position = ms
                        },
                        onEdit = { s.currentId?.let { id -> sheets.open(Sheet.Lyrics(id, s.title, s.artist)) } },
                        modifier = m,
                    )
                }
                val id = s.currentId
                PortadaPlayer(
                    s = s,
                    player = player,
                    colors = colors,
                    track = track,
                    useWave = useWave,
                    view = view,
                    onView = { setView(it) },
                    positionMs = position,
                    onSeek = { ms ->
                        player.seek(ms)
                        position = ms
                    },
                    favorite = id != null && id in favs,
                    onFavorite = { if (id != null) app.appScope.launch { app.playlists.toggleFavorite(id) } },
                    onMenu = { track?.let { sheets.open(Sheet.PlayerMenu(it)) } },
                    onClose = onClose,
                    closeDrag = closeDrag,
                    closeEnd = closeEnd,
                    onQueue = { queueOpen = true },
                    onOpenPipeline = { sheets.open(Sheet.AudioPipeline(onOpenEqualizer)) },
                    onQuickEqualizer = openEqQuick,
                    viz = vizSlot,
                    lyrics = lyricsSlot,
                )
            } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { d -> closeDrag(d) },
                        onDragStopped = { velocity -> if (velocity > 2400f) onClose() else closeEnd() },
                    ).statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TopBar(
                    s,
                    sleepLabel(sleep),
                    lyricsOn = view == "LYRICS",
                    vizOn = view == "VIZ",
                    accent = colors.accent,
                    onClose = onClose,
                    onViz = { setView(if (view == "VIZ") "COVER" else "VIZ") },
                    onLyrics = { setView(if (view == "LYRICS") "COVER" else "LYRICS") },
                    onQueue = { queueOpen = true },
                    // El mismo menú ⋯ del diseño Portada (ahí está "Diseño del reproductor" para volver).
                    onMenu = { track?.let { sheets.open(Sheet.PlayerMenu(it)) } },
                )

                if (s.currentId == null) {
                    Spacer(Modifier.weight(1f))
                    Text("No hay nada sonando", style = T.h2, color = ink.text)
                    Spacer(Modifier.height(6.dp))
                    Text("Elige una canción en tu biblioteca.", style = T.small, color = ink.text.copy(alpha = 0.6f))
                    Spacer(Modifier.weight(1f))
                    return@Column
                }

                Spacer(Modifier.weight(0.5f))
                // La carátula, la letra o el visualizador, en el mismo espacio.
                Crossfade(
                    view,
                    animationSpec = tween(260),
                    label = "center",
                    modifier =
                        Modifier
                            .weight(6f)
                            .fillMaxWidth(),
                ) { mode ->
                    if (mode == "VIZ") {
                        // En el tema claro el visualizador se dibuja invertido (tinta oscura sobre
                        // el fondo claro), sin cuadro: ver VisualizerView.
                        VisualizerView(
                            artwork = s.artwork,
                            artKey = s.artKey,
                            isPlaying = s.isPlaying,
                            style = vizStyle,
                            colors = vizColors,
                            onStyle = { st -> app.appScope.launch { app.settings.set(SettingsRepository.VIZ_STYLE, st.id) } },
                            onTap = { player.toggle() },
                            onOpenSettings = { sheets.open(Sheet.Visualizer(colors.accent)) },
                            modifier = Modifier.fillMaxSize(),
                            notes = noteLook,
                            noteA4 = appSettings?.noteA4 ?: 440f,
                        )
                    } else if (mode == "LYRICS") {
                        LyricsView(
                            trackId = s.currentId,
                            positionMs = position,
                            accent = colors.accent,
                            onSeek = { ms ->
                                player.seek(ms)
                                position = ms
                            },
                            onEdit = { s.currentId?.let { id -> sheets.open(Sheet.Lyrics(id, s.title, s.artist)) } },
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            SwipeArtwork(
                                state = s,
                                player = player,
                                onDragDown = closeDrag,
                                onDragDownEnd = closeEnd,
                                onSwipeUp = { queueOpen = true },
                                modifier = Modifier.aspectRatio(1f),
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(0.5f))

                TrackTitle(s)
                Spacer(Modifier.height(6.dp))

                val totalMs = s.durationMs.takeIf { it > 0L } ?: (track?.durationMs ?: 0L)
                if (useWave) {
                    val dur = totalMs.coerceAtLeast(1L)
                    var preview by remember(s.currentId) { mutableStateOf<Float?>(null) }
                    val shownPos = preview?.let { (it * dur).toLong() } ?: position
                    WaveSeekBar(
                        trackKey = s.currentId,
                        fraction = position.toFloat() / dur,
                        durationMs = totalMs,
                        accent = colors.accent,
                        onSeek = { f ->
                            val ms = (f * dur).toLong()
                            player.seek(ms)
                            position = ms
                        },
                        onPreviewFraction = { preview = it },
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        Text(fmtDuration(shownPos), style = T.tiny, color = ink.text.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                        Text("−" + fmtDuration((totalMs - shownPos).coerceAtLeast(0L)), style = T.tiny, color = ink.text.copy(alpha = 0.7f))
                    }
                } else {
                    LineSeekBar(
                        positionMs = position,
                        durationMs = totalMs,
                        color = colors.accent,
                        badge = qualityText(track),
                        onSeek = { ms ->
                            player.seek(ms)
                            position = ms
                        },
                        onBadgeClick = { sheets.open(Sheet.AudioPipeline(onOpenEqualizer)) },
                    )
                }
                Spacer(Modifier.height(14.dp))

                MainControls(s, player, colors.accent)
                Spacer(Modifier.height(16.dp))
                val id = s.currentId
                SecondaryControls(
                    s = s,
                    accent = colors.accent,
                    favorite = id != null && id in favs,
                    sleeping = sleep.active,
                    onShuffle = { player.setShuffle(!s.shuffle) },
                    onRepeat = { player.cycleRepeat() },
                    onFavorite = { if (id != null) app.appScope.launch { app.playlists.toggleFavorite(id) } },
                    onAddToList = { if (id != null) sheets.open(Sheet.AddToPlaylist(listOf(id))) },
                    onTimer = { sheets.open(Sheet.SleepTimer) },
                    onEqualizer = openEqQuick,
                )
                Spacer(Modifier.height(8.dp))
            }
            }

            AnimatedVisibility(
                visible = queueOpen,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = if (appDark) 0.45f else 0.25f))
                        .pointerInput(Unit) { detectTapGestures { queueOpen = false } },
                )
            }
            AnimatedVisibility(
                visible = queueOpen,
                enter = slideInVertically(spring(dampingRatio = 0.85f, stiffness = 420f)) { it },
                exit = slideOutVertically(tween(220)) { it },
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                QueueSheet(
                    items = queue,
                    currentIndex = s.index,
                    accent = colors.accent,
                    onPlay = { player.playAt(it) },
                    onRemove = { player.removeAt(it) },
                    onMove = { from, to -> player.moveItem(from, to) },
                    onClose = { queueOpen = false },
                )
            }
        }
    }
}

/**
 * Fondo: la carátula muy desenfocada con dos brillos del color de la canción. En el tema oscuro
 * se oscurece; en el claro se cubre con un velo blanco para que el texto oscuro se lea.
 */
@Composable
private fun PlayerBackdrop(
    artwork: String?,
    colors: PlayerColors,
) {
    val solid = LocalSolid.current
    val ink = LocalPlayerInk.current
    val glow = if (ink.dark) 1f else 0.7f
    Box(
        Modifier
            .fillMaxSize()
            .background(ink.bg)
            .drawBehind {
                val w = size.width
                val h = size.height
                drawCircle(
                    Brush.radialGradient(
                        listOf(colors.glowTop.copy(alpha = 0.55f * glow), Color.Transparent),
                        center = Offset(w * 0.2f, h * 0.12f),
                        radius = w * 1.1f,
                    ),
                    radius = w * 1.1f,
                    center = Offset(w * 0.2f, h * 0.12f),
                )
                drawCircle(
                    Brush.radialGradient(
                        listOf(colors.glowBottom.copy(alpha = 0.45f * glow), Color.Transparent),
                        center = Offset(w * 0.9f, h * 0.95f),
                        radius = w * 1.0f,
                    ),
                    radius = w * 1.0f,
                    center = Offset(w * 0.9f, h * 0.95f),
                )
            },
    ) {
        // El desenfoque real solo existe desde Android 12; antes de eso quedan los brillos de color.
        if (!solid && artwork != null) {
            AnimatedContent(
                targetState = artwork,
                transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) },
                label = "backdrop",
            ) { art ->
                AsyncImage(
                    model = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.35f
                                scaleY = 1.35f
                                alpha = 0.55f
                            }.blur(70.dp),
                )
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    if (ink.dark) {
                        Brush.verticalGradient(
                            0f to ink.veil.copy(alpha = 0.25f),
                            0.55f to ink.veil.copy(alpha = 0.35f),
                            1f to ink.veil.copy(alpha = 0.75f),
                        )
                    } else {
                        Brush.verticalGradient(
                            0f to ink.veil.copy(alpha = 0.45f),
                            0.55f to ink.veil.copy(alpha = 0.55f),
                            1f to ink.veil.copy(alpha = 0.82f),
                        )
                    },
                ),
        )
    }
}

@Composable
private fun TopBar(
    s: PlayerUiState,
    sleepText: String?,
    lyricsOn: Boolean,
    vizOn: Boolean,
    accent: Color,
    onClose: () -> Unit,
    onViz: () -> Unit,
    onLyrics: () -> Unit,
    onQueue: () -> Unit,
    onMenu: () -> Unit,
) {
    val ink = LocalPlayerInk.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(BI.Down, "Cerrar reproductor", ink.text, onClose)
        Spacer(Modifier.width(8.dp))
        RoundIcon(BI.Wave, if (vizOn) "Ver la carátula" else "Ver el visualizador", if (vizOn) accent else ink.text, onViz)
        Column(
            Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("SONANDO", style = T.overline, color = ink.text.copy(alpha = 0.6f), maxLines = 1)
            when {
                sleepText != null -> Text(sleepText, style = T.tiny, color = ink.text.copy(alpha = 0.85f), maxLines = 1)
                s.count > 1 -> Text("${s.index + 1} de ${s.count}", style = T.tiny, color = ink.text.copy(alpha = 0.6f))
            }
        }
        RoundIcon(BI.Lyrics, if (lyricsOn) "Ver la carátula" else "Ver la letra", if (lyricsOn) accent else ink.text, onLyrics)
        Spacer(Modifier.width(8.dp))
        RoundIcon(BI.Queue, "Abrir la cola", ink.text, onQueue)
        Spacer(Modifier.width(8.dp))
        RoundIcon(BI.More, "Más opciones (diseño del reproductor y más)", ink.text, onMenu)
    }
}

/**
 * Carátula que sigue al dedo. Al soltarla pasada cierta distancia sale volando hacia ese lado,
 * cambia la canción y la nueva carátula entra por el lado contrario con un pequeño rebote.
 */
@Composable
private fun SwipeArtwork(
    state: PlayerUiState,
    player: PlayerConnection,
    onDragDown: (Float) -> Unit,
    onDragDownEnd: () -> Unit,
    onSwipeUp: () -> Unit,
    modifier: Modifier = Modifier,
    corner: Dp = 18.dp,
    shadow: Boolean = true,
    shrinkWhenPaused: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val s by rememberUpdatedState(state)
    val dragDown by rememberUpdatedState(onDragDown)
    val dragDownEnd by rememberUpdatedState(onDragDownEnd)
    val swipeUp by rememberUpdatedState(onSwipeUp)

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val dragX = remember { Animatable(0f) }
        // +1 = la canción nueva entra por la derecha (siguiente), −1 = por la izquierda (anterior).
        var pendingDir by remember { mutableIntStateOf(0) }
        var lastId by remember { mutableStateOf(state.currentId) }
        var lastIndex by remember { mutableIntStateOf(state.index) }

        LaunchedEffect(state.currentId) {
            // Se guarda todo antes de animar: si la canción vuelve a cambiar a mitad de la
            // animación, este efecto se cancela y el siguiente parte de datos correctos.
            val prev = lastId
            val prevIndex = lastIndex
            val requested = pendingDir
            lastId = state.currentId
            lastIndex = state.index
            pendingDir = 0
            if (prev != null && state.currentId != prev) {
                val dir =
                    when {
                        requested != 0 -> requested
                        state.index < prevIndex -> -1
                        else -> 1
                    }
                dragX.snapTo(dir * widthPx * 0.85f)
                dragX.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 340f))
            }
        }

        // Pausa: la carátula se encoge un poco; al reproducir vuelve con un rebote suave.
        val pausedScale by animateFloatAsState(
            if (state.isPlaying || !shrinkWhenPaused) 1f else 0.88f,
            spring(dampingRatio = 0.55f, stiffness = 260f),
            label = "pausedScale",
        )

        // Ícono grande que aparece y se desvanece al tocar la carátula.
        var flashIcon by remember { mutableStateOf<ImageVector?>(null) }
        var flashCount by remember { mutableIntStateOf(0) }
        val flashAlpha = remember { Animatable(0f) }
        val flashScale = remember { Animatable(1f) }
        LaunchedEffect(flashCount) {
            if (flashCount == 0) return@LaunchedEffect
            flashAlpha.snapTo(1f)
            flashScale.snapTo(0.7f)
            launch { flashScale.animateTo(1.15f, tween(420)) }
            delay(160)
            flashAlpha.animateTo(0f, tween(300))
        }
        fun flash(icon: ImageVector) {
            flashIcon = icon
            flashCount++
        }

        fun settle() = scope.launch { dragX.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 420f)) }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            flash(if (s.isPlaying) BI.Pause else BI.Play)
                            player.toggle()
                        },
                        onDoubleTap = { pos ->
                            val w = size.width
                            when {
                                pos.x < w / 3f -> {
                                    player.seekBy(-10_000)
                                    flash(BI.Prev)
                                }
                                pos.x > w * 2f / 3f -> {
                                    player.seekBy(10_000)
                                    flash(BI.Next)
                                }
                                else -> {
                                    flash(if (s.isPlaying) BI.Pause else BI.Play)
                                    player.toggle()
                                }
                            }
                        },
                    )
                }.pointerInput(Unit) {
                    var axis = 0 // 0 = sin decidir, 1 = horizontal, 2 = vertical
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
                                // Si no hay canción hacia ese lado, la carátula se resiste.
                                val towardNext = dragX.value + amount.x < 0f
                                val free = if (towardNext) s.hasNext else s.hasPrevious
                                val step = amount.x * if (free) 1f else 0.25f
                                scope.launch { dragX.snapTo(dragX.value + step) }
                            } else {
                                totalY += amount.y
                                if (totalY > 0f) dragDown(amount.y)
                            }
                        },
                        onDragEnd = {
                            if (axis == 1) {
                                val threshold = widthPx * 0.28f
                                when {
                                    dragX.value < -threshold && s.hasNext -> {
                                        pendingDir = 1
                                        scope.launch {
                                            dragX.animateTo(-widthPx, tween(170))
                                            player.nextTrack()
                                            delay(700)
                                            // Si por algo no cambió la canción, la carátula vuelve.
                                            if (pendingDir != 0) {
                                                pendingDir = 0
                                                settle()
                                            }
                                        }
                                    }
                                    dragX.value > threshold && s.hasPrevious -> {
                                        pendingDir = -1
                                        scope.launch {
                                            dragX.animateTo(widthPx, tween(170))
                                            player.previousTrack()
                                            delay(700)
                                            if (pendingDir != 0) {
                                                pendingDir = 0
                                                settle()
                                            }
                                        }
                                    }
                                    else -> settle()
                                }
                            } else if (axis == 2) {
                                if (totalY < -size.height * 0.15f) swipeUp()
                                if (totalY > 0f) dragDownEnd()
                            }
                        },
                        onDragCancel = {
                            settle()
                            if (axis == 2 && totalY > 0f) dragDownEnd()
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val progress = (abs(dragX.value) / widthPx).coerceIn(0f, 1f)
                        translationX = dragX.value
                        rotationZ = dragX.value / widthPx * 5f
                        val sc = pausedScale * (1f - progress * 0.12f)
                        scaleX = sc
                        scaleY = sc
                        alpha = 1f - progress * 0.6f
                    }.then(
                        if (shadow) {
                            Modifier.shadow(
                                if (LocalPlayerInk.current.dark) 24.dp else 16.dp,
                                RoundedCornerShape(corner),
                                ambientColor = Color.Black,
                                spotColor = Color.Black,
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Thumb(state.artwork, state.artKey, Modifier.fillMaxSize(), corner = corner, icon = BI.Music)
            }

            val icon = flashIcon
            if (icon != null) {
                Box(
                    Modifier
                        .size(84.dp)
                        .graphicsLayer {
                            alpha = flashAlpha.value
                            scaleX = flashScale.value
                            scaleY = flashScale.value
                        }.clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }
        }
    }
}

/** Título que se desliza solo si no cabe, y cambia con una pequeña animación entre canciones. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackTitle(s: PlayerUiState) {
    AnimatedContent(
        targetState = Triple(s.currentId, s.title, listOf(s.artist, s.album).filter { it.isNotBlank() }.joinToString(" · ")),
        transitionSpec = {
            (fadeIn(tween(260, delayMillis = 90)) + slideInVertically(tween(260, delayMillis = 90)) { it / 3 }) togetherWith
                fadeOut(tween(120))
        },
        label = "title",
    ) { (_, title, subtitle) ->
        val ink = LocalPlayerInk.current
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                title,
                style = T.big,
                color = ink.text,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = T.body,
                color = ink.text.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun MainControls(
    s: PlayerUiState,
    player: PlayerConnection,
    accent: Color,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HoldButton(BI.Prev, "Anterior (mantén para retroceder)", onTap = { player.previous() }, onHoldStep = { player.seekBy(-5_000) })
        HoldButton(
            icon = null,
            description = if (s.isPlaying) "Pausar" else "Reproducir",
            size = 76.dp,
            background = accent,
            onTap = { player.toggle() },
            onHoldStep = null,
        ) {
            AnimatedContent(
                targetState = s.isPlaying,
                transitionSpec = {
                    (scaleIn(tween(200), initialScale = 0.5f) + fadeIn(tween(200))) togetherWith
                        (scaleOut(tween(150), targetScale = 0.5f) + fadeOut(tween(150)))
                },
                label = "playPause",
            ) { playing ->
                Icon(
                    if (playing) BI.Pause else BI.Play,
                    null,
                    tint = LocalPlayerInk.current.onAccent,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
        HoldButton(BI.Next, "Siguiente (mantén para adelantar)", onTap = { player.next() }, onHoldStep = { player.seekBy(5_000) })
    }
}

/**
 * Botón redondo que se hunde al tocarlo y rebota al soltarlo.
 * Con [onHoldStep], mantenerlo presionado repite esa acción (adelantar / retroceder) hasta soltar.
 */
@Composable
private fun HoldButton(
    icon: ImageVector?,
    description: String,
    onTap: () -> Unit,
    onHoldStep: (() -> Unit)?,
    size: Dp = 60.dp,
    background: Color = Color.Transparent,
    content: @Composable (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHoldStep)
    Box(
        Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }.clip(CircleShape)
            .background(background)
            .semantics {
                contentDescription = description
                role = Role.Button
            }.pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        scope.launch { scale.animateTo(0.86f, tween(90)) }
                        var held = false
                        val step = hold
                        val job =
                            if (step != null) {
                                scope.launch {
                                    delay(420)
                                    held = true
                                    while (isActive) {
                                        step()
                                        delay(180)
                                    }
                                }
                            } else {
                                null
                            }
                        val released = tryAwaitRelease()
                        job?.cancel()
                        scope.launch { scale.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 600f)) }
                        if (released && !held) tap()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) {
            content()
        } else if (icon != null) {
            Icon(icon, null, tint = LocalPlayerInk.current.text, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun SecondaryControls(
    s: PlayerUiState,
    accent: Color,
    favorite: Boolean,
    sleeping: Boolean,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onFavorite: () -> Unit,
    onAddToList: () -> Unit,
    onTimer: () -> Unit,
    onEqualizer: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToggleIcon(BI.Shuffle, if (s.shuffle) "Aleatorio activado" else "Aleatorio desactivado", s.shuffle, accent, onShuffle)
        ToggleIcon(
            if (s.repeat == Player.REPEAT_MODE_ONE) BI.RepeatOne else BI.Repeat,
            when (s.repeat) {
                Player.REPEAT_MODE_ONE -> "Repetir una"
                Player.REPEAT_MODE_ALL -> "Repetir todas"
                else -> "Sin repetición"
            },
            s.repeat != Player.REPEAT_MODE_OFF,
            accent,
            onRepeat,
        )
        ToggleIcon(if (favorite) BI.HeartFill else BI.Heart, if (favorite) "Quitar de favoritas" else "Añadir a favoritas", favorite, accent, onFavorite)
        ToggleIcon(BI.PlaylistAdd, "Añadir a una lista", false, accent, onAddToList)
        ToggleIcon(BI.Timer, if (sleeping) "Temporizador activo" else "Temporizador", sleeping, accent, onTimer)
        ToggleIcon(BI.Sliders, "Ecualizador", false, accent, onEqualizer)
    }
}

/** Ícono pequeño que se enciende con el color de la canción y muestra un punto debajo cuando está activo. */
@Composable
private fun ToggleIcon(
    icon: ImageVector,
    description: String,
    on: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(if (on) accent else LocalPlayerInk.current.text.copy(alpha = 0.75f), tween(200), label = "toggle")
    val dot by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.5f), label = "dot")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        HoldButton(icon = null, description = description, size = 48.dp, onTap = onClick, onHoldStep = null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Box(
            Modifier
                .size(4.dp)
                .graphicsLayer {
                    scaleX = dot
                    scaleY = dot
                }.clip(CircleShape)
                .background(accent),
        )
    }
}

@Composable
private fun RoundIcon(
    icon: ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit,
) {
    HoldButton(
        icon = null,
        description = description,
        size = 40.dp,
        background = LocalPlayerInk.current.chip,
        onTap = onClick,
        onHoldStep = null,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

// ---------------------------------------------------------------- diseño "Portada"

/**
 * Diseño "Portada": la carátula completa de borde a borde arriba (detrás de la barra de estado),
 * que se funde con el fondo desenfocado; encima, la línea de formato. Debajo: título con
 * favorita y ⋯, la línea de la letra que suena, una barra de progreso delgada con la calidad,
 * los controles y una fila con letra, visualizador, salida, ecualizador y cola. Sin barra de
 * volumen. Los gestos de la carátula son los mismos del diseño clásico.
 * La letra y el visualizador ocupan el lugar de la carátula.
 */
@Composable
private fun PortadaPlayer(
    s: PlayerUiState,
    player: PlayerConnection,
    colors: PlayerColors,
    track: TrackEntity?,
    useWave: Boolean,
    view: String,
    onView: (String) -> Unit,
    positionMs: Long,
    onSeek: (Long) -> Unit,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onMenu: () -> Unit,
    onClose: () -> Unit,
    closeDrag: (Float) -> Unit,
    closeEnd: () -> Unit,
    onQueue: () -> Unit,
    onOpenPipeline: () -> Unit,
    onQuickEqualizer: () -> Unit,
    viz: @Composable (Modifier) -> Unit,
    lyrics: @Composable (Modifier) -> Unit,
) {
    val ink = LocalPlayerInk.current
    val app = LocalContext.current.container
    val out by app.audioEffects.output.collectAsStateWithLifecycle()
    val route by app.outputs.route.collectAsStateWithLifecycle()
    val tint = lerp(ink.text, colors.accent, 0.3f)
    val onCover = view == "COVER"
    // Sobre la carátula el texto va blanco con sombra; sobre la letra o el visualizador, el del tema.
    val topInk = if (onCover) Color.White else ink.text
    val shadowed = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 6f)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val coverH = minOf(maxWidth, maxHeight * 0.5f)
        Column(
            Modifier
                .fillMaxSize()
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { d -> closeDrag(d) },
                    onDragStopped = { velocity -> if (velocity > 2400f) onClose() else closeEnd() },
                ),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(coverH),
            ) {
                Crossfade(view, animationSpec = tween(260), label = "portada") { mode ->
                    when (mode) {
                        "VIZ" -> viz(Modifier.fillMaxSize().statusBarsPadding().padding(top = 40.dp, start = 12.dp, end = 12.dp))
                        "LYRICS" -> lyrics(Modifier.fillMaxSize().statusBarsPadding().padding(top = 40.dp, start = 20.dp, end = 20.dp))
                        else ->
                            // La carátula se desvanece en su último 40 % hacia el fondo desenfocado.
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        drawRect(
                                            Brush.verticalGradient(0.6f to Color.Black, 1f to Color.Transparent),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    },
                            ) {
                                SwipeArtwork(
                                    state = s,
                                    player = player,
                                    onDragDown = closeDrag,
                                    onDragDownEnd = closeEnd,
                                    onSwipeUp = onQueue,
                                    modifier = Modifier.fillMaxSize(),
                                    corner = 0.dp,
                                    shadow = false,
                                    shrinkWhenPaused = false,
                                )
                            }
                    }
                }
                if (onCover) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Transparent))),
                    )
                }
                // Arriba: la rayita (tocarla cierra) y de dónde suena.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(width = 96.dp, height = 22.dp)
                            .clickable(onClickLabel = "Cerrar reproductor") { onClose() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(width = 38.dp, height = 4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(topInk.copy(alpha = 0.75f)),
                        )
                    }
                    if (s.album.isNotBlank()) {
                        Text(
                            "Reproduciendo · ${s.album}",
                            style = T.small.copy(fontSize = 12.5.sp, shadow = if (onCover) shadowed else null),
                            color = topInk.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 40.dp),
                        )
                    }
                }
                if (onCover) {
                    val line = formatLine(track, out)
                    if (line.isNotEmpty()) {
                        Text(
                            line,
                            style = T.tiny.copy(fontSize = 11.5.sp, shadow = shadowed),
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 10.dp),
                        )
                    }
                }
            }

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.height(10.dp))
                PortadaTitle(s, tint, favorite, onFavorite, onMenu)
                Spacer(Modifier.weight(0.7f))
                LyricPeek(
                    trackId = s.currentId,
                    positionMs = positionMs,
                    accent = colors.accent,
                    color = tint.copy(alpha = 0.75f),
                    onOpen = { onView(if (view == "LYRICS") "COVER" else "LYRICS") },
                )
                Spacer(Modifier.height(10.dp))
                val totalMs = s.durationMs.takeIf { it > 0L } ?: (track?.durationMs ?: 0L)
                if (useWave) {
                    val dur = totalMs.coerceAtLeast(1L)
                    var preview by remember(s.currentId) { mutableStateOf<Float?>(null) }
                    val shownPos = preview?.let { (it * dur).toLong() } ?: positionMs
                    WaveSeekBar(
                        trackKey = s.currentId,
                        fraction = positionMs.toFloat() / dur,
                        durationMs = totalMs,
                        accent = colors.accent,
                        barHeight = 46.dp,
                        onSeek = { f -> onSeek((f * dur).toLong()) },
                        onPreviewFraction = { preview = it },
                    )
                    SeekTimesRow(at = shownPos, dur = dur, badge = qualityText(track), onBadgeClick = onOpenPipeline)
                } else {
                    LineSeekBar(
                        positionMs = positionMs,
                        durationMs = totalMs,
                        color = tint,
                        badge = qualityText(track),
                        onSeek = onSeek,
                        onBadgeClick = onOpenPipeline,
                    )
                }
                Spacer(Modifier.weight(1f))
                PortadaControls(s, player, colors.accent)
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ToggleIcon(BI.Lyrics, if (view == "LYRICS") "Ver la carátula" else "Ver la letra", view == "LYRICS", colors.accent) {
                        onView(if (view == "LYRICS") "COVER" else "LYRICS")
                    }
                    ToggleIcon(BI.Wave, if (view == "VIZ") "Ver la carátula" else "Ver el visualizador", view == "VIZ", colors.accent) {
                        onView(if (view == "VIZ") "COVER" else "VIZ")
                    }
                    ToggleIcon(BI.Headphones, "Salida de audio y calidad", false, colors.accent, onOpenPipeline)
                    ToggleIcon(BI.Sliders, "Ecualizador", false, colors.accent, onQuickEqualizer)
                    ToggleIcon(BI.Queue, "Abrir la cola", false, colors.accent, onQueue)
                }
                val outText =
                    listOfNotNull(
                        route.ifBlank { null },
                        out?.let { o ->
                            fmtKhz(o.sampleRate) + if (o.outEncoding == C.ENCODING_PCM_FLOAT) " float" else " · 16 bits"
                        },
                    ).joinToString(" · ")
                if (outText.isNotEmpty()) {
                    Text(
                        outText,
                        style = T.small.copy(fontSize = 12.5.sp),
                        color = ink.text.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenPipeline() }
                                .padding(top = 4.dp, bottom = 2.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

/** Título y artista a la izquierda; favorita y ⋯ en botones redondos a la derecha. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PortadaTitle(
    s: PlayerUiState,
    tint: Color,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            targetState = Triple(s.currentId, s.title, s.artist),
            transitionSpec = {
                (fadeIn(tween(260, delayMillis = 90)) + slideInVertically(tween(260, delayMillis = 90)) { it / 3 }) togetherWith
                    fadeOut(tween(120))
            },
            label = "portadaTitle",
            modifier = Modifier.weight(1f),
        ) { (_, title, artist) ->
            Column {
                Text(
                    title,
                    style = T.big.copy(fontSize = 25.sp),
                    color = tint,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
                Text(
                    artist,
                    style = T.body.copy(fontSize = 19.sp, lineHeight = 24.sp),
                    color = tint.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        CircleIcon(if (favorite) BI.HeartFill else BI.Heart, if (favorite) "Quitar de favoritas" else "Añadir a favoritas", tint, onFavorite)
        Spacer(Modifier.width(10.dp))
        CircleIcon(BI.More, "Más opciones", tint, onMenu)
    }
}

@Composable
private fun CircleIcon(
    icon: ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit,
) {
    HoldButton(
        icon = null,
        description = description,
        size = 44.dp,
        background = LocalPlayerInk.current.chip,
        onTap = onClick,
        onHoldStep = null,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(21.dp))
    }
}

/** Anterior, reproducir/pausar y siguiente grandes y sin círculo; aleatorio y repetir suaves a los lados. */
@Composable
private fun PortadaControls(
    s: PlayerUiState,
    player: PlayerConnection,
    accent: Color,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToggleIcon(BI.Shuffle, if (s.shuffle) "Aleatorio activado" else "Aleatorio desactivado", s.shuffle, accent) { player.setShuffle(!s.shuffle) }
        HoldButton(null, "Anterior (mantén para retroceder)", onTap = { player.previous() }, onHoldStep = { player.seekBy(-5_000) }, size = 64.dp) {
            Icon(BI.Prev, null, tint = accent.copy(alpha = 0.75f), modifier = Modifier.size(34.dp))
        }
        HoldButton(null, if (s.isPlaying) "Pausar" else "Reproducir", onTap = { player.toggle() }, onHoldStep = null, size = 84.dp) {
            AnimatedContent(
                targetState = s.isPlaying,
                transitionSpec = {
                    (scaleIn(tween(200), initialScale = 0.5f) + fadeIn(tween(200))) togetherWith
                        (scaleOut(tween(150), targetScale = 0.5f) + fadeOut(tween(150)))
                },
                label = "portadaPlay",
            ) { playing ->
                Icon(if (playing) BI.Pause else BI.Play, null, tint = accent, modifier = Modifier.size(54.dp))
            }
        }
        HoldButton(null, "Siguiente (mantén para adelantar)", onTap = { player.next() }, onHoldStep = { player.seekBy(5_000) }, size = 64.dp) {
            Icon(BI.Next, null, tint = accent, modifier = Modifier.size(34.dp))
        }
        ToggleIcon(
            if (s.repeat == Player.REPEAT_MODE_ONE) BI.RepeatOne else BI.Repeat,
            when (s.repeat) {
                Player.REPEAT_MODE_ONE -> "Repetir una"
                Player.REPEAT_MODE_ALL -> "Repetir todas"
                else -> "Sin repetición"
            },
            s.repeat != Player.REPEAT_MODE_OFF,
            accent,
        ) { player.cycleRepeat() }
    }
}

/**
 * Barra de progreso delgada: tocar o arrastrar salta a ese punto (mientras se arrastra crece un
 * poco y los tiempos muestran a dónde va). En medio de los tiempos va la calidad de la canción.
 */
@Composable
private fun LineSeekBar(
    positionMs: Long,
    durationMs: Long,
    color: Color,
    badge: String,
    onSeek: (Long) -> Unit,
    onBadgeClick: (() -> Unit)? = null,
) {
    val ink = LocalPlayerInk.current
    val dur = durationMs.coerceAtLeast(1L)
    val seek by rememberUpdatedState(onSeek)
    val total by rememberUpdatedState(dur)
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: (positionMs.toFloat() / dur).coerceIn(0f, 1f)
    val trackColor = ink.text.copy(alpha = 0.18f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .pointerInput(Unit) {
                detectTapGestures { o -> seek(((o.x / size.width).coerceIn(0f, 1f) * total).toLong()) }
            }.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = {
                        drag?.let { f -> seek((f * total).toLong()) }
                        drag = null
                    },
                    onDragCancel = { drag = null },
                ) { change, _ ->
                    change.consume()
                    drag = (change.position.x / size.width).coerceIn(0f, 1f)
                }
            }.drawBehind {
                val y = size.height / 2f
                val thick = if (drag != null) 7.dp.toPx() else 4.dp.toPx()
                drawLine(trackColor, Offset(0f, y), Offset(size.width, y), thick, StrokeCap.Round)
                drawLine(color, Offset(0f, y), Offset(size.width * shown, y), thick, StrokeCap.Round)
                drawCircle(color, if (drag != null) 8.dp.toPx() else 6.dp.toPx(), Offset(size.width * shown, y))
            },
    )
    val at = (shown * dur).toLong()
    SeekTimesRow(at = at, dur = dur, badge = badge, onBadgeClick = onBadgeClick)
}

@Composable
private fun SeekTimesRow(
    at: Long,
    dur: Long,
    badge: String,
    onBadgeClick: (() -> Unit)? = null,
) {
    val ink = LocalPlayerInk.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(fmtDuration(at), style = T.small.copy(fontSize = 12.5.sp), color = ink.text.copy(alpha = 0.65f))
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            if (badge.isNotEmpty()) {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .then(if (onBadgeClick != null) Modifier.clickable { onBadgeClick() } else Modifier)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(BI.Wave, null, tint = ink.text.copy(alpha = 0.65f), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(badge, style = T.small.copy(fontSize = 12.5.sp), color = ink.text.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Text("−" + fmtDuration((dur - at).coerceAtLeast(0L)), style = T.small.copy(fontSize = 12.5.sp), color = ink.text.copy(alpha = 0.65f))
    }
}

/**
 * La línea de la letra que suena ahora, con una notita. Antes de la primera línea y en las partes
 * sin letra dice "Por ahora, solo el ritmo". Tocarla abre la letra completa.
 */
@Composable
private fun LyricPeek(
    trackId: Long?,
    positionMs: Long,
    accent: Color,
    color: Color,
    onOpen: () -> Unit,
) {
    val repo = LocalContext.current.container.lyrics
    val changes by repo.changes.collectAsStateWithLifecycle()
    val lyrics by produceState<Lyrics?>(null, trackId, changes) { value = trackId?.let { repo.forTrack(it) } }
    val offset = remember(trackId, changes) { trackId?.let { repo.offsetOf(it) } ?: 0L }
    val l = lyrics
    val text =
        when {
            l == null -> "Sin letra · toca para añadirla"
            !l.synced -> l.lines.firstOrNull { it.text.isNotBlank() }?.text?.trim() ?: "Ver la letra"
            else -> {
                val i = l.lines.indexOfLast { it.timeMs <= positionMs - offset + 200 }
                l.lines.getOrNull(i)?.text?.trim().orEmpty().ifEmpty { "Por ahora, solo el ritmo" }
            }
        }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClickLabel = "Ver la letra") { onOpen() }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(BI.Music, null, tint = accent, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        AnimatedContent(
            targetState = text,
            transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 2 }) togetherWith fadeOut(tween(120)) },
            label = "lyricPeek",
            modifier = Modifier.weight(1f, fill = false),
        ) { line ->
            Text(line, style = T.body.copy(fontSize = 17.sp, lineHeight = 22.sp), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(4.dp))
        Icon(BI.Chevron, null, tint = color.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
    }
}

/** "FLAC · 24 bits · 96 kHz · 3294 kbps · Estéreo" con lo que se sepa de la canción que suena. */
private fun formatLine(
    track: TrackEntity?,
    out: OutputInfo?,
): String {
    val parts = ArrayList<String>()
    track?.format?.takeIf { it.isNotBlank() }?.let { parts += it }
    if ((track?.bits ?: 0) > 0) parts += "${track?.bits} bits"
    val rate = track?.sampleRate?.takeIf { it > 0 } ?: out?.sampleRate ?: 0
    if (rate > 0) parts += fmtKhz(rate)
    if ((track?.bitrate ?: 0) > 0) parts += "${track?.bitrate} kbps"
    when (out?.channels) {
        1 -> parts += "Mono"
        2 -> parts += "Estéreo"
        null -> Unit
        else -> parts += "${out?.channels} canales"
    }
    return parts.joinToString(" · ")
}

/** Lo que va entre los tiempos: la calidad en palabras (nada para las normales). */
private fun qualityText(track: TrackEntity?): String {
    if (track == null) return ""
    return when (AudioFormat.quality(track.format, track.bitrate, track.bits, track.sampleRate)) {
        AudioQuality.HIRES -> "Audio sin pérdida de alta resolución"
        AudioQuality.SQ -> "Audio sin pérdida"
        AudioQuality.HQ -> "Alta calidad"
        AudioQuality.NONE -> ""
    }
}

private fun fmtKhz(hz: Int): String =
    if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format(java.util.Locale.US, "%.1f kHz", hz / 1000f).replace('.', ',')
