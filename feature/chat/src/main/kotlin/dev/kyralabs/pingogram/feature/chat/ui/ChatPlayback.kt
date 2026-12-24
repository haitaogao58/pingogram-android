package dev.kyralabs.pingogram.feature.chat.ui

import android.view.Surface
import androidx.compose.runtime.mutableFloatStateOf
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.getOrNull
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.ChatHistory
import dev.kyralabs.pingogram.core.domain.model.DownloadPriority
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.domain.model.Message
import dev.kyralabs.pingogram.core.domain.model.MessageContent
import dev.kyralabs.pingogram.core.domain.model.SharedMediaKind
import dev.kyralabs.pingogram.core.domain.repository.FileRepository
import dev.kyralabs.pingogram.core.domain.repository.MusicFavourite
import dev.kyralabs.pingogram.core.domain.repository.MusicLibraryRepository
import dev.kyralabs.pingogram.core.domain.repository.MusicPlayMode
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSettingsRepository
import dev.kyralabs.pingogram.core.domain.repository.PlaybackSpeed
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import dev.kyralabs.pingogram.feature.chat.ui.content.Playback
import dev.kyralabs.pingogram.feature.chat.ui.player.AudioKind
import dev.kyralabs.pingogram.feature.chat.ui.player.AudioPlayer
import dev.kyralabs.pingogram.feature.chat.ui.player.MessageOrigin
import dev.kyralabs.pingogram.feature.chat.ui.player.NowPlaying
import dev.kyralabs.pingogram.feature.chat.ui.player.PlaybackAccount
import dev.kyralabs.pingogram.feature.chat.ui.player.PlaybackControls
import dev.kyralabs.pingogram.feature.chat.ui.player.PlayerModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch

/**
 * The voice messages, round video messages and songs of the chats as they play (`REQUIREMENTS.md` FR-C4): one at a
 * time in the whole app, which has one of these ([PlayerModule]), on an [AudioPlayer], from files the [account]
 * downloads. [state] is the message in the player and its chat; [controls] show it outside the conversation (the media
 * notification, the lock screen, headphones' buttons), which play, pause, seek and stop it too. Screens play through
 * a [ScreenPlayback] of their own, which sees its chat's message only; the screen that last played, paused or moved a
 * message owns it, and finds it, the next voice message and where failures go.
 *
 * - **Play and pause** ([playPause]) toggle the message in the player; another message stops it and plays instead.
 *   A file that is not on the device downloads at visible priority first and plays once it is there; the message
 *   shows as playing meanwhile, and pausing it stops the waiting, not the download.
 * - **Seek** ([seek]) moves the message in the player to a fraction of its length, shown at once; another message
 *   starts playing from there.
 * - **Next and previous**: as a voice message or song starts, TDLib's search finds the one before and after it in its
 *   chat (or topic), loaded or not, so it needs no screen: a voice message that ends plays the next newer voice
 *   message, as Telegram does, and the [controls] move to either. Songs stop at their end.
 * - **Progress**: while playing, the position goes into snapshot state every [TICK_MILLIS], which [Playback.progress]
 *   reads. Only the playing message's waveform or progress bar reads it, in the draw phase, so a tick neither changes
 *   [state] nor recomposes anything. Nothing ticks while paused: this is a UI ticker during playback, not polling.
 * - **Speed** ([changeSpeed], `REQUIREMENTS.md` FR-X4): voice and round video messages play at the speed remembered
 *   for the app ([PlaybackSettingsRepository.playbackSpeed]), read as each one starts; changing it changes what plays
 *   at once and is saved for whatever plays next. Songs play at 1×.
 * - **In the background** (NA-01, `docs/audit/m3-expressive-full-audit-2026-12.md`): a voice message or song plays
 *   on when its owner's screen stops ([onScreenShown]) or goes ([release]), until it ends or the user stops it; only
 *   a round video message, whose picture is on the screen, pauses, and what is paused when its screen goes stops.
 *   Nothing plays on once the account logs out or another one becomes active ([PlaybackAccount.ends]). The player and
 *   the controls are freed once nothing is in the player and its screen is gone.
 *
 * Main thread only, like the player. A failed download or speed not saved goes to the owner's
 * [ScreenPlayback.onError]; a file the player cannot play to its [ScreenPlayback.onPlaybackFailed], and to [log]
 * without user data. Public only because the view models' injected constructors take it.
 */
