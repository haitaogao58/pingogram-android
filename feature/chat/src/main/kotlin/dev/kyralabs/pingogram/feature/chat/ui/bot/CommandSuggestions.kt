package dev.kyralabs.pingogram.feature.chat.ui.bot

import android.view.KeyEvent.FLAG_SOFT_KEYBOARD
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSegmentedListItem as SegmentedListItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import dev.kyralabs.pingogram.core.ui.component.GrowingVisibility
import dev.kyralabs.pingogram.core.ui.component.ItemMotion
import dev.kyralabs.pingogram.core.ui.component.animateItem
import dev.kyralabs.pingogram.core.ui.component.rememberItemMotion
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.BotInput
import dev.kyralabs.pingogram.feature.chat.ui.preview.BotPreviewData

/**
 * The commands suggested while one is typed (`docs/DESIGN_SYSTEM.md` §6 "Bot command suggestions"), above the composer
 * next to the field they complete: one group of segmented list items ([SegmentedListItem], `SegmentedGap` apart,
 * `large` outer corners) on `surfaceContainer`, the pill's color, inset `spacing.small` from the sides as the pill is,
 * at most `sizes.inputPanelHeight` (about four rows) or a third of the window tall, scrolling beyond. Each row shows
 * the command with the typed part highlighted ([CommandText]), what it does on one line, in a group its bot's avatar,
 * and the insert button: [bots]' suggestions, none while not [enabled] (recording). A tap sends the command
 * ([BotInput.onSendCommand]); the insert button puts it into the field ([BotInput.onInsertCommand]). The snippets
 * whose names the "/" word starts follow the commands in the same group ([SnippetSuggestionRow], `REQUIREMENTS.md`
 * FR-X2): a tap puts the snippet's text in place of the word ([BotInput.onInsertSnippet]), never sending it.
 *
 * It grows in from the bottom on the motion scheme's default spatial spring with an effects-spring fade, and shrinks
 * away as the command's arguments start; the last suggestions stay while it leaves. A hardware keyboard picks among
 * them with the arrow keys, sends a command with Enter and inserts with Tab (a snippet with either), Escape hides them
 * ([CommandSuggestionsState]); the row picked so shows selected (`secondaryContainer`, `large` all round). Screen
 * readers hear "3 commands" (", 1 snippet") as the pane's title as it shows, and each row as one item.
 */
@Composable
internal fun CommandSuggestionsArea(
    bots: BotInput,
    state: CommandSuggestionsState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val suggestions = bots.suggestions.takeIf { enabled }
    var shown by remember { mutableStateOf(suggestions) }
    val visible = state.isShown(suggestions)
    if (visible) shown = suggestions
    LaunchedEffect(suggestions?.query) { state.onQuery(suggestions?.query) }
    // Shrinks away as it grew in, on the default spatial spring (docs/DESIGN_SYSTEM.md §5.1, Q-01).
    GrowingVisibility(visible = visible, modifier = modifier, expandFrom = Alignment.Bottom) {
        shown?.let { CommandSuggestionList(it, state.highlighted, bots) }
    }
}

/**
 * The suggested commands, then the suggested snippets, the row at [highlighted] selected while a hardware keyboard
 * picks (-1: none); what a row does goes to [bots].
 */
@Composable
internal fun CommandSuggestionList(
    suggestions: CommandSuggestions,
    highlighted: Int,
    bots: BotInput,
) {
    val spacing = MaterialTheme.spacing
    val commands = suggestions.commands
    val snippets = suggestions.snippets
    val count = commands.size + snippets.size
    val listState = rememberLazyListState()
    LaunchedEffect(highlighted) { if (highlighted >= 0) listState.animateScrollToItem(highlighted) }
    val title = suggestionsTitle(commands.size, snippets.size)
    val colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    val motion = rememberItemMotion()
    LazyColumn(
        state = listState,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxSuggestionsHeight())
                .padding(start = spacing.small, top = spacing.small, end = spacing.small)
                .semantics { paneTitle = title }
                .testTag(SUGGESTIONS_TEST_TAG),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(commands, key = { _, item -> item.text }, contentType = { _, _ -> CONTENT_TYPE_COMMAND }) {
            index,
            item,
            ->
            val insert = { bots.onInsertCommand(item.text) }
            SegmentedListItem(
                selected = index == highlighted,
                onClick = { bots.onSendCommand(item.text) },
                shapes = ListItemDefaults.segmentedShapes(index, count),
                modifier = Modifier.animateItem(this, motion).commandSemantics(item, insert),
                colors = colors,
                leadingContent = item.bot?.let { bot -> { CommandBotAvatar(bot, colors.containerColor) } },
                trailingContent = { InsertCommandButton(insert) },
                supportingContent =
                    if (item.description.isNotBlank()) {
                        { CommandDescription(item, maxLines = 1) }
                    } else {
                        null
                    },
                content = { CommandText(item, matched = suggestions.query.length) },
            )
        }
        snippetItems(suggestions, highlighted, bots, SnippetRowLook(colors, motion))
    }
}

/** How the snippets' rows look in the pane: its rows' [colors] and item [motion]. */
private class SnippetRowLook(
    val colors: ListItemColors,
    val motion: ItemMotion,
)

