package dev.kyralabs.pingogram.feature.chat.ui.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.kyralabs.pingogram.core.domain.repository.FileStreamRepository
import dev.kyralabs.pingogram.core.ui.media.TdlibDataSource
import java.io.File
import javax.inject.Inject
import javax.inject.Provider

/**
 * [AudioPlayer] on Media3's [ExoPlayer], playing files TDLib has downloaded (no network module).
 *
 * The player lives on a thread of its own, started and built there on the first [play] after [release], so the app
 * costs nothing while nothing plays. Every call from the main thread is posted to it and returns at once, [release]
 * above all: ExoPlayer's release waits, on the thread that calls it, until its playback thread has released the codec
 * and the audio track, for up to half a second, which on the main thread held up the frames after leaving a
 * conversation (which releases it); its looper quits once the release's last events are handled
 * ([releaseAndQuitLooper]). What the player does by itself comes back to the main thread for [listener], unless the
 * main thread has put another file in the player, emptied or released it since ([generation]).
 *
 * The main thread never asks the player where it is: [positionMillis] moves on from the position the player last
 * reported ([PlaybackClock]), which it reports whenever it starts or stops advancing, jumps or learns the file's
 * length.
 *
 * It holds audio focus while it plays: music ExoPlayer's own, a voice message a transient one ([SpeechFocus]), so the
 * music of another app pauses for it and plays on after it; speech pauses when another app talks over it or a call
 * starts, music only gets quieter. It pauses when headphones are unplugged. It plays on in the background, where the
 * media session keeps the app running (`PlaybackService`). Voice messages play at the earpiece while the phone is held
 * to the ear and the conversation is [onScreen] ([RaiseToListen]), and skip their silences where the user chose so
 * (Media3's own silence skipping, `REQUIREMENTS.md` FR-X4, [SkipSilence]; never for music), which is Media3's
 * [UnstableApi], hence the opt-in. They play at the [speed] the conversation sets; music at 1×.
 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class ExoAudioPlayer
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val raiseToListen: RaiseToListen,
        private val skipSilence: SkipSilence,
        private val streams: Provider<FileStreamRepository>,
    ) : AudioPlayer {
        private val mainHandler = Handler(Looper.getMainLooper())

        /** A voice message that plays when the setting changes skips its silences from then on. */
        private val onSkipSilenceChanged: (Boolean) -> Unit = { skip ->
            onPlayer { it.skipSilenceEnabled = skip && kind == AudioKind.Speech }
        }

        // Main thread.

        /** Posts to the player's thread; null until the first [play] and after [release]. */
        private var playerHandler: Handler? = null

        /** Counts the files put in the player and its emptying and release, so their stale reports are dropped. */
        private var generation = 0

        private var clock = PlaybackClock.Empty

        override var listener: AudioPlayer.Listener? = null

        /** Where a round video message's picture shows; the player's thread reads it too. */
        @Volatile
        override var videoSurface: Surface? = null
            set(surface) {
                field = surface
                onPlayer { it.setVideoSurface(surface) }
            }

        /** How fast speech plays; the player's thread reads it too. */
        @Volatile
        override var speed: Float = 1f
            set(speed) {
                field = speed
                onPlayer { if (kind == AudioKind.Speech) it.setPlaybackSpeed(speed) }
            }

        /** The kind of what is in the player, for raise to listen; null while nothing is. */
        private var playingKind: AudioKind? = null

        override var onScreen = true
            set(onScreen) {
                field = onScreen
                raiseToListen.follow(listensRaised)
            }

        /** Whether the phone held to the ear plays at the earpiece: a voice message plays, its chat on screen. */
        private val listensRaised get() = onScreen && playingKind == AudioKind.Speech

        override val positionMillis: Long get() = clock.positionAt(SystemClock.elapsedRealtime())

        override val durationMillis: Long? get() = clock.durationMillis

        init {
            raiseToListen.listener =
                object : RaiseToListen.Listener {
                    override fun onEarpieceChanged(earpiece: Boolean) {
                        onPlayer {
                            this@ExoAudioPlayer.earpiece = earpiece
                            it.setAudioAttributes(attributesFor(kind, earpiece), kind == AudioKind.Music)
                        }
                    }

                    override fun onPlayingChanged(playing: Boolean) {
                        if (playing) resume() else pause()
                        listener?.onPlayingChanged(playing)
                    }
                }
        }

        // The player's thread.

        private var player: ExoPlayer? = null

        /** The kind the player's audio attributes are set for. */
        private var kind: AudioKind? = null

        /** Whether the player's audio attributes are set for the earpiece ([RaiseToListen]). */
        private var earpiece = false

        /** A voice message's transient audio focus; ExoPlayer holds music's itself. Built with the player. */
        private var speechFocus: SpeechFocus? = null

        /** The [generation] of the last call the player carried out. */
        private var playerGeneration = 0

        private val playerListener =
            object : Player.Listener {
                override fun onEvents(
                    player: Player,
                    events: Player.Events,
                ) {
                    if (CLOCK_EVENTS.any(events::contains)) report(player)
                }

                override fun onPlayWhenReadyChanged(
                    playWhenReady: Boolean,
                    reason: Int,
                ) {
                    // Our own calls report themselves; these are audio focus, unplugged headphones and the like.
                    if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                        onMainThread { listener?.onPlayingChanged(playWhenReady) }
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        speechFocus?.abandon()
                        onMainThread { listener?.onEnded() }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    onMainThread { listener?.onError() }
                }
            }

        override fun play(
            path: String,
            kind: AudioKind,
            positionMillis: Long,
        ) = playUri(Uri.fromFile(File(path)), kind, positionMillis)

        /** Stage 8.9: music streams through [TdlibDataSource], as profile music already did. */
        override fun playStream(
            fileId: Int,
            kind: AudioKind,
            positionMillis: Long,
        ) = playUri(TdlibDataSource.uriOf(fileId), kind, positionMillis)

        private fun playUri(
            uri: Uri,
            kind: AudioKind,
            positionMillis: Long,
        ) {
            val generation = ++generation
            clock = PlaybackClock.startingAt(positionMillis, SystemClock.elapsedRealtime())
            playingKind = kind
            raiseToListen.follow(listensRaised)
            if (kind == AudioKind.Speech) skipSilence.follow(onSkipSilenceChanged)
            val handler =
                playerHandler
                    ?: Handler(HandlerThread(THREAD_NAME).apply { start() }.looper).also { playerHandler = it }
            handler.post {
                val player = player ?: newPlayer().also { player = it }
                playerGeneration = generation
                if (this.kind != kind) {
                    // Music: ExoPlayer asks for audio focus, pauses on losing it and plays on when it comes back.
                    // Speech: SpeechFocus does, transiently.
                    this.kind = kind
                    earpiece = earpiece && kind == AudioKind.Speech
                    player.setAudioAttributes(attributesFor(kind, earpiece), kind == AudioKind.Music)
                    if (kind == AudioKind.Music) speechFocus?.abandon()
                }
                player.skipSilenceEnabled = kind == AudioKind.Speech && skipSilence.enabled
                player.setPlaybackSpeed(if (kind == AudioKind.Speech) speed else 1f)
                player.setVideoSurface(videoSurface)
                player.setMediaItem(MediaItem.fromUri(uri), positionMillis)
                player.prepare()
                // A voice message plays once it has the focus; SpeechFocus shows a refusal as a pause.
                if (kind != AudioKind.Speech || speechFocus?.request() != false) player.play()
            }
        }

        override fun pause() {
            clock = clock.pausedAt(SystemClock.elapsedRealtime())
            onPlayer {
                it.pause()
                speechFocus?.abandon()
            }
        }

        override fun resume() {
            onPlayer { if (kind != AudioKind.Speech || speechFocus?.request() != false) it.play() }
        }

        override fun seekTo(positionMillis: Long) {
            clock = clock.movedTo(positionMillis, SystemClock.elapsedRealtime())
            onPlayer { it.seekTo(positionMillis) }
        }

        override fun stop() {
            val generation = ++generation
            clock = PlaybackClock.Empty
            playingKind = null
            raiseToListen.stop()
            onPlayer {
                playerGeneration = generation
                it.stop()
                it.clearMediaItems()
                speechFocus?.abandon()
            }
        }

        override fun release() {
            playingKind = null
            raiseToListen.release()
            skipSilence.release()
            generation++
            val handler = playerHandler ?: return
            playerHandler = null
            handler.post {
                speechFocus?.abandon()
                val released = player
                player = null
                if (released != null) released.releaseAndQuitLooper() else handler.looper.quitSafely()
            }
        }

        /** Built on the player's thread, whose looper it then calls back on, with the voice messages' focus. */
        private fun newPlayer(): ExoPlayer {
            val player =
                ExoPlayer
                    .Builder(context)
                    .setMediaSourceFactory(
                        DefaultMediaSourceFactory(
                            DefaultDataSource.Factory(context, TdlibDataSource.Factory(streams.get())),
                        ),
                    )
                    .setHandleAudioBecomingNoisy(true)
                    .build()
                    .apply { addListener(playerListener) }
            val audioManager = context.getSystemService(AudioManager::class.java)
            speechFocus =
                audioManager?.let {
                    SpeechFocus(
                        audioManager = it,
                        handler = Handler(checkNotNull(Looper.myLooper())),
                        // The UI is told, as when the user pauses or plays.
                        onLoss = {
                            player.pause()
                            onMainThread { listener?.onPlayingChanged(false) }
                        },
                        onGain = {
                            player.play()
                            onMainThread { listener?.onPlayingChanged(true) }
                        },
                    )
                }
            return player
        }

        /** Runs [action] with the player on its thread, if there is one. */
        private fun onPlayer(action: (ExoPlayer) -> Unit) {
            playerHandler?.post { player?.let(action) }
        }

        /** On the player's thread: tells the main thread where the player is. */
        private fun report(player: Player) {
            val clock =
                PlaybackClock(
                    positionMillis = player.currentPosition,
                    advancing = player.isPlaying,
                    atMillis = SystemClock.elapsedRealtime(),
                    durationMillis = player.duration.takeIf { it != C.TIME_UNSET },
                    speed = player.playbackParameters.speed,
                )
            onMainThread { this.clock = clock }
        }

        /** On the player's thread: runs [action] on the main thread, unless what it reports on is stale by then. */
        private fun onMainThread(action: () -> Unit) {
            val reported = playerGeneration
            mainHandler.post { if (reported == generation) action() }
        }

        private companion object {
            const val THREAD_NAME = "ChatAudioPlayer"

            /** What moves the position, its speed or the length the main thread reads. */
            val CLOCK_EVENTS =
                intArrayOf(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                )
        }
    }

