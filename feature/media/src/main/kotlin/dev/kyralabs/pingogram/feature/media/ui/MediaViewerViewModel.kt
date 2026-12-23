package dev.kyralabs.pingogram.feature.media.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.map
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.common.result.onSuccess
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatMediaPage
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.ForwardOptions
import dev.kyralabs.pingogram.core.domain.model.MediaFavorite
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageProperties
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.MessageThread
import dev.kyralabs.pingogram.core.domain.model.PowerSaving
import dev.kyralabs.pingogram.core.domain.model.ReactionType
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.model.Video
import dev.kyralabs.pingogram.core.domain.model.isRichMediaId
import dev.kyralabs.pingogram.core.domain.model.richMediaMessageId
import dev.kyralabs.pingogram.core.domain.repository.ChatMediaRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.MediaFavoriteRepository
import dev.kyralabs.pingogram.core.domain.repository.MediaStyleRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageThreadRepository
import dev.kyralabs.pingogram.core.domain.repository.PowerSavingPolicy
import dev.kyralabs.pingogram.core.domain.repository.SharedStorageRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.navigation.MediaViewerRoute
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.feature.media.pip.PictureInPictureVideos
import dev.kyralabs.pingogram.feature.media.pip.PipVideo
import dev.kyralabs.pingogram.feature.media.ui.player.PlaySource
import dev.kyralabs.pingogram.feature.media.ui.player.VideoKind
import dev.kyralabs.pingogram.feature.media.ui.player.VideoPlayer
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject

/**
 * The full-screen media viewer (`REQUIREMENTS.md` FR-C10) of the photo, video or GIF the route opens it on, among the
 * chat's media of that kind ([ChatMediaRepository]), as [uiState]. Events come in through [onEvent].
 *
 * - **Loading**: the opened message alone first ([ChatMediaRepository.opened], from TDLib's memory, so its page shows
 *   at once and the photo grows into it), then older and newer pages while the current item is within
 *   [PREFETCH_DISTANCE] of either end of what is loaded, one at a time on each side, until each end ([MediaWindow]).
 *   A failed first page shows [MediaViewerUiState.Error] until [MediaViewerEvent.Retry]; a deleted or unshowable
 *   message [MediaViewerUiState.Unavailable]. A failed page on a side is silent (stage 7.5: paging is
 *   automatic, never a toast) and is not retried by itself: turning the page, or [MediaViewerEvent.Retry],
 *   tries again.
 * - **The current item** is the page the pager settled on ([MediaViewerEvent.PageSettled]), kept in the
 *   [SavedStateHandle]: after process death the viewer opens on it again.
 * - **Position**: "N of total" ([MediaCount]) from TDLib's position of the opened message and its counts, or from the
 *   loaded media once an end is reached (secret chats, where TDLib cannot tell a position).
 * - **Deletions** ([ChatMediaRepository.deletedMessages]) drop items; a deleted current item gives way to the one
 *   that takes its place, and the viewer shows [MediaViewerUiState.Unavailable] once nothing is left.
 * - **Files** ([MediaDownloads]): the shown item's full file downloads at visible priority, its neighbours' at
 *   prefetch priority; downloads of items more than two pages away, and those left when the viewer closes, are
 *   cancelled. The files of the shown item and its neighbours are followed into [MediaViewerUiState.Content.files].
 * - **Playback** ([MediaPlayback]): the current item's video or GIF plays on the one [VideoPlayer] once its file is
 *   on the device and the screen is started; it pauses when the page changes or the screen stops, and the player is
 *   released with the view model. While power saving turns autoplay off (`PowerSaving.noAutoplay`), it waits for a
 *   tap on its play button instead.
 * - **Spoilers**: hidden until tapped ([MediaViewerEvent.RevealSpoiler]), except the opened item's.
 * - **Share, Save and Copy** ([MediaSharing]): offered where Telegram lets the content leave it; the current item's
 *   file goes to the share sheet ([MediaViewerEffect.ShareFile]), into the gallery through the
 *   [SharedStorageRepository], after the storage permission on Android 8–9, or a photo to the clipboard
 *   ([MediaViewerEffect.CopyImage]), once it is downloaded.
 * - **Delete** ([MediaDeletion]): offered where TDLib allows it, after a confirmation; deleting the last item closes
 *   the viewer ([MediaViewerEffect.Close]).
 * - **Forward**: offered where TDLib allows it (never for protected content, `MediaDeletion` asks), it opens the
 *   forward sheet for the current item's message ([MediaViewerEffect.Forward]).
 * - **The Douyin-style rail** (Stage 7.0, [MediaActions.douyinStyle], the saved [MediaStyleRepository] preference,
 *   on by default): the heart toggles the user's ❤️ reaction where TDLib offers it (silently not where it does
 *   not), the star favorites the current item — its whole album — into Saved Messages and unfavorites it by
 *   deleting exactly those copies ([MediaFavoriteRepository] keeps the map), and the comment button opens the
 *   item's thread in a drawer ([MediaCommentsState]) that sending a comment reloads. The loaded window's messages
 *   are snapshots TDLib does not refresh here, so a heart or reply count changed from the rail is kept as a local
 *   override over the snapshot. Turning the page closes the drawer.
 * - **Secret chats**: [isSecretChat], for which the screen keeps the window secure, as the conversation does.
 * - **Show in chat** opens the conversation at the current item's message ([MediaViewerEffect.ShowInChat]).
 * - **Items** are mapped on [dispatcher] by a [MediaItemMapper]: senders' names, and dates in the zone, the language
 *   and the 12- or 24-hour setting of the moment. The state runs while the screen collects it, and 5 s after.
 *
 * It takes one repository per kind of data, plus the player, file actions, clock, dispatcher, scope, language and
 * time patterns that tests replace, hence `LongParameterList` is suppressed; and one function per kind of work it does
 * itself (loading, paging, spoilers, deletions, picture-in-picture), hence `TooManyFunctions`.
 */
