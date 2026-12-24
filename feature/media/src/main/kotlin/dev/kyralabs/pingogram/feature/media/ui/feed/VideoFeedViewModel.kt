package dev.kyralabs.pingogram.feature.media.ui.feed

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.kyralabs.pingogram.core.common.ApplicationScope
import dev.kyralabs.pingogram.core.common.Dispatcher
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.common.PingogramDispatchers.Default
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.common.time.WallClock
import dev.kyralabs.pingogram.core.domain.model.Chat
import dev.kyralabs.pingogram.core.domain.model.ChatType
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.ForwardOptions
import dev.kyralabs.pingogram.core.domain.model.FoundMessage
import dev.kyralabs.pingogram.core.domain.model.MediaFavorite
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.MessageProperties
import dev.kyralabs.pingogram.core.domain.model.MessageSearchFilter
import dev.kyralabs.pingogram.core.domain.model.MessageSender
import dev.kyralabs.pingogram.core.domain.model.MessageThread
import dev.kyralabs.pingogram.core.domain.model.PowerSaving
import dev.kyralabs.pingogram.core.domain.model.ReactionType
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.SharedFile
import dev.kyralabs.pingogram.core.domain.model.User
import dev.kyralabs.pingogram.core.domain.model.VideoFeedMode
import dev.kyralabs.pingogram.core.domain.repository.ChatMediaRepository
import dev.kyralabs.pingogram.core.domain.repository.ChatRepository
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.MediaFavoriteRepository
import dev.kyralabs.pingogram.core.domain.repository.MediaStyleRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageActionRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageRepository
import dev.kyralabs.pingogram.core.domain.repository.MessageThreadRepository
import dev.kyralabs.pingogram.core.domain.repository.PowerSavingPolicy
import dev.kyralabs.pingogram.core.domain.repository.SearchRepository
import dev.kyralabs.pingogram.core.domain.repository.SharedStorageRepository
import dev.kyralabs.pingogram.core.domain.repository.UserRepository
import dev.kyralabs.pingogram.core.ui.time.TimePatterns
import dev.kyralabs.pingogram.feature.media.pip.PictureInPictureVideos
import dev.kyralabs.pingogram.feature.media.pip.PipVideo
import dev.kyralabs.pingogram.feature.media.ui.ForwardAvailability
import dev.kyralabs.pingogram.feature.media.ui.HEART_EMOJI
import dev.kyralabs.pingogram.feature.media.ui.MediaAction
import dev.kyralabs.pingogram.feature.media.ui.MediaActions
import dev.kyralabs.pingogram.feature.media.ui.MediaCommentItem
import dev.kyralabs.pingogram.feature.media.ui.MediaCommentsState
import dev.kyralabs.pingogram.feature.media.ui.MediaDownloads
import dev.kyralabs.pingogram.feature.media.ui.MediaItem
import dev.kyralabs.pingogram.feature.media.ui.MediaItemMapper
import dev.kyralabs.pingogram.feature.media.ui.MediaPlayback
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEffect
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEvent
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerUiState
import dev.kyralabs.pingogram.feature.media.ui.PlayTarget
import dev.kyralabs.pingogram.feature.media.ui.PlaybackSpeeds
import dev.kyralabs.pingogram.feature.media.ui.StoragePermissionRequest
import dev.kyralabs.pingogram.feature.media.ui.ViewerMedia
import dev.kyralabs.pingogram.feature.media.ui.commentImageFileId
import dev.kyralabs.pingogram.feature.media.ui.commentText
import dev.kyralabs.pingogram.feature.media.ui.fallbackMimeType
import dev.kyralabs.pingogram.feature.media.ui.heartReaction
import dev.kyralabs.pingogram.feature.media.ui.isHeartEmoji
import dev.kyralabs.pingogram.feature.media.ui.progressOf
import dev.kyralabs.pingogram.feature.media.ui.withoutProgress
import dev.kyralabs.pingogram.feature.media.ui.player.PlaySource
import dev.kyralabs.pingogram.feature.media.ui.player.VideoKind
import dev.kyralabs.pingogram.feature.media.ui.player.VideoPlayer
import dev.kyralabs.pingogram.feature.media.ui.senderAvatarFileId
import dev.kyralabs.pingogram.feature.media.ui.senderChatId
import dev.kyralabs.pingogram.feature.media.ui.senderName
import dev.kyralabs.pingogram.feature.media.ui.toMediaItem
import dev.kyralabs.pingogram.feature.media.ui.toViewerMedia
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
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
import kotlin.random.Random

/**
 * The video feed （刷视频， Stage 7.8): every video of the chats the user joined, swiped through in the Douyin-style
 * chrome, as [uiState]. Events come in through [onEvent] (the viewer's events; the screen reports the settled
 * page by index through [onPageSettled], because a message id alone does not name a feed item).
 *
 * - **Source**: `SearchRepository.searchMessages("", offset, MessageSearchFilter.Video)` — across chats, the
 *   archive included, newest first, paged by TDLib's opaque offset (30 a page, `nextOffset == null` at the end).
 *   Secret chats never take part in that search. Only `MessageContent.Video` that is not secret is kept (a second,
 *   client-side filter); a batch thinned by it keeps pulling, at most [MAX_PAGES_PER_BATCH] pages. Album videos
 *   appear one by one.
 * - **Modes** (Stage 8.4): forward keeps the search's newest-first order, starts at the newest video and
 *   appends older batches at the end as the user swipes up. Reverse stores each batch oldest-first, also starts
 *   at the newest video (the last item), and prepends older batches at the beginning as the user swipes down to
 *   older videos (swiping up returns towards newer ones); the current index shifts with a prepend so the video
 *   on screen does not change. Random pulls several pages (the first batch [RANDOM_FIRST_BATCH], later ones
 *   [RANDOM_NEXT_BATCH]), shuffles them truly, and never repeats a video within a run (the seen set of
 *   [FeedKey]s); at the end of the search it starts a fresh round from the top still avoiding the seen set, and
 *   only when that finds nothing new is the run exhausted. The mode is the saved
 *   [MediaStyleRepository.videoFeedMode] preference; switching restarts the feed and saves it.
 * - **Identity** is the [FeedKey] pair everywhere; the viewer's single-chat helpers keyed by message id alone
 *   (`MediaSharing`, `MediaDeletion`) are not reused, so share/save/forward/favorite/heart/comments are done here
 *   against the current item's own chat. Favoriting takes the single video, not its album (the album's other
 *   videos are their own feed items). Delete and the original-chrome switch are not offered.
 * - **Playback and downloads** are the viewer's ([MediaPlayback] looping, [MediaDownloads] focusing the current
 *   item and two pages each way). Power saving still turns autoplay off.
 * - **Failures**: the first batch failing is an inline error with retry; paging failures are silent (stage 7.5)
 *   and retried when the page turns. Only the user's own actions (save, favorite, comment, mode save) may toast,
 *   through the `user:` sources the guard lets through.
 */
