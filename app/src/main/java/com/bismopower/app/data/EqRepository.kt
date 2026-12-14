package com.bismopower.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.bismopower.app.audio.AutoEq
import com.bismopower.app.audio.CUSTOM_PRESET
import com.bismopower.app.audio.DEFAULT_Q
import com.bismopower.app.audio.EQ_PRESETS
import com.bismopower.app.audio.EqBand
import com.bismopower.app.audio.EqProfile
import com.bismopower.app.audio.EqSettings
import com.bismopower.app.audio.FilterType
import com.bismopower.app.audio.MAX_FREQ
import com.bismopower.app.audio.MAX_PARAM_BANDS
import com.bismopower.app.audio.MAX_PROFILES
import com.bismopower.app.audio.MIN_FREQ
import com.bismopower.app.audio.MODE_GRAPHIC
import com.bismopower.app.audio.MODE_PARAM
import com.bismopower.app.audio.PROFILE_FLAT
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.ln
import kotlin.math.pow

/** Archivo aparte para el ecualizador, así sus cambios no despiertan al resto de ajustes. */
private val Context.eqStore: DataStore<Preferences> by preferencesDataStore(name = "equalizer")

/**
 * Guarda los ajustes del ecualizador y se los pasa al motor de audio con [apply].
 *
 * La curva (modo, bandas, preamp, graves y agudos) vive en el perfil activo ([EqProfile]): todo
 * cambio de la curva se guarda en ese perfil. Con "Cambiar solo según la salida" se recuerda qué
 * perfil se usó en cada salida de audio ([route]: con cable, Bluetooth con su nombre, DAC USB o
 * altavoz) y se pone solo al cambiar de salida.
 *
 * La pantalla cambia el estado al instante y el guardado en disco espera a que dejes de mover el
 * dedo unos 400 ms.
 */