class ChatPlayback internal constructor(
    private val player: AudioPlayer,
    private val controls: PlaybackControls,
    private val account: PlaybackAccount,
    private val settings: PlaybackSettingsRepository,
    private val log: ChatLog,
    private val musicLibrary: MusicLibraryRepository,
) {
    /** Outlives every screen; on the main thread, like the player, once something plays. */
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    private val mutableState = MutableStateFlow<ChatMessagePlayback?>(null)

    /** The message in the player, playing or paused, or on its way there; null when none is. */
    internal val state: StateFlow<ChatMessagePlayback?> = mutableState.asStateFlow()

    private val mutableNowPlaying = MutableStateFlow<NowPlaying?>(null)

    /** What the [controls] show, for the player pill too, which acts on it through [remote]; null while nothing is. */
    internal val nowPlaying: StateFlow<NowPlaying?> = mutableNowPlaying.asStateFlow()

    // Stage 8.9: the vinyl player, its queue, mode and favourites.
    private val mutableMusicOpen = MutableStateFlow(false)
    internal val musicOpen: StateFlow<Boolean> = mutableMusicOpen.asStateFlow()
    private val mutableQueue = MutableStateFlow<List<Message>>(emptyList())
    internal val queue: StateFlow<List<Message>> = mutableQueue.asStateFlow()
    private val mutableMode = MutableStateFlow(MusicPlayMode.ListLoop)
    internal val mode: StateFlow<MusicPlayMode> = mutableMode.asStateFlow()
    private val mutableFavourites = MutableStateFlow<List<MusicFavourite>>(emptyList())
    internal val favourites: StateFlow<List<MusicFavourite>> = mutableFavourites.asStateFlow()
    private val mutableMusicNotice = MutableSharedFlow<String>(extraBufferCapacity = 4)
    internal val musicNotice: SharedFlow<String> = mutableMusicNotice.asSharedFlow()
    private var libraryWatch: Job? = null
    private var activeSlot = 0

    private var session: Session? = null

    /** Ends what plays once its account does; from the first message after the player was freed. */
    private var accountWatch: Job? = null

    /** The speed speech plays at: the remembered one, once something played; the player has it too. */
    private var speed = PlaybackSpeed.Normal
        set(speed) {
            field = speed
            player.speed = speed.factor
            publish()
        }

    /** Saving the speed last changed, which the next message waits for, so it reads the speed saved. */
    private var savingSpeed: Job? = null

    /** What the player does by itself: pause or play on, reach the end, fail. */
    private val listener =
        object : AudioPlayer.Listener {
            override fun onPlayingChanged(isPlaying: Boolean) {
                val current = session?.takeIf { it.media != null && it.isPlaying != isPlaying } ?: return
                current.isPlaying = isPlaying
                if (isPlaying) current.startTicker(scope, player) else current.stopTicker(player)
                publish()
            }

            override fun onEnded() {
                val ended = session?.takeIf { it.media != null } ?: return
                if (ended.media?.kind == AudioKind.Music) {
                    // Stage 8.9: a song that ends advances by the play mode instead of stopping.
                    if (ended.isPlaying) advance(ended, forward = true, ended = true) else stop(forGood = true)
                    return
                }
                if (ended.media?.kind != AudioKind.Speech) return stop(forGood = true)
                // Still playing while the next one is looked for, so the media session keeps the app running.
                ended.stopTicker(player)
                ended.preparing =
                    scope.launch {
                        ended.lookingAround?.join()
                        val next = ended.next
                        // Unless the user paused, or played something else, meanwhile.
                        if (session !== ended) return@launch
                        if (next != null && ended.isPlaying) {
                            start(ended.owner, next.id, startFraction = 0f, found = next)
                        } else {
                            stop(forGood = true)
                        }
                    }
            }

            override fun onError() {
                val failed = session ?: return
                log.warn("Playback failed: ${failed.media?.kind}")
                failed.owner.onPlaybackFailed()
                if (failed.playable?.kind == AudioKind.Music) {
                    mutableMusicNotice.tryEmit("这首歌无法播放")
                }
                stop(forGood = true)
            }
        }

    /** What the user does with the [controls] and the player pill. */
    internal val remote: PlaybackControls.Listener =
        object : PlaybackControls.Listener {
            override fun onPlay() {
                session?.takeUnless { it.isPlaying }?.let { if (it.resume(scope, player)) publish() }
            }

            override fun onPause() {
                session?.takeIf { it.isPlaying }?.let { pause(it.owner) }
            }

            override fun onSeek(positionMillis: Long) {
                val current = session ?: return
                val length = current.media?.let(player::lengthOf) ?: return
                if (length > 0) seek(current.owner, current.messageId, positionMillis.toFloat() / length)
            }

            override fun onStop() {
                stop()
                freePlayer()
            }

            override fun onNext() {
                val current = session ?: return
                if (current.playable?.kind == AudioKind.Music) {
                    advance(current, forward = true, ended = false)
                } else {
                    current.next?.let { start(current.owner, it.id, startFraction = 0f, found = it) }
                }
            }

            override fun onPrevious() {
                val current = session ?: return
                if (current.playable?.kind == AudioKind.Music) {
                    advance(current, forward = false, ended = false)
                } else {
                    current.previous?.let { start(current.owner, it.id, startFraction = 0f, found = it) }
                }
            }

            override fun onChangeSpeed() {
                session?.let { changeSpeed(it.owner) }
            }
        }

    init {
        player.listener = listener
        controls.listener = remote
    }


    // Stage 8.9: the vinyl player's commands. The queue is the current chat's songs (shared-media order,
    // newest first, up to 100); favourites are the active account's, streamed by file/message on tap.

    internal fun openMusicPlayer() {
        watchLibrary()
        if (session?.playable?.kind == AudioKind.Music) mutableMusicOpen.value = true
    }

    internal fun closeMusicPlayer() {
        mutableMusicOpen.value = false
    }

    internal fun cycleMode() {
        val next = mutableMode.value.next
        mutableMode.value = next
        scope.launch { musicLibrary.setPlayMode(next) }
    }

    /** Stage 8.9: a song tapped in shared media: fetch it in its chat and open the vinyl player. */
    internal fun playMusicMessage(
        chatId: Long,
        messageId: Long,
    ) {
        watchLibrary()
        val owner = session?.owner?.takeIf { it.chatId == chatId } ?: dummyOwner(chatId)
        scope.launch {
            val message = account.messages().message(chatId, messageId).getOrNull()
            if (message?.content?.playable?.kind != AudioKind.Music) {
                mutableMusicNotice.tryEmit("这首歌无法播放")
                return@launch
            }
            start(owner, message.id, startFraction = 0f, found = message, chatId = chatId, openMusic = true)
        }
    }

    internal fun playQueueIndex(index: Int) {
        val current = session ?: return
        val target = mutableQueue.value.getOrNull(index) ?: return
        start(current.owner, target.id, startFraction = 0f, found = target, chatId = target.chatId)
    }

    internal fun toggleFavouriteCurrent() {
        val current = session ?: return
        val media = current.playable?.takeIf { it.kind == AudioKind.Music } ?: return
        val favourite =
            MusicFavourite(
                chatId = current.chatId,
                messageId = current.messageId,
                fileId = media.fileId,
                title = media.title.orEmpty(),
                performer = media.performer.orEmpty(),
                durationSeconds = (media.durationMillis / MILLIS).toInt(),
                coverFileId = media.coverFileId,
            )
        scope.launch {
            activeSlot = account.activeSlot()
            musicLibrary.toggleFavourite(activeSlot, favourite)
        }
    }

    internal fun removeFavourite(favourite: MusicFavourite) {
        scope.launch {
            musicLibrary.removeFavourite(activeSlot, favourite.chatId, favourite.messageId)
        }
    }

    internal fun playFavourite(favourite: MusicFavourite) {
        watchLibrary()
        val owner = session?.owner ?: dummyOwner(favourite.chatId)
        if (favourite.chatId == 0L) {
            // A profile-music favourite: no message, stream the file itself.
            start(
                owner,
                favourite.messageId,
                startFraction = 0f,
                chatId = 0L,
                openMusic = true,
                synthetic =
                    Playable(
                        fileId = favourite.fileId,
                        kind = AudioKind.Music,
                        durationMillis = favourite.durationSeconds * MILLIS,
                        title = favourite.title,
                        performer = favourite.performer,
                        coverFileId = favourite.coverFileId,
                    ),
            )
            mutableQueue.value = emptyList()
            return
        }
        scope.launch {
            val message = account.messages().message(favourite.chatId, favourite.messageId).getOrNull()
            if (message?.content?.playable?.kind != AudioKind.Music) {
                mutableMusicNotice.tryEmit("这首收藏的来源已删除，无法播放")
                return@launch
            }
            start(owner, message.id, startFraction = 0f, found = message, chatId = favourite.chatId, openMusic = true)
        }
    }

    private fun dummyOwner(chatId: Long): ScreenPlayback =
        ScreenPlayback(
            playback = this,
            chatId = chatId,
            topic = null,
            loaded = { ChatHistory(messages = kotlinx.collections.immutable.persistentListOf(), reachedStart = true) },
            showError = { mutableMusicNotice.tryEmit("播放失败，请重试") },
            showPlaybackFailed = { mutableMusicNotice.tryEmit("这首歌无法播放") },
        )

    private fun watchLibrary() {
        if (libraryWatch != null) return
        libraryWatch =
            scope.launch {
                launch { musicLibrary.playMode.collect { mutableMode.value = it } }
                activeSlot = account.activeSlot()
                musicLibrary.favourites(activeSlot).collect { mutableFavourites.value = it }
            }
    }

    /** Loads [session]'s chat songs as the queue, keeping [message] in it even past the first page. */
    private fun loadQueue(
        session: Session,
        message: Message,
    ) {
        scope.launch {
            val page =
                account
                    .media()
                    .page(session.chatId, SharedMediaKind.Music, limit = 100)
                    .getOrNull()
                    ?.messages
                    .orEmpty()
                    .filter { it.content.playable?.kind == AudioKind.Music }
            if (this@ChatPlayback.session !== session) return@launch
            mutableQueue.value = if (page.any { it.id == message.id }) page else listOf(message) + page
        }
    }

    /** Stage 8.9: moves from [from] by the play mode; [ended] is the song finishing, not a button. */
    private fun advance(
        from: Session,
        forward: Boolean,
        ended: Boolean,
    ) {
        val queue = mutableQueue.value
        val index = queue.indexOfFirst { it.id == from.messageId && it.chatId == from.chatId }
        if (queue.isEmpty() || index < 0) {
            val neighbour = if (forward) from.next else from.previous
            if (neighbour != null) {
                start(from.owner, neighbour.id, startFraction = 0f, found = neighbour, chatId = neighbour.chatId)
            } else if (ended) {
                stop(forGood = true)
            }
            return
        }
        val targetIndex =
            when {
                ended && mutableMode.value == MusicPlayMode.SingleLoop -> index
                mutableMode.value == MusicPlayMode.Shuffle && queue.size > 1 -> {
                    var pick = index
                    while (pick == index) pick = queue.indices.random()
                    pick
                }
                mutableMode.value == MusicPlayMode.Reverse -> {
                    if (forward) (index - 1).mod(queue.size) else (index + 1).mod(queue.size)
                }
                else -> if (forward) (index + 1).mod(queue.size) else (index - 1).mod(queue.size)
            }
        val target = queue[targetIndex]
        start(from.owner, target.id, startFraction = 0f, found = target, chatId = target.chatId)
    }

    /** Plays or pauses message [messageId] of [owner]'s chat; another message in the player stops. */
    internal fun playPause(
        owner: ScreenPlayback,
        messageId: Long,
    ) {
        val current = session?.takeIf { it.isOf(owner, messageId) }
        current?.owner = owner
        player.onScreen = true
        when {
            current == null -> {
                start(owner, messageId, startFraction = 0f, openMusic = true)
            }

            current.isPlaying -> {
                pause(owner)
            }

            else -> {
                if (current.resume(scope, player)) publish()
            }
        }
    }

    /**
     * Plays speech at the next speed (1×, 1.5×, 2×, then 1× again), now and from now on, saved for the app; [owner]
     * hears of a failure to save it.
     */
    internal fun changeSpeed(owner: ScreenPlayback) {
        val next = speed.next
        speed = next
        savingSpeed = scope.launch { settings.setPlaybackSpeed(next).onFailure(owner::onError) }
    }

    /**
     * Plays message [messageId] of [owner]'s chat from [fraction] (0–1) of its length: moves there at once if it is in
     * the player, else starts it there.
     */
    internal fun seek(
        owner: ScreenPlayback,
        messageId: Long,
        fraction: Float,
    ) {
        val target = fraction.coerceIn(0f, 1f)
        val current = session?.takeIf { it.isOf(owner, messageId) }
        if (current == null) {
            start(owner, messageId, target)
            return
        }
        current.owner = owner
        current.progress.floatValue = target
        // On its way to the player, it starts from there.
        val media = current.media ?: return
        player.seekTo((target * player.lengthOf(media)).toLong())
        publish()
    }

    /** Pauses what [owner] plays, and stops waiting for a file to play. */
    internal fun pause(owner: ScreenPlayback) {
        val current = session?.takeIf { it.owner === owner } ?: return
        if (current.media == null) {
            stop()
        } else if (current.isPlaying) {
            player.pause()
            current.isPlaying = false
            current.stopTicker(player)
            publish()
        }
    }

    /**
     * [owner]'s screen shows again, or stopped ([shown] false: the app is in the background, or another screen covers
     * it). While it shows, the phone held to the ear plays a voice message at the earpiece; once it stops, a voice
     * message or song it plays plays on, without raise to listen, and a round video message pauses.
     */
    internal fun onScreenShown(
        owner: ScreenPlayback,
        shown: Boolean,
    ) {
        val current = session?.takeIf { it.owner === owner } ?: return
        player.onScreen = shown
        if (!shown && current.isVideo) pause(owner)
    }

    /** Where the picture of the round video message in the player shows; null for none. */
    var videoSurface: Surface? by player::videoSurface

    /**
     * [owner] is gone: a voice message or song it plays plays on, anything else of it stops; the player is freed
     * unless something is still in it, and plays again when asked.
     */
    internal fun release(owner: ScreenPlayback) =
        TeardownTrace.section("chat.playback.release") {
            val current = session
            if (current?.owner === owner && (current.isVideo || !current.isPlaying)) stop()
            if (session == null) freePlayer()
        }

    /**
     * Stops what was in the player and brings message [messageId] of [owner]'s chat there: once its file is on the
     * device, it plays from [startFraction] of its length, unless it was paused or replaced meanwhile. The message is
     * [found] if given, else in [owner]'s loaded history; nothing plays for one that is in neither or not a voice
     * message or song, or whose download fails.
     */
    private fun start(
        owner: ScreenPlayback,
        messageId: Long,
        startFraction: Float,
        found: Message? = null,
        chatId: Long = owner.chatId,
        openMusic: Boolean = false,
        synthetic: Playable? = null,
    ) {
        stop(publish = false)
        val session = Session(owner, messageId, startFraction, chatId)
        this.session = session
        publish()
        if (accountWatch == null) {
            accountWatch =
                scope.launch {
                    // The account logged out, or another one became active: nothing of it plays on.
                    account.ends().first()
                    stop()
                    freePlayer()
                }
        }
        session.preparing =
            scope.launch {
                savingSpeed?.join()
                settings.playbackSpeed.first().let { if (it != speed) speed = it }
                val message =
                    found
                        ?: if (synthetic != null) {
                            null
                        } else if (chatId == owner.chatId) {
                            owner.history().messages.findById(messageId)
                        } else {
                            account.messages().message(chatId, messageId).getOrNull()
                        }
                val media = synthetic ?: message?.content?.playable
                session.playable = media
                if (media?.kind == AudioKind.Music) {
                    watchLibrary()
                    if (openMusic) mutableMusicOpen.value = true
                    if (message != null) loadQueue(session, message)
                }
                publish()
                if (message != null && media != null) {
                    session.lookingAround =
                        scope.launch {
                            session.lookAround(account, message, media.neighbours)
                            if (this@ChatPlayback.session === session) publish()
                        }
                }
                if (media == null) {
                    if (this@ChatPlayback.session === session) stop(forGood = true)
                    return@launch
                }
                val startAt = (session.progress.floatValue * media.durationMillis).toLong()
                if (media.kind == AudioKind.Music) {
                    session.preparing = null
                    session.media = media
                    // Stage 8.9: music streams as it downloads; no waiting for the whole file, and a
                    // seek past what is downloaded downloads from there (TdlibDataSource).
                    player.playStream(media.fileId, media.kind, startAt)
                } else {
                    val file = account.files().downloaded(media.fileId, owner::onError)
                    if (file == null) {
                        if (this@ChatPlayback.session === session) stop(forGood = true)
                        return@launch
                    }
                    if (this@ChatPlayback.session !== session) return@launch
                    session.preparing = null
                    session.media = media
                    player.play(file.path, media.kind, startAt)
                }
                session.startTicker(scope, player)
                publish()
            }
    }

    /** Nothing plays any more, and nothing will until a screen asks: frees the player and the controls. */
    private fun freePlayer() {
        mutableMusicOpen.value = false
        accountWatch?.cancel()
        accountWatch = null
        player.release()
        controls.release()
    }

    /**
     * Ends the session: stops waiting for its file, the ticker, and the player. [forGood] when it ended or failed: the
     * player and the controls are freed too once its screen is gone.
     */
    private fun stop(
        publish: Boolean = true,
        forGood: Boolean = false,
    ) {
        val current = session ?: return
        session = null
        current.preparing?.cancel()
        current.lookingAround?.cancel()
        current.ticker?.cancel()
        if (current.media != null) player.stop()
        if (publish) publish()
        if (forGood && current.owner.isReleased) freePlayer()
    }

    private fun publish() {
        val session = session
        mutableState.value =
            session?.let {
                val playback = Playback(it.isPlaying, it.readProgress, speed = speed)
                ChatMessagePlayback(it.chatId, MessagePlayback(it.messageId, playback))
            }
        val shown = session?.let { it.nowPlaying(player, speed) { this.session === it } }
        mutableNowPlaying.value = shown
        controls.show(shown)
    }
}

