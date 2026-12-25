package dev.kyralabs.pingogram.feature.chat.ui


import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.domain.model.FoundEvent
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.component.PingogramBottomSheet
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialListItem as ListItem
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialToggleButton as ToggleButton
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch

/**
 * The actions of a long-pressed message (`REQUIREMENTS.md` FR-C6, FR-C7; `docs/DESIGN_SYSTEM.md` §6 "Message actions",
 * "Reactions picker"): a [PingogramBottomSheet] with the quick reactions on top as a row of [ToggleButton]s, which
 * scrolls sideways when they do not fit, with a button at its end that opens the reactions picker where it shows more;
 * then the actions as list items, reporting and deleting in `error`.
 *
 * - **Reactions picker** ([ReactionPickerContent]), while [MessageActionsSheet.showsPicker]: it takes the place of the
 *   quick reactions and the actions, the sheet's content crossfading on the motion scheme's default effects springs
 *   while the sheet grows or shrinks to it on its default spatial spring. Its back button returns to the actions.
 * - Choosing a reaction or an action hides the sheet on its spring, then sends its event; a chosen reaction's button
 *   morphs from round to square (unchosen: back) with a toggle haptic meanwhile, on the motion scheme's spring.
 * - It scrolls where the window is too short for it.
 * - Dragging it down, tapping the scrim and the back gesture dismiss it ([ChatEvent.DismissMessageActions]); the back
 *   gesture is Material's predictive back, which shrinks the sheet as it goes, also from the picker.
 * - It is how screen readers that explore by touch, and windows too short for the floating menu, get the actions
 *   ([MessageLiftState]). Over the floating menu ([MessageActionsMenu]) it holds the reactions picker alone: [onClose]
 *   then closes the menu with the chosen reaction, and leaving the picker (its back button, dragging it down, the back
 *   gesture) returns to the menu ([ChatEvent.CollapseReactions]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageActionsBottomSheet(
    sheet: MessageActionsSheet,
    onEvent: (ChatEvent) -> Unit,
    onClose: ((ChatEvent) -> Unit)? = null,
) {
    val sheetState =
        rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    val currentOnEvent by rememberUpdatedState(onEvent)
    val currentOnClose by rememberUpdatedState(onClose)
    val hideThen: ((ChatEvent) -> Unit) -> (ChatEvent) -> Unit =
        remember(sheetState, scope) {
            { then -> { event -> scope.launch { sheetState.hide() }.invokeOnCompletion { then(event) } } }
        }
    // Over the floating menu, a reaction closes the menu too, and leaving the picker returns to the menu.
    val choose: (ChatEvent) -> Unit =
        remember(hideThen) { hideThen { event -> (currentOnClose ?: currentOnEvent)(event) } }
    val collapse: () -> Unit =
        remember(hideThen) { { hideThen { event -> currentOnEvent(event) }(ChatEvent.CollapseReactions) } }
    val motion = MaterialTheme.motionScheme
    PingogramBottomSheet(
        onDismissRequest = {
            currentOnEvent(if (currentOnClose != null) ChatEvent.CollapseReactions else ChatEvent.DismissMessageActions)
        },
        sheetState = sheetState,
    ) {
        // Stage 6.0: no inset panel; the sheet body is the one snapshot
        // glass surface (see ForwardBottomSheet).
        AnimatedContent(
            targetState = sheet.showsPicker && sheet.picker != null,
            transitionSpec = {
                (fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()))
                    .using(SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() })
            },
            label = "reactionPicker",
        ) { showsPicker ->
            val picker = sheet.picker
            if (showsPicker && picker != null) {
                ReactionPickerContent(
                    sheet = sheet,
                    picker = picker,
                    choose = choose,
                    onBack = if (onClose != null) collapse else ({ currentOnEvent(ChatEvent.CollapseReactions) }),
                )
            } else {
                ActionsContent(sheet, choose, onExpand = { currentOnEvent(ChatEvent.ExpandReactions) })
            }
        }
    }
}

/** The quick reactions, where there are any or the picker has more, and the actions; scrolls where it is too tall. */
@Composable
private fun ActionsContent(
    sheet: MessageActionsSheet,
    choose: (ChatEvent) -> Unit,
    onExpand: () -> Unit,
) {
    // Scrolls where the window is too short for it: landscape, large font scales.
    Column(
        modifier =
            Modifier
                .verticalScroll(rememberScrollState())
                .testTag(MESSAGE_ACTIONS_TAG)
                .padding(bottom = MaterialTheme.spacing.large),
    ) {
        if (sheet.reactions.isNotEmpty() || sheet.picker != null) QuickReactions(sheet, choose, onExpand)
        sheet.actions.forEach { action ->
            ActionItem(action, action.label, onClick = { choose(action.eventFor(sheet)) })
        }
    }
}

