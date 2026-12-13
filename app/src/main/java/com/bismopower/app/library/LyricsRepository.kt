package com.bismopower.app.library

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.LruCache
import com.bismopower.app.data.SettingsRepository
import com.bismopower.app.data.db.TrackDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer

/**
 * Busca la letra de una canción, en este orden:
 *
 * 0. La que el usuario pegó a mano en BismoPower (se guarda en `filesDir/lyrics/<id>.lrc`).
 * 1. Un archivo .lrc con el mismo nombre al lado de la canción (cancion.mp3 → cancion.lrc).
 *    Desde Android 11 las apps no pueden leer archivos que no son música, así que esto solo
 *    funciona en teléfonos más viejos; para los nuevos está el punto 2.
 * 2. Un .lrc con ese nombre dentro de la "carpeta de letras" elegida en Ajustes (o sus subcarpetas).
 * 3. La letra guardada dentro del propio archivo de audio (ver [TagLyrics]).
 * 4. La que se bajó de internet ([LyricsSources]); se guarda en `filesDir/lyrics_online/`
 *    (`<id>.lrc` + `<id>.from` con el proveedor).
 *
 * Si no hay ninguna y "Letras de internet" está encendido, [autoFetch] (lo llama el servicio al
 * cambiar de canción) la busca una sola vez en los proveedores, en el orden de [AUTO_ORDER]: gana
 * la primera sincronizada. Lo que no se encontró no se vuelve a pedir en 7 días (archivo
 * `<id>.none`), salvo que el usuario toque "Buscar en internet" o elija un proveedor a mano.
 *
 * También guarda el desfase de la letra de cada canción ([offsetOf], [setOffset]).
 */