/** The suggested snippets' rows, after the commands' in the same group. */
private fun LazyListScope.snippetItems(
    suggestions: CommandSuggestions,
    highlighted: Int,
    bots: BotInput,
    look: SnippetRowLook,
) {
    val offset = suggestions.commands.size
    val count = offset + suggestions.snippets.size
    itemsIndexed(
        suggestions.snippets,
        key = { _, snippet -> "snippet-${snippet.id}" },
        contentType = { _, _ -> CONTENT_TYPE_SNIPPET },
    ) { index, snippet ->
        SnippetSuggestionRow(
            snippet = snippet,
            matched = suggestions.query.length,
            selected = offset + index == highlighted,
            shapes = ListItemDefaults.segmentedShapes(offset + index, count),
            colors = look.colors,
            onInsert = { bots.onInsertSnippet(snippet.id) },
            modifier = Modifier.animateItem(this, look.motion),
        )
    }
}

/** The pane's title for screen readers: "3 commands", "2 snippets", or both. */
@Composable
private fun suggestionsTitle(
    commands: Int,
    snippets: Int,
): String =
    listOfNotNull(
        pluralStringResource(R.plurals.bot_command_suggestions, commands, commands).takeIf { commands > 0 },
        pluralStringResource(R.plurals.snippet_suggestions, snippets, snippets).takeIf { snippets > 0 },
    ).joinToString(", ")

/** The tallest the suggestions get: about four rows (the emoji panel's height), at most a third of the window. */
@Composable
private fun maxSuggestionsHeight(): Dp {
    val windowHeight =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height
                .toDp()
        }
    return min(MaterialTheme.sizes.inputPanelHeight, windowHeight / WINDOW_FRACTION)
}

/**
 * What a hardware keyboard does with the suggestions while the field has the focus ([onKeyEvent], from the field's
 * key events): the up and down arrows pick one ([highlighted]), Enter sends it, Tab inserts it, Escape hides them
 * until the command typed changes. Enter of the on-screen keyboard keeps starting a line.
 */
@Stable
internal class CommandSuggestionsState {
    /** The suggestion the arrow keys picked; -1 before they picked one, when Enter and Tab take the first. */
    var highlighted by mutableIntStateOf(NONE)
        private set

    /** The command typed when Escape hid the suggestions; null while they are not hidden. */
    private var hiddenQuery by mutableStateOf<String?>(null)

    /** Whether [suggestions] show: there are some, and Escape did not hide them for this command. */
    fun isShown(suggestions: CommandSuggestions?): Boolean = suggestions != null && suggestions.query != hiddenQuery

    /** The command typed changed to [query]: the arrow keys start again at the top, and hidden ones show again. */
    fun onQuery(query: String?) {
        highlighted = NONE
        if (query != hiddenQuery) hiddenQuery = null
    }

    /** What the composer's field does first with its keys, for [bots]' suggestions ([onKeyEvent]). */
    fun keysFor(bots: BotInput): (KeyEvent) -> Boolean = { event -> onKeyEvent(event, bots.suggestions, bots) }

    /**
     * Handles [event] for the [suggestions] shown: true if it picked, sent or inserted a command, inserted a snippet
     * (through [bots]) or hid them, so the field does not act on it too.
     */
    fun onKeyEvent(
        event: KeyEvent,
        suggestions: CommandSuggestions?,
        bots: BotInput,
    ): Boolean {
        if (event.type != KeyEventType.KeyDown || !isShown(suggestions) || suggestions == null) return false
        val commands = suggestions.commands
        val last = commands.size + suggestions.snippets.size - 1
        val index = highlighted.coerceIn(0, last)
        val command = commands.getOrNull(index)?.text
        val snippet = suggestions.snippets.getOrNull(index - commands.size)?.id
        return when {
            event.key == Key.DirectionDown -> {
                highlighted = (highlighted + 1).coerceAtMost(last)
                true
            }

            event.key == Key.DirectionUp -> {
                highlighted = (highlighted - 1).coerceAtLeast(0)
                true
            }

            event.isHardwareEnter() || (event.key == Key.Tab && !event.isShiftPressed) -> {
                when {
                    command == null -> snippet?.let(bots.onInsertSnippet)
                    event.key == Key.Tab -> bots.onInsertCommand(command)
                    else -> bots.onSendCommand(command)
                }
                true
            }

            event.key == Key.Escape -> {
                hiddenQuery = suggestions.query
                true
            }

            else -> {
                false
            }
        }
    }

    private companion object {
        const val NONE = -1
    }
}

/** Enter on a hardware keyboard without a modifier; the on-screen keyboard's Enter is flagged as its own. */
internal fun KeyEvent.isHardwareEnter(): Boolean =
    (key == Key.Enter || key == Key.NumPadEnter) &&
        !isShiftPressed &&
        !isCtrlPressed &&
        !isAltPressed &&
        !isMetaPressed &&
        nativeKeyEvent.flags and FLAG_SOFT_KEYBOARD == 0

/** The suggestions take at most this part of the window's height. */
private const val WINDOW_FRACTION = 3

private const val CONTENT_TYPE_COMMAND = "command"
private const val CONTENT_TYPE_SNIPPET = "snippet"

/** The suggestions, for UI tests. */
internal const val SUGGESTIONS_TEST_TAG = "command_suggestions"

@PingogramPreviews
@Composable
private fun CommandSuggestionsPreview() {
    PingogramPreview { CommandSuggestionList(BotPreviewData.suggestions, highlighted = -1, BotInput()) }
}

@PingogramPreviews
@Composable
private fun CommandSuggestionsGroupPreview() {
    PingogramPreview {
        CommandSuggestionList(BotPreviewData.groupSuggestions, highlighted = 1, BotInput())
    }
}

@PingogramPreviews
@Composable
private fun SnippetSuggestionsPreview() {
    PingogramPreview { CommandSuggestionList(BotPreviewData.snippetSuggestions, highlighted = -1, BotInput()) }
}