/**
 * The quick reactions ([ReactionToggleButton]s), scrolling sideways when they do not fit, and at the end, where the
 * sheet has a picker, a medium icon button in the reactions' container color that opens it, always in view.
 */
@Composable
private fun QuickReactions(
    sheet: MessageActionsSheet,
    choose: (ChatEvent) -> Unit,
    onExpand: () -> Unit,
) {
    val style = rememberReactionButtonStyle()
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = spacing.large, top = spacing.small, bottom = spacing.small),
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(start = spacing.large),
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            sheet.reactions.forEach { reaction ->
                ReactionToggleButton(
                    reaction = reaction,
                    picture = sheet.pictureOf(reaction.label),
                    style = style,
                    onToggle = { choose(ChatEvent.ToggleReaction(sheet.reactionsMessageId, reaction.label)) },
                    sampling = GlassSampling.Fallback,
                )
            }
        }
        if (sheet.picker != null) MoreReactionsButton(onExpand, sampling = GlassSampling.Fallback)
    }
}

/** The button that opens the reactions picker: a medium filled icon button whose shape morphs while pressed. */
@Composable
internal fun MoreReactionsButton(
    onClick: () -> Unit,
    // GlassSampling.Fallback in the bottom sheet (a separate window): fallback glass there.
    sampling: GlassSampling = GlassSampling.Half,
) {
    val scheme = MaterialTheme.colorScheme
    ChatGlassIconButton(
        onClick = onClick,
        size = IconButtonDefaults.mediumContainerSize().width,
        tint = GlassTint.SurfaceHighest,
        contentColor = scheme.onSurfaceVariant,
        sampling = sampling,
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_add),
            contentDescription = stringResource(R.string.message_reactions_more),
            modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
        )
    }
}

/** One action: its icon and label in a clickable list item on the sheet's color; reporting and deleting in `error`. */
@Composable
private fun ActionItem(
    action: MessageAction,
    @StringRes labelRes: Int,
    onClick: () -> Unit,
) {
    val label = stringResource(labelRes)
    val destructive = action.isDestructive
    val scheme = MaterialTheme.colorScheme
    ListItem(
        onClick = onClick,
        // Liquid glass (stage 2): each action is a fallback-glass card in the sheet (a separate
        // window cannot sample the backdrop).
        modifier =
            Modifier
                .padding(horizontal = MaterialTheme.spacing.small, vertical = 2.dp),
        glassTint = GlassTint.Card,
        glassSampling = GlassSampling.Fallback,
        leadingContent = { Icon(painterResource(action.icon), contentDescription = null) },
        colors =
            ListItemDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = if (destructive) scheme.error else scheme.onSurface,
                leadingContentColor = if (destructive) scheme.error else scheme.onSurfaceVariant,
            ),
    ) {
        Text(label)
    }
}

/** Reporting and deleting, which menus show in `error`. */
internal val MessageAction.isDestructive: Boolean
    get() = this == MessageAction.Delete || this == MessageAction.Report