/** Message [playback] of chat [chatId] in the app's player ([ChatPlayback.state]). */
internal data class ChatMessagePlayback(
    val chatId: Long,
    val playback: MessagePlayback,
)

/**
 * Message [messageId] of [owner]'s chat in the player, or on its way there while [media] is null: playing (or about
 * to) while [isPlaying], and how far, in snapshot state of its own, so a message that leaves the player keeps no
 * reader.
 */
private class Session(
    var owner: ScreenPlayback,
    val messageId: Long,
    startFraction: Float,
    /** Stage 8.9: the message's own chat, which a favourite played from elsewhere differs from the owner's. */
    val chatId: Long = owner.chatId,
) {
    /** Whether this is message [messageId] of [screen]'s chat. */
    fun isOf(
        screen: ScreenPlayback,
        messageId: Long,
    ) = this.messageId == messageId && chatId == screen.chatId

    val progress = mutableFloatStateOf(startFraction)
    val readProgress: () -> Float = { progress.floatValue }
    var isPlaying = true

    /** The message's, once found; [media] once in the player. */
    var playable: Playable? = null
    var media: Playable? = null
    var preparing: Job? = null

    /** The messages of its kind before and after it in its chat, and where it is from, once known ([lookingAround]). */
    var previous: Message? = null
    var next: Message? = null
    var origin: MessageOrigin? = null
    var lookingAround: Job? = null

    /** A round video message, whose picture is on its screen. */
    val isVideo get() = playable?.video == true

    /** Puts the position into [progress] while it plays. */
    var ticker: Job? = null

    /** Plays on from where it paused, once it is in the [player]; false while it is on its way there. */
    fun resume(
        scope: CoroutineScope,
        player: AudioPlayer,
    ): Boolean {
        if (media == null) return false
        player.resume()
        isPlaying = true
        startTicker(scope, player)
        return true
    }

    fun startTicker(
        scope: CoroutineScope,
        player: AudioPlayer,
    ) {
        ticker?.cancel()
        ticker =
            scope.launch {
                while (true) {
                    progress.floatValue = player.playedFraction(this@Session)
                    delay(TICK_MILLIS)
                }
            }
    }

    fun stopTicker(player: AudioPlayer) {
        ticker?.cancel()
        ticker = null
        progress.floatValue = player.playedFraction(this)
    }
}

