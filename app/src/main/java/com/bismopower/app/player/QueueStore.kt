package com.bismopower.app.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.bismopower.app.data.db.TrackDao
import com.bismopower.app.data.db.TrackEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors

/** Resumen liviano de la última canción, para pintar el widget al instante tras reiniciar el teléfono. */
data class SavedNowPlaying(
    val id: Long,
    val title: String,
    val artist: String,
    val artworkUri: String?,
)

/** Estado crudo de la cola guardado en disco. */
data class SavedQueue(
    val ids: List<Long>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: Int,
    val fromSongs: Boolean,
    val nowPlaying: SavedNowPlaying?,
)

/** Cola ya reconstruida con las canciones que siguen existiendo en la biblioteca. */
data class ResolvedQueue(
    val items: List<MediaItem>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: Int,
    val fromSongs: Boolean,
)

/**
 * Guarda y recupera la última cola de reproducción (`filesDir/playback_queue.tsv`).
 *
 * Se guarda fuera de Room para poder escribir cada pocos segundos de forma atómica sin migraciones
 * ni transacciones pesadas. Al volver a abrir la app, tocar el widget o darle Play en audífonos
 * Bluetooth, reconstruye los [MediaItem] desde [TrackDao] respetando el orden, la canción actual,
 * el segundo exacto, el modo aleatorio y la repetición.
 */
