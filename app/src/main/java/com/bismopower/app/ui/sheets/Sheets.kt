package com.bismopower.app.ui.sheets

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import com.bismopower.app.library.CustomCovers
import androidx.compose.runtime.produceState
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bismopower.app.container
import com.bismopower.app.data.SettingsRepository
import com.bismopower.app.data.db.TrackEntity
import com.bismopower.app.library.LrcParser
import com.bismopower.app.library.LyricsRepository
import com.bismopower.app.library.artKey
import com.bismopower.app.library.artUri
import com.bismopower.app.library.toText
import com.bismopower.app.library.trackArtUri
import com.bismopower.app.player.SleepState
import com.bismopower.app.ui.common.BI
import com.bismopower.app.ui.common.Corners
import com.bismopower.app.ui.common.PrimaryButton
import com.bismopower.app.ui.common.Thumb
import com.bismopower.app.ui.common.glass
import com.bismopower.app.ui.common.plural
import com.bismopower.app.ui.player.visualizer.CoverMode
import com.bismopower.app.ui.player.visualizer.PreviewFrame
import com.bismopower.app.ui.player.visualizer.VizPalette
import com.bismopower.app.ui.player.visualizer.VizStyle
import com.bismopower.app.ui.player.visualizer.customColor
import com.bismopower.app.ui.player.visualizer.drawViz
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.mutableIntStateOf
import com.bismopower.app.data.AppSettings
import com.bismopower.app.ui.common.Segmented
import com.bismopower.app.ui.player.visualizer.NoteLook
import com.bismopower.app.ui.player.visualizer.NoteNames
import com.bismopower.app.ui.player.visualizer.NotePreset
import com.bismopower.app.ui.player.visualizer.LETTER_NAMES
import com.bismopower.app.ui.player.visualizer.SOLFEGE_NAMES
import com.bismopower.app.ui.player.visualizer.isSharp
import com.bismopower.app.ui.player.visualizer.noteColors
import com.bismopower.app.ui.player.visualizer.parseNoteHues
import com.bismopower.app.ui.player.visualizer.presetHues
import com.bismopower.app.ui.library.LibraryTarget
import com.bismopower.app.library.AudioFormat
import com.bismopower.app.ui.common.fmtDuration
import com.bismopower.app.ui.theme.LocalBismo
import com.bismopower.app.ui.theme.T
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Las hojas que suben desde abajo con acciones. Se abren desde cualquier pantalla con [LocalSheets]. */
sealed interface Sheet {
    /** Menú de una canción. Con [playlistId] aparece "Quitar de esta lista". */
    data class TrackMenu(
        val track: TrackEntity,
        val playlistId: Long? = null,
    ) : Sheet

    data class AddToPlaylist(
        val trackIds: List<Long>,
    ) : Sheet

    /** Crear una lista (sin [playlistId]) o cambiarle el nombre. [thenAdd] se añaden al crearla. */
    data class NamePlaylist(
        val playlistId: Long? = null,
        val initial: String = "",
        val thenAdd: List<Long> = emptyList(),
    ) : Sheet

    data class PlaylistMenu(
        val id: Long,
        val name: String,
    ) : Sheet

    data object SleepTimer : Sheet

    /** Elegir a qué álbum se mueven estas canciones (o crear uno). */
    data class MoveToAlbum(
        val tracks: List<TrackEntity>,
    ) : Sheet

    /** Desde un álbum: elegir canciones de otros lados para meterlas en él. */
    data class AddToAlbum(
        val albumId: Long,
        val album: String,
        val artist: String,
    ) : Sheet

    /** Confirmar el borrado (solo Android 8 a 10; en los nuevos pregunta Android). */
    data class ConfirmDelete(
        val tracks: List<TrackEntity>,
    ) : Sheet

    /** Pegar o editar la letra de una canción. */
    data class Lyrics(
        val trackId: Long,
        val title: String,
        val artist: String,
    ) : Sheet

    /** Menú ⋯ del reproductor: la canción que suena, el diseño del reproductor e ir al álbum/artista/carpeta. */
    data class PlayerMenu(
        val track: TrackEntity,
    ) : Sheet

    /** Correr la letra de una canción para que coincida con lo que se canta. */
    data class LyricsOffset(
        val trackId: Long,
        val title: String,
    ) : Sheet

    /** Datos de una canción: etiquetas, formato, calidad y dónde está guardada. */
    data class TrackInfo(
        val track: TrackEntity,
    ) : Sheet

    /** Todo lo que el DAC USB conectado le dice a Android (frecuencias, formatos, bit perfect). */
    data object DacDetails : Sheet

    /** Diagrama vertical en vivo de la ruta de la señal (Audio Pipeline: archivo → decodificador → DSP → salida). */
    data class AudioPipeline(
        val onOpenQualitySettings: (() -> Unit)? = null,
    ) : Sheet

    /** Perfiles del ecualizador (lista, nuevo, importar, según la salida). */
    data object EqProfiles : Sheet

    /** Opciones de un perfil: usar, renombrar, duplicar, importar en él, exportar, borrar. */
    data class EqProfileMenu(
        val name: String,
    ) : Sheet

    /** Nombre de un perfil: nuevo ([old] = null) o cambiarle el nombre. */
    data class EqName(
        val old: String?,
    ) : Sheet

    /** Importar el "ParametricEQ.txt" de AutoEQ (en [target] si viene). */
    data class EqImport(
        val target: String?,
    ) : Sheet

    /** Hoja rápida del reproductor: A/B y perfiles; [onOpenFull] lleva a la pantalla completa. */
    data class EqQuick(
        val onOpenFull: () -> Unit,
    ) : Sheet

    /** Elegir de qué proveedor de internet sale la letra de esta canción. */
    data class LyricsProviders(
        val track: TrackEntity,
    ) : Sheet

    /** Buscar una carátula en internet para estas canciones (una, o las seleccionadas). */
    data class CoverSearch(
        val tracks: List<TrackEntity>,
    ) : Sheet

    /** Estilo y color del visualizador. [accent] es el color de la canción (para la paleta "Carátula"). */
    data class Visualizer(
        val accent: Color,
    ) : Sheet
}

