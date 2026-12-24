package dev.kyralabs.pingogram.feature.media.ui

import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.Document
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.InteractionInfo
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.Photo
import dev.kyralabs.pingogram.core.domain.model.PhotoSize
import dev.kyralabs.pingogram.core.domain.model.Reaction
import dev.kyralabs.pingogram.core.domain.model.ReactionType
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.model.isViewableImage
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.text.UiText
import dev.kyralabs.pingogram.core.ui.text.fullName
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// How the viewer's items are made from the loaded messages: their media, sender and date.

/**
 * The item of this message, with its [sender] and [date] already put into words and its sender's avatar and chat
 * ([senderAvatarFileId], [senderChatId]) looked up; null for a message that holds no photo, video or GIF the viewer
 * shows (a photo without sizes, self-destructing media). A spoiler is hidden unless [revealed]. The counts the
 * Douyin-style rail shows (Stage 7.0) come from the message's interaction info: no info at all (a private chat, a
 * secret chat) leaves the view and forward counts unknown and the reply count null, as a message without a thread
 * has it.
 */
internal fun Message.toMediaItem(
    sender: UiText,
    date: String,
    revealed: Boolean,
    senderAvatarFileId: Int? = null,
    senderChatId: Long? = null,
    senderIsChat: Boolean = false,
    chatId: Long = 0,
    sourceTitle: String = "",
): MediaItem? {
    val media = content.toViewerMedia() ?: return null
    val heart = interactionInfo.heartReaction()
    return MediaItem(
        messageId = id,
        media = media,
        sender = sender,
        date = date,
        caption = content.caption,
        isHidden = content.hasSpoiler && !revealed,
        senderAvatarFileId = senderAvatarFileId,
        senderChatId = senderChatId,
        senderIsChat = senderIsChat,
        viewCount = interactionInfo?.viewCount,
        forwardCount = interactionInfo?.forwardCount,
        replyCount = interactionInfo?.replyCount,
        heartCount = heart?.totalCount ?: 0,
        heartChosen = heart?.isChosen ?: false,
        mediaAlbumId = mediaAlbumId,
        chatId = chatId,
        sourceTitle = sourceTitle,
    )
}

/** The ❤️ reaction among these, which the rail's heart counts and toggles; null where nobody added it. */
internal fun InteractionInfo?.heartReaction(): Reaction? =
    this?.reactions?.firstOrNull { reaction ->
        (reaction.type as? ReactionType.Emoji)?.emoji?.isHeartEmoji() == true
    }

/** The heart reaction's emoji as Telegram names it, without a variation selector. */
internal const val HEART_EMOJI = "❤"

/** Whether this emoji is the heart, with or without the variation selector some clients write it with. */
internal fun String.isHeartEmoji(): Boolean = removeSuffix(VARIATION_SELECTOR) == HEART_EMOJI

private const val VARIATION_SELECTOR = "\uFE0F"

/**
 * What the viewer shows of a photo, video or GIF, or of a picture sent as a file ([isViewableImage]: its file as the
 * photo's one size, [documentImageSize]); null for other content and for self-destructing media.
 */
internal fun MessageContent.toViewerMedia(): ViewerMedia? =
    when (this) {
        is MessageContent.Photo -> {
            largestPhotoSize(photo.sizes)?.takeUnless { isSecret }?.let { full ->
                ViewerMedia.Image(photo, full, motion)
            }
        }

        is MessageContent.Video -> {
            ViewerMedia.Clip(video).takeUnless { isSecret }
        }

        is MessageContent.Animation -> {
            ViewerMedia.Gif(animation).takeUnless { isSecret }
        }

        is MessageContent.Document -> {
            document.takeIf { it.isViewableImage }?.let { image ->
                val full = documentImageSize(image)
                ViewerMedia.Image(Photo(persistentListOf(full), image.minithumbnail), full)
            }
        }

        else -> {
            null
        }
    }

/**
 * The one size of a picture sent as a file: its file, in the shape of its thumbnail (TDLib gives a file no size of its
 * own), as large as the viewer ever decodes ([DOCUMENT_IMAGE_SIDE] on its longer side, which the window then caps).
 */
