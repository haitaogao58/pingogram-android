package dev.kyralabs.pingogram.core.ui.component

import androidx.annotation.DrawableRes
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical

/**
 * An `AlertDialog` that confirms a destructive action, shared by the features that ask before
 * something cannot be undone (`docs/DESIGN_SYSTEM.md` §6): [icon], if any, [title], [text], "Cancel"
 * ([onDismiss]) and [confirm] in `error` ([onConfirm]), both text buttons with the press morph.
 */
@Composable
fun ConfirmationDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    @DrawableRes icon: Int? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            GlassButton(
                onClick = onConfirm,
                tint = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                contentColor = MaterialTheme.colorScheme.error,
                sampleBackdrop = false,
                edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
            ) {
                Text(confirm)
            }
        },
        dismissButton = {
            GlassButton(onClick = onDismiss, sampleBackdrop = false, edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA) {
                Text(stringResource(R.string.dialog_cancel))
            }
        },
        icon = icon?.let { { Icon(painter = painterResource(it), contentDescription = null) } },
        title = { Text(title) },
        text = { Text(text) },
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
    )
}
