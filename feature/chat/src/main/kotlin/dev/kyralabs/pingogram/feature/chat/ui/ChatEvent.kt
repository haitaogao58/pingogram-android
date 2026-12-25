package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.DeviceLocation
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.ui.text.MentionTarget
import dev.kyralabs.pingogram.feature.chat.ui.composer.ContentGrant
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReceivedRoute
import dev.kyralabs.pingogram.feature.chat.ui.keyword.KeywordShown

/** What the user and the screen's lifecycle do on the conversation screen, sent to [ChatViewModel.onEvent]. */
sealed interface ChatEvent {
    /** The screen is started (visible): the chat is opened in TDLib until [Stopped]. */
    data object Started : ChatEvent

    /** The screen is stopped, or left: the chat is closed in TDLib. */
    data object Stopped : ChatEvent

    /**
     * Whether the list shows its oldest loaded message or is within about a page of it; reported on every change,
     * and false when the list leaves the screen. While true, older messages load, page after page, until the start.
     */
    data class NearOldestChanged(
        val isNearOldest: Boolean,
    ) : ChatEvent

    /**
     * Whether the list shows its newest loaded message or is within about a page of it; reported on every change, and
     * false when the list leaves the screen. While true, and the items do not reach the chat's newest message, newer
     * messages load, page after page.
     */
    data class NearNewestChanged(
        val isNearNewest: Boolean,
    ) : ChatEvent

    /**
     * Show the chat's newest message: the jump button, or a message sent while the list shows older messages that do
     * not reach it. The newest messages load in place of the loaded ones, and the list goes to them.
     */
    data object ShowNewest : ChatEvent

    /**
     * Show the oldest unread message that mentions the user (the "Jump to mention",
     * `docs/DESIGN_SYSTEM.md` §13.5); showing it reads it.
     */
    data object JumpToMention : ChatEvent

    /** Mute the chat forever, or unmute it (the channel top bar, §13.5). */
    data class SetMuted(
        val isMuted: Boolean,
    ) : ChatEvent

    /**
     * The messages the list shows now, wholly or in part, by id (every item of an album); reported whenever that
     * changes, and empty when the list leaves the screen. They go to TDLib as viewed, which reads them.
     */
    data class MessagesVisible(
        val messageIds: Set<Long>,
    ) : ChatEvent

    /**
     * The reply quote of a bubble was tapped: show the replied message [messageId] of this chat, loading the messages
     * around it if needed.
     */
    data class OpenReply(
        val messageId: Long,
    ) : ChatEvent

    /**
     * The keyword match bar shows [match] (board 30), whose words its bubble marks; null once there is no bar.
     */
    data class KeywordMatchShown(
        val match: KeywordShown?,
    ) : ChatEvent

    /** "Try again" after finding the chat or loading messages failed. */
    data object Retry : ChatEvent

    /** The composer's "Join" in a public group or channel the user is not in (`REQUIREMENTS.md` FR-P5). */
    data object JoinChat : ChatEvent

    /** A bubble's "12 comments" or "3 replies" was tapped: open the thread of message [messageId] of this chat. */
    data class OpenThread(
        val messageId: Long,
    ) : ChatEvent

    /** A hidden spoiler in message [messageId] was tapped: every spoiler of its text shows. */
    data class RevealSpoilers(
        val messageId: Long,
    ) : ChatEvent

    /**
     * The bubble of message [messageId] was tapped where nothing else takes the tap: its time and state show, or hide
     * again, where its group shows them on its last bubble only.
     */
    data class ToggleTime(
        val messageId: Long,
    ) : ChatEvent

    /**
     * The photo, video, GIF or video message [messageId] (an album's item, by its own message) was tapped: a photo,
     * video or GIF opens in the media viewer ([ChatEffect.OpenMedia]). Video messages and self-destructing media do not
     * open there.
     */
    data class OpenMedia(
        val messageId: Long,
    ) : ChatEvent

