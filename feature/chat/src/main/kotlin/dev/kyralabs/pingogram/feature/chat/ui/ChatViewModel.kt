package dev.kyralabs.pingogram.feature.chat.ui

import android.os.SystemClock
import android.view.Surface
import androidx.camera.core.SurfaceRequest
import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.AppInfo
import dev.kyralabs.pingogram.core.domain.model.BasicGroup
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.CustomEmoji
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageTopic
import dev.kyralabs.pingogram.core.domain.model.SecretChat
import dev.kyralabs.pingogram.core.domain.model.SenderAction
import dev.kyralabs.pingogram.core.domain.model.Supergroup
import dev.kyralabs.pingogram.core.domain.model.TextFindings
import dev.kyralabs.pingogram.core.domain.model.isRichMediaId
import dev.kyralabs.pingogram.core.domain.model.isViewableImage
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.core.domain.repository.AutoDownloadPolicy
import dev.kyralabs.pingogram.core.domain.repository.BotButtonRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatActionRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatJoinRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatLockRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.ChecklistRepository
import dev.kyralabs.pingogram.core.domain.repository.ComposerSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.CustomEmojiRepository
import dev.kyralabs.pingogram.core.domain.repository.DeviceTextFinder
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.GiveawayRepository
import dev.kyralabs.pingogram.core.domain.repository.GroupRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.PollRepository
import dev.kyralabs.pingogram.core.domain.repository.ScheduledMessageRepository
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import dev.kyralabs.pingogram.core.domain.repository.SecretChatRepository
import dev.kyralabs.pingogram.core.domain.repository.SendAsRepository
import dev.kyralabs.pingogram.core.domain.repository.SharedStorageRepository
import dev.kyralabs.pingogram.core.domain.repository.SponsoredMessageRepository
import dev.kyralabs.pingogram.core.domain.repository.TypingStatusRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.domain.repository.VoiceNoteRepository
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.core.ui.trace.OpenChatTrace
import dev.kyralabs.pingogram.core.ui.trace.tracedUntilFirstValue
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.attach.ChatAttachments
import dev.kyralabs.pingogram.feature.chat.ui.attach.ChecklistEditor
import dev.kyralabs.pingogram.feature.chat.ui.attach.PollEditor
import dev.kyralabs.pingogram.feature.chat.ui.attach.PollSheet
import dev.kyralabs.pingogram.feature.chat.ui.attach.PreviewDraft
import dev.kyralabs.pingogram.feature.chat.ui.attach.attachOptions
import dev.kyralabs.pingogram.feature.chat.ui.attach.isChannel
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotCommandsSheet
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotStartInbox
import dev.kyralabs.pingogram.feature.chat.ui.bot.ChatBotCommands
import dev.kyralabs.pingogram.feature.chat.ui.bot.CommandSuggestions
import dev.kyralabs.pingogram.feature.chat.ui.bot.SlashSources
import dev.kyralabs.pingogram.feature.chat.ui.bot.withBots
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotButtonDialog
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotKeyboardDialog
import dev.kyralabs.pingogram.feature.chat.ui.bots.BotReplyUiState
import dev.kyralabs.pingogram.feature.chat.ui.bots.ChatBotButtons
import dev.kyralabs.pingogram.feature.chat.ui.bots.ChatBotKeyboard
import dev.kyralabs.pingogram.feature.chat.ui.bots.KeyboardShareSheet
import dev.kyralabs.pingogram.feature.chat.ui.bots.SwitchInlineSheet
import dev.kyralabs.pingogram.feature.chat.ui.bots.withPendingButtons
import dev.kyralabs.pingogram.feature.chat.ui.checklist.ChecklistSheet
import dev.kyralabs.pingogram.feature.chat.ui.checklist.withChecklists
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerBar
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerMode
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerTargets
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerUiState
import dev.kyralabs.pingogram.feature.chat.ui.composer.composerState
import dev.kyralabs.pingogram.feature.chat.ui.content.opensInViewer
import dev.kyralabs.pingogram.feature.chat.ui.dates.DateTimeSheet
import dev.kyralabs.pingogram.feature.chat.ui.directmessages.messageChannelButton
import dev.kyralabs.pingogram.feature.chat.ui.directmessages.withMessageChannel
import dev.kyralabs.pingogram.feature.chat.ui.forward.ChatForwarding
import dev.kyralabs.pingogram.feature.chat.ui.forward.ForwardSheet
import dev.kyralabs.pingogram.feature.chat.ui.forward.TargetPreferences
import dev.kyralabs.pingogram.feature.chat.ui.giveaway.GiveawayInfoSheet
import dev.kyralabs.pingogram.feature.chat.ui.inline.ChatInlineBots
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineBotRepositories
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineBotUiState
import dev.kyralabs.pingogram.feature.chat.ui.inline.InlineLocationSheet
import dev.kyralabs.pingogram.feature.chat.ui.keyword.KeywordShown
import dev.kyralabs.pingogram.feature.chat.ui.keyword.withKeywordMatch
import dev.kyralabs.pingogram.feature.chat.ui.pinned.PinnedFollowUp
import dev.kyralabs.pingogram.feature.chat.ui.poll.ChatPolls
import dev.kyralabs.pingogram.feature.chat.ui.poll.PollVotersSheet
import dev.kyralabs.pingogram.feature.chat.ui.poll.StopPollDialog
import dev.kyralabs.pingogram.feature.chat.ui.poll.withPollAdding
import dev.kyralabs.pingogram.feature.chat.ui.poll.withPollChoices
import dev.kyralabs.pingogram.feature.chat.ui.reply.ChatMediaReplacement
import dev.kyralabs.pingogram.feature.chat.ui.reply.ChatReplyElsewhere
import dev.kyralabs.pingogram.feature.chat.ui.reply.ReplyChatsSheet
import dev.kyralabs.pingogram.feature.chat.ui.rich.richMediaToOpen
import dev.kyralabs.pingogram.feature.chat.ui.rich.withRichMessages
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.ChatScheduledMessages
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.nextText
import dev.kyralabs.pingogram.feature.chat.ui.search.ChatSearch
import dev.kyralabs.pingogram.feature.chat.ui.search.ChatSearchRepositories
import dev.kyralabs.pingogram.feature.chat.ui.search.ChatSearchUiState
import dev.kyralabs.pingogram.feature.chat.ui.search.SenderSheet
import dev.kyralabs.pingogram.feature.chat.ui.search.withSearchMatch
import dev.kyralabs.pingogram.feature.chat.ui.secret.ChatSecretChat
import dev.kyralabs.pingogram.feature.chat.ui.secret.SecretChatSheet
import dev.kyralabs.pingogram.feature.chat.ui.sendas.ChatSendAs
import dev.kyralabs.pingogram.feature.chat.ui.sendas.SendAsChoice
import dev.kyralabs.pingogram.feature.chat.ui.sendas.SendAsSheet
import dev.kyralabs.pingogram.feature.chat.ui.share.ChatShares
import dev.kyralabs.pingogram.feature.chat.ui.share.ShareInbox
import dev.kyralabs.pingogram.feature.chat.ui.thread.ChatThread
import dev.kyralabs.pingogram.feature.chat.ui.thread.ThreadState
import dev.kyralabs.pingogram.feature.chat.ui.thread.composer
import dev.kyralabs.pingogram.feature.chat.ui.thread.header
import dev.kyralabs.pingogram.feature.chat.ui.thread.inThread
import dev.kyralabs.pingogram.feature.chat.ui.transcription.TranscriptionRepositories
import dev.kyralabs.pingogram.feature.chat.ui.transcription.withTranscripts
import dev.kyralabs.pingogram.feature.chat.ui.translation.ChatTranslation
import dev.kyralabs.pingogram.feature.chat.ui.translation.TranslationRepositories
import dev.kyralabs.pingogram.feature.chat.ui.translation.withSummaries
import dev.kyralabs.pingogram.feature.chat.ui.translation.withTranslations
import dev.kyralabs.pingogram.feature.chat.ui.videonote.VideoNoteRecording
import dev.kyralabs.pingogram.feature.chat.ui.voice.ChatRecorder
import dev.kyralabs.pingogram.feature.chat.ui.voice.RecordModeUiState
import dev.kyralabs.pingogram.feature.chat.ui.voice.VoiceRecorder
import dev.kyralabs.pingogram.feature.chat.ui.voice.VoiceRecordingUiState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.TimeUnit.SECONDS

