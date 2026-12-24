package dev.kyralabs.pingogram.feature.chat.ui.player

import android.view.Surface

/**
 * Plays one local audio file at a time (a round video message's picture too, on [videoSurface]): the platform side
 * of a conversation's playback (`ChatPlayback`), behind an interface so tests use a fake. [ExoAudioPlayer] in the app.
 * Used on the main thread only, where its [listener] is called too. Public only because `ChatViewModel`'s injected
 * constructor takes it.
 */
interface AudioPlayer {
    /** Told what the player does by itself; set by `ChatPlayback`. */
    var listener: Listener?

    /** Where the file plays, in milliseconds. */
    val positionMillis: Long

    /** The file's length in milliseconds; null while the player does not know it. */
    val durationMillis: Long?

    /** Plays the file at [path] from [positionMillis], as [kind] for audio focus; replaces what was in the player. */
    fun play(
        path: String,
        kind: AudioKind,
        positionMillis: Long,
    )

    /**
     * Stage 8.9: plays TDLib file [fileId] streamed as it downloads (music), from [positionMillis]; a seek into
     * what is not downloaded yet downloads from there. Players without streaming ignore it.
     */
    fun playStream(
        fileId: Int,
        kind: AudioKind,
        positionMillis: Long,
    ) {}

    fun pause()

    /** Plays on from where [pause] stopped. */
    fun resume()

    fun seekTo(positionMillis: Long)

    /**
     * Where the picture of what plays, a round video message's, shows; null for none (the surface is gone). Kept for
     * what plays next until it changes.
     */
    var videoSurface: Surface?
        get() = null
        set(_) {}

    /**
     * How fast speech plays (voice and round video messages), as a factor of its own speed: what plays now at once,
     * and what plays next. Music always plays at 1×.
     */
    var speed: Float
        get() = 1f
        set(_) {}

    /**
     * Whether the conversation that plays is on screen: only then does a voice message play at the earpiece while the
     * phone is held to the ear; in the background, the phone in a pocket, it plays on as it is.
     */
    var onScreen: Boolean
        get() = true
        set(_) {}

    /** Stops and empties the player; it can [play] again. */
    fun stop()

    /** Frees the player while nothing plays; [play] builds it again. */
    fun release()

    /** What the player does by itself. */
    interface Listener {
        /** It paused itself (lost audio focus, headphones unplugged), or played on. */
        fun onPlayingChanged(isPlaying: Boolean)

        /** The file played to its end. */
        fun onEnded()

        /** The file cannot be played. */
        fun onError()
    }
}

/** What plays, for audio focus: speech pauses when another app talks over it, music only gets quieter. */
enum class AudioKind {
    Speech,
    Music,
}