    /** Download the file [fileId] of a document, at visible priority. */
    data class DownloadFile(
        val fileId: Int,
    ) : ChatEvent

    /** Stop downloading the file [fileId]; what was downloaded stays. */
    data class CancelDownload(
        val fileId: Int,
    ) : ChatEvent

    /** The downloaded document [fileId] of message [messageId] was tapped, to open it with another app. */
    data class OpenFile(
        val messageId: Long,
        val fileId: Int,
    ) : ChatEvent

    /** The location or venue of message [messageId] was tapped, to show it in a maps app. */
    data class OpenLocation(
        val messageId: Long,
    ) : ChatEvent

    /** The profile of user [userId] was asked for: the chat's title, a sender's avatar or name. */
    data class OpenProfile(
        val userId: Long,
    ) : ChatEvent

    /** A forwarded message's "Forwarded from …" was tapped: open where it comes from ([ForwardSource]). */
    data class OpenForwardSource(
        val source: ForwardSource,
    ) : ChatEvent

    /** A chat a message names was tapped (a giveaway's participating channel): open it. */
    data class OpenChat(
        val chatId: Long,
    ) : ChatEvent

    /** "Update Pingogram" on a message this version cannot show: open the latest release's page. */
    data object OpenUpdatePage : ChatEvent

    /** The action bar's "Report": the report sheet for the whole chat, without messages. */
    data object ReportChat : ChatEvent

    /** A mention in a message was tapped: open the profile, or the group or channel, it names. */
    data class OpenMention(
        val target: MentionTarget,
    ) : ChatEvent

    /**
     * The play button of the voice message or song [messageId], or the round video message, whose file is [fileId], was
     * tapped: it plays, or pauses, downloading the file first if it is not on the device.
     */
    data class PlayPause(
        val messageId: Long,
        val fileId: Int,
    ) : ChatEvent

    /**
     * The speed chip of the voice or round video message in the player was tapped: speech plays at the next speed, now
     * and from now on.
     */
    data object ChangePlaybackSpeed : ChatEvent

    /**
     * The voice message or song [messageId] is to play from [fraction] (0–1) of its length: the one in the player
     * moves there, another one starts there.
     */
    data class Seek(
        val messageId: Long,
        val fraction: Float,
    ) : ChatEvent

    /** Send the composer's text as [options] say: now, without sound, or at a time. */
    data class Send(
        val options: SendOptions = SendOptions(),
    ) : ChatEvent

    /** The composer's text field gained or lost the focus; a draft from another device only fills it unfocused. */
    data class ComposerFocusChanged(
        val isFocused: Boolean,
    ) : ChatEvent

    // The attach menu (REQUIREMENTS.md FR-C5). Pickers return content URIs, readable while their grant lasts.

    /** Photos and videos picked in the Photo Picker, by their URIs: they open in the preview, being prepared. */
    data class AttachMedia(
        val uris: List<String>,
    ) : ChatEvent {
        override fun toString() = "AttachMedia(${uris.size})"
    }

    /** Files picked in the document picker, by their URIs: they open in the preview as documents. */
    data class AttachFiles(
        val uris: List<String>,
    ) : ChatEvent {
        override fun toString() = "AttachFiles(${uris.size})"
    }

    /**
     * Files the keyboard inserted into the composer's field, by their URIs, readable while [grant] holds, which is
     * released once they are copied: a possible sticker ([ReceivedRoute.Sticker]) is sent at once if its image has
     * transparent pixels; anything else opens in the preview as [isMedia] says, as pasted files do.
     */
    data class KeyboardFiles(
        val uris: List<String>,
        val isMedia: Boolean,
        val route: ReceivedRoute,
        val grant: ContentGrant?,
    ) : ChatEvent {
        override fun toString() = "KeyboardFiles(${uris.size}, $route)"
    }

    /** "Camera" in the attach menu: a file for the photo is made, then the camera app opens. */
    data object TakePhoto : ChatEvent

