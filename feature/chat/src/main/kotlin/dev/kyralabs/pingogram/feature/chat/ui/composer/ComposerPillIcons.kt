package dev.kyralabs.pingogram.feature.chat.ui.composer

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.attach.AttachOption
import dev.kyralabs.pingogram.feature.chat.ui.ChatGlassIconButton
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotMenuButton
import kotlinx.collections.immutable.toImmutableList
import dev.kyralabs.pingogram.core.ui.R as UiR

// The icons inside the composer's pill (`docs/DESIGN_SYSTEM.md` §13.5).

/**
 * The attach button at the pill's end (§13.5): Material Symbols "add_circle" in `onSurfaceVariant`, no container
 * (owner decisions 2026-11-22 and 2026-12-04), in a 48 dp touch target whose press morphs its shape. It opens the
 * attach menu ([onAttach]).
 */
@Composable
internal fun AttachButton(onAttach: () -> Unit) {
    ChatGlassIconButton(
        onClick = onAttach,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_add_circle),
            contentDescription = stringResource(R.string.attach),
        )
    }
}

/**
 * The icons at the pill's end (owner decision 2026-12-04): a bot's keyboard toggle ([keyboardToggle]) while it has
 * one, the bot button where the chat's bots offer commands or a menu, then, where the chat takes attachments, the
 * attach button; beside the bot button it gives way while the field holds text ([canSend]), so the field keeps its
 * width. Null where none shows.
 */
internal fun pillTrailingIcons(
    composer: ComposerUiState.Available,
    canSend: Boolean,
    onAttach: () -> Unit,
    onBotMenu: () -> Unit,
    keyboardToggle: (@Composable () -> Unit)?,
): (@Composable RowScope.() -> Unit)? {
    val bot = composer.bot
    val canAttach = composer.attachOptions.isNotEmpty()
    if (bot == null && !canAttach && keyboardToggle == null) return null
    return {
        keyboardToggle?.invoke()
        when {
            bot == null -> {
                if (canAttach) AttachButton(onAttach)
            }

            else -> {
                BotMenuButton(bot, onBotMenu)
                if (canAttach) Appearing(visible = !canSend) { AttachButton(onAttach) }
            }
        }
    }
}

/** This composer without the camera among its attach options, unless the device has a camera ([hasCamera]). */
internal fun ComposerUiState.withoutCameraUnless(hasCamera: Boolean): ComposerUiState =
    if (hasCamera || this !is ComposerUiState.Available || AttachOption.Camera !in attachOptions) {
        this
    } else {
        copy(attachOptions = attachOptions.filter { it != AttachOption.Camera }.toImmutableList())
    }
