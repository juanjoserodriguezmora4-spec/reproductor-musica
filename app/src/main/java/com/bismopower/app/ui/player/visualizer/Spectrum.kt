package com.bismopower.app.ui.player.visualizer

import com.bismopower.app.audio.AudioAnalyzer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.log2
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Lo que necesita un estilo para dibujarse. Todos los valores van de 0 a 1 (la onda, de −1 a 1). */
interface VizFrame {
    /** Volumen por banda de frecuencia, de graves (0) a agudos. */
    val bands: FloatArray

    /** Marca que se queda un momento arriba cuando una banda baja. */
    val peaks: FloatArray

    /** Las mismas bandas pero mucho más suaves (cambian despacio): para los estilos tranquilos. */
    val slow: FloatArray

    /** Forma de la onda (osciloscopio). */
    val wave: FloatArray

    /** Espectros anteriores, el más nuevo en [historyAt] (0). Para la "Cordillera". */
    fun historyAt(age: Int): FloatArray

    val historySize: Int

    /** Fuerza de los graves (para que la carátula "lata"). */
    val energy: Float

    /**
     * Ángulo que avanza siempre (en radianes): más rápido cuando la música está fuerte y casi
     * quieto en pausa. Lo usan los estilos que giran (Eclipse, Aura, Línea).
     */
    val spin: Float

    /**
     * Forma del bajo para la Bola: [BASS_POINTS] valores de 20 Hz (arriba) a 130 Hz (abajo).
     * [bassAt] (0) es la de ahora y las siguientes son las de cuadros anteriores (las capas de
     * colores van atrasadas). Solo se calcula si el estilo lo pide ([Spectrum.wantBass]).
     */
    fun bassAt(age: Int): FloatArray

    /** Qué tan fuerte pega el bajo en este momento (0 a ~1): acelera las partículas y hace latir el disco del Eclipse/Prisma. */
    val beat: Float

    /**
     * Cuánto crece la bola (0 a 1). Como en los videos de Trap Nation: casi quieta en las partes
     * suaves y salta solo con los golpes fuertes del bajo (medido contra el más fuerte de la canción).
     */
    val pulse: Float

    /** Avance de las partículas 3D: crece más rápido cuanto más fuerte es el bajo. */
    val rush: Float

    /** Fase del bamboleo de las partículas (también se acelera con el bajo). */
    val wobble: Float

    /**
     * Notas que suenan ahora: [NOTE_FINE] casillas, 3 por semitono (Do = 0, Do + 1/3, Do − 1/3 en
     * la 35…), de 0 a 1. Solo se calcula si el estilo lo pide ([Spectrum.wantNotes]).
     */
    val notes: FloatArray

    /** Las 12 notas promediadas en unos 6 segundos: el "tono" de la canción. */
    val key: FloatArray

    /**
     * Historial del río de notas: [NOTE_HISTORY] columnas de [NOTE_FINE] valores, en anillo.
     * La columna más nueva es la anterior a [noteHead]; [noteSteps] cuenta cuántas se han escrito.
     */
    val noteHistory: FloatArray
    val noteHead: Int
    val noteSteps: Long
}

const val NOTE_FINE = 36
const val NOTE_HISTORY = 256

/** Valor de cada una de las 12 notas sumando sus 3 casillas finas (de 0 a 1). */
fun notes12(
    fine: FloatArray,
    out: FloatArray,
) {
    for (pc in 0 until 12) {
        out[pc] = min(1f, (fine[(pc * 3 + NOTE_FINE - 1) % NOTE_FINE] + fine[pc * 3] + fine[pc * 3 + 1]) / 1.6f)
    }
}

/**
 * Convierte el audio en lo que dibuja el visualizador, una vez por cuadro (60 veces por segundo):
 * toma 2048 muestras, les aplica la transformada de Fourier (FFT) para separar las frecuencias,
 * las agrupa en [BANDS] bandas repartidas como las oye el oído (más detalle en los graves) y las
 * suaviza para que suban rápido y bajen despacio.
 */
