package com.bismopower.app.library

import java.io.InputStream

/**
 * Formato y calidad de cada canción, para las etiquetas de las listas (MP3, FLAC, HQ, SQ…).
 *
 * Sin Android a propósito: se puede probar con kotlinc pasándole archivos.
 *
 * Etiquetas de calidad (como las usan los servicios de música):
 * - HI-RES: sin pérdida con más de 16 bits o más de 48 kHz
 * - SQ: sin pérdida con calidad de CD (16 bits, hasta 48 kHz)
 * - HQ: con pérdida a 256 kbps o más
 * - Nada: con pérdida por debajo de 256 kbps (lo normal no lleva sello)
 */
enum class AudioQuality(
    val label: String,
) {
    NONE(""),
    HQ("HQ"),
    SQ("SQ"),
    HIRES("HI-RES"),
}

object AudioFormat {
    /** Formatos sin pérdida por la extensión. M4A puede ser ALAC: se decide por el bitrate. */
    private val LOSSLESS = setOf("FLAC", "WAV", "AIFF", "AIF", "APE", "WV", "ALAC", "DSF", "DFF")

    /** Nombre corto del formato: por la extensión del archivo y, si no hay, por el tipo MIME. */
    fun formatOf(
        path: String?,
        mime: String?,
    ): String {
        val ext = path?.substringAfterLast('/', "")?.substringAfterLast('.', "")?.uppercase().orEmpty()
        val byExt =
            when (ext) {
                "MP3", "FLAC", "WAV", "M4A", "OGG", "OPUS", "AAC", "WMA", "AIFF", "APE", "WV", "DSF", "DFF", "ALAC" -> ext
                "AIF" -> "AIFF"
                "MP4", "M4B" -> "M4A"
                "OGA" -> "OGG"
                else -> ""
            }
        if (byExt.isNotEmpty()) return byExt
        val m = mime?.lowercase().orEmpty()
        return when {
            "mpeg" in m || "mp3" in m -> "MP3"
            "flac" in m -> "FLAC"
            "wav" in m -> "WAV"
            "mp4" in m || "m4a" in m -> "M4A"
            "aac" in m -> "AAC"
            "opus" in m -> "OPUS"
            "ogg" in m || "vorbis" in m -> "OGG"
            "aiff" in m -> "AIFF"
            "ms-wma" in m -> "WMA"
            else -> ""
        }
    }

    /** true si el formato guarda el audio sin pérdida (un M4A de 500 kbps o más es ALAC). */
    fun isLossless(
        format: String,
        kbps: Int,
    ): Boolean = format in LOSSLESS || (format == "M4A" && kbps >= 500)

    fun quality(
        format: String,
        kbps: Int,
        bits: Int,
        sampleRate: Int,
    ): AudioQuality =
        when {
            format.isEmpty() -> AudioQuality.NONE
            isLossless(format, kbps) -> if (bits > 16 || sampleRate > 48_000) AudioQuality.HIRES else AudioQuality.SQ
            kbps >= 256 -> AudioQuality.HQ
            else -> AudioQuality.NONE
        }

    /** true si vale la pena leer el encabezado del archivo para saber bits y frecuencia. */
    fun needsHeader(format: String): Boolean = format == "FLAC" || format == "WAV"

    /**
     * Bits por muestra y frecuencia leídos del encabezado (FLAC o WAV). Lee muy poco del archivo.
     * Devuelve (0, 0) si no lo reconoce.
     */
    fun readHeader(
        format: String,
        input: InputStream,
    ): Pair<Int, Int> =
        try {
            when (format) {
                "FLAC" -> readFlac(input)
                "WAV" -> readWav(input)
                else -> 0 to 0
            }
        } catch (_: Exception) {
            0 to 0
        }

    /**
     * FLAC: "fLaC" y enseguida el bloque STREAMINFO. Bytes 10–13 de ese bloque: frecuencia (20 bits),
     * canales − 1 (3 bits) y bits por muestra − 1 (5 bits). Algunos archivos traen antes una
     * etiqueta ID3, que se salta.
     */
    private fun readFlac(input: InputStream): Pair<Int, Int> {
        var head = input.readExactly(4) ?: return 0 to 0
        if (head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
            val rest = input.readExactly(6) ?: return 0 to 0
            val size = ((rest[2].toInt() and 0x7F) shl 21) or ((rest[3].toInt() and 0x7F) shl 14) or
                ((rest[4].toInt() and 0x7F) shl 7) or (rest[5].toInt() and 0x7F)
            input.skipExactly(size.toLong())
            head = input.readExactly(4) ?: return 0 to 0
        }
        if (String(head, Charsets.ISO_8859_1) != "fLaC") return 0 to 0
        val block = input.readExactly(4 + 18) ?: return 0 to 0
        if ((block[0].toInt() and 0x7F) != 0) return 0 to 0 // el primer bloque debe ser STREAMINFO
        val b = 4 + 10
        val rate = ((block[b].toInt() and 0xFF) shl 12) or ((block[b + 1].toInt() and 0xFF) shl 4) or ((block[b + 2].toInt() and 0xF0) shr 4)
        val bits = (((block[b + 2].toInt() and 0x01) shl 4) or ((block[b + 3].toInt() and 0xF0) shr 4)) + 1
        return bits to rate
    }

    /** WAV: "RIFF....WAVE" y luego trozos; el trozo "fmt " trae la frecuencia y los bits por muestra. */
    private fun readWav(input: InputStream): Pair<Int, Int> {
        val riff = input.readExactly(12) ?: return 0 to 0
        if (String(riff, 0, 4, Charsets.ISO_8859_1) != "RIFF" || String(riff, 8, 4, Charsets.ISO_8859_1) != "WAVE") return 0 to 0
        repeat(16) {
            val chunk = input.readExactly(8) ?: return 0 to 0
            val id = String(chunk, 0, 4, Charsets.ISO_8859_1)
            val size = le32(chunk, 4)
            if (id == "fmt ") {
                val fmt = input.readExactly(16) ?: return 0 to 0
                val rate = le32(fmt, 4)
                val bits = (fmt[14].toInt() and 0xFF) or ((fmt[15].toInt() and 0xFF) shl 8)
                return bits to rate
            }
            input.skipExactly(size.toLong() + (size and 1))
        }
        return 0 to 0
    }

    private fun le32(
        b: ByteArray,
        at: Int,
    ): Int = (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)

    private fun InputStream.readExactly(n: Int): ByteArray? {
        val out = ByteArray(n)
        var got = 0
        while (got < n) {
            val r = read(out, got, n - got)
            if (r < 0) return null
            got += r
        }
        return out
    }

    private fun InputStream.skipExactly(n: Long) {
        var left = n
        while (left > 0) {
            val s = skip(left)
            if (s <= 0) {
                if (read() < 0) return
                left--
            } else {
                left -= s
            }
        }
    }
}
