package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.Minithumbnail
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.domain.model.Thumbnail
import dev.kyralabs.pingogram.core.domain.model.Video
import dev.kyralabs.pingogram.core.ui.text.UiText
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf

/** Everything the media viewer shows (`REQUIREMENTS.md` FR-C10), from [MediaViewerViewModel]. */
@Immutable
sealed interface MediaViewerUiState {
    /** The media around the opened message is loading. */
    data object Loading : MediaViewerUiState

    /** Loading it failed with [error]; "Try again" loads it again. */
    data class Error(
        val error: DomainError,
    ) : MediaViewerUiState

    /** The message was deleted, or holds nothing the viewer shows: "This media is no longer available". */
    data object Unavailable : MediaViewerUiState

    /**
     * The loaded media, a page each.
     *
     * @property items oldest first, as the pager shows them: newer media to the end, so swiping forward goes forward in
     *   time, as the conversation reads (mirrored in right-to-left layouts).
     * @property currentIndex the item shown, in [items].
     * @property count where the items are among all of the chat's media of their kind, for "3 of 120"; null while
     *   unknown.
     * @property files the states of the files of the shown item and its neighbours, by file id: each item's full file
     *   ([ViewerMedia.fileId]) and a photo's other sizes; a file TDLib has not reported yet is missing.
     * @property playback the video or GIF in the player; null when none is.
     * @property actions what the toolbar offers for the current item: Share, Save, Delete, and in its menu Copy.
     * @property comments the Douyin-style chrome's comment drawer for the current item (Stage 7.0); [Closed] while
     *   it is not open, and again once the page turns.
     */
    data class Content(
        val items: ImmutableList<MediaItem>,
        val currentIndex: Int,
        val count: MediaCount?,
        val files: ImmutableMap<Int, FileState> = persistentMapOf(),
        val playback: VideoPlayback? = null,
        val actions: MediaActions = MediaActions(),
        val comments: MediaCommentsState = MediaCommentsState.Closed,
    ) : MediaViewerUiState {
        val current: MediaItem get() = items[currentIndex]
    }
}

/**
 * What the toolbar offers for the current item (`REQUIREMENTS.md` FR-C6, FR-C10): Share, Save and Copy from
 * `MediaSharing`, Forward and Delete from `MediaDeletion`. "Show in chat" is always there.
 *
 * @property canForward Forward shows: TDLib says the message can be forwarded (never protected content). False while
 *   that is not known.
 * @property canSave Share, Save and (for photos) Copy show: Telegram lets the content leave it (the chat does not
 *   protect its content, and TDLib says the message can be saved). False while that is not known.
 * @property canDelete Delete shows: TDLib says the message can be deleted, for the user or for everyone. False while
 *   that is not known.
 * @property pending the action waiting for the item's file to download, or copying it into the gallery; null if none.
 * @property showsStorageRationale Android 8–9: why saving needs the storage permission shows, before asking for it.
 * @property deleteConfirmation the confirmation before the current item is deleted, while it shows; null otherwise.
 * @property forwardAvailability whether the current item may be forwarded, in three states (Stage 7.0): the
 *   Douyin-style rail always shows Forward, so not knowing yet ([ForwardAvailability.Unknown]) must not read as
 *   forbidden. [canForward] keeps its old meaning for the original toolbar: true only where forwarding is allowed.
 * @property isChannel the chat is a channel, for the rail's "the channel does not allow forwarding" wording where
 *   [forwardAvailability] is [ForwardAvailability.Blocked]; false while the chat is not known.
 * @property isFavorite the current item is favorited: its copies are in Saved Messages and the star is lit.
 * @property favoritePending a favorite or unfavorite of the current item is still running: the star waits.
 * @property douyinStyle which chrome shows (Stage 7.0): the Douyin-style rail, or the original bars and toolbar.
 *   The saved preference, on by default; both chromes share this state and the one view model behind it.
 */
@Immutable
data class MediaActions(
    val canForward: Boolean = false,
    /** How fast videos play, one of [PlaybackSpeeds]: More's "Speed" shows it for a video. */
    val speed: Float = 1f,
    val canSave: Boolean = false,
    val canDelete: Boolean = false,
    val pending: MediaAction? = null,
    val showsStorageRationale: Boolean = false,
    val deleteConfirmation: DeleteConfirmation? = null,
    val forwardAvailability: ForwardAvailability = ForwardAvailability.Unknown,
    val isChannel: Boolean = false,
    val isFavorite: Boolean = false,
    val favoritePending: Boolean = false,
    val douyinStyle: Boolean = true,
)