/**
 * What the player needs of a voice message, round video message ([video]) or song: its file, what kind of audio it is,
 * and its length; a song's [title] and [performer] too.
 */
private class Playable(
    val fileId: Int,
    val kind: AudioKind,
    val durationMillis: Long,
    val video: Boolean = false,
    val title: String? = null,
    val performer: String? = null,
    val coverFileId: Int? = null,
) {
    /** What plays before and after it: songs around a song, voice messages around speech. */
    val neighbours get() = if (kind == AudioKind.Music) SharedMediaKind.Music else SharedMediaKind.Voice
}

private val MessageContent.playable: Playable?
    get() =
        when (this) {
            is MessageContent.VoiceNote -> {
                Playable(voiceNote.file.id, AudioKind.Speech, voiceNote.duration * MILLIS)
            }

            is MessageContent.VideoNote -> {
                Playable(videoNote.file.id, AudioKind.Speech, videoNote.duration * MILLIS, video = true)
            }

            is MessageContent.Audio -> {
                Playable(
                    audio.file.id,
                    AudioKind.Music,
                    audio.duration * MILLIS,
                    title = audio.title.ifBlank { audio.fileName },
                    performer = audio.performer,
                    coverFileId = audio.albumCoverThumbnail?.file?.id,
                )
            }

            else -> {
                null
            }
        }