/**
 * The conversation of chat [chatId] (`REQUIREMENTS.md` FR-C1–C3, FR-C5, FR-C8) as [uiState], and the text of its
 * composer as [composerText]. Events come in through [onEvent].
 *
 * - **State**: one `combine` of the chat, its history, the users and the chats the messages name, the replied messages
 *   fetched for it, the basic group or supergroup of a group or channel, what people are doing in it, the minute
 *   ([WallClock.minutes], for "last seen" and "Today"), and the paging state. Items are mapped on [dispatcher] by a
 *   [ChatItemMapper], which reuses items whose message did not change. It runs while the screen collects, and 5 s
 *   after, so a rotation does not restart it.
 * - **The chat** comes from [ChatRepository.chat], or from [ChatRepository.getChat] while TDLib has not announced it:
 *   [ChatContent.NotFound] for a chat TDLib does not know, [ChatContent.Error] with a retry for other failures.
 * - **Opening, paging and jumps** ([ChatWindow]): the conversation opens around the message search found
 *   ([initialMessageId]), else around the first unread message, else at the newest page, and shows nothing until those
 *   are loaded, so it never shows the newest messages first and then jumps; the list goes where the content's
 *   [ListAnchor] says. Older and newer pages load near the ends ([ChatEvent.NearOldestChanged],
 *   [ChatEvent.NearNewestChanged]); a tapped quote ([ChatEvent.OpenReply]) and the jump to the newest message
 *   ([ChatEvent.ShowNewest]) load the messages around their message when it is not loaded. The newest message the list
 *   shows is kept in the [SavedStateHandle], which the conversation opens around after process death.
 * - **Replies** whose replied message is not loaded fetch it once ([MessageRepository.repliedMessage]); the quote
 *   shows that it loads, or that the message was deleted.
 * - **Unread divider**: before the first incoming message after the last one read when the chat was first shown
 *   (`lastReadInboxMessageId`, if anything was unread), kept in the [SavedStateHandle], so it stays where it was
 *   while the screen lives, also across process death, whatever arrives or is read meanwhile.
 * - **Open and close**: [ChatEvent.Started] opens the chat in TDLib and [ChatEvent.Stopped] closes it, from the
 *   screen's lifecycle (started and stopped, or left), each once per change. They are sent before [onEvent] returns,
 *   so a close sent as the screen leaves is not lost with the view model's scope.
 * - **Read** ([MessageViews]): the messages the screen shows ([ChatEvent.MessagesVisible]) go to TDLib as viewed while
 *   the chat is open, which reads them; [Chat.unreadCount], the jump button's badge, follows.
 * - **Times** follow the zone, the language and the 12- or 24-hour setting ([TimePatterns]), checked at every emission.
 *   A group of messages shows its time on its last bubble; a bubble tapped shows its own ([ChatEvent.ToggleTime]).
 * - **Files** ([ChatFiles]): the files of the loaded voice messages, songs and documents are followed through
 *   [FileRepository.observe] into [transfers], on [dispatcher], for as long as they are loaded. Documents
 *   download and cancel on request. Failures go out as [ChatEffect.ShowError] snackbars.
 * - **Automatic download** ([ChatAutoDownloads], `docs/PERFORMANCE.md` §7): under the rules of the current network
 *   ([AutoDownloadPolicy]), the files of the messages on screen download by themselves, and photos download in their
 *   bubbles or wait for a tap on their download button ([ChatUiState.mediaDownloads]).
 * - **Custom emoji** ([ChatCustomEmoji]): those of the messages on screen and of the composer's text are loaded, for
 *   the bubbles, reactions and composer to draw ([customEmoji], kept out of [uiState] like the forward sheet).
 * - **Playback** ([ScreenPlayback]): voice messages and songs play one at a time in the app ([ChatPlayback]),
 *   downloading their file first if needed, into [ChatUiState.playback]; the position moves in snapshot state, so it
 *   re-emits nothing. Stopping the screen pauses what it played, and leaving it stops that.
 * - **Composer** ([ChatComposer]): shown where the user can write ([composerState], from the chat's permissions and the
 *   user's membership), it sends the text ([ChatEvent.Send]) and keeps the chat's draft in step with it: filled from
 *   the draft, saved a second after typing stops and when the screen stops, kept across process death. It replies and
 *   edits too, with a bar for the message ([composerBar]), fetched by [ComposerTargets] when it is not loaded.
 * - **Message actions** ([ChatMessageActions]): the actions sheet of a long-pressed message, with what TDLib allows for
 *   it ([MessageActionRepository.properties]) and its quick reactions; replying, copying, editing, pinning, deleting
 *   (after a confirmation), sending again and toggling reactions; and the [ChatUiState.shortcuts] screen readers get.
 * - **Replies and links**: a quote reply from the lifted message's text selection ([ReplyEvent.Quote]), a reply in
 *   another chat ([ChatReplyElsewhere], its chat picker [replyChatsSheet] kept out of [uiState], and the replies other
 *   conversations hand to this one), a message's link ([ReplyEvent.CopyLink]), and replacing the media of the message
 *   being edited ([ChatMediaReplacement]).
 * - **Forwarding** ([ChatForwarding]): the forward sheet ([forwardSheet], kept out of [uiState] so the chats it lists
 *   do not recompose the conversation), with its comment ([forwardComment]), and forwarding to the picked chats.
 * - **Selection mode** ([ChatSelection], [ChatUiState.selection]): the selected messages, kept across process death,
 *   and the selection toolbar's actions (copying them with their senders and times, forwarding, reporting and deleting
 *   them all); it ends once they are copied, forwarded, reported or deleted.
 * - **Reporting** ([ChatReporting], [ChatUiState.report]) a message or the selected ones, with the reasons Telegram
 *   asks for and a comment ([reportComment]); **saving** a message's files to Downloads ([ChatSaving]).
 * - **Attach menu** ([ChatAttachments]): what the composer's attach button offers in this chat
 *   ([ComposerUiState.Available.attachOptions]); picked photos, videos and files in a preview
 *   ([ChatUiState.attachPreview]) with its caption ([attachCaption]), a photo from the camera, a contact, the device's
 *   location (found by the sheet's own `ShareLocationViewModel`) and a poll ([ChatUiState.poll], [pollEditor]), each
 *   taking the composer's reply along. The uploads of the messages being sent
 *   ([transfers]) come from [FileRepository.observeUpload], and can be cancelled.
 * - **Shared into the chat** ([ChatShares], `REQUIREMENTS.md` FR-N2, direct share): what another app shared to this
 *   chat, through a Direct Share target or the share sheet, goes into the composer once the conversation is on screen,
 *   a text into the field, files into the attach preview; the user sends it.
 * - **Voice and video messages** ([ChatRecorder]): held, locked, paused, sent or cancelled from the composer's record
 *   button on the [VoiceRecorder], or on the camera's `VideoNoteRecorder` once a tap switched the button to round video
 *   messages ([videoNotes], `docs/adr/0032-round-video-messages.md`), as [voiceRecording], [recordMode] and the
 *   camera's [videoNotePreview] (kept out of [uiState], like the forward sheet, as only the composer shows them);
 *   recording stops what plays, the screen stopping locks and pauses a voice recording and ends a video recording,
 *   and clearing the view model throws it away.
 * - **Secret chats** ([ChatSecretChat], `REQUIREMENTS.md` FR-E1): the secret chat's state in the header and the
 *   composer (none while it waits for the other user or after it ended), and the sheets of its top bar's actions
 *   ([secretChatSheet], kept out of [uiState] like the forward sheet): the self-destruct timer and the encryption key.
 * - **Bots' buttons** ([ChatBotButtons]): what a tap on a button under a bot's message does (callbacks, links,
 *   logins, inline queries, copying, profiles), the progress of the buttons that wait in their bubbles, and the
 *   alerts, questions and chat picker that follow ([botButtonDialog], [switchInlineSheet], kept out of [uiState]).
 * - **Bots' keyboards** ([ChatBotKeyboard]): the keyboard in effect in the chat, for the composer ([botReply]), what
 *   its buttons send or share (the phone number after a question, [botKeyboardDialog]; the location and a poll through
 *   the attach menu's sheets; users or a chat through a picker, [keyboardShareSheet]), and a bot's request for a
 *   reply, all kept out of [uiState].
 * - **Send-as** ([ChatSendAs]): who new messages go out as in a group or channel where the user can choose, as the
 *   composer's avatar ([ComposerUiState.Available.sendAs]), and the picker that changes it ([sendAsSheet], kept out of
 *   [uiState] like the forward sheet).
 * - **Bots** ([ChatBotCommands], `REQUIREMENTS.md` FR-C5): the commands of the chat's bots, in their sheet
 *   ([botCommandsSheet]) and as suggestions while a command is typed ([commandSuggestions]), both kept out of [uiState]
 *   like the forward sheet; a bot's menu button; and in a private chat with a bot its description while the chat is
 *   empty ([ChatUiState.botIntro]) and "Start" ([ComposerUiState.BotStart]), also after a start link.
 * - **Inline bots** ([ChatInlineBots], "@gif cats"): while the field starts with an inline bot's username, its results
 *   above the composer ([inlineResults], kept out of [uiState] like the suggestions), paged, sent with the composer's
 *   reply; the question whether to share the location with a bot that asks for it ([inlineLocationSheet]).
 * - **Forum topics** ([ChatThread], `REQUIREMENTS.md` FR-C9): with a [topic], the conversation is that topic's: its
 *   history, what is sent goes into it, its name in the header, its unread state, and its pins.
 * - **Pinned messages** ([ChatPinnedMessages], `REQUIREMENTS.md` FR-C9): the bar over the messages
 *   ([ChatUiState.pinnedBar]), cycling through them as its taps show each in the list, closing (unpinning or hiding),
 *   and the page of them all (`PinnedMessagesRoute`, opened through [ChatEffect.OpenPinnedMessages]).
 * - **Translation** ([ChatTranslation], `REQUIREMENTS.md` FR-C3): a message's "Translate" and "Show original", the
 *   translations in place of the bubbles' texts (copied only into the bubbles they change), and the translate bar
 *   ([ChatUiState.translateBar]) where Telegram suggests translating the chat, which translates the messages on screen.
 * - **Scheduled messages** ([ChatScheduledMessages], `REQUIREMENTS.md` FR-C5): where the chat holds messages the user
 *   scheduled, how many, for the bar over the messages ([ChatUiState.scheduledBar]), which opens their list.
 * - **Search in the chat** ([ChatSearch], `REQUIREMENTS.md` §5.9): the query, sender and results of the search, for
 *   its bars ([searchState], kept out of [uiState] like the forward sheet), the result shown in the list as a tapped
 *   quote's message, marking the query's words ([ChatItem.Bubble.searchMatch]), the members' sheet
 *   ([searchSenderSheet]) and the jump to a day.
 * - **Polls** ([ChatPolls], `REQUIREMENTS.md` FR-C4): voting (the answers checked before "Vote" copied into their
 *   bubbles only), taking a vote back and stopping a poll from the message actions, the question before a stop
 *   ([stopPollDialog]) and the voters' sheet ([pollVotersSheet]), both kept out of [uiState] like the forward sheet.
 * - **Sponsored messages** ([ChatSponsoredMessages]) of a channel or a chat with a bot (`REQUIREMENTS.md` §2): loaded
 *   once ([SponsoredMessageRepository]), placed among the items where they reach the chat's newest message, viewed once
 *   wholly on screen, opened, and "About this ad" ([ChatUiState.sponsoredSheet]) with reporting.
 * - **Starting**: the view model is created in the frame that first composes the screen; what it starts (loading the
 *   messages it opens at, following the composer's text and drafts, reporting viewed messages) runs once that frame is
 *   done, so the frame does not wait for it.
 * - **Profiles** (`REQUIREMENTS.md` FR-P2): the title of a private chat and a sender's avatar or name open the user's
 *   profile ([ChatEvent.OpenProfile]); a tapped mention opens the profile it names, or for an `@username` the profile
 *   or the group or channel Telegram says has it ([ChatEvent.OpenMention], [ChatMentions]).
 * - **Effects** ([effects]): errors, opening a photo, video or GIF in the media viewer ([ChatEvent.OpenMedia]),
 *   opening a downloaded document in another app ([ChatEvent.OpenFile]), a location in a maps app, a scheduled
 *   message's time, a copied text, the composer's focus when a reply or an edit starts, and a haptic when a message
 *   being sent fails while the screen is shown ([SendFailures]).
 *
 * It takes one repository per kind of data the screen combines or changes, plus the player, clock, dispatcher,
 * language, time patterns and log that tests replace, hence `LongParameterList` is suppressed. Each part of the
 * conversation is a class of its own (the list above), mapped into one state by [ChatStateMapper]; what is left here
 * makes the parts and wires them into that state and one event handler, hence `LargeClass` is suppressed. The
 * conversation destination and the detail pane of the Chats tab create it with their [chatId] (and the destination
 * with its route's [initialMessageId]) through [Factory].
 */
