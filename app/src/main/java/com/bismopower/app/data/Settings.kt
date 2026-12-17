package com.bismopower.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    val theme: String = "SYSTEM",
    val colorTheme: String = "BRUMA",
    /** Estilo visual de la interfaz: BRUMA, LIQUID, MINIMAL u OLED. */
    val visualStyle: String = "BRUMA",
    val reduceTransparency: Boolean = false,
    val lastScanAt: Long = 0,
    /** true = solo se escanean las carpetas de [musicFolders] (y sus subcarpetas). */
    val onlyChosenFolders: Boolean = false,
    val musicFolders: Set<String> = emptySet(),
    /** Segundos de fundido entre canciones; 0 = apagado (las canciones se unen sin pausas). */
    val crossfadeSec: Int = 0,
    /** Carpeta elegida por el usuario donde guarda sus archivos .lrc (dirección de Android). */
    val lyricsFolder: String? = null,
    /** Orden de la lista de Canciones: TITLE, ARTIST, ALBUM, DATE, DURATION o SHUFFLE. */
    val songSort: String = "TITLE",
    /** Semilla de la mezcla: la lista mezclada queda igual hasta que pidas mezclar otra vez. */
    val shuffleSeed: Long = 0,
    /** Qué se ve en el centro del reproductor: COVER, LYRICS o VIZ (visualizador). */
    val playerView: String = "COVER",
    /** Diseño del reproductor: PORTADA (carátula completa arriba) o CLASSIC (carátula al centro). */
    val playerStyle: String = "PORTADA",
    /** Barra de progreso del reproductor: AUTO (Línea en Portada, Onda en Clásico), WAVE o LINE. */
    val seekBarStyle: String = "AUTO",
    /** Buscar solas en LRCLIB las letras que falten (lo único que sale del teléfono es título, artista, álbum y duración). */
    val onlineLyrics: Boolean = true,
    /** Canciones quitadas de la biblioteca (menú ⋯ → "Quitar de la biblioteca"); el archivo sigue en el teléfono. */
    val hiddenTracks: Set<String> = emptySet(),
    val vizStyle: String = "HALO",
    val vizPalette: String = "ARTWORK",
    /** Paleta "Mi color": tono de 0 a 360 e intensidad de 0 (blanco) a 1 (color puro). */
    val vizCustomHue: Float = 265f,
    val vizCustomSat: Float = 0.75f,
    /** Si hay varias copias de la misma canción, la biblioteca muestra solo una. */
    val hideDuplicates: Boolean = true,
    /** Tamaño del nombre de las canciones en las listas: 0 pequeña, 1 normal, 2 grande, 3 muy grande. */
    val songTextSize: Int = 1,
    // ---- Colores de las notas (Río, Rueda y Prisma de notas)
    /** FIFTHS (círculo de quintas), CHROMATIC, SCRIABIN o CUSTOM. */
    val notePreset: String = "FIFTHS",
    /** Tono (0–360) de cada una de las 12 notas para "Mis colores", separados por comas. Vacío = los de Quintas. */
    val noteHues: String = "",
    /** Gira todos los colores de las notas (0–360 grados). */
    val noteRotate: Float = 0f,
    /** Intensidad del color de las notas (0,3 a 1). */
    val noteSat: Float = 1f,
    /** false = sin sostenidos: solo Do Re Mi Fa Sol La Si (lo de los sostenidos se reparte a sus vecinas). */
    val noteSharps: Boolean = true,
    /** SOLFEGE (Do Re Mi), LETTERS (C D E) o HIDDEN. */
    val noteNames: String = "SOLFEGE",
    /** Velocidad del río: 0 lento, 1 normal, 2 rápido. */
    val riverSpeed: Int = 1,
    /** Afinación: frecuencia del La4 (440, 442 o 432 Hz). */
    val noteA4: Float = 440f,
)

/** Escala del nombre de las canciones para cada opción de [AppSettings.songTextSize]. */
val SONG_TEXT_SCALES = listOf(0.88f, 1f, 1.14f, 1.3f)