    /** The camera app returned, with a photo if [taken]: it joins the preview. */
    data class PhotoTaken(
        val taken: Boolean,
    ) : ChatEvent

    /** A phone number picked in the contact picker, at [uri]: it is sent as a contact. */
    data class AttachContact(
        val uri: String,
    ) : ChatEvent {
        override fun toString() = "AttachContact(…)"
    }

    /** The "Location" sheet's send button: [location], the device's, is sent as [options] say. */
    data class SendLocation(
        val location: DeviceLocation,
        val options: SendOptions = SendOptions(),
    ) : ChatEvent

    /** A sticker tapped in the composer's sticker panel: [sticker] is sent at once, with the composer's reply. */
    data class SendSticker(
        val sticker: Sticker,
    ) : ChatEvent

    /**
     * "Wave" on a member's join message (`docs/DESIGN_SYSTEM.md` §13.6): one of Telegram's
     * greeting stickers goes out at once, replying to that message ([messageId]).
     */
    data class Wave(
        val messageId: Long,
    ) : ChatEvent

    /**
     * A GIF tapped in the composer's GIF tab: [animation] is sent at once, with the composer's reply and its text as
     * the caption, above the GIF with [captionAbove].
     */
    data class SendAnimation(
        val animation: Animation,
        val captionAbove: Boolean = false,
    ) : ChatEvent

    /** The attach preview's "Send without compression": its photos and videos go as files, or compressed. */
    data class SetOriginalQuality(
        val original: Boolean,
    ) : ChatEvent

    /** The remove button of item [key] of the preview. */
    data class RemoveAttachment(
        val key: Long,
    ) : ChatEvent

    /** The preview was dismissed: nothing is sent. */
    data object DismissAttachments : ChatEvent

    /** Send the preview's items with their caption as [options] say. */
    data class SendAttachments(
        val options: SendOptions = SendOptions(),
    ) : ChatEvent

    /** "Poll" in the attach menu: the form of a new poll opens. */
    data object OpenPoll : ChatEvent

    /** The poll form was dismissed: nothing is sent, the form empties. */
    data object DismissPoll : ChatEvent

    /** Send the poll of the form as [options] say. */
    data class SendPoll(
        val options: SendOptions = SendOptions(),
    ) : ChatEvent

    /** The photo picker gave [uri] for the poll form's photo. */
    data class PickPollPhoto(
        val uri: String,
    ) : ChatEvent

    /** The poll form's photo was taken away. */
    data object RemovePollPhoto : ChatEvent

    /** "Checklist" in the attach menu: the form of a new checklist opens. */
    data object OpenChecklist : ChatEvent

    /** The checklist form was dismissed: nothing is sent, the form empties. */
    data object DismissChecklist : ChatEvent

    /** Send the checklist of the form as [options] say. */
    data class SendChecklist(
        val options: SendOptions = SendOptions(),
    ) : ChatEvent

    /** The cancel button on the upload of messages [messageIds], still being sent: they are deleted. */
    data class CancelUpload(
        val messageIds: List<Long>,
    ) : ChatEvent

    // Message actions (REQUIREMENTS.md FR-C6, FR-C7). Each closes the actions sheet, and does nothing where TDLib does
    // not allow it (any more).

    /** Message [messageId] was long-pressed, or a screen reader asked for its actions: open the actions sheet. */
    data class ShowMessageActions(
        val messageId: Long,
    ) : ChatEvent

    /**
     * The "+N" badge on message [messageId]'s bubble, or a screen reader's action for it: open the actions sheet at
     * its reactions picker, which shows every reaction of the message.
     */
    data class ShowAllReactions(
        val messageId: Long,
    ) : ChatEvent

    /**
     * "Seen by" ([reactions] false) or "Reactions" in a group message [messageId]'s actions: open the sheet of who saw
     * it and who reacted to it, at that list, if TDLib still allows it.
     */
    data class ShowInteractions(
        val messageId: Long,
        val reactions: Boolean,
    ) : ChatEvent

