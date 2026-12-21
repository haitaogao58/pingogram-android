package dev.kyralabs.pingogram.feature.chat.ui.composer

import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialFilledIconButton as FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.chatGlass
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotMenuButton
import dev.kyralabs.pingogram.core.ui.R as UiR

// The buttons of the composer: sending, with its menu of other ways to send, saving an edit, and those in the pill.

/**
 * The send button, the composer's 56 dp round button (`IconButtonDefaults.mediumContainerSize`, `primary`,
 * `docs/DESIGN_SYSTEM.md` §6 Composer): a tap sends, a long press (with its haptic) opens the menu of other
 * ways to send below it (without sound, or with sound while messages go silently by default, [onSendSound]; at a
 * time, where [canSchedule]; as a post suggested to a channel, where [onSuggestPost] is given), which screen readers
 * reach as the button's custom actions. Its shape morphs while pressed.
 * Not [enabled], it is disabled, e.g. while picked files are being prepared.
 */
@Composable
internal fun SendButton(
    canSchedule: Boolean,
    onSend: () -> Unit,
    onSendSound: (silent: Boolean) -> Unit,
    onSchedule: () -> Unit,
    enabled: Boolean = true,
    onSuggestPost: (() -> Unit)? = null,
) {
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val actions = sendActions(canSchedule, onSendSound, onSchedule, onSuggestPost)
    // The same lambda across recompositions, so the long-press gesture is not restarted.
    val openMenu =
        remember(haptics) {
            {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menuOpen = true
            }
        }
    Box {
        FilledIconButton(
            onClick = onSend,
            modifier =
                Modifier
                    .size(IconButtonDefaults.mediumContainerSize())
                    // Liquid glass (stage 2): a primaryContainer glass rounded square; Material's
                    // container is transparent (composerActionColors) so nothing covers it.
                    .chatGlass(
                        shape = RoundedCornerShape(18.dp),
                        tint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA),
                    ).testTag(SEND_BUTTON_TEST_TAG)
                    .longPress(enabled, openMenu)
                    .semantics { customActions = actions },
            enabled = enabled,
            shapes = sendShapes(),
            colors = composerActionColors(),
        ) {
            Icon(
                painter = painterResource(UiR.drawable.ic_send_filled),
                contentDescription = stringResource(R.string.composer_send),
                modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
            )
        }
        SendOptionsMenu(
            expanded = menuOpen,
            canSchedule = canSchedule,
            onDismiss = { menuOpen = false },
            onSendSound = onSendSound,
            onSchedule = onSchedule,
            onSuggestPost = onSuggestPost,
        )
    }
}

/** The send menu's ways to send, as the send button's custom actions for screen readers. */
@Composable
private fun sendActions(
    canSchedule: Boolean,
    onSendSound: (silent: Boolean) -> Unit,
    onSchedule: () -> Unit,
    onSuggestPost: (() -> Unit)?,
): List<CustomAccessibilityAction> {
    val sound = soundChoice()

    fun action(
        label: String,
        onClick: () -> Unit,
    ) = CustomAccessibilityAction(label) {
        onClick()
        true
    }
    return listOfNotNull(
        action(stringResource(sound.label)) { onSendSound(sound.silent) },
        if (canSchedule) action(stringResource(R.string.composer_schedule), onSchedule) else null,
        onSuggestPost?.let { action(stringResource(R.string.composer_suggest_post), it) },
    )
}

/** The shapes of the composer's round button: a circle at rest, morphing to the medium pressed shape. */
@Composable
internal fun composerActionShapes(): IconButtonShapes =
    IconButtonDefaults.shapes(
        shape = IconButtonDefaults.mediumRoundShape,
        pressedShape = IconButtonDefaults.mediumPressedShape,
    )

/**
 * The send button's shapes: a rounded square (`IconButtonDefaults.mediumSquareShape`) beside the round microphone
 * (`docs/DESIGN_SYSTEM.md` §13.5).
 */
@Composable
private fun sendShapes(): IconButtonShapes =
    IconButtonDefaults.shapes(
        shape = IconButtonDefaults.mediumSquareShape,
        pressedShape = IconButtonDefaults.mediumPressedShape,
    )

/**
 * Calls [onLongPress] when a press lasts the platform's long-press time while [enabled]; that press's later changes
 * are then taken in the initial pass, before the button's click sees them, so it does not also click.
 */
private fun Modifier.longPress(
    enabled: Boolean,
    onLongPress: () -> Unit,
): Modifier {
    if (!enabled) return this
    return pointerInput(onLongPress) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val released =
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    do {
                        val change =
                            awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    } while (change != null && change.pressed)
                }
            if (released != null) return@awaitEachGesture
            onLongPress()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

/**
 * The button that saves an edit, in the send button's place and as large: a round filled icon button with a check, in
 * the Expressive shapes that morph as it is pressed.
 */
@Composable
internal fun SaveEditButton(onSave: () -> Unit) {
    FilledIconButton(
        onClick = onSave,
        modifier =
            Modifier
                .size(IconButtonDefaults.mediumContainerSize())
                .chatGlass(
                    shape = CircleShape,
                    tint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = GlassCanonical.SELECTED_TINT_ALPHA),
                ),
        shapes = composerActionShapes(),
        colors = composerActionColors(),
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_check),
            contentDescription = stringResource(R.string.composer_edit_save),
            modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
        )
    }
}

/**
 * The other ways to send, under the send button (and an inline bot's result): without sound, or with sound while
 * messages go silently by default ([soundChoice], [onSendSound]), at a time where [canSchedule], and as a post
 * suggested to a channel where [onSuggestPost] is given.
 */
@Composable
internal fun SendOptionsMenu(
    expanded: Boolean,
    canSchedule: Boolean,
    onDismiss: () -> Unit,
    onSendSound: (silent: Boolean) -> Unit,
    onSchedule: () -> Unit,
    onSuggestPost: (() -> Unit)? = null,
) {
    val sound = soundChoice()
    // A popup window cannot sample the backdrop: translucent tint + highlight fallback glass.
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier =
            Modifier.chatGlass(
                shape = RoundedCornerShape(16.dp),
                tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                sampleBackdrop = false,
            ),
        containerColor = Color.Transparent,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(sound.label)) },
            onClick = {
                onDismiss()
                onSendSound(sound.silent)
            },
            leadingIcon = { Icon(painterResource(sound.icon), null) },
        )
        if (canSchedule) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.composer_schedule)) },
                onClick = {
                    onDismiss()
                    onSchedule()
                },
                leadingIcon = { Icon(painterResource(UiR.drawable.ic_schedule), null) },
            )
        }
        if (onSuggestPost != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.composer_suggest_post)) },
                onClick = {
                    onDismiss()
                    onSuggestPost()
                },
                leadingIcon = { Icon(painterResource(UiR.drawable.ic_campaign), null) },
            )
        }
    }
}

/** The send button, for `benchmark/`'s journeys. */
internal const val SEND_BUTTON_TEST_TAG = "composer_send"

/**
 * The composer's round button (send, save an edit, and the microphone or camera at rest): `primaryContainer` with
 * `onPrimaryContainer`, a deep container with a light icon in dark theme (owner decision 2026-11-22).
 */
@Composable
internal fun composerActionColors(): IconButtonColors =
    IconButtonDefaults.filledIconButtonColors(
        // Transparent: the glass surface behind the button is its container (stage 2).
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        disabledContainerColor = Color.Transparent,
    )
