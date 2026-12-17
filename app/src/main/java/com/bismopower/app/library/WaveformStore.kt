package com.bismopower.app.library

import android.content.ContentUris
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

const val WAVEFORM_BARS = 60

/**
 * Extrae y guarda en caché (`filesDir/waveforms.tsv`) la forma de onda real de cada canción.
 *
 * Cada onda son [WAVEFORM_BARS] alturas (1 byte por barra en hexadecimal = 120 caracteres por
 * canción, ~650 KB para 5 000 canciones). Usa un único decodificador a la vez protegido por
 * [decodeMutex]: la canción que está en pantalla tiene prioridad inmediata y las siguientes de
 * la cola ([prefetch]) se preparan detrás sin competir con la reproducción.
 */
class WaveformStore(
    private val context: Context,
    scope: CoroutineScope,
) {
    private val file = File(context.filesDir, "waveforms.tsv")
    private val cache = ConcurrentHashMap<Long, ByteArray>()
    private val failed = ConcurrentHashMap.newKeySet<Long>()
    private val decodeMutex = Mutex()

    @Volatile private var loaded = false

    private val pendingLock = Any()
    private val prefetchQueue = ArrayDeque<Long>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    private val worker =
        Executors
            .newSingleThreadExecutor { r ->
                Thread(r, "bismo-waveform").apply {
                    priority = Thread.NORM_PRIORITY - 1
                    isDaemon = true
                }
            }.asCoroutineDispatcher()

    init {
        scope.launch(worker) {
            ensureLoaded()
            while (true) {
                val nextId =
                    synchronized(pendingLock) {
                        var found: Long? = null
                        while (prefetchQueue.isNotEmpty()) {
                            val candidate = prefetchQueue.removeFirst()
                            if (!cache.containsKey(candidate) && !failed.contains(candidate)) {
                                found = candidate
                                break
                            }
                        }
                        found
                    }
                if (nextId == null) {
                    wake.receive()
                    continue
                }
                decodeMutex.withLock {
                    if (!cache.containsKey(nextId) && !failed.contains(nextId)) {
                        val bars = runCatching { WaveformExtractor.extract(context, nextId, 0L) }.getOrNull()
                        if (bars != null) {
                            put(nextId, bars)
                        } else {
                            failed += nextId
                        }
                    }
                }
            }
        }
    }

    /** Devuelve la onda al instante si ya está en memoria (sin bloquear). */
    operator fun get(id: Long): FloatArray? = if (loaded) cache[id]?.let(::decodeBytes) else null

    /** Encola las próximas canciones de la cola para tener su onda lista antes de que empiecen. */
    fun prefetch(ids: List<Long>) {
        if (ids.isEmpty()) return
        synchronized(pendingLock) {
            prefetchQueue.clear()
            for (id in ids) {
                if (!cache.containsKey(id) && !failed.contains(id)) {
                    prefetchQueue.addLast(id)
                }
            }
        }
        wake.trySend(Unit)
    }

    /**
     * Obtiene la onda real de [id]: primero mira la caché en disco y, si no existe, la extrae del
     * archivo de audio. Si el usuario cambia rápido de canción, la corrutina se cancela antes de
     * abrir [MediaCodec].
     */
    suspend fun getOrExtract(
        id: Long,
        hintDurationMs: Long = 0L,
    ): FloatArray? {
        get(id)?.let { return it }
        return withContext(Dispatchers.IO) {
            ensureLoaded()
            cache[id]?.let { return@withContext decodeBytes(it) }
            if (id in failed) return@withContext null

            decodeMutex.withLock {
                cache[id]?.let { return@withLock decodeBytes(it) }
                if (id in failed) return@withLock null
                val bars =
                    withContext(worker) {
                        runCatching { WaveformExtractor.extract(context, id, hintDurationMs) }.getOrNull()
                    }
                if (bars != null) {
                    put(id, bars)
                    bars
                } else {
                    failed += id
                    null
                }
            }
        }
    }

    @Synchronized
    private fun ensureLoaded() {
        if (loaded) return
        runCatching {
            if (file.exists()) {
                file.forEachLine { line ->
                    val tab = line.indexOf('\t')
                    if (tab > 0) {
                        val id = line.substring(0, tab).toLongOrNull()
                        val hex = line.substring(tab + 1).trim()
                        if (id != null && hex.length == WAVEFORM_BARS * 2) {
                            parseHex(hex)?.let { cache[id] = it }
                        }
                    }
                }
            }
        }
        loaded = true
    }

    @Synchronized
    private fun put(
        id: Long,
        bars: FloatArray,
    ) {
        val bytes = encodeBytes(bars)
        cache[id] = bytes
        runCatching {
            val sb = StringBuilder(WAVEFORM_BARS * 2 + 24)
            sb.append(id).append('\t')
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                sb.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
            }
            sb.append('\n')
            file.appendText(sb.toString())
        }
    }

    private fun encodeBytes(bars: FloatArray): ByteArray =
        ByteArray(WAVEFORM_BARS) { i ->
            (bars.getOrElse(i) { MIN_BAR }.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
        }

    private fun decodeBytes(bytes: ByteArray): FloatArray =
        FloatArray(WAVEFORM_BARS) { i ->
            ((bytes[i].toInt() and 0xFF) / 255f).coerceIn(MIN_BAR, 1f)
        }

    private fun parseHex(hex: String): ByteArray? {
        val out = ByteArray(WAVEFORM_BARS)
        for (i in 0 until WAVEFORM_BARS) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    companion object {
        const val MIN_BAR = 0.09f
        private const val HEX = "0123456789abcdef"
    }
}

/**
 * Decodifica el audio de una canción para medir la energía real (RMS + pico) de cada tramo.
 *
 * - Canciones de hasta 3,5 min: recorrido continuo (submuestreando 1 de cada 4 cuadros PCM para
 *   ir muy rápido sin perder ningún golpe de batería, bajada ni silencio).
 * - Canciones largas (> 3,5 min): salta a [WAVEFORM_BARS] puntos repartidos por la canción y mide
 *   una ventana de 220 ms en cada uno, tardando ~120 ms aunque dure una hora.
 * - Archivos WAV (`audio/raw`): lee el PCM directo desde [MediaExtractor] sin abrir [MediaCodec].
 */
private object WaveformExtractor {
    private const val ENCODING_PCM_24BIT_PACKED = 21
    private const val ENCODING_PCM_32BIT = 22
    private const val FULL_SCAN_MAX_US = 210_000_000L
    private const val SAMPLE_WINDOW_US = 220_000L
    private const val MAX_PACKETS_PER_BAR = 16
    private const val DEQUEUE_US = 4_000L
    private const val TIMEOUT_MS = 8_000L

    private class PcmConfig(
        val channels: Int,
        val encoding: Int,
    )

    fun extract(
        context: Context,
        id: Long,
        hintDurationMs: Long,
    ): FloatArray? {
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    extractor.selectTrack(i)
                    trackFormat = f
                    break
                }
            }
            val audio = trackFormat ?: return null
            val mime = audio.getString(MediaFormat.KEY_MIME) ?: return null
            val formatDurUs = if (audio.containsKey(MediaFormat.KEY_DURATION)) audio.getLong(MediaFormat.KEY_DURATION) else 0L
            val durationUs = if (formatDurUs > 0L) formatDurUs else (hintDurationMs * 1_000L).coerceAtLeast(0L)
            if (durationUs <= 0L) return null

            val sumSq = DoubleArray(WAVEFORM_BARS)
            val peaks = FloatArray(WAVEFORM_BARS)
            val counts = LongArray(WAVEFORM_BARS)

            if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
                extractRaw(extractor, audio, durationUs, sumSq, peaks, counts)
            } else {
                // Sugerencia de PCM 16 bits: los códecs que la aceptan copian la mitad de memoria.
                runCatching { audio.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) }
                val decoder = MediaCodec.createDecoderByType(mime)
                codec = decoder
                decoder.configure(audio, null, null, 0)
                decoder.start()
                if (durationUs <= FULL_SCAN_MAX_US) {
                    decodeFull(extractor, decoder, durationUs, sumSq, peaks, counts)
                } else {
                    decodeSeekWindows(extractor, decoder, durationUs, sumSq, peaks, counts)
                }
            }
            return buildBars(sumSq, peaks, counts)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun extractRaw(
        extractor: MediaExtractor,
        format: MediaFormat,
        durationUs: Long,
        sumSq: DoubleArray,
        peaks: FloatArray,
        counts: LongArray,
    ) {
        val cfg = parsePcm(format) ?: return
        val buf = ByteBuffer.allocate(64 * 1024).order(ByteOrder.nativeOrder())
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
        if (durationUs <= FULL_SCAN_MAX_US) {
            while (SystemClock.elapsedRealtime() < deadline) {
                buf.clear()
                val size = extractor.readSampleData(buf, 0)
                if (size < 0) break
                val t = extractor.sampleTime.coerceAtLeast(0L)
                val bucket = ((t * WAVEFORM_BARS) / durationUs).toInt().coerceIn(0, WAVEFORM_BARS - 1)
                buf.position(0)
                buf.limit(size)
                accumulatePcm(buf, size, cfg, bucket, sumSq, peaks, counts)
                if (!extractor.advance()) break
            }
        } else {
            for (b in 0 until WAVEFORM_BARS) {
                if (SystemClock.elapsedRealtime() >= deadline) break
                val startUs = (durationUs * (b + 0.15) / WAVEFORM_BARS).toLong()
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                var packets = 0
                while (packets < MAX_PACKETS_PER_BAR && SystemClock.elapsedRealtime() < deadline) {
                    buf.clear()
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) break
                    val t = extractor.sampleTime
                    buf.position(0)
                    buf.limit(size)
                    accumulatePcm(buf, size, cfg, b, sumSq, peaks, counts)
                    packets++
                    if (!extractor.advance() || (t > startUs + SAMPLE_WINDOW_US && counts[b] > 0L)) break
                }
            }
        }
    }

    private fun decodeFull(
        extractor: MediaExtractor,
        codec: MediaCodec,
        durationUs: Long,
        sumSq: DoubleArray,
        peaks: FloatArray,
        counts: LongArray,
    ) {
        val info = MediaCodec.BufferInfo()
        var cfg: PcmConfig? = null
        var inputDone = false
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(DEQUEUE_US)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)
                    val size = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                    if (size < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        val timeUs = extractor.sampleTime.coerceAtLeast(0L)
                        codec.queueInputBuffer(inIdx, 0, size, timeUs, 0)
                        extractor.advance()
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, DEQUEUE_US)
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                cfg = parsePcm(codec.outputFormat) ?: return
            } else if (outIdx >= 0) {
                if (info.size > 0) {
                    if (cfg == null) cfg = parsePcm(codec.outputFormat)
                    val pcm = cfg
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (pcm != null && outBuf != null) {
                        val bucket = ((info.presentationTimeUs.coerceAtLeast(0L) * WAVEFORM_BARS) / durationUs).toInt().coerceIn(0, WAVEFORM_BARS - 1)
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        outBuf.order(ByteOrder.nativeOrder())
                        accumulatePcm(outBuf, info.size, pcm, bucket, sumSq, peaks, counts)
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
    }

    private fun decodeSeekWindows(
        extractor: MediaExtractor,
        codec: MediaCodec,
        durationUs: Long,
        sumSq: DoubleArray,
        peaks: FloatArray,
        counts: LongArray,
    ) {
        val info = MediaCodec.BufferInfo()
        var cfg: PcmConfig? = null
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS

        for (b in 0 until WAVEFORM_BARS) {
            if (SystemClock.elapsedRealtime() >= deadline) break
            val startUs = (durationUs * (b + 0.15) / WAVEFORM_BARS).toLong()
            val endUs = startUs + SAMPLE_WINDOW_US
            if (b > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()
            }
            var packetsIn = 0
            var inputStopped = false
            var emptyPolls = 0
            while (SystemClock.elapsedRealtime() < deadline) {
                if (!inputStopped) {
                    val inIdx = codec.dequeueInputBuffer(DEQUEUE_US)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val size = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        val t = extractor.sampleTime
                        if (size < 0) {
                            inputStopped = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, size, t.coerceAtLeast(0L), 0)
                            extractor.advance()
                            packetsIn++
                            if (packetsIn >= MAX_PACKETS_PER_BAR || (t >= endUs && packetsIn >= 3)) {
                                inputStopped = true
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, DEQUEUE_US)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    cfg = parsePcm(codec.outputFormat) ?: return
                } else if (outIdx >= 0) {
                    emptyPolls = 0
                    if (info.size > 0) {
                        if (cfg == null) cfg = parsePcm(codec.outputFormat)
                        val pcm = cfg
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (pcm != null && outBuf != null) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            outBuf.order(ByteOrder.nativeOrder())
                            accumulatePcm(outBuf, info.size, pcm, b, sumSq, peaks, counts)
                        }
                    }
                    val outTime = info.presentationTimeUs
                    codec.releaseOutputBuffer(outIdx, false)
                    if (outTime >= endUs && counts[b] > 0L) break
                    if (inputStopped && counts[b] > 0L) break
                } else if (inputStopped) {
                    emptyPolls++
                    if (emptyPolls >= 3) break
                }
            }
        }
    }

    private fun parsePcm(format: MediaFormat): PcmConfig? {
        val channels = (if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2).coerceAtLeast(1)
        val encoding =
            if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
        val supported =
            encoding == AudioFormat.ENCODING_PCM_16BIT ||
                encoding == AudioFormat.ENCODING_PCM_FLOAT ||
                encoding == ENCODING_PCM_24BIT_PACKED ||
                encoding == ENCODING_PCM_32BIT ||
                encoding == AudioFormat.ENCODING_PCM_8BIT
        return if (supported) PcmConfig(channels, encoding) else null
    }

    /** Mide 1 de cada 4 cuadros estéreo del bloque para máxima velocidad con precisión idéntica. */
    private fun accumulatePcm(
        buf: ByteBuffer,
        size: Int,
        cfg: PcmConfig,
        bucket: Int,
        sumSq: DoubleArray,
        peaks: FloatArray,
        counts: LongArray,
    ) {
        val ch = cfg.channels
        val base = buf.position()
        var sq = 0.0
        var pk = peaks[bucket]
        var n = 0L

        when (cfg.encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> {
                val bytesPerFrame = ch * 2
                val frames = size / bytesPerFrame
                val step = if (frames > 64) 4 else 1
                var f = 0
                while (f < frames) {
                    val pos = base + f * bytesPerFrame
                    var mono = 0f
                    for (c in 0 until ch) {
                        mono += buf.getShort(pos + c * 2) * (1f / 32768f)
                    }
                    mono /= ch
                    val a = abs(mono)
                    if (a > pk) pk = a
                    sq += mono * mono
                    n++
                    f += step
                }
            }
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val bytesPerFrame = ch * 4
                val frames = size / bytesPerFrame
                val step = if (frames > 64) 4 else 1
                var f = 0
                while (f < frames) {
                    val pos = base + f * bytesPerFrame
                    var mono = 0f
                    for (c in 0 until ch) {
                        val s = buf.getFloat(pos + c * 4)
                        if (!s.isNaN()) mono += s.coerceIn(-1.5f, 1.5f)
                    }
                    mono /= ch
                    val a = abs(mono)
                    if (a > pk) pk = a
                    sq += mono * mono
                    n++
                    f += step
                }
            }
            ENCODING_PCM_24BIT_PACKED -> {
                val bytesPerFrame = ch * 3
                val frames = size / bytesPerFrame
                val step = if (frames > 64) 4 else 1
                var f = 0
                while (f < frames) {
                    val pos = base + f * bytesPerFrame
                    var mono = 0f
                    for (c in 0 until ch) {
                        val p = pos + c * 3
                        val b0 = buf.get(p).toInt() and 0xFF
                        val b1 = buf.get(p + 1).toInt() and 0xFF
                        val b2 = buf.get(p + 2).toInt() // con signo
                        val sample = (b2 shl 16) or (b1 shl 8) or b0
                        mono += sample * (1f / 8_388_608f)
                    }
                    mono /= ch
                    val a = abs(mono)
                    if (a > pk) pk = a
                    sq += mono * mono
                    n++
                    f += step
                }
            }
            ENCODING_PCM_32BIT -> {
                val bytesPerFrame = ch * 4
                val frames = size / bytesPerFrame
                val step = if (frames > 64) 4 else 1
                var f = 0
                while (f < frames) {
                    val pos = base + f * bytesPerFrame
                    var mono = 0f
                    for (c in 0 until ch) {
                        mono += buf.getInt(pos + c * 4) * (1f / 2_147_483_648f)
                    }
                    mono /= ch
                    val a = abs(mono)
                    if (a > pk) pk = a
                    sq += mono * mono
                    n++
                    f += step
                }
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                val frames = size / ch
                val step = if (frames > 64) 4 else 1
                var f = 0
                while (f < frames) {
                    val pos = base + f * ch
                    var mono = 0f
                    for (c in 0 until ch) {
                        mono += ((buf.get(pos + c).toInt() and 0xFF) - 128) * (1f / 128f)
                    }
                    mono /= ch
                    val a = abs(mono)
                    if (a > pk) pk = a
                    sq += mono * mono
                    n++
                    f += step
                }
            }
        }

        if (n > 0L) {
            sumSq[bucket] += sq
            peaks[bucket] = pk
            counts[bucket] += n
        }
    }

    private fun buildBars(
        sumSq: DoubleArray,
        peaks: FloatArray,
        counts: LongArray,
    ): FloatArray? {
        if (counts.all { it == 0L }) return null

        val raw = FloatArray(WAVEFORM_BARS)
        for (i in 0 until WAVEFORM_BARS) {
            if (counts[i] > 0L) {
                val rms = sqrt(sumSq[i] / counts[i]).toFloat()
                raw[i] = 0.74f * rms + 0.26f * (peaks[i] * 0.55f)
            } else {
                raw[i] = -1f
            }
        }

        // Interpola huecos puntuales si algún salto de sincronización dejó una barra sin muestras.
        for (i in 0 until WAVEFORM_BARS) {
            if (raw[i] < 0f) {
                var left = i - 1
                while (left >= 0 && raw[left] < 0f) left--
                var right = i + 1
                while (right < WAVEFORM_BARS && raw[right] < 0f) right++
                raw[i] =
                    when {
                        left >= 0 && right < WAVEFORM_BARS -> {
                            val t = (i - left).toFloat() / (right - left)
                            raw[left] * (1f - t) + raw[right] * t
                        }
                        left >= 0 -> raw[left]
                        right < WAVEFORM_BARS -> raw[right]
                        else -> 0f
                    }
            }
        }

        var maxE = 0f
        for (v in raw) maxE = max(maxE, v)
        if (maxE <= 1e-5f) return FloatArray(WAVEFORM_BARS) { WaveformStore.MIN_BAR }

        // Percentiles sobre las barras con sonido para resaltar estrofas y estribillos incluso en temas muy comprimidos.
        val active = raw.filter { it > maxE * 0.04f }.sorted()
        if (active.isEmpty()) return FloatArray(WAVEFORM_BARS) { WaveformStore.MIN_BAR }
        val high = active[(active.size * 0.96f).toInt().coerceIn(0, active.lastIndex)].coerceAtLeast(1e-4f)
        val low = active[(active.size * 0.08f).toInt().coerceIn(0, active.lastIndex)]
        val floor = ((low / high) * 0.52f).coerceIn(0f, 0.42f)

        val scaled =
            FloatArray(WAVEFORM_BARS) { i ->
                val n = (raw[i] / high).coerceIn(0f, 1f)
                val stretched =
                    if (floor > 1e-4f && n <= floor) {
                        (n / floor) * 0.16f
                    } else {
                        0.16f + ((n - floor) / (1f - floor).coerceAtLeast(1e-4f)) * 0.84f
                    }
                stretched.coerceIn(WaveformStore.MIN_BAR, 1f)
            }

        // Suavizado ligero para que la silueta sea orgánica sin borrar silencios ni golpes.
        return FloatArray(WAVEFORM_BARS) { i ->
            val prev = scaled[(i - 1).coerceAtLeast(0)]
            val next = scaled[(i + 1).coerceAtMost(WAVEFORM_BARS - 1)]
            (prev * 0.14f + scaled[i] * 0.72f + next * 0.14f).coerceIn(WaveformStore.MIN_BAR, 1f)
        }
    }
}