    /** The button at the end of the actions sheet's quick reactions: the sheet shows the reactions picker. */
    data object ExpandReactions : ChatEvent

    /** The reactions picker's back button: the sheet shows the quick reactions and the actions again. */
    data object CollapseReactions : ChatEvent

    /** The actions sheet was dismissed without an action. */
    data object DismissMessageActions : ChatEvent

    /** Reply to message [messageId]: the composer shows it in its reply bar. */
    data class Reply(
        val messageId: Long,
    ) : ChatEvent

    /** The reply bar's close button: the next message replies to nothing. */
    data object CancelReply : ChatEvent

    /** Copy the text or caption of message [messageId] to the clipboard, as plain text. */
    data class Copy(
        val messageId: Long,
    ) : ChatEvent

    /** A sticker of set [setId] tapped in a message: the set's sheet opens, without the message's actions. */
    data class OpenStickerSet(
        val setId: Long,
    ) : ChatEvent

    /** "View sticker set" on message [messageId]: the sheet of its sticker's set opens. */
    data class ShowStickerSet(
        val messageId: Long,
    ) : ChatEvent

    /** Edit message [messageId]: its text or caption fills the composer, which sends the edit instead of a message. */
    data class Edit(
        val messageId: Long,
    ) : ChatEvent

    /** The edit bar's close button: the composer gets back what it held before editing. */
    data object CancelEdit : ChatEvent

    /** Pin message [messageId]: for the user alone if [onlyForSelf] (private chats), else for everyone. */
    data class Pin(
        val messageId: Long,
        val onlyForSelf: Boolean = false,
    ) : ChatEvent

    data class Unpin(
        val messageId: Long,
    ) : ChatEvent

    /** Delete message [messageId], an album's every item: asks first ([ChatUiState.deleteDialog]). */
    data class Delete(
        val messageId: Long,
    ) : ChatEvent

    /** The delete confirmation's button, with whether its check box asks to delete for everyone too. */
    data class ConfirmDelete(
        val forEveryone: Boolean,
    ) : ChatEvent

    /** The delete confirmation was dismissed: nothing is deleted. */
    data object DismissDelete : ChatEvent

    /** The pinned page's jump button beside message [messageId]: the conversation shows it (never sent there). */
    data class JumpToMessage(
        val messageId: Long,
    ) : ChatEvent

    /**
     * Forward message [messageId], an album's every item: the forward sheet opens with the chats it can go to
     * ([ChatViewModel.forwardSheet]).
     */
    data class Forward(
        val messageId: Long,
    ) : ChatEvent

    /** Show the full file name of message [messageId] in a dialog (stage 7.7); named files and songs only. */
    data class ShowFileName(
        val messageId: Long,
    ) : ChatEvent

    /** Edit how message [messageId]'s sender looks on this device only (stage 9.6). */
    data class EditLocalIdentity(
        val messageId: Long,
    ) : ChatEvent

    /** Rewrite what message [messageId] says on this device only (stage 9.7). */
    data class EditLocalMessageText(
        val messageId: Long,
    ) : ChatEvent

    /**
     * A pull past the newest message of a read channel or forum topic, or a screen reader's action, asks to open
     * [next], the next unread channel or topic ([ChatViewModel.nextChannel]), in this one's place.
     */
    data class OpenNextChannel(
        val next: NextChannel,
    ) : ChatEvent

    /** Send the failed message [messageId] again (an album's failed items). */
    data class Resend(
        val messageId: Long,
    ) : ChatEvent

    /**
     * A reaction chip of message [messageId], or a reaction of its actions sheet (quick row or picker), was tapped: the
     * user's reaction [label] goes on the message, or comes off it if they had added it.
     */
    data class ToggleReaction(
        val messageId: Long,
        val label: ReactionLabel,
    ) : ChatEvent
}