/**
 * How the controls show this session, which plays at [speed] if it is speech; its position is the [player]'s while
 * the session [isCurrent] and in the player.
 */
private fun Session.nowPlaying(
    player: AudioPlayer,
    speed: PlaybackSpeed,
    isCurrent: () -> Boolean,
): NowPlaying {
    val found = playable
    val length = found?.durationMillis ?: 0L
    return NowPlaying(
        chatId = chatId,
        messageId = messageId,
        kind =
            when {
                found?.kind == AudioKind.Music -> NowPlaying.Kind.Song
                isVideo -> NowPlaying.Kind.RoundVideo
                else -> NowPlaying.Kind.Voice
            },
        title = found?.title,
        performer = found?.performer,
        isPlaying = isPlaying,
        isLoaded = media != null,
        hasPrevious = previous != null,
        hasNext = next != null,
        origin = origin,
        progress = readProgress,
        durationMillis = media?.let(player::lengthOf) ?: length,
        speed = if (found?.kind == AudioKind.Music) 1f else speed.factor,
        positionMillis = {
            if (media != null && isCurrent()) {
                player.positionMillis
            } else {
                (progress.floatValue * length).toLong()
            }
        },
        fileId = found?.fileId ?: 0,
        coverFileId = found?.coverFileId,
    )
}

