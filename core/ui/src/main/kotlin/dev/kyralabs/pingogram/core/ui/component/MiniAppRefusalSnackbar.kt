package dev.kyralabs.pingogram.core.ui.component

import android.content.res.Resources
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.domain.usecase.MiniAppCheck
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable

/**
 * [showMiniAppRefusal] on [snackbarHostState], with this screen's resources, error details in debuggable builds, and
 * the app's "Settings" ([LocalMiniAppSettingsLauncher]) and "Update" ([LocalWebViewUpdateLauncher]).
 */
@Composable
fun rememberMiniAppRefusalSnackbar(snackbarHostState: SnackbarHostState): suspend (MiniAppCheck.Refusal) -> Unit {
    val resources = LocalResources.current
    val showDetails = isDebuggable()
    val openSettings by rememberUpdatedState(LocalMiniAppSettingsLauncher.current)
    val updateWebView by rememberUpdatedState(LocalWebViewUpdateLauncher.current)
    return remember(snackbarHostState, resources, showDetails) {
        val show: suspend (MiniAppCheck.Refusal) -> Unit = { refusal ->
            snackbarHostState.showMiniAppRefusal(refusal, resources, showDetails, openSettings, updateWebView)
        }
        show
    }
}

/**
 * Says why a bot's main Mini App did not open ([MiniAppCheck.Refusal]), the same on every screen with an "Open":
 * "Mini Apps are off" with "Settings", which runs [openSettings] (`LocalMiniAppSettingsLauncher`); an outdated WebView
 * with "Update", which runs [updateWebView] (`LocalWebViewUpdateLauncher`), each where the app gives it; Telegram's
 * reason for a restricted bot; the error when the bot could not be read, with its details where [showDetails].
 */
internal suspend fun SnackbarHostState.showMiniAppRefusal(
    refusal: MiniAppCheck.Refusal,
    resources: Resources,
    showDetails: Boolean,
    openSettings: (() -> Unit)?,
    updateWebView: (() -> Unit)?,
) {
    val (message, labelId, action) =
        when (refusal) {
            MiniAppCheck.MiniAppsOff -> {
                Triple(resources.getString(R.string.mini_apps_off), R.string.mini_apps_settings, openSettings)
            }

            MiniAppCheck.NeedsWebView -> {
                val message = resources.getString(R.string.mini_apps_webview_outdated)
                Triple(message, R.string.mini_apps_update_webview, updateWebView)
            }

            is MiniAppCheck.Restricted -> {
                Triple(refusal.reason, null, null)
            }

            is MiniAppCheck.Failed -> {
                // Stage 7.5: the user tapped "Open"; the guard de-duplicates the error toast.
                if (!ErrorToastGuard.mayShow("user:mini-app", refusal.error)) return
                Triple(errorMessage(resources, refusal.error, showDetails), null, null)
            }
        }
    if (message.isEmpty()) return
    val label = action?.let { labelId?.let(resources::getString) }
    if (showSnackbar(message, label) == SnackbarResult.ActionPerformed) action?.invoke()
}
