package dev.kyralabs.pingogram.feature.profile.chatinfo

import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.domain.model.GroupKind
import dev.kyralabs.pingogram.core.ui.component.ConfirmationDialog
import dev.kyralabs.pingogram.core.ui.text.bidiIsolated
import dev.kyralabs.pingogram.feature.profile.R

/**
 * The info page's confirmations (`docs/DESIGN_SYSTEM.md` §6 "Dialogs": `AlertDialog`s for destructive confirmations):
 * leaving, deleting for everyone and clearing the history, each a [ConfirmationDialog] naming the chat ([title])
 * with its confirm button in `error`; and the link's QR code in a sheet ([QrCodeSheet]). "Cancel" closes a dialog.
 */
@Composable
internal fun ChatInfoDialogs(
    dialog: ChatInfoDialog?,
    title: String,
    kind: GroupKind,
    onEvent: (ChatInfoEvent) -> Unit,
) {
    val isChannel = kind == GroupKind.Channel
    // The title, isolated: each text keeps its language's direction around it.
    val name = title.bidiIsolated()
    val onConfirm = { onEvent(ChatInfoEvent.Confirm) }
    val onDismiss = { onEvent(ChatInfoEvent.DismissDialog) }
    when (dialog) {
        ChatInfoDialog.Leave -> {
            ConfirmationDialog(
                title =
                    stringResource(
                        if (isChannel) R.string.chat_info_leave_channel_title else R.string.chat_info_leave_group_title,
                    ),
                text = stringResource(R.string.chat_info_leave_text, name).bidiIsolated(),
                confirm = stringResource(R.string.chat_info_action_leave),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }

        ChatInfoDialog.Delete -> {
            ConfirmationDialog(
                title =
                    stringResource(
                        if (isChannel) {
                            R.string.chat_info_delete_channel_title
                        } else {
                            R.string.chat_info_delete_group_title
                        },
                    ),
                text = stringResource(R.string.chat_info_delete_text, name).bidiIsolated(),
                confirm = stringResource(R.string.chat_info_delete_confirm),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }

        ChatInfoDialog.ClearHistory -> {
            ConfirmationDialog(
                title = stringResource(R.string.chat_info_clear_history_title),
                text = stringResource(R.string.chat_info_clear_history_text, name).bidiIsolated(),
                confirm = stringResource(R.string.chat_info_clear_history_confirm),
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        }

        is ChatInfoDialog.QrCode -> {
            QrCodeSheet(
                url = dialog.url,
                onShare = { onEvent(ChatInfoEvent.ShareLink) },
                onDismiss = { onEvent(ChatInfoEvent.DismissDialog) },
            )
        }

        null -> {}
    }
}
