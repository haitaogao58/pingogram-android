package dev.kyralabs.pingogram.feature.auth.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.auth.R

/**
 * TDLib is starting or restarting ([AuthStepUiState.Loading]), logging out ([isLoggingOut], FR-A8), or the account
 * is logged in and the app is leaving the flow ([AuthStepUiState.Done]).
 *
 * While loading, [onOpenDemo] is the escape hatch if TDLib never reports a step — a build without real
 * `api_id`/`api_hash` credentials (CI placeholders) or a network that cannot reach Telegram would otherwise spin
 * forever with no way to the demo. The demo button is visible from the first frame (stage 0.2: a delayed button
 * never appeared on the app-level loading gate, which had no demo callback at all); with working credentials
 * the welcome screen replaces this screen as soon as TDLib answers, so real users are not forced into the demo.
 */
@Composable
fun AuthProgressScreen(
    isLoggingOut: Boolean,
    modifier: Modifier = Modifier,
    onOpenDemo: (() -> Unit)? = null,
) {
    val loading = stringResource(R.string.auth_loading)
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
        // Stage 4.8: demo/debug entry removed at owner request.
    }
}