private fun documentImageSize(document: Document): PhotoSize {
    val thumbnail = checkNotNull(document.thumbnail)
    val longest = maxOf(thumbnail.width, thumbnail.height)
    return PhotoSize(
        type = DOCUMENT_SIZE_TYPE,
        width = thumbnail.width * DOCUMENT_IMAGE_SIDE / longest,
        height = thumbnail.height * DOCUMENT_IMAGE_SIDE / longest,
        file = document.file,
    )
}

/** The longer side a picture sent as a file is taken to have, in pixels: more than a window's with zoom room. */
private const val DOCUMENT_IMAGE_SIDE = 8192

/** Not one of Telegram's size letters: the document's own file. */
private const val DOCUMENT_SIZE_TYPE = "d"

/**
 * The files the viewer follows for this media: its full file, and a photo's other sizes, the largest of which on the
 * device shows while the full one loads, and a live photo's motion.
 */
internal val ViewerMedia.followedFileIds: List<Int>
    get() =
        when (this) {
            is ViewerMedia.Image -> photo.sizes.map { it.file.id } + listOfNotNull(motion?.file?.id)
            is ViewerMedia.Clip, is ViewerMedia.Gif -> listOf(fileId)
        }

/** What a comment says in the drawer (Stage 7.0): its text or caption, a sticker's emoji; empty for the rest. */
internal val MessageContent.commentText: String
    get() =
        when (this) {
            is MessageContent.Text -> text.text
            is MessageContent.Sticker -> sticker.emoji
            else -> caption.text
        }

/**
 * A picture of a comment's media for the drawer (Stage 7.0), small: a photo's smallest size, a video's, GIF's,
 * sticker's or document's thumbnail; null for a text comment and media without a thumbnail.
 */
internal val MessageContent.commentImageFileId: Int?
    get() =
        when (this) {
            is MessageContent.Photo -> photo.sizes.minByOrNull { it.width.toLong() * it.height }?.file?.id
            is MessageContent.Video -> video.thumbnail?.file?.id
            is MessageContent.Animation -> animation.thumbnail?.file?.id
            is MessageContent.Sticker -> sticker.thumbnail?.file?.id
            is MessageContent.Document -> document.thumbnail?.file?.id
            else -> null
        }

private val MessageContent.caption: FormattedText
    get() =
        when (this) {
            is MessageContent.Photo -> caption
            is MessageContent.Video -> caption
            is MessageContent.Animation -> caption
            is MessageContent.Document -> caption
            else -> FormattedText("", persistentListOf())
        }

private val MessageContent.hasSpoiler: Boolean
    get() =
        when (this) {
            is MessageContent.Photo -> hasSpoiler
            is MessageContent.Video -> hasSpoiler
            is MessageContent.Animation -> hasSpoiler
            else -> false
        }

/** The largest of [sizes], the one the viewer shows; null without sizes. */
internal fun largestPhotoSize(sizes: List<PhotoSize>): PhotoSize? = sizes.maxByOrNull { it.width.toLong() * it.height }

/**
 * Who sent a message, for the top bar and the rail: the full name of a user in [users], the title of a chat in
 * [senderChats] (a channel, a group's anonymous admins), or "Someone" while TDLib has not told.
 */
internal fun senderName(
    sender: MessageSender,
    users: Map<Long, User>,
    senderChats: Map<Long, Chat>,
): UiText =
    when (sender) {
        is MessageSender.User -> users[sender.userId]?.fullName()
        is MessageSender.Chat -> senderChats[sender.chatId]?.title?.let(UiText::Plain)
    } ?: UiText.resource(R.string.preview_someone)

/** The sender's avatar file, from [users] or [senderChats]; null where they have no photo or are not known yet. */
internal fun senderAvatarFileId(
    sender: MessageSender,
    users: Map<Long, User>,
    senderChats: Map<Long, Chat>,
): Int? =
    when (sender) {
        is MessageSender.User -> users[sender.userId]?.profilePhoto?.small?.id
        is MessageSender.Chat -> senderChats[sender.chatId]?.photo?.small?.id
    }