/** Whether the current item may be forwarded, as TDLib has answered so far (Stage 7.0). */
enum class ForwardAvailability {
    /** TDLib has not answered yet (or the answer failed): show Forward neither lit nor forbidden. */
    Unknown,

    /** TDLib says the message can be forwarded. */
    Allowed,

    /** TDLib says it cannot: protected content, a secret chat, a message still being sent, and the like. */
    Blocked,
}

/** What the toolbar does with the current item's file. */
enum class MediaAction {
    /** Hand it to another app through the system's share sheet. */
    Share,

    /** Copy it into the gallery, `Pictures/Pingogram` or `Movies/Pingogram`. */
    Save,

    /** Put the photo on the clipboard, for pasting into another app. */
    Copy,
}

/** The confirmation before message [messageId]'s media is deleted, for whom [scope] says. */
@Immutable
data class DeleteConfirmation(
    val messageId: Long,
    val scope: DeleteScope,
)

/** For whom deleting a message deletes it, as TDLib allows (`getMessageProperties`). */
enum class DeleteScope {
    /** Only for the user; the others keep it. */
    ForMe,

    /** For everyone in the chat (supergroups, channels, and messages only one side has). */
    ForEveryone,

    /** For the user, or, if they choose, for everyone. */
    Choice,
}

/**
 * One photo, video or GIF of the viewer, from message [messageId].
 *
 * @property sender who sent it: a user's full name, a chat's title, or "Someone".
 * @property date when it was sent, e.g. "Oct 18, 9:41 AM", or "Oct 18, 2025, 9:41 AM" in another year.
 * @property caption its caption; empty if none.
 * @property isHidden a spoiler not revealed yet: it shows blurred until tapped. The opened item is revealed: tapping it
 *   in the conversation was the choice to see it.
 * @property senderAvatarFileId the sender's avatar file (Stage 7.0, the Douyin-style rail's top button); null where
 *   the sender has no photo or is not known yet.
 * @property senderChatId the sender tapping the avatar opens the page of: the sending channel's or group's chat,
 *   or the sender user (whose private chat id is the user's); null where the sender is not known.
 * @property senderIsChat the sender is a chat (a channel, or a group's anonymous admins), so the avatar opens
 *   that chat's info page; a user's avatar opens their profile.
 * @property viewCount how often the message was viewed; null where Telegram does not count views for it.
 * @property forwardCount how often it was forwarded; null on the same terms as [viewCount].
 * @property replyCount its comments or replies; null where it has no thread (a channel without a discussion group,
 *   most group and private messages): the rail then says comments are not open rather than showing a count.
 * @property heartCount how many ❤️ reactions it has, the rail's heart count.
 * @property heartChosen the user is one of them: the heart is lit.
 * @property mediaAlbumId the album it belongs to, consecutive items sharing one; 0 where it stands alone. The
 *   rail's segment bar counts an album's items, and favoriting takes the whole album.
 * @property chatId the chat the message is in (Stage 7.8, the video feed, where items come from many chats and
 *   message ids collide across them: identity is the pair); 0 in the single-chat viewer, which knows its chat.
 * @property sourceTitle that chat's title for the feed's "来自 …" line; empty in the viewer, which shows no line.
 */
@Immutable
data class MediaItem(
    val messageId: Long,
    val media: ViewerMedia,
    val sender: UiText,
    val date: String,
    val caption: FormattedText,
    val isHidden: Boolean,
    val senderAvatarFileId: Int? = null,
    val senderChatId: Long? = null,
    val senderIsChat: Boolean = false,
    val viewCount: Int? = null,
    val forwardCount: Int? = null,
    val replyCount: Int? = null,
    val heartCount: Int = 0,
    val heartChosen: Boolean = false,
    val mediaAlbumId: Long = 0,
    val chatId: Long = 0,
    val sourceTitle: String = "",
) {
    override fun toString() = "MediaItem(messageId=$messageId, media=${media::class.simpleName}, …)"
}

/**
 * One comment (or reply) in the Douyin-style chrome's drawer (Stage 7.0): who sent it, what it says, and when.
 *
 * @property sender the sender's name in words, a user's full name or a chat's title; "Someone" while unknown.
 * @property text its text or caption; empty for media without one, which [imageFileId] then carries alone.
 * @property date when it was sent, worded as [MediaItem.date] is.
 * @property avatarFileId the sender's avatar file; null where they have no photo or are not known yet.
 * @property imageFileId a picture of its media to show small (a photo's smallest size, a video's or sticker's
 *   thumbnail); null for a text comment.
 */