@Suppress("LongParameterList", "TooManyFunctions") // One repository per kind of data, a function per kind of work.
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VideoFeedViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    private val searchRepository: SearchRepository,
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
    private val sharedStorage: SharedStorageRepository,
    private val pictureInPicture: PictureInPictureVideos,
    powerSaving: Flow<PowerSaving> = flowOf(PowerSaving.None),
) : ViewModel() {
    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        searchRepository: SearchRepository,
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
        savedStateHandle,
        searchRepository,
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

    /** What is loaded, which item is current, and where loading stands; main thread only. */
    private val feed = MutableStateFlow(Feed())

    /** Spoilers the user revealed, by item. */
    private val revealed = MutableStateFlow<Set<FeedKey>>(emptySet())

    /** Hearts and reply counts changed from the rail, over the loaded snapshots. */
    private val overrides = MutableStateFlow(Overrides())

    /** Chats known by id (sources and senders), for names, avatars and the channel wording. */
    private val knownChats = MutableStateFlow<Map<Long, Chat>>(emptyMap())

    private val commentsState = MutableStateFlow<MediaCommentsState>(MediaCommentsState.Closed)
    private var commentsJob: Job? = null
    private var commentsFor: FeedKey? = null
    private var commentsThread: MessageThread? = null

    /** TDLib's answers about the items asked about so far, kept across runs of the feed. */
    private val propertiesCache = MutableStateFlow<Map<FeedKey, MessageProperties>>(emptyMap())
    private val savableCache = MutableStateFlow<Map<FeedKey, Boolean>>(emptyMap())
    private val asking = mutableSetOf<FeedKey>()

    private val pendingAction = MutableStateFlow<Pending?>(null)
    private var pendingSaveKey: FeedKey? = null

    /** The current video was playing when the screen stopped: it plays on when the screen starts again. */
    private var resumeOnStart = false

    private val favoritePending = MutableStateFlow<Set<FeedKey>>(emptySet())
    private val heartPending = mutableSetOf<FeedKey>()

    // Paging bookkeeping of the current run; main thread only.
    private var generation = 0
    private var loadJob: Job? = null
    private var offset: String? = null
    private var reachedEnd = false
    private var failedMore = false
    private val seen = mutableSetOf<FeedKey>()

    private val mapper = MediaItemMapper(clock, timePatterns, locale)
    private val effectChannel = Channel<MediaViewerEffect>(Channel.BUFFERED)

    /** One-off effects for the screen: snackbars, share, navigation. */
    val effects: Flow<MediaViewerEffect> = effectChannel.receiveAsFlow()

    private val permission =
        StoragePermissionRequest(savedStateHandle, effectChannel, onGranted = { saveAfterPermission() })

    private val downloads =
        MediaDownloads(fileRepository, viewModelScope) { source, error ->
            // A download the user's save waits for may toast; shown/prefetch downloads are silent (stage 7.5).
            if (source.startsWith(ErrorToastGuard.USER_PREFIX)) {
                pendingAction.update { it?.takeIf { pending -> pending.running } }
                effectChannel.showError(error, source)
            } else {
                ErrorToastGuard.silent(source, error)
            }
        }

    private val playback =
        MediaPlayback(videoPlayer, viewModelScope) { effectChannel.trySend(MediaViewerEffect.PlaybackFailed) }
            .apply { setLoopVideos(true) }

    /** The player for the current page's surface; null before anything played. */
    internal val surfacePlayer: Player? get() = videoPlayer.surfacePlayer

    private var knownFiles: Map<Int, FileState> = emptyMap()

    /** The states of the files of the current item and its neighbours. */
    private val files: StateFlow<ImmutableMap<Int, FileState>> =
        feed
            .map { it.nearbyFileIds() }
            .distinctUntilChanged()
            .flatMapLatest { ids -> fileRepository.statesOf(ids, knownFiles) }
            .onEach { knownFiles = it }
            .stateIn(viewModelScope, SharingStarted.Eagerly, persistentMapOf())

    /** Download progress of the nearby files, for the pages' indicators ([LocalFileProgress] in the route). */
    val downloadProgress: StateFlow<ImmutableMap<Int, Float>> =
        files
            .map(::progressOf)
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), persistentMapOf())

    /** The items, mapped on [dispatcher], with the rail's overrides over the snapshots. */
    private val items: Flow<ImmutableList<MediaItem>> =
        combine(
            feed.map { it.entries }.distinctUntilChanged(),
            revealed,
            userRepository.profiles,
            knownChats,
            overrides,
        ) { entries, revealed, users, chats, overrides ->
            entries
                .mapNotNull { entry -> entry.toItem(revealed, users, chats, overrides) }
                .toImmutableList()
        }.flowOn(dispatcher)

    private val currentKey: Flow<FeedKey?> = feed.map { it.current?.key }.distinctUntilChanged()

    private val favoriteEntry: StateFlow<MediaFavorite?> =
        currentKey
            .flatMapLatest { key ->
                if (key == null) {
                    flowOf(null)
                } else {
                    mediaFavoriteRepository.favorite(key.chatId, key.messageId)
                }
            }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What the rail and the menu offer for the current item. */
    private val actions: Flow<MediaActions> =
        combine(
            combine(feed, propertiesCache, savableCache, pendingAction) { feed, properties, savable, pending ->
                PartialActions(feed, properties, savable, pending)
            },
            combine(favoriteEntry, favoritePending, currentKey) { entry, pending, key ->
                FavoriteUi(
                    isFavorite = entry != null && key != null &&
                        entry.chatId == key.chatId && entry.messageId == key.messageId,
                    pending = key != null && key in pending,
                )
            },
            playback.speed,
            permission.showsRationale,
        ) { partial, favorite, speed, rationale ->
            val entry = partial.feed.current
            val key = entry?.key
            val availability = when (key?.let(partial.properties::get)?.canBeForwarded) {
                null -> ForwardAvailability.Unknown
                true -> ForwardAvailability.Allowed
                false -> ForwardAvailability.Blocked
            }
            MediaActions(
                canForward = availability == ForwardAvailability.Allowed,
                speed = speed,
                canSave = entry != null && !entry.chat.hasProtectedContent &&
                    key?.let(partial.savable::get) == true,
                canDelete = false,
                pending = partial.pending?.takeIf { it.key == key }?.action,
                showsStorageRationale = rationale,
                forwardAvailability = availability,
                isChannel = (entry?.chat?.type as? ChatType.Supergroup)?.isChannel == true,
                isFavorite = favorite.isFavorite,
                favoritePending = favorite.pending,
                douyinStyle = true,
            )
        }

    val uiState: StateFlow<VideoFeedUiState> =
        combine(
            combine(feed, items) { feed, items -> feed to items },
            files.map(::withoutProgress).distinctUntilChanged(),
            playback.state,
            actions,
            commentsState,
        ) { (feed, items), files, playback, actions, comments ->
            VideoFeedUiState(
                mode = feed.mode,
                session = feed.session,
                phase = when (val phase = feed.phase) {
                    FeedPhase.Loading -> VideoFeedUiState.Phase.Loading
                    FeedPhase.Empty -> VideoFeedUiState.Phase.Empty
                    is FeedPhase.Failed -> VideoFeedUiState.Phase.Failed(phase.error)
                    FeedPhase.Ready -> {
                        if (items.isEmpty()) {
                            VideoFeedUiState.Phase.Loading
                        } else {
                            VideoFeedUiState.Phase.Ready(
                                content = MediaViewerUiState.Content(
                                    items = items,
                                    currentIndex = feed.currentIndex.coerceIn(0, items.lastIndex),
                                    count = null,
                                    files = files,
                                    playback = playback,
                                    actions = actions,
                                    comments = comments,
                                ),
                                loadingMore = feed.loadingMore,
                                exhausted = feed.exhausted,
                            )
                        }
                    }
                },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), VideoFeedUiState())

    init {
        addCloseable {
            playback.release()
            downloads.cancelAll(files.value, applicationScope)
        }
        viewModelScope.launch { powerSaving.collect { playback.setAutoplay(!it.noAutoplay) } }
        viewModelScope.launch {
            combine(feed, files) { feed, files -> feed to files }.collect { (state, states) -> focus(state, states) }
        }
        viewModelScope.launch {
            // The saved mode decides the first run; later changes are this screen's own menu.
            val mode = mediaStyleRepository.videoFeedMode.first()
            if (generation == 0) start(mode)
        }
    }

    /** The pager settled on page [index]: it is the current item, and a failed page load is tried again. */
    fun onPageSettled(index: Int) {
        val state = feed.value
        if (index !in state.entries.indices || index == state.currentIndex) return
        closeComments()
        // A share/save still waiting for the old item's file is dropped, as in the viewer.
        pendingAction.update { it?.takeIf { pending -> pending.running } }
        permission.dismissRationale()
        failedMore = false
        feed.value = state.copy(currentIndex = index)
    }

    /** The mode menu: the feed restarts in [mode] from its first video, and the choice is saved. */
    fun setMode(mode: VideoFeedMode) {
        if (feed.value.mode == mode && generation > 0) return
        viewModelScope.launch {
            mediaStyleRepository.setVideoFeedMode(mode)
                .onFailure { error -> effectChannel.showError(error, "user:video-feed-mode") }
        }
        start(mode)
    }

    /** "Try again" of the empty/error states, or after a silent paging failure. */
    fun retry() {
        when (feed.value.phase) {
            FeedPhase.Ready -> {
                failedMore = false
                maybeLoadMore()
            }

            FeedPhase.Loading -> Unit
            FeedPhase.Empty, is FeedPhase.Failed -> start(feed.value.mode)
        }
    }

    fun onEvent(event: MediaViewerEvent) {
        when (event) {
            MediaViewerEvent.Started -> {
                playback.setStarted(true)
                // Back from a conversation/profile above the feed: a video that was playing plays on.
                if (resumeOnStart) {
                    resumeOnStart = false
                    if (playback.state.value?.isPlaying == false) playback.playPause()
                }
            }

            MediaViewerEvent.Stopped -> {
                resumeOnStart = playback.state.value?.isPlaying == true
                playback.setStarted(false)
            }
            // The screen reports the settled page by index ([onPageSettled]): a message id alone
            // does not name a feed item, so the viewer's event is not used here.
            is MediaViewerEvent.PageSettled -> Unit
            MediaViewerEvent.Retry -> retry()
            is MediaViewerEvent.RevealSpoiler -> {
                feed.value.current?.takeIf { it.key.messageId == event.messageId }?.let { entry ->
                    revealed.update { it + entry.key }
                }
            }

            MediaViewerEvent.PlayPause -> playback.playPause()
            is MediaViewerEvent.Seek -> playback.seek(event.fraction)
            is MediaViewerEvent.SeekBy -> playback.seekBy(event.seconds)
            is MediaViewerEvent.SetMuted -> playback.setMuted(event.muted)
            is MediaViewerEvent.SetSpeed -> {
                if (event.speed in PlaybackSpeeds) {
                    playback.setSpeed(event.speed)
                }
            }

            MediaViewerEvent.CancelStream -> playback.cancelStream()
            MediaViewerEvent.PictureInPicture -> toPictureInPicture()
            MediaViewerEvent.Share -> startAction(MediaAction.Share)
            MediaViewerEvent.Save -> startAction(MediaAction.Save)
            // Videos only: nothing to copy, delete, restyle or make a sticker of in the feed.
            MediaViewerEvent.Copy, MediaViewerEvent.Delete, is MediaViewerEvent.DeleteConfirmed,
            MediaViewerEvent.DeleteDismissed, MediaViewerEvent.ToggleMediaStyle,
            is MediaViewerEvent.MakeSticker, is MediaViewerEvent.HoldLivePhoto,
            MediaViewerEvent.ControlsHidden,
            -> Unit

            MediaViewerEvent.ShowInChat -> {
                feed.value.current?.let { entry ->
                    effectChannel.trySend(MediaViewerEffect.ShowInChat(entry.key.chatId, entry.key.messageId))
                }
            }

            MediaViewerEvent.Forward -> {
                val entry = feed.value.current ?: return
                if (propertiesCache.value[entry.key]?.canBeForwarded == true) {
                    effectChannel.trySend(MediaViewerEffect.Forward(entry.key.chatId, entry.key.messageId))
                }
            }

            MediaViewerEvent.ToggleHeart -> toggleHeart()
            MediaViewerEvent.ToggleFavorite -> toggleFavorite()
            MediaViewerEvent.OpenComments -> openComments()
            MediaViewerEvent.CloseComments -> closeComments()
            MediaViewerEvent.RetryComments -> openComments(force = true)
            is MediaViewerEvent.SendComment -> sendComment(event.text)
            is MediaViewerEvent.StoragePermissionChecked -> permission.onChecked(event.showRationale)
            is MediaViewerEvent.StorageRationaleAnswered -> permission.onRationaleAnswered(event.proceed)
            is MediaViewerEvent.StoragePermissionResult -> permission.onResult(event.granted)
        }
    }

    /** A fresh run in [mode]: everything loaded goes, the first batch loads. */
    private fun start(mode: VideoFeedMode) {
        generation++
        val gen = generation
        loadJob?.cancel()
        closeComments()
        seen.clear()
        offset = null
        reachedEnd = false
        failedMore = false
        revealed.value = emptySet()
        overrides.value = Overrides()
        pendingAction.value = null
        feed.value = Feed(mode = mode, session = gen)
        loadJob = viewModelScope.launch {
            val want = if (mode == VideoFeedMode.Random) RANDOM_FIRST_BATCH else PAGE_BATCH
            when (val batch = fetchBatch(gen, want)) {
                is Outcome.Success -> {
                    if (gen != generation) return@launch
                    if (batch.value.isEmpty()) {
                        feed.update { it.copy(phase = FeedPhase.Empty, exhausted = reachedEnd) }
                    } else {
                        append(batch.value)
                    }
                }

                is Outcome.Failure -> {
                    if (gen != generation) return@launch
                    // Inline, with a retry button: the first load is not a toast (stage 7.5).
                    ErrorToastGuard.silent("video-feed-first-load", batch.error)
                    feed.update { it.copy(phase = FeedPhase.Failed(batch.error)) }
                }
            }
        }
    }

    /**
     * The next batch loads while the current item is within [PREFETCH_DISTANCE] of the end the user is moving
     * towards: the list end in forward and random mode, the list start (older videos) in reverse mode.
     */
    private fun maybeLoadMore() {
        val state = feed.value
        if (state.phase != FeedPhase.Ready || state.loadingMore || state.exhausted || failedMore) return
        val nearContinuation = when (state.mode) {
            VideoFeedMode.Reverse -> state.currentIndex < PREFETCH_DISTANCE
            VideoFeedMode.Forward, VideoFeedMode.Random ->
                state.currentIndex >= state.entries.size - PREFETCH_DISTANCE
        }
        if (!nearContinuation) return
        val gen = generation
        feed.update { it.copy(loadingMore = true) }
        loadJob = viewModelScope.launch {
            val want = if (state.mode == VideoFeedMode.Random) RANDOM_NEXT_BATCH else PAGE_BATCH
            when (val batch = fetchBatch(gen, want)) {
                is Outcome.Success -> {
                    if (gen != generation) return@launch
                    if (batch.value.isEmpty()) {
                        feed.update { it.copy(loadingMore = false, exhausted = true) }
                    } else {
                        append(batch.value)
                    }
                }

                is Outcome.Failure -> {
                    if (gen != generation) return@launch
                    // Paging is automatic: silent, and turning the page tries again (stage 7.5).
                    ErrorToastGuard.silent("video-feed-page", batch.error)
                    failedMore = true
                    feed.update { it.copy(loadingMore = false) }
                }
            }
        }
    }

    /**
     * Up to [want] videos from the search, pulling at most [MAX_PAGES_PER_BATCH] pages of 30: secret and
     * already-seen videos are filtered out, so a thinned batch keeps pulling. In random mode the batch is
     * shuffled and its keys join the seen set; at the end of the search a fresh round starts from the top,
     * still avoiding the seen set, once per batch. In reverse mode the batch is turned oldest-first. A failure
     * with something already collected returns that.
     */
    private suspend fun fetchBatch(
        gen: Int,
        want: Int,
    ): Outcome<List<FeedEntry>> {
        val collected = mutableListOf<FeedEntry>()
        val inBatch = mutableSetOf<FeedKey>()
        var pages = 0
        var restarted = false
        while (collected.size < want && pages < MAX_PAGES_PER_BATCH) {
            if (reachedEnd) {
                if (feed.value.mode != VideoFeedMode.Random || restarted) break
                // A fresh round from the top, avoiding everything this run already showed.
                restarted = true
                reachedEnd = false
                offset = null
            }
            pages++
            val page = searchRepository.searchMessages("", offset, MessageSearchFilter.Video)
            if (gen != generation) return Outcome.Success(emptyList())
            when (page) {
                is Outcome.Failure -> {
                    return if (collected.isEmpty()) page else Outcome.Success(finishBatch(collected))
                }

                is Outcome.Success -> {
                    offset = page.value.nextOffset
                    if (offset == null) reachedEnd = true
                    for (found in page.value.messages) {
                        val entry = found.toFeedEntry() ?: continue
                        if (entry.key in seen || !inBatch.add(entry.key)) continue
                        collected += entry
                    }
                }
            }
        }
        return Outcome.Success(finishBatch(collected))
    }

    /**
     * [collected] ready to join the feed: shuffled and marked seen in random mode, turned oldest-first in
     * reverse mode (the search hands it over newest-first), as found in forward mode.
     */
    private fun finishBatch(collected: List<FeedEntry>): List<FeedEntry> = when (feed.value.mode) {
        VideoFeedMode.Forward -> collected
        VideoFeedMode.Reverse -> collected.reversed()
        VideoFeedMode.Random -> {
            seen += collected.map { it.key }
            collected.shuffled(Random.Default)
        }
    }

    /** [batch] joins the feed (the first batch makes it ready); its chats become known. */
    private fun append(batch: List<FeedEntry>) {
        knownChats.update { known ->
            known + batch.associate { it.chat.id to it.chat }
        }
        // Sender chats that are not the source chat (rare): name them from what is known, else ask.
        val missing = batch
            .mapNotNull { (it.message.sender as? MessageSender.Chat)?.chatId }
            .distinct()
            .filter { it !in knownChats.value }
        for (chatId in missing) {
            val known = chatRepository.knownChat(chatId)
            if (known != null) {
                knownChats.update { it + (chatId to known) }
            } else {
                viewModelScope.launch {
                    chatRepository.getChat(chatId).getOrNull()?.let { chat ->
                        knownChats.update { it + (chatId to chat) }
                    }
                }
            }
        }
        feed.update { state ->
            // Reverse mode: the first batch is oldest-first and starts on its last item (the newest video);
            // later, older batches prepend, and the index shifts by their size so the current video stays put.
            val reverse = state.mode == VideoFeedMode.Reverse
            val first = state.entries.isEmpty()
            state.copy(
                entries = if (reverse && !first) {
                    (batch + state.entries).toImmutableList()
                } else {
                    (state.entries + batch).toImmutableList()
                },
                currentIndex = when {
                    reverse && first -> batch.lastIndex
                    reverse -> state.currentIndex + batch.size
                    else -> state.currentIndex
                },
                phase = FeedPhase.Ready,
                loadingMore = false,
                exhausted = reachedEnd && state.mode != VideoFeedMode.Random,
            )
        }
    }

    /**
     * Downloads around the current item, puts its video in the player once it can play, asks TDLib about it
     * (forward/save), runs a waiting share/save, and loads more near the end.
     */
    private fun focus(
        state: Feed,
        states: ImmutableMap<Int, FileState>,
    ) {
        val entry = state.current
        if (entry == null) {
            playback.show(null)
            return
        }
        val media = entry.message.content.toViewerMedia() as? ViewerMedia.Clip
        val target = media?.playTarget(entry.key.messageId, states)
        downloads.focus(
            state.entries.map { it.fileId },
            state.currentIndex,
            states,
            streamed = (target?.source as? PlaySource.Stream)?.fileId,
        )
        playback.show(target)
        askAbout(entry)
        runPendingAction(states)
        maybeLoadMore()
    }

    /** TDLib is asked whether [entry] can be forwarded and saved, once per item. */
    private fun askAbout(entry: FeedEntry) {
        val key = entry.key
        if (key in propertiesCache.value && key in savableCache.value) return
        if (!asking.add(key)) return
        viewModelScope.launch {
            if (key !in propertiesCache.value) {
                messageActions.properties(key.chatId, key.messageId).getOrNull()?.let { properties ->
                    propertiesCache.update { it + (key to properties) }
                }
            }
            if (key !in savableCache.value) {
                mediaRepository.canBeSaved(key.chatId, key.messageId).getOrNull()?.let { savable ->
                    savableCache.update { it + (key to savable) }
                }
            }
            asking.remove(key)
        }
    }

    /** One feed entry as a chrome item: sender, date, source chat, and the rail's overrides. */
    private fun FeedEntry.toItem(
        revealed: Set<FeedKey>,
        users: Map<Long, User>,
        chats: Map<Long, Chat>,
        overrides: Overrides,
    ): MediaItem? {
        val item = message.toMediaItem(
            sender = senderName(message.sender, users, chats),
            date = mapper.formatDate(message.date),
            revealed = key in revealed,
            senderAvatarFileId = senderAvatarFileId(message.sender, users, chats),
            senderChatId = senderChatId(message.sender),
            senderIsChat = message.sender is MessageSender.Chat,
            chatId = chat.id,
            sourceTitle = chat.title,
        ) ?: return null
        val heart = overrides.hearts[key]
        val replies = overrides.replies[key]
        return if (heart == null && replies == null) {
            item
        } else {
            item.copy(
                heartCount = heart?.count ?: item.heartCount,
                heartChosen = heart?.chosen ?: item.heartChosen,
                replyCount = replies ?: item.replyCount,
            )
        }
    }

    /** Share or Save of the current item, once its file is on the device (waiting for it if not). */
    private fun startAction(action: MediaAction) {
        val entry = feed.value.current ?: return
        if (pendingAction.value != null || !canSave(entry)) return
        if (action == MediaAction.Save && sharedStorage.needsStoragePermission()) {
            pendingSaveKey = entry.key
            permission.ask(entry.key.messageId)
            return
        }
        beginAction(entry, action)
    }

    private fun beginAction(
        entry: FeedEntry,
        action: MediaAction,
    ) {
        pendingAction.value = Pending(entry.key, action)
        if (action == MediaAction.Save) {
            downloads.requestForSave(entry.fileId, entry.key.chatId, entry.key.messageId, files.value)
        }
        runPendingAction(files.value)
    }

    /** The storage permission was granted: the save it was asked for goes on, on its item if still current. */
    private fun saveAfterPermission() {
        val key = pendingSaveKey ?: feed.value.current?.key ?: return
        pendingSaveKey = null
        val entry = feed.value.entries.firstOrNull { it.key == key } ?: return
        if (pendingAction.value == null && canSave(entry)) beginAction(entry, MediaAction.Save)
    }

    private fun canSave(entry: FeedEntry): Boolean =
        !entry.chat.hasProtectedContent && savableCache.value[entry.key] == true

    /** What waits for its file runs once the file is there; ends the wait if it cannot come. */
    private fun runPendingAction(states: Map<Int, FileState>) {
        val pending = pendingAction.value?.takeIf { !it.running } ?: return
        val entry = feed.value.entries.firstOrNull { it.key == pending.key } ?: run {
            pendingAction.value = null
            return
        }
        when (val file = states[entry.fileId]) {
            is FileState.Downloaded -> runAction(pending, entry, file.path)
            is FileState.NotDownloaded -> {
                if (!file.canBeDownloaded) {
                    pendingAction.value = null
                    effectChannel.trySend(pending.action.failureEffect)
                }
            }

            is FileState.Downloading, null -> Unit
        }
    }

    private fun runAction(
        pending: Pending,
        entry: FeedEntry,
        path: String,
    ) {
        val media = entry.message.content.toViewerMedia() ?: run {
            pendingAction.value = null
            return
        }
        when (pending.action) {
            MediaAction.Share -> {
                pendingAction.value = null
                effectChannel.trySend(MediaViewerEffect.ShareFile(path, media.fallbackMimeType))
            }

            MediaAction.Save -> {
                pendingAction.value = pending.copy(running = true)
                viewModelScope.launch {
                    val name = "Pingogram_${entry.key.messageId}"
                    val saved = sharedStorage.saveToGallery(SharedFile(path, media.fallbackMimeType, name))
                    pendingAction.value = null
                    effectChannel.trySend(
                        if (saved) MediaViewerEffect.SavedToGallery else MediaViewerEffect.SaveFailed,
                    )
                }
            }

            MediaAction.Copy -> pendingAction.value = null
        }
    }

    /** The rail's heart: the user's ❤️ reaction on the current item, on or off (as in the viewer). */
    private fun toggleHeart() {
        val entry = feed.value.current ?: return
        val key = entry.key
        if (!heartPending.add(key)) return
        val previous = overrides.value.hearts[key]
        val snapshot = entry.message.interactionInfo.heartReaction()
        val chosen = previous?.chosen ?: snapshot?.isChosen ?: false
        val count = previous?.count ?: snapshot?.totalCount ?: 0
        viewModelScope.launch {
            try {
                val emoji = if (chosen) HEART_EMOJI else availableHeartEmoji(key) ?: return@launch
                setHeart(key, HeartState((count + if (chosen) -1 else 1).coerceAtLeast(0), !chosen))
                val result = if (chosen) {
                    messageActions.removeReaction(key.chatId, key.messageId, ReactionType.Emoji(emoji))
                } else {
                    messageActions.addReaction(key.chatId, key.messageId, ReactionType.Emoji(emoji))
                }
                if (result is Outcome.Failure) setHeart(key, previous)
            } finally {
                heartPending.remove(key)
            }
        }
    }

    private fun setHeart(
        key: FeedKey,
        heart: HeartState?,
    ) {
        overrides.update { current ->
            current.copy(
                hearts = if (heart == null) current.hearts - key else current.hearts + (key to heart),
            )
        }
    }

    /** The heart emoji as TDLib offers it for [key]'s message; null where it does not offer it. */
    private suspend fun availableHeartEmoji(key: FeedKey): String? {
        val available = messageActions.availableReactions(key.chatId, key.messageId).getOrNull() ?: return null
        return (available.top + available.recent + available.popular)
            .filterIsInstance<ReactionType.Emoji>()
            .firstOrNull { it.emoji.isHeartEmoji() }
            ?.emoji
    }

    /**
     * The rail's star: favorites the current video alone into Saved Messages (not its album: the album's other
     * videos are their own feed items), or deletes the copies an earlier tap put there.
     */
    private fun toggleFavorite() {
        val entry = feed.value.current ?: return
        val key = entry.key
        if (key in favoritePending.value) return
        favoritePending.update { it + key }
        viewModelScope.launch {
            try {
                val existing = mediaFavoriteRepository.favorite(key.chatId, key.messageId).first()
                when {
                    existing != null -> unfavorite(existing)
                    propertiesCache.value[key]?.canBeForwarded == false -> Unit
                    else -> favorite(entry)
                }
            } finally {
                favoritePending.update { it - key }
            }
        }
    }

    private suspend fun favorite(entry: FeedEntry) {
        val key = entry.key
        val myId = userRepository.myUserId.value ?: return
        val savedChat = when (val result = chatRepository.privateChat(myId)) {
            is Outcome.Success -> result.value
            is Outcome.Failure -> return effectChannel.showError(result.error, "user:media-favorite")
        }
        val copies = when (
            val result = messageActions.forwardReturningIds(
                key.chatId,
                listOf(key.messageId),
                savedChat.id,
                null,
                ForwardOptions(),
            )
        ) {
            is Outcome.Success -> result.value
            is Outcome.Failure -> return effectChannel.showError(result.error, "user:media-favorite")
        }
        if (copies.isEmpty()) {
            effectChannel.showError(DomainError.SendingNotAllowed, "user:media-favorite")
            return
        }
        val kept = mediaFavoriteRepository.save(MediaFavorite(key.chatId, key.messageId, savedChat.id, copies))
        if (kept is Outcome.Failure) {
            messageActions.delete(savedChat.id, copies, forEveryone = false)
            mediaFavoriteRepository.removeBySaved(savedChat.id, copies)
            effectChannel.showError(
                DomainError.Unknown(code = 0, message = "Favorite not saved"),
                "user:media-favorite",
            )
        }
    }

    private suspend fun unfavorite(entry: MediaFavorite) {
        val deleted = messageActions.delete(entry.savedChatId, entry.savedMessageIds, forEveryone = false)
        if (deleted is Outcome.Failure && deleted.error != DomainError.NotFound) {
            effectChannel.showError(deleted.error, "user:media-favorite")
            return
        }
        mediaFavoriteRepository
            .removeBySaved(entry.savedChatId, entry.savedMessageIds)
            .onFailure { error -> effectChannel.showError(error, "user:media-favorite") }
    }

    /**
     * The comment drawer for the current item, three states apart as in the viewer (stage 7.3): only no known
     * reply count plus TDLib having no thread is [MediaCommentsState.Unavailable]; other failures are
     * [MediaCommentsState.Failed] with a retry, never a toast.
     */
    private fun openComments(force: Boolean = false) {
        val entry = feed.value.current ?: return
        val key = entry.key
        if (!force && commentsFor == key && commentsState.value != MediaCommentsState.Closed) return
        commentsFor = key
        commentsThread = null
        val knownCount = overrides.value.replies[key] ?: entry.message.interactionInfo?.replyCount
        commentsState.value = MediaCommentsState.Loading
        commentsJob?.cancel()
        commentsJob = viewModelScope.launch {
            val result = withTimeoutOrNull(COMMENTS_LOAD_TIMEOUT_MILLIS) {
                messageThreadRepository.thread(key.chatId, key.messageId)
            } ?: Outcome.Failure(DomainError.Network)
            when (result) {
                is Outcome.Success -> {
                    commentsThread = result.value
                    refreshComments(
                        key,
                        result.value,
                        expectedCount = maxOf(result.value.replyCount, knownCount ?: 0),
                    )
                }

                is Outcome.Failure -> {
                    ErrorToastGuard.silent("comment-load", result.error)
                    if (commentsFor == key) {
                        commentsState.value = if (result.error == DomainError.NotFound && knownCount == null) {
                            MediaCommentsState.Unavailable
                        } else {
                            MediaCommentsState.Failed(result.error)
                        }
                    }
                }
            }
        }
    }

    private fun closeComments() {
        commentsJob?.cancel()
        commentsJob = null
        commentsFor = null
        commentsThread = null
        commentsState.value = MediaCommentsState.Closed
    }

    /** The newest page of [thread]'s comments into the drawer of [key], oldest first (as in the viewer). */
    private suspend fun refreshComments(
        key: FeedKey,
        thread: MessageThread,
        expectedCount: Int,
    ) {
        var messages = loadCommentMessages(key, thread) ?: return
        if (messages.isEmpty() && expectedCount > 0) {
            messages = loadCommentMessages(key, thread) ?: return
        }
        if (commentsFor != key) return
        if (messages.isEmpty() && expectedCount > 0) {
            commentsState.value = MediaCommentsState.Failed(DomainError.Network)
            return
        }
        val comments = mapComments(messages.take(COMMENTS_PAGE).reversed())
        if (commentsFor != key) return
        val count = maxOf(expectedCount, comments.size)
        if (count > 0 && overrides.value.replies[key] != count) {
            overrides.update { it.copy(replies = it.replies + (key to count)) }
        }
        commentsState.value =
            if (comments.isEmpty()) MediaCommentsState.Empty else MediaCommentsState.Loaded(comments)
    }

    private suspend fun loadCommentMessages(
        key: FeedKey,
        thread: MessageThread,
    ): List<Message>? {
        val loaded = withTimeoutOrNull(COMMENTS_LOAD_TIMEOUT_MILLIS) {
            messageRepository.loadNewest(thread.chatId, thread.topic)
        } ?: Outcome.Failure(DomainError.Network)
        if (loaded is Outcome.Failure) {
            ErrorToastGuard.silent("comment-load", loaded.error)
            if (commentsFor == key) commentsState.value = MediaCommentsState.Failed(loaded.error)
            return null
        }
        return messageRepository.history(thread.chatId, thread.topic).first().messages
    }

    /** The drawer's items for [messages]: names and avatars looked up, text and picture from the content. */
    private suspend fun mapComments(messages: List<Message>): ImmutableList<MediaCommentItem> {
        val users = userRepository.profiles.first()
        val chats = knownChats.value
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

            is MessageSender.Chat -> chats[sender.chatId]?.title?.takeIf(String::isNotBlank)
        } ?: "Someone"

    /** A comment sent from the drawer: into the open thread, which then reloads. */
    private fun sendComment(text: String) {
        val key = commentsFor ?: return
        val thread = commentsThread ?: return
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val sent = messageRepository.sendText(
                thread.chatId,
                FormattedText(trimmed, persistentListOf()),
                SendOptions(topic = thread.topic),
            )
            when (sent) {
                is Outcome.Failure -> effectChannel.showError(sent.error, "user:comment-send")
                is Outcome.Success -> {
                    val base = overrides.value.replies[key]
                        ?: feed.value.entries.firstOrNull { it.key == key }
                            ?.message?.interactionInfo?.replyCount
                        ?: 0
                    overrides.update { it.copy(replies = it.replies + (key to base + 1)) }
                    if (commentsFor == key) refreshComments(key, thread, expectedCount = base + 1)
                }
            }
        }
    }

    /** Hands the playing video to picture-in-picture and closes the feed (the screen follows the effect). */
    private fun toPictureInPicture() {
        val entry = feed.value.current ?: return
        val clip = entry.message.content.toViewerMedia() as? ViewerMedia.Clip ?: return
        val handOff = playback.handOff() ?: return
        pictureInPicture.start(
            PipVideo(
                chatId = entry.key.chatId,
                messageId = entry.key.messageId,
                source = handOff.target.source,
                positionMillis = handOff.positionMillis,
                width = clip.video.width,
                height = clip.video.height,
            ),
        )
        effectChannel.trySend(MediaViewerEffect.OpenPictureInPicture)
    }

    private companion object {
        /** Videos a sequential batch wants: one search page. */
        const val PAGE_BATCH = 30

        /** Videos the first random batch wants: up to four search pages, shuffled. */
        const val RANDOM_FIRST_BATCH = 120

        /** Videos a later random batch wants: up to three search pages, shuffled. */
        const val RANDOM_NEXT_BATCH = 90

        /** Search pages one batch may pull while filtering thins it (stage 7.8 audit cap). */
        const val MAX_PAGES_PER_BATCH = 4

        /** How close to the end the current item comes before the next batch loads. */
        const val PREFETCH_DISTANCE = 5

        const val COMMENTS_PAGE = 50
        const val COMMENTS_LOAD_TIMEOUT_MILLIS = 15_000L
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}

