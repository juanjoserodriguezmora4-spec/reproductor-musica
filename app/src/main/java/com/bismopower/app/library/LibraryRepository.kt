package com.bismopower.app.library

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.bismopower.app.data.SettingsRepository
import com.bismopower.app.data.db.AlbumOverrideEntity
import com.bismopower.app.data.db.BismoDatabase
import com.bismopower.app.data.db.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Permiso necesario para leer la música según la versión de Android. */
val AUDIO_PERMISSION: String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

fun hasAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, AUDIO_PERMISSION) == PackageManager.PERMISSION_GRANTED

/** Carátula del álbum que guarda MediaStore. Coil y Media3 la leen directamente. */
fun albumArtUri(albumId: Long): Uri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

/** Una carpeta del teléfono que tiene música, para la pantalla de elegir carpetas. */
data class DeviceFolder(
    val path: String,
    val count: Int,
)

/** true si [folder] es [chosen] o está dentro de ella. */
fun isInside(
    folder: String,
    chosen: String,
): Boolean = folder == chosen || folder.startsWith(chosen.trimEnd('/') + "/")

/**
 * Lee la música del teléfono con MediaStore y la guarda en Room para que la biblioteca abra al instante.
 * Si en Ajustes se eligieron carpetas, solo se guardan las canciones de esas carpetas y sus subcarpetas.
 */