@Immutable
data class MediaCommentItem(
    val id: Long,
    val sender: String,
    val text: String,
    val date: String,
    val avatarFileId: Int? = null,
    val imageFileId: Int? = null,
) {
    override fun toString() = "MediaCommentItem(id=$id, …)"
}

/** The comment drawer of the current item (Stage 7.0), in [MediaViewerUiState.Content.comments]. */
@Immutable
sealed interface MediaCommentsState {
    /** The drawer is not open. */
    data object Closed : MediaCommentsState

    /** It is open and its comments are loading. */
    data object Loading : MediaCommentsState

    /**
     * The message truly has no comments to open (Stage 7.3): no reply count was
     * known and TDLib has no thread for it — the author did not open comments.
     * A load failure is [Failed], never this.
     */
    data object Unavailable : MediaCommentsState

    /**
     * Loading the comments failed with [error] (Stage 7.3): shown as an error
     * with a retry in the drawer, not as "comments are not open" and not as a
     * toast on top of it. A known reply count that could not be loaded lands
     * here too.
     */
    data class Failed(
        val error: DomainError,
    ) : MediaCommentsState

    /** Comments are open and nobody has written one yet: the first is there for the taking. */
    data object Empty : MediaCommentsState

    /** The comments, oldest first; the newest page of them where there are more than a page. */
    data class Loaded(
        val comments: ImmutableList<MediaCommentItem>,
    ) : MediaCommentsState
}

/** What an item shows: its size in pixels, the blurred [minithumbnail] until it loads, and the [fileId] it plays. */
@Immutable
sealed interface ViewerMedia {
    val width: Int
    val height: Int
    val minithumbnail: Minithumbnail?

    /** The file the viewer downloads in full: the largest size of a photo, a video's or GIF's own file. */
    val fileId: Int

    /**
     * [photo] at its [full] size, the largest one; Telegram sends no larger one than about 2560 px. A live photo's
     * [motion] plays over it, muted, while the photo is held (board 25), once on the device.
     */
    data class Image(
        val photo: Photo,
        val full: PhotoSize,
        val motion: Video? = null,
    ) : ViewerMedia {
        override val width get() = full.width
        override val height get() = full.height
        override val minithumbnail get() = photo.minithumbnail
        override val fileId get() = full.file.id
    }

    data class Clip(
        val video: Video,
    ) : ViewerMedia {
        override val width get() = video.width
        override val height get() = video.height
        override val minithumbnail get() = video.minithumbnail
        override val fileId get() = video.file.id

        /** Shown until the first frame plays. */
        val thumbnail: Thumbnail? get() = video.thumbnail
    }

    data class Gif(
        val animation: Animation,
    ) : ViewerMedia {
        override val width get() = animation.width
        override val height get() = animation.height
        override val minithumbnail get() = animation.minithumbnail
        override val fileId get() = animation.file.id

        /** Shown until the first frame plays. */
        val thumbnail: Thumbnail? get() = animation.thumbnail
    }
}

/** Item [number] (1 for the oldest) of [total]: "3 of 120". */
@Immutable
data class MediaPosition(
    val number: Int,
    val total: Int,
)

/**
 * Where the loaded items are among the chat's [total] media of their kind: the first one is [firstNumber] (1 for the
 * oldest), and the others follow, as the items have no gaps.
 */
@Immutable
data class MediaCount(
    val firstNumber: Int,
    val total: Int,
) {
    /** The position of the item at [index], kept within 1 and [total], which are counts TDLib only estimates. */
    fun positionOf(index: Int): MediaPosition = MediaPosition((firstNumber + index).coerceIn(1, total), total)
}

/**
 * The video or GIF of message [messageId] in the player: playing or paused as [isPlaying] says, and [showsFrame] once
 * its first frame is on the surface, which uncovers it. How far a video has played is snapshot state that [progress]
 * reads (0–1), so the position moving re-emits nothing: only what reads it in the draw or layout phase follows it.
 * [waitsForTap] while power saving keeps it from playing by itself, until its play button is tapped. [canHandOff] once
 * it is a video the player has started, which picture-in-picture can take where it is.
 */
@Stable
data class VideoPlayback(
    val messageId: Long,
    val isPlaying: Boolean,
    val showsFrame: Boolean,
    val progress: () -> Float,
    /** How far the player has the video, 0–1, read in the seek bar's draw phase. */
    val buffered: () -> Float = progress,
    val waitsForTap: Boolean = false,
    val canHandOff: Boolean = false,
    /** How fast videos play, one of [PlaybackSpeeds]; GIFs keep their pace whatever it says. */
    val speed: Float = 1f,
    /** Whether the video plays without sound (the controls' mute button). */
    val isMuted: Boolean = false,
)