/**
 * On the player's own thread: releases it, then quits that thread's looper once nothing more is due on it. ExoPlayer's
 * release leaves work queued for that looper (its analytics collector's release, its renderers' last events such as
 * audio disabled), and handling it posts more (Media3's `ListenerSet` flushes its events with a message of its own).
 * Quitting at once let those flushes reach a quitting looper, each a "sending message to a Handler on a dead thread"
 * warning.
 */
internal fun ExoPlayer.releaseAndQuitLooper() {
    val looper = applicationLooper
    release()
    looper.queue.addIdleHandler {
        looper.quitSafely()
        false
    }
}

/** The audio attributes for the earpiece ([RaiseToListen]) or for [kind]'s media. */
private fun attributesFor(
    kind: AudioKind?,
    earpiece: Boolean,
): AudioAttributes = if (earpiece) EarpieceAttributes else (kind ?: AudioKind.Speech).attributes

/** A voice message at the ear: played as a call's voice, which Android routes to the earpiece in communication mode. */
private val EarpieceAttributes: AudioAttributes =
    AudioAttributes
        .Builder()
        .setUsage(C.USAGE_VOICE_COMMUNICATION)
        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
        .build()

/** Media playback of speech or music; ExoPlayer derives the audio focus it asks for from these. */
private val AudioKind.attributes: AudioAttributes
    get() =
        AudioAttributes
            .Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(
                when (this) {
                    AudioKind.Speech -> C.AUDIO_CONTENT_TYPE_SPEECH
                    AudioKind.Music -> C.AUDIO_CONTENT_TYPE_MUSIC
                },
            ).build()

/** Watches the phone held to the ear while [listens], else lets go. */
private fun RaiseToListen.follow(listens: Boolean) = if (listens) start() else stop()
