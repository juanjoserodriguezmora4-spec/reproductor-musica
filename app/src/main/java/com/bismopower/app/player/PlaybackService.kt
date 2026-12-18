package com.bismopower.app.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.bismopower.app.R
import com.bismopower.app.audio.BismoRenderersFactory
import com.bismopower.app.container
import com.bismopower.app.library.TrackArtBitmapLoader
import com.bismopower.app.ui.MainActivity
import com.bismopower.app.widget.WidgetSync
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

const val EXTRA_ROUTE = "route"

/** Mantiene la música sonando con la pantalla apagada; Media3 pone los controles en la notificación y la pantalla de bloqueo. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var artLoader: TrackArtBitmapLoader? = null
    private var counter: PlayCounter? = null
    private var crossfader: Crossfader? = null
    private var widget: WidgetSync? = null
    private var queueSaver: QueueSaver? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Volatile private var crossfadeMs = 0L
    @Volatile private var waveActive = false

    override fun onCreate() {
        super.onCreate()
        val player =
            ExoPlayer
                .Builder(this, BismoRenderersFactory(this, container.audioEffects))
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    true,
                ).setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build()
        // Offload apagado a propósito: con offload el audio va directo al chip del teléfono y se
        // salta la cadena de efectos (ecualizador, volumen parejo, 3D, limitador).
        player.trackSelectionParameters =
            player.trackSelectionParameters
                .buildUpon()
                .setAudioOffloadPreferences(
                    TrackSelectionParameters.AudioOffloadPreferences
                        .Builder()
                        .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                        .build(),
                ).build()

        val intent =
            Intent(this, MainActivity::class.java)
                .putExtra(EXTRA_ROUTE, "player")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending =
            PendingIntent.getActivity(
                this,
                10,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider
                .Builder(this)
                .build()
                .apply { setSmallIcon(R.drawable.ic_stat_bismo) },
        )

        // Cuenta las reproducciones para "Más escuchadas" y "Escuchadas hace poco".
        val app = container
        player.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onAudioDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    app.audioEffects.decoderName.value = decoderName
                }

                override fun onAudioInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?,
                ) {
                    if (format.sampleMimeType == MimeTypes.AUDIO_RAW) {
                        app.audioEffects.decoderName.value = "PCM directo (WAV)"
                    }
                }
            },
        )
        counter = PlayCounter(player) { id -> app.appScope.launch { app.playlists.recordPlay(id) } }.also { it.attach() }

        // Fundido entre canciones y prelectura de ondas reales (solo si la barra de onda está activa).
        serviceScope.launch {
            app.settings.flow.collect { s ->
                crossfadeMs = s.crossfadeSec * 1000L
                waveActive =
                    when (s.seekBarStyle) {
                        "WAVE" -> true
                        "LINE" -> false
                        else -> s.playerStyle != "PORTADA"
                    }
            }
        }

        // Volumen parejo: el motor necesita saber qué canción suena, y las que vienen se miden antes.
        var lyricsFor: Long? = null
        val announce = {
            val current = player.currentMediaItem?.mediaId?.toLongOrNull()
            app.audioEffects.currentTrackId = current
            // Letras de internet: si la que suena no tiene letra, se busca en LRCLIB (una vez).
            if (current != null && current != lyricsFor) {
                lyricsFor = current
                app.appScope.launch { app.lyrics.autoFetch(current) }
            }
            val upcoming = ArrayList<Long>()
            var index = player.currentMediaItemIndex
            repeat(4) {
                if (index != C.INDEX_UNSET && index < player.mediaItemCount) {
                    player.getMediaItemAt(index).mediaId.toLongOrNull()?.let { upcoming += it }
                    index = player.currentTimeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                }
            }
            app.loudnessScanner.prioritize(upcoming)
            if (waveActive) app.waveforms.prefetch(upcoming)
        }
        player.addListener(
            object : Player.Listener {
                override fun onMediaItemTransition(
                    mediaItem: MediaItem?,
                    reason: Int,
                ) = announce()

                override fun onTimelineChanged(
                    timeline: Timeline,
                    reason: Int,
                ) = announce()

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = announce()
            },
        )

        // "Alta precisión" elige el camino del audio (BismoAudioSink) cuando la salida arranca de
        // cero. Al cambiarla se reinicia la salida: misma canción y mismo punto (se guarda antes de
        // parar y se vuelve a él), y si estaba sonando sigue sonando.
        serviceScope.launch {
            // El camino de salida se elige al configurar: si cambia "Alta precisión", el bit perfect
            // o (con bit perfect) se conecta o quita el DAC, se vuelve a armar en el mismo punto.
            combine(app.equalizer.state, app.outputs.dac) { s, dac -> Triple(s.hiRes, s.bitPerfect, if (s.bitPerfect) dac?.id else null) }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    if (player.playbackState != Player.STATE_IDLE && player.mediaItemCount > 0) {
                        val index = player.currentMediaItemIndex
                        val position = player.currentPosition
                        player.stop()
                        player.prepare()
                        player.seekTo(index, position)
                    }
                }
        }
        crossfader =
            Crossfader(
                context = this,
                main = player,
                effects = app.audioEffects,
                fadeMs = { crossfadeMs },
                // Sin fundido con el temporizador "al terminar la canción" ni en bit perfect (el segundo
                // reproductor sonaría con efectos y Android podría silenciarlo).
                allowed = { !app.sleepTimer.state.value.endOfTrack && !app.equalizer.state.value.bitPerfect },
                masterVolume = { app.sleepTimer.gain.value },
            ).also { it.attach() }

        // El temporizador baja el volumen poco a poco en sus últimos 20 s sin chocar con el crossfade.
        serviceScope.launch {
            app.sleepTimer.gain.collect { g ->
                crossfader?.syncVolume() ?: run { player.volume = g }
            }
        }

        // Guarda la cola, canción y segundo actual; al arrancar recupera la sesión anterior.
        val restoreReady = CompletableDeferred<Unit>()
        app.queueStore.serviceRestore = restoreReady
        val saver = QueueSaver(player, app.queueStore).also { it.attach() }
        queueSaver = saver
        val loadSaved = serviceScope.async { app.queueStore.loadResolved() }
        var resumptionHandled = false

        // Mantiene al día el widget de la pantalla de inicio (se adjunta después de serviceRestore).
        widget = WidgetSync(this, player).also { it.attach() }

        // Carga la carátula de cada canción (también las de Bruma) para la notificación y la pantalla de bloqueo.
        val loader = TrackArtBitmapLoader(this)
        artLoader = loader

        session =
            MediaSession
                .Builder(this, player)
                .setSessionActivity(pending)
                .setBitmapLoader(CacheBitmapLoader(loader))
                .setCallback(
                    object : MediaSession.Callback {
                        // Los elementos que llegan desde la interfaz traen la ruta del archivo en requestMetadata.
                        override fun onAddMediaItems(
                            mediaSession: MediaSession,
                            controller: MediaSession.ControllerInfo,
                            mediaItems: MutableList<MediaItem>,
                        ): ListenableFuture<MutableList<MediaItem>> {
                            val resolved =
                                mediaItems
                                    .map { item ->
                                        val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
                                        if (uri != null) item.buildUpon().setUri(uri).build() else item
                                    }.toMutableList()
                            return Futures.immediateFuture(resolved)
                        }

                        // Reanuda la última cola al pulsar Play en audífonos Bluetooth o controles del sistema.
                        override fun onPlaybackResumption(
                            mediaSession: MediaSession,
                            controller: MediaSession.ControllerInfo,
                        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                            resumptionHandled = true
                            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                            serviceScope.launch {
                                val resolved =
                                    runCatching {
                                        if (restoreReady.isCompleted) app.queueStore.loadResolved() else loadSaved.await()
                                    }.getOrNull()
                                if (resolved != null && resolved.items.isNotEmpty()) {
                                    app.queueStore.fromSongs = resolved.fromSongs
                                    player.repeatMode = resolved.repeat
                                    player.shuffleModeEnabled = resolved.shuffle
                                    saver.enable()
                                    restoreReady.complete(Unit)
                                    future.set(
                                        MediaSession.MediaItemsWithStartPosition(
                                            resolved.items,
                                            resolved.index,
                                            resolved.positionMs,
                                        ),
                                    )
                                } else {
                                    saver.enable()
                                    restoreReady.complete(Unit)
                                    widget?.sync()
                                    future.setException(UnsupportedOperationException("No hay cola guardada"))
                                }
                            }
                            return future
                        }
                    },
                ).build()

        // Al abrir la app o tocar el widget restaura la última cola en pausa sin robar el foco de audio.
        serviceScope.launch {
            val resolved = runCatching { loadSaved.await() }.getOrNull()
            if (!resumptionHandled) {
                if (resolved != null && resolved.items.isNotEmpty() && player.mediaItemCount == 0) {
                    app.queueStore.fromSongs = resolved.fromSongs
                    player.repeatMode = resolved.repeat
                    player.setMediaItems(resolved.items, resolved.index, resolved.positionMs)
                    player.shuffleModeEnabled = resolved.shuffle
                    player.prepare()
                }
                saver.enable()
                restoreReady.complete(Unit)
                widget?.sync()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        queueSaver?.flushNow()
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        queueSaver?.release()
        queueSaver = null
        container.queueStore.serviceRestore?.complete(Unit)
        container.queueStore.serviceRestore = null
        counter?.release()
        counter = null
        crossfader?.release()
        crossfader = null
        widget?.release()
        widget = null
        session?.run {
            player.release()
            release()
        }
        session = null
        artLoader?.release()
        artLoader = null
        super.onDestroy()
    }
}