class LibraryRepository(
    private val context: Context,
    private val db: BismoDatabase,
    private val settings: SettingsRepository,
) {
    private val dao = db.tracks()
    private val mutex = Mutex()
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    val tracks = dao.all()
    val albums = dao.albums()
    val artists = dao.artists()
    val folders = dao.folders()

    fun album(albumId: Long) = dao.byAlbum(albumId)

    fun artist(name: String) = dao.byArtist(name)

    fun folder(path: String) = dao.byFolder(path)

    private var scannedOnce = false

    /** Escanea una sola vez por sesión de la app (al abrirla); el resto lo pide el usuario en Ajustes. */
    suspend fun scanOnce() {
        if (scannedOnce) return
        scannedOnce = true
        scan()
    }

    /** Escanea MediaStore y devuelve cuántas canciones encontró. */
    suspend fun scan(): Int =
        mutex.withLock {
            if (!hasAudioPermission(context)) return 0
            _scanning.value = true
            try {
                val s = settings.current()
                // Bits y frecuencia ya leídos de los FLAC/WAV: así solo se abren los archivos nuevos.
                val known = dao.audioHeaders().associate { it.id to (it.bits to it.sampleRate) }
                val (scanned, sizes) = withContext(Dispatchers.IO) { query(headers = known) to lastSizes }
                // Los álbumes cambiados a mano mandan sobre lo que diga el archivo.
                val all = withAlbumOverrides(scanned)
                val inFolders =
                    if (s.onlyChosenFolders) {
                        all.filter { t -> s.musicFolders.any { isInside(t.folder, it) } }
                    } else {
                        all
                    }
                // Las quitadas a mano de la biblioteca no vuelven (el archivo sigue en el teléfono).
                val visible = if (s.hiddenTracks.isEmpty()) inFolders else inFolders.filter { it.id.toString() !in s.hiddenTracks }
                // Con "Ocultar canciones repetidas" solo queda una copia de cada canción.
                val found = if (s.hideDuplicates) withoutDuplicates(visible, sizes) else visible
                dao.replaceAll(found)
                found.size
            } finally {
                _scanning.value = false
            }
        }

    /**
     * Canciones repetidas en las carpetas elegidas (aunque estén ocultas en la biblioteca),
     * con el tamaño de cada archivo para mostrarlo.
     */
    suspend fun duplicates(): Pair<List<DuplicateGroup>, Map<Long, Long>> {
        if (!hasAudioPermission(context)) return emptyList<DuplicateGroup>() to emptyMap()
        val s = settings.current()
        return withContext(Dispatchers.IO) {
            val all = query()
            val sizes = lastSizes
            val inFolders = if (s.onlyChosenFolders) all.filter { t -> s.musicFolders.any { isInside(t.folder, it) } } else all
            findDuplicates(inFolders, sizes) to sizes
        }
    }

    /** Canciones con el álbum cambiado a mano (para ofrecer "volver a su álbum"). */
    val overriddenIds = db.playlists().overriddenIds()

    private suspend fun withAlbumOverrides(tracks: List<TrackEntity>): List<TrackEntity> {
        val overrides = db.playlists().albumOverrides().associateBy { it.trackId }
        if (overrides.isEmpty()) return tracks
        return tracks.map { t -> overrides[t.id]?.let { o -> t.copy(album = o.album, albumId = o.albumId) } ?: t }
    }

    /**
     * Mueve canciones a un álbum (solo dentro de BismoPower: el archivo no cambia).
     * Con [albumId] se unen a un álbum que ya existe; sin él se crea uno nuevo con ese nombre.
     */
    suspend fun moveToAlbum(
        tracks: List<TrackEntity>,
        album: String,
        albumId: Long? = null,
    ) {
        val name = album.trim()
        if (tracks.isEmpty() || name.isEmpty()) return
        val id = albumId ?: customAlbumId(name)
        val ids = tracks.map { it.id }.distinct()
        db.playlists().setAlbumOverrides(ids.map { AlbumOverrideEntity(it, name, id) })
        ids.chunked(500).forEach { dao.setAlbum(it, name, id) }
    }

    /** Devuelve estas canciones al álbum que dice su archivo. */
    suspend fun restoreAlbum(ids: List<Long>) {
        db.playlists().clearAlbumOverrides(ids)
        scan()
    }

    /** Id inventado (negativo, para no chocar con los de Android) para un álbum nuevo: siempre el mismo para el mismo nombre. */
    private fun customAlbumId(name: String): Long = -(fold(name).hashCode().toLong() and 0x7FFFFFFFL) - 1

    /**
     * Quita canciones de la biblioteca sin borrarlas del teléfono ni de las listas: dejan de
     * aparecer (también en las listas, que se cruzan con la biblioteca) hasta que en Ajustes se
     * pida mostrarlas otra vez.
     */
    suspend fun hide(ids: Collection<Long>) {
        settings.hideTracks(ids)
        ids.distinct().chunked(500).forEach { dao.deleteIds(it) }
    }

    /** Vuelve a mostrar las canciones quitadas de la biblioteca. */
    suspend fun unhideAll() {
        settings.unhideAll()
        scan()
    }

    /** Quita de la app canciones que ya no existen (borradas): biblioteca, listas, favoritas y conteos. */
    suspend fun forget(ids: Collection<Long>) {
        val list = ids.distinct()
        list.chunked(500).forEach { dao.deleteIds(it) }
        db.playlists().forgetTracks(list)
    }

    /** Todas las carpetas del teléfono que tienen música (sin aplicar el filtro), ordenadas por ruta. */
    suspend fun deviceFolders(): List<DeviceFolder> {
        if (!hasAudioPermission(context)) return emptyList()
        return withContext(Dispatchers.IO) {
            query()
                .groupingBy { it.folder }
                .eachCount()
                .map { (path, count) -> DeviceFolder(path, count) }
                .sortedBy { it.path.lowercase() }
        }
    }

    @Suppress("DEPRECATION") // DATA sigue siendo la forma más fiable de saber la carpeta.
    /** Tamaño en bytes de cada archivo del último escaneo (sirve para elegir la mejor copia). */
    @Volatile private var lastSizes: Map<Long, Long> = emptyMap()

    /**
     * Lee MediaStore. Con [headers] (solo al escanear la biblioteca) además saca la calidad de cada
     * canción; para los FLAC/WAV sin datos en MediaStore abre el archivo y lee su encabezado
     * (unos pocos bytes), salvo los que ya están en [headers].
     */
    private fun query(headers: Map<Long, Pair<Int, Int>>? = null): List<TrackEntity> {
        val collection =
            if (Build.VERSION.SDK_INT >= 29) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
        val projection =
            buildList {
                add(MediaStore.Audio.Media._ID)
                add(MediaStore.Audio.Media.TITLE)
                add(MediaStore.Audio.Media.ARTIST)
                add(MediaStore.Audio.Media.ALBUM)
                add(MediaStore.Audio.Media.ALBUM_ID)
                add(MediaStore.Audio.Media.DURATION)
                add(MediaStore.Audio.Media.TRACK)
                add(MediaStore.Audio.Media.YEAR)
                add(MediaStore.Audio.Media.DATA)
                add(MediaStore.Audio.Media.DATE_ADDED)
                add(MediaStore.Audio.Media.SIZE)
                add(MediaStore.Audio.Media.MIME_TYPE)
                if (Build.VERSION.SDK_INT >= 29) add(MediaStore.Audio.Media.RELATIVE_PATH)
                if (Build.VERSION.SDK_INT >= 30) add(MediaStore.Audio.Media.BITRATE)
                if (Build.VERSION.SDK_INT >= 34) {
                    add(MediaStore.Audio.Media.SAMPLERATE)
                    add(MediaStore.Audio.Media.BITS_PER_SAMPLE)
                }
            }.toTypedArray()
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val args = arrayOf("15000") // Ignora tonos y notas de voz muy cortas.

        val out = ArrayList<TrackEntity>()
        val sizes = HashMap<Long, Long>()
        context.contentResolver.query(collection, projection, selection, args, null)?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val album = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val duration = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val track = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
            val year = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val data = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val added = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val relative = c.getColumnIndex("relative_path")
            val mimeCol = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val bitrateCol = c.getColumnIndex("bitrate")
            val rateCol = c.getColumnIndex("samplerate")
            val bitsCol = c.getColumnIndex("bits_per_sample")

            while (c.moveToNext()) {
                val trackId = c.getLong(id)
                if (sizeCol >= 0) sizes[trackId] = c.getLong(sizeCol)
                val path = c.getString(data)
                val folder =
                    path?.let { File(it).parent }
                        ?: (if (relative >= 0) c.getString(relative)?.trimEnd('/') else null)
                        ?: "Desconocida"
                val rawArtist = c.getString(artist)
                val durationMs = c.getLong(duration)
                val size = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                val format = AudioFormat.formatOf(path, if (mimeCol >= 0) c.getString(mimeCol) else null)
                // kbps: MediaStore lo da en bits por segundo; si no, se calcula con el tamaño.
                val kbps =
                    (if (bitrateCol >= 0) (c.getLong(bitrateCol) / 1000).toInt() else 0)
                        .takeIf { it > 0 }
                        ?: if (durationMs > 0) (size * 8 / durationMs).toInt() else 0
                var rate = if (rateCol >= 0) c.getInt(rateCol) else 0
                var bits = if (bitsCol >= 0) c.getInt(bitsCol) else 0
                if (headers != null && bits <= 0 && AudioFormat.needsHeader(format)) {
                    val known = headers[trackId]
                    if (known != null) {
                        bits = known.first
                        rate = known.second
                    } else {
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)
                        val read =
                            runCatching {
                                context.contentResolver.openInputStream(uri)?.buffered(8192)?.use { AudioFormat.readHeader(format, it) }
                            }.getOrNull()
                        if (read != null) {
                            bits = read.first
                            rate = read.second
                        }
                    }
                }
                out +=
                    TrackEntity(
                        id = trackId,
                        uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId).toString(),
                        title = c.getString(title)?.takeIf { it.isNotBlank() } ?: path?.let { File(it).nameWithoutExtension } ?: "Sin título",
                        artist = rawArtist?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING } ?: "Artista desconocido",
                        album = c.getString(album)?.takeIf { it.isNotBlank() } ?: UNKNOWN_ALBUM,
                        albumId = c.getLong(albumId),
                        durationMs = durationMs,
                        trackNumber = c.getInt(track) % 1000, // Algunos formatos guardan disco × 1000 + pista.
                        year = c.getInt(year),
                        folder = folder,
                        dateAdded = c.getLong(added),
                        format = format,
                        bitrate = kbps,
                        sampleRate = rate,
                        bits = bits,
                    )
            }
        }
        lastSizes = sizes
        return out
    }
}