/** What the user and the screen's lifecycle do in the viewer, sent to [MediaViewerViewModel.onEvent]. */
sealed interface MediaViewerEvent {
    /** The screen is started: a video or GIF waiting for it plays. */
    data object Started : MediaViewerEvent

    /** The screen is stopped: what plays pauses. */
    data object Stopped : MediaViewerEvent

    /** The pager settled on the item of message [messageId]: it is the current one. */
    data class PageSettled(
        val messageId: Long,
    ) : MediaViewerEvent

    /** "Try again" after loading failed. */
    data object Retry : MediaViewerEvent

    /** The hidden spoiler of message [messageId] was tapped: it shows. */
    data class RevealSpoiler(
        val messageId: Long,
    ) : MediaViewerEvent

    /** The play or pause button of the current video was tapped. */
    data object PlayPause : MediaViewerEvent

    /** The video goes on in picture-in-picture: the button beside its seek bar, or a swipe up. */
    data object PictureInPicture : MediaViewerEvent

    /**
     * A live photo of message [messageId] is pressed and held ([held]), or let go: its motion plays while held, muted,
     * and the still comes back once let go (board 25). Screen readers play and stop it through custom actions.
     */
    data class HoldLivePhoto(
        val messageId: Long,
        val held: Boolean,
    ) : MediaViewerEvent

    /** A tap hid the controls: the first time on this phone, a hint says how to bring them back. */
    data object ControlsHidden : MediaViewerEvent

    /** Stop the video streaming before its first frame (board 25): it then waits for a tap. */
    data object CancelStream : MediaViewerEvent

    /** −10 or +10 s: the video in the player moves [seconds] on (back where negative). */
    data class SeekBy(
        val seconds: Int,
    ) : MediaViewerEvent

    /** The mute button: videos play without sound, or with it again. */
    data class SetMuted(
        val muted: Boolean,
    ) : MediaViewerEvent

    /** Videos are to play at [speed] times their pace (one of [PlaybackSpeeds]): More's "Speed", or the speed chip. */
    data class SetSpeed(
        val speed: Float,
    ) : MediaViewerEvent

    /** The current video is to play from [fraction] (0–1) of its length. */
    data class Seek(
        val fraction: Float,
    ) : MediaViewerEvent

    /** Share was tapped: the current item's file goes to the share sheet, once it is downloaded. */
    data object Share : MediaViewerEvent

    /** Save was tapped: the current item's file is copied into the gallery, once it is downloaded. */
    data object Save : MediaViewerEvent

    /** Copy was chosen: the current photo goes to the clipboard, once it is downloaded. */
    data object Copy : MediaViewerEvent

    /** Delete was tapped: the confirmation shows. */
    data object Delete : MediaViewerEvent

    /** The confirmation was answered with Delete: for everyone if the user chose that ([forEveryone]). */
    data class DeleteConfirmed(
        val forEveryone: Boolean,
    ) : MediaViewerEvent

    /** The confirmation was cancelled. */
    data object DeleteDismissed : MediaViewerEvent

    /** "Show in chat" was chosen: the conversation opens at the current item's message. */
    data object ShowInChat : MediaViewerEvent

    /** Forward was tapped: the forward sheet opens for the current item's message. */
    data object Forward : MediaViewerEvent

    /** The rail's heart was tapped (Stage 7.0): the user's heart reaction on the current item goes on or off. */
    data object ToggleHeart : MediaViewerEvent

    /**
     * The rail's star was tapped (Stage 7.0): the current item (its whole album, where it has one) is forwarded
     * into Saved Messages, or the copies an earlier tap put there are deleted again.
     */
    data object ToggleFavorite : MediaViewerEvent

    /** The rail's comment button was tapped: the drawer opens and the current item's comments load. */
    data object OpenComments : MediaViewerEvent

    /** The comment drawer was closed. */
    data object CloseComments : MediaViewerEvent

    /** "Try again" in the comment drawer's error state ([MediaCommentsState.Failed]). */
    data object RetryComments : MediaViewerEvent

    /** A comment of [text] was sent from the drawer: it goes into the current item's thread, which then reloads. */
    data class SendComment(
        val text: String,
    ) : MediaViewerEvent

    /** The chrome switch was tapped: Douyin-style and the original bars trade places, and the choice is saved. */
    data object ToggleMediaStyle : MediaViewerEvent

    /** "Make a sticker" was chosen for the current photo, of file [fileId] (boards 14a, 14b). */
    data class MakeSticker(
        val fileId: Int,
    ) : MediaViewerEvent

