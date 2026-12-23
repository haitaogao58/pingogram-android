package dev.kyralabs.pingogram.feature.chat.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.component.EmptyState
import dev.kyralabs.pingogram.core.ui.illustration.Illustrations
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.bot.BotIntroArea
import dev.kyralabs.pingogram.feature.chat.ui.secret.SecretChatIntro
import dev.kyralabs.pingogram.core.ui.R as UiR
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// The conversation without messages to show (docs/DESIGN_SYSTEM.md §6: empty states), and the state of older pages
// above the oldest message and of newer ones below the newest.

/**
 * The loading indicator while older or newer messages load ([isLoading]), or [errorText] with a retry when they could
 * not be loaded ([error]).
 */
@Composable
internal fun PagesState(
    isLoading: Boolean,
    error: DomainError?,
    @StringRes errorText: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Stage 7.3 hard rule: this small in-list indicator is the most a background page load
    // over rendered messages may show, and even it withdraws by itself. The page loads are
    // already bounded in ChatWindow; this is the UI-side terminal state if a loading flag
    // ever sticks, so no spinner is resident over the messages.
    var expired by remember(isLoading) { mutableStateOf(false) }
    LaunchedEffect(isLoading) {
        if (isLoading) {
            delay(PAGE_INDICATOR_TIMEOUT)
            expired = true
        }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (error != null && !isLoading) {
            Text(
                text = stringResource(errorText),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.chat_retry), style = MaterialTheme.typography.labelLarge)
            }
        } else if (isLoading && !expired) {
            // Stage 7.3: a page load over already-rendered messages gets only a
            // small, late indicator — never the big resident spinner. Pages
            // that land quickly (local, or superseded) show nothing at all.
            DelayedLoadingIndicator(modifier = Modifier.size(24.dp), delay = 600.milliseconds)
        }
    }
}

/** Stage 7.3: longest a page indicator may stay over rendered messages before it withdraws. */
private val PAGE_INDICATOR_TIMEOUT = 15.seconds

/** A chat without messages: a secret chat's intro, a bot's, or the empty state. */
@Composable
internal fun EmptyChatBody(
    state: ChatUiState,
    modifier: Modifier,
) {
    val header = state.header
    val botIntro = state.botIntro
    if (header?.secret != null) {
        Box(modifier.padding(MaterialTheme.spacing.medium), contentAlignment = Alignment.Center) {
            SecretChatIntro(header.title)
        }
    } else if (botIntro != null) {
        BotIntroArea(botIntro, modifier)
    } else {
        ChatEmpty(modifier)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatEmpty(modifier: Modifier = Modifier) {
    EmptyState(
        scene = Illustrations.s02,
        title = stringResource(R.string.chat_empty_title),
        body = stringResource(R.string.chat_empty_body),
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatError(
    content: ChatContent.Error,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EmptyState(
        scene = Illustrations.s06,
        title = stringResource(R.string.chat_error_title),
        body = errorText(content.error),
        modifier = modifier,
        action = {
            Button(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.chat_retry), style = MaterialTheme.typography.labelLargeEmphasized)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatNotFound(modifier: Modifier = Modifier) {
    EmptyState(
        scene = Illustrations.s03,
        title = stringResource(R.string.chat_not_found_title),
        body = stringResource(R.string.chat_not_found_body),
        modifier = modifier,
    )
}
