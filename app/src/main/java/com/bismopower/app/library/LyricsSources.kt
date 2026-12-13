package com.bismopower.app.library

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.abs

/**
 * Proveedores de letras de internet. Todos devuelven [Lrclib.Result].
 *
 * - SimpMusic Lyrics: base comunitaria; busca por el id del video de YouTube, que Bruma guarda
 *   dentro de la canción (enlace en el comentario). Sin ese enlace no se puede usar.
 * - LRCLIB: API abierta (ver [Lrclib]).
 * - Musixmatch, NetEase, KuGou y QQ Music: NO tienen una API pública; se usan las direcciones que
 *   usan sus propias apps. Pueden dejar de funcionar sin aviso: si fallan, simplemente no hay letra
 *   de ese proveedor. Código propio; las direcciones se vieron en proyectos abiertos (syncedlyrics).
 *
 * Solo sale del teléfono el título, el artista, la duración (y el id de YouTube para SimpMusic).
 */
object LyricsSources {
    enum class Source(
        val id: String,
        val label: String,
    ) {
        SIMPMUSIC("SIMPMUSIC", "SimpMusic"),
        LRCLIB("LRCLIB", "LRCLIB"),
        MUSIXMATCH("MUSIXMATCH", "Musixmatch"),
        NETEASE("NETEASE", "NetEase"),
        KUGOU("KUGOU", "KuGou"),
        QQ("QQ", "QQ Music"),
        ;

        companion object {
            fun of(id: String?): Source? = entries.firstOrNull { it.id == id || it.label == id }
        }
    }

    data class Query(
        val title: String,
        val artist: String,
        val album: String,
        /** 0 si no se sabe. */
        val durationSec: Int,
        /** Id del video de YouTube (11 letras), si la canción lo trae. */
        val videoId: String?,
    )

    suspend fun find(
        source: Source,
        q: Query,
    ): Lrclib.Result =
        withContext(Dispatchers.IO) {
            try {
                when (source) {
                    Source.LRCLIB -> Lrclib.find(q.title, q.artist, q.album, q.durationSec)
                    Source.SIMPMUSIC -> simpMusic(q)
                    Source.MUSIXMATCH -> musixmatch(q)
                    Source.NETEASE -> netease(q)
                    Source.KUGOU -> kugou(q)
                    Source.QQ -> qq(q)
                }
            } catch (e: IOException) {
                Lrclib.Result.Failed
            } catch (e: Exception) {
                // Respuesta con otra forma (el servicio cambió): se toma como "no está".
                Lrclib.Result.NotFound
            }
        }

    // ---------------------------------------------------------------- SimpMusic

    private fun simpMusic(q: Query): Lrclib.Result {
        val id = q.videoId ?: return Lrclib.Result.NotFound
        val body = get("https://api-lyrics.simpmusic.org/v1/$id") ?: return Lrclib.Result.NotFound
        val root = JSONObject(body)
        val data = root.opt("data")
        val item =
            when (data) {
                is JSONArray -> (0 until data.length()).mapNotNull { data.optJSONObject(it) }.firstOrNull { !it.str("syncedLyrics").isNullOrBlank() } ?: data.optJSONObject(0)
                is JSONObject -> data
                else -> null
            } ?: return Lrclib.Result.NotFound
        item.str("syncedLyrics")?.let { return found(it, q, synced = true) }
        item.str("plainLyric")?.let { return found(it, q, synced = false) }
        return Lrclib.Result.NotFound
    }

    // ---------------------------------------------------------------- Musixmatch

    private const val MXM = "https://apic-desktop.musixmatch.com/ws/1.1/"
    private var mxmToken: String? = null
    private var mxmTokenAt = 0L

    private fun mxm(
        action: String,
        params: String,
    ): JSONObject {
        val token = mxmToken()
        val url = "$MXM$action?$params&app_id=web-desktop-app-v1.0&usertoken=${enc(token)}&t=${System.currentTimeMillis()}"
        val body = get(url, MXM_HEADERS) ?: throw IOException("Musixmatch sin respuesta")
        val msg = JSONObject(body).getJSONObject("message")
        val status = msg.getJSONObject("header").optInt("status_code")
        // 401 = la llave venció o pidió captcha: se pide otra la próxima vez.
        if (status == 401) {
            mxmToken = null
            throw IOException("Musixmatch no dio permiso")
        }
        return msg
    }

