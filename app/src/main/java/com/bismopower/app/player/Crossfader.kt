package com.bismopower.app.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.bismopower.app.audio.AudioEffects
import com.bismopower.app.audio.BismoRenderersFactory
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Fundido entre canciones (crossfade).
 *
 * Un solo ExoPlayer no puede sonar dos canciones a la vez, así que unos segundos antes de que
 * termine la canción se crea un segundo reproductor con la siguiente. Espera a que el decodificador
 * del segundo esté listo (`STATE_READY`) antes de empezar a bajar el principal, multiplica ambos
 * por el volumen del temporizador ([masterVolume]) para no chocar con él y, al final, el principal
 * salta a la canción nueva en el mismo punto donde va el segundo.
 *
 * Se cancela si pausas, saltas, mueves la barra, cambias la cola o se activa un modo incompatible.
 * Con el fundido apagado no se hace nada: ExoPlayer ya une las canciones sin pausas (gapless).
 */
@UnstableApi
class Crossfader(
    private val context: Context,
    private val main: ExoPlayer,
    private val effects: AudioEffects,
    /** Duración del fundido en milisegundos; 0 = apagado. */
    private val fadeMs: () -> Long,
    /** false cuando no debe haber fundido (por ejemplo, el temporizador "al terminar la canción"). */
    private val allowed: () -> Boolean,
    /** Volumen global del reproductor (1 = normal; baja a 0 en los últimos 20 s del temporizador). */
    private val masterVolume: () -> Float = { 1f },
) {
    private val handler = Handler(Looper.getMainLooper())
    private var next: ExoPlayer? = null
    private var nextIndex = C.INDEX_UNSET
    private var requestedAt = 0L
    private var startedAt = 0L
    private var targetFadeMs = 0L
    private var length = 0L
    private var handingOff = false

    private val tick =
        object : Runnable {
            override fun run() {
                step()
                if (main.isPlaying || next != null) handler.postDelayed(this, if (next != null) FADE_TICK_MS else WATCH_TICK_MS)
            }
        }

    private val listener =
        object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (handingOff) return
                handler.removeCallbacks(tick)
                if (isPlaying) handler.post(tick) else cancel()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (handingOff) return
                when (reason) {
                    Player.DISCONTINUITY_REASON_AUTO_TRANSITION ->
                        if (next != null) {
                            // Si la canción terminó un poco antes de lo que decía su encabezado
                            // (común en MP3 VBR), completamos el traspaso de inmediato en vez de
                            // dejar sonar dos copias desfasadas de la canción nueva.
                            if (startedAt > 0L) handOff() else cancel()
                        }
                    Player.DISCONTINUITY_REASON_SEEK,
                    Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT,
                    Player.DISCONTINUITY_REASON_SKIP,
                    Player.DISCONTINUITY_REASON_REMOVE,
                    -> cancel()
                }
            }

            override fun onTimelineChanged(
                timeline: Timeline,
                reason: Int,
            ) {
                if (!handingOff && reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) cancel()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = cancel()

            override fun onRepeatModeChanged(repeatMode: Int) = cancel()
        }

    fun attach() {
        main.addListener(listener)
        syncVolume()
        if (main.isPlaying) handler.post(tick)
    }

    fun release() {
        main.removeListener(listener)
        handler.removeCallbacksAndMessages(null)
        releaseNext()
        handingOff = false
    }

    /** Reaplica el volumen actual (por ejemplo, cuando el temporizador para dormir baja un escalón). */
    fun syncVolume() {
        val master = masterVolume().coerceIn(0f, 1f)
        val n = next
        when {
            handingOff -> {
                main.volume = 0f
                n?.volume = master
            }
            n != null && startedAt > 0L -> {
                val p = ((SystemClock.elapsedRealtime() - startedAt).toFloat() / length).coerceIn(0f, 1f)
                main.volume = master * cos(p * PI / 2).toFloat()
                n.volume = master * sin(p * PI / 2).toFloat()
            }
            else -> {
                main.volume = master
                n?.volume = 0f
            }
        }
    }

    private fun step() {
        val n = next
        if (n != null) {
            if (handingOff) return
            if (!allowed() || fadeMs() <= 0L) {
                cancel()
                return
            }
            val now = SystemClock.elapsedRealtime()
            if (startedAt == 0L) {
                if (now - requestedAt > MAX_PREPARE_MS) {
                    cancel()
                    return
                }
                if (n.playbackState == Player.STATE_READY) {
                    val dur = main.duration
                    val rem = if (dur != C.TIME_UNSET && dur > 0) dur - main.currentPosition else targetFadeMs
                    if (rem < MIN_ACTIVE_FADE_MS) {
                        cancel()
                        return
                    }
                    if (rem <= targetFadeMs) {
                        startedAt = now
                        length = min(targetFadeMs, rem - 250L).coerceAtLeast(500L)
                        n.play()
                    }
                }
                syncVolume()
                return
            }
            val p = ((now - startedAt).toFloat() / length).coerceIn(0f, 1f)
            val master = masterVolume().coerceIn(0f, 1f)
            // Curva de igual potencia: a mitad del fundido las dos suenan al mismo volumen percibido.
            main.volume = master * cos(p * PI / 2).toFloat()
            n.volume = master * sin(p * PI / 2).toFloat()
            if (p >= 1f) handOff()
            return
        }
        if (!main.isPlaying || !allowed()) return
        val fade = fadeMs()
        if (fade <= 0) return
        if (main.repeatMode == Player.REPEAT_MODE_ONE || !main.hasNextMediaItem()) return
        val duration = main.duration
        if (duration == C.TIME_UNSET || duration <= 0) return
        val remaining = duration - main.currentPosition
        if (remaining > fade + PREPARE_LEAD_MS || remaining < MIN_REMAINING_MS) return
        start(fade)
    }

    private fun start(fade: Long) {
        val index = main.nextMediaItemIndex
        if (index == C.INDEX_UNSET) return
        val item = main.getMediaItemAt(index)
        val p =
            ExoPlayer
                .Builder(context, BismoRenderersFactory(context, effects, analyze = false))
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(),
                    // El principal ya tiene el "foco de audio"; este solo acompaña unos segundos.
                    false,
                ).build()
        // Igual que el principal: sin offload para que no se salte el ecualizador ni el volumen parejo.
        p.trackSelectionParameters =
            p.trackSelectionParameters
                .buildUpon()
                .setAudioOffloadPreferences(
                    TrackSelectionParameters.AudioOffloadPreferences
                        .Builder()
                        .setAudioOffloadMode(TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
                        .build(),
                ).build()
        p.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (next === p && playbackState == Player.STATE_READY && startedAt == 0L) {
                        handler.removeCallbacks(tick)
                        handler.post(tick)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (next === p) cancel()
                }
            },
        )
        p.volume = 0f
        p.playWhenReady = false
        p.setMediaItem(item)
        p.prepare()
        next = p
        nextIndex = index
        requestedAt = SystemClock.elapsedRealtime()
        startedAt = 0L
        targetFadeMs = fade.coerceAtLeast(500L)
        length = targetFadeMs
    }

    /** El principal salta a la canción nueva donde va el segundo; cuando ya suena, el segundo se apaga. */
    private fun handOff() {
        val n = next ?: return
        handingOff = true
        val master = masterVolume().coerceIn(0f, 1f)
        main.volume = 0f
        n.volume = master
        main.seekTo(nextIndex, n.currentPosition + SEEK_LEAD_MS)
        val waitFrom = SystemClock.elapsedRealtime()
        handler.postDelayed(
            object : Runnable {
                override fun run() {
                    if (!handingOff) return
                    val ready = main.playbackState == Player.STATE_READY && main.isPlaying
                    if (ready || SystemClock.elapsedRealtime() - waitFrom > MAX_WAIT_MS) {
                        releaseNext()
                        handingOff = false
                        main.volume = masterVolume().coerceIn(0f, 1f)
                        handler.removeCallbacks(tick)
                        if (main.isPlaying) handler.post(tick)
                    } else {
                        n.volume = masterVolume().coerceIn(0f, 1f)
                        handler.postDelayed(this, 20)
                    }
                }
            },
            20,
        )
    }

    private fun cancel() {
        if (next == null) return
        releaseNext()
        main.volume = masterVolume().coerceIn(0f, 1f)
    }

    private fun releaseNext() {
        next?.release()
        next = null
        nextIndex = C.INDEX_UNSET
        requestedAt = 0L
        startedAt = 0L
    }

    private companion object {
        const val FADE_TICK_MS = 40L
        const val WATCH_TICK_MS = 250L
        const val PREPARE_LEAD_MS = 400L
        const val MIN_REMAINING_MS = 1_500L
        const val MIN_ACTIVE_FADE_MS = 800L
        const val MAX_PREPARE_MS = 1_500L

        /** Lo que suele tardar el principal en volver a sonar después de saltar (archivo local). */
        const val SEEK_LEAD_MS = 120L
        const val MAX_WAIT_MS = 1_500L
    }
}
