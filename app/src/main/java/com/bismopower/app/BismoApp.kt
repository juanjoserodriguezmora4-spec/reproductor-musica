package com.bismopower.app

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.bismopower.app.audio.AudioEffects
import com.bismopower.app.audio.OutputMonitor
import com.bismopower.app.ui.library.LibraryTarget
import kotlinx.coroutines.flow.MutableStateFlow
import com.bismopower.app.data.EqRepository
import com.bismopower.app.data.SettingsRepository
import com.bismopower.app.data.db.BismoDatabase
import com.bismopower.app.library.LibraryRepository
import com.bismopower.app.library.LoudnessScanner
import com.bismopower.app.library.LoudnessStore
import com.bismopower.app.library.LyricsRepository
import com.bismopower.app.library.PlaylistRepository
import com.bismopower.app.library.TrackArtFetcher
import com.bismopower.app.library.WaveformStore
import com.bismopower.app.library.CustomCovers
import com.bismopower.app.player.PlayerConnection
import com.bismopower.app.player.QueueStore
import com.bismopower.app.player.SleepTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BismoApp :
    Application(),
    ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    /** Cargador de imágenes de toda la app: sabe leer la carátula de cada canción (bismoart://). */
    override fun newImageLoader(): ImageLoader =
        ImageLoader
            .Builder(this)
            .components { add(TrackArtFetcher.Factory()) }
            .crossfade(180)
            .build()
}

/** Contenedor sencillo de dependencias (en lugar de Hilt, igual que en Bruma). */
@OptIn(UnstableApi::class)
class AppContainer(
    app: Application,
) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // Las carátulas propias se conocen antes de pedir cualquier imagen.
        CustomCovers.init(app)
    }
    val db = BismoDatabase.build(app)
    val settings = SettingsRepository(app)
    val library = LibraryRepository(app, db, settings)
    val queueStore = QueueStore(app, db.tracks())
    val player = PlayerConnection(app, queueStore)

    /** Listas de reproducción, favoritas y lo más escuchado. */
    val playlists = PlaylistRepository(db)

    /** Letras de las canciones (.lrc o incluidas en el archivo). */
    val lyrics = LyricsRepository(app, settings, db.tracks())

    /** Temporizador para dormir. */
    val sleepTimer = SleepTimer(appScope, player)

    /** Algo de la Biblioteca que hay que abrir (álbum, artista o carpeta), pedido desde el reproductor. */
    val libraryTarget = MutableStateFlow<LibraryTarget?>(null)

    /** Si hay un DAC USB conectado y por dónde suena la música (lo que dice Android del AudioTrack). */
    val outputs = OutputMonitor(app, appScope)

    /** Cadena de efectos de audio que usa ExoPlayer (el ecualizador vive aquí). */
    val audioEffects = AudioEffects()

    /** Ajustes del ecualizador: los guarda y se los pasa al motor de audio. */
    val equalizer = EqRepository(app, appScope, outputs.route) { audioEffects.update(it) }

    /** Lo fuerte que suena cada canción (para "Volumen parejo") y quien lo mide en segundo plano. */
    val loudness = LoudnessStore(app)
    val loudnessScanner = LoudnessScanner(app, loudness, appScope)

    /** Formas de onda reales de cada canción (caché en disco + extracción bajo demanda). */
    val waveforms = WaveformStore(app, appScope)

    init {
        audioEffects.loudnessOf = { id -> loudness[id] }
        // Bits de cada archivo (para no llamar "bit perfect" a un FLAC de 24 bits recortado a 16).
        appScope.launch {
            library.tracks.collect { list ->
                val bits = HashMap<Long, Int>(list.size * 2)
                for (t in list) if (t.bits > 0) bits[t.id] = t.bits
                audioEffects.sourceBitsOf = { id -> bits[id] ?: 0 }
            }
        }
        // "Volumen máximo con DAC": solo cuando la música sale por un DAC USB, con el tope de ese DAC.
        // El porcentaje va en escala de volumen (como la barra de Android): 50 % ≈ −12 dB, 70 % ≈ −6 dB.
        appScope.launch {
            combine(outputs.usbRoute, equalizer.dacCaps) { dac, caps -> dac?.let { caps[it] } ?: 100 }
                .distinctUntilChanged()
                .collect { pct -> audioEffects.volumeCap = dacCapGain(pct) }
        }
        // Aviso al conectar o quitar un DAC USB (con el perfil de ecualizador que se le asoció).
        appScope.launch {
            outputs.dac
                .map { it?.name }
                .distinctUntilChanged()
                .drop(1)
                .collect { name ->
                    // Un momento para que el ecualizador cambie de perfil si tiene uno para este DAC.
                    delay(400)
                    val text =
                        if (name == null) {
                            "DAC desconectado"
                        } else {
                            val profile = equalizer.routes.value[name]?.takeIf { equalizer.autoByOutput.value }
                            "DAC conectado: $name" + (profile?.let { " · Perfil: $it" } ?: "")
                        }
                    withContext(Dispatchers.Main) { Toast.makeText(app, text, Toast.LENGTH_SHORT).show() }
                }
        }
        appScope.launch {
            equalizer.state
                .map { it.normalize }
                .distinctUntilChanged()
                .collect { loudnessScanner.setEnabled(it) }
        }
        appScope.launch {
            library.tracks
                .map { list -> list.map { it.id } }
                .distinctUntilChanged()
                .collect { loudnessScanner.setLibrary(it) }
        }
    }
}

val Context.container: AppContainer
    get() = (applicationContext as BismoApp).container

/** El porcentaje del "Volumen máximo con DAC" como ganancia: escala de volumen, 100 % = sin cambio. */
fun dacCapGain(percent: Int): Float {
    val x = percent.coerceIn(1, 100) / 100f
    return x * x
}
