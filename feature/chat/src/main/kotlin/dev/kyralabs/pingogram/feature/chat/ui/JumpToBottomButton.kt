package dev.kyralabs.pingogram.feature.chat.ui

import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.domain.model.SendOptions
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.numericContent
import dev.kyralabs.pingogram.core.ui.text.spokenList
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.preview.ChatPreviewData
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The jump to the newest message (`docs/DESIGN_SYSTEM.md` §13.5 "Jump buttons"): a 56 dp filled tonal button in
 * `secondaryContainer`, raised as an elevated button, round with no unread messages; with some, a pill with the arrow
 * and the count in a `primary` capsule ([UnreadCapsule]), its width following the count on the default spatial spring
 * in the layout phase. Its shape morphs while pressed. Screen readers hear the count with the label. It grows in and
 * out from its own centre on the fast spatial spring.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun JumpToBottomButton(
    visible: Boolean,
    unreadCount: Int,
    motionScheme: MotionScheme,
    onClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(motionScheme.fastSpatialSpec()) + fadeIn(motionScheme.fastEffectsSpec()),
        exit = scaleOut(motionScheme.fastSpatialSpec()) + fadeOut(motionScheme.fastEffectsSpec()),
    ) {
        val unread =
            if (unreadCount > 0) pluralStringResource(R.plurals.chat_unread_count, unreadCount, unreadCount) else null
        val label = stringResource(R.string.chat_jump_to_bottom)
        val resources = LocalResources.current
        val height = ButtonDefaults.MediumContainerHeight
        val spacing = MaterialTheme.spacing
        Button(
            onClick = onClick,
            shapes = ButtonDefaults.shapesFor(height),
            // Liquid glass (stage 2): the jump pill refracts the messages it floats over;
            // Material's container is transparent over the glass.
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            elevation = ButtonDefaults.elevatedButtonElevation(),
            modifier =
                Modifier
                    .sizeIn(minWidth = height, minHeight = height)
                    .chatGlass(
                        shape = RoundedCornerShape(50),
                        tint = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA),
                    )
                    .animateContentSize(motionScheme.defaultSpatialSpec())
                    .semantics { contentDescription = spokenList(resources, listOf(label, unread)) },
            // Round around the arrow alone; with the count, its capsule close to the pill's end.
            contentPadding =
                PaddingValues(start = spacing.large, end = if (unreadCount > 0) spacing.small else spacing.large),
        ) {
            Icon(painter = painterResource(UiR.drawable.ic_keyboard_arrow_down), contentDescription = null)
            if (unreadCount > 0) UnreadCapsule(unreadCount, Modifier.padding(start = spacing.small))
        }
    }
}

/** The unread count in a `primary` capsule, in `labelLarge` as numbers, capped at "99+" so the pill stays short. */
@Composable
private fun UnreadCapsule(
    count: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = unreadCountText(count),
        modifier =
            modifier
                .clearAndSetSemantics {}
                .background(colors.primary, CircleShape)
                .padding(horizontal = MaterialTheme.spacing.small, vertical = MaterialTheme.spacing.extraSmall),
        color = colors.onPrimary,
        maxLines = 1,
        style = MaterialTheme.typography.labelLarge.numericContent,
    )
}

/**
 * Shows the chat's newest message: scrolls [listState] to it ([rememberScrollToNewest]) when the items of [content]
 * reach it ([ChatContent.Content.reachedEnd]), else asks for the newest messages ([ChatEvent.ShowNewest]), which come
 * with their anchor.
 */
@Composable
internal fun rememberJumpToNewest(
    listState: LazyListState,
    content: ChatContent,
    onEvent: (ChatEvent) -> Unit,
): () -> Unit {
    val scrollToNewest = rememberScrollToNewest(listState)
    val currentReachedEnd by rememberUpdatedState((content as? ChatContent.Content)?.reachedEnd != false)
    val currentOnEvent by rememberUpdatedState(onEvent)
    return remember(scrollToNewest) {
        { if (currentReachedEnd) scrollToNewest() else currentOnEvent(ChatEvent.ShowNewest) }
    }
}

/**
 * Scrolls [listState] to the newest message ([scrollToNewest]) on the motion scheme's default spatial spring, in a
 * scope of this composition.
 */
@Composable
internal fun rememberScrollToNewest(listState: LazyListState): () -> Unit {
    val scope = rememberCoroutineScope()
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    return remember<() -> Unit>(listState, scope, spec) { { scope.launch { listState.scrollToNewest(spec) } } }
}

/** Scrolls to the newest message: snaps close to it when far, then glides the rest on [spec]. */
internal suspend fun LazyListState.scrollToNewest(spec: AnimationSpec<Float>) {
    if (firstVisibleItemIndex > JUMP_GLIDE_ENTRIES) scrollToItem(JUMP_GLIDE_ENTRIES)
    val visible = layoutInfo.visibleItemsInfo
    val averageSize = if (visible.isEmpty()) 0 else visible.sumOf { it.size } / visible.size
    // Backwards: towards the start of the reverse layout, the newest message.
    animateScrollBy(-(firstVisibleItemIndex * averageSize + firstVisibleItemScrollOffset).toFloat(), spec)
    scrollToItem(0)
}