internal val MessageAction.label: Int
    @StringRes get() =
        when (this) {
            MessageAction.SeenBy -> R.string.message_action_seen_by
            MessageAction.Reactions -> R.string.message_action_reactions
            MessageAction.Resend -> R.string.message_action_resend
            MessageAction.Reply -> R.string.message_action_reply
            MessageAction.ReplyElsewhere -> R.string.message_action_reply_elsewhere
            MessageAction.RemindMe -> R.string.message_action_remind
            MessageAction.Copy -> R.string.message_action_copy
            MessageAction.Listen -> R.string.message_action_listen
            MessageAction.CopyLink -> R.string.message_action_copy_link
            MessageAction.CopyThreadLink -> R.string.message_action_copy_thread_link
            MessageAction.Translate -> R.string.message_action_translate
            MessageAction.ShowOriginal -> R.string.message_action_show_original
            MessageAction.AddToCalendar -> R.string.message_action_add_to_calendar
            MessageAction.OpenInMaps -> R.string.message_action_open_in_maps
            MessageAction.Summarize -> R.string.message_action_summarize
            MessageAction.ShowFullText -> R.string.message_action_show_full_text
            MessageAction.Forward -> R.string.message_action_forward
            MessageAction.ShowFileName -> R.string.message_action_show_file_name
            MessageAction.EditLocalIdentity -> R.string.message_action_edit_local_identity
            MessageAction.EditLocalMessageText -> R.string.message_action_edit_local_message_text
            MessageAction.Bookmark -> R.string.message_action_bookmark
            MessageAction.Edit -> R.string.message_action_edit
            MessageAction.Pin -> R.string.message_action_pin
            MessageAction.PinForSelf -> R.string.message_action_pin_for_self
            MessageAction.Unpin -> R.string.message_action_unpin
            MessageAction.RetractVote -> R.string.message_action_retract_vote
            MessageAction.StopPoll -> R.string.message_action_stop_poll
            MessageAction.PollStatistics -> R.string.message_action_poll_statistics
            MessageAction.StickerSet -> R.string.message_action_sticker_set
            MessageAction.SaveToDownloads -> R.string.message_action_save_to_downloads
            MessageAction.SaveToGallery -> R.string.message_action_save_to_gallery
            MessageAction.Select -> R.string.message_action_select
            MessageAction.Report -> R.string.message_action_report
            MessageAction.Delete -> R.string.message_action_delete
        }

internal val MessageAction.icon: Int
    @DrawableRes get() =
        when (this) {
            MessageAction.SeenBy -> UiR.drawable.ic_done_all
            MessageAction.Reactions -> UiR.drawable.ic_favorite
            MessageAction.Resend -> UiR.drawable.ic_refresh
            MessageAction.Reply -> UiR.drawable.ic_reply
            MessageAction.ReplyElsewhere -> R.drawable.ic_chat_paste_go
            MessageAction.RemindMe -> UiR.drawable.ic_alarm
            MessageAction.Copy -> UiR.drawable.ic_content_copy
            MessageAction.Listen -> UiR.drawable.ic_graphic_eq
            MessageAction.CopyLink, MessageAction.CopyThreadLink -> UiR.drawable.ic_link
            MessageAction.Translate, MessageAction.ShowOriginal -> R.drawable.ic_translate
            MessageAction.AddToCalendar -> UiR.drawable.ic_edit_calendar
            MessageAction.OpenInMaps -> UiR.drawable.ic_location_on
            MessageAction.Summarize, MessageAction.ShowFullText -> UiR.drawable.ic_summarize
            MessageAction.Forward -> UiR.drawable.ic_forward
            MessageAction.ShowFileName -> UiR.drawable.ic_description
            MessageAction.EditLocalIdentity -> UiR.drawable.ic_edit
            MessageAction.EditLocalMessageText -> UiR.drawable.ic_edit
            MessageAction.Bookmark -> R.drawable.ic_bookmark
            MessageAction.Edit -> UiR.drawable.ic_edit
            MessageAction.Pin, MessageAction.PinForSelf -> UiR.drawable.ic_push_pin
            MessageAction.Unpin -> UiR.drawable.ic_keep_off
            MessageAction.RetractVote -> UiR.drawable.ic_undo
            MessageAction.StopPoll -> R.drawable.ic_block
            MessageAction.PollStatistics -> UiR.drawable.ic_bar_chart
            MessageAction.StickerSet -> UiR.drawable.ic_mood
            MessageAction.SaveToDownloads -> UiR.drawable.ic_download
            MessageAction.SaveToGallery -> UiR.drawable.ic_photo_library_filled
            MessageAction.Select -> UiR.drawable.ic_check_circle
            MessageAction.Report -> UiR.drawable.ic_error
            MessageAction.Delete -> UiR.drawable.ic_delete
        }

/** A date found without a moment it reads as, which the calendar opens without a start. */
private val UNKNOWN_TIME = FoundEvent(startMillis = null, isAllDay = false)