    @Synchronized
    private fun mxmToken(): String {
        val cached = mxmToken
        if (cached != null && System.currentTimeMillis() - mxmTokenAt < 10 * 60_000) return cached
        val url = "${MXM}token.get?app_id=web-desktop-app-v1.0&user_language=es&t=${System.currentTimeMillis()}"
        val body = get(url, MXM_HEADERS) ?: throw IOException("Musixmatch sin respuesta")
        val token =
            JSONObject(body).getJSONObject("message").optJSONObject("body")?.str("user_token")
                ?.takeIf { !it.startsWith("UpgradeOnly") }
                ?: throw IOException("Musixmatch no dio la llave")
        mxmToken = token
        mxmTokenAt = System.currentTimeMillis()
        return token
    }

    private val MXM_HEADERS = mapOf("Cookie" to "AWSELBCORS=0; AWSELB=0")

    private fun musixmatch(q: Query): Lrclib.Result {
        val search =
            mxm(
                "track.search",
                "q_track=${enc(q.title)}" + (if (q.artist.isNotBlank()) "&q_artist=${enc(q.artist)}" else "") +
                    "&page_size=8&page=1&s_track_rating=desc",
            )
        val list = search.optJSONObject("body")?.optJSONArray("track_list") ?: return Lrclib.Result.NotFound
        val tracks = (0 until list.length()).mapNotNull { list.optJSONObject(it)?.optJSONObject("track") }
        val best =
            pick(tracks, q, title = { it.optString("track_name") }, artist = { it.optString("artist_name") }, seconds = { it.optInt("track_length") }) {
                it.optInt("has_subtitles") == 1
            } ?: return Lrclib.Result.NotFound
        val id = best.optLong("track_id")
        if (best.optInt("instrumental") == 1) return Lrclib.Result.Instrumental
        if (best.optInt("has_subtitles") == 1) {
            val sub = mxm("track.subtitle.get", "track_id=$id&subtitle_format=lrc")
            sub.optJSONObject("body")?.optJSONObject("subtitle")?.str("subtitle_body")?.let { return found(it, q, synced = true) }
        }
        if (best.optInt("has_lyrics") == 1) {
            val lyr = mxm("track.lyrics.get", "track_id=$id")
            lyr.optJSONObject("body")?.optJSONObject("lyrics")?.str("lyrics_body")?.let { return found(it, q, synced = false) }
        }
        return Lrclib.Result.NotFound
    }

    // ---------------------------------------------------------------- NetEase

    private val NETEASE_HEADERS = mapOf("Referer" to "https://music.163.com/", "User-Agent" to BROWSER)

    private fun netease(q: Query): Lrclib.Result {
        val body =
            get("https://music.163.com/api/search/get?s=${enc(keyword(q))}&type=1&limit=10&offset=0", NETEASE_HEADERS)
                ?: return Lrclib.Result.NotFound
        val songs = JSONObject(body).optJSONObject("result")?.optJSONArray("songs") ?: return Lrclib.Result.NotFound
        val list = (0 until songs.length()).mapNotNull { songs.optJSONObject(it) }
        val best =
            pick(
                list,
                q,
                title = { it.optString("name") },
                artist = { it.optJSONArray("artists")?.optJSONObject(0)?.optString("name") ?: "" },
                seconds = { (it.optLong("duration") / 1000).toInt() },
            ) ?: return Lrclib.Result.NotFound
        val lyr = get("https://music.163.com/api/song/lyric?id=${best.optLong("id")}&lv=-1&tv=-1", NETEASE_HEADERS) ?: return Lrclib.Result.NotFound
        val root = JSONObject(lyr)
        if (root.optBoolean("pureMusic") || root.optBoolean("nolyric")) return Lrclib.Result.Instrumental
        val text = root.optJSONObject("lrc")?.str("lyric") ?: return Lrclib.Result.NotFound
        return found(text, q, synced = true)
    }

    // ---------------------------------------------------------------- KuGou