/** One loaded feed video: its [message] and the [chat] it is in. */
private data class FeedEntry(
    val message: Message,
    val chat: Chat,
) {
    val key: FeedKey get() = FeedKey(chat.id, message.id)
    val fileId: Int get() = (message.content as MessageContent.Video).video.file.id
}

/** A found message as a feed entry; null unless it is a video that is not secret (self-destructing). */
private fun FoundMessage.toFeedEntry(): FeedEntry? {
    val content = message.content as? MessageContent.Video ?: return null
    if (content.isSecret) return null
    return FeedEntry(message, chat)
}

/** Where the feed's loading stands, before items are mapped. */
private sealed interface FeedPhase {
    data object Loading : FeedPhase
    data object Empty : FeedPhase
    data class Failed(val error: DomainError) : FeedPhase
    data object Ready : FeedPhase
}

/** What is loaded and which item is current, changed together. */
private data class Feed(
    val entries: ImmutableList<FeedEntry> = persistentListOf(),
    val currentIndex: Int = 0,
    val phase: FeedPhase = FeedPhase.Loading,
    val mode: VideoFeedMode = VideoFeedMode.Forward,
    val session: Int = 0,
    val loadingMore: Boolean = false,
    val exhausted: Boolean = false,
) {
    val current: FeedEntry? get() = entries.getOrNull(currentIndex)

    /** The files of the current item and the two pages each way, which the feed follows. */
    fun nearbyFileIds(): Set<Int> {
        if (current == null) return emptySet()
        return (currentIndex - 2..currentIndex + 2)
            .mapNotNull { entries.getOrNull(it)?.fileId }
            .toSet()
    }
}

