@file:Suppress("DEPRECATION") // miuix transitive Compose deprecations (stage 3)

package dev.kyralabs.pingogram.feature.chat.ui.attach

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.material3.ButtonDefaults
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialCheckbox as Checkbox
import androidx.compose.material3.Icon
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialIconButton as IconButton
import androidx.compose.material3.IconButtonDefaults
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialIconToggleButton as IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialOutlinedTextField as OutlinedTextField
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.zIndex
import dev.kyralabs.pingogram.core.domain.model.NewPoll
import dev.kyralabs.pingogram.core.ui.component.GrowingVisibility
import dev.kyralabs.pingogram.core.ui.component.animateItem
import dev.kyralabs.pingogram.core.ui.component.rememberItemMotion
import dev.kyralabs.pingogram.core.ui.gesture.SettlingOffset
import dev.kyralabs.pingogram.core.ui.text.numericContent
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import kotlinx.coroutines.CoroutineScope
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The answers (boards 5a, 5b): "Options" with "4 of 12" (Telegram's `poll_answer_count_max`), then a row per option
 * ([OptionRow]), "Add an option" while there is room, and in quiz mode the explanation. Options reorder by their drag
 * handles ([OptionDrag]): the dragged row follows the finger in its graphics layer above the others, which slide on
 * the motion scheme's default spatial spring, a `SegmentTick` at each place passed; screen readers move an option with
 * "Move up" and "Move down".
 */
internal fun LazyListScope.pollOptionItems(
    editor: PollEditor,
    listState: LazyListState,
) {
    item(key = OPTIONS) {
        FormItem {
            FormSectionHeader(
                title = stringResource(R.string.poll_options),
                note =
                    stringResource(
                        R.string.poll_choose_correct,
                    ).takeIf { editor.isQuiz && editor.correctOptions.isEmpty() },
                trailing = stringResource(R.string.poll_option_count, editor.options.size, editor.limits.maxOptions),
            )
        }
    }
    itemsIndexed(editor.options, key = { _, option -> option.key }) { index, option ->
        val drag = rememberOptionDrag(editor, listState)
        val motionScheme = MaterialTheme.motionScheme
        OptionRow(editor, option, index, drag, Modifier.optionPlacement(this, drag, option.key, motionScheme))
    }
    if (editor.canAddOption) {
        item(key = ADD) {
            TextButton(
                onClick = { editor.addOption() },
                modifier =
                    Modifier
                        .springPlacement(
                            this,
                            MaterialTheme.motionScheme,
                        ).padding(horizontal = MaterialTheme.spacing.small),
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_add),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Text(
                    text = stringResource(R.string.poll_add_option),
                    modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
    if (editor.isQuiz) {
        item(key = EXPLANATION) {
            FormItem {
                OutlinedTextField(
                    state = editor.explanation,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.spacing.large),
                    label = { Text(stringResource(R.string.poll_explanation_field)) },
                    supportingText = { Text(stringResource(R.string.poll_explanation_note)) },
                    inputTransformation = InputTransformation.maxLength(NewPoll.MAX_EXPLANATION_LENGTH),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = EXPLANATION_LINES),
                )
            }
        }
    }
}

/**
 * A row of the poll form that comes, goes and moves on the motion scheme's springs (`docs/DESIGN_SYSTEM.md` §5,
 * plan §3.3): as the form's choices add and take away rows (a quiz's explanation, the closing time, the countries),
 * the rows below them slide instead of jumping.
 */
@Composable
internal fun LazyItemScope.FormItem(content: @Composable () -> Unit) {
    Box(Modifier.animateItem(this, rememberItemMotion())) { content() }
}

/** The row being dragged follows the finger above the rest; the others slide into their places on springs. */
private fun Modifier.optionPlacement(
    scope: LazyItemScope,
    drag: OptionDrag,
    key: Long,
    motionScheme: MotionScheme,
): Modifier =
    if (drag.draggedKey == key) {
        zIndex(1f).graphicsLayer { translationY = drag.offset }
    } else {
        springPlacement(scope, motionScheme)
    }

/** Comes, goes and moves on the motion scheme's springs. */
private fun Modifier.springPlacement(
    scope: LazyItemScope,
    motionScheme: MotionScheme,
): Modifier =
    with(scope) {
        this@springPlacement.animateItem(
            fadeInSpec = motionScheme.defaultEffectsSpec(),
            placementSpec = motionScheme.defaultSpatialSpec(),
            fadeOutSpec = motionScheme.fastEffectsSpec(),
        )
    }

/**
 * Option [index]: its drag handle, in quiz mode a check box that marks it as a correct answer, its text field
 * ("Option 1"), with a note in `error` when it repeats an option above it, a link button that adds or takes away its
 * link (the field below it, "Link · goodreads.com" once typed) and its remove button while more than two are left.
 */
@Composable
private fun OptionRow(
    editor: PollEditor,
    option: PollOptionField,
    index: Int,
    drag: OptionDrag,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val number = index + 1
    val duplicate = editor.isDuplicate(option.key)
    Column(
        modifier = modifier.fillMaxWidth().padding(start = spacing.small, end = spacing.small),
        verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DragHandle(editor, option, index, drag)
            if (editor.isQuiz) {
                val correctLabel = stringResource(R.string.poll_correct_option, number)
                Checkbox(
                    checked = option.key in editor.correctOptions,
                    onCheckedChange = { editor.setCorrect(option.key, it) },
                    modifier = Modifier.semantics { contentDescription = correctLabel },
                )
            }
            OutlinedTextField(
                state = option.text,
                modifier = Modifier.weight(1f),
                label = { Text(stringResource(R.string.poll_option, number)) },
                isError = duplicate,
                supportingText = if (duplicate) ({ Text(stringResource(R.string.poll_option_repeated)) }) else null,
                inputTransformation = InputTransformation.maxLength(NewPoll.MAX_OPTION_LENGTH),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            IconToggleButton(
                checked = option.link != null,
                onCheckedChange = { option.toggleLink() },
                shapes = IconButtonDefaults.toggleableShapes(),
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_link),
                    contentDescription = stringResource(R.string.poll_option_link, number),
                )
            }
            if (editor.canRemoveOption) {
                IconButton(onClick = { editor.removeOption(option.key) }, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        painter = painterResource(UiR.drawable.ic_close),
                        contentDescription = stringResource(R.string.poll_remove_option, number),
                    )
                }
            }
        }
        OptionLinkField(option.link)
    }
}

