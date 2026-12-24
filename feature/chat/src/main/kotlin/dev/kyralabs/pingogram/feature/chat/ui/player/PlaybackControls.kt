package dev.kyralabs.pingogram.feature.chat.ui.player

import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * What plays, shown and controlled outside the conversation: the media notification, the lock screen, headphones' and
 * Bluetooth devices' buttons ([SessionControls] in the app, whose media session also keeps the app running while
 * something plays). What the user does there comes back to [listener]. Main thread only.
 */
internal interface PlaybackControls {
    var listener: Listener?

    /** Shows [playing]; null while nothing is in the player. */
    fun show(playing: NowPlaying?)

    /** Removes the controls: the player is freed, and the app no longer needs to run for it. */
    fun release()

    /** What the user does with the controls. */
    interface Listener {
        fun onPlay()

        fun onPause()

        /** Moves what plays to [positionMillis]. */
        fun onSeek(positionMillis: Long)

        /** Stops what plays for good (the stop button, or the notification dismissed). */
        fun onStop()

        /** Plays the chat's next voice message or song ([NowPlaying.hasNext]). */
        fun onNext()

        /** Plays the chat's previous voice message or song ([NowPlaying.hasPrevious]). */
        fun onPrevious()

        /** Plays speech at the next speed, now and from now on (the player pill's speed chip). */
        fun onChangeSpeed()
    }
}

/**
 * Message [messageId] of chat [chatId] in the player ([isLoaded]) or on its way there: a voice message, a round video
 * message or a song ([kind]) with its [title] and [performer]; [durationMillis] long, played at [speed], at
 * [positionMillis] (read whenever the controls need it), [progress] of its length (0–1, in snapshot state, for
 * the draw phase). The chat has another one of its kind before it if
 * [hasPrevious], after it if [hasNext]. Its [origin] says who sent it and where, once known.
 */
internal data class NowPlaying(
    val chatId: Long,
    val messageId: Long,
    val kind: Kind,
    val title: String?,
    val performer: String?,
    val isPlaying: Boolean,
    val isLoaded: Boolean,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    val origin: MessageOrigin?,
    val durationMillis: Long,
    val speed: Float,
    val positionMillis: () -> Long,
    val progress: () -> Float,
    /** Stage 8.9: the song's file and album cover thumbnail, for the vinyl player and favourites. */
    val fileId: Int = 0,
    val coverFileId: Int? = null,
) {
    enum class Kind {
        Voice,
        RoundVideo,
        Song,
    }
}

/** The two lines that say what plays: [title] over [subtitle], none where there is nothing to say. */
internal data class NowPlayingLines(
    val title: UiText,
    val subtitle: UiText?,
)

/**
 * What [this] shows outside the conversation: a song's title over its performer (its chat without one); a voice or
 * round video message's sender over its chat, or over what it is where the chat is the sender's (a private chat, a
 * channel). What it is stands in for what is not known.
 */
internal fun NowPlaying.lines(): NowPlayingLines {
    val what = UiText.resource(kind.label)
    val chat = origin?.chat?.takeIf(String::isNotBlank)?.let(UiText::Plain)
    val sender = origin?.sender
    return when {
        kind == NowPlaying.Kind.Song -> {
            NowPlayingLines(
                title = title?.takeIf(String::isNotBlank)?.let(UiText::Plain) ?: what,
                subtitle = performer?.takeIf(String::isNotBlank)?.let(UiText::Plain) ?: chat,
            )
        }

        sender == null -> {
            NowPlayingLines(what, chat)
        }

        chat == null || chat == sender -> {
            NowPlayingLines(sender, what)
        }

        else -> {
            NowPlayingLines(sender, chat)
        }
    }
}

/** What a message of this kind is: "Voice message", "Video message", "Audio". */
private val NowPlaying.Kind.label: Int
    get() =
        when (this) {
            NowPlaying.Kind.Voice -> UiR.string.preview_voice_message
            NowPlaying.Kind.RoundVideo -> UiR.string.preview_video_message
            NowPlaying.Kind.Song -> UiR.string.preview_audio
        }
