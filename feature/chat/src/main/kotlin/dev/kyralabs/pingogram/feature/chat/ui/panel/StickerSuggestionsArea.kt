package dev.kyralabs.pingogram.feature.chat.ui.panel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSurface as Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import dev.kyralabs.pingogram.core.domain.model.Sticker
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.composer.ComposerText
import kotlinx.collections.immutable.ImmutableList

/**
 * The stickers suggested for the one emoji the composer holds alone (Settings → Stickers → "Suggest stickers by
 * emoji"), above the composer as the "/" suggestions show: a row of the panel's sticker cells ([PanelSticker],
 * `sizes.panelSticker`) on `surfaceContainer` (the pill's color) with `large` corners, inset `spacing.small` as the
 * pill is, scrolling sideways, growing in and shrinking away on the motion scheme's springs. A tap sends the sticker
 * ([onPick]), which takes the emoji's place. Screen readers hear a pane, "Sticker suggestions". Nothing while
 * [enabled] is false (editing, recording).
 */
@Composable
internal fun StickerSuggestionsArea(
    stickers: ImmutableList<Sticker>,
    onPick: (Sticker) -> Unit,
    enabled: Boolean,
) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = enabled && stickers.isNotEmpty(),
        enter =
            expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Bottom) +
                fadeIn(motion.defaultEffectsSpec()),
        exit =
            shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Bottom) +
                fadeOut(motion.fastEffectsSpec()),
    ) {
        val title = stringResource(R.string.panel_sticker_suggestions)
        Surface(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.small)
                    .padding(top = MaterialTheme.spacing.small)
                    .semantics { paneTitle = title },
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            LazyRow(
                contentPadding = PaddingValues(MaterialTheme.spacing.extraSmall),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
            ) {
                items(stickers, key = { it.file.id }, contentType = { SUGGESTED_STICKER }) { sticker ->
                    PanelSticker(sticker, onPick, Modifier.size(MaterialTheme.sizes.panelSticker))
                }
            }
        }
    }
}

/**
 * Hands the field's text, its cursor and the user's languages to the panel's view model
 * ([EmojiPanelEvent.TextChanged]), which suggests stickers for one emoji alone and emoji for a ":" word, and shows
 * them. A tapped sticker is sent ([onSendSticker]) and the emoji cleared ([StickerSuggestionsArea]); not while editing
 * (a sticker cannot replace an edited text) or recording: [stickersEnabled] false. A tapped emoji takes the ":" word's
 * place and joins the recent ones ([EmojiSuggestionsArea]); not while recording: [emojiEnabled] false.
 */
@Composable
internal fun PanelSuggestionsInput(
    text: ComposerText,
    panel: EmojiPanelUiState,
    onPanelEvent: (EmojiPanelEvent) -> Unit,
    onSendSticker: (Sticker) -> Unit,
    stickersEnabled: Boolean,
    emojiEnabled: Boolean = stickersEnabled,
) {
    val currentOnPanelEvent by rememberUpdatedState(onPanelEvent)
    val configuration = LocalConfiguration.current
    val languages = remember(configuration) { ConfigurationCompat.getLocales(configuration).languageTags() }
    LaunchedEffect(text, languages) {
        snapshotFlow { text.state.text.toString() to text.state.selection }.collect { (typed, selection) ->
            val cursor = if (selection.collapsed) selection.end else NO_CURSOR
            currentOnPanelEvent(EmojiPanelEvent.TextChanged(typed, cursor, languages))
        }
    }
    EmojiSuggestionsArea(
        emoji = panel.emojiSuggestions,
        onPick = { found ->
            val selection = text.state.selection
            val query = emojiQueryAt(text.state.text, selection.end)?.takeIf { selection.collapsed }
            if (query != null) text.replaceRange(query.start, query.end, found.emoji) else text.insert(found.emoji)
            onPanelEvent(EmojiPanelEvent.EmojiPicked(found.emoji))
        },
        enabled = emojiEnabled,
    )
    StickerSuggestionsArea(
        stickers = panel.suggestions,
        onPick = { sticker ->
            onSendSticker(sticker)
            text.state.clearText()
        },
        enabled = stickersEnabled,
    )
}

/** The IETF tags of these locales, the preferred first. */
private fun LocaleListCompat.languageTags(): List<String> = List(size()) { get(it)?.toLanguageTag() }.filterNotNull()

/** A cursor that is a selection: no ":" word ends at it. */
private const val NO_CURSOR = -1

private const val SUGGESTED_STICKER = "suggested-sticker"