    private fun kugou(q: Query): Lrclib.Result {
        val kw = enc("${q.title} - ${q.artist}".trim(' ', '-')).replace("+", "%20")
        // 1. Buscar la canción y, con su "hash", su letra.
        val songs =
            get("https://mobileservice.kugou.com/api/v3/search/song?version=9108&plat=0&pagesize=8&showtype=0&keyword=$kw")
                ?.let { JSONObject(it).optJSONObject("data")?.optJSONArray("info") }
        if (songs != null) {
            val list = (0 until songs.length()).mapNotNull { songs.optJSONObject(it) }
            for (song in list) {
                val d = song.optInt("duration")
                if (q.durationSec > 0 && d > 0 && abs(d - q.durationSec) > 4) continue
                if (!titleMatches(song.optString("songname"), q.title)) continue
                val hash = song.str("hash") ?: continue
                val cand = kugouCandidates("hash=$hash").firstOrNull() ?: continue
                kugouDownload(cand, q)?.let { return it }
            }
        }
        // 2. Buscar la letra directo por nombre y duración.
        val dur = if (q.durationSec > 0) "&duration=${q.durationSec * 1000}" else ""
        for (cand in kugouCandidates("keyword=$kw$dur").take(3)) {
            val d = (cand.optLong("duration") / 1000).toInt()
            if (q.durationSec > 0 && d > 0 && abs(d - q.durationSec) > 4) continue
            kugouDownload(cand, q)?.let { return it }
        }
        return Lrclib.Result.NotFound
    }