class EqRepository(
    private val context: Context,
    scope: CoroutineScope,
    route: StateFlow<String>,
    private val apply: (EqSettings) -> Unit,
) {
    private val key = stringPreferencesKey("eq")
    private val profilesKey = stringPreferencesKey("profiles")
    private val routesKey = stringPreferencesKey("routes")
    private val autoOutKey = stringPreferencesKey("auto_output")
    private val capsKey = stringPreferencesKey("dac_caps")

    private val _state = MutableStateFlow(EqSettings())
    val state: StateFlow<EqSettings> = _state.asStateFlow()

    private val _profiles = MutableStateFlow(EqProfile.defaults())
    val profiles: StateFlow<List<EqProfile>> = _profiles.asStateFlow()

    /** Salida de audio → nombre del perfil que se usó ahí. */
    private val _routes = MutableStateFlow<Map<String, String>>(emptyMap())
    val routes: StateFlow<Map<String, String>> = _routes.asStateFlow()

    /** "Volumen máximo con DAC": nombre del DAC → porcentaje (50–100). Sin entrada = 100 %. */
    private val _dacCaps = MutableStateFlow<Map<String, Int>>(emptyMap())
    val dacCaps: StateFlow<Map<String, Int>> = _dacCaps.asStateFlow()

    private val _autoByOutput = MutableStateFlow(false)
    val autoByOutput: StateFlow<Boolean> = _autoByOutput.asStateFlow()

    /** La salida por donde suena ahora (texto de [com.bismopower.app.audio.OutputMonitor.route]). */
    val currentRoute: StateFlow<String> = route

    init {
        scope.launch {
            val prefs = context.eqStore.data.first()
            val saved = prefs[key]?.let { EqSettings.decode(it) }
            val stored = prefs[profilesKey]?.lines()?.mapNotNull { EqProfile.decode(it) }?.takeIf { it.isNotEmpty() }
            _routes.value =
                prefs[routesKey]
                    ?.lines()
                    ?.mapNotNull { l -> l.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { it[0] to it[1] } }
                    ?.toMap() ?: emptyMap()
            _autoByOutput.value = prefs[autoOutKey] == "1"
            _dacCaps.value =
                prefs[capsKey]
                    ?.lines()
                    ?.mapNotNull { l ->
                        l.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { p ->
                            p[1].toIntOrNull()?.let { p[0] to it.coerceIn(MIN_DAC_CAP, 100) }
                        }
                    }?.toMap() ?: emptyMap()

            var s = saved ?: EqSettings()
            if (stored == null) {
                // Primera vez con perfiles: los de fábrica y, si ya tenías una curva propia, "Mi ajuste".
                val list = EqProfile.defaults().toMutableList()
                val mine = EqProfile.of(s, "Mi ajuste")
                val flat = EqProfile.of(EqSettings(), "Mi ajuste")
                if (saved != null && mine != flat) {
                    list += mine
                    s = s.copy(profile = mine.name)
                } else {
                    s = list.first().applyTo(s)
                }
                _profiles.value = list
            } else {
                // Si el perfil activo no está en la lista (no debería pasar), se guarda la curva con su nombre.
                _profiles.value = if (stored.any { it.name == s.profile }) stored else stored + EqProfile.of(s)
            }
            _state.value = s
            apply(s)

            launch {
                route.collect { r ->
                    if (!_autoByOutput.value || r.isBlank()) return@collect
                    val name = _routes.value[r] ?: return@collect
                    if (name != _state.value.profile && _profiles.value.any { it.name == name }) select(name, remember = false)
                }
            }
            combine(_state, _profiles, _routes, _autoByOutput, _dacCaps) { st, pr, ro, au, caps -> Snapshot(st, pr, ro, au, caps) }
                .collectLatest { snap ->
                    delay(400)
                    context.eqStore.edit {
                        it[key] = snap.state.encode()
                        it[profilesKey] = snap.profiles.joinToString("\n") { p -> p.encode() }
                        it[routesKey] = snap.routes.entries.joinToString("\n") { (r, n) -> "${r.replace('\t', ' ')}\t$n" }
                        it[autoOutKey] = if (snap.auto) "1" else "0"
                        it[capsKey] = snap.caps.entries.joinToString("\n") { (d, pct) -> "${d.replace('\t', ' ')}\t$pct" }
                    }
                }
        }
    }

    private data class Snapshot(
        val state: EqSettings,
        val profiles: List<EqProfile>,
        val routes: Map<String, String>,
        val auto: Boolean,
        val caps: Map<String, Int>,
    )

    /** Cambia el estado, lo aplica y copia la curva al perfil activo. */
    private fun set(s: EqSettings) {
        _state.value = s
        apply(s)
        val old = _profiles.value.firstOrNull { it.name == s.profile }
        // El aviso de "perfil vacío" se va en cuanto el perfil tiene bandas.
        val note = old?.note?.takeIf { s.parametric && s.params.isEmpty() }
        val updated = EqProfile.of(s, note = note)
        if (old != updated) {
            _profiles.value =
                if (old == null) _profiles.value + updated else _profiles.value.map { if (it.name == s.profile) updated else it }
        }
    }

    fun setEnabled(on: Boolean) = set(_state.value.copy(enabled = on))

    fun setAutoPreamp(on: Boolean) = set(_state.value.copy(autoPreamp = on))

    fun setHiRes(on: Boolean) = set(_state.value.copy(hiRes = on))

    /** Bit perfect (Android 14+ con DAC USB que lo ofrezca). No toca los demás ajustes: al apagarlo vuelven solos. */
    fun setBitPerfect(on: Boolean) = set(_state.value.copy(bitPerfect = on))

    /** Volumen máximo para el DAC [dac] (por su nombre), de [MIN_DAC_CAP] a 100 %. */
    fun setDacCap(
        dac: String,
        percent: Int,
    ) {
        val p = percent.coerceIn(MIN_DAC_CAP, 100)
        _dacCaps.value = if (p >= 100) _dacCaps.value - dac else _dacCaps.value + (dac to p)
    }

    fun setNormalize(on: Boolean) = set(_state.value.copy(normalize = on))

    fun setSpatial(mode: String) = set(_state.value.copy(spatial = mode))

    fun setSpatialAmount(amount: Float) = set(_state.value.copy(spatialAmount = amount.coerceIn(0f, 1f)))

    /** Preamp manual de −12 a 0 dB (con el automático encendido no se usa). */
    fun setPreamp(db: Float) = set(_state.value.copy(preampDb = db.coerceIn(com.bismopower.app.audio.MIN_PREAMP_DB, 0f)))

    fun setBass(db: Float) = set(_state.value.copy(bassDb = db))

    fun setTreble(db: Float) = set(_state.value.copy(trebleDb = db))

    /** Botón A/B: true = "A" (sin la curva, mismo preamp). */
    fun setCompare(off: Boolean) = set(_state.value.copy(compareOff = off))

    /** Gráfico (10 bandas fijas) o paramétrico (bandas libres). Cada modo guarda sus bandas. */
    fun setMode(mode: String) = set(_state.value.copy(mode = if (mode == MODE_PARAM) MODE_PARAM else MODE_GRAPHIC))

    /** Cambia una banda del modo gráfico; cualquier cambio a mano lo convierte en "Personalizado". */
    fun setBand(
        index: Int,
        transform: (EqBand) -> EqBand,
    ) {
        val s = _state.value
        if (index !in s.bands.indices) return
        val bands = s.bands.toMutableList()
        bands[index] = transform(bands[index])
        set(s.copy(bands = bands, preset = CUSTOM_PRESET))
    }

    /** Cambia una banda del modo paramétrico. */
    fun setParam(
        index: Int,
        transform: (EqBand) -> EqBand,
    ) {
        val s = _state.value
        if (index !in s.params.indices) return
        val list = s.params.toMutableList()
        list[index] = transform(list[index])
        set(s.copy(params = list))
    }

    /**
     * Añade una banda (campana, 0 dB) en el hueco más grande de la curva, para que no caiga
     * encima de otra. Devuelve su posición, o −1 si ya hay [MAX_PARAM_BANDS].
     */
    fun addParam(): Int {
        val s = _state.value
        if (s.params.size >= MAX_PARAM_BANDS) return -1
        val logs = (listOf(ln(MIN_FREQ.toDouble()), ln(MAX_FREQ.toDouble())) + s.params.map { ln(it.freq.toDouble()) }).sorted()
        var best = 0
        for (i in 0 until logs.size - 1) if (logs[i + 1] - logs[i] > logs[best + 1] - logs[best]) best = i
        val f = kotlin.math.E.pow((logs[best] + logs[best + 1]) / 2).toFloat()
        val freq = if (f >= 1000f) (f / 100f).toInt() * 100f else f.toInt().toFloat()
        val list = s.params + EqBand(freq.coerceIn(MIN_FREQ, MAX_FREQ), 0f, DEFAULT_Q, FilterType.PEAK)
        set(s.copy(params = list))
        return list.lastIndex
    }

    fun removeParam(index: Int) {
        val s = _state.value
        if (index !in s.params.indices) return
        set(s.copy(params = s.params.filterIndexed { i, _ -> i != index }))
    }

    /** Aplica un ajuste de fábrica del modo gráfico: vuelve las bandas a sus frecuencias normales con esas ganancias. */
    fun applyPreset(name: String) {
        val gains = EQ_PRESETS.firstOrNull { it.first == name }?.second ?: return
        set(_state.value.copy(bands = EqSettings.defaultBands(gains), preset = name, mode = MODE_GRAPHIC))
    }

    /** Deja plana la curva del perfil activo (bandas, preamp, graves y agudos), sin cambiar de modo. */
    fun reset() =
        _state.value.let { s ->
            set(
                s.copy(
                    bands = EqSettings.defaultBands(),
                    preset = PROFILE_FLAT,
                    params = emptyList(),
                    preampDb = 0f,
                    autoPreamp = true,
                    bassDb = 0f,
                    trebleDb = 0f,
                ),
            )
        }

    // ---------------------------------------------------------------- perfiles

    /**
     * Usa el perfil [name]. Con "Cambiar solo según la salida" encendido y [remember], queda
     * como el perfil de la salida actual.
     */
    fun select(
        name: String,
        remember: Boolean = true,
    ) {
        val p = _profiles.value.firstOrNull { it.name == name } ?: return
        set(p.applyTo(_state.value))
        if (remember && _autoByOutput.value) rememberForRoute(name)
    }

    private fun rememberForRoute(name: String) {
        val r = currentRoute.value
        if (r.isNotBlank()) _routes.value = _routes.value + (r to name)
    }

    fun setAutoByOutput(on: Boolean) {
        _autoByOutput.value = on
        if (on) rememberForRoute(_state.value.profile)
    }

    /** Un nombre que no esté usado: "Nombre", "Nombre 2", "Nombre 3"… */
    fun freeName(base: String): String {
        val clean = EqProfile.clean(base).ifBlank { "Perfil" }
        val used = _profiles.value.map { it.name.lowercase() }.toSet()
        if (clean.lowercase() !in used) return clean
        var i = 2
        while ("$clean $i".lowercase() in used) i++
        return "$clean $i"
    }

    fun exists(name: String) = _profiles.value.any { it.name.equals(EqProfile.clean(name), ignoreCase = true) }

    /** Perfil nuevo, plano y paramétrico, y lo deja activo. false si se llegó al máximo. */
    fun create(name: String): Boolean {
        if (_profiles.value.size >= MAX_PROFILES) return false
        val p = EqProfile(freeName(name), mode = MODE_PARAM)
        _profiles.value = _profiles.value + p
        select(p.name)
        return true
    }

    /** Copia de [name] con otro nombre, y la deja activa. */
    fun duplicate(name: String): Boolean {
        if (_profiles.value.size >= MAX_PROFILES) return false
        val p = _profiles.value.firstOrNull { it.name == name } ?: return false
        val copy = p.copy(name = freeName("${p.name} (copia)"), note = null)
        _profiles.value = _profiles.value + copy
        select(copy.name)
        return true
    }

    fun rename(
        old: String,
        new: String,
    ): Boolean {
        val name = EqProfile.clean(new)
        if (name.isBlank()) return false
        if (!name.equals(old, ignoreCase = true) && exists(name)) return false
        _profiles.value = _profiles.value.map { if (it.name == old) it.copy(name = name) else it }
        _routes.value = _routes.value.mapValues { (_, v) -> if (v == old) name else v }
        if (_state.value.profile == old) _state.value = _state.value.copy(profile = name)
        return true
    }

    /** Borra un perfil (siempre queda al menos uno). Si era el activo, pasa al primero. */
    fun delete(name: String) {
        if (_profiles.value.size <= 1) return
        _profiles.value = _profiles.value.filter { it.name != name }
        _routes.value = _routes.value.filterValues { it != name }
        if (_state.value.profile == name) select(_profiles.value.first().name, remember = false)
    }

    /**
     * Guarda lo importado de AutoEQ en el perfil [name] (si existe, lo reemplaza) y lo deja
     * activo. false si el texto no traía filtros o se llegó al máximo de perfiles.
     */
    fun importAutoEq(
        name: String,
        parsed: AutoEq.Parsed,
    ): Boolean {
        if (!parsed.ok) return false
        val p = AutoEq.toProfile(name.ifBlank { "AutoEQ" }, parsed)
        val existing = _profiles.value.firstOrNull { it.name.equals(p.name, ignoreCase = true) }
        val named = if (existing != null) p.copy(name = existing.name) else p
        if (existing == null && _profiles.value.size >= MAX_PROFILES) return false
        _profiles.value = if (existing != null) _profiles.value.map { if (it.name == existing.name) named else it } else _profiles.value + named
        select(named.name)
        return true
    }

    /** El perfil [name] en el formato de AutoEQ ("ParametricEQ.txt"). */
    fun exportAutoEq(name: String): String? {
        val p = _profiles.value.firstOrNull { it.name == name } ?: return null
        return AutoEq.export(p.applyTo(_state.value.copy(compareOff = false)))
    }
}

/** El "Volumen máximo con DAC" va de este porcentaje a 100 %. */
const val MIN_DAC_CAP = 50
