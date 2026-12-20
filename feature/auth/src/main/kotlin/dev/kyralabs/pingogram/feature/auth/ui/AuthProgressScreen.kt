package dev.kyralabs.pingogram.feature.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.auth.R
import kotlinx.coroutines.delay

/** How long [AuthStepUiState.Loading] may spin before the demo escape hatch appears. */
private const val LOADING_DEMO_DELAY_MS = 8_000L

/**
 * TDLib is starting or restarting ([AuthStepUiState.Loading]), logging out ([isLoggingOut], FR-A8), or the account
 * is logged in and the app is leaving the flow ([AuthStepUiState.Done]).
 *
 * While loading, [onOpenDemo] is the escape hatch if TDLib never reports a step — a build without real
 * `api_id`/`api_hash` credentials (CI placeholders) or a network that cannot reach Telegram would otherwise spin
 * forever with no way to the demo. After a few seconds the demo button appears; with working credentials the
 * welcome screen arrives long before that, so nothing changes for real users.
 */
@Composable
fun AuthProgressScreen(
    isLoggingOut: Boolean,
    modifier: Modifier = Modifier,
    onOpenDemo: (() -> Unit)? = null,
) {
    val loading = stringResource(R.string.auth_loading)
    var showDemo by remember { mutableStateOf(false) }
    LaunchedEffect(onOpenDemo) {
        if (onOpenDemo != null) {
            delay(LOADING_DEMO_DELAY_MS)
            showDemo = true
        }
    }
    Column(
        modifier = modifier.fillMaxSize().padding(MaterialTheme.spacing.windowMarginCompact),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DelayedLoadingIndicator(Modifier.semantics { contentDescription = loading })
        if (isLoggingOut) {
            Text(
                text = stringResource(R.string.auth_logging_out),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = MaterialTheme.spacing.large),
            )
        }
        if (showDemo && onOpenDemo != null) {
            Text(
                text = stringResource(R.string.auth_loading_taking_long),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = MaterialTheme.spacing.large),
            )
            GlassButton(
                onClick = onOpenDemo,
                modifier = Modifier.padding(top = MaterialTheme.spacing.medium),
            ) {
                Text(text = stringResource(R.string.auth_loading_open_demo))
            }
        }
    }
}