    /**
     * The screen checked, after [MediaViewerEffect.CheckStoragePermission], whether the system wants the reason for
     * the storage permission shown first ([showRationale]).
     */
    data class StoragePermissionChecked(
        val showRationale: Boolean,
    ) : MediaViewerEvent

    /** The reason for the storage permission was answered: ask for it ([proceed]), or leave it. */
    data class StorageRationaleAnswered(
        val proceed: Boolean,
    ) : MediaViewerEvent

    /** The system's answer to the storage permission request ([MediaViewerEffect.RequestStoragePermission]). */
    data class StoragePermissionResult(
        val granted: Boolean,
    ) : MediaViewerEvent
}

/** One-off effects of [MediaViewerViewModel], handled by the screen once each. */
sealed interface MediaViewerEffect {
    /**
     * An explicit action failed (save, delete, favorite, comment): a snackbar shows the error. [source] is
     * the stage 7.5 toast guard's classification; the unclassified default never shows, and paging/prefetch
     * failures never emit this at all.
     */
    data class ShowError(
        val error: DomainError,
        val source: String = "unclassified",
    ) : MediaViewerEffect

    /** The video or GIF could not be played: a snackbar says so. */
    data object PlaybackFailed : MediaViewerEffect

    /** The video was handed to picture-in-picture: its window opens, and the viewer closes. */
    data object OpenPictureInPicture : MediaViewerEffect

    /**
     * Hand the downloaded file at [path] to the system's share sheet, as the type its extension names, else
     * [mimeType].
     */
    data class ShareFile(
        val path: String,
        val mimeType: String,
    ) : MediaViewerEffect {
        // The path ends in the file's name.
        override fun toString() = "ShareFile(mimeType=$mimeType, …)"
    }

    /** The file could not be shared (TDLib cannot download it): a snackbar says so. */
    data object ShareFailed : MediaViewerEffect

    /** The file is in the gallery: a snackbar says so. */
    data object SavedToGallery : MediaViewerEffect

    /** Put the downloaded photo at [path] on the clipboard, as the type its extension names, else [mimeType]. */
    data class CopyImage(
        val path: String,
        val mimeType: String,
    ) : MediaViewerEffect {
        // The path ends in the file's name.
        override fun toString() = "CopyImage(mimeType=$mimeType, …)"
    }

    /** The photo could not be copied (TDLib cannot download it): a snackbar says so. */
    data object CopyFailed : MediaViewerEffect

    /** Open the conversation of chat [chatId] at message [messageId]. */
    data class ShowInChat(
        val chatId: Long,
        val messageId: Long,
    ) : MediaViewerEffect

    /** Open the forward sheet for message [messageId] of chat [chatId]. */
    data class Forward(
        val chatId: Long,
        val messageId: Long,
    ) : MediaViewerEffect

    /** The user deleted the last item the viewer showed: it closes. */
    data object Close : MediaViewerEffect

    /** Open the sticker maker on the photo of file [fileId], in the viewer's place. */
    data class MakeSticker(
        val fileId: Int,
    ) : MediaViewerEffect

    /** The file could not be saved into the gallery: a snackbar says so. */
    data object SaveFailed : MediaViewerEffect

    /**
     * Android 8–9, saving needs the storage permission: check whether the system wants its reason shown first, and
     * tell [MediaViewerEvent.StoragePermissionChecked].
     */
    data object CheckStoragePermission : MediaViewerEffect

    /** Ask for the storage permission, and tell [MediaViewerEvent.StoragePermissionResult]. */
    data object RequestStoragePermission : MediaViewerEffect

    /** The storage permission was refused: a snackbar says saving needs it, and offers the app's settings. */
    data object StoragePermissionDenied : MediaViewerEffect
}

/**
 * Whether the current item is a video the player has started, which a swipe up hands to picture-in-picture. Not a
 * GIF, nor a video waiting for its play button (power saving) or for the screen: the player could not hand those
 * over, so a swipe up closes the viewer as a swipe down does.
 */
internal val MediaViewerUiState.Content?.playsVideo: Boolean
    get() =
        this != null &&
            playback?.messageId == current.messageId &&
            playback.canHandOff &&
            current.media is ViewerMedia.Clip

/** The action on the current item's file that [MediaViewerEvent.Share], `Save` and `Copy` ask for; null for others. */
internal val MediaViewerEvent.mediaAction: MediaAction?
    get() =
        when (this) {
            MediaViewerEvent.Share -> MediaAction.Share
            MediaViewerEvent.Save -> MediaAction.Save
            MediaViewerEvent.Copy -> MediaAction.Copy
            else -> null
        }
