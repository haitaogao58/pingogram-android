package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.component.FullTextDialog
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.feature.chat.R

/**
 * A file's full [name] (stage 7.7), as its bubble truncates it: the shared [FullTextDialog] (stage 7.9, so the
 * profile's shared media shows names the same way) titled "Show full file name", with "Copy file name" and
 * "Close".
 */
@Composable
internal fun FileNameDialog(
    name: String,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    FullTextDialog(
        title = stringResource(R.string.message_action_show_file_name),
        text = name,
        copyLabel = stringResource(R.string.file_name_copy),
        onCopy = onCopy,
        onClose = onClose,
    )
}

@PingogramPreviews
@Composable
private fun FileNameDialogPreview() {
    PingogramPreview {
        FileNameDialog(
            name = "S2 0963 a very long file name that its bubble truncates with an ellipsis.mp3",
            onCopy = {},
            onClose = {},
        )
    }
}