@Stable
class SheetController {
    var current by mutableStateOf<Sheet?>(null)
        private set

    fun open(sheet: Sheet) {
        current = sheet
    }

    fun close() {
        current = null
    }
}

val LocalSheets = staticCompositionLocalOf { SheetController() }

fun Context.toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

/** Dibuja la hoja abierta encima de todo. Va al final de la pantalla raíz. */
@Composable
fun SheetHost(controller: SheetController) {
    val current = controller.current
    // Se recuerda la última hoja para que se vea mientras se cierra.
    var last by remember { mutableStateOf<Sheet?>(null) }
    if (current != null) last = current

    AnimatedVisibility(
        visible = current != null,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(200)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { controller.close() },
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = current != null,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = 420f)) { it },
            exit = slideOutVertically(tween(200)) { it },
        ) {
            // Aquí dentro para que se registre de último y gane a los demás "atrás".
            BackHandler { controller.close() }
            val c = LocalBismo.current
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(if (c.dark) Color(0xFF121214) else Color(0xFFF8F9FC))
                    // Que tocar la hoja no la cierre (el fondo oscuro sí la cierra).
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 38.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(c.muted.copy(alpha = 0.35f)),
                )
                Spacer(Modifier.height(12.dp))
                AnimatedContent(
                    targetState = last,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    contentKey = { it?.javaClass },
                    label = "sheet",
                ) { sheet ->
                    Column {
                        when (sheet) {
                            is Sheet.TrackMenu -> TrackMenu(sheet, controller)
                            is Sheet.AddToPlaylist -> AddToPlaylist(sheet, controller)
                            is Sheet.NamePlaylist -> NamePlaylist(sheet, controller)
                            is Sheet.PlaylistMenu -> PlaylistMenu(sheet, controller)
                            Sheet.SleepTimer -> SleepTimerSheet(controller)
                            is Sheet.Visualizer -> VisualizerSheet(sheet)
                            is Sheet.ConfirmDelete -> ConfirmDeleteSheet(sheet, controller)
                            is Sheet.MoveToAlbum -> MoveToAlbumSheet(sheet, controller)
                            is Sheet.AddToAlbum -> AddToAlbumSheet(sheet, controller)
                            is Sheet.Lyrics -> LyricsSheet(sheet, controller)
                            is Sheet.PlayerMenu -> PlayerMenuSheet(sheet, controller)
                            is Sheet.TrackInfo -> TrackInfoSheet(sheet)
                            is Sheet.LyricsOffset -> LyricsOffsetSheet(sheet)
                            is Sheet.CoverSearch -> CoverSearchSheet(sheet, controller)
                            Sheet.EqProfiles -> EqProfilesSheet(controller)
                            Sheet.DacDetails -> DacDetailsSheet()
                            is Sheet.AudioPipeline -> AudioPipelineSheet(sheet, controller)
                            is Sheet.EqProfileMenu -> EqProfileMenuSheet(sheet, controller)
                            is Sheet.EqName -> EqNameSheet(sheet, controller)
                            is Sheet.EqImport -> EqImportSheet(sheet, controller)
                            is Sheet.EqQuick -> EqQuickSheet(sheet, controller)
                            is Sheet.LyricsProviders -> LyricsProvidersSheet(sheet, controller)
                            null -> Unit
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- menú de canción

@Composable
private fun ColumnScope.TrackMenu(
    sheet: Sheet.TrackMenu,
    controller: SheetController,
) {
    val context = LocalContext.current
    val app = context.container
    val t = sheet.track
    val favs by app.playlists.favoriteIds.collectAsState(initial = emptySet())
    val fav = t.id in favs

    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(t.artUri(), t.artKey(), Modifier.size(48.dp), corner = 10.dp, icon = BI.Music)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = T.title, color = LocalBismo.current.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, style = T.small, color = LocalBismo.current.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    SheetRow(BI.PlayNext, "Reproducir después de la actual") {
        app.player.playNext(listOf(t))
        context.toast("Sonará después de la actual")
        controller.close()
    }
    SheetRow(BI.Queue, "Añadir al final de la cola") {
        val added = app.player.addToQueue(listOf(t))
        context.toast(if (added == 0) "Ya está en la cola" else "Añadida a la cola")
        controller.close()
    }
    SheetRow(if (fav) BI.HeartFill else BI.Heart, if (fav) "Quitar de favoritas" else "Añadir a favoritas", highlight = fav) {
        app.appScope.launch { app.playlists.toggleFavorite(t.id) }
    }
    SheetRow(BI.PlaylistAdd, "Añadir a una lista") { controller.open(Sheet.AddToPlaylist(listOf(t.id))) }
    val playlistId = sheet.playlistId
    if (playlistId != null) {
        SheetRow(BI.Close, "Quitar de esta lista") {
            app.appScope.launch { app.playlists.remove(playlistId, t.id) }
            controller.close()
        }
    }
    SheetRow(BI.Lyrics, "Añadir o editar la letra") { controller.open(Sheet.Lyrics(t.id, t.title, t.artist)) }
    SheetRow(BI.Disc, "Mover a otro álbum") { controller.open(Sheet.MoveToAlbum(listOf(t))) }
    CoverRows(t, controller)
    HideRow(t, controller)
    val deleter = LocalDeleter.current
    SheetRow(BI.Trash, "Borrar del teléfono", danger = true) {
        controller.close()
        deleter.request(listOf(t))
    }
}

// ---------------------------------------------------------------- menú del reproductor

/**
 * Menú ⋯ del reproductor (la canción que suena). Lo que no tiene sentido para la que ya suena
 * ("reproducir después", "añadir a la cola") no aparece; sí cambiar el diseño del reproductor,
 * el temporizador e ir a su álbum, artista o carpeta en la Biblioteca.
 */
@Composable
private fun ColumnScope.PlayerMenuSheet(
    sheet: Sheet.PlayerMenu,
    controller: SheetController,
) {
    val context = LocalContext.current
    val app = context.container
    val t = sheet.track
    val favs by app.playlists.favoriteIds.collectAsState(initial = emptySet())
    val fav = t.id in favs
    val settings by app.settings.flow.collectAsState(initial = null)
    val portada = (settings?.playerStyle ?: "PORTADA") == "PORTADA"
    val wave =
        when (settings?.seekBarStyle ?: "AUTO") {
            "WAVE" -> true
            "LINE" -> false
            else -> !portada
        }

    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(t.artUri(), t.artKey(), Modifier.size(48.dp), corner = 10.dp, icon = BI.Music)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, style = T.title, color = LocalBismo.current.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artist, style = T.small, color = LocalBismo.current.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    // Muchas opciones: se desplaza si no cabe.
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
    Column(Modifier.heightIn(max = maxH).verticalScroll(rememberScrollState())) {
        SheetRow(BI.Fullscreen, if (portada) "Diseño del reproductor: Portada (cambiar a Clásico)" else "Diseño del reproductor: Clásico (cambiar a Portada)") {
            app.appScope.launch { app.settings.set(SettingsRepository.PLAYER_STYLE, if (portada) "CLASSIC" else "PORTADA") }
            controller.close()
        }
        SheetRow(BI.Wave, if (wave) "Barra de progreso: Onda (cambiar a Línea)" else "Barra de progreso: Línea (cambiar a Onda)") {
            app.appScope.launch { app.settings.set(SettingsRepository.SEEK_BAR_STYLE, if (wave) "LINE" else "WAVE") }
            controller.close()
        }
        SheetRow(if (fav) BI.HeartFill else BI.Heart, if (fav) "Quitar de favoritas" else "Añadir a favoritas", highlight = fav) {
            app.appScope.launch { app.playlists.toggleFavorite(t.id) }
        }
        SheetRow(BI.PlaylistAdd, "Añadir a una lista") { controller.open(Sheet.AddToPlaylist(listOf(t.id))) }
        SheetRow(BI.Lyrics, "Añadir o editar la letra") { controller.open(Sheet.Lyrics(t.id, t.title, t.artist)) }
        LyricsOnlineRows(t, controller)
        SheetRow(BI.Sliders, "Desfase de la letra") { controller.open(Sheet.LyricsOffset(t.id, t.title)) }
        CoverRows(t, controller)
        SheetRow(BI.Timer, "Temporizador") { controller.open(Sheet.SleepTimer) }
        SheetRow(BI.Disc, "Abrir álbum: ${t.album}") {
            app.libraryTarget.value = LibraryTarget.Album(t.albumId, t.album, t.artist)
            controller.close()
        }
        SheetRow(BI.User, "Abrir artista: ${t.artist}") {
            app.libraryTarget.value = LibraryTarget.Artist(t.artist)
            controller.close()
        }
        SheetRow(BI.Folder, "Abrir carpeta: ${java.io.File(t.folder).name.ifBlank { t.folder }}") {
            app.libraryTarget.value = LibraryTarget.Folder(t.folder)
            controller.close()
        }
        SheetRow(BI.Headphones, "Calidad de audio (Audio Pipeline)") { controller.open(Sheet.AudioPipeline()) }
        SheetRow(BI.Info, "Información de la canción") { controller.open(Sheet.TrackInfo(t)) }
        HideRow(t, controller)
        val deleter = LocalDeleter.current
        SheetRow(BI.Trash, "Borrar del teléfono", danger = true) {
            controller.close()
            deleter.request(listOf(t))
        }
    }
}

/** "Elegir proveedor de letras" y, si la que hay vino de internet y no es la correcta, "Quitar". */
@Composable
private fun LyricsOnlineRows(
    t: TrackEntity,
    controller: SheetController,
) {
    val context = LocalContext.current
    val app = context.container
    val changes by app.lyrics.changes.collectAsState()
    val lyrics by produceState<com.bismopower.app.library.Lyrics?>(null, t.id, changes) { value = app.lyrics.forTrack(t.id) }
    val l = lyrics
    // Siempre: elegir entre los proveedores (también para cambiar una letra que salió mal).
    SheetRow(BI.Search, "Elegir proveedor de letras (buscar en internet)") { controller.open(Sheet.LyricsProviders(t)) }
    if (l != null && l.source == LyricsRepository.ONLINE) {
        SheetRow(BI.Close, "Quitar la letra de internet${l.provider?.let { " ($it)" } ?: ""}") {
            app.appScope.launch { app.lyrics.removeOnline(t.id) }
            controller.close()
        }
    }
}

/** "Cambiar carátula" (elegir una imagen del teléfono) y "Quitar carátula propia". */
@Composable
private fun CoverRows(
    t: TrackEntity,
    controller: SheetController,
) {
    val context = LocalContext.current
    val app = context.container
    val scope = rememberCoroutineScope()
    val covers by CustomCovers.changes.collectAsState()
    val hasCustom = remember(covers, t.id) { CustomCovers.has(t.id) }
    // La hoja no se cierra hasta que vuelve la imagen: si se cerrara, se perdería la respuesta.
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                scope.launch {
                    val ok = CustomCovers.set(context, t.id, uri)
                    context.toast(if (ok) "Carátula cambiada" else "No se pudo leer esa imagen")
                    controller.close()
                }
            }
        }
    SheetRow(BI.Download, "Buscar carátula en internet") { controller.open(Sheet.CoverSearch(listOf(t))) }
    SheetRow(BI.Edit, "Cambiar carátula (elegir una imagen)") { picker.launch("image/*") }
    if (hasCustom) {
        SheetRow(BI.Retry, "Volver a la carátula original") {
            app.appScope.launch { CustomCovers.remove(context, t.id) }
            controller.close()
        }
    }
}

/** Quitar de la biblioteca sin borrar el archivo (se puede deshacer en Ajustes). */
@Composable
private fun HideRow(
    t: TrackEntity,
    controller: SheetController,
) {
    val context = LocalContext.current
    val app = context.container
    SheetRow(BI.Close, "Quitar de la biblioteca (sin borrarla)") {
        app.appScope.launch { app.library.hide(listOf(t.id)) }
        context.toast("Quitada de la biblioteca. En Ajustes puedes mostrarla otra vez")
        controller.close()
    }
}

/**
 * Desfase de la letra: si la letra va adelantada, se le suma; si va atrasada, se le resta.
 * Se guarda por canción y se aplica al momento (la letra completa y la línea del reproductor).
 */
@Composable
private fun ColumnScope.LyricsOffsetSheet(sheet: Sheet.LyricsOffset) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val changes by app.lyrics.changes.collectAsState()
    val offset = remember(changes, sheet.trackId) { app.lyrics.offsetOf(sheet.trackId) }
    fun set(ms: Long) {
        app.appScope.launch { app.lyrics.setOffset(sheet.trackId, ms.coerceIn(-30_000L, 30_000L)) }
    }
    SheetTitle("Desfase de la letra")
    Text(
        "Si la letra sale antes de que se cante, súmale. Si sale tarde, réstale. Se guarda solo para «${sheet.title}».",
        style = T.small,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 14.dp),
    )
    Text(
        when {
            offset == 0L -> "Sin desfase"
            else -> (if (offset > 0) "+" else "−") + String.format(java.util.Locale.US, "%.1f s", kotlin.math.abs(offset) / 1000f).replace('.', ',')
        },
        style = T.big.copy(fontSize = 28.sp),
        color = c.text,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(-500L to "−0,5 s", -100L to "−0,1 s", 100L to "+0,1 s", 500L to "+0,5 s").forEach { (step, label) ->
            Box(
                Modifier
                    .weight(1f)
                    .clip(Corners.button)
                    .background(c.accent.copy(alpha = 0.14f))
                    .clickable { set(offset + step) }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = T.label, color = c.accent)
            }
        }
    }
    if (offset != 0L) {
        Text(
            "Volver a 0",
            style = T.label,
            color = c.accent,
            modifier =
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp)
                    .clip(Corners.button)
                    .clickable { set(0L) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/** Datos de una canción. Lo que no se sabe (por ejemplo los bits de un MP3) no aparece. */
@Composable
private fun ColumnScope.TrackInfoSheet(sheet: Sheet.TrackInfo) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val t = sheet.track
    val out by app.audioEffects.output.collectAsState()
    val playing by app.player.state.collectAsState()
    // Si es la que suena, lo que entrega el decodificador completa lo que no dice el archivo.
    val live = out?.takeIf { playing.currentId == t.id }
    val rate = if (t.sampleRate > 0) t.sampleRate else live?.sampleRate ?: 0
    val quality = AudioFormat.quality(t.format, t.bitrate, t.bits, t.sampleRate)
    val rows =
        buildList {
            add("Título" to t.title)
            add("Artista" to t.artist)
            add("Álbum" to t.album)
            if (t.trackNumber > 0) add("Pista" to (t.trackNumber % 1000).toString())
            if (t.year > 0) add("Año" to t.year.toString())
            add("Duración" to fmtDuration(t.durationMs))
            if (t.format.isNotBlank()) add("Formato" to t.format)
            if (t.bits > 0) add("Resolución" to "${t.bits} bits")
            if (rate > 0) add("Frecuencia" to "%s kHz".format(java.util.Locale.US, if (rate % 1000 == 0) (rate / 1000).toString() else "%.1f".format(java.util.Locale.US, rate / 1000f)).replace('.', ','))
            if (t.bitrate > 0) add("Tasa de bits" to "${t.bitrate} kbps")
            if (live != null) add("Canales" to if (live.channels == 1) "Mono" else if (live.channels == 2) "Estéreo" else "${live.channels} canales")
            if (quality.label.isNotEmpty()) add("Calidad" to quality.label)
            add("Carpeta" to t.folder)
            if (t.dateAdded > 0) {
                add("Añadida" to java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(t.dateAdded * 1000)))
            }
        }
    SheetTitle("Información de la canción")
    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
        rows.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 7.dp)) {
                Text(k, style = T.small, color = c.muted, modifier = Modifier.width(110.dp))
                Text(v, style = T.body, color = c.text, modifier = Modifier.weight(1f))
            }
        }
    }
}