/** A heart changed from the rail: its count now, and whether the user is one of them. */
private data class HeartState(
    val count: Int,
    val chosen: Boolean,
)

/** Rail overrides over the loaded snapshots, by item. */
private data class Overrides(
    val hearts: Map<FeedKey, HeartState> = emptyMap(),
    val replies: Map<FeedKey, Int> = emptyMap(),
)

/** [action] of [key], waiting for its file, or running once [running] (a copy into the gallery). */
private data class Pending(
    val key: FeedKey,
    val action: MediaAction,
    val running: Boolean = false,
)

private data class PartialActions(
    val feed: Feed,
    val properties: Map<FeedKey, MessageProperties>,
    val savable: Map<FeedKey, Boolean>,
    val pending: Pending?,
)

private data class FavoriteUi(
    val isFavorite: Boolean,
    val pending: Boolean,
)

/** What a failed [MediaAction] says. */
private val MediaAction.failureEffect: MediaViewerEffect
    get() = when (this) {
        MediaAction.Share -> MediaViewerEffect.ShareFailed
        MediaAction.Save -> MediaViewerEffect.SaveFailed
        MediaAction.Copy -> MediaViewerEffect.CopyFailed
    }

/** What the player plays for this clip: its stream where it supports one, else its file once downloaded. */
private fun ViewerMedia.Clip.playTarget(
    messageId: Long,
    files: Map<Int, FileState>,
): PlayTarget? {
    val duration = video.duration * 1000L
    return when {
        video.supportsStreaming -> PlayTarget(messageId, PlaySource.Stream(fileId), VideoKind.Video, duration)
        else -> (files[fileId] as? FileState.Downloaded)?.path?.let { path ->
            PlayTarget(messageId, PlaySource.File(path), VideoKind.Video, duration)
        }
    }
}

/** The states of [fileIds], by id, starting from those [known] already (as in the viewer). */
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

/** A snackbar for [error]; none for `DomainError.Silent`. */
private fun SendChannel<MediaViewerEffect>.showError(
    error: DomainError,
    source: String,
) {
    if (error != DomainError.Silent) trySend(MediaViewerEffect.ShowError(error, source))
}