class Spectrum(
    private val analyzer: AudioAnalyzer,
) : VizFrame {
    override val bands = FloatArray(BANDS)
    override val peaks = FloatArray(BANDS)
    override val slow = FloatArray(BANDS)
    override val wave = FloatArray(WAVE)
    private val history = Array(HISTORY) { FloatArray(BANDS) }
    private var historyHead = 0
    private var sinceHistory = 0.0
    override val historySize = HISTORY
    override var energy = 0f
        private set
    override var spin = 0f
        private set

    // ---- Bajo para la Bola, el Eclipse y el Prisma (FFT grande, solo si el estilo lo usa)

    /** Lo pone el visualizador: true mientras el estilo elegido usa [bassAt], [beat] o [rush]. */
    var wantBass = false
    private val bassSamples by lazy { FloatArray(BASS_N) }
    private val bassRe by lazy { FloatArray(BASS_N) }
    private val bassIm by lazy { FloatArray(BASS_N) }
    private val bassAmp = FloatArray(BASS_POINTS)
    private val bassDb = FloatArray(BASS_POINTS)
    private val bassNow = FloatArray(BASS_POINTS)
    private val bassTmp = FloatArray(BASS_POINTS)
    private val bassHistory = Array(BASS_HISTORY) { FloatArray(BASS_POINTS) }
    private var bassHead = 0
    private var sinceBass = 0.0
    override var beat = 0f
        private set
    override var pulse = 0f
        private set

    /**
     * Nivel de referencia del bajo (dB): el golpe más fuerte reciente. Sube al instante y baja
     * despacio (0,25 dB por segundo). Así la bola se ve igual aunque la canción suene más fuerte o
     * más bajo (volumen parejo, ecualizador, canciones viejas grabadas bajito).
     */
    private var bassRef = -4f
    override var rush = 0f
        private set
    override var wobble = 0f
        private set

    // ---- Notas (estilos de cromestesia): de la misma FFT de 16384, de 50 a 2000 Hz

    /** Lo pone el visualizador: true mientras el estilo elegido usa las notas. */
    var wantNotes = false

    /** Afinación (La4 en Hz): 440, 442 o 432. */
    var noteA4 = 440f
    override val notes = FloatArray(NOTE_FINE)
    override val key = FloatArray(12)
    override val noteHistory = FloatArray(NOTE_HISTORY * NOTE_FINE)
    override var noteHead = 0
        private set
    override var noteSteps = 0L
        private set
    private val notesNow = FloatArray(NOTE_FINE)
    private val notesRaw = FloatArray(NOTE_FINE)
    private val keyTmp = FloatArray(12)
    private var noteRef = -30f

    /** Para cada bin de la FFT entre [noteLo] y [noteHi], su casilla fina (se rehace si cambia la frecuencia o la afinación). */
    private var noteBin = IntArray(0)
    private var noteLo = 0
    private var noteHi = -1
    private var noteRate = 0
    private var noteTableA4 = 0f

    override fun bassAt(age: Int): FloatArray = bassHistory[((bassHead - age.coerceIn(0, BASS_HISTORY - 1)) % BASS_HISTORY + BASS_HISTORY) % BASS_HISTORY]

    /** Qué tanto se mueve todo; cuando llega a casi 0 con la música en pausa, se puede dejar de dibujar. */
    var level = 0f
        private set

    private val samples = FloatArray(N)
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val raw = FloatArray(BANDS)
    private var playhead = -1.0
    private var lastNanos = 0L
    private var waveGain = 4f

    override fun historyAt(age: Int): FloatArray = history[((historyHead - age) % HISTORY + HISTORY) % HISTORY]

    fun update(
        nanos: Long,
        playing: Boolean,
    ) {
        val dt = if (lastNanos == 0L) 0.016 else ((nanos - lastNanos) / 1e9).coerceIn(0.0, 0.1)
        lastNanos = nanos
        val rate = analyzer.sampleRate
        val written = analyzer.written
        val active = playing && written > N

        if (active) {
            // El audio que suena AHORA se escribió hace LATENCY_MS: el cabezal avanza a ritmo real
            // y se corrige poco a poco hacia ese punto, así se mueve suave aunque el audio llegue a saltos.
            val target = written - AudioAnalyzer.LATENCY_MS * rate / 1000.0
            if (playhead < 0 || abs(target - playhead) > rate * 0.4) {
                playhead = target
            } else {
                playhead += dt * rate
                playhead += (target - playhead) * 0.08
            }
            analyzer.copy(playhead.toLong(), samples)
            analyze(rate)
        } else {
            playhead = -1.0
            raw.fill(0f)
        }

        if (wantBass || wantNotes) stepBass(dt, active, rate)

        // Suavizado: sube rápido, baja despacio. Las marcas de pico caen solas.
        val up = min(1.0, dt * 28).toFloat()
        val down = min(1.0, dt * 7).toFloat()
        var sum = 0f
        for (i in 0 until BANDS) {
            val v = raw[i]
            bands[i] = if (v > bands[i]) bands[i] + (v - bands[i]) * up else bands[i] + (v - bands[i]) * down
            peaks[i] = if (bands[i] > peaks[i]) bands[i] else max(0f, peaks[i] - (dt * 0.45).toFloat())
            sum += bands[i]
        }
        val calm = min(1.0, dt * 3.5).toFloat()
        for (i in 0 until BANDS) slow[i] += (bands[i] - slow[i]) * calm
        var bass = 0f
        for (i in 0 until 8) bass += bands[i]
        energy += (bass / 8f - energy) * min(1.0, dt * 12).toFloat()
        val speed = if (active) 0.6f + energy * 2.6f else 0.12f
        spin += dt.toFloat() * speed

        // Onda: las últimas 1024 muestras reducidas a WAVE puntos, con volumen automático.
        var peakAbs = 0f
        for (i in 0 until WAVE) {
            val target = if (active) samples[N - 1024 + i * (1024 / WAVE)] else 0f
            peakAbs = max(peakAbs, abs(target))
            wave[i] += (target * waveGain - wave[i]) * 0.5f
        }
        if (active && peakAbs > 0.01f) waveGain += ((0.85f / peakAbs).coerceIn(1f, 12f) - waveGain) * 0.05f
        for (i in 0 until WAVE) wave[i] = wave[i].coerceIn(-1f, 1f)

        // Historial para la "Cordillera": una copia cada 55 ms.
        sinceHistory += dt
        if (sinceHistory >= 0.055) {
            sinceHistory = 0.0
            historyHead = (historyHead + 1) % HISTORY
            bands.copyInto(history[historyHead])
        }

        level = sum / BANDS + peaks.average().toFloat()
    }

    /**
     * El bajo se mide a ritmo fijo (60 veces por segundo) aunque la pantalla vaya a 90 o 120 Hz,
     * así las capas de colores se atrasan siempre lo mismo y las partículas van a la misma velocidad.
     */
    private fun stepBass(
        dt: Double,
        active: Boolean,
        rate: Int,
    ) {
        sinceBass += dt
        if (sinceBass < BASS_STEP) return
        var steps = 0
        while (sinceBass >= BASS_STEP && steps < 3) {
            sinceBass -= BASS_STEP
            steps++
        }
        if (sinceBass > BASS_STEP) sinceBass = 0.0
        if (active) {
            analyzer.copy(playhead.toLong(), bassSamples)
            measureBass(rate)
            if (wantNotes) measureNotes(rate)
        } else {
            bassNow.fill(0f)
            notesNow.fill(0f)
        }
        repeat(steps) {
            if (wantNotes) stepNotes()
            // Suavizado en el tiempo (casi nada, como el analizador del navegador que usan los videos).
            for (j in 0 until BASS_POINTS) bassAmp[j] = 0.1f * bassAmp[j] + 0.9f * bassNow[j]
            shapeBass()
            rush += if (active) max(beat, 0.12f) else 0.02f
            wobble += 0.025f + 0.375f * beat
        }
    }

    /** FFT de 16384 muestras (ventana Blackman) y amplitud en [BASS_POINTS] puntos entre 20 y 130 Hz. */
    private fun measureBass(rate: Int) {
        val w = BLACKMAN
        for (i in 0 until BASS_N) {
            bassRe[i] = bassSamples[i] * w[i]
            bassIm[i] = 0f
        }
        fft(bassRe, bassIm)
        val binHz = rate.toFloat() / BASS_N
        val scale = 2f / BLACKMAN_SUM
        for (j in 0 until BASS_POINTS) {
            val hz = 20f + j * 110f / (BASS_POINTS - 1)
            val x = hz / binHz
            val k = x.toInt().coerceIn(0, BASS_N / 2 - 2)
            val f = x - k
            val a = sqrt(bassRe[k] * bassRe[k] + bassIm[k] * bassIm[k])
            val b = sqrt(bassRe[k + 1] * bassRe[k + 1] + bassIm[k + 1] * bassIm[k + 1])
            bassNow[j] = (a * (1 - f) + b * f) * scale
        }
    }

    /**
     * Croma: suma la amplitud (raíz) de cada bin de 50 a 2000 Hz en la casilla de su nota (3 por
     * semitono: así se ve también lo que queda entre notas, como en el Chroma de BlueLab). Con la
     * FFT de 16384 cada bin mide ~2,7 Hz y se separan los semitonos desde unos 50 Hz.
     */
    private fun measureNotes(rate: Int) {
        if (rate != noteRate || noteA4 != noteTableA4) {
            noteRate = rate
            noteTableA4 = noteA4
            val binHz = rate.toFloat() / BASS_N
            noteLo = (50f / binHz).toInt().coerceAtLeast(1)
            noteHi = (2000f / binHz).toInt().coerceAtMost(BASS_N / 2 - 1)
            noteBin =
                IntArray(noteHi - noteLo + 1) { i ->
                    val f = (noteLo + i) * binHz
                    val midi = 69f + 12f * log2(f / noteA4)
                    (((midi * 3f).roundToInt() % NOTE_FINE) + NOTE_FINE) % NOTE_FINE
                }
        }
        notesRaw.fill(0f)
        for (i in noteBin.indices) {
            val k = noteLo + i
            notesRaw[noteBin[i]] += sqrt(sqrt(bassRe[k] * bassRe[k] + bassIm[k] * bassIm[k]))
        }
        // Forma relativa a la nota más fuerte (sin "piso": solo brillan las que suenan) por el nivel
        // comparado con lo más fuerte reciente (en silencio queda oscuro, no "inflado").
        var mx = 1e-9f
        for (v in notesRaw) mx = max(mx, v)
        val db = 20f * log10(mx)
        noteRef = if (db > noteRef) db else max(-60f, noteRef - 0.25f / 60f)
        val level = ((db - (noteRef - 30f)) / 30f).coerceIn(0f, 1f)
        for (j in 0 until NOTE_FINE) {
            notesNow[j] = ((notesRaw[j] / mx - 0.32f) / 0.68f).coerceIn(0f, 1f).pow(1.6f) * level
        }
    }

    /** Un paso de 1/60 s: suavizado (sube rápido, baja despacio), tonalidad lenta e historial. */
    private fun stepNotes() {
        for (j in 0 until NOTE_FINE) {
            val x = notesNow[j]
            notes[j] += (x - notes[j]) * (if (x > notes[j]) 0.5f else 0.08f)
        }
        notes12(notes, keyTmp)
        for (pc in 0 until 12) key[pc] += (keyTmp[pc] - key[pc]) * (1f / 360f)
        System.arraycopy(notes, 0, noteHistory, noteHead * NOTE_FINE, NOTE_FINE)
        noteHead = (noteHead + 1) % NOTE_HISTORY
        noteSteps++
    }

    /**
     * Convierte la amplitud en la forma. La FORMA se mide contra el bajo más fuerte de este momento
     * (así nunca se vuelve un círculo aunque todo suene al tope) y el TAMAÑO depende de qué tan
     * fuerte es ese bajo. Luego se rellena el espacio entre las puntas y se suaviza un poco.
     */
    private fun shapeBass() {
        var top = -200f
        for (j in 0 until BASS_POINTS) {
            bassDb[j] = 20f * log10(bassAmp[j] + 1e-9f)
            top = max(top, bassDb[j])
        }
        bassRef = if (top > bassRef) top else max(-16f, bassRef - 0.25f / 60f)
        val loud = ((top - (bassRef - BASS_LO_DB)) / (BASS_LO_DB - BASS_HI_DB)).coerceIn(0f, 1f)
        // Crecimiento de la bola: solo los golpes que llegan cerca del más fuerte (12 dB abajo),
        // al cuadrado para que las partes suaves casi no la muevan. Sube rápido y baja un poco
        // más despacio, así la carátula no tiembla.
        val hit = ((top - (bassRef - 12f)) / 12f).coerceIn(0f, 1f).let { it * it }
        pulse += (hit - pulse) * (if (hit > pulse) 0.6f else 0.25f)
        for (j in 0 until BASS_POINTS) {
            bassTmp[j] = ((bassDb[j] - (top - BASS_RANGE_DB)) / BASS_RANGE_DB).coerceIn(0f, 1f).pow(BASS_SHAPE)
        }
        bassHead = (bassHead + 1) % BASS_HISTORY
        val out = bassHistory[bassHead]
        // Relleno: la misma forma muy suavizada (campana de ±9 puntos).
        for (j in 0 until BASS_POINTS) {
            var wide = 0f
            for (k in -9..9) wide += bassTmp[(j + k).coerceIn(0, BASS_POINTS - 1)] * GAUSS[k + 9]
            bassDb[j] = max(bassTmp[j], min(1f, wide * BASS_FILL)) * loud
        }
        var sum = 0f
        for (j in 0 until BASS_POINTS) {
            val a = bassDb[(j - 1).coerceAtLeast(0)]
            val c = bassDb[(j + 1).coerceAtMost(BASS_POINTS - 1)]
            out[j] = (a + bassDb[j] + c) / 3f
            sum += out[j]
        }
        val avg = sum / BASS_POINTS
        val t = 1.2f
        beat = ((-avg.pow(t) + t * avg) / (t - 1f)).coerceAtLeast(0f).pow(0.8f)
    }

    private fun analyze(rate: Int) {
        for (i in 0 until N) {
            re[i] = samples[i] * HANN[i]
            im[i] = 0f
        }
        fft(re, im)
        val nyquist = rate / 2f
        val top = min(MAX_HZ, nyquist * 0.95f)
        val binHz = rate.toFloat() / N
        for (b in 0 until BANDS) {
            val fLo = MIN_HZ * (top / MIN_HZ).pow(b / BANDS.toFloat())
            val fHi = MIN_HZ * (top / MIN_HZ).pow((b + 1) / BANDS.toFloat())
            val lo = (fLo / binHz).toInt().coerceIn(1, N / 2 - 1)
            val hi = (fHi / binHz).toInt().coerceIn(lo, N / 2 - 1)
            var m = 0f
            for (k in lo..hi) m = max(m, sqrt(re[k] * re[k] + im[k] * im[k]))
            // 4/N: una onda a todo volumen da 1 (la ventana Hann reduce a la mitad).
            val amp = m * 4f / N
            val tilt = b / BANDS.toFloat() * 9f // los agudos traen menos energía: se les da un empujón
            val db = 20f * log10(amp + 1e-9f) + tilt
            raw[b] = ((db + 56f) / 50f).coerceIn(0f, 1f).pow(1.25f)
        }
    }

    companion object {
        const val N = 2048
        const val BANDS = 64
        const val WAVE = 256
        const val HISTORY = 28
        const val MIN_HZ = 40f
        const val MAX_HZ = 16_000f

        private val HANN = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / (N - 1))).toFloat() }

        const val BASS_N = 16384
        const val BASS_POINTS = 48
        const val BASS_HISTORY = 8
        private const val BASS_STEP = 1.0 / 60.0
        // Afinado comparando cuadro por cuadro con el video de referencia (segunda ronda): en las
        // partes suaves la forma casi no sale del círculo y en los golpes salen las orejas y las
        // alas. Tamaño: de 18 dB a 4 dB por debajo de [bassRef]. Forma: rango de 12 dB al
        // cuadrado, con poco relleno entre las puntas (así abajo, a 130 Hz, queda delgada).
        private const val BASS_LO_DB = 18f
        private const val BASS_HI_DB = 4f
        private const val BASS_RANGE_DB = 12f
        private const val BASS_SHAPE = 2f
        private const val BASS_FILL = 0.5f

        private val BLACKMAN by lazy {
            FloatArray(BASS_N) {
                val x = 2 * PI * it / (BASS_N - 1)
                (0.42 - 0.5 * cos(x) + 0.08 * cos(2 * x)).toFloat()
            }
        }
        private val BLACKMAN_SUM by lazy { BLACKMAN.sum() }
        private val GAUSS =
            FloatArray(19) { exp(-((it - 9) * (it - 9)) / (2f * 16f)) }.let { g ->
                val s = g.sum()
                FloatArray(19) { g[it] / s }
            }

        /** FFT de base 2 en el mismo lugar (Cooley–Tukey). */
        fun fft(
            re: FloatArray,
            im: FloatArray,
        ) {
            val n = re.size
            // Reordenar por bits invertidos.
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) {
                    j = j xor bit
                    bit = bit shr 1
                }
                j = j xor bit
                if (i < j) {
                    var t = re[i]
                    re[i] = re[j]
                    re[j] = t
                    t = im[i]
                    im[i] = im[j]
                    im[j] = t
                }
            }
            var len = 2
            while (len <= n) {
                val ang = -2 * PI / len
                val wr = cos(ang).toFloat()
                val wi = sin(ang).toFloat()
                var i = 0
                while (i < n) {
                    var cr = 1f
                    var ci = 0f
                    for (k in 0 until len / 2) {
                        val a = i + k
                        val b = a + len / 2
                        val xr = re[b] * cr - im[b] * ci
                        val xi = re[b] * ci + im[b] * cr
                        re[b] = re[a] - xr
                        im[b] = im[a] - xi
                        re[a] += xr
                        im[a] += xi
                        val ncr = cr * wr - ci * wi
                        ci = cr * wi + ci * wr
                        cr = ncr
                    }
                    i += len
                }
                len = len shl 1
            }
        }
    }
}

