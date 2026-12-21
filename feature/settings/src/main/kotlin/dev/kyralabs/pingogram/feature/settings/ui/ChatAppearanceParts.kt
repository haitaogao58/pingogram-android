package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSurface as Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import dev.kyralabs.pingogram.core.domain.model.BubbleCorners
import dev.kyralabs.pingogram.core.domain.model.ChatWallpaper
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.chatStyle
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R

// The parts of the Chat appearance page (docs/DESIGN_SYSTEM.md §6, "Chat appearance"): the preview and the chips.

/**
 * A conversation as the theme's chat style ([chatStyle]) draws it: on the theme-color wallpaper (the conversation's
 * `surface` without one), or, without [drawsWallpaper], over the one its caller draws behind it; two incoming
 * messages of one sender and an outgoing reply, in the bubbles' shapes and colors (`docs/DESIGN_SYSTEM.md` §2.2,
 * §4) and the message text style. Static sample content; screen readers hear one description.
 */
@Composable
internal fun ChatPreview(
    modifier: Modifier = Modifier,
    drawsWallpaper: Boolean = true,
) {
    val style = MaterialTheme.chatStyle
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.settings_chat_preview)
    val wallpaper = if (drawsWallpaper) Modifier.background(style.wallpaper ?: SolidColor(colors.surface)) else Modifier
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clearAndSetSemantics { contentDescription = description }
                .then(wallpaper)
                .padding(MaterialTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
    ) {
        PreviewMessage(
            stringResource(R.string.settings_chat_sample_first),
            outgoing = false,
            first = true,
            last = false,
        )
        PreviewMessage(
            stringResource(R.string.settings_chat_sample_second),
            outgoing = false,
            first = false,
            last = true,
        )
        Box(Modifier.padding(top = MaterialTheme.spacing.small)) {
            PreviewMessage(
                stringResource(R.string.settings_chat_sample_reply),
                outgoing = true,
                first = true,
                last = true,
            )
        }
    }
}

/** One bubble of [ChatPreview], its corners joined to the messages of its group as in a conversation. */
@Composable
private fun PreviewMessage(
    text: String,
    outgoing: Boolean,
    first: Boolean,
    last: Boolean,
) {
    val style = MaterialTheme.chatStyle
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = if (outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            modifier = Modifier.widthIn(max = MaterialTheme.sizes.bubbleMaxWidth),
            shape = style.bubbleShapes.of(outgoing, joinsPrevious = !first, joinsNext = !last),
            color = if (outgoing) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (outgoing) colors.onPrimaryContainer else colors.onSurface,
        ) {
            Text(
                text = text,
                modifier =
                    Modifier.padding(
                        horizontal = MaterialTheme.spacing.medium,
                        vertical = MaterialTheme.spacing.small,
                    ),
                // Sample messages are what people write: they take their own direction, as in the conversation.
                style = style.messageText.userContent,
            )
        }
    }
}

/** What screen readers and the page call [this] wallpaper. */
@Composable
internal fun ChatWallpaper.label(): String =
    stringResource(
        when (this) {
            ChatWallpaper.None -> R.string.settings_chat_wallpaper_none
            ChatWallpaper.Neutral -> R.string.settings_chat_wallpaper_neutral
            ChatWallpaper.Primary -> R.string.settings_chat_wallpaper_primary
            ChatWallpaper.Secondary -> R.string.settings_chat_wallpaper_secondary
            ChatWallpaper.Tertiary -> R.string.settings_chat_wallpaper_tertiary
            ChatWallpaper.PrimaryToTertiary -> R.string.settings_chat_wallpaper_primary_tertiary
            ChatWallpaper.SecondaryToPrimary -> R.string.settings_chat_wallpaper_secondary_primary
            ChatWallpaper.TertiaryToSecondary -> R.string.settings_chat_wallpaper_tertiary_secondary
            ChatWallpaper.NeutralToPrimary -> R.string.settings_chat_wallpaper_neutral_primary
        },
    )

/** How round [this] makes bubbles, in words. */
@Composable
internal fun BubbleCorners.label(): String =
    stringResource(
        when (this) {
            BubbleCorners.Medium -> R.string.settings_chat_corners_medium
            BubbleCorners.Large -> R.string.settings_chat_corners_large
            BubbleCorners.LargeIncreased -> R.string.settings_chat_corners_large_increased
            BubbleCorners.ExtraLarge -> R.string.settings_chat_corners_extra_large
            BubbleCorners.ExtraLargeIncreased -> R.string.settings_chat_corners_extra_large_increased
        },
    )