class QueueStore(
    context: Context,
    private val dao: TrackDao,
) {
    private val file = File(context.filesDir, "playback_queue.tsv")
    private val tmp = File(context.filesDir, "playback_queue.tsv.tmp")
    private val ioLock = Any()

    private val writer =
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "bismo-queue-store").apply {
                priority = Thread.NORM_PRIORITY - 1
                isDaemon = true
            }
        }

    @Volatile private var cached: SavedQueue? = null
    @Volatile private var cacheLoaded = false

    /** Si la cola actual salió de la pestaña Canciones (para [PlayerConnection.followSongOrder]). */
    @Volatile var fromSongs: Boolean = false

    /** Señal de que [PlaybackService] ya terminó de restaurar la cola inicial al arrancar. */
    @Volatile var serviceRestore: CompletableDeferred<Unit>? = null

    suspend fun awaitServiceRestore() {
        serviceRestore?.await()
    }

    /** Encola el guardado en segundo plano sin bloquear el hilo principal. */
    fun saveAsync(snapshot: SavedQueue?) {
        cached = snapshot
        cacheLoaded = true
        writer.execute { writeSync(snapshot) }
    }

    /** Guarda de inmediato en el hilo actual (útil cuando el servicio está por destruirse). */
    fun saveNow(snapshot: SavedQueue?) {
        cached = snapshot
        cacheLoaded = true
        writeSync(snapshot)
    }

    /** Lee solo el encabezado con la última canción que sonaba (rápido, para el widget en frío). */
    fun peekNowPlaying(): SavedNowPlaying? = readSaved()?.nowPlaying

    private fun readSaved(): SavedQueue? {
        if (cacheLoaded) return cached
        synchronized(ioLock) {
            if (cacheLoaded) return cached
            val loaded = runCatching { parseFile() }.getOrNull()
            cached = loaded
            cacheLoaded = true
            return loaded
        }
    }

    /** Reconstruye los [MediaItem] consultando Room en bloques de 500 para no superar el límite de SQLite. */
    suspend fun loadResolved(): ResolvedQueue? =
        withContext(Dispatchers.IO) {
            val saved = readSaved() ?: return@withContext null
            if (saved.ids.isEmpty()) return@withContext null

            val byId = HashMap<Long, TrackEntity>(saved.ids.size * 2)
            for (chunk in saved.ids.distinct().chunked(500)) {
                for (track in dao.byIds(chunk)) {
                    byId[track.id] = track
                }
            }
            if (byId.isEmpty()) return@withContext null

            val items = ArrayList<MediaItem>(saved.ids.size)
            val savedClamped = saved.index.coerceIn(0, saved.ids.lastIndex)
            var adjustedIndex = -1
            var currentKept = false

            for (i in saved.ids.indices) {
                val entity = byId[saved.ids[i]]
                if (entity != null) {
                    if (i == savedClamped) {
                        adjustedIndex = items.size
                        currentKept = true
                    } else if (i > savedClamped && adjustedIndex < 0) {
                        adjustedIndex = items.size
                    }
                    items += entity.toMediaItem()
                }
            }
            if (items.isEmpty()) return@withContext null
            val finalIndex = if (adjustedIndex >= 0) adjustedIndex else items.lastIndex
            val finalPos = if (currentKept) saved.positionMs.coerceAtLeast(0L) else 0L

            ResolvedQueue(
                items = items,
                index = finalIndex,
                positionMs = finalPos,
                shuffle = saved.shuffle,
                repeat = saved.repeat,
                fromSongs = saved.fromSongs,
            )
        }

    private fun writeSync(snapshot: SavedQueue?) {
        synchronized(ioLock) {
            runCatching {
                if (snapshot == null || snapshot.ids.isEmpty()) {
                    file.delete()
                    tmp.delete()
                    return
                }
                val np = snapshot.nowPlaying
                val header =
                    buildString {
                        append("v1\t")
                        append(snapshot.index).append('\t')
                        append(snapshot.positionMs.coerceAtLeast(0L)).append('\t')
                        append(if (snapshot.shuffle) '1' else '0').append('\t')
                        append(snapshot.repeat).append('\t')
                        append(if (snapshot.fromSongs) '1' else '0').append('\t')
                        append(np?.id ?: -1L).append('\t')
                        append(clean(np?.title)).append('\t')
                        append(clean(np?.artist)).append('\t')
                        append(clean(np?.artworkUri))
                    }
                val idsLine = snapshot.ids.joinToString(",")
                tmp.writeText("$header\n$idsLine\n")
                try {
                    Files.move(
                        tmp.toPath(),
                        file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: Exception) {
                    Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }

    private fun parseFile(): SavedQueue? {
        if (!file.exists()) return null
        val lines = file.readLines()
        if (lines.size < 2) return null
        val h = lines[0].split('\t')
        if (h.getOrNull(0) != "v1") return null

        val index = h.getOrNull(1)?.toIntOrNull() ?: 0
        val pos = h.getOrNull(2)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val shuffle = h.getOrNull(3) == "1"
        val repeat = h.getOrNull(4)?.toIntOrNull() ?: Player.REPEAT_MODE_OFF
        val fromSongs = h.getOrNull(5) == "1"
        val npId = h.getOrNull(6)?.toLongOrNull() ?: -1L
        val npTitle = h.getOrNull(7).orEmpty()
        val npArtist = h.getOrNull(8).orEmpty()
        val npArt = h.getOrNull(9)?.takeIf { it.isNotEmpty() }

        val ids =
            lines[1]
                .split(',')
                .mapNotNull { it.trim().toLongOrNull() }
        if (ids.isEmpty()) return null

        val nowPlaying =
            if (npId >= 0L && (npTitle.isNotEmpty() || npArtist.isNotEmpty())) {
                SavedNowPlaying(id = npId, title = npTitle, artist = npArtist, artworkUri = npArt)
            } else {
                null
            }
        return SavedQueue(
            ids = ids,
            index = index.coerceIn(0, ids.lastIndex),
            positionMs = pos,
            shuffle = shuffle,
            repeat = repeat,
            fromSongs = fromSongs,
            nowPlaying = nowPlaying,
        )
    }

    private fun clean(s: String?): String =
        s?.replace('\t', ' ')?.replace('\n', ' ')?.replace('\r', ' ')?.trim().orEmpty()
}

/**
 * Observa [Player] en el hilo principal y le pasa instantáneas a [QueueStore].
 *
 * Reutiliza la lista de ids mientras la cola no cambie, así guardar el progreso cada 5 segundos
 * no recorre miles de elementos. No escribe nada hasta que [enable] confirma que la restauración
 * inicial ya terminó (para no pisar la cola guardada con un reproductor recién creado vacío).
 */
class QueueSaver(
    private val player: Player,
    private val store: QueueStore,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var enabled = false
    private var hadItems = false
    private var cachedIds: List<Long> = emptyList()
    private var idsDirty = true

    private val periodicSave =
        object : Runnable {
            override fun run() {
                handler.removeCallbacks(this)
                if (enabled && player.isPlaying && player.mediaItemCount > 0) {
                    captureAndSave(immediate = false)
                    handler.postDelayed(this, PERIODIC_MS)
                }
            }
        }

    private val debouncedSave = Runnable { captureAndSave(immediate = false) }

    private val listener =
        object : Player.Listener {
            override fun onEvents(
                player: Player,
                events: Player.Events,
            ) {
                if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                    idsDirty = true
                }
                if (!enabled) return
                val important =
                    events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_POSITION_DISCONTINUITY,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                    )
                if (important) {
                    scheduleSave()
                }
                if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                    handler.removeCallbacks(periodicSave)
                    if (player.isPlaying) {
                        handler.postDelayed(periodicSave, PERIODIC_MS)
                    }
                }
            }
        }

    fun attach() {
        player.addListener(listener)
    }

    /** Activa el guardado una vez que el servicio terminó de cargar (o descartar) la cola anterior. */
    fun enable() {
        if (enabled) return
        enabled = true
        idsDirty = true
        if (player.mediaItemCount > 0) {
            hadItems = true
            captureAndSave(immediate = false)
            if (player.isPlaying) {
                handler.removeCallbacks(periodicSave)
                handler.postDelayed(periodicSave, PERIODIC_MS)
            }
        }
    }

    fun flushNow() {
        if (!enabled) return
        handler.removeCallbacks(debouncedSave)
        captureAndSave(immediate = true)
    }

    fun release() {
        flushNow()
        player.removeListener(listener)
        handler.removeCallbacksAndMessages(null)
    }

    private fun scheduleSave() {
        handler.removeCallbacks(debouncedSave)
        handler.postDelayed(debouncedSave, DEBOUNCE_MS)
    }

    private fun captureAndSave(immediate: Boolean) {
        if (!enabled) return
        val count = player.mediaItemCount
        if (count == 0) {
            if (hadItems) {
                hadItems = false
                cachedIds = emptyList()
                if (immediate) store.saveNow(null) else store.saveAsync(null)
            }
            return
        }
        hadItems = true
        if (idsDirty || cachedIds.size != count) {
            val list = ArrayList<Long>(count)
            for (i in 0 until count) {
                player.getMediaItemAt(i).mediaId.toLongOrNull()?.let { list += it }
            }
            cachedIds = list
            idsDirty = false
        }
        if (cachedIds.isEmpty()) return

        val curIndex = player.currentMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: 0
        val curItem = player.currentMediaItem
        val curId = curItem?.mediaId?.toLongOrNull()
        val meta = curItem?.mediaMetadata
        val nowPlaying =
            if (curId != null) {
                SavedNowPlaying(
                    id = curId,
                    title = meta?.title?.toString().orEmpty(),
                    artist = meta?.artist?.toString().orEmpty(),
                    artworkUri = meta?.artworkUri?.toString(),
                )
            } else {
                null
            }
        val snapshot =
            SavedQueue(
                ids = cachedIds,
                index = curIndex.coerceIn(0, cachedIds.lastIndex),
                positionMs = player.currentPosition.coerceAtLeast(0L),
                shuffle = player.shuffleModeEnabled,
                repeat = player.repeatMode,
                fromSongs = store.fromSongs,
                nowPlaying = nowPlaying,
            )
        if (immediate) store.saveNow(snapshot) else store.saveAsync(snapshot)
    }

    private companion object {
        const val DEBOUNCE_MS = 350L
        const val PERIODIC_MS = 5_000L
    }
}