@Suppress("LongParameterList", "TooManyFunctions")
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MediaViewerViewModel internal constructor(
    route: MediaViewerRoute,
    private val savedStateHandle: SavedStateHandle,
    private val mediaRepository: ChatMediaRepository,
    fileRepository: FileRepository,
    private val userRepository: UserRepository,
    private val chatRepository: ChatRepository,
    private val messageActions: MessageActionRepository,
    private val messageRepository: MessageRepository,
    private val messageThreadRepository: MessageThreadRepository,
    private val mediaStyleRepository: MediaStyleRepository,
    private val mediaFavoriteRepository: MediaFavoriteRepository,
    clock: WallClock,
    timePatterns: TimePatterns,
    dispatcher: CoroutineDispatcher,
    private val applicationScope: CoroutineScope,
    locale: () -> Locale,
    private val videoPlayer: VideoPlayer,
    sharedStorage: SharedStorageRepository,
    private val pictureInPicture: PictureInPictureVideos,
    powerSaving: Flow<PowerSaving> = flowOf(PowerSaving.None),
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        mediaRepository: ChatMediaRepository,
        fileRepository: FileRepository,
        userRepository: UserRepository,
        chatRepository: ChatRepository,
        messageActions: MessageActionRepository,
        messageRepository: MessageRepository,
        messageThreadRepository: MessageThreadRepository,
        mediaStyleRepository: MediaStyleRepository,
        mediaFavoriteRepository: MediaFavoriteRepository,
        clock: WallClock,
        timePatterns: TimePatterns,
        @Dispatcher(Default) dispatcher: CoroutineDispatcher,
        @ApplicationScope applicationScope: CoroutineScope,
        videoPlayer: VideoPlayer,
        sharedStorage: SharedStorageRepository,
        pictureInPicture: PictureInPictureVideos,
        powerSaving: PowerSavingPolicy,
    ) : this(
        savedStateHandle.toRoute<MediaViewerRoute>(),
        savedStateHandle,
        mediaRepository,
        fileRepository,
        userRepository,
        chatRepository,
        messageActions,
        messageRepository,
        messageThreadRepository,
        mediaStyleRepository,
        mediaFavoriteRepository,
        clock,
        timePatterns,
        dispatcher,
        applicationScope,
        Locale::getDefault,
        videoPlayer,
        sharedStorage,
        pictureInPicture,
        powerSaving.inEffect,
    )

    private val chatId = route.chatId

    /**
     * What is loaded and which item is current, changed together, on the main thread only. Loaded from the start
     * when memory holds the opened message ([ChatMediaRepository.knownOpened]): the photo has its page at once.
     */
    private val viewer: MutableStateFlow<Viewer> =
        run {
            val current = savedStateHandle.get<Long>(KEY_CURRENT) ?: route.messageId
            MutableStateFlow(Viewer(knownLoad(current), current))
        }

    private val revealedSpoilers = MutableStateFlow<PersistentSet<Long>>(persistentSetOf(route.messageId))

    /**
     * Hearts and reply counts changed from the rail (Stage 7.0), by item message id, over the loaded snapshots,
     * which TDLib does not refresh in this viewer.
     */
    private val heartOverrides = MutableStateFlow<PersistentMap<Long, HeartState>>(persistentMapOf())
    private val replyCountOverrides = MutableStateFlow<PersistentMap<Long, Int>>(persistentMapOf())

    /** The items whose favorite or unfavorite is still running, by item message id. */
    private val favoritePendingIds = MutableStateFlow<PersistentSet<Long>>(persistentSetOf())

    /** The items whose heart toggle is still running; main thread only. */
    private val heartPendingIds = mutableSetOf<Long>()

    /** The comment drawer (Stage 7.0), of the item [commentsForId] names while it is open. */
    private val commentsState = MutableStateFlow<MediaCommentsState>(MediaCommentsState.Closed)
    private var commentsJob: Job? = null
    private var commentsForId: Long? = null
    private var commentsThread: MessageThread? = null

    /** The sides loading a page, and those whose last page failed; main thread only. */
    private val loadingEdges = mutableSetOf<Edge>()
    private val failedEdges = mutableSetOf<Edge>()
    private var firstPage: Job? = null

    private val mapper = MediaItemMapper(clock, timePatterns, locale)

    private val effectChannel = Channel<MediaViewerEffect>(Channel.BUFFERED)

    /** One-off effects for the screen: snackbars. */
    val effects: Flow<MediaViewerEffect> = effectChannel.receiveAsFlow()

    private val sharing =
        MediaSharing(
            canBeSaved = { id -> mediaRepository.canBeSaved(chatId, messageIdOf(id)) },
            isProtected = chatRepository.chat(chatId).map { chat -> chat?.hasProtectedContent != false },
            sharedStorage = sharedStorage,
            savedStateHandle = savedStateHandle,
            scope = viewModelScope,
            effects = effectChannel,
        )

    private val deletion =
        MediaDeletion(
            properties = { id -> messageActions.properties(chatId, messageIdOf(id)).map { it.forItem(id) } },
            delete = { messageId, forEveryone -> messageActions.delete(chatId, listOf(messageId), forEveryone) },
            scope = viewModelScope,
            onFailure = { error -> effectChannel.showError(error, "user:media-delete") },
            // Deleting the last item closes the viewer; TDLib's report of the deletion may come before or after.
            onDeleted = { messageId ->
                if (viewer.value.showsNothingBut(messageId)) effectChannel.trySend(MediaViewerEffect.Close)
            },
        )

    private val downloads =
        MediaDownloads(fileRepository, viewModelScope) { source, error ->
            sharing.onDownloadFailed()
            // Stage 7.5: only the user's explicit save may toast; shown/prefetch downloads are silent.
            if (source.startsWith(ErrorToastGuard.USER_PREFIX)) {
                effectChannel.showError(error, source)
            } else {
                ErrorToastGuard.silent(source, error)
            }
        }

    /**
     * The videos that were given where to start: a link's or a sender's start time applies once, and never over a
     * return.
     */
    private val startedAt = mutableSetOf<Long>()

    /** The live photo held now, whose motion plays while it is ([MediaViewerEvent.HoldLivePhoto]); null for none. */
    private val heldLivePhoto = MutableStateFlow<Long?>(null)

    private val playback =
        MediaPlayback(videoPlayer, viewModelScope) { effectChannel.trySend(MediaViewerEffect.PlaybackFailed) }.apply {
            // The speed chosen before process death holds again.
            savedStateHandle.get<Float>(KEY_SPEED)?.takeIf { it in PlaybackSpeeds }?.let(::setSpeed)
            // Picture-in-picture gave this video back: it plays on from where the window left it.
            val returned = pictureInPicture.takeReturn(chatId, route.messageId)
            if (returned != null) {
                startedAt += returned.messageId
                startAt(returned.messageId, returned.positionMillis)
            } else {
                // A message link's `?t=` wins over the time the sender marked.
                route.startSeconds?.takeIf { it > 0 }?.let { seconds ->
                    startedAt += route.messageId
                    startAt(route.messageId, seconds * MILLIS_PER_SECOND)
                }
            }
        }

    /** The last [files], whose states carry over while the next ones are subscribed; main thread only. */
    private var knownFiles: Map<Int, FileState> = emptyMap()

    /** The states of the files of the current item and its neighbours, while they are those. */
    private val files: StateFlow<ImmutableMap<Int, FileState>> =
        viewer
            .map { it.nearbyFileIds() }
            .distinctUntilChanged()
            .flatMapLatest { ids -> fileRepository.statesOf(ids, knownFiles) }
            .onEach { knownFiles = it }
            .stateIn(viewModelScope, SharingStarted.Eagerly, persistentMapOf())

    /** The chats that sent loaded media (channels, groups' anonymous admins), by id: their titles and avatars. */
    private val senderChats: Flow<ImmutableMap<Long, Chat>> =
        viewer
            .map { it.senderChatIds() }
            .distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.isEmpty()) {
                    flowOf(persistentMapOf())
                } else {
                    combine(ids.map { id -> chatRepository.chat(id).map { chat -> id to chat } }) { chats ->
                        chats.mapNotNull { (id, chat) -> chat?.let { id to it } }.toMap().toImmutableMap()
                    }
                }
            }.distinctUntilChanged()

    /** The items, mapped on [dispatcher], with the rail's heart and reply-count overrides over the snapshots. */
    private val listing: Flow<Listing> =
        combine(
            viewer,
            revealedSpoilers,
            userRepository.profiles,
            senderChats,
            combine(heartOverrides, replyCountOverrides) { hearts, replies -> hearts to replies },
        ) { viewer, revealed, users, chats, overrides ->
            val mapped = viewer.window?.let { mapper.map(it, revealed, users, chats) } ?: persistentListOf()
            val (hearts, replies) = overrides
            val items =
                if (hearts.isEmpty() && replies.isEmpty()) {
                    mapped
                } else {
                    mapped
                        .map { item ->
                            val heart = hearts[item.messageId]
                            val replyCount = replies[item.messageId]
                            if (heart == null && replyCount == null) {
                                item
                            } else {
                                item.copy(
                                    heartCount = heart?.count ?: item.heartCount,
                                    heartChosen = heart?.chosen ?: item.heartChosen,
                                    replyCount = replyCount ?: item.replyCount,
                                )
                            }
                        }.toImmutableList()
                }
            Listing(viewer.load, items, viewer.currentId)
        }.flowOn(dispatcher)

    /**
     * The player for the video surface of the item in the player ([MediaViewerUiState.Content.playback]); null before
     * anything played. Not state: it exists once the playback in [uiState] does.
     */
    internal val surfacePlayer: Player? get() = videoPlayer.surfacePlayer

    /** The current item's message id while it is loaded. */
    private val currentId: Flow<Long?> = viewer.map { it.loadedCurrentId }.distinctUntilChanged()

    /** The current item's favorite entry, while it has one (Stage 7.0); eager, so the star is right at once. */
    private val favoriteEntry: StateFlow<MediaFavorite?> =
        currentId
            .flatMapLatest { id ->
                if (id == null) flowOf(null) else mediaFavoriteRepository.favorite(chatId, messageIdOf(id))
            }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Which chrome shows (Stage 7.0), the saved preference; Douyin-style until it is read, as it defaults. */
    private val douyinStyle: StateFlow<Boolean> =
        mediaStyleRepository.douyinStyle.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    /** What the rail shows beyond the toolbar's own offers: the chat's kind, the star, and the chrome. */
    private val railActions: Flow<RailActions> =
        combine(
            chatRepository.chat(chatId),
            favoriteEntry,
            favoritePendingIds,
            currentId,
            douyinStyle,
        ) { chat, favorite, pending, id, style ->
            RailActions(
                isChannel = (chat?.type as? ChatType.Supergroup)?.isChannel == true,
                // The entry of the item before a page turn can still be here for a moment: only this item's counts.
                isFavorite = favorite != null && id != null && favorite.messageId == messageIdOf(id),
                favoritePending = id != null && id in pending,
                douyinStyle = style,
            )
        }

    /** What the toolbar and the rail offer for the current item. */
    private val actions: Flow<MediaActions> =
        combine(
            sharing.state(currentId),
            deletion.state(currentId),
            deletion.forwardAvailability(currentId),
            playback.speed,
            railActions,
        ) { actions, deletion, availability, speed, rail ->
            actions.copy(
                canForward = availability == ForwardAvailability.Allowed,
                canDelete = deletion.canDelete,
                deleteConfirmation = deletion.confirmation,
                speed = speed,
                forwardAvailability = availability,
                isChannel = rail.isChannel,
                isFavorite = rail.isFavorite,
                favoritePending = rail.favoritePending,
                douyinStyle = rail.douyinStyle,
            )
        }

    /**
     * The download progress of the shown item's and its neighbours' files, by file id: kept out of [uiState], whose
     * file states say only whether each downloads ([LocalFileProgress]).
     */
    val downloadProgress: StateFlow<ImmutableMap<Int, Float>> =
        files
            .map(::progressOf)
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), persistentMapOf())

    /**
     * The media is a secret chat's (`REQUIREMENTS.md` FR-E1): the screen keeps the window secure while it shows it, as
     * the conversation does. False until the chat is known.
     */
    val isSecretChat: StateFlow<Boolean> =
        chatRepository
            .chat(chatId)
            .map { it?.type is ChatType.Secret }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), false)

    val uiState: StateFlow<MediaViewerUiState> =
        combine(
            listing,
            files.map(::withoutProgress).distinctUntilChanged(),
            playback.state,
            actions,
            commentsState,
            ::uiStateOf,
        )
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialUiState(userRepository, chatRepository),
            )

    init {
        addCloseable {
            playback.release()
            downloads.cancelAll(files.value, applicationScope)
        }
        viewModelScope.launch { mediaRepository.deletedMessages(chatId).collect(::onDeleted) }
        viewModelScope.launch { powerSaving.collect { playback.setAutoplay(!it.noAutoplay) } }
        // Stage 7.0: Douyin-style videos loop, the original chrome plays once.
        viewModelScope.launch { douyinStyle.collect { playback.setLoopVideos(it) } }
        viewModelScope.launch {
            combine(viewer, files, heldLivePhoto, ::Triple).collect { (viewer, files, held) ->
                focus(viewer, files, held)
            }
        }
        val window = viewer.value.window
        if (window != null) afterFirstPage(window, viewer.value.currentId) else loadOpened(viewer.value.currentId)
    }

    fun onEvent(event: MediaViewerEvent) {
        when (event) {
            MediaViewerEvent.Started -> {
                playback.setStarted(true)
            }

            MediaViewerEvent.Stopped -> {
                playback.setStarted(false)
            }

            is MediaViewerEvent.PageSettled -> {
                onPageSettled(event.messageId)
            }

            MediaViewerEvent.Retry -> {
                retry()
            }

            is MediaViewerEvent.RevealSpoiler -> {
                revealedSpoilers.update { it.adding(event.messageId) }
            }

            MediaViewerEvent.PlayPause, is MediaViewerEvent.HoldLivePhoto, is MediaViewerEvent.Seek,
            is MediaViewerEvent.SeekBy, is MediaViewerEvent.SetMuted, MediaViewerEvent.CancelStream,
            // ControlsHidden is ControlsHintViewModel's, which the route hands it: nothing here.
            MediaViewerEvent.ControlsHidden,
            -> {
                onPlaybackEvent(event)
            }

            MediaViewerEvent.PictureInPicture -> {
                toPictureInPicture()
            }

            is MediaViewerEvent.SetSpeed -> {
                setSpeed(event.speed)
            }

            MediaViewerEvent.Share, MediaViewerEvent.Save, MediaViewerEvent.Copy -> {
                event.mediaAction?.let(::startAction)
            }

            MediaViewerEvent.Delete, is MediaViewerEvent.DeleteConfirmed, MediaViewerEvent.DeleteDismissed -> {
                onDeletionEvent(event)
            }

            MediaViewerEvent.ShowInChat -> {
                showInChat()
            }

            is MediaViewerEvent.MakeSticker -> {
                makeSticker(event.fileId)
            }

            MediaViewerEvent.Forward -> {
                val current = viewer.value.loadedCurrentId?.takeIf(deletion::allowsForward)
                current?.let { effectChannel.trySend(MediaViewerEffect.Forward(chatId, messageIdOf(it))) }
            }

            is MediaViewerEvent.StoragePermissionChecked -> {
                sharing.permission.onChecked(event.showRationale)
            }

            is MediaViewerEvent.StorageRationaleAnswered -> {
                sharing.permission.onRationaleAnswered(event.proceed)
            }

            is MediaViewerEvent.StoragePermissionResult -> {
                sharing.permission.onResult(event.granted)
            }

            MediaViewerEvent.ToggleHeart -> {
                toggleHeart()
            }

            MediaViewerEvent.ToggleFavorite -> {
                toggleFavorite()
            }

            MediaViewerEvent.OpenComments -> {
                openComments()
            }

            MediaViewerEvent.CloseComments -> {
                closeComments()
            }

            MediaViewerEvent.RetryComments -> {
                openComments(force = true)
            }

            is MediaViewerEvent.SendComment -> {
                sendComment(event.text)
            }

            MediaViewerEvent.ToggleMediaStyle -> {
                toggleMediaStyle()
            }
        }
    }

    /**
     * Shares, saves or copies the current item ([MediaSharing.start]); a Save of a file still on its way makes its
     * download the user's, on the downloads list and in the transfers notification ([MediaDownloads.requestForSave]).
     */
    private fun startAction(action: MediaAction) {
        val target = sharing.start(action) ?: return
        if (action == MediaAction.Save) {
            downloads.requestForSave(target.media.fileId, chatId, messageIdOf(target.messageId), files.value)
        }
    }

    /** Opens the conversation at the current item's message. */
    private fun showInChat() {
        val current = viewer.value.loadedCurrentId ?: return
        effectChannel.trySend(MediaViewerEffect.ShowInChat(chatId, messageIdOf(current)))
    }

    /** Opens the sticker maker on the photo of file [fileId], only where Telegram lets its content leave the chat. */
    private fun makeSticker(fileId: Int) {
        val content = uiState.value as? MediaViewerUiState.Content
        if (content?.actions?.canSave == true) effectChannel.trySend(MediaViewerEffect.MakeSticker(fileId))
    }

    /** The loaded message of the current item; null while there is none. */
    private fun currentMessage(): Message? {
        val state = viewer.value
        return state.window?.messages?.firstOrNull { it.id == state.currentId }
    }

    /**
     * The rail's heart (Stage 7.0): the user's ❤️ reaction on the current item goes on or comes off. Adding first
     * asks TDLib which reactions the message offers: where the heart is not among them (a channel or group that
     * does not offer it), the tap does nothing at all rather than failing loudly. The count moves at once, as a
     * local override over the snapshot, and moves back where TDLib refuses the change.
     */
    private fun toggleHeart() {
        val message = currentMessage() ?: return
        if (!heartPendingIds.add(message.id)) return
        val previous = heartOverrides.value[message.id]
        val snapshot = message.interactionInfo.heartReaction()
        val chosen = previous?.chosen ?: snapshot?.isChosen ?: false
        val count = previous?.count ?: snapshot?.totalCount ?: 0
        viewModelScope.launch {
            try {
                val realId = messageIdOf(message.id)
                val emoji = if (chosen) HEART_EMOJI else availableHeartEmoji(realId) ?: return@launch
                heartOverrides.update {
                    it.putting(message.id, HeartState((count + if (chosen) -1 else 1).coerceAtLeast(0), !chosen))
                }
                val result =
                    if (chosen) {
                        messageActions.removeReaction(chatId, realId, ReactionType.Emoji(emoji))
                    } else {
                        messageActions.addReaction(chatId, realId, ReactionType.Emoji(emoji))
                    }
                if (result is Outcome.Failure) {
                    heartOverrides.update { overrides ->
                        if (previous == null) {
                            overrides.removing(message.id)
                        } else {
                            overrides.putting(message.id, previous)
                        }
                    }
                }
            } finally {
                heartPendingIds.remove(message.id)
            }
        }
    }

    /** The heart emoji as TDLib offers it for message [messageId]; null where it does not offer it. */
    private suspend fun availableHeartEmoji(messageId: Long): String? {
        val available = messageActions.availableReactions(chatId, messageId).getOrNull() ?: return null
        return (available.top + available.recent + available.popular)
            .filterIsInstance<ReactionType.Emoji>()
            .firstOrNull { it.emoji.isHeartEmoji() }
            ?.emoji
    }

    /**
     * The rail's star (Stage 7.0): favorites the current item into Saved Messages, or unfavorites it. An album
     * favorites and unfavorites as a whole. Where TDLib says the message cannot be forwarded (protected content),
     * nothing is attempted: the rail shows the star dimmed with its reason. A failure leaves the star as it was,
     * with a snackbar saying why.
     */
    private fun toggleFavorite() {
        val message = currentMessage() ?: return
        if (message.id in favoritePendingIds.value) return
        favoritePendingIds.update { it.adding(message.id) }
        viewModelScope.launch {
            try {
                val entry = mediaFavoriteRepository.favorite(chatId, messageIdOf(message.id)).first()
                when {
                    entry != null -> unfavorite(entry)
                    deletion.availability(message.id) == ForwardAvailability.Blocked -> Unit
                    else -> favorite(message)
                }
            } finally {
                favoritePendingIds.update { it.removing(message.id) }
            }
        }
    }

    /** Forwards [message] (its whole album) into Saved Messages and keeps the map to the copies. */
    private suspend fun favorite(message: Message) {
        val album = albumMessages(message)
        val ids = album.map { messageIdOf(it.id) }.distinct()
        val myId = userRepository.myUserId.value ?: return
        val savedChat =
            when (val result = chatRepository.privateChat(myId)) {
                is Outcome.Success -> result.value
                is Outcome.Failure -> return effectChannel.showError(result.error, "user:media-favorite")
            }
        val copies =
            when (
                val result =
                    messageActions.forwardReturningIds(chatId, ids, savedChat.id, null, ForwardOptions())
            ) {
                is Outcome.Success -> result.value
                is Outcome.Failure -> return effectChannel.showError(result.error, "user:media-favorite")
            }
        if (copies.isEmpty()) {
            // Forwarded, but the copies cannot be named, so the favorite could never be undone: not kept.
            effectChannel.showError(DomainError.SendingNotAllowed, "user:media-favorite")
            return
        }
        var kept = true
        for (id in ids) {
            val saved = mediaFavoriteRepository.save(MediaFavorite(chatId, id, savedChat.id, copies))
            if (saved is Outcome.Failure) kept = false
        }
        if (!kept) {
            // The map could not be written: take the copies back out rather than leave a favorite the star
            // does not know.
            messageActions.delete(savedChat.id, copies, forEveryone = false)
            mediaFavoriteRepository.removeBySaved(savedChat.id, copies)
            effectChannel.showError(
                DomainError.Unknown(code = 0, message = "Favorite not saved"),
                "user:media-favorite",
            )
        }
    }

    /** Deletes the copies [entry] names from Saved Messages and drops the map to them, the album's entries too. */
    private suspend fun unfavorite(entry: MediaFavorite) {
        val deleted = messageActions.delete(entry.savedChatId, entry.savedMessageIds, forEveryone = false)
        if (deleted is Outcome.Failure && deleted.error != DomainError.NotFound) {
            // The copies are still there: the star stays lit.
            effectChannel.showError(deleted.error, "user:media-favorite")
            return
        }
        mediaFavoriteRepository
            .removeBySaved(entry.savedChatId, entry.savedMessageIds)
            .onFailure { error -> effectChannel.showError(error, "user:media-favorite") }
    }

    /** The loaded messages of [message]'s album, itself among them; just it where it stands alone. */
    private fun albumMessages(message: Message): List<Message> {
        if (message.mediaAlbumId == 0L) return listOf(message)
        val album = viewer.value.window?.messages?.filter { it.mediaAlbumId == message.mediaAlbumId }.orEmpty()
        return album.ifEmpty { listOf(message) }
    }

    /**
     * The comment drawer opens for the current item (Stage 7.0; three states kept
     * apart in Stage 7.3). The thread is always asked for — channel post and
     * group message alike go through `getMessageThread(chatId, messageId)`,
     * which answers with the discussion group / the group itself and the thread
     * id the history is then read by — because a null reply count alone does
     * not prove comments are off (a group message nobody replied to yet has
     * none, and is exactly the "first comment" case). Only no known count plus
     * TDLib having no thread is [MediaCommentsState.Unavailable]; a known count
     * (the drawer's title already shows it) or any other failure is
     * [MediaCommentsState.Failed] with a retry, and no toast duplicates it.
     * [force] reloads the same item from the error state's retry.
     */
    private fun openComments(force: Boolean = false) {
        val message = currentMessage() ?: return
        if (!force && commentsForId == message.id && commentsState.value != MediaCommentsState.Closed) return
        commentsForId = message.id
        commentsThread = null
        val knownCount = replyCountOverrides.value[message.id] ?: message.interactionInfo?.replyCount
        commentsState.value = MediaCommentsState.Loading
        commentsJob?.cancel()
        commentsJob =
            viewModelScope.launch {
                val result =
                    withTimeoutOrNull(COMMENTS_LOAD_TIMEOUT_MILLIS) {
                        messageThreadRepository.thread(chatId, messageIdOf(message.id))
                    } ?: Outcome.Failure(DomainError.Network)
                when (result) {
                    is Outcome.Success -> {
                        commentsThread = result.value
                        refreshComments(
                            message.id,
                            result.value,
                            expectedCount = maxOf(result.value.replyCount, knownCount ?: 0),
                        )
                    }

                    is Outcome.Failure -> {
                        ErrorToastGuard.silent("comment-load", result.error)
                        if (commentsForId == message.id) {
                            commentsState.value =
                                if (result.error == DomainError.NotFound && knownCount == null) {
                                    MediaCommentsState.Unavailable
                                } else {
                                    MediaCommentsState.Failed(result.error)
                                }
                        }
                    }
                }
            }
    }

    /** The drawer closes, and its loading with it; turning the page closes it too. */
    private fun closeComments() {
        commentsJob?.cancel()
        commentsJob = null
        commentsForId = null
        commentsThread = null
        commentsState.value = MediaCommentsState.Closed
    }

    /**
     * The newest page of [thread]'s comments into the drawer of item [itemId], oldest first: the history's newest
     * page ([MessageRepository.loadNewest], a page of fifty), reversed from the history's newest-first order.
     * [expectedCount] is how many replies the thread is known to have: an empty
     * page against a positive count is a failed load (a superseded load answers
     * silent success with nothing applied, stage 7.2), retried once and then
     * [MediaCommentsState.Failed] — never "first comment" and never
     * "comments are not open". [MediaCommentsState.Empty] is only a thread
     * known to have none. Failures show in the drawer alone, no toast.
     */
    private suspend fun refreshComments(
        itemId: Long,
        thread: MessageThread,
        expectedCount: Int,
    ) {
        var messages = loadCommentMessages(itemId, thread) ?: return
        if (messages.isEmpty() && expectedCount > 0) {
            messages = loadCommentMessages(itemId, thread) ?: return
        }
        if (commentsForId != itemId) return
        if (messages.isEmpty() && expectedCount > 0) {
            commentsState.value = MediaCommentsState.Failed(DomainError.Network)
            return
        }
        val comments = mapComments(messages.take(COMMENTS_PAGE).reversed())
        if (commentsForId != itemId) return
        // The title count follows what the thread actually holds.
        val count = maxOf(expectedCount, comments.size)
        if (count > 0 && replyCountOverrides.value[itemId] != count) {
            replyCountOverrides.update { it.putting(itemId, count) }
        }
        commentsState.value =
            if (comments.isEmpty()) MediaCommentsState.Empty else MediaCommentsState.Loaded(comments)
    }

    /**
     * One bounded newest-page load of [thread]'s history, its messages newest
     * first; null when it failed (the drawer then shows
     * [MediaCommentsState.Failed], unless it has moved on) or timed out.
     */
    private suspend fun loadCommentMessages(
        itemId: Long,
        thread: MessageThread,
    ): List<Message>? {
        val loaded =
            withTimeoutOrNull(COMMENTS_LOAD_TIMEOUT_MILLIS) {
                messageRepository.loadNewest(thread.chatId, thread.topic)
            } ?: Outcome.Failure(DomainError.Network)
        if (loaded is Outcome.Failure) {
            ErrorToastGuard.silent("comment-load", loaded.error)
            if (commentsForId == itemId) commentsState.value = MediaCommentsState.Failed(loaded.error)
            return null
        }
        return messageRepository.history(thread.chatId, thread.topic).first().messages
    }

    /** The drawer's items for [messages]: names and avatars looked up, text and picture from the content. */
    private suspend fun mapComments(messages: List<Message>): ImmutableList<MediaCommentItem> {
        val users = userRepository.profiles.first()
        val chats =
            messages
                .mapNotNull { (it.sender as? MessageSender.Chat)?.chatId }
                .distinct()
                .mapNotNull { id -> chatRepository.knownChat(id)?.let { id to it } }
                .toMap()
        return messages
            .map { message ->
                MediaCommentItem(
                    id = message.id,
                    sender = commentSenderName(message.sender, users, chats),
                    text = message.content.commentText,
                    date = mapper.formatDate(message.date),
                    avatarFileId = senderAvatarFileId(message.sender, users, chats),
                    imageFileId = message.content.commentImageFileId,
                )
            }.toImmutableList()
    }

    /** A comment's sender in words: a user's full name, a chat's title, "Someone" while neither is known. */
    private fun commentSenderName(
        sender: MessageSender,
        users: Map<Long, User>,
        chats: Map<Long, Chat>,
    ): String =
        when (sender) {
            is MessageSender.User -> {
                users[sender.userId]
                    ?.let { user -> listOf(user.firstName, user.lastName).filter(String::isNotBlank).joinToString(" ") }
                    ?.takeIf(String::isNotBlank)
            }

            is MessageSender.Chat -> {
                chats[sender.chatId]?.title?.takeIf(String::isNotBlank)
            }
        } ?: "Someone"

    /** A comment sent from the drawer: into the open thread, whose list and the item's count then refresh. */
    private fun sendComment(text: String) {
        val itemId = commentsForId ?: return
        val thread = commentsThread ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val sent =
                messageRepository.sendText(
                    thread.chatId,
                    FormattedText(trimmed, persistentListOf()),
                    SendOptions(topic = thread.topic),
                )
            when (sent) {
                is Outcome.Failure -> {
                    effectChannel.showError(sent.error, "user:comment-send")
                }

                is Outcome.Success -> {
                    val base =
                        replyCountOverrides.value[itemId]
                            ?: currentMessage()?.takeIf { it.id == itemId }?.interactionInfo?.replyCount
                            ?: 0
                    replyCountOverrides.update { it.putting(itemId, base + 1) }
                    if (commentsForId == itemId) refreshComments(itemId, thread, expectedCount = base + 1)
                }
            }
        }
    }

    /** The chrome switch (Stage 7.0): the other chrome, saved so Settings → Appearance and the next visit agree. */
    private fun toggleMediaStyle() {
        viewModelScope.launch {
            mediaStyleRepository.setDouyinStyle(!douyinStyle.value).onFailure { error -> effectChannel.showError(error, "user:media-style") }
        }
    }

    /**
     * Hands the video playing to picture-in-picture ([PictureInPictureVideos]), which plays on from its position, and
     * closes the viewer. Never a secret chat's media, which only its window, kept secure, may show.
     */
    private fun toPictureInPicture() {
        val clip =
            viewer.value.window
                ?.messages
                ?.firstOrNull { it.id == viewer.value.currentId }
                ?.content
                ?.toViewerMedia() as? ViewerMedia.Clip
        // The player hands the video over only once the clip may leave the window.
        val (media, handOff) =
            clip?.takeUnless { isSecretChat.value }?.let { c -> playback.handOff()?.let { c to it } } ?: return
        pictureInPicture.start(
            PipVideo(
                chatId = chatId,
                messageId = handOff.target.messageId,
                source = handOff.target.source,
                positionMillis = handOff.positionMillis,
                width = media.video.width,
                height = media.video.height,
            ),
        )
        effectChannel.trySend(MediaViewerEffect.OpenPictureInPicture)
    }

    /** The settled page's item becomes the current one; a side that failed is tried again as the user moves on. */
    private fun onPageSettled(messageId: Long) {
        val state = viewer.value
        val isLoaded = (state.window?.indexOf(messageId) ?: -1) >= 0
        if (messageId == state.currentId || !isLoaded) return
        closeComments()
        viewer.value = state.copy(currentId = messageId)
        savedStateHandle[KEY_CURRENT] = messageId
        failedEdges.clear()
        loadMoreIfNear()
    }

    /** Play or pause tapped, or a live photo held or let go. */
    private fun onPlaybackEvent(event: MediaViewerEvent) {
        when (event) {
            MediaViewerEvent.PlayPause -> {
                playback.playPause()
            }

            is MediaViewerEvent.HoldLivePhoto -> {
                heldLivePhoto.update { held ->
                    if (event.held) event.messageId else held.takeIf { it != event.messageId }
                }
            }

            is MediaViewerEvent.Seek -> {
                playback.seek(event.fraction)
            }

            is MediaViewerEvent.SeekBy -> {
                playback.seekBy(event.seconds)
            }

            MediaViewerEvent.CancelStream -> {
                playback.cancelStream()
            }

            is MediaViewerEvent.SetMuted -> {
                playback.setMuted(event.muted)
            }

            else -> {}
        }
    }

    /** Delete asked for, its question answered, or dismissed. */
    private fun onDeletionEvent(event: MediaViewerEvent) {
        when (event) {
            MediaViewerEvent.Delete -> {
                deletion.request()
            }

            is MediaViewerEvent.DeleteConfirmed -> {
                deletion.confirm(event.forEveryone)
            }

            MediaViewerEvent.DeleteDismissed -> {
                deletion.dismiss()
            }

            else -> {}
        }
    }

    /** Videos play at [speed] from now on, kept across process death; a speed the viewer does not offer is ignored. */
    private fun setSpeed(speed: Float) {
        if (speed !in PlaybackSpeeds) return
        savedStateHandle[KEY_SPEED] = speed
        playback.setSpeed(speed)
    }

    private fun retry() {
        failedEdges.clear()
        when (viewer.value.load) {
            is MediaLoad.Failed -> loadOpened(viewer.value.currentId)
            is MediaLoad.Loaded -> loadMoreIfNear()
            MediaLoad.Loading, MediaLoad.Gone -> Unit
        }
    }

    /** The load of message [messageId] as memory holds it now ([ChatMediaRepository.knownOpened]); loading if not. */
    private fun knownLoad(messageId: Long): MediaLoad =
        messageId
            .takeIf { !isRichMediaId(it) }
            ?.let { mediaRepository.knownOpened(chatId, it) }
            ?.let { page -> windowOf(page, messageId) }
            ?.let(MediaLoad::Loaded)
            ?: MediaLoad.Loading

    /**
     * What [uiState] shows until its sources first answer: the opened item at once when [viewer] starts loaded
     * ([knownLoad]), its sender's name from what [users] and [chats] hold now, its file states, playback and toolbar
     * still to come; loading otherwise.
     */
    private fun initialUiState(
        users: UserRepository,
        chats: ChatRepository,
    ): MediaViewerUiState {
        val viewer = viewer.value
        val window = viewer.window ?: return MediaViewerUiState.Loading
        val senders =
            window.messages
                .mapNotNull { (it.sender as? MessageSender.User)?.userId?.let(users::knownUser) }
                .associateBy { it.id }
        val senderChats = viewer.senderChatIds().mapNotNull { id -> chats.knownChat(id)?.let { id to it } }.toMap()
        val items = mapper.map(window, revealedSpoilers.value, senders, senderChats)
        return uiStateOf(
            Listing(viewer.load, items, viewer.currentId),
            persistentMapOf(),
            null,
            MediaActions(),
            MediaCommentsState.Closed,
        )
    }

    /**
     * Loads message [messageId] alone, replacing whatever was loaded; for a rich message's media ([isRichMediaId]),
     * all of that message's media, which are all the viewer shows then. Not found means the message was
     * deleted or holds no media; other failures can be tried again.
     */
    private fun loadOpened(messageId: Long) {
        firstPage?.cancel()
        viewer.update { it.copy(load = MediaLoad.Loading) }
        firstPage =
            viewModelScope.launch {
                val opened =
                    if (isRichMediaId(messageId)) {
                        mediaRepository.richMedia(chatId, richMediaMessageId(messageId))
                    } else {
                        mediaRepository.opened(chatId, messageId)
                    }
                when (val page = opened) {
                    is Outcome.Success -> onFirstPage(page.value, messageId)
                    is Outcome.Failure -> viewer.update { it.copy(load = page.error.toFailedLoad()) }
                }
            }
    }

    /**
     * Shows the first [page], then loads the pages on either side of it and asks for the position of [messageId]. The
     * repository never leaves the message out; the window does if the viewer cannot show it (a photo without sizes):
     * it is gone.
     */
    private fun onFirstPage(
        page: ChatMediaPage,
        messageId: Long,
    ) {
        val window = windowOf(page, messageId)
        if (window == null) {
            viewer.update { it.copy(load = MediaLoad.Gone) }
            return
        }
        viewer.update { it.copy(load = MediaLoad.Loaded(window)) }
        afterFirstPage(window, messageId)
    }

    /** The first page, [window], shows: the pages on either side of it load, and the position of [messageId] too. */
    private fun afterFirstPage(
        window: MediaWindow,
        messageId: Long,
    ) {
        loadMoreIfNear()
        if (!window.reachedNewest) {
            viewModelScope.launch {
                mediaRepository.position(chatId, window.filter, messageId).onSuccess { position ->
                    updateWindow { it.withPosition(messageId, position) }
                }
            }
        }
    }

    /** Loads a page on each side the current item is near, unless that side is loading, failed or at its end. */
    private fun loadMoreIfNear() {
        // What is loaded is read again for each side: a page can come in while the other side's request starts, when
        // that runs at once (the viewer opened on a message memory holds, from its constructor).
        for (edge in Edge.entries) {
            val state = viewer.value
            val window = state.window ?: return
            val index = window.indexOf(state.currentId).takeIf { it >= 0 } ?: return
            val near = if (edge == Edge.Older) index else window.messages.lastIndex - index
            if (near < PREFETCH_DISTANCE) loadEdge(edge, window)
        }
    }

    private fun loadEdge(
        edge: Edge,
        window: MediaWindow,
    ) {
        val reached = if (edge == Edge.Older) window.reachedOldest else window.reachedNewest
        if (reached || edge in loadingEdges || edge in failedEdges) return
        loadingEdges += edge
        viewModelScope.launch {
            val page =
                when (edge) {
                    Edge.Older -> mediaRepository.older(chatId, window.filter, window.olderFrom)
                    Edge.Newer -> mediaRepository.newer(chatId, window.filter, window.newerFrom)
                }
            loadingEdges -= edge
            when (page) {
                is Outcome.Success -> {
                    updateWindow { if (edge == Edge.Older) it.withOlder(page.value) else it.withNewer(page.value) }
                    loadMoreIfNear()
                }

                is Outcome.Failure -> {
                    failedEdges += edge
                    // Stage 7.5: paging is automatic — silent and counted; turning the page retries
                    // (onPageSettled clears failedEdges), so no toast is needed to recover.
                    ErrorToastGuard.silent("media-page", page.error)
                }
            }
        }
    }

    private fun onDeleted(deleted: Set<Long>) {
        val state = viewer.value
        // A rich message's media go with their message.
        val richMedia =
            state.window
                ?.messages
                ?.map { it.id }
                ?.filter { isRichMediaId(it) && richMediaMessageId(it) in deleted }
                .orEmpty()
        val ids = deleted + richMedia
        val next = state.without(ids)
        if (next != state) {
            if (next.currentId != state.currentId) closeComments()
            viewer.value = next
            savedStateHandle[KEY_CURRENT] = next.currentId
        }
    }

    /**
     * Downloads around the current item, puts its video or GIF in the player once its file is on the device, and
     * tells [sharing] and [deletion] which item is current.
     */
    private fun focus(
        viewer: Viewer,
        files: ImmutableMap<Int, FileState>,
        heldLivePhoto: Long?,
    ) {
        val window = viewer.window
        val index = window?.indexOf(viewer.currentId) ?: -1
        if (window == null || index < 0) {
            playback.show(null)
            sharing.focus(null, files)
            deletion.focus(null)
            return
        }
        val message = window.messages[index]
        val media = message.content.toViewerMedia()
        val target = media?.playTarget(message.id, files, livePhotoHeld = heldLivePhoto == message.id)
        downloads.focus(
            window.messages.map { it.content.toViewerMedia()?.fileId ?: 0 },
            index,
            files,
            streamed = (target?.source as? PlaySource.Stream)?.fileId,
            motion = (media as? ViewerMedia.Image)?.motion?.file?.id,
        )
        startAtSendersTime(message)
        playback.show(target)
        sharing.focus(media?.let { MediaSharing.Target(message.id, it) }, files)
        deletion.focus(message.id)
    }

    /** A video the sender marked a start time in (td_api.tl `messageVideo.start_timestamp`) starts there, once. */
    private fun startAtSendersTime(message: Message) {
        val seconds = (message.content as? MessageContent.Video)?.startSeconds ?: return
        if (seconds <= 0 || !startedAt.add(message.id)) return
        playback.startAt(message.id, seconds * MILLIS_PER_SECOND)
    }

    /** The message of item [id]: its own, or for a rich message's media, that message. */
    private fun messageIdOf(id: Long): Long = if (isRichMediaId(id)) richMediaMessageId(id) else id

    private fun updateWindow(transform: (MediaWindow) -> MediaWindow) =
        viewer.update { viewer ->
            val load = viewer.load as? MediaLoad.Loaded ?: return@update viewer
            viewer.copy(load = MediaLoad.Loaded(transform(load.window)))
        }

    internal companion object {
        /** The current item's message id, which survives process death. */
        const val KEY_CURRENT = "media.currentMessageId"

        /** The speed videos play at, kept across process death while the viewer shows. */
        const val KEY_SPEED = "media.speed"

        /** How close to either end of what is loaded the current item comes before the next page there loads. */
        const val PREFETCH_DISTANCE = 5

        /** How many comments the drawer loads at once: the history's page, its newest fifty. */
        const val COMMENTS_PAGE = 50

        /**
         * Stage 7.3: bound on asking for the thread and on loading its page;
         * past it the drawer shows its error state.
         */
        const val COMMENTS_LOAD_TIMEOUT_MILLIS = 15_000L

        private const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/**
 * A rich message's media is not deleted on its own: deleting from the viewer would take the whole message with it,
 * which the conversation's actions do. Forward still forwards the message.
 */
private fun MessageProperties.forItem(id: Long): MessageProperties =
    if (isRichMediaId(id)) copy(canBeDeletedOnlyForSelf = false, canBeDeletedForAllUsers = false) else this

/** A heart changed from the rail (Stage 7.0): its count now, and whether the user is one of them. */
private data class HeartState(
    val count: Int,
    val chosen: Boolean,
)

/** What the Douyin-style rail shows of the current item beyond the toolbar's offers (Stage 7.0). */
private data class RailActions(
    val isChannel: Boolean,
    val isFavorite: Boolean,
    val favoritePending: Boolean,
    val douyinStyle: Boolean,
)

/** What is loaded: the first page, its failure, nothing to show, or the media loaded so far. */
private sealed interface MediaLoad {
    data object Loading : MediaLoad

    data class Failed(
        val error: DomainError,
    ) : MediaLoad

    data object Gone : MediaLoad

    data class Loaded(
        val window: MediaWindow,
    ) : MediaLoad
}

/** The window of the first [page], opened on [messageId]; null where the viewer cannot show that message. */
private fun windowOf(
    page: ChatMediaPage,
    messageId: Long,
): MediaWindow? =
    page
        .takeIf { it.messages.isNotEmpty() }
        ?.let(MediaWindow::of)
        ?.takeIf { it.indexOf(messageId) >= 0 }

/** Gone for a message that was not found; else a failure that can be tried again. */
private fun DomainError.toFailedLoad(): MediaLoad =
    if (this == DomainError.NotFound) MediaLoad.Gone else MediaLoad.Failed(this)

/** What [load] holds, and the current item's message id. */
private data class Viewer(
    val load: MediaLoad,
    val currentId: Long,
) {
    val window: MediaWindow? get() = (load as? MediaLoad.Loaded)?.window

    /** The current item's message id while it is loaded; null otherwise. */
    val loadedCurrentId: Long? get() = currentId.takeIf { (window?.indexOf(it) ?: -1) >= 0 }

    /** Nothing but message [messageId] is loaded, or nothing at all. */
    fun showsNothingBut(messageId: Long): Boolean = window?.messages.orEmpty().all { it.id == messageId }

    /**
     * The files of the current item and the two pages each way of it, which the viewer follows: the prefetched
     * pages' files among them, or their states would stay unknown and the prefetch never be asked for (Stage 7.0).
     */
    fun nearbyFileIds(): Set<Int> {
        val window = window
        val index = window?.indexOf(currentId) ?: -1
        if (window == null || index < 0) return emptySet()
        return (index - 2..index + 2)
            .mapNotNull {
                window.messages
                    .getOrNull(it)
                    ?.content
                    ?.toViewerMedia()
            }.flatMapTo(LinkedHashSet()) { it.followedFileIds }
    }

    /** The chats that sent loaded media. */
    fun senderChatIds(): Set<Long> =
        window?.messages?.mapNotNullTo(LinkedHashSet()) { (it.sender as? MessageSender.Chat)?.chatId }.orEmpty()

    /**
     * Without the deleted messages [ids]. A deleted current item gives way to the item that takes its index (the next
     * newer one, or the newest if it was the newest); with nothing left, the media is gone.
     */
    fun without(ids: Set<Long>): Viewer {
        val window = window ?: return this
        val remaining = window.without(ids)
        return when {
            remaining === window -> {
                this
            }

            remaining.messages.isEmpty() -> {
                copy(load = MediaLoad.Gone)
            }

            currentId in ids -> {
                val index = window.indexOf(currentId).coerceAtMost(remaining.messages.lastIndex)
                Viewer(MediaLoad.Loaded(remaining), remaining.messages[index].id)
            }

            else -> {
                copy(load = MediaLoad.Loaded(remaining))
            }
        }
    }
}

/** The items of [load], mapped, and the current item's message id. */
private class Listing(
    val load: MediaLoad,
    val items: ImmutableList<MediaItem>,
    val currentId: Long,
)

private enum class Edge {
    Older,
    Newer,
}

/** The state of [listing], with the [files], the [playback], the [actions] and the [comments] of the moment. */
private fun uiStateOf(
    listing: Listing,
    files: ImmutableMap<Int, FileState>,
    playback: VideoPlayback?,
    actions: MediaActions,
    comments: MediaCommentsState,
): MediaViewerUiState =
    when (val load = listing.load) {
        MediaLoad.Loading -> {
            MediaViewerUiState.Loading
        }

        is MediaLoad.Failed -> {
            MediaViewerUiState.Error(load.error)
        }

        MediaLoad.Gone -> {
            MediaViewerUiState.Unavailable
        }

        is MediaLoad.Loaded -> {
            val items = listing.items
            if (items.isEmpty()) {
                MediaViewerUiState.Unavailable
            } else {
                MediaViewerUiState.Content(
                    items = items,
                    currentIndex = items.indexOfFirst { it.messageId == listing.currentId }.coerceAtLeast(0),
                    count = load.window.count(),
                    files = files,
                    playback = playback,
                    actions = actions,
                    comments = comments,
                )
            }
        }
    }

/** A snackbar for [error]; none for `DomainError.Silent`. */
private fun SendChannel<MediaViewerEffect>.showError(
    error: DomainError,
    source: String,
) {
    if (error != DomainError.Silent) trySend(MediaViewerEffect.ShowError(error, source))
}

/** A live photo's motion once on the device, muted as a GIF plays. */
private fun motionTarget(
    messageId: Long,
    motion: Video,
    files: Map<Int, FileState>,
): PlayTarget? {
    val path = (files[motion.file.id] as? FileState.Downloaded)?.path ?: return null
    return PlayTarget(messageId, PlaySource.File(path), VideoKind.Gif, motion.duration * MILLIS_PER_SECOND)
}

/**
 * What the player plays for this media: a video that supports it as it streams, whether on the device or not, so the
 * target stays the same as it downloads (`docs/adr/0028-streaming-media.md`); another video's or a GIF's file once it
 * is on the device; a live photo's motion while it is held ([livePhotoHeld]); nothing for another photo.
 */
private fun ViewerMedia.playTarget(
    messageId: Long,
    files: Map<Int, FileState>,
    livePhotoHeld: Boolean,
): PlayTarget? {
    val downloaded = (files[fileId] as? FileState.Downloaded)?.path?.let(PlaySource::File)
    return when {
        this is ViewerMedia.Clip && video.supportsStreaming -> {
            PlayTarget(messageId, PlaySource.Stream(fileId), VideoKind.Video, video.duration * MILLIS_PER_SECOND)
        }

        downloaded == null -> {
            null
        }

        this is ViewerMedia.Clip -> {
            PlayTarget(messageId, downloaded, VideoKind.Video, video.duration * MILLIS_PER_SECOND)
        }

        this is ViewerMedia.Gif -> {
            PlayTarget(messageId, downloaded, VideoKind.Gif, animation.duration * MILLIS_PER_SECOND)
        }

        this is ViewerMedia.Image && motion != null && livePhotoHeld -> {
            motionTarget(messageId, motion, files)
        }

        else -> {
            null
        }
    }
}

/**
 * The states of [fileIds], by id, as TDLib reports them, starting from those [known] already, so a page turned to
 * does not lose its states for a moment; a file not reported yet is left out until it is.
 */
private fun FileRepository.statesOf(
    fileIds: Set<Int>,
    known: Map<Int, FileState>,
): Flow<ImmutableMap<Int, FileState>> =
    if (fileIds.isEmpty()) {
        flowOf(persistentMapOf())
    } else {
        combine(
            fileIds.map { id ->
                observe(id).map<FileState, Pair<Int, FileState?>> { id to it }.onStart { emit(id to known[id]) }
            },
        ) { states -> states.mapNotNull { (id, state) -> state?.let { id to it } }.toMap().toImmutableMap() }
            .distinctUntilChanged()
    }

private const val MILLIS_PER_SECOND = 1000L