/** Datos fijos con forma de música, para las miniaturas de la hoja de estilos. */
object PreviewFrame : VizFrame {
    override val bands = FloatArray(Spectrum.BANDS) { i -> (0.85f * (1f - i / 80f) * (0.55f + 0.45f * abs(sin(i * 0.55f + 0.7f)))).coerceIn(0.05f, 1f) }
    override val peaks = FloatArray(Spectrum.BANDS) { i -> (bands[i] + 0.06f).coerceAtMost(1f) }
    override val slow = bands
    override val wave = FloatArray(Spectrum.WAVE) { i -> (sin(i * 0.21f) * 0.55f + sin(i * 0.067f) * 0.3f) }
    private val layers = Array(Spectrum.HISTORY) { a -> FloatArray(Spectrum.BANDS) { i -> (bands[i] * (0.6f + 0.4f * abs(sin(i * 0.9f + a * 0.7f)))) } }

    override fun historyAt(age: Int): FloatArray = layers[age.coerceIn(0, layers.lastIndex)]

    override val historySize = Spectrum.HISTORY
    override val energy = 0.6f
    override val spin = 1.3f

    // Una forma de bajo con "orejas" arriba y alas a los lados, como un golpe fuerte.
    private val bass =
        Array(Spectrum.BASS_HISTORY) { a ->
            FloatArray(Spectrum.BASS_POINTS) { j ->
                val t = j / (Spectrum.BASS_POINTS - 1f)
                val ears = 0.9f * exp(-((t - 0.08f) * (t - 0.08f)) / 0.006f)
                val wings = 0.62f * exp(-((t - 0.45f) * (t - 0.45f)) / 0.02f)
                (0.32f + ears + wings - t * 0.18f).coerceIn(0f, 1f) * (1f - a * 0.04f)
            }
        }