@Suppress(
    "LongParameterList",
    // One part per feature of the conversation, each its own class; the state mapping, the event routing, the replied
    // messages, the lookups, and the message features', bots', composer's and message actions' parts are held in
    // holders over ChatPartContext. What stays is the wiring of those holders, the state chain and the screen's
    // lifecycle. The two constructors' parameter lists stay: tests use one, Hilt the other.
    "LargeClass",
)
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = ChatViewModel.Factory::class)
class ChatViewModel internal constructor(
    private val chatId: Long,
    private val savedStateHandle: SavedStateHandle,
    private val chatRepository: ChatRepository,
    messages: MessageRepository,
    messageActionRepository: MessageActionRepository,
    sponsoredMessageRepository: SponsoredMessageRepository,
    private val attachmentRepository: AttachmentRepository,
    private val userRepository: UserRepository,
    private val groupRepository: GroupRepository,
    chatActionRepository: ChatActionRepository,
    fileRepository: FileRepository,
    private val searchRepository: SearchRepository,
    sharedStorageRepository: SharedStorageRepository,
    private val clock: WallClock,
    timePatterns: TimePatterns,
    private val dispatcher: CoroutineDispatcher,
    private val locale: () -> Locale,
    chatPlayback: ChatPlayback,
    voiceRecorder: VoiceRecorder,
    voiceNoteRepository: VoiceNoteRepository,
    videoNotes: VideoNoteRecording,
    sendAsRepository: SendAsRepository,
    secretChatRepository: SecretChatRepository,
    autoDownloadPolicy: AutoDownloadPolicy,
    chatJoinRepository: ChatJoinRepository,
    threadRepositories: ThreadRepositories,
    shareInbox: ShareInbox,
    private val botButtonRepository: BotButtonRepository,
    slashSources: SlashSources,
    botStartInbox: BotStartInbox,
    inlineBotRepositories: InlineBotRepositories,
    translationRepositories: TranslationRepositories,
    searchRepositories: ChatSearchRepositories,
    customEmojiRepository: CustomEmojiRepository,
    pollRepository: PollRepository,
    checklistRepository: ChecklistRepository,
    scheduledMessageRepository: ScheduledMessageRepository,
    giveawayRepository: GiveawayRepository,
    private val log: ChatLog,
    private val initialMessageId: Long? = null,
    recordingClock: () -> Long = SystemClock::elapsedRealtime,
    private val topic: MessageTopic? = null,
    sendsPhotosInOriginalQuality: Flow<Boolean> = flowOf(false),
    confirmsBotCommands: Flow<Boolean> = flowOf(false),
    sendsTypingStatus: Flow<Boolean> = flowOf(false),
    targetPreferences: TargetPreferences = TargetPreferences(),
    private val cleanupScope: CoroutineScope? = null,
    appInfo: AppInfo = AppInfo(versionName = ""),
    transcriptionRepositories: TranscriptionRepositories? = null,
    places: ChatPlaces = ChatPlaces(),
    private val textFinder: DeviceTextFinder? = null,
) : ViewModel() {
    @AssistedInject
    constructor(
        @Assisted("chatId") chatId: Long,
        savedStateHandle: SavedStateHandle,
        chatRepository: ChatRepository,
        messages: MessageRepository,
        messageActionRepository: MessageActionRepository,
        sponsoredMessageRepository: SponsoredMessageRepository,
        attachmentRepository: AttachmentRepository,
        composerSettings: ComposerSettingsRepository,
        userRepository: UserRepository,
        groupRepository: GroupRepository,
        chatActionRepository: ChatActionRepository,
        fileRepository: FileRepository,
        searchRepository: SearchRepository,
        sharedStorageRepository: SharedStorageRepository,
        clock: WallClock,
        timePatterns: TimePatterns,
        @Dispatcher(Default) dispatcher: CoroutineDispatcher,
        chatPlayback: ChatPlayback,
        voiceRecorder: VoiceRecorder,
        voiceNoteRepository: VoiceNoteRepository,
        videoNotes: VideoNoteRecording,
        sendAsRepository: SendAsRepository,
        secretChatRepository: SecretChatRepository,
        autoDownloadPolicy: AutoDownloadPolicy,
        chatJoinRepository: ChatJoinRepository,
        threadRepositories: ThreadRepositories,
        shareInbox: ShareInbox,
        botButtonRepository: BotButtonRepository,
        slashSources: SlashSources,
        botStartInbox: BotStartInbox,
        inlineBotRepositories: InlineBotRepositories,
        translationRepositories: TranslationRepositories,
        searchRepositories: ChatSearchRepositories,
        customEmojiRepository: CustomEmojiRepository,
        pollRepository: PollRepository,
        checklistRepository: ChecklistRepository,
        scheduledMessageRepository: ScheduledMessageRepository,
        giveawayRepository: GiveawayRepository,
        targetPreferences: TargetPreferences,
        appInfo: AppInfo,
        transcriptionRepositories: TranscriptionRepositories,
        places: ChatPlaces,
        textFinder: DeviceTextFinder,
        typingStatus: TypingStatusRepository,
        @ApplicationScope applicationScope: CoroutineScope,
        @Assisted("messageId") messageId: Long? = null,
        @Assisted("topic") topic: MessageTopic? = null,
    ) : this(
        chatId,
        savedStateHandle,
        chatRepository,
        messages,
        messageActionRepository,
        sponsoredMessageRepository,
        attachmentRepository,
        userRepository,
        groupRepository,
        chatActionRepository,
        fileRepository,
        searchRepository,
        sharedStorageRepository,
        clock,
        timePatterns,
        dispatcher,
        Locale::getDefault,
        chatPlayback,
        voiceRecorder,
        voiceNoteRepository,
        videoNotes,
        sendAsRepository,
        secretChatRepository,
        autoDownloadPolicy,
        chatJoinRepository,
        threadRepositories,
        shareInbox,
        botButtonRepository,
        slashSources,
        botStartInbox,
        inlineBotRepositories,
        translationRepositories,
        searchRepositories,
        customEmojiRepository,
        pollRepository,
        checklistRepository,
        scheduledMessageRepository,
        giveawayRepository,
        AndroidChatLog,
        messageId,
        topic = topic,
        sendsPhotosInOriginalQuality = composerSettings.sendPhotosInOriginalQuality,
        confirmsBotCommands = composerSettings.confirmsBotCommands,
        sendsTypingStatus = typingStatus.enabled,
        targetPreferences = targetPreferences,
        cleanupScope = applicationScope,
        appInfo = appInfo,
        transcriptionRepositories = transcriptionRepositories,
        places = places,
        textFinder = textFinder,
    )

    /**
     * Creates the view model of chat `chatId`'s conversation, opened at message `messageId` if not null, of its forum
     * topic or message thread `topic` if not null.
     */
    @AssistedFactory
    interface Factory {
        fun create(
            @Assisted("chatId") chatId: Long,
            @Assisted("messageId") messageId: Long?,
            @Assisted("topic") topic: MessageTopic?,
        ): ChatViewModel
    }

    /** Each retry of finding the chat starts it again. */
    private val chatAttempts = MutableStateFlow(0)

    /** Whether the conversation shows the whole chat, a forum topic or a message thread, and what that changes. */
    private val thread =
        ChatThread(chatId, topic, threadRepositories, chatAttempts, viewModelScope) { effectChannel.trySend(it) }

    /** The history and the texts sent: the topic's, in a topic's conversation. */
    private val messageRepository: MessageRepository = thread.messages(messages)

    /**
     * Whether the messages the conversation opens at were in memory as it opened (prefetched at the tap, or opened
     * recently): its list then composes as soon as they show, at the start of the enter; otherwise it waits for the
     * enter to settle (`ChatRoute`, `docs/audit/smoothness-audit-2026-12.md`, F1).
     */
    val opensWithMessages: Boolean = messages.holdsHistory(chatId, topic)

    /**
     * Stage 7.6: the last message content this conversation actually rendered, kept in the view
     * model rather than only in the route's composition. The 7.3 guard remembered it per
     * composition, so a recreated composition of the same conversation (pane/tab return, a
     * transition re-composing the destination) started with no memory and its enter gate /
     * pending lookup could put the central spinner back over messages the user had already
     * seen. The route seeds its guard from here and reports each rendered content back.
     * Main thread only, like the route that writes it.
     */
    internal var renderedContent: ChatContent.Content? = null
        private set

    /** Notes [content] as rendered, for [renderedContent]. */
    internal fun noteRendered(content: ChatContent.Content) {
        renderedContent = content
    }

    /** The replied messages fetched for messages whose replied message is not loaded ([RepliedMessages]). */
    private val replies = RepliedMessages(chatId, messageRepository, viewModelScope)

    private val revealedSpoilers = MutableStateFlow<PersistentSet<Long>>(persistentSetOf())

    /** The messages whose time was tapped to show ([ChatEvent.ToggleTime]). */
    private val shownTimes = MutableStateFlow<PersistentSet<Long>>(persistentSetOf())

    /**
     * Whether the chat is open in TDLib ([ChatEvent.Started]), as it changes: set on the main thread, read where the
     * history is watched for failed sends ([SendFailures]) and by what waits for the conversation to be on screen
     * ([ChatShares]).
     */
    private val onScreen = MutableStateFlow(false)

    private val sendFailures = SendFailures()

    private val stateMapper = ChatStateMapper(clock, timePatterns, locale, appInfo, inThread = topic != null)

    /** What the screen shows until [uiState]'s first value ([knownConversation]); none in a topic, which it needs. */
    internal val known: KnownConversation? =
        stateMapper.takeIf { topic == null }?.knownConversation(chatId, chatRepository, userRepository, groupRepository)

    private val effectChannel = Channel<ChatEffect>(Channel.BUFFERED)

    /** One-off effects for the screen: snackbars and opening a location. */
    val effects: Flow<ChatEffect> = effectChannel.receiveAsFlow()

    /**
     * The history as the screen shows it, for what follows it while the screen collects. A snapshot is
     * [currentHistory], or [loadedMessage] for one message without suspending.
     */
    private val history: SharedFlow<ChatHistory> =
        messageRepository
            .history(chatId)
            .onEach(replies::fetchMissing)
            // A `Reject` haptic when a message being sent fails while the screen is shown (SendFailures).
            .onEach { if (sendFailures.failedSince(it) && onScreen.value) effectChannel.trySend(ChatEffect.SendFailed) }
            .flowOn(dispatcher)
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), replay = 1)

    /** What the parts of the conversation share ([ChatPartContext]). */
    private val parts =
        ChatPartContext(
            chatId = chatId,
            savedState = savedStateHandle,
            scope = viewModelScope,
            onEffect = { effectChannel.trySend(it) },
            history = history,
            messageOf = ::loadedMessage,
        )

    /** The chat, or why it is not there (yet), as the conversation shows it ([lookup]). */
    private val chat: Flow<ChatLookup> =
        chatRepository
            .lookup(chatId, chatAttempts, thread.state)
            .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), replay = 1)

    /** The chat once found, then every change: what the parts that need the chat itself follow. */
    private val foundChat: Flow<Chat> = chat.mapNotNull { (it as? ChatLookup.Found)?.chat }

    /** What most parts of the conversation reach ([ConversationRepositories]). */
    private val repositories =
        ConversationRepositories(
            users = userRepository,
            chats = chatRepository,
            search = searchRepository,
            groups = groupRepository,
            messages = messageRepository,
            attachments = thread.attachments(attachmentRepository),
        )

    private val files = ChatFiles(fileRepository, viewModelScope) {
        effectChannel.trySend(ChatEffect.ShowError(it, source = "user:file-download"))
    }

    private val autoDownloads = ChatAutoDownloads(fileRepository, files, autoDownloadPolicy.rules, viewModelScope)

    private val customEmojis = ChatCustomEmoji(customEmojiRepository, viewModelScope)

    /**
     * The custom emoji loaded so far, which the bubbles and the composer draw ([ChatCustomEmoji]); kept out of
     * [uiState], so a newly loaded one recomposes nothing.
     */
    val customEmoji: StateFlow<ImmutableMap<Long, CustomEmoji>> get() = customEmojis.customEmoji

    private val shownMessages = MutableStateFlow<Set<Long>>(emptySet())

    /** The messages the list shows now ([ChatEvent.MessagesVisible]): the player pill gives way to its own message. */
    val visibleMessageIds: StateFlow<Set<Long>> = shownMessages.asStateFlow()

    /**
     * Stage 7.3: the newest message shown this session, for the jump badge's
     * optimistic clear. The badge used to read [Chat.unreadCount] alone, so
     * after scrolling to the bottom it stood until viewMessages had gone to
     * TDLib and the read-inbox update had come back — seconds on a slow proxy,
     * and in a thread never (its unread count is the snapshot from when the
     * thread was asked for). Seen is seen locally at once; the receipt only
     * calibrates the count afterwards.
     */
    private val seenUpToId = MutableStateFlow(0L)

    /** Notes [messageIds] as seen, for [seenUpToId]. */
    private fun noteSeen(messageIds: Set<Long>) {
        val newest = messageIds.maxOrNull() ?: return
        seenUpToId.update { maxOf(it, newest) }
    }

    private val nextChannels =
        ChatNextChannel(chatId, topic, threadRepositories, viewModelScope) { effectChannel.trySend(it) }

    /**
     * The next unread channel a read channel's conversation offers, which a pull past its newest post opens
     * ([ChatNextChannel]); kept out of [uiState], as only the end of the list shows it.
     */
    val nextChannel: StateFlow<NextChannel?> get() = nextChannels.next

    private val views = MessageViews(chatId, thread.chats(chatRepository), viewModelScope, log)

    private val mentions = ChatMentions(searchRepository, viewModelScope) { effectChannel.trySend(it) }

    private val sponsored =
        ChatSponsoredMessages(
            chatId = chatId,
            repository = sponsoredMessageRepository,
            views = views,
            scope = viewModelScope,
            onEffect = { effectChannel.trySend(it) },
            log = log,
        )

    private val playback =
        ScreenPlayback(
            playback = chatPlayback,
            chatId = chatId,
            topic = topic,
            loaded = ::currentHistory,
            showError = { effectChannel.trySend(ChatEffect.ShowError(it, source = "user:playback")) },
            showPlaybackFailed = { effectChannel.trySend(ChatEffect.PlaybackFailed) },
        )

    /** Where the round video message playing shows its picture: the surface its bubble draws; null when it has none. */
    var videoNoteSurface: Surface? by playback::videoSurface

    /** The composer and what it sends, records and replies with ([ChatComposerParts]). */
    private val composerParts =
        ChatComposerParts(
            parts = parts,
            repositories = repositories,
            sources =
                ComposerSources(
                    actions = messageActionRepository,
                    recording =
                        ComposerRecording(
                            voice = voiceRecorder,
                            voiceNotes = thread.voiceNotes(voiceNoteRepository),
                            video = videoNotes,
                            videoNotes = thread.videoNotes(videoNotes.repository),
                            clock = recordingClock,
                        ),
                    sendAs = sendAsRepository,
                    shareInbox = shareInbox,
                    polls = pollRepository,
                ),
            conversation =
                ComposerConversation(
                    drafts = thread.drafts(chatRepository.chat(chatId)),
                    onScreen = onScreen.asStateFlow(),
                    originalByDefault = sendsPhotosInOriginalQuality,
                    now = { clock.now().epochSecond },
                    onRecordStart = { playback.pause() },
                ),
            dispatcher = dispatcher,
            log = log,
        )
    private val composer = composerParts.composer
    private val composerTargets = composerParts.targets
    private val attachments = composerParts.attachments
    private val recorder = composerParts.recorder
    private val shares = composerParts.shares
    private val replyElsewhere = composerParts.replyElsewhere
    private val mediaReplacement = composerParts.mediaReplacement
    private val sendAs = composerParts.sendAs

    /** The chat picker of "Reply in another chat"; null while it is closed. Kept out of [uiState]. */
    val replyChatsSheet: StateFlow<ReplyChatsSheet?> get() = replyElsewhere.sheet

    /** The voice or video message being recorded in the composer; null while there is none. */
    val voiceRecording: StateFlow<VoiceRecordingUiState?> get() = recorder.state

    /** What the composer's record button records, and the camera's rationale sheet while it shows. */
    val recordMode: StateFlow<RecordModeUiState> get() = recorder.mode

    /** The camera's preview while a video message records, for the round preview; null otherwise. */
    val videoNotePreview: StateFlow<SurfaceRequest?> = videoNotes.recorder.preview

    private val joining = ChatJoining(chatId, chatJoinRepository, viewModelScope) { effectChannel.trySend(it) }

    /** The bots' commands, inline bots, buttons and keyboard ([ChatBotParts]). */
    private val botParts =
        ChatBotParts(
            parts = parts,
            bots =
                BotRepositories(
                    slash = slashSources,
                    starts = botStartInbox,
                    inline = inlineBotRepositories,
                    inlineBots = thread.inlineBots(inlineBotRepositories.bots),
                    buttons = botButtonRepository,
                    shareInbox = shareInbox,
                ),
            repositories = repositories,
            conversation =
                BotConversation(
                    composer = composer,
                    topic = topic,
                    chat = foundChat,
                    canWrite = { uiState.value.composer is ComposerUiState.Available },
                    // uiState is made below: read once collected.
                    writable = flowOf(Unit).flatMapLatest { uiState.map { it.composer is ComposerUiState.Available } },
                    onOpenPoll = attachments::openPoll,
                ),
            dispatcher = dispatcher,
            log = log,
            confirmsCommands = confirmsBotCommands,
        )
    private val bots = botParts.commands
    private val inlineBots = botParts.inlineBots
    private val botButtons = botParts.buttons
    private val botKeyboard = botParts.keyboard

    /** The bots' commands sheet; null while it is closed. Kept out of [uiState], like the forward sheet. */
    val botCommandsSheet: StateFlow<BotCommandsSheet?> get() = bots.sheet

    /** The bot command waiting for "Send" in its question (FR-X12); null while none is. Kept out of [uiState]. */
    val botCommandToConfirm: StateFlow<String?> get() = bots.commandToConfirm

    /** The commands suggested above the composer while one is typed; null while none is. Kept out of [uiState]. */
    val commandSuggestions: StateFlow<CommandSuggestions?> get() = bots.suggestions

    /** The inline bot and its results while the field holds an inline query; null while not. Kept out of [uiState]. */
    val inlineResults: StateFlow<InlineBotUiState?> get() = inlineBots.state

    /** Whether to share the location with an inline bot that asks for it; null while not asked. */
    val inlineLocationSheet: StateFlow<InlineLocationSheet?> get() = inlineBots.locationSheet

    /** The send-as picker; null while it is not open. Kept out of [uiState], like the forward sheet. */
    val sendAsSheet: StateFlow<SendAsSheet?> get() = sendAs.sheet

    /** The alert or question after a bot's button was tapped; null while none shows. Kept out of [uiState]. */
    val botButtonDialog: StateFlow<BotButtonDialog?> get() = botButtons.dialog

    /** The password a bot's button asks for, for its field; never kept in the saved state. */
    val botButtonPassword: TextFieldState get() = botButtons.password

    /** The chat picker of a bot's switch-inline button; null while it is closed. Kept out of [uiState]. */
    val switchInlineSheet: StateFlow<SwitchInlineSheet?> get() = botButtons.chatPicker

    private val secret =
        ChatSecretChat(
            chatId = chatId,
            chats = chatRepository,
            users = userRepository,
            repository = secretChatRepository,
            scope = viewModelScope,
            onEffect = { effectChannel.trySend(it) },
        )

    /** The self-destruct timer or encryption key sheet of a secret chat; null while none is open. */
    val secretChatSheet: StateFlow<SecretChatSheet?> get() = secret.sheet

    /** The latest chat, history, user and composer, for the message actions; null while the chat is not known. */
    private val actionContext =
        actionContextOf(chat, ::currentHistory, userRepository) { uiState.value.composer is ComposerUiState.Available }

    /** The message actions, selection, reports, saving and forwarding ([ChatMessageActionParts]). */
    private val actionParts =
        ChatMessageActionParts(
            parts = parts,
            repositories = repositories,
            sources =
                MessageActionSources(
                    actions = messageActionRepository,
                    files = fileRepository,
                    storage = sharedStorageRepository,
                    targetPreferences = targetPreferences,
                ),
            conversation =
                MessageActionConversation(
                    composer = composer,
                    current = actionContext,
                    history = ::currentHistory,
                    inThread = topic != null,
                    onReplyElsewhere = { replyElsewhere.open(it) },
                ),
            features =
                MessageActionFeatures(
                    translationAction = { message ->
                        // A bubble showing its summary offers its full text back, not a translation of the summary.
                        val summary = summaries.actionFor(message)
                        listOfNotNull(
                            translation.actionFor(message).takeIf { summary != MessageAction.ShowFullText },
                            summary,
                        )
                    },
                    findInText = { message ->
                        textFinder?.find(message.content.textOrCaption.text, SECONDS.toMillis(message.date))
                            ?: TextFindings.None
                    },
                    onRetractVote = { polls.retract(it) },
                    onStopPoll = { polls.askStop(it) },
                ),
            dispatcher = dispatcher,
        )
    private val messageActions = actionParts.messageActions
    private val selection = actionParts.selection
    private val reporting = actionParts.reporting
    private val saving = actionParts.saving
    private val forwarding = actionParts.forwarding
    private val selectionEvents = actionParts.selectionEvents

    /** The events of the message actions, the reactions, the forward sheet and the attach menu. */
    private val messageEvents =
        ChatMessageEvents(
            messageActions = messageActions,
            nextChannels = nextChannels,
            playback = playback,
            forwarding = forwarding,
            attachEvents = ChatAttachEvents(attachments, composer) { uiState.value.poll?.isChannel == true },
        )

    /** The forward sheet; null while none is open. */
    val forwardSheet: StateFlow<ForwardSheet?> get() = forwarding.sheet

    /** The comment of the forward sheet, for its text field; kept like [composerText]. */
    val forwardComment: ComposerText get() = forwarding.comment

    /** The comment of a report that asks for one, for its text field; kept like [composerText]. */
    val reportComment: TextFieldState get() = reporting.comment

    /** The text the composer edits, for its text field; the view model keeps it across rotations. */
    val composerText: ComposerText get() = composer.text

    /** The caption of the attach preview, for its text field; kept like [composerText]. */
    val attachCaption: ComposerText get() = attachments.caption

    /** What the form of a new poll holds, for its fields; kept like [composerText]. */
    val pollEditor: PollEditor get() = attachments.poll

    /** What the form of a new checklist holds, for its fields; kept like [composerText]. */
    val checklistEditor: ChecklistEditor get() = attachments.checklist

    /** What single messages hold: translations, transcripts, polls, checklists, giveaways and dates. */
    private val features =
        ChatMessageFeatures(
            parts = parts,
            repositories =
                MessageFeatureRepositories(
                    messages = messageRepository,
                    translation = translationRepositories,
                    transcription = transcriptionRepositories,
                    polls = pollRepository,
                    checklists = checklistRepository,
                    giveaways = giveawayRepository,
                ),
            users = userRepository,
            chats = chatRepository,
            chat = foundChat,
            describeDate = { unixTime ->
                DateTimeSheet(
                    unixTime = unixTime,
                    text = stateMapper.timeFormatter().dates.full(unixTime),
                    zoneName = clock.zone().getDisplayName(TextStyle.FULL, locale()),
                )
            },
        )
    private val translation = features.translation
    private val summaries = features.summaries
    private val transcripts = features.transcripts
    private val polls = features.polls
    private val pollOptions = features.pollOptions
    private val checklists = features.checklists
    private val richMessages = features.richMessages
    private val giveaways = features.giveaways
    private val dateTimes = features.dateTimes

    /** A giveaway's details ("Learn more"); null while the sheet is closed. Kept out of [uiState]. */
    val giveawayInfoSheet: StateFlow<GiveawayInfoSheet?> get() = giveaways.sheet

    /** A tapped date in a message, in the reader's time zone; null while its sheet is closed. Kept out of [uiState]. */
    val dateTimeSheet: StateFlow<DateTimeSheet?> get() = dateTimes.sheet

    /** Who voted for each answer of a public poll; null while the sheet is closed. Kept out of [uiState]. */
    val pollVotersSheet: StateFlow<PollVotersSheet?> get() = polls.votersSheet

    /** The question before a poll is stopped; null while none shows. */
    val stopPollDialog: StateFlow<StopPollDialog?> get() = polls.stopDialog

    /** Which messages the conversation shows, where its list shows them, and how far pages have loaded. */
    private val window =
        ChatWindow(
            chatId = chatId,
            repository = messageRepository,
            savedState = savedStateHandle,
            scope = viewModelScope,
            chat = foundChat,
            history = history,
            content = { uiState.value.content },
            initialMessageId = initialMessageId,
            place = places.place(chatId, topic, savedStateHandle),
            onEffect = { effectChannel.trySend(it) },
            // Stage 6.7: first screenful reported read as soon as the opening decides it.
            // Stage 7.3: and noted seen, so the badge clears with the first frame too.
            onFirstShown = { ids ->
                noteSeen(ids)
                views.setVisible(ids)
            },
            // Stage 7.6: entry kind for OpenChatLog only (no ids), so a topic opening and its
            // spinner sources are attributable in the exported log like a whole chat's.
            topicKind =
                when (topic) {
                    null -> "chat"
                    is MessageTopic.Forum -> "forum-topic"
                    is MessageTopic.Thread -> "thread"
                    is MessageTopic.SavedMessages -> "saved-topic"
                    is MessageTopic.DirectMessages -> "direct-topic"
                },
        )

    /** The bot's keyboard in the composer, and its field's hint. Kept out of [uiState]: only the composer shows it. */
    val botReply: StateFlow<BotReplyUiState> get() = botKeyboard.state

    /** The question before a keyboard button shares the user's phone number; null while none shows. */
    val botKeyboardDialog: StateFlow<BotKeyboardDialog?> get() = botKeyboard.dialog

    /** The users or chat picker of a keyboard button; null while it is closed. Kept out of [uiState]. */
    val keyboardShareSheet: StateFlow<KeyboardShareSheet?> get() = botKeyboard.shareSheet

    /**
     * The basic group or supergroup of a group or channel: its member count, and the user's membership; the secret
     * chat of a secret chat: its state.
     */
    private val group: Flow<ChatGroup> = groupRepository.groupOf(chat, secret.secretChat)

    /** "Message channel" of a channel whose subscribers write to its administrators; null for other chats. */
    private val messageChannel = messageChannelButton(group.map { it.supergroup }, chatJoinRepository, groupRepository)

    /** The chats the messages name, by id: their titles and photos, which change far less often than the chats. */
    private val referencedChats: Flow<ImmutableMap<Long, ChatRef>> =
        combine(history, replies.state, composer.mode) { history, replies, mode ->
            referencedChatIds(chatId, history, replies) + setOfNotNull(mode.replyTo?.chatId)
        }.distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.isEmpty()) {
                    flowOf(persistentMapOf())
                } else {
                    combine(ids.map(chatRepository::chatRef)) { refs ->
                        refs.filterNotNull().associateBy { it.id }.toImmutableMap()
                    }
                }
            }

    private val chatSources: Flow<ChatSources> =
        combine(
            chat,
            group,
            // A topic's or thread's conversation shows only what is done in it (TDLib reports it for the chat too).
            topic?.let { chatActionRepository.actions(chatId, it) } ?: chatActionRepository.actions(chatId),
            savedStateHandle.getStateFlow<Long?>(ChatWindow.KEY_UNREAD_AFTER, null),
            thread.state,
            ::ChatSources,
        ).combine(seenUpToId) { sources, seen ->
            ChatSources(sources.chat, sources.group, sources.actions, sources.unreadAfterId, sources.thread, seen)
        }

    /** What was tapped in the bubbles: the messages whose spoilers show, and those whose time shows. */
    private val tapped: Flow<Pair<Set<Long>, Set<Long>>> = combine(revealedSpoilers, shownTimes, ::Pair)

    private val messageSources: Flow<MessageSources> =
        combine(history, replies.state, tapped, window.state) { history, replies, (spoilers, times), load ->
            MessageSources(MessageState(load.historyFor(history), replies, spoilers, times), load)
        }

    private val people: Flow<ChatPeople> =
        combine(
            shownUsers(chat.map { (it as? ChatLookup.Found)?.chat?.userId }, userRepository),
            userRepository.myUserId,
            referencedChats,
            senderRoles(foundChat, searchRepositories.members),
            ::ChatPeople,
        )

    private val pinned =
        thread.pinnedMessages(
            actions = messageActionRepository,
            chat = foundChat,
            people = people,
            onShow = window::showMessage,
            followUp = PinnedFollowUp(history, ::onEvent),
        )

    private val scheduled =
        ChatScheduledMessages(
            chatId = chatId,
            repository = scheduledMessageRepository,
            chat = foundChat,
            enabled = topic == null,
            // "When online" without the name: the bar has room for little.
            next = { schedule ->
                val formatter = stateMapper.timeFormatter()
                formatter.nextText(schedule, clock.now().atZone(formatter.zone).toLocalDate(), user = null)
            },
        )

    private val headerActions =
        ChatHeaderActions(
            chatId = chatId,
            findMention = { searchRepositories.search.oldestUnreadMention(chatId, topic) },
            chats = chatRepository,
            scope = viewModelScope,
            onShow = window::showMessage,
            onEffect = { effectChannel.trySend(it) },
        )

    /** The keyword alert match the match bar shows, whose words its bubble marks (board 30); null without a bar. */
    private val keywordShown = MutableStateFlow<KeywordShown?>(null)

    private val search =
        ChatSearch(
            chatId = chatId,
            topic = topic,
            repositories = searchRepositories,
            users = userRepository,
            chats = chatRepository,
            chat = foundChat,
            savedState = savedStateHandle,
            scope = viewModelScope,
            zone = clock::zone,
            onShow = window::showMessage,
            onEffect = { effectChannel.trySend(it) },
        )

    /** The search in the chat while it is open, for its bars; null while it is closed. Kept out of [uiState]. */
    val searchState: StateFlow<ChatSearchUiState?> get() = search.state

    /** The text of the search field; kept across process death. */
    val searchQuery: TextFieldState get() = search.query

    /** The sheet of the members whose messages search can be limited to; null while it is closed. */
    val searchSenderSheet: StateFlow<SenderSheet?> get() = search.senderSheet

    /** The text of the members' sheet's search field. */
    val searchSenderQuery: TextFieldState get() = search.senderQuery

    /**
     * What shows over the conversation: the composer's mode, with the message its bar shows fetched when it is not
     * loaded, the actions sheet, the delete confirmation, the attach preview and the poll form.
     */
    private val overlays: Flow<Overlays> =
        combine(
            combine(composer.mode, history, composerTargets.messages, composerTargets.elsewhere) {
                mode,
                history,
                targets,
                elsewhere,
                ->
                if (mode.replyTo?.chatId == null) composerTargets.require(mode.messageId, history)
                composerTargets.requireElsewhere(mode.replyTo)
                ComposerTargetState(mode, targets, elsewhere)
            },
            messageActions.sheet,
            messageActions.deleteDialog,
            attachments.preview,
            combine(attachments.isPollOpen, attachments.isChecklistOpen, ::Pair),
        ) { composerTargetState, sheet, deleteDialog, preview, (pollOpen, checklistOpen) ->
            Overlays(composerTargetState, sheet, deleteDialog, preview, pollOpen, checklistOpen)
        }

    /**
     * The downloads and uploads of the loaded messages, apart from [uiState] so that their ticks recompose only the
     * bubbles they belong to ([ChatTransfers], `docs/PERFORMANCE.md`); followed while the screen reads them.
     */
    internal val transfers =
        ChatTransfers(
            fileStates =
                files
                    .statesOf(history)
                    .flowOn(dispatcher)
                    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), persistentMapOf()),
            uploads =
                files
                    .uploadsOf(history)
                    .flowOn(dispatcher)
                    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), persistentMapOf()),
        )

    /** What the user does in the chat, told to it while "Send typing status" is on. */
    private val chatActions =
        ChatActionSender(
            enabled = sendsTypingStatus.stateIn(viewModelScope, SharingStarted.Eagerly, false),
            scope = viewModelScope,
            now = recordingClock,
        ) { action ->
            // Stage 7.5: typing/uploading status is automatic — a failure is silent and counted, never a toast.
            val result = chatActionRepository.send(chatId, topic, action)
            if (result is Outcome.Failure) ErrorToastGuard.silent("typing", result.error)
        }

    val uiState: StateFlow<ChatUiState> =
        combine(chatSources, messageSources, people, clock.minutes, overlays, stateMapper::state)
            .map { state -> state.copy(transfers = transfers) }
            .combine(playback.state) { state, playback -> state.copy(playback = playback) }
            .combine(sponsored.state(history)) { state, ads -> state.withSponsored(ads, features.overlays.sponsored) }
            .combine(selection.state(history)) { state, selection -> state.copy(selection = selection) }
            .combine(reporting.sheet) { state, report -> state.copy(report = report) }
            .combine(sendAs.button) { state, sendAs -> state.withSendAs(sendAs) }
            .combine(bots.state) { state, bots -> state.withBots(bots) }
            .combine(autoDownloads.state) { state, downloads -> state.copy(mediaDownloads = downloads) }
            .combine(joining.isJoining) { state, isJoining -> state.withJoining(isJoining) }
            .combine(messageChannel) { state, button -> state.withMessageChannel(button) }
            .combine(pinned.bar) { state, bar -> state.copy(pinnedBar = bar) }
            .combine(botButtons.pending) { state, pending ->
                state.withPendingButtons(pending, features.overlays.pendingButtons)
            }.combine(translation.bubbles.combine(summaries.bubbles, ::withSummaries)) { state, translations ->
                state.withTranslations(translations, features.overlays.translations)
            }.combine(translation.bar) { state, bar -> state.copy(translateBar = bar) }
            .combine(scheduled.bar) { state, bar -> state.copy(scheduledBar = bar) }
            .combine(transcripts?.bubbles ?: flowOf(persistentMapOf())) { state, transcripts ->
                val canTranscribe = this.transcripts?.isAvailable == true
                state.withTranscripts(transcripts, canTranscribe, features.overlays.transcripts)
            }.combine(search.highlight) { state, terms -> state.withSearchMatch(terms, features.overlays.search) }
            .combine(keywordShown) { state, shown -> state.withKeywordMatch(shown, features.overlays.keyword) }
            .combine(polls.choices) { state, choices -> state.withPollChoices(choices, features.overlays.pollChoices) }
            .combine(pollOptions.adding) { state, adding -> state.withPollAdding(adding, features.overlays.pollAdding) }
            .combine(checklists.changes) { state, changes ->
                state.withChecklists(changes, features.overlays.checklists)
            }.combine(richMessages.state) { state, rich ->
                state.withRichMessages(rich, features.overlays.richMessages)
            }.flowOn(dispatcher)
            .tracedUntilFirstValue(OpenChatTrace.UI_STATE_FIRST)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ChatUiState())

    init {
        // Leaving the screen frees the player, and deletes picked files that were never sent.
        addCloseable { playback.release() }
        addCloseable { attachments.release() }
        addCloseable { recorder.release() }
        // Leaving the chat stops the automatic downloads still on their way (docs/audit/performance-review-2026-11.md,
        // W3): they would hold the connection the next chat needs. What came stays; the media viewer asks for its own.
        addCloseable { cleanupScope?.let(autoDownloads::cancelStarted) }
        // Leaving the chat ends at once what the user was doing in it, rather than leaving the others' indicator on.
        addCloseable { cleanupScope?.let(chatActions::leave) }
        // The screen creates the view model in the frame that first composes it. What it starts runs once that frame is
        // done (dispatched, not at once as the main thread's immediate dispatcher would), so the frame does not wait.
        viewModelScope.launch(Dispatchers.Main) {
            OpenChatTrace.section(OpenChatTrace.VM_START) {
                composer.start()
                attachments.start()
                if (attachments.isPollOpen.value) attachments.loadPollLimits()
                shares.start()
                replyElsewhere.start()
                bots.start()
                search.start()
                botKeyboard.start()
                recorder.start()
                chatActions.start(
                    composer.text.writing(composer.mode),
                    ongoingAction(recorder.state, history, transfers.uploads).flowOn(dispatcher),
                )
                views.start()
                autoDownloads.start()
                customEmojis.start(composer.text, partnerEmojiStatus(foundChat, userRepository))
                translation.start()
                summaries.start()
                giveaways.restore()
                window.open()
                sponsored.start(foundChat, userRepository.users)
            }
        }
    }

    fun onEvent(event: ChatEvent) {
        when (event) {
            ChatEvent.Started -> setOpen(true)
            ChatEvent.Stopped -> setOpen(false)
            is ChatEvent.NearOldestChanged -> window.onNearOldestChanged(event.isNearOldest)
            is ChatEvent.NearNewestChanged -> window.onNearNewestChanged(event.isNearNewest)
            ChatEvent.ShowNewest -> window.showNewest()
            ChatEvent.JumpToMention -> headerActions.jumpToMention()
            is ChatEvent.SetMuted -> headerActions.setMuted(event.isMuted)
            is ChatEvent.MessagesVisible -> onMessagesVisible(event.messageIds)
            is ChatEvent.OpenReply -> window.showMessage(event.messageId)
            is ChatEvent.KeywordMatchShown -> keywordShown.value = event.match
            is ChatEvent.OpenThread -> thread.open(event.messageId)
            ChatEvent.Retry -> retry()
            ChatEvent.JoinChat -> joining.join()
            is ChatEvent.RevealSpoilers -> revealedSpoilers.update { it.adding(event.messageId) }
            is ChatEvent.ToggleTime -> shownTimes.update { it.toggling(event.messageId) }
            is ChatEvent.OpenMedia -> uiState.value.mediaToOpen(event.messageId)?.let(effectChannel::trySend)
            is ChatEvent.DownloadFile -> autoDownloads.download(event.fileId, loadedMessages().holding(event.fileId))
            is ChatEvent.CancelDownload -> autoDownloads.cancelDownload(event.fileId)
            is ChatEvent.OpenFile -> uiState.value.fileToOpen(event, transfers)?.let(effectChannel::trySend)
            is ChatEvent.OpenLocation -> uiState.value.locationOf(event.messageId)?.let(effectChannel::trySend)
            is ChatEvent.OpenProfile -> effectChannel.trySend(ChatEffect.OpenProfile(event.userId))
            is ChatEvent.OpenChat -> effectChannel.trySend(ChatEffect.OpenChat(event.chatId))
            is ChatEvent.OpenForwardSource -> event.source.open(chatId, window::showMessage, effectChannel::trySend)
            ChatEvent.OpenUpdatePage -> effectChannel.trySend(ChatEffect.OpenUrl(LATEST_RELEASE_URL))
            ChatEvent.ReportChat -> reporting.start(emptyList(), wholeChat = true)
            is ChatEvent.OpenMention -> mentions.open(event.target)
            is ChatEvent.PlayPause -> playback.playPause(event.messageId)
            is ChatEvent.Seek -> playback.seek(event.messageId, event.fraction)
            is ChatEvent.Send -> composer.send(event.options)
            is ChatEvent.ComposerFocusChanged -> composer.setFocused(event.isFocused)
            ChatEvent.CancelReply -> composer.cancelReply()
            ChatEvent.CancelEdit -> composer.cancelEdit()
            is SponsoredEvent -> sponsored.onEvent(event)
            is SelectionEvent -> selectionEvents.onEvent(event)
            is VoiceEvent -> recorder.onEvent(event)
            is VideoNoteEvent -> recorder.onEvent(event)
            is SendAsEvent -> sendAs.onEvent(event)
            is BotEvent -> bots.onEvent(event)
            is InlineBotEvent -> inlineBots.onEvent(event)
            is SecretChatEvent -> secret.onEvent(event)
            is PinnedEvent -> {
                // Stage 7.6: a drag makes near-end paging the user's own (its indicator may
                // show); before it, opening auto paging is silent/deferred in ChatWindow.
                if (event == PinnedEvent.ListDragged) window.onUserDragged()
                pinned.onEvent(event)
            }
            is BotButtonEvent -> botButtons.onEvent(event)
            is ChatSearchEvent -> search.onEvent(event)
            is BotKeyboardEvent -> botKeyboard.onEvent(event)
            is TranslationEvent -> translation.onEvent(event)
            is SummaryEvent -> summaries.onEvent(event)
            is TranscriptionEvent -> transcripts?.onEvent(event)
            is ReplyEvent -> event.dispatch(messageActions, mediaReplacement, replyElsewhere)
            is PollEvent -> event.dispatch(chatId, messageActions, polls) { effectChannel.trySend(it) }
            is GiveawayEvent -> giveaways.onEvent(event)
            is DateTimeEvent -> dateTimes.onEvent(event)
            is ChecklistEvent -> checklists.onEvent(event)
            is PollOptionEvent -> pollOptions.onEvent(event)
            is RichMessageEvent -> richMessages.onEvent(event)
            else -> messageEvents.onEvent(event)
        }
    }

    /**
     * Opens or closes the chat in TDLib when that changes. Undispatched, so the request is sent before this returns:
     * a close as the screen leaves, right before the view model's scope is cancelled, still reaches TDLib. A failure
     * changes nothing: TDLib then just does not prioritize the chat. Stopping also pauses a round video message (a
     * voice message or song plays on in the background); locks and pauses a voice recording, as the microphone is not
     * the app's in the background; and it saves the composer's draft at once, also before the scope is cancelled.
     */
    private fun setOpen(open: Boolean) {
        if (open == onScreen.value) return
        onScreen.value = open
        // Stage 9.0: re-entry heals poisoned window state (stuck page flags, a newer
        // error, an opening that never landed) instead of inheriting it for the whole
        // process; a healthy conversation is untouched.
        if (open) window.onReentered()
        if (!open) {
            chatActions.pause()
            composer.flush()
            playback.onStopped()
            recorder.onStopped()
            views.setOpen(false)
        }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (open) chatRepository.openChat(chatId) else chatRepository.closeChat(chatId)
        }
        // Once openChat is sent: TDLib reads the messages viewed in an open chat only.
        if (open) {
            chatActions.resume()
            playback.onStarted()
            views.setOpen(true)
            sponsored.onStarted()
        }
    }

    /**
     * The messages the list shows go to TDLib as viewed, move the pinned messages bar (`ChatPinnedMessages`), are
     * translated while the chat's translation is on (`ChatTranslation`) and have their custom emoji loaded
     * ([ChatCustomEmoji]); the
     * newest of them is where the conversation opens again, after process death or later in this process
     * ([ChatPlaces.Place.shown]).
     */
    private fun onMessagesVisible(messageIds: Set<Long>) {
        shownMessages.value = messageIds
        noteSeen(messageIds)
        views.setVisible(messageIds)
        pinned.setVisible(messageIds)
        translation.setVisible(messageIds)
        transcripts?.onVisible(messageIds)
        messageIds.maxOrNull()?.let(window.place::shown)
        val messages =
            history.replayCache
                .firstOrNull()
                ?.messages
                .orEmpty()
        // Looked up by id (the history is sorted), newest first as in the history: not a pass over all of it.
        val shown = messageIds.sortedDescending().mapNotNull(messages::findById)
        autoDownloads.setVisible(shown.map { it.content })
        customEmojis.setVisible(shown)
    }

    /** Finds the chat again if that failed, and opens again or loads the pages that failed ([ChatWindow.retry]). */
    private fun retry() {
        if (!window.retry() && uiState.value.content is ChatContent.Error) chatAttempts.update { it + 1 }
    }

    /**
     * The history as the repository has it now: also while the screen does not collect [history], whose last value
     * may then be old (a voice note that ends in the background plays the next one from it).
     */
    private suspend fun currentHistory(): ChatHistory = messageRepository.history(chatId).first()

    /** Message [id] as the history last came; null while it is not loaded. */
    private fun loadedMessage(id: Long): Message? =
        history.replayCache
            .firstOrNull()
            ?.messages
            ?.findById(id)

    /** The messages as the history last came; none while it is not loaded. */
    private fun loadedMessages(): List<Message> =
        history.replayCache
            .firstOrNull()
            ?.messages
            .orEmpty()

    internal companion object {
        /** Where "Update Pingogram" leads from a message this version cannot show: the latest GitHub release. */
        const val LATEST_RELEASE_URL = "https://github.com/kyra-labs/pingogram-android/releases/latest"

        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** The messages of [messages] as items mapped by this mapper, or why there are none. */
@Suppress("LongParameterList") // What the items are made from, passed on to the mapper.
internal fun ChatItemMapper.content(
    chat: Chat,
    messages: MessageSources,
    people: ChatPeople,
    unreadAfterId: Long,
    now: Instant,
    formatter: ChatTimeFormatter,
): ChatContent {
    val history = messages.state.history
    val load = messages.pageLoad
    val error = load.error
    val shown = load.shown
    return when {
        // Stage 9.1, as the official client: the list is whatever messages the history
        // holds, driven by TDLib's update stream — rendering them never waits for the
        // opening state machine to declare a shown window. History that landed by any
        // path (local read, sync update, a page merge) shows at once, and no loading or
        // error state covers messages already held. The anchor is the opening's once it
        // lands; until then the newest message, which the opening then re-anchors from.
        history.messages.isNotEmpty() -> {
            val items =
                map(
                    ItemSources(
                        chat = chat,
                        messages = messages.state,
                        people = people,
                        unreadAfterId = unreadAfterId,
                        today = now.atZone(formatter.zone).toLocalDate(),
                        timeFormatter = formatter,
                        now = now,
                    ),
                )
            ChatContent.Content(
                items = items,
                reachedStart = history.reachedStart,
                // Stage 7.3: once the window reaches an end, that end's page
                // indicator/error is gone even if its load flag has not cleared
                // yet (a page that timed out here may still land behind and
                // prove the end). A jump's indicator is not gated: it loads a
                // different window, not the next page of this one.
                isLoadingOlder = load.isFindingMessage || (load.isLoading && !history.reachedStart),
                olderError = error.takeUnless { history.reachedStart },
                reachedEnd = history.reachedEnd,
                isLoadingNewer = load.isFindingNewest || (load.isLoadingNewer && !history.reachedEnd),
                newerError = load.newerError.takeUnless { history.reachedEnd },
                anchor = shown?.anchor ?: ListAnchor(target = AnchorTarget.Newest),
                isSyncing = load.isSyncing,
            )
        }

        shown == null -> {
            load.openError?.let(ChatContent::Error) ?: ChatContent.Loading
        }

        error != null -> {
            ChatContent.Error(error)
        }

        // Stage 9.0: shown but empty with an opening error is that error, not Loading
        // forever (the empty-window heal in ChatWindow sets it once its silent reloads
        // are exhausted).
        load.openError != null -> {
            ChatContent.Error(load.openError)
        }

        history.reachedStart -> {
            ChatContent.Empty
        }

        else -> {
            ChatContent.Loading
        }
    }
}

/** The state with [sendAs] on the composer, where the user can write and is not editing: an edit keeps its sender. */
private fun ChatUiState.withSendAs(sendAs: SendAsChoice?): ChatUiState {
    val available = composer as? ComposerUiState.Available ?: return this
    return copy(composer = available.copy(sendAs = sendAs.takeIf { available.bar !is ComposerBar.Edit }))
}

/**
 * The location or venue of loaded message [messageId], as the effect that shows it in a maps app, named after the
 * venue; null for other messages.
 */
private fun ChatUiState.locationOf(messageId: Long): ChatEffect.OpenLocation? {
    val bubble =
        (content as? ChatContent.Content)
            ?.items
            ?.firstOrNull { it is ChatItem.Bubble && it.id == messageId } as? ChatItem.Bubble
    return bubble?.content?.openLocation()
}

/**
 * The document of the loaded message that [event] names, its file downloaded, as the effect that opens it in another
 * app; null for other messages and for files not on the device. Documents of chats that protect their content open
 * too: Telegram lets them be viewed, only not saved (`has_protected_content`), and Pingogram offers no saving here.
 */
private fun ChatUiState.fileToOpen(
    event: ChatEvent.OpenFile,
    transfers: ChatTransfers,
): ChatEffect? {
    val bubble = items.firstOrNull { it is ChatItem.Bubble && it.id == event.messageId } as? ChatItem.Bubble
    val document = (bubble?.content as? MessageContent.Document)?.document?.takeIf { it.file.id == event.fileId }
    val path = (transfers.fileStates.value[event.fileId] as? FileState.Downloaded)?.path ?: return null
    return when {
        document == null -> null

        // A picture sent as a file opens in the app's own viewer rather than asking for another app.
        document.isViewableImage -> ChatEffect.OpenMedia(event.messageId)

        else -> ChatEffect.OpenFile(path, document.mimeType.ifBlank { null })
    }
}

/**
 * The photo, video or GIF of loaded message [messageId], an album's item too, as the effect that opens it in the media
 * viewer; null for other messages. Video messages stay where they are, and so does self-destructing media, which needs
 * a viewer of its own (a timer once opened, screenshots blocked).
 */
private fun ChatUiState.mediaToOpen(messageId: Long): ChatEffect.OpenMedia? {
    val content =
        items.firstNotNullOfOrNull { item ->
            val bubble = item as? ChatItem.Bubble
            val album = bubble?.album
            when {
                album != null -> album.items.getOrNull(album.messageIds.indexOf(messageId))
                bubble != null && bubble.id == messageId -> bubble.content
                else -> null
            }
        }
    if (isRichMediaId(messageId)) return richMediaToOpen(messageId)
    return if (content?.opensInViewer == true) ChatEffect.OpenMedia(messageId) else null
}

/** The items shown, none while there is no content. */
private val ChatUiState.items: List<ChatItem>
    get() = (content as? ChatContent.Content)?.items.orEmpty()

/** The title and photo of chat [id], then every change of them; null while TDLib has not announced the chat. */
internal fun ChatRepository.chatRef(id: Long): Flow<ChatRef?> =
    chat(id)
        .map { chat -> chat?.let { ChatRef(it.id, it.title, it.photo) } }
        .distinctUntilChanged()

/** This set without [id] if it holds it, else with it. */
private fun PersistentSet<Long>.toggling(id: Long): PersistentSet<Long> = if (id in this) removing(id) else adding(id)