// ---------------------------------------------------------------- pegar la letra

/**
 * Pegar o escribir la letra de una canción. Se abre con la letra que ya tenga (la pegada antes,
 * o la de un .lrc o la incluida en la canción, para corregirla). Si trae tiempos tipo
 * `[01:23.45]` queda sincronizada; si no, se ve como texto normal.
 */
@Composable
private fun ColumnScope.LyricsSheet(
    sheet: Sheet.Lyrics,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val app = context.container
    val scope = rememberCoroutineScope()
    var text by remember(sheet) { mutableStateOf(TextFieldValue("")) }
    var loaded by remember(sheet) { mutableStateOf(false) }
    var hasPasted by remember(sheet) { mutableStateOf(false) }
    LaunchedEffect(sheet) {
        val pasted = app.lyrics.pasted(sheet.trackId)
        hasPasted = pasted != null
        val start = pasted ?: app.lyrics.forTrack(sheet.trackId)?.toText() ?: ""
        text = TextFieldValue(start, TextRange(start.length))
        loaded = true
    }
    val parsed = remember(text.text) { LrcParser.parse(text.text, LyricsRepository.PASTED) }

    fun paste() {
        val clip = context.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
        val pastedText = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        if (pastedText.isNullOrBlank()) {
            context.toast("No hay texto copiado")
        } else {
            val clean = pastedText.take(MAX_LYRICS)
            text = TextFieldValue(clean, TextRange(clean.length))
        }
    }

    SheetTitle("Letra de «${sheet.title}»")
    Text(
        "Copia la letra (de una página o de otra app) y toca Pegar. Si trae tiempos como [01:23.45], avanza sola con la canción.",
        style = T.small,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
    )
    BasicTextField(
        value = text,
        onValueChange = { if (it.text.length <= MAX_LYRICS) text = it },
        enabled = loaded,
        textStyle = T.body.copy(color = c.text, fontSize = 15.sp, lineHeight = 22.sp),
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 130.dp, max = 260.dp),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 130.dp)
                    .glass(Corners.button, strong = true, shadow = false)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (text.text.isEmpty()) {
                    Text(
                        if (loaded) "Pega o escribe la letra aquí…" else "Buscando la letra…",
                        style = T.body.copy(fontSize = 15.sp),
                        color = c.muted,
                    )
                }
                inner()
            }
        },
    )
    Text(
        when {
            text.text.isBlank() -> " "
            parsed == null -> "No se encontró texto"
            parsed.synced -> "Con tiempos: ${plural(parsed.lines.size, "línea", "líneas")} que avanzan con la canción"
            else -> "Sin tiempos: ${plural(parsed.lines.size, "línea", "líneas")} de texto normal"
        },
        style = T.tiny,
        color = if (parsed?.synced == true) c.accent else c.muted,
        modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 10.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier
                .weight(1f)
                .glass(Corners.button, strong = true, shadow = false)
                .clickable { paste() }
                .padding(vertical = 13.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(BI.Paste, null, tint = c.accent, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
            Text("Pegar", style = T.label, color = c.text)
        }
        PrimaryButton(
            "Guardar",
            onClick = {
                scope.launch {
                    val ok = app.lyrics.savePasted(sheet.trackId, text.text)
                    context.toast(if (ok) "Letra guardada" else "No se pudo guardar la letra")
                    if (ok) controller.close()
                }
            },
            modifier = Modifier.weight(1f),
            icon = BI.Check,
            enabled = parsed != null,
        )
    }
    if (hasPasted) {
        Spacer(Modifier.height(6.dp))
        SheetRow(BI.Trash, "Quitar la letra pegada", danger = true) {
            scope.launch {
                app.lyrics.removePasted(sheet.trackId)
                context.toast("Letra quitada")
                controller.close()
            }
        }
    }
}

