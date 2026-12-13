package com.bismopower.app.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Busca carátulas en internet con dos servicios públicos que no piden cuenta:
 *
 * - iTunes Search API (de Apple, documentada): la miniatura trae "100x100bb" en la dirección; si se
 *   cambia por "100000x100000-999" Apple entrega la imagen original (muchas veces 3000 × 3000).
 *   Pide no pasar de ~20 búsquedas por minuto: aquí solo se busca cuando el usuario lo pide.
 * - Deezer API: `cover_xl` es de 1000 × 1000.
 *
 * Solo sale del teléfono el texto que se busca. La imagen elegida la guarda [CustomCovers].
 */
object CoverSearch {
    data class Result(
        val source: String,
        val album: String,
        val artist: String,
        /** Para la cuadrícula (~300 px). */
        val thumb: String,
        /** La más grande que da el servicio; si falla, se prueba con [fallbacks]. */
        val full: String,
        val fallbacks: List<String>,
        /** Lo que se muestra: "3000 px" (iTunes, "hasta") o "1000 px" (Deezer). */
        val sizeLabel: String,
    )

    sealed interface Outcome {
        data class Found(
            val results: List<Result>,
        ) : Outcome

        data object Empty : Outcome

        data object Failed : Outcome
    }

    private const val AGENT = "BismoPower (https://github.com/juanjoserodriguezmora4-spec/reproductor-musica)"
    private const val MAX_BYTES = 30 * 1024 * 1024

    /** Texto inicial de la búsqueda: "artista título", ya sin "(Official Video)" y parecidos. */
    fun queryFor(
        title: String,
        artist: String,
    ): String {
        val (t, a) = Lrclib.clean(title, artist)
        return listOf(a, t).filter { it.isNotBlank() }.joinToString(" ")
    }

    suspend fun search(query: String): Outcome =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isBlank()) return@withContext Outcome.Empty
            coroutineScope {
                val apple = async { runCatching { itunes(q) } }
                val deezer = async { runCatching { deezer(q) } }
                val a = apple.await()
                val d = deezer.await()
                if (a.isFailure && d.isFailure) return@coroutineScope Outcome.Failed
                // Intercaladas: primero la mejor de iTunes (más grande), luego la de Deezer, y así.
                val la = a.getOrDefault(emptyList())
                val ld = d.getOrDefault(emptyList())
                val mixed = ArrayList<Result>()
                for (i in 0 until maxOf(la.size, ld.size)) {
                    la.getOrNull(i)?.let { mixed += it }
                    ld.getOrNull(i)?.let { mixed += it }
                }
                if (mixed.isEmpty()) Outcome.Empty else Outcome.Found(mixed.take(12))
            }
        }

    private fun itunes(q: String): List<Result> {
        val country = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
        var list = itunesIn(q, country)
        if (list.isEmpty() && country != "US") list = itunesIn(q, "US")
        return list
    }

    private fun itunesIn(
        q: String,
        country: String,
    ): List<Result> {
        val body = get("https://itunes.apple.com/search?term=${enc(q)}&media=music&entity=song&limit=25&country=$country") ?: return emptyList()
        val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<Result>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val art = o.optString("artworkUrl100").takeIf { it.contains("100x100") } ?: continue
            val key = o.optLong("collectionId").takeIf { it != 0L }?.toString() ?: art
            if (!seen.add(key)) continue
            out +=
                Result(
                    source = "iTunes",
                    album = o.optString("collectionName").ifBlank { o.optString("trackName") },
                    artist = o.optString("artistName"),
                    thumb = art.replace("100x100bb", "300x300bb"),
                    full = art.replace("100x100bb", "100000x100000-999"),
                    fallbacks = listOf(art.replace("100x100bb", "3000x3000bb"), art.replace("100x100bb", "1400x1400bb")),
                    sizeLabel = "3000 px",
                )
            if (out.size >= 6) break
        }
        return out
    }

    private fun deezer(q: String): List<Result> {
        val body = get("https://api.deezer.com/search?q=${enc(q)}&limit=25") ?: return emptyList()
        val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val seen = HashSet<Long>()
        val out = ArrayList<Result>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val album = o.optJSONObject("album") ?: continue
            if (!seen.add(album.optLong("id"))) continue
            val xl = album.optString("cover_xl").takeIf { it.startsWith("http") } ?: continue
            out +=
                Result(
                    source = "Deezer",
                    album = album.optString("title"),
                    artist = o.optJSONObject("artist")?.optString("name") ?: "",
                    thumb = album.optString("cover_medium").takeIf { it.startsWith("http") } ?: xl,
                    full = xl,
                    fallbacks = emptyList(),
                    sizeLabel = "1000 px",
                )
            if (out.size >= 6) break
        }
        return out
    }

    /** Baja la imagen en la mayor calidad que se pueda. null si no se pudo. */
    suspend fun download(r: Result): ByteArray? =
        withContext(Dispatchers.IO) {
            for (url in listOf(r.full) + r.fallbacks) {
                val bytes = runCatching { getBytes(url) }.getOrNull()
                if (bytes != null && bytes.size > 1024) return@withContext bytes
            }
            null
        }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", AGENT)
        }

    private fun get(url: String): String? {
        val c = open(url)
        try {
            c.setRequestProperty("Accept", "application/json")
            return when (c.responseCode) {
                200 -> c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                404 -> null
                else -> throw IOException("respondió ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }

    private fun getBytes(url: String): ByteArray? {
        val c = open(url)
        try {
            if (c.responseCode != 200) return null
            val out = ByteArrayOutputStream()
            c.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) return null
                }
            }
            return out.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
}