    private fun kugouCandidates(params: String): List<JSONObject> {
        val body = get("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&$params") ?: return emptyList()
        val arr = JSONObject(body).optJSONArray("candidates") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    private fun kugouDownload(
        cand: JSONObject,
        q: Query,
    ): Lrclib.Result? {
        val id = cand.optString("id")
        val key = cand.optString("accesskey")
        if (id.isBlank() || key.isBlank()) return null
        val body = get("https://lyrics.kugou.com/download?fmt=lrc&charset=utf8&client=pc&ver=1&id=${enc(id)}&accesskey=${enc(key)}") ?: return null
        val content = JSONObject(body).str("content") ?: return null
        val text = String(Base64.decode(content, Base64.DEFAULT), Charsets.UTF_8)
        if ("纯音乐" in text.take(200)) return Lrclib.Result.Instrumental
        return found(text, q, synced = true).takeIf { it is Lrclib.Result.Found }
    }

    // ---------------------------------------------------------------- QQ Music

    private val QQ_HEADERS = mapOf("Referer" to "https://y.qq.com/", "User-Agent" to BROWSER)

    private fun qq(q: Query): Lrclib.Result {
        val body =
            get("https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?key=${enc(keyword(q))}&format=json", QQ_HEADERS)
                ?: return Lrclib.Result.NotFound
        val song = JSONObject(body).optJSONObject("data")?.optJSONObject("song") ?: return Lrclib.Result.NotFound
        val arr = song.optJSONArray("itemlist") ?: song.optJSONArray("list") ?: return Lrclib.Result.NotFound
        val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        val best =
            pick(
                list,
                q,
                title = { it.str("name") ?: it.optString("songname") },
                artist = { it.optString("singer") },
                seconds = { it.optInt("interval") },
            ) ?: return Lrclib.Result.NotFound
        val mid = best.str("mid") ?: best.str("songmid") ?: return Lrclib.Result.NotFound
        val lyr =
            get(
                "https://i.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${enc(mid)}&g_tk=5381&format=json&inCharset=utf8&outCharset=utf-8&nobase64=1",
                QQ_HEADERS,
            ) ?: return Lrclib.Result.NotFound
        val text = JSONObject(lyr).str("lyric")?.let(::unescape) ?: return Lrclib.Result.NotFound
        if ("纯音乐" in text.take(200)) return Lrclib.Result.Instrumental
        return found(text, q, synced = true)
    }

    // ---------------------------------------------------------------- comunes

    private const val BROWSER = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120 Mobile Safari/537.36"

    private fun keyword(q: Query) = listOf(q.title, q.artist).filter { it.isNotBlank() }.joinToString(" ")

    /**
     * El candidato que mejor coincide: el título tiene que parecerse y la duración quedar a ±4 s
     * (si se sabe). Gana el que también coincide en artista y, si se da [prefer], el que lo cumple.
     */
    private fun pick(
        list: List<JSONObject>,
        q: Query,
        title: (JSONObject) -> String,
        artist: (JSONObject) -> String,
        seconds: (JSONObject) -> Int,
        prefer: ((JSONObject) -> Boolean)? = null,
    ): JSONObject? =
        list
            .filter { o ->
                val d = seconds(o)
                titleMatches(title(o), q.title) && (q.durationSec <= 0 || d <= 0 || abs(d - q.durationSec) <= 4)
            }.minByOrNull { o ->
                val d = seconds(o)
                var score = if (q.durationSec > 0 && d > 0) abs(d - q.durationSec).toDouble() else 2.0
                if (q.artist.isNotBlank() && !artistMatches(artist(o), q.artist)) score += 6.0
                if (prefer != null && !prefer(o)) score += 3.0
                score
            }

    private fun titleMatches(
        candidate: String,
        wanted: String,
    ): Boolean {
        val a = fold(candidate.replace(Regex("""\s*[(\[（].*$"""), ""))
        val b = fold(wanted.replace(Regex("""\s*[(\[（].*$"""), ""))
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b || a.contains(b) || b.contains(a)
    }

    private fun artistMatches(
        candidate: String,
        wanted: String,
    ): Boolean {
        val a = fold(candidate)
        val b = fold(wanted)
        if (a.isEmpty() || b.isEmpty()) return true
        return a.contains(b) || b.contains(a) || wanted.split(',', '&', '、', '/').any { p -> fold(p).let { it.length > 2 && a.contains(it) } }
    }

    /** Limpia la letra (créditos chinos al principio, línea "Artista - Título") y arma el resultado. */
    private fun found(
        raw: String,
        q: Query,
        synced: Boolean,
    ): Lrclib.Result {
        val text = tidy(raw, q)
        if (text.isBlank()) return Lrclib.Result.NotFound
        val hasTimes = TIME.containsMatchIn(text)
        return Lrclib.Result.Found(text, synced = synced && hasTimes)
    }

    private val TIME = Regex("""\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?]""")
    private val CREDIT =
        Regex(
            """^\s*(作词|作曲|编曲|作詞|編曲|词|曲|制作人?|製作|监制|混音|母带|和声|吉他|贝斯|鼓|录音|出品|发行|企划|演唱|歌手|原唱|OP|SP|Lyrics?( by)?|Lyricist|Composer|Composed by|Producer|Produced by|Arranger|Arranged by|Written by|Music by|Mix(ed)?( by)?|Master(ed)?( by)?)\s*[:：]""",
            RegexOption.IGNORE_CASE,
        )

    private fun tidy(
        raw: String,
        q: Query,
    ): String {
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val title = fold(q.title)
        val artist = fold(q.artist)
        val out = ArrayList<String>()
        var musical = 0
        for (line in lines) {
            val words = TIME.replace(line, "").trim()
            val early = musical < 6
            // Créditos ("作词 : …", "Composer: …") al principio o al final.
            if (words.isNotEmpty() && CREDIT.containsMatchIn(words)) continue
            // "Artista - Título" como primera línea.
            if (early && words.contains(" - ") && title.isNotEmpty() && fold(words).contains(title) && (artist.isEmpty() || fold(words).contains(artist))) continue
            if (words.isNotEmpty()) musical++
            out += line
        }
        return out.joinToString("\n").trim()
    }

    private fun unescape(s: String) =
        s
            .replace("&#58;", ":")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&#10;", "\n")
            .replace("&#13;", "")
            .replace("&#32;", " ")
            .replace("&#40;", "(")
            .replace("&#41;", ")")
            .replace("&#45;", "-")
            .replace("&#46;", ".")
            .replace("&amp;", "&")

    private fun JSONObject.str(key: String): String? = optString(key, "").takeIf { it.isNotBlank() && it != "null" }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun fold(s: String) =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("[^\\p{L}\\p{N}]"), "")

    /** El cuerpo de la respuesta; null si no existe (404). Lanza IOException sin internet o con error del servidor. */
    private fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8_000
            c.readTimeout = 10_000
            c.setRequestProperty("User-Agent", headers["User-Agent"] ?: "BismoPower (https://github.com/juanjoserodriguezmora4-spec/reproductor-musica)")
            c.setRequestProperty("Accept", "application/json")
            headers.forEach { (k, v) -> if (k != "User-Agent") c.setRequestProperty(k, v) }
            return when (val code = c.responseCode) {
                200 -> c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                404 -> null
                else -> throw IOException("respondió $code")
            }
        } finally {
            c.disconnect()
        }
    }
}