/**
 * The chat the rail's avatar opens for this sender: the sending chat itself, or the sender's private chat, whose id
 * is the user's (td_api.tl: "the identifier of a private chat with a user is equal to the user identifier").
 */
internal fun senderChatId(sender: MessageSender): Long =
    when (sender) {
        is MessageSender.User -> sender.userId
        is MessageSender.Chat -> sender.chatId
    }

/**
 * Maps the loaded messages of a [MediaWindow] to the viewer's items, with their senders' names and their dates in the
 * zone, the language and the 12- or 24-hour setting of the moment, read from [clock], [locale] and [timePatterns] at
 * each mapping: the formatter is made anew only when one of them changed.
 */
internal class MediaItemMapper(
    private val clock: WallClock,
    private val timePatterns: TimePatterns,
    private val locale: () -> Locale,
) {
    private var formatter: MediaDateFormatter? = null

    /** The items of [window]: spoilers hidden unless [revealed], senders named after [users] or [senderChats]. */
    fun map(
        window: MediaWindow,
        revealed: Set<Long>,
        users: Map<Long, User>,
        senderChats: Map<Long, Chat>,
    ): ImmutableList<MediaItem> {
        val formatter = formatter()
        val now = clock.now()
        return window.messages
            .mapNotNull { message ->
                message.toMediaItem(
                    sender = senderName(message.sender, users, senderChats),
                    date = formatter.format(message.date, now),
                    revealed = message.id in revealed,
                    senderAvatarFileId = senderAvatarFileId(message.sender, users, senderChats),
                    senderChatId = senderChatId(message.sender),
                    senderIsChat = message.sender is MessageSender.Chat,
                )
            }.toImmutableList()
    }

    /** The date of [epochSeconds] worded as an item's is, for a comment's date in the drawer (Stage 7.0). */
    fun formatDate(epochSeconds: Long): String = formatter().format(epochSeconds, clock.now())

    private fun formatter(): MediaDateFormatter {
        val zone = clock.zone()
        val locale = locale()
        val is24HourClock = timePatterns.is24HourClock()
        return formatter?.takeIf { it.isFor(zone, locale, is24HourClock) }
            ?: MediaDateFormatter(zone, locale, is24HourClock, timePatterns).also { formatter = it }
    }
}

/**
 * The dates of the viewer's items in [zone] and [locale], with the platform's patterns ([TimePatterns]): the day and
 * the time, "Oct 18, 9:41 AM" (or "18 Oct, 09:41" on the 24-hour clock), and the year too before this year. A pattern
 * java.time cannot read falls back to java.time's own localized style, as in the conversation.
 */
internal class MediaDateFormatter(
    val zone: ZoneId,
    val locale: Locale,
    val is24HourClock: Boolean,
    patterns: TimePatterns,
) {
    private val thisYear = patterns.formatter(if (is24HourClock) "MMMdHm" else "MMMdhm")
    private val otherYear = patterns.formatter(if (is24HourClock) "yMMMdHm" else "yMMMdhm")

    /** The date of [epochSeconds] (Unix time), with the year unless it is [now]'s. */
    fun format(
        epochSeconds: Long,
        now: Instant,
    ): String {
        val dateTime = Instant.ofEpochSecond(epochSeconds).atZone(zone)
        val formatter = if (dateTime.year == now.atZone(zone).year) thisYear else otherYear
        return formatter.format(dateTime)
    }

    /** Whether this formatter is the one for [zone], [locale] and the clock setting. */
    fun isFor(
        zone: ZoneId,
        locale: Locale,
        is24HourClock: Boolean,
    ): Boolean = this.zone == zone && this.locale == locale && this.is24HourClock == is24HourClock

    private fun TimePatterns.formatter(skeleton: String): DateTimeFormatter =
        try {
            DateTimeFormatter.ofPattern(bestPattern(locale, skeleton), locale)
        } catch (_: IllegalArgumentException) {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
        }
}