/** The event of choosing [this] in [sheet], for its message or the link pressed. */
internal fun MessageAction.eventFor(sheet: MessageActionsSheet): ChatEvent =
    when (this) {
        MessageAction.SeenBy -> ChatEvent.ShowInteractions(sheet.messageId, reactions = false)
        MessageAction.Reactions -> ChatEvent.ShowInteractions(sheet.messageId, reactions = true)
        MessageAction.Resend -> ChatEvent.Resend(sheet.messageId)
        MessageAction.Reply -> ChatEvent.Reply(sheet.messageId)
        MessageAction.ReplyElsewhere -> ReplyEvent.ReplyElsewhere(sheet.messageId)
        MessageAction.RemindMe -> ReminderEvent.Open(sheet.messageId)
        MessageAction.Copy -> ChatEvent.Copy(sheet.messageId)
        MessageAction.Listen -> ListenEvent.Message(sheet.messageId)
        MessageAction.CopyLink, MessageAction.CopyThreadLink -> ReplyEvent.CopyLink(sheet.messageId)
        MessageAction.Translate -> TranslationEvent.Translate(sheet.messageId)
        MessageAction.ShowOriginal -> TranslationEvent.ShowOriginal(sheet.messageId)
        MessageAction.AddToCalendar -> ReplyEvent.AddToCalendar(sheet.messageId, sheet.findings.event ?: UNKNOWN_TIME)
        MessageAction.OpenInMaps -> ReplyEvent.OpenInMaps(sheet.findings.address.orEmpty())
        MessageAction.Summarize -> SummaryEvent.Summarize(sheet.messageId)
        MessageAction.ShowFullText -> SummaryEvent.ShowFullText(sheet.messageId)
        MessageAction.Forward -> ChatEvent.Forward(sheet.messageId)
        MessageAction.ShowFileName -> ChatEvent.ShowFileName(sheet.messageId)
        MessageAction.EditLocalIdentity -> ChatEvent.EditLocalIdentity(sheet.messageId)
        MessageAction.EditLocalMessageText -> ChatEvent.EditLocalMessageText(sheet.messageId)
        MessageAction.Bookmark -> BookmarkEvent.Open(sheet.messageId)
        MessageAction.Edit -> ChatEvent.Edit(sheet.messageId)
        MessageAction.Pin -> ChatEvent.Pin(sheet.messageId)
        MessageAction.PinForSelf -> ChatEvent.Pin(sheet.messageId, onlyForSelf = true)
        MessageAction.Unpin -> ChatEvent.Unpin(sheet.messageId)
        MessageAction.RetractVote -> PollEvent.RetractVote(sheet.messageId)
        MessageAction.StopPoll -> PollEvent.StopPoll(sheet.messageId)
        MessageAction.PollStatistics -> PollEvent.OpenStatistics(sheet.messageId)
        MessageAction.StickerSet -> ChatEvent.ShowStickerSet(sheet.messageId)
        MessageAction.SaveToDownloads -> SelectionEvent.SaveToDownloads(sheet.messageId)
        MessageAction.SaveToGallery -> SelectionEvent.Act(this)
        MessageAction.Select -> SelectionEvent.Select(sheet.messageId)
        MessageAction.Report -> SelectionEvent.Report(sheet.messageId)
        MessageAction.Delete -> ChatEvent.Delete(sheet.messageId)
    }

@PingogramPreviews
@Composable
private fun MessageActionsOwnPreview() {
    PingogramPreview {
        MessageActionsBottomSheet(ChatPreviewData.ownMessageActions, onEvent = {})
    }
}

@PingogramPreviews
@Composable
private fun MessageActionsIncomingPreview() {
    PingogramPreview {
        MessageActionsBottomSheet(ChatPreviewData.incomingMessageActions, onEvent = {})
    }
}

@PingogramPreviews
@Composable
private fun MessageActionsFoundTextPreview() {
    val sheet = ChatPreviewData.incomingMessageActions
    val found = listOf(MessageAction.AddToCalendar, MessageAction.OpenInMaps)
    PingogramPreview {
        MessageActionsBottomSheet(
            sheet.copy(actions = (sheet.actions.take(2) + found + sheet.actions.drop(2)).toImmutableList()),
            onEvent = {},
        )
    }
}