/** The field of an option's [link], which grows in under the option and shrinks away, keeping its last state. */
@Composable
private fun OptionLinkField(link: TextFieldState?) {
    val spacing = MaterialTheme.spacing
    // The link's field grows in under the option and shrinks away, keeping its last state meanwhile.
    val shownLink = remember { mutableStateOf(link) }
    if (link != null) shownLink.value = link
    GrowingVisibility(visible = link != null) {
        shownLink.value?.let { field ->
            OutlinedTextField(
                state = field,
                modifier = Modifier.fillMaxWidth().padding(start = spacing.extraExtraLarge, end = spacing.small),
                label = { Text(stringResource(R.string.poll_option_link_field)) },
                textStyle = MaterialTheme.typography.bodyLarge.numericContent,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        }
    }
}

/** The handle that drags option [option] to another place, also offering "Move up" and "Move down". */
@Composable
private fun DragHandle(
    editor: PollEditor,
    option: PollOptionField,
    index: Int,
    drag: OptionDrag,
) {
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.poll_reorder_option, index + 1)
    val up = stringResource(R.string.poll_move_up)
    val down = stringResource(R.string.poll_move_down)
    val count = editor.options.size
    Icon(
        painter = painterResource(UiR.drawable.ic_drag_indicator),
        contentDescription = null,
        modifier =
            Modifier
                .padding(MaterialTheme.spacing.medium)
                .semantics {
                    contentDescription = label
                    customActions =
                        listOfNotNull(
                            CustomAccessibilityAction(up) { editor.moveOption(index, index - 1).let { true } }
                                .takeIf { index > 0 },
                            CustomAccessibilityAction(down) { editor.moveOption(index, index + 1).let { true } }
                                .takeIf { index < count - 1 },
                        )
                }.pointerInput(option.key) {
                    detectDragGestures(
                        onDragStart = { drag.start(option.key, haptics) },
                        onDragEnd = drag::stop,
                        onDragCancel = drag::stop,
                        onDrag = { change, amount ->
                            change.consume()
                            drag.by(amount.y)
                        },
                    )
                },
    )
}

@Composable
private fun rememberOptionDrag(
    editor: PollEditor,
    listState: LazyListState,
): OptionDrag {
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme
    return remember(editor, listState, scope, motionScheme) {
        OptionDrag(editor, listState, scope, motionScheme.defaultSpatialSpec())
    }
}

/**
 * The option being dragged ([draggedKey]) and how far it moved from its place ([offset], read in the graphics
 * layer). Passing the middle of a neighbouring option moves it there ([PollEditor.moveOption]), the offset taking
 * back what the new place moved, with a `SegmentTick`. Let go, it settles into its place on [settle] (the default
 * spatial spring) instead of jumping there, still above the rest until it is; a new drag takes it where it is.
 */
@Stable
private class OptionDrag(
    private val editor: PollEditor,
    private val listState: LazyListState,
    private val scope: CoroutineScope,
    private val settle: AnimationSpec<Float>,
) {
    var draggedKey by mutableStateOf<Long?>(null)
        private set

    private val settling = SettlingOffset()

    /** How far the option is from its place, also while it settles. */
    val offset: Float get() = settling.value

    private var haptics: HapticFeedback? = null

    fun start(
        key: Long,
        feedback: HapticFeedback,
    ) {
        // Another option still settling lands where it was going at once.
        if (draggedKey != key) settling.snapTo(0f)
        draggedKey = key
        settling.snapTo(settling.value)
        haptics = feedback
    }

    fun stop() {
        val key = draggedKey ?: return
        settling.settle(scope, 0f, settle) { if (draggedKey == key) draggedKey = null }
    }

    fun by(delta: Float) {
        val key = draggedKey ?: return
        settling.dragBy(delta)
        val items = listState.layoutInfo.visibleItemsInfo
        val current = items.firstOrNull { it.key == key }
        val keys = editor.options.map { it.key }
        val target =
            current?.let {
                val middle = (it.offset + offset + it.size / 2).toInt()
                items.firstOrNull { item ->
                    item.key != key && item.key in keys &&
                        middle in item.offset..(item.offset + item.size)
                }
            }
        if (current != null && target != null) {
            editor.moveOption(keys.indexOf(key), keys.indexOf(target.key))
            settling.dragBy((current.offset - target.offset).toFloat())
            haptics?.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
}

private const val OPTIONS = "options"
private const val ADD = "add"
private const val EXPLANATION = "explanation"

/** The lines the explanation grows to before it scrolls. */
private const val EXPLANATION_LINES = 3