private const val MAX_LYRICS = 30_000

// ---------------------------------------------------------------- confirmar borrado (Android 8 a 10)

@Composable
private fun ColumnScope.ConfirmDeleteSheet(
    sheet: Sheet.ConfirmDelete,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val deleter = LocalDeleter.current
    val n = sheet.tracks.size
    SheetTitle(if (n == 1) "¿Borrar «${sheet.tracks[0].title}»?" else "¿Borrar $n canciones?")
    Text(
        "Se borran del teléfono para siempre, no solo de BismoPower. Esto no se puede deshacer.",
        style = T.body,
        color = c.text,
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
    )
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .weight(1f)
                .glass(Corners.button, strong = true, shadow = false)
                .clickable { controller.close() }
                .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Cancelar", style = T.label, color = c.text) }
        Box(
            Modifier
                .weight(1f)
                .clip(Corners.button)
                .background(c.err)
                .clickable {
                    controller.close()
                    deleter.confirmLegacy(sheet.tracks)
                }.padding(vertical = 13.dp),
            contentAlignment = Alignment.Center,
        ) { Text("Borrar", style = T.label, color = Color.White) }
    }
}

// ---------------------------------------------------------------- añadir a una lista

@Composable
private fun ColumnScope.AddToPlaylist(
    sheet: Sheet.AddToPlaylist,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val app = context.container
    val scope = rememberCoroutineScope()
    val lists by app.playlists.playlists.collectAsState(initial = emptyList())

    SheetTitle(if (sheet.trackIds.size == 1) "Añadir a una lista" else "Añadir ${sheet.trackIds.size} canciones a una lista")
    SheetRow(BI.Plus, "Nueva lista", accent = true) { controller.open(Sheet.NamePlaylist(thenAdd = sheet.trackIds)) }
    LazyColumn(Modifier.heightIn(max = 360.dp)) {
        items(lists, key = { it.id }) { p ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(Corners.button)
                    .clickable {
                        scope.launch {
                            val added = app.playlists.add(p.id, sheet.trackIds)
                            context.toast(if (added == 0) "Ya estaba en «${p.name}»" else "Añadida a «${p.name}»")
                            controller.close()
                        }
                    }.padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val first = p.firstTrackId
                Thumb(
                    if (first != null) trackArtUri(first, p.firstAlbumId ?: 0L, useAlbumArt = false) else null,
                    p.name,
                    Modifier.size(40.dp),
                    corner = 10.dp,
                    icon = BI.ListMusic,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = T.title, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(plural(p.count, "canción", "canciones"), style = T.tiny, color = c.muted)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- crear o renombrar

@Composable
private fun ColumnScope.NamePlaylist(
    sheet: Sheet.NamePlaylist,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val context = LocalContext.current
    val app = context.container
    val scope = rememberCoroutineScope()
    var text by remember(sheet) { mutableStateOf(TextFieldValue(sheet.initial, TextRange(sheet.initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(250) // espera a que la hoja termine de subir
        runCatching { focus.requestFocus() }
    }
    val renaming = sheet.playlistId != null
    val name = text.text.trim()

    fun submit() {
        if (name.isEmpty()) return
        scope.launch {
            val id = sheet.playlistId
            if (id != null) {
                app.playlists.rename(id, name)
            } else {
                val newId = app.playlists.create(name)
                if (sheet.thenAdd.isNotEmpty()) app.playlists.add(newId, sheet.thenAdd)
                context.toast("Lista «$name» creada")
            }
            controller.close()
        }
    }

    SheetTitle(if (renaming) "Cambiar el nombre" else "Nueva lista")
    BasicTextField(
        value = text,
        onValueChange = { if (it.text.length <= 60) text = it },
        singleLine = true,
        textStyle = T.body.copy(color = c.text, fontSize = 16.sp),
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        modifier =
            Modifier
                .fillMaxWidth()
                .focusRequester(focus),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .glass(Corners.button, strong = true, shadow = false)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
            ) {
                if (text.text.isEmpty()) Text("Por ejemplo: Para la moto", style = T.body.copy(fontSize = 16.sp), color = c.muted)
                inner()
            }
        },
    )
    Spacer(Modifier.height(12.dp))
    PrimaryButton(
        if (renaming) "Guardar" else "Crear lista",
        onClick = { submit() },
        modifier = Modifier.fillMaxWidth(),
        icon = BI.Check,
        enabled = name.isNotEmpty(),
    )
}

// ---------------------------------------------------------------- menú de una lista

@Composable
private fun ColumnScope.PlaylistMenu(
    sheet: Sheet.PlaylistMenu,
    controller: SheetController,
) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    var confirm by remember(sheet) { mutableStateOf(false) }

    SheetTitle(sheet.name)
    AnimatedContent(confirm, label = "confirm") { asking ->
        Column {
            if (!asking) {
                SheetRow(BI.Edit, "Cambiar el nombre") { controller.open(Sheet.NamePlaylist(sheet.id, sheet.name)) }
                SheetRow(BI.Trash, "Eliminar la lista", danger = true) { confirm = true }
            } else {
                Text(
                    "¿Eliminar «${sheet.name}»? Las canciones siguen en tu teléfono; solo se borra la lista.",
                    style = T.body,
                    color = c.text,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .glass(Corners.button, strong = true, shadow = false)
                            .clickable { confirm = false }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("Cancelar", style = T.label, color = c.text) }
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(Corners.button)
                            .background(c.err)
                            .clickable {
                                app.appScope.launch { app.playlists.delete(sheet.id) }
                                controller.close()
                            }.padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("Eliminar", style = T.label, color = Color.White) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- visualizador

@Composable
private fun ColumnScope.VisualizerSheet(sheet: Sheet.Visualizer) {
    // Con los ajustes de notas la hoja crece: se desplaza si no cabe.
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.82f).dp
    Column(Modifier.heightIn(max = maxH).verticalScroll(rememberScrollState())) { VisualizerSheetBody(sheet) }
}

@Composable
private fun ColumnScope.VisualizerSheetBody(sheet: Sheet.Visualizer) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val settings by app.settings.flow.collectAsState(initial = null)
    val style = VizStyle.of(settings?.vizStyle ?: "")
    val palette = VizPalette.of(settings?.vizPalette ?: "")
    // "Mi color": se cambia en vivo mientras arrastras y se guarda al soltar.
    var hue by remember { mutableFloatStateOf(VizPalette.DEFAULT_HUE) }
    var sat by remember { mutableFloatStateOf(VizPalette.DEFAULT_SAT) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(settings?.vizCustomHue, settings?.vizCustomSat) {
        val now = settings
        if (now != null && !editing) {
            hue = now.vizCustomHue
            sat = now.vizCustomSat
        }
    }
    fun saveCustom() {
        editing = false
        val h = hue
        val sa = sat
        app.appScope.launch { app.settings.setVizCustom(h, sa) }
    }
    val colors = palette.colors(sheet.accent, hue, sat)
    val noteLook = remember(settings) { NoteLook.from(settings) }

    SheetTitle("Visualizador")
    Text(
        "También puedes cambiar de estilo deslizando el visualizador a los lados.",
        style = T.small,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
    )
    // Miniaturas de cada estilo, dibujadas con el mismo código del visualizador.
    VizStyle.entries.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { s ->
                val on = s == style
                Column(
                    Modifier
                        .weight(1f)
                        .clip(Corners.button)
                        .clickable { app.appScope.launch { app.settings.set(SettingsRepository.VIZ_STYLE, s.id) } },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(Corners.button)
                            .background(if (c.dark) Color(0xFF050507) else Color(0xFFF3F4F8))
                            .border(if (on) 2.dp else 0.dp, if (on) c.accent else Color.Transparent, Corners.button)
                            .padding(6.dp),
                    ) {
                        val side = kotlin.math.min(size.width, size.height)
                        when (s.cover) {
                            CoverMode.CIRCLE -> drawCircle(Color(0xFF2A2A30), radius = side * s.coverSize / 2f)
                            CoverMode.SQUARE ->
                                drawRoundRect(
                                    Color(0xFF2A2A30),
                                    topLeft = androidx.compose.ui.geometry.Offset(center.x - side / 2f, center.y - side / 2f),
                                    size = androidx.compose.ui.geometry.Size(side, side),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                                )
                            CoverMode.NONE, CoverMode.BALL -> Unit
                        }
                        drawViz(s, PreviewFrame, colors, 0f, light = !c.dark, notes = noteLook)
                    }
                    Text(s.label, style = T.tiny, color = if (on) c.accent else c.text, modifier = Modifier.padding(vertical = 4.dp))
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    // Los estilos de notas no usan la paleta: tienen sus propios colores por nota.
    if (style.notes) {
        NoteSettings(settings, style)
    } else {
        Text("Color", style = T.title, color = c.text, modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(VizPalette.entries, key = { it.id }) { p ->
                val on = p == palette
                Column(
                    Modifier
                        .width(58.dp)
                        .clip(Corners.button)
                        .clickable { app.appScope.launch { app.settings.set(SettingsRepository.VIZ_PALETTE, p.id) } }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .border(2.5.dp, if (on) c.accent else Color.Transparent, CircleShape)
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(
                                if (p == VizPalette.CUSTOM) Brush.sweepGradient(RAINBOW) else Brush.linearGradient(p.colors(sheet.accent)),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (p == VizPalette.CUSTOM) {
                            Box(
                                Modifier
                                    .size(18.dp)
                                    .border(2.dp, Color.White, CircleShape)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(customColor(hue, sat)),
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(p.label, style = T.tiny, color = if (on) c.text else c.muted, maxLines = 1)
                }
            }
        }
        if (palette == VizPalette.CUSTOM) {
            Spacer(Modifier.height(10.dp))
            Text("Tono", style = T.small, color = c.muted, modifier = Modifier.padding(start = 6.dp))
            ColorBar(
                brush = Brush.horizontalGradient(RAINBOW),
                value = hue / 360f,
                thumb = customColor(hue, 1f),
                onChange = {
                    editing = true
                    hue = it * 360f
                },
                onDone = ::saveCustom,
            )
            Text("Intensidad", style = T.small, color = c.muted, modifier = Modifier.padding(start = 6.dp))
            ColorBar(
                brush = Brush.horizontalGradient(listOf(Color.White, customColor(hue, 1f))),
                value = sat,
                thumb = customColor(hue, sat),
                onChange = {
                    editing = true
                    sat = it
                },
                onDone = ::saveCustom,
            )
        }
    }
}

// ---------------------------------------------------------------- colores de las notas

/**
 * Ajustes de los estilos de notas (Río, Rueda y Prisma de notas): juego de colores, color de cada
 * nota (tocar una nota y mover la barra), girar todos los colores, intensidad, sostenidos,
 * nombres, velocidad del río y afinación. Las barras cambian en vivo y se guardan al soltar.
 */
@Composable
private fun NoteSettings(
    settings: AppSettings?,
    style: VizStyle,
) {
    val c = LocalBismo.current
    val app = LocalContext.current.container
    val s = settings ?: return
    val preset = NotePreset.of(s.notePreset)
    var rotate by remember { mutableFloatStateOf(s.noteRotate) }
    var sat by remember { mutableFloatStateOf(s.noteSat) }
    var hues by remember { mutableStateOf(presetHues(preset, parseNoteHues(s.noteHues))) }
    var customDraft by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var picked by remember { mutableIntStateOf(-1) }
    LaunchedEffect(s.noteRotate, s.noteSat, s.notePreset, s.noteHues) {
        if (!editing) {
            rotate = s.noteRotate
            sat = s.noteSat
            hues = presetHues(NotePreset.of(s.notePreset), parseNoteHues(s.noteHues))
            customDraft = false
        }
    }
    val shown =
        if (customDraft || preset == NotePreset.CUSTOM) {
            noteColors(NotePreset.CUSTOM, hues, rotate, sat)
        } else {
            noteColors(preset, parseNoteHues(s.noteHues), rotate, sat)
        }
    val names = NoteNames.of(s.noteNames)
    fun label(pc: Int) = if (names == NoteNames.LETTERS) LETTER_NAMES[pc] else SOLFEGE_NAMES[pc]
    fun save(block: suspend () -> Unit) {
        editing = false
        app.appScope.launch { block() }
    }

    Text("Colores de las notas", style = T.title, color = c.text, modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 8.dp))
    // Juegos de colores: cada uno con su rueda de 12 colores.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NotePreset.entries.forEach { p ->
            val on = p == preset && !customDraft || (customDraft && p == NotePreset.CUSTOM)
            val cols = noteColors(p, parseNoteHues(s.noteHues), if (p == preset) rotate else 0f, if (p == preset) sat else 1f)
            Column(
                Modifier
                    .weight(1f)
                    .clip(Corners.button)
                    .clickable { app.appScope.launch { app.settings.set(SettingsRepository.NOTE_PRESET, p.id) } }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Canvas(
                    Modifier
                        .size(44.dp)
                        .border(2.5.dp, if (on) c.accent else Color.Transparent, CircleShape)
                        .padding(5.dp),
                ) {
                    val order = IntArray(12) { (it * 7) % 12 }
                    order.forEachIndexed { i, pc ->
                        drawArc(cols[pc], startAngle = -90f - 15f + i * 30f, sweepAngle = 30.5f, useCenter = true)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(p.label, style = T.tiny, color = if (on) c.text else c.muted, maxLines = 1)
            }
        }
    }
    Text(
        "Toca una nota para cambiar su color",
        style = T.small,
        color = c.muted,
        modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 6.dp),
    )
    listOf(0 until 6, 6 until 12).forEach { range ->
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            range.forEach { pc ->
                val on = picked == pc
                Column(
                    Modifier
                        .weight(1f)
                        .clip(Corners.button)
                        .clickable { picked = if (on) -1 else pc }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .border(2.dp, if (on) c.text else Color.Transparent, CircleShape)
                            .padding(3.dp)
                            .clip(CircleShape)
                            .background(shown[pc].copy(alpha = if (!s.noteSharps && isSharp(pc)) 0.35f else 1f)),
                    )
                    Text(label(pc), style = T.tiny, color = if (on) c.text else c.muted, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
    if (picked >= 0) {
        val pc = picked
        Text("Color de ${label(pc)}", style = T.small, color = c.muted, modifier = Modifier.padding(start = 6.dp))
        ColorBar(
            brush = Brush.horizontalGradient(RAINBOW),
            value = ((hues[pc] + rotate) % 360f + 360f) % 360f / 360f,
            thumb = shown[pc],
            onChange = {
                editing = true
                // Al tocar una nota los colores pasan a "Mis colores", con el giro ya aplicado.
                if (!customDraft && (preset != NotePreset.CUSTOM || rotate != 0f)) {
                    hues = hues.map { h -> ((h + rotate) % 360f + 360f) % 360f }
                    rotate = 0f
                }
                customDraft = true
                hues = hues.toMutableList().also { l -> l[pc] = ((it * 360f - rotate) % 360f + 360f) % 360f }
            },
            onDone = {
                val h = hues
                save { app.settings.setNoteHues(h) }
            },
        )
    }
    Text("Girar todos los colores", style = T.small, color = c.muted, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
    ColorBar(
        brush = Brush.horizontalGradient(RAINBOW),
        value = rotate / 360f,
        thumb = shown[0],
        onChange = {
            editing = true
            rotate = it * 360f
        },
        onDone = {
            val r = rotate
            save { app.settings.set(SettingsRepository.NOTE_ROTATE, r) }
        },
    )
    Text("Intensidad", style = T.small, color = c.muted, modifier = Modifier.padding(start = 6.dp))
    ColorBar(
        brush = Brush.horizontalGradient(listOf(Color(0xFFBDBDC4), shown[0].copy(alpha = 1f))),
        value = (sat - 0.3f) / 0.7f,
        thumb = shown[0],
        onChange = {
            editing = true
            sat = 0.3f + it * 0.7f
        },
        onDone = {
            val v = sat
            save { app.settings.set(SettingsRepository.NOTE_SAT, v) }
        },
    )
    NoteOption("Sostenidos (#)", listOf("Con sostenidos", "Sin sostenidos"), if (s.noteSharps) 0 else 1) {
        app.appScope.launch { app.settings.set(SettingsRepository.NOTE_SHARPS, it == 0) }
    }
    NoteOption("Nombres de las notas", NoteNames.entries.map { it.label }, NoteNames.entries.indexOf(names)) {
        app.appScope.launch { app.settings.set(SettingsRepository.NOTE_NAMES, NoteNames.entries[it].id) }
    }
    if (style == VizStyle.RIVER) {
        NoteOption("Velocidad del río", listOf("Lento", "Normal", "Rápido"), s.riverSpeed) {
            app.appScope.launch { app.settings.set(SettingsRepository.RIVER_SPEED, it) }
        }
    }
    NoteOption("Afinación", A4_OPTIONS.map { "La ${it.toInt()}" }, A4_OPTIONS.indexOf(s.noteA4).coerceAtLeast(0)) {
        app.appScope.launch { app.settings.set(SettingsRepository.NOTE_A4, A4_OPTIONS[it]) }
    }
    Text(
        "Volver a los colores de fábrica",
        style = T.label,
        color = c.accent,
        modifier =
            Modifier
                .padding(top = 12.dp)
                .clip(Corners.button)
                .clickable {
                    picked = -1
                    app.appScope.launch {
                        app.settings.set(SettingsRepository.NOTE_PRESET, NotePreset.FIFTHS.id)
                        app.settings.set(SettingsRepository.NOTE_ROTATE, 0f)
                        app.settings.set(SettingsRepository.NOTE_SAT, 1f)
                    }
                }.padding(horizontal = 6.dp, vertical = 8.dp),
    )
}

private val A4_OPTIONS = listOf(440f, 442f, 432f)

/** Título pequeño + botones de opción, para los ajustes de notas. */
@Composable
private fun NoteOption(
    title: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    val c = LocalBismo.current
    Text(title, style = T.small, color = c.muted, modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 6.dp))
    Segmented(options, selected, onSelect)
}

/** Todos los tonos, para la barra de "Mi color". */
private val RAINBOW = List(13) { i -> customColor(i * 30f % 360f, 1f) }

/** Barra para elegir un valor de 0 a 1 tocando o arrastrando el dedo, con su punto de color. */
@Composable
private fun ColorBar(
    brush: Brush,
    value: Float,
    thumb: Color,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    change((o.x / size.width).coerceIn(0f, 1f))
                    done()
                }
            }.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> change((o.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = { done() },
                    onDragCancel = { done() },
                ) { event, _ ->
                    event.consume()
                    change((event.position.x / size.width).coerceIn(0f, 1f))
                }
            },
    ) {
        val h = 14.dp.toPx()
        val r = 11.dp.toPx()
        drawRoundRect(
            brush,
            topLeft = androidx.compose.ui.geometry.Offset(r, center.y - h / 2f),
            size = androidx.compose.ui.geometry.Size(size.width - 2 * r, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f),
        )
        val x = r + value.coerceIn(0f, 1f) * (size.width - 2 * r)
        drawCircle(Color.White, radius = r, center = androidx.compose.ui.geometry.Offset(x, center.y))
        drawCircle(thumb, radius = r - 3.dp.toPx(), center = androidx.compose.ui.geometry.Offset(x, center.y))
    }
}

// ---------------------------------------------------------------- temporizador

private val SLEEP_MINUTES = listOf(15, 30, 45, 60, 90)

@Composable
private fun ColumnScope.SleepTimerSheet(controller: SheetController) {
    val c = LocalBismo.current
    val timer = LocalContext.current.container.sleepTimer
    val state by timer.state.collectAsState()

    SheetTitle("Temporizador")
    Text(
        sleepLabel(state) ?: "La música se detiene sola, bajando el volumen poco a poco.",
        style = T.small,
        color = if (state.active) c.accent else c.muted,
        modifier = Modifier.padding(start = 6.dp, bottom = 12.dp),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SLEEP_MINUTES.forEach { m ->
            Box(
                Modifier
                    .weight(1f)
                    .glass(Corners.button, strong = true, shadow = false)
                    .clickable {
                        timer.start(m)
                        controller.close()
                    }.padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$m", style = T.h2.copy(fontFeatureSettings = "tnum"), color = c.text)
                    Text("min", style = T.tiny, color = c.muted)
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    SheetRow(BI.Music, "Al terminar esta canción", highlight = state.endOfTrack) {
        timer.stopAtEndOfTrack()
        controller.close()
    }
    if (state.active) {
        SheetRow(BI.Close, "Apagar el temporizador", danger = true) {
            timer.cancel()
            controller.close()
        }
    }
}

/** "Se detiene en 23 min" / "Se detiene al terminar esta canción", o null si está apagado. */
@Composable
fun sleepLabel(state: SleepState): String? {
    if (state.endOfTrack) return "Se detiene al terminar esta canción"
    val end = state.endsAt ?: return null
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(end) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val minutes = ((end - now + 59_999) / 60_000).coerceAtLeast(1)
    return "Se detiene en $minutes min"
}

// ---------------------------------------------------------------- piezas

/** Botón ⋯ de una fila de canción: abre su menú. */
@Composable
fun TrackMoreButton(
    track: TrackEntity,
    playlistId: Long? = null,
) {
    val sheets = LocalSheets.current
    Icon(
        BI.More,
        "Más opciones de ${track.title}",
        tint = LocalBismo.current.muted,
        modifier =
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable { sheets.open(Sheet.TrackMenu(track, playlistId)) }
                .padding(10.dp),
    )
}

@Composable
internal fun SheetTitle(text: String) {
    Text(
        text,
        style = T.h2,
        color = LocalBismo.current.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
    )
}

@Composable
internal fun SheetRow(
    icon: ImageVector,
    text: String,
    highlight: Boolean = false,
    accent: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val c = LocalBismo.current
    val tint =
        when {
            danger -> c.err
            highlight || accent -> c.accent
            else -> c.text
        }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Corners.button)
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (danger || highlight || accent) tint else c.muted, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, style = T.body.copy(fontSize = 15.sp), color = tint)
    }
}