/** The count in the jump button's capsule, capped at "99+". */
@Composable
private fun unreadCountText(count: Int): String =
    if (count > MAX_UNREAD_SHOWN) {
        stringResource(R.string.chat_unread_badge_overflow, MAX_UNREAD_SHOWN)
    } else {
        stringResource(R.string.chat_unread_badge, count)
    }

/** How many entries from the newest message the jump button glides; it snaps there first when farther. */
private const val JUMP_GLIDE_ENTRIES = 15

private const val MAX_UNREAD_SHOWN = 99

/**
 * What sending does to the list of [content]: a message sent now goes to the bottom of the list, which [scrollToNewest]
 * brings into view. Scheduled ones do not. The same function as [content] changes, so the composer it goes to is not
 * composed again when the messages come.
 */
@Composable
internal fun rememberScrollingToSent(
    content: ChatContent,
    scrollToNewest: () -> Unit,
): (SendOptions) -> Unit {
    val hasMessages by rememberUpdatedState(content is ChatContent.Content)
    return remember(scrollToNewest) {
        { options -> if (options.scheduledAt == null && hasMessages) scrollToNewest() }
    }
}

/**
 * The jump-to-bottom button, while the list is away from the newest message ([showJump]) or the history does not reach
 * it yet, with [state]'s unread count; [onClick] goes there. "Jump to mention" above it, while [state] has unread
 * mentions, which sends [ChatEvent.JumpToMention]. The screen centres both on the conversation's pane.
 */
@Composable
internal fun JumpButtonSlot(
    content: ChatContent,
    showJump: Boolean,
    state: ChatUiState,
    onClick: () -> Unit,
    onEvent: (ChatEvent) -> Unit,
) {
    // "Jump to mention" above the jump button (`docs/DESIGN_SYSTEM.md` §13.5), so the jump button never moves as
    // mentions come and go; while "@" shows, the jump button's room stays, so "@" never moves as it comes and goes.
    val mentions = content is ChatContent.Content && state.unreadMentionCount > 0
    Column(
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        JumpToMentionButton(
            visible = mentions,
            count = state.unreadMentionCount,
            onClick = { onEvent(ChatEvent.JumpToMention) },
        )
        Box(
            modifier = if (mentions) Modifier.heightIn(min = ButtonDefaults.MediumContainerHeight) else Modifier,
            contentAlignment = Alignment.Center,
        ) {
            JumpToBottomButton(
                visible = content is ChatContent.Content && (showJump || !content.reachedEnd),
                unreadCount = state.unreadCount,
                motionScheme = MaterialTheme.motionScheme,
                onClick = onClick,
            )
        }
    }
}

/**
 * "Jump to mention" (§13.5): a round `FloatingActionButton` in `primary` / `onPrimary` with "@", while unread
 * messages mention the user; screen readers hear how many. It grows in and out as the jump button does.
 */
@Composable
private fun JumpToMentionButton(
    visible: Boolean,
    count: Int,
    onClick: () -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = scaleIn(motionScheme.fastSpatialSpec()) + fadeIn(motionScheme.fastEffectsSpec()),
        exit = scaleOut(motionScheme.fastSpatialSpec()) + fadeOut(motionScheme.fastEffectsSpec()),
    ) {
        val label = stringResource(R.string.chat_jump_to_mention)
        val mentions = pluralStringResource(R.plurals.chat_unread_mentions, count, count)
        val resources = LocalResources.current
        ChatGlassIconButton(
            onClick = onClick,
            modifier = Modifier.semantics { contentDescription = spokenList(resources, listOf(label, mentions)) },
            size = ButtonDefaults.MediumContainerHeight,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = GlassCanonical.PRIMARY_TINT_ALPHA),
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Text(
                text = stringResource(R.string.chat_mention_sign),
                modifier = Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        }
    }
}

/** The jump button with no unread messages, 3 and 1,234 ("99+"), and with "Jump to mention" above it. */
@PingogramPreviews
@Composable
private fun JumpButtonsPreview() {
    PingogramPreview {
        val spacing = MaterialTheme.spacing
        FlowRow(
            modifier = Modifier.padding(spacing.large),
            horizontalArrangement = Arrangement.spacedBy(spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.large),
            itemVerticalAlignment = Alignment.Bottom,
        ) {
            PREVIEW_UNREAD.forEach { JumpToBottomButton(true, it, MaterialTheme.motionScheme, onClick = {}) }
            val state = ChatPreviewData.privateChat.copy(unreadCount = PREVIEW_UNREAD[1], unreadMentionCount = 2)
            JumpButtonSlot(state.content, showJump = true, state = state, onClick = {}, onEvent = {})
        }
    }
}

private val PREVIEW_UNREAD = listOf(0, 3, 1_234)
