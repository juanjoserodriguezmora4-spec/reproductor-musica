package com.bismopower.app.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.abs

/**
 * Letras sincronizadas de LRCLIB (https://lrclib.net): un servicio abierto y gratuito, hecho
 * para que los reproductores pidan letras. No necesita cuenta ni clave; pide que las apps se
 * identifiquen con su nombre (User-Agent). Lo único que sale del teléfono es el título, el
 * artista, el álbum y la duración de la canción.
 */
object Lrclib {
    sealed interface Result {
        /** [text] en formato LRC (con tiempos) si [synced]; si no, texto normal. */
        data class Found(
            val text: String,
            val synced: Boolean,
        ) : Result

        data object Instrumental : Result

        data object NotFound : Result

        /** Sin internet o el servicio no respondió: se vuelve a intentar más tarde. */
        data object Failed : Result
    }

    private const val BASE = "https://lrclib.net/api"
    private const val AGENT = "BismoPower (https://github.com/juanjoserodriguezmora4-spec/reproductor-musica)"

    /** Busca la letra. [durationSec] = 0 si no se sabe. */
    suspend fun find(
        title: String,
        artist: String,
        album: String,
        durationSec: Int,
    ): Result =
        withContext(Dispatchers.IO) {
            val (t, a) = clean(title, artist)
            if (t.isBlank()) return@withContext Result.NotFound
            try {
                // 1. Búsqueda exacta (título, artista, álbum y duración ±2 s).
                if (a.isNotBlank() && durationSec > 0) {
                    val q = buildString {
                        append("track_name=").append(enc(t))
                        append("&artist_name=").append(enc(a))
                        if (album.isNotBlank() && !album.equals("Álbum desconocido", true)) append("&album_name=").append(enc(album))
                        append("&duration=").append(durationSec)
                    }
                    val body = get("$BASE/get?$q")
                    if (body != null) toResult(JSONObject(body))?.let { return@withContext it }
                }
                // 2. Búsqueda libre y elegir el que mejor coincide en duración.
                val q = if (a.isNotBlank()) "track_name=${enc(t)}&artist_name=${enc(a)}" else "q=${enc(t)}"
                val list = get("$BASE/search?$q")?.let { JSONArray(it) } ?: return@withContext Result.NotFound
                pick(list, durationSec)?.let { toResult(it) } ?: Result.NotFound
            } catch (e: java.io.IOException) {
                Result.Failed
            } catch (e: org.json.JSONException) {
                Result.NotFound
            }
        }

    /** La que más se acerca en duración (±4 s si se sabe), prefiriendo las sincronizadas. */
    private fun pick(
        list: JSONArray,
        durationSec: Int,
    ): JSONObject? {
        var best: JSONObject? = null
        var bestScore = Double.MAX_VALUE
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val d = o.optDouble("duration", 0.0)
            val diff = if (durationSec > 0 && d > 0) abs(d - durationSec) else 0.0
            if (durationSec > 0 && d > 0 && diff > 4.0) continue
            val synced = !o.optString("syncedLyrics").isNullOrBlank() && o.optString("syncedLyrics") != "null"
            val score = diff + if (synced) 0.0 else 10.0
            if (score < bestScore) {
                bestScore = score
                best = o
            }
        }
        return best
    }

    private fun toResult(o: JSONObject): Result? {
        if (o.optBoolean("instrumental", false)) return Result.Instrumental
        val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (synced != null) return Result.Found(synced, synced = true)
        val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        if (plain != null) return Result.Found(plain, synced = false)
        return null
    }

    /** El cuerpo de la respuesta, o null si no existe (404). Lanza IOException sin internet. */
    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", AGENT)
            c.setRequestProperty("Accept", "application/json")
            return when (c.responseCode) {
                200 -> c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                404 -> null
                else -> throw java.io.IOException("LRCLIB respondió ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private val NOISE =
        Regex(
            """\s*[\(\[][^)\]]*(official|oficial|video|vídeo|audio|lyric|letra|visualizer|visualiser|hd|4k|remaster|en vivo|live session)[^)\]]*[)\]]""",
            RegexOption.IGNORE_CASE,
        )

    /**
     * Limpia lo típico de las descargas de YouTube: "(Official Video)", "[Letra]", artistas
     * "XVEVO" o "X - Topic", y títulos "Artista - Canción" cuando el artista no viene.
     */
    fun clean(
        title: String,
        artist: String,
    ): Pair<String, String> {
        var t = NOISE.replace(title, "").trim()
        var a =
            artist
                .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""VEVO$"""), "")
                .trim()
        if (a.equals("<unknown>", true) || a.equals("Artista desconocido", true)) a = ""
        val dash = t.indexOf(" - ")
        if (dash > 0) {
            val left = t.substring(0, dash).trim()
            val right = t.substring(dash + 3).trim()
            when {
                a.isBlank() -> {
                    a = left
                    t = right
                }
                fold(left) == fold(a) -> t = right
            }
        }
        return t.trim() to a
    }

    private fun fold(s: String) =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]"), "")
}
