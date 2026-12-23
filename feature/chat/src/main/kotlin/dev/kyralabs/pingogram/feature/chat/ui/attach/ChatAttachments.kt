package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.common.result.onFailure
import dev.kyralabs.pingogram.core.domain.model.Animation
import dev.kyralabs.pingogram.core.domain.model.Attachment
import dev.kyralabs.pingogram.core.domain.model.AttachmentKind
import dev.kyralabs.pingogram.core.domain.model.DeviceLocation
import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.PollLimits
import dev.kyralabs.pingogram.core.domain.model.ReplyTarget
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.domain.repository.AttachmentRepository
import dev.kyralabs.pingogram.core.ui.trace.TeardownTrace
import dev.kyralabs.pingogram.feature.chat.ui.ChatEffect
import dev.kyralabs.pingogram.feature.chat.ui.ChatEvent
import dev.kyralabs.pingogram.feature.chat.ui.composer.ChatComposer
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import dev.kyralabs.pingogram.feature.chat.ui.composer.ContentGrant
import dev.kyralabs.pingogram.feature.chat.ui.composer.ReceivedRoute
import dev.kyralabs.pingogram.feature.chat.ui.composer.followedBy
import dev.kyralabs.pingogram.feature.chat.ui.composer.restoredText
import dev.kyralabs.pingogram.feature.chat.ui.composer.savedEntities
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What the composer's attach menu does (`REQUIREMENTS.md` FR-C5), for `ChatViewModel`: picked photos, videos and files
 * in a preview before they are sent, a photo from the camera, a contact, the device's location, a poll, and cancelling
 * uploads.
 *
 * - **Preview** ([preview]): picked items show at once, each being prepared ([AttachmentRepository.prepare]) one after
 *   the other, then ready; an item that fails is dropped with a snackbar. Items can be removed; closing the preview
 *   ([dismissPreview]) stops what is being prepared and deletes the copies. More picked from the same kind of picker
 *   join the preview; from the other kind, they replace it. [caption] is its caption, with the composer's formatting.
 * - **Sending** ([sendPreview], [sendContact], [sendLocation], [sendSticker], [sendPoll]) closes what was open at
 *   once, takes the composer's reply along ([ReplyHandoff]), and sends; a refusal gives the reply back with a snackbar
 *   ([ChatEffect.ShowError]), a scheduled message is confirmed ([ChatEffect.MessageScheduled]). A refused poll opens
 *   again as it was.
 * - **Without compression** ([setOriginal]; on at first where Data and storage says so, [originalByDefault]): the
 *   gallery's photos and videos are prepared again from their URIs when sent, as files at their size without their
 *   metadata (`AttachmentKind.Original`); one that cannot be keeps its compressed copy.
 * - **Shared files** ([addShared], direct share) join the preview like picked ones, their text as its caption.
 * - **Replacing media** ([pickReplacement], `REQUIREMENTS.md` FR-C6): content picked to replace the media of a message
 *   being edited opens in a preview of its own, one item without a caption (the edit's text is the caption), which
 *   [takeReplacement] hands over once ready, its copy then the taker's.
 * - **Camera** ([takePhoto]): a new file for the camera app ([ChatEffect.LaunchCamera]), whose photo joins the preview
 *   ([photoTaken]); not taken, the file is deleted.
 * - **Process death**: the preview's ready attachments, the caption, the poll form and the camera's file are kept in
 *   [savedState]; items still being prepared are dropped, as their picker's grant does not survive.
 *
 * Runs in [scope], the view model's, on the main thread like the text fields, keeping the caption and the poll form
 * in [savedState] from [start] on. [release] deletes what was never sent when the conversation is left.
 */
@Suppress("TooManyFunctions") // An entry point per thing the attach menu does, as in ChatComposer.
internal class ChatAttachments(
    private val chatId: Long,
    private val repository: AttachmentRepository,
    private val savedState: SavedStateHandle,
    private val scope: CoroutineScope,
    private val replies: ReplyHandoff,
    private val onEffect: (ChatEffect) -> Unit,
    private val originalByDefault: () -> Boolean = { false },
    private val pollLimits: suspend () -> PollLimits = { PollLimits() },
    private val now: () -> Long = { System.currentTimeMillis() / MILLIS_PER_SECOND },
) {
    /** The caption of the preview's photos, videos or files. */
    val caption =
        ComposerText(restoredText(savedState[KEY_CAPTION], savedState[KEY_CAPTION_ENTITIES]) ?: FormattedText.Empty)

    /** The form of a new poll. */
    val poll = PollEditor(savedState.restoredPoll())

    /** The form of a new checklist. */
    val checklist = ChecklistEditor(savedState.restoredChecklist())

    private var nextKey = 0L

    private val mutablePreview =
        MutableStateFlow(
            savedState.restoredPreview()?.let { (kind, attachments) ->
                val items = attachments.map { PreviewItem.Ready(nextKey++, it) }.toPersistentList()
                PreviewDraft(kind, items, replacing = savedState[KEY_REPLACING])
            },
        )

    /** The picked items before they are sent; null while there is no preview. */
    val preview: StateFlow<PreviewDraft?> = mutablePreview.asStateFlow()

    private val mutablePollOpen = MutableStateFlow(savedState.restoredPollOpen())

    /** Whether the poll form is open. */
    val isPollOpen: StateFlow<Boolean> = mutablePollOpen.asStateFlow()

    private val mutableChecklistOpen = MutableStateFlow(savedState.restoredChecklistOpen())

    /** Whether the checklist form is open. */
    val isChecklistOpen: StateFlow<Boolean> = mutableChecklistOpen.asStateFlow()

    /** The jobs preparing picked files, which closing the preview stops. */
    private val preparing = mutableSetOf<Job>()

    /**
     * The gallery's URIs of the preview's photos and videos, by item, to prepare them again without compression when
     * sent so; lost with the process, as the picker's grants are.
     */
    private val sources = mutableMapOf<Long, String>()

    /** Starts keeping the caption and the poll form in [savedState], once. */
    fun start() {
        scope.launch {
            snapshotFlow { caption.content }.collect { content ->
                savedState[KEY_CAPTION] = content.text
                savedState[KEY_CAPTION_ENTITIES] = content.savedEntities()
            }
        }
        scope.launch { snapshotFlow { poll.draft }.collect { savedState.savePoll(isPollOpen.value, it) } }
        scope.launch {
            snapshotFlow { checklist.draft }.collect { savedState.saveChecklist(isChecklistOpen.value, it) }
        }
    }

    /** Photos and videos from the Photo Picker, by their URIs. */
    fun pickMedia(uris: List<String>) = pick(uris, AttachmentKind.Media)

    /** Files from the document picker, by their URIs. */
    fun pickFiles(uris: List<String>) = pick(uris, AttachmentKind.Document)

    /**
     * Files shared into the chat (`REQUIREMENTS.md` FR-N2, direct share), by their URIs, read with the grant they came
     * with: they join the preview as [kind] says, as picked ones do, [text] becoming its caption after what it holds.
     */
    fun addShared(
        uris: List<String>,
        kind: AttachmentKind,
        text: FormattedText,
    ) {
        pick(uris, kind)
        if (text.text.isBlank() || mutablePreview.value == null) return
        val current = caption.content
        caption.setContent(if (current.text.isBlank()) text else current.followedBy(text))
    }

    /** Asks the camera app for a photo, into a new file of the app's cache. */
    fun takePhoto() {
        scope.launch {
            when (val file = repository.newCameraFile()) {
                is Outcome.Success -> {
                    savedState[KEY_CAMERA_FILE] = file.value
                    onEffect(ChatEffect.LaunchCamera(file.value))
                }

                is Outcome.Failure -> {
                    onEffect(ChatEffect.ShowError(file.error, source = "user:attach-send"))
                }
            }
        }
    }

    /** The camera app returned: with a photo if [taken], which joins the preview; else its file is deleted. */
    fun photoTaken(taken: Boolean) {
        val path = savedState.remove<String>(KEY_CAMERA_FILE) ?: return
        if (!taken) {
            repository.discardCameraFile(path)
            return
        }
        val key = startItems(AttachmentKind.Media, count = 1).single()
        track(scope.launch { finish(key, repository.prepareCameraPhoto(path)) })
    }

    /** Removes item [key] from the preview, deleting its copy; the preview closes with its last item. */
    fun remove(key: Long) {
        val draft = mutablePreview.value ?: return
        val item = draft.items.firstOrNull { it.key == key } ?: return
        (item as? PreviewItem.Ready)?.let { repository.discard(listOf(it.attachment)) }
        val items = draft.items.removing(item)
        sources -= key
        if (items.isEmpty()) close() else setPreview(draft.copy(items = items, offersOriginal = offersOriginal()))
    }

    /** The preview's photos and videos go without compression ([original]), or compressed. */
    fun setOriginal(original: Boolean) {
        val draft = mutablePreview.value?.takeIf { it.offersOriginal } ?: return
        setPreview(draft.copy(original = original))
    }

    /** Closes the preview without sending: what is being prepared stops, and the copies are deleted. */
    fun dismissPreview() {
        val draft = mutablePreview.value ?: return
        repository.discard(draft.attachments)
        close()
    }

    /**
     * Content picked at [uri] to replace the media of message [messageId], being edited, as [kind] says: it opens in a
     * preview of its own, being prepared, in place of any other.
     */
    fun pickReplacement(
        uri: String,
        kind: AttachmentKind,
        messageId: Long,
    ) {
        dismissPreview()
        val key = nextKey++
        setPreview(PreviewDraft(kind, persistentListOf(PreviewItem.Preparing(key)), replacing = messageId))
        track(scope.launch { finish(key, repository.prepare(uri, kind)) })
    }

    /**
     * Takes the replacement out of its preview once it is ready, closing the preview without deleting its copy, which
     * is the caller's then; null while there is none, or it is not ready.
     */
    fun takeReplacement(): Replacement? {
        val draft = mutablePreview.value?.takeIf { it.isReady }
        val messageId = draft?.replacing
        val attachment = draft?.attachments?.singleOrNull()
        if (messageId == null || attachment == null) return null
        setPreview(null)
        return Replacement(messageId, attachment)
    }

    /** Sends the preview's items with its caption as [options] say, once all are ready. */
    fun sendPreview(options: SendOptions) {
        val draft = mutablePreview.value?.takeIf { it.isReady && it.replacing == null } ?: return
        val text = caption.content
        setPreview(null)
        caption.setContent(FormattedText.Empty)
        val replyTo = replies.takeReply()
        val originals =
            if (draft.original) {
                draft.items.mapNotNull { item ->
                    sources[item.key]?.let { item to it }
                }
            } else {
                emptyList()
            }
        sources.clear()
        scope.launch {
            val attachments = if (originals.isEmpty()) draft.attachments else withOriginals(draft, originals.toMap())
            val result = repository.send(chatId, attachments, text, options, replyTo)
            report(result, options, replyTo)
        }
    }

    /**
     * The preview's attachments with each of [originals] prepared again from its gallery URI without compression, in
     * their order; one that fails to keeps its compressed copy, which holds no metadata either.
     */
    private suspend fun withOriginals(
        draft: PreviewDraft,
        originals: Map<PreviewItem, String>,
    ): List<Attachment> =
        draft.items.mapNotNull { item ->
            val compressed = (item as? PreviewItem.Ready)?.attachment ?: return@mapNotNull null
            val uri = originals[item] ?: return@mapNotNull compressed
            when (val original = repository.prepare(uri, AttachmentKind.Original)) {
                is Outcome.Success -> original.value.also { repository.discard(listOf(compressed)) }
                is Outcome.Failure -> compressed
            }
        }

    /** Sends the contact the contact picker returned at [uri], read while its grant lasts. */
    fun sendContact(uri: String) {
        scope.launch {
            when (val contact = repository.readContact(uri)) {
                is Outcome.Success -> {
                    val replyTo = replies.takeReply()
                    val sent = repository.sendContact(chatId, contact.value, replyTo = replyTo)
                    report(sent, SendOptions(), replyTo)
                }

                is Outcome.Failure -> {
                    onEffect(ChatEffect.ShowError(contact.error, source = "user:attach-send"))
                }
            }
        }
    }

    /** Sends [location], the device's, as [options] say, with the composer's reply. */
    fun sendLocation(
        location: DeviceLocation,
        options: SendOptions,
    ) {
        val replyTo = replies.takeReply()
        scope.launch { report(repository.sendLocation(chatId, location, options, replyTo), options, replyTo) }
    }

    /** Sends [sticker], tapped in the composer's sticker panel, at once, with the composer's reply. */
    fun sendSticker(sticker: Sticker) {
        val replyTo = replies.takeReply()
        val options = SendOptions()
        scope.launch { report(repository.sendSticker(chatId, sticker, options, replyTo), options, replyTo) }
    }

    /**
     * Files the keyboard inserted into the composer ([ChatEvent.KeyboardFiles]), its grant on them held until they are
     * copied, then released: a possible sticker is sent at once as one ([AttachmentRepository.sendStickerImage]), with
     * the composer's reply, if its image has transparent pixels ([AttachmentRepository.isStickerImage]); anything else
     * opens in the preview as picked files do, copied at once.
     */
    fun receiveFromKeyboard(event: ChatEvent.KeyboardFiles) {
        val kind = if (event.isMedia) AttachmentKind.Media else AttachmentKind.Document
        val uri = event.uris.singleOrNull()
        if (event.route != ReceivedRoute.Sticker || uri == null) {
            pick(event.uris, kind, event.grant)
            return
        }
        scope.launch {
            var handedOn = false
            try {
                if (repository.isStickerImage(uri)) {
                    val replyTo = replies.takeReply()
                    val options = SendOptions()
                    report(repository.sendStickerImage(chatId, uri, options, replyTo), options, replyTo)
                } else {
                    pick(event.uris, kind, event.grant)
                    handedOn = true
                }
            } finally {
                if (!handedOn) event.grant?.release()
            }
        }
    }

    /** Sends a greeting sticker in reply to member join message [messageId] ("Wave"). */
    fun wave(messageId: Long) {
        val replyTo = ReplyTarget(messageId)
        val options = SendOptions()
        scope.launch { report(repository.sendGreetingSticker(chatId, replyTo, options), options, replyTo) }
    }

    /** Sends the GIF of [event], with [composer]'s text as its caption, given back to it on a refusal. */
    fun sendAnimation(
        event: ChatEvent.SendAnimation,
        composer: ChatComposer,
    ) = sendAnimation(event.animation, composer.takeCaption(), event.captionAbove, composer::restoreCaption)

    /**
     * Sends GIF [animation], tapped in the composer's GIF tab, at once, with the composer's reply and [caption] (the
     * composer's text, null without one) below it, or above it with [captionAbove]. A failure gives the caption back
     * through [onFailed].
     */
    fun sendAnimation(
        animation: Animation,
        caption: FormattedText? = null,
        captionAbove: Boolean = false,
        onFailed: (FormattedText) -> Unit = {},
    ) {
        val replyTo = replies.takeReply()
        val options = SendOptions()
        scope.launch {
            val result = repository.sendAnimation(chatId, animation, options, replyTo, caption, captionAbove)
            if (result is Outcome.Failure) caption?.let(onFailed)
            report(result, options, replyTo)
        }
    }

    /**
     * Opens the poll form; for a bot's keyboard button, requiring a quiz ([requiredQuiz] true) or a regular poll
     * (false), else the user's choice.
     */
    fun openPoll(requiredQuiz: Boolean? = null) {
        poll.require(requiredQuiz)
        setPollOpen(true)
        loadPollLimits()
    }

    /** Reads what Telegram allows in a poll, for the open form (also after process death). */
    fun loadPollLimits() {
        scope.launch { poll.limits = pollLimits() }
    }

    /** Closes the poll form, emptying it and deleting its photo's copy. */
    fun dismissPoll() {
        setPollOpen(false)
        poll.photo?.let { repository.discard(listOf(it)) }
        poll.clear()
    }

    /**
     * Prepares the photo picked at [uri] for the poll, in place of the one it had (whose copy is deleted); anything
     * that is not a photo is a snackbar.
     */
    fun pickPollPhoto(uri: String) {
        poll.isPreparingPhoto = true
        scope.launch {
            val result = repository.prepare(uri, AttachmentKind.Media)
            poll.isPreparingPhoto = false
            when (val prepared = (result as? Outcome.Success)?.value) {
                is Attachment.Photo -> {
                    poll.photo?.let { repository.discard(listOf(it)) }
                    poll.photo = prepared
                }

                null -> {
                    onEffect(ChatEffect.ShowError((result as Outcome.Failure).error, source = "user:attach-send"))
                }

                else -> {
                    repository.discard(listOf(prepared))
                    onEffect(ChatEffect.PollPhotoOnly)
                }
            }
        }
    }

    /** Takes the poll's photo away, deleting its copy. */
    fun removePollPhoto() {
        poll.photo?.let { repository.discard(listOf(it)) }
        poll.photo = null
    }

    /**
     * Sends the poll as [options] say, anonymous in a channel ([inChannel]), if it is complete: the form closes at
     * once, and empties once the poll is sent; a refused poll opens again as it was.
     */
    fun sendPoll(
        options: SendOptions,
        inChannel: Boolean,
    ) {
        val newPoll = poll.poll(forceAnonymous = inChannel, now = now()) ?: return
        setPollOpen(false)
        val replyTo = replies.takeReply()
        scope.launch {
            val result = repository.sendPoll(chatId, newPoll, options, replyTo)
            if (result is Outcome.Success) poll.clear() else setPollOpen(true)
            report(result, options, replyTo)
        }
    }

    /** Opens the checklist form. */
    fun openChecklist() {
        setChecklistOpen(true)
    }

    /** Closes the checklist form, emptying it. */
    fun dismissChecklist() {
        setChecklistOpen(false)
        checklist.clear()
    }

    /**
     * Sends the checklist as [options] say, if it is complete: the form closes at once, and empties once the checklist
     * is sent; a refused checklist opens again as it was.
     */
    fun sendChecklist(options: SendOptions) {
        val newChecklist = checklist.checklist() ?: return
        setChecklistOpen(false)
        val replyTo = replies.takeReply()
        scope.launch {
            val result = repository.sendChecklist(chatId, newChecklist, options, replyTo)
            if (result is Outcome.Success) checklist.clear() else setChecklistOpen(true)
            report(result, options, replyTo)
        }
    }

    /** Stops sending the messages [messageIds], still being sent, which deletes them. */
    fun cancelUpload(messageIds: List<Long>) {
        if (messageIds.isEmpty()) return
        scope.launch {
            repository.cancelUpload(chatId, messageIds).onFailure {
                onEffect(ChatEffect.ShowError(it, source = "user:attach-send"))
            }
        }
    }

    /** The conversation is left: the copies of a preview never sent, and a camera file never used, are deleted. */
    fun release() =
        TeardownTrace.section("chat.attachments.release") {
            mutablePreview.value?.let { repository.discard(it.attachments) }
            savedState.get<String>(KEY_CAMERA_FILE)?.let(repository::discardCameraFile)
            poll.photo?.takeUnless { isPollOpen.value }?.let { repository.discard(listOf(it)) }
        }

    private fun pick(
        uris: List<String>,
        kind: AttachmentKind,
        grant: ContentGrant? = null,
    ) {
        if (uris.isEmpty()) return
        val keys = startItems(kind, uris.size)
        // A keyboard's files cannot be read again once its grant is released, so they go as they were prepared.
        if (kind == AttachmentKind.Media && grant == null) {
            sources += keys.zip(uris)
            mutablePreview.value?.let { setPreview(it.copy(offersOriginal = true)) }
        }
        track(
            scope.launch {
                try {
                    // One at a time: preparing photos decodes large bitmaps.
                    keys.zip(uris).forEach { (key, uri) -> finish(key, repository.prepare(uri, kind)) }
                } finally {
                    grant?.release()
                }
            },
        )
    }

    /**
     * Adds [count] items being prepared to the preview, opening it if needed, and returns their keys. A preview of
     * the other [kind] is replaced, its copies deleted.
     */
    private fun startItems(
        kind: AttachmentKind,
        count: Int,
    ): List<Long> {
        val current = mutablePreview.value?.takeIf { it.kind == kind && it.replacing == null }
        if (current == null) dismissPreview()
        val keys = List(count) { nextKey++ }
        val items = (current?.items ?: persistentListOf()).addingAll(keys.map { PreviewItem.Preparing(it) })
        val original = current?.original ?: (kind == AttachmentKind.Media && originalByDefault())
        setPreview(PreviewDraft(kind, items, current?.offersOriginal == true, original))
        return keys
    }

    /**
     * Item [key] is prepared: ready with its attachment, or dropped with a snackbar. A removed item, or a closed
     * preview, deletes the copy instead.
     */
    private fun finish(
        key: Long,
        result: Outcome<Attachment>,
    ) {
        val draft = mutablePreview.value
        val index = draft?.items?.indexOfFirst { it.key == key } ?: -1
        when {
            result is Outcome.Failure -> {
                onEffect(ChatEffect.ShowError(result.error, source = "user:attach-send"))
                if (draft != null && index >= 0) remove(key)
            }

            draft == null || index < 0 -> {
                repository.discard(listOf((result as Outcome.Success).value))
            }

            else -> {
                val ready = PreviewItem.Ready(key, (result as Outcome.Success).value)
                setPreview(draft.copy(items = draft.items.replacingAt(index, ready)))
            }
        }
    }

    private fun track(job: Job) {
        preparing += job
        job.invokeOnCompletion { preparing -= job }
    }

    /** Whether a photo or video of the preview came from the gallery, and so may go without compression. */
    private fun offersOriginal(): Boolean = sources.isNotEmpty()

    private fun close() {
        sources.clear()
        preparing.toList().forEach(Job::cancel)
        setPreview(null)
        caption.setContent(FormattedText.Empty)
    }

    /** What came of a send: a scheduled message confirmed, or the error with the reply given back. */
    private fun report(
        result: Outcome<Unit>,
        options: SendOptions,
        replyTo: ReplyTarget?,
    ) {
        when (result) {
            is Outcome.Success -> {
                options.scheduledAt?.let { onEffect(ChatEffect.MessageScheduled(it)) }
            }

            is Outcome.Failure -> {
                replyTo?.let(replies::restoreReply)
                onEffect(ChatEffect.ShowError(result.error, source = "user:attach-send"))
            }
        }
    }

    private fun setPreview(draft: PreviewDraft?) {
        mutablePreview.value = draft
        savedState.savePreview(draft?.kind, draft?.attachments.orEmpty())
        savedState[KEY_REPLACING] = draft?.replacing
    }

    private fun setPollOpen(open: Boolean) {
        mutablePollOpen.value = open
        savedState.savePoll(open, poll.draft)
    }

    private fun setChecklistOpen(open: Boolean) {
        mutableChecklistOpen.value = open
        savedState.saveChecklist(open, checklist.draft)
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L

        /** The caption's text and formatting ([savedEntities]), for process death. */
        const val KEY_CAPTION = "chat.attachCaption"
        const val KEY_CAPTION_ENTITIES = "chat.attachCaptionEntities"

        /** The message whose media the preview replaces, for process death. */
        const val KEY_REPLACING = "chat.attachReplacing"
    }
}

/**
 * The picked items of the preview, of one [kind], in their order; with [replacing], the one item that replaces the
 * media of that message, being edited.
 */
internal data class PreviewDraft(
    val kind: AttachmentKind,
    val items: PersistentList<PreviewItem>,
    val offersOriginal: Boolean = false,
    val original: Boolean = false,
    val replacing: Long? = null,
) {
    val isReady: Boolean get() = items.isNotEmpty() && items.none { it is PreviewItem.Preparing }

    val attachments: List<Attachment> get() = items.mapNotNull { (it as? PreviewItem.Ready)?.attachment }
}

/** What [ChatAttachments.takeReplacement] hands over: the [attachment] that replaces message [messageId]'s media. */
internal class Replacement(
    val messageId: Long,
    val attachment: Attachment,
)

/**
 * How a message sent from elsewhere than the composer's text field (an attachment, a contact, a poll) takes the
 * composer's reply along, as a text message does: `ChatComposer`.
 */
internal interface ReplyHandoff {
    /** What the composer replies to, which ends the reply; null if it replies to nothing. */
    fun takeReply(): ReplyTarget?

    /** Replies as [target] again after the message that took it was refused, unless the composer moved on. */
    fun restoreReply(target: ReplyTarget)
}