class LyricsRepository(
    private val context: Context,
    private val settings: SettingsRepository,
    private val tracks: TrackDao,
) {
    private val cache = LruCache<Long, Lyrics>(40)
    private val missing = HashSet<Long>()
    private val mutex = Mutex()
    private val pastedDir = File(context.filesDir, "lyrics")
    private val onlineDir = File(context.filesDir, "lyrics_online")
    private val offsetFile = File(context.filesDir, "lyrics_offsets.tsv")
    private val fetching = HashSet<Long>()
    private var offsets: MutableMap<Long, Long>? = null

    private val _changes = MutableStateFlow(0)

    /** Sube cada vez que se pega, cambia o quita una letra: la pantalla de la letra la vuelve a buscar. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** Archivos .lrc de la carpeta de letras: nombre sin extensión (en minúsculas) → dirección. */
    private var index: Map<String, Uri>? = null
    private var indexFor: String? = null
    private var indexBuiltAt = 0L

    /** Olvida lo que ya buscó (por ejemplo, al cambiar la carpeta de letras). */
    fun invalidate() {
        synchronized(missing) { missing.clear() }
        cache.evictAll()
        index = null
        indexFor = null
    }

    private fun pastedFile(trackId: Long) = File(pastedDir, "$trackId.lrc")

    /** El texto que el usuario pegó para esta canción, o null si no pegó ninguno. */
    suspend fun pasted(trackId: Long): String? =
        withContext(Dispatchers.IO) {
            runCatching { pastedFile(trackId).takeIf { it.exists() }?.readText() }.getOrNull()
        }

    /**
     * Guarda la letra pegada a mano. Si trae tiempos tipo `[01:23.45]` queda sincronizada.
     * Devuelve false si el texto está vacío o no se pudo guardar.
     */
    suspend fun savePasted(
        trackId: Long,
        text: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (LrcParser.parse(text, PASTED) == null) return@withContext false
            val ok =
                runCatching {
                    pastedDir.mkdirs()
                    pastedFile(trackId).writeText(text)
                }.isSuccess
            forget(trackId)
            ok
        }

    /** Borra la letra pegada; vuelve a buscar en los archivos .lrc y en la canción. */
    suspend fun removePasted(trackId: Long) =
        withContext(Dispatchers.IO) {
            runCatching { pastedFile(trackId).delete() }
            forget(trackId)
        }

    private fun forget(trackId: Long) {
        cache.remove(trackId)
        synchronized(missing) { missing -= trackId }
        _changes.value++
    }

    suspend fun forTrack(trackId: Long): Lyrics? =
        withContext(Dispatchers.IO) {
            cache.get(trackId)?.let { return@withContext it }
            if (synchronized(missing) { trackId in missing }) return@withContext null
            val found = runCatching { search(trackId) }.getOrNull()
            if (found != null) cache.put(trackId, found) else synchronized(missing) { missing += trackId }
            found
        }

    @Suppress("DEPRECATION") // DATA sigue siendo la forma de saber la ruta del archivo.
    private suspend fun search(trackId: Long): Lyrics? {
        val audio = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)
        var path: String? = null
        var displayName: String? = null
        context.contentResolver
            .query(audio, arrayOf(MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DISPLAY_NAME), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) {
                    path = c.getString(0)
                    displayName = c.getString(1)
                }
            }
        val base = (displayName ?: path?.let { File(it).name })?.substringBeforeLast('.')

        // 0. Pegada a mano en la app.
        runCatching { pastedFile(trackId).takeIf { it.exists() }?.readText() }
            .getOrNull()
            ?.let { text -> LrcParser.parse(text, PASTED)?.let { return it } }

        // 1. Al lado de la canción.
        path?.let { p ->
            val lrc = File(p.substringBeforeLast('.') + ".lrc")
            val text = runCatching { if (lrc.canRead()) lrc.readText() else null }.getOrNull()
            if (text != null) LrcParser.parse(text, "archivo .lrc")?.let { return it }
        }

        // 2. En la carpeta de letras.
        if (base != null) {
            val uri = lyricsIndex()[base.lowercase()]
            if (uri != null) {
                val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                if (text != null) LrcParser.parse(text, "archivo .lrc")?.let { return it }
            }
        }

        // 3. Dentro del archivo de audio.
        readEnds(audio)?.let { (head, tail) ->
            TagLyrics.find(head, tail)?.let { embedded -> LrcParser.parse(embedded, "incluida en la canción")?.let { return it } }
        }

        // 4. Bajada de internet.
        return online(trackId)
    }

    private fun onlineFile(trackId: Long) = File(onlineDir, "$trackId.lrc")

    private fun instrumentalFile(trackId: Long) = File(onlineDir, "$trackId.instrumental")

    private fun fromFile(trackId: Long) = File(onlineDir, "$trackId.from")

    private fun noneFile(trackId: Long) = File(onlineDir, "$trackId.none")

    private fun online(trackId: Long): Lyrics? {
        // Las bajadas antes de que hubiera varios proveedores son todas de LRCLIB.
        val provider = runCatching { fromFile(trackId).takeIf { it.exists() }?.readText()?.trim() }.getOrNull()
            ?.let { LyricsSources.Source.of(it)?.label ?: it } ?: LyricsSources.Source.LRCLIB.label
        if (instrumentalFile(trackId).exists()) {
            return Lyrics(listOf(LyricLine(0, "Instrumental")), synced = false, source = ONLINE, provider = provider)
        }
        val text = runCatching { onlineFile(trackId).takeIf { it.exists() }?.readText() }.getOrNull() ?: return null
        return LrcParser.parse(text, ONLINE)?.copy(provider = provider)
    }

    private val videoIds = HashMap<Long, String?>()
    private val YOUTUBE = Regex("""(?:youtube\.com/(?:watch\?(?:[^"\s]*&)?v=|shorts/|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})""")

    /**
     * El id del video de YouTube de la canción, si lo trae dentro (Bruma/yt-dlp guardan el enlace
     * en el comentario o en "purl"). Se busca como texto en el principio y el final del archivo.
     */
    private fun videoIdOf(trackId: Long): String? {
        synchronized(videoIds) { if (videoIds.containsKey(trackId)) return videoIds[trackId] }
        val audio = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, trackId)
        val id =
            runCatching {
                readEnds(audio)?.let { (head, tail) ->
                    // Sin los ceros (texto UTF-16 de algunas etiquetas ID3).
                    fun look(b: ByteArray) = YOUTUBE.find(String(b, Charsets.ISO_8859_1).replace("\u0000", ""))?.groupValues?.get(1)
                    look(head) ?: look(tail)
                }
            }.getOrNull()
        synchronized(videoIds) { videoIds[trackId] = id }
        return id
    }

    /** Lo que se le pasa a los proveedores: título y artista limpios, duración e id de YouTube. */
    private suspend fun queryFor(trackId: Long): LyricsSources.Query? {
        val t = tracks.byId(trackId) ?: return null
        val (title, artist) = Lrclib.clean(t.title, t.artist)
        return LyricsSources.Query(title, artist, t.album, (t.durationMs / 1000).toInt(), videoIdOf(trackId))
    }

    /** true si la canción trae el enlace de YouTube (para SimpMusic). */
    suspend fun hasVideoId(trackId: Long): Boolean = withContext(Dispatchers.IO) { videoIdOf(trackId) != null }

    /** Busca en un solo proveedor, sin guardar nada (para la hoja "Elegir proveedor"). */
    suspend fun searchIn(
        source: LyricsSources.Source,
        trackId: Long,
    ): Lrclib.Result =
        withContext(Dispatchers.IO) {
            val q = queryFor(trackId) ?: return@withContext Lrclib.Result.NotFound
            LyricsSources.find(source, q)
        }

    /** Usa la letra que se eligió de un proveedor (reemplaza la de internet que hubiera). */
    suspend fun useOnline(
        trackId: Long,
        source: LyricsSources.Source,
        result: Lrclib.Result,
    ) = withContext(Dispatchers.IO) {
        save(trackId, source, result)
        forget(trackId)
    }

    private fun save(
        trackId: Long,
        source: LyricsSources.Source,
        result: Lrclib.Result,
    ) {
        runCatching {
            onlineDir.mkdirs()
            when (result) {
                is Lrclib.Result.Found -> {
                    onlineFile(trackId).writeText(result.text)
                    instrumentalFile(trackId).delete()
                }
                Lrclib.Result.Instrumental -> {
                    instrumentalFile(trackId).writeText("")
                    onlineFile(trackId).delete()
                }
                else -> return
            }
            fromFile(trackId).writeText(source.id)
            noneFile(trackId).delete()
        }
    }

    /**
     * La busca en internet si la canción no tiene letra, proveedor por proveedor ([AUTO_ORDER]):
     * gana la primera sincronizada; si solo hay sin tiempos, la del primero que la tenga. Sin
     * [force] respeta el ajuste "Letras de internet" y no repite búsquedas fallidas de los últimos
     * 7 días. Devuelve lo que pasó (Failed solo si ningún proveedor respondió).
     */
    suspend fun fetchOnline(
        trackId: Long,
        force: Boolean = false,
    ): Lrclib.Result? =
        withContext(Dispatchers.IO) {
            if (!force && !settings.current().onlineLyrics) return@withContext null
            if (!force && forTrack(trackId) != null) return@withContext null
            val none = noneFile(trackId)
            if (!force && none.exists() && System.currentTimeMillis() - none.lastModified() < RETRY_MS) return@withContext null
            synchronized(fetching) { if (!fetching.add(trackId)) return@withContext null }
            try {
                val q = queryFor(trackId) ?: return@withContext null
                var plain: Pair<LyricsSources.Source, Lrclib.Result.Found>? = null
                var answered = false
                var chosen: Pair<LyricsSources.Source, Lrclib.Result>? = null
                for (source in AUTO_ORDER) {
                    if (source == LyricsSources.Source.SIMPMUSIC && q.videoId == null) continue
                    val r = LyricsSources.find(source, q)
                    if (r != Lrclib.Result.Failed) answered = true
                    if (r is Lrclib.Result.Found && r.synced) {
                        chosen = source to r
                        break
                    }
                    if (r is Lrclib.Result.Found && plain == null) plain = source to r
                    // Solo las bases abiertas saben bien si una canción es instrumental.
                    if (r == Lrclib.Result.Instrumental && plain == null &&
                        (source == LyricsSources.Source.LRCLIB || source == LyricsSources.Source.SIMPMUSIC)
                    ) {
                        chosen = source to r
                        break
                    }
                }
                val pick = chosen ?: plain
                onlineDir.mkdirs()
                when {
                    pick != null -> {
                        save(trackId, pick.first, pick.second)
                        forget(trackId)
                    }
                    answered -> runCatching { none.writeText("") }
                }
                when {
                    pick != null -> pick.second
                    answered -> Lrclib.Result.NotFound
                    else -> Lrclib.Result.Failed
                }
            } finally {
                synchronized(fetching) { fetching -= trackId }
            }
        }

    /** La llama el servicio al cambiar de canción: busca en internet solo si hace falta. */
    suspend fun autoFetch(trackId: Long) {
        runCatching { fetchOnline(trackId) }
    }

    /** Borra la letra bajada de internet (por si vino la de otra canción). */
    suspend fun removeOnline(trackId: Long) =
        withContext(Dispatchers.IO) {
            runCatching {
                onlineFile(trackId).delete()
                instrumentalFile(trackId).delete()
                fromFile(trackId).delete()
                onlineDir.mkdirs()
                // Que no la vuelva a bajar sola: si se quiere, "Buscar en internet".
                noneFile(trackId).writeText("")
            }
            forget(trackId)
        }

    // ---------------------------------------------------------------- desfase

    private fun loadOffsets(): MutableMap<Long, Long> =
        offsets ?: HashMap<Long, Long>().also { map ->
            runCatching {
                offsetFile.takeIf { it.exists() }?.readLines()?.forEach { line ->
                    val parts = line.split('\t')
                    val id = parts.getOrNull(0)?.toLongOrNull()
                    val ms = parts.getOrNull(1)?.toLongOrNull()
                    if (id != null && ms != null) map[id] = ms
                }
            }
            offsets = map
        }

    /** Cuánto se corre la letra de esta canción, en ms (+ = la letra sale después). */
    fun offsetOf(trackId: Long): Long = synchronized(offsetFile) { loadOffsets()[trackId] ?: 0L }

    suspend fun setOffset(
        trackId: Long,
        ms: Long,
    ) = withContext(Dispatchers.IO) {
        synchronized(offsetFile) {
            val map = loadOffsets()
            if (ms == 0L) map.remove(trackId) else map[trackId] = ms
            runCatching { offsetFile.writeText(map.entries.joinToString("\n") { "${it.key}\t${it.value}" }) }
        }
        _changes.value++
    }

    /** El principio (512 KB) y el final (2 MB) del archivo: ahí están las etiquetas. */
    private fun readEnds(audio: Uri): Pair<ByteArray, ByteArray>? =
        context.contentResolver.openFileDescriptor(audio, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                val size = ch.size()
                val headLen = minOf(size, HEAD_BYTES.toLong()).toInt()
                val head = ByteBuffer.allocate(headLen)
                ch.position(0)
                while (head.hasRemaining() && ch.read(head) > 0) Unit
                val tailLen = minOf((size - headLen).coerceAtLeast(0L), TAIL_BYTES.toLong()).toInt()
                val tail = ByteBuffer.allocate(tailLen)
                if (tailLen > 0) {
                    ch.position(size - tailLen)
                    while (tail.hasRemaining() && ch.read(tail) > 0) Unit
                }
                head.array() to tail.array()
            }
        }

    /** Arma (o reutiliza) la lista de .lrc de la carpeta elegida. Se rehace como mucho cada minuto. */
    private suspend fun lyricsIndex(): Map<String, Uri> =
        mutex.withLock {
            val folder = settings.current().lyricsFolder ?: return@withLock emptyMap()
            val cached = index
            val fresh = SystemClock.elapsedRealtime() - indexBuiltAt < 60_000
            if (cached != null && indexFor == folder && fresh) return@withLock cached
            val tree = Uri.parse(folder)
            val map = HashMap<String, Uri>()
            runCatching { collect(tree, DocumentsContract.getTreeDocumentId(tree), map, depth = 0) }
            index = map
            indexFor = folder
            indexBuiltAt = SystemClock.elapsedRealtime()
            map
        }

    private fun collect(
        tree: Uri,
        parentId: String,
        out: MutableMap<String, Uri>,
        depth: Int,
    ) {
        if (depth > MAX_DEPTH) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        val dirs = ArrayList<String>()
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    dirs += id
                } else if (name.endsWith(".lrc", ignoreCase = true)) {
                    out[name.substringBeforeLast('.').lowercase()] = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                }
            }
        }
        dirs.forEach { collect(tree, it, out, depth + 1) }
    }

    companion object {
        /** El [Lyrics.source] de las letras pegadas a mano. */
        const val PASTED = "pegada a mano"

        /** El [Lyrics.source] de las letras bajadas de internet (el proveedor va en [Lyrics.provider]). */
        const val ONLINE = "de internet"

        /** Orden de la búsqueda automática: primero las abiertas y la que busca por el id de YouTube. */
        val AUTO_ORDER =
            listOf(
                LyricsSources.Source.SIMPMUSIC,
                LyricsSources.Source.LRCLIB,
                LyricsSources.Source.MUSIXMATCH,
                LyricsSources.Source.NETEASE,
                LyricsSources.Source.KUGOU,
                LyricsSources.Source.QQ,
            )
        private const val RETRY_MS = 7L * 24 * 60 * 60 * 1000
        private const val HEAD_BYTES = 512 * 1024
        private const val TAIL_BYTES = 2 * 1024 * 1024
        private const val MAX_DEPTH = 4
    }
}