class SettingsRepository(
    private val context: Context,
) {
    companion object Keys {
        val THEME = stringPreferencesKey("theme")
        val VISUAL_STYLE = stringPreferencesKey("visual_style")
        val REDUCE_TRANSPARENCY = booleanPreferencesKey("reduce_transparency")
        val LAST_SCAN_AT = longPreferencesKey("last_scan_at")
        val COLOR_THEME = stringPreferencesKey("color_theme")
        val ONLY_CHOSEN_FOLDERS = booleanPreferencesKey("only_chosen_folders")
        val MUSIC_FOLDERS = stringSetPreferencesKey("music_folders")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_sec")
        val LYRICS_FOLDER = stringPreferencesKey("lyrics_folder")
        val SONG_SORT = stringPreferencesKey("song_sort")
        val SHUFFLE_SEED = longPreferencesKey("shuffle_seed")
        val PLAYER_VIEW = stringPreferencesKey("player_view")
        val PLAYER_STYLE = stringPreferencesKey("player_style")
        val SEEK_BAR_STYLE = stringPreferencesKey("seek_bar_style")
        val ONLINE_LYRICS = booleanPreferencesKey("online_lyrics")
        val HIDDEN_TRACKS = stringSetPreferencesKey("hidden_tracks")
        val VIZ_STYLE = stringPreferencesKey("viz_style")
        val VIZ_PALETTE = stringPreferencesKey("viz_palette")
        val VIZ_CUSTOM_HUE = floatPreferencesKey("viz_custom_hue")
        val VIZ_CUSTOM_SAT = floatPreferencesKey("viz_custom_sat")
        val HIDE_DUPLICATES = booleanPreferencesKey("hide_duplicates")
        val SONG_TEXT_SIZE = intPreferencesKey("song_text_size")
        val NOTE_PRESET = stringPreferencesKey("note_preset")
        val NOTE_HUES = stringPreferencesKey("note_hues")
        val NOTE_ROTATE = floatPreferencesKey("note_rotate")
        val NOTE_SAT = floatPreferencesKey("note_sat")
        val NOTE_SHARPS = booleanPreferencesKey("note_sharps")
        val NOTE_NAMES = stringPreferencesKey("note_names")
        val RIVER_SPEED = intPreferencesKey("river_speed")
        val NOTE_A4 = floatPreferencesKey("note_a4")
    }

    val flow: Flow<AppSettings> =
        context.dataStore.data.map { p ->
            val d = AppSettings()
            AppSettings(
                theme = p[THEME] ?: d.theme,
                colorTheme = p[COLOR_THEME] ?: d.colorTheme,
                visualStyle = p[VISUAL_STYLE] ?: d.visualStyle,
                reduceTransparency = p[REDUCE_TRANSPARENCY] ?: d.reduceTransparency,
                lastScanAt = p[LAST_SCAN_AT] ?: d.lastScanAt,
                onlyChosenFolders = p[ONLY_CHOSEN_FOLDERS] ?: d.onlyChosenFolders,
                musicFolders = p[MUSIC_FOLDERS] ?: d.musicFolders,
                crossfadeSec = p[CROSSFADE_SEC] ?: d.crossfadeSec,
                lyricsFolder = p[LYRICS_FOLDER]?.takeIf { it.isNotBlank() },
                songSort = p[SONG_SORT] ?: d.songSort,
                shuffleSeed = p[SHUFFLE_SEED] ?: d.shuffleSeed,
                playerView = p[PLAYER_VIEW] ?: d.playerView,
                playerStyle = p[PLAYER_STYLE] ?: d.playerStyle,
                seekBarStyle = p[SEEK_BAR_STYLE] ?: d.seekBarStyle,
                onlineLyrics = p[ONLINE_LYRICS] ?: d.onlineLyrics,
                hiddenTracks = p[HIDDEN_TRACKS] ?: d.hiddenTracks,
                vizStyle = p[VIZ_STYLE] ?: d.vizStyle,
                vizPalette = p[VIZ_PALETTE] ?: d.vizPalette,
                vizCustomHue = p[VIZ_CUSTOM_HUE] ?: d.vizCustomHue,
                vizCustomSat = p[VIZ_CUSTOM_SAT] ?: d.vizCustomSat,
                hideDuplicates = p[HIDE_DUPLICATES] ?: d.hideDuplicates,
                songTextSize = (p[SONG_TEXT_SIZE] ?: d.songTextSize).coerceIn(0, SONG_TEXT_SCALES.lastIndex),
                notePreset = p[NOTE_PRESET] ?: d.notePreset,
                noteHues = p[NOTE_HUES] ?: d.noteHues,
                noteRotate = p[NOTE_ROTATE] ?: d.noteRotate,
                noteSat = (p[NOTE_SAT] ?: d.noteSat).coerceIn(0.3f, 1f),
                noteSharps = p[NOTE_SHARPS] ?: d.noteSharps,
                noteNames = p[NOTE_NAMES] ?: d.noteNames,
                riverSpeed = (p[RIVER_SPEED] ?: d.riverSpeed).coerceIn(0, 2),
                noteA4 = p[NOTE_A4] ?: d.noteA4,
            )
        }

    suspend fun current(): AppSettings = flow.first()

    /** Guarda de una vez qué carpetas se escanean. */
    suspend fun setFolders(
        onlyChosen: Boolean,
        folders: Set<String>,
    ) {
        context.dataStore.edit {
            it[ONLY_CHOSEN_FOLDERS] = onlyChosen
            it[MUSIC_FOLDERS] = folders
        }
    }

    /** Cambia el orden de Canciones. Al elegir "Aleatorio" se hace una mezcla nueva. */
    suspend fun setSongSort(sort: String) {
        context.dataStore.edit {
            it[SONG_SORT] = sort
            if (sort == "SHUFFLE") it[SHUFFLE_SEED] = System.nanoTime()
        }
    }

    /** Guarda el color de una nota y deja elegidos "Mis colores" (parte de los colores que se veían). */
    suspend fun setNoteHues(hues: List<Float>) {
        context.dataStore.edit {
            it[NOTE_HUES] = hues.joinToString(",") { h -> "%.1f".format(java.util.Locale.US, h) }
            it[NOTE_PRESET] = "CUSTOM"
        }
    }

    /** Guarda el color propio del visualizador y deja elegida la paleta "Mi color". */
    suspend fun setVizCustom(
        hue: Float,
        sat: Float,
    ) {
        context.dataStore.edit {
            it[VIZ_CUSTOM_HUE] = hue
            it[VIZ_CUSTOM_SAT] = sat
            it[VIZ_PALETTE] = "CUSTOM"
        }
    }

    suspend fun hideTracks(ids: Collection<Long>) {
        context.dataStore.edit { it[HIDDEN_TRACKS] = (it[HIDDEN_TRACKS] ?: emptySet()) + ids.map { id -> id.toString() } }
    }

    suspend fun unhideAll() {
        context.dataStore.edit { it.remove(HIDDEN_TRACKS) }
    }

    suspend fun <T> set(
        key: Preferences.Key<T>,
        value: T,
    ) {
        context.dataStore.edit { it[key] = value }
    }
}
