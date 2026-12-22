package dev.kyralabs.pingogram.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.ui.glass.GlassPanel
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Proxy tab (stage 1): a liquid-glass placeholder for the future built-in sing-box proxy
 * (subscription import and node picking, app-only traffic without a system VPN). It has no
 * function yet and says so; the decorative color blobs behind the glass panel give the
 * refraction something to bend until the real page lands.
 */
@Composable
internal fun ProxyScreen(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    // Stage 4.7: opaque page root, same shared aurora bitmap as the
    // shell's (stage 4.3's blob was a second, stronger copy; this is
    // the identical pixels, replacing the shell's behind this page).
    // Without it the transparent page let the outgoing tab show
    // through during a tab switch (owner recording: chat list ghost
    // under the proxy panel).
    Box(modifier.fillMaxSize().glassAuroraBackground()) {
        // Hard-edged color blobs so the glass panel's refraction is visible on an empty page.
        Box(
            Modifier
                .offset(x = (-40).dp, y = 120.dp)
                .size(220.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(colors.primary.copy(alpha = 0.55f), colors.primary.copy(alpha = 0f)),
                    ),
                ),
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset(x = 50.dp, y = 300.dp)
                .size(240.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(colors.tertiary.copy(alpha = 0.55f), colors.tertiary.copy(alpha = 0f)),
                    ),
                ),
        )
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = spacing.large)
                .padding(top = spacing.extraLarge),
        ) {
            Text(
                text = stringResource(R.string.proxy_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.displaySmallEmphasized,
                color = colors.onSurface,
            )
            Spacer(Modifier.height(spacing.large))
            GlassPanel(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
            ) {
                Column(Modifier.padding(spacing.large)) {
                    Icon(
                        painter = painterResource(UiR.drawable.ic_public),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(spacing.medium))
                    Text(
                        text = stringResource(R.string.proxy_placeholder_title),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colors.onSurface,
                    )
                    Spacer(Modifier.height(spacing.small))
                    Text(
                        text = stringResource(R.string.proxy_placeholder_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(spacing.medium))
                    Text(
                        text = stringResource(R.string.proxy_placeholder_note),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                    )
                }
            }
        }
    }
}

@PingogramPreviews
@Composable
private fun ProxyScreenPreview() {
    PingogramPreview { ProxyScreen() }
}