    override fun bassAt(age: Int): FloatArray = bass[age.coerceIn(0, bass.lastIndex)]

    override val beat = 0.7f
    override val pulse = 0.4f

    // Notas de muestra: un acorde de Do mayor (Do, Mi, Sol) con La de melodía; el río muestra
    // acordes que cambian (Do – La menor – Fa – Sol).
    private val sampleChords = listOf(intArrayOf(0, 4, 7), intArrayOf(9, 0, 4), intArrayOf(5, 9, 0), intArrayOf(7, 11, 2))
    override val notes =
        FloatArray(NOTE_FINE).also { n ->
            n[0] = 0.95f
            n[12] = 0.7f
            n[21] = 0.8f
            n[27] = 0.55f
            n[1] = 0.25f
            n[13] = 0.2f
        }
    override val key = FloatArray(12).also { k -> intArrayOf(0, 2, 4, 5, 7, 9, 11).forEach { k[it] = if (it == 0 || it == 7) 0.6f else 0.3f } }
    override val noteHistory =
        FloatArray(NOTE_HISTORY * NOTE_FINE).also { h ->
            for (col in 0 until NOTE_HISTORY) {
                val chord = sampleChords[(col / 64) % sampleChords.size]
                chord.forEachIndexed { i, pc -> h[col * NOTE_FINE + pc * 3] = 0.85f - i * 0.18f }
                val melody = intArrayOf(4, 7, 9, 7, 4, 2, 0, 2)[(col / 16) % 8]
                h[col * NOTE_FINE + melody * 3] = 1f
            }
        }
    override val noteHead = 0
    override val noteSteps = NOTE_HISTORY.toLong()
    override val rush = 60f
    override val wobble = 4f
}