/**
 * Finds the message of [kind] before and after this session's [message] in its chat (or topic) with TDLib's search,
 * none where a search fails, and where [message] comes from, in [account].
 */
private suspend fun Session.lookAround(
    account: PlaybackAccount,
    message: Message,
    kind: SharedMediaKind,
) = coroutineScope {
    val media = account.media()
    val chatId = this@lookAround.chatId
    val topic = owner.topic
    val from = async { account.origin(message) }
    val older = async { media.nextTo(chatId, kind, messageId, newer = false, topic).getOrNull() }
    val newer = async { media.nextTo(chatId, kind, messageId, newer = true, topic).getOrNull() }
    previous = older.await()
    next = newer.await()
    origin = from.await()
}

/** The player's length of [media], or the message's until the player knows it. */
private fun AudioPlayer.lengthOf(media: Playable): Long = durationMillis ?: media.durationMillis

/** How much of [session] has played, 0–1; what it shows while it is not in the player yet. */
private fun AudioPlayer.playedFraction(session: Session): Float {
    val media = session.media ?: return session.progress.floatValue
    val length = lengthOf(media)
    return if (length > 0) (positionMillis.toFloat() / length).coerceIn(0f, 1f) else 0f
}

/**
 * File [fileId] once it is on the device, downloading it at visible priority first unless it already downloads; null
 * if the download cannot start, which goes to [onError].
 */
private suspend fun FileRepository.downloaded(
    fileId: Int,
    onError: (DomainError) -> Unit,
): FileState.Downloaded? {
    var requested = false
    var failure: DomainError? = null
    val file =
        observe(fileId)
            .transformWhile { state ->
                if (state is FileState.Downloaded) {
                    emit(state)
                    false
                } else {
                    if (!requested && !(state is FileState.Downloading && state.isActive)) {
                        requested = true
                        download(fileId, DownloadPriority.Visible).onFailure { failure = it }
                    }
                    failure == null
                }
            }.firstOrNull()
    failure?.let(onError)
    return file
}

private const val MILLIS = 1000L

/** How often the position goes into the progress while playing: about every second frame at 60 Hz. */
private const val TICK_MILLIS = 32L
