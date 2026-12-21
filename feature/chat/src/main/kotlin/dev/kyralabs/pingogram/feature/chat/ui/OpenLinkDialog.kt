package dev.kyralabs.pingogram.feature.chat.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.component.windowMargin
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.text.numericContent
import dev.kyralabs.pingogram.feature.chat.R

/**
 * "Open this link?" before [url] leaves Pingogram (`docs/DESIGN_SYSTEM.md` §6 "Message actions"): an `AlertDialog`
 * with the whole address (left to right, selectable, scrolling where it is long), "Close" and "Copy link" at the start
 * and "Open link" at the end, all with `ButtonDefaults.shapes()`. A tap outside it or Back closes it. It keeps the
 * window's margins on both sides ([windowMargin], the platform dialog's inset on a phone), as a long address would
 * otherwise stretch it to the window's edges: Compose's dialog window has no inset of its own.
 */
@Composable
internal fun OpenLinkDialog(
    url: String,
    onOpen: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.padding(horizontal = windowMargin()),
        confirmButton = { DialogButton(R.string.message_action_open_link, onOpen) },
        // The row lays the dismiss slot's buttons out from its end: "Close" first, then "Copy link".
        dismissButton = {
            DialogButton(R.string.message_action_copy_link, onCopy)
            DialogButton(R.string.link_dialog_close, onClose)
        },
        title = { Text(stringResource(R.string.bot_link_title)) },
        text = {
            SelectionContainer(Modifier.verticalScroll(rememberScrollState())) {
                Text(text = url, style = MaterialTheme.typography.bodyMedium.numericContent)
            }
        }, containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f))
}

/**
 * [OpenLinkDialog] for the link of a message's text that was tapped ([MessageLiftState.tappedLink]): "Open link" and
 * "Copy link" go to [onEvent], as the long-pressed link's menu sends them ([PressedLinkMenu]).
 */
@Composable
internal fun TappedLinkDialog(
    lift: MessageLiftState,
    onEvent: (ChatEvent) -> Unit,
) {
    val url = lift.tappedLink ?: return
    OpenLinkDialog(
        url = url,
        onOpen = {
            lift.closeTappedLink()
            onEvent(ReplyEvent.OpenUrl(url))
        },
        onCopy = {
            lift.closeTappedLink()
            onEvent(ReplyEvent.CopyUrl(url))
        },
        onClose = lift::closeTappedLink,
    )
}

@Composable
private fun DialogButton(
    @StringRes label: Int,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, shapes = ButtonDefaults.shapes()) { Text(stringResource(label)) }
}

@PingogramPreviews
@Composable
private fun OpenLinkDialogPreview() {
    PingogramPreview {
        OpenLinkDialog(
            url = "https://developer.android.com/jetpack/androidx/releases/compose-material3",
            onOpen = {},
            onCopy = {},
            onClose = {},
        )
    }
}
