package dev.kyralabs.pingogram.feature.chats.ui.downloads

import androidx.compose.material3.MenuDefaults

import android.text.format.Formatter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialAlertDialog as AlertDialog
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialIconButton as IconButton
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialRadioButton as RadioButton
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSegmentedListItem as SegmentedListItem
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.feature.chats.R

/**
 * The dialog asking before files leave the list (`docs/DESIGN_SYSTEM.md` §6 "Downloads", Removing and deleting):
 * "Remove 3 files from downloads?" or "Delete 3 files from this phone?" with what stays and how much is freed, or
 * "Clear 14 downloaded files?" with the choice between the two as radio rows. The confirm button follows the choice,
 * in `error` when deleting; Cancel and a tap outside dismiss it. The top bar's [MoreMenu] offers "Clear downloaded".
 */
@Composable
internal fun RemovalDialog(
    confirm: DownloadsConfirm,
    onEvent: (DownloadsEvent) -> Unit,
) {
    val size = Formatter.formatShortFileSize(LocalContext.current, confirm.bytes)
    val delete = confirm.deleteFromPhone
    AlertDialog(
        onDismissRequest = { onEvent(DownloadsEvent.DismissRemoval) },
        confirmButton = {
            TextButton(
                onClick = { onEvent(DownloadsEvent.ConfirmRemoval) },
                shapes = ButtonDefaults.shapes(),
                colors =
                    if (delete) {
                        ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.textButtonColors()
                    },
            ) {
                Text(stringResource(if (delete) R.string.downloads_delete else R.string.downloads_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = { onEvent(DownloadsEvent.DismissRemoval) }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.downloads_cancel))
            }
        },
        title = { Text(confirm.title()) },
        text = {
            when (confirm) {
                is DownloadsConfirm.Selected -> {
                    val body = if (delete) R.plurals.downloads_delete_body else R.plurals.downloads_remove_body
                    Text(pluralStringResource(body, confirm.count, size))
                }

                is DownloadsConfirm.ClearDownloaded -> {
                    ClearChoice(delete, size, onEvent)
                }
            }
        }, containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f))
}

@Composable
private fun DownloadsConfirm.title(): String {
    val title =
        when {
            this is DownloadsConfirm.ClearDownloaded -> R.plurals.downloads_clear_title
            deleteFromPhone -> R.plurals.downloads_delete_title
            else -> R.plurals.downloads_remove_title
        }
    return pluralStringResource(title, count, count)
}

/** "Clear downloaded"'s choice: "Remove from downloads" (the files stay) or "Delete from phone" ([size] freed). */
@Composable
private fun ClearChoice(
    delete: Boolean,
    size: String,
    onEvent: (DownloadsEvent) -> Unit,
) {
    val colors = ListItemDefaults.segmentedColors(containerColor = Color.Transparent)
    Column(Modifier.selectableGroup()) {
        listOf(false, true).forEachIndexed { index, choice ->
            SegmentedListItem(
                selected = choice == delete,
                onClick = { onEvent(DownloadsEvent.ChooseDeleteFromPhone(choice)) },
                shapes = ListItemDefaults.segmentedShapes(index, 2),
                colors = colors,
                leadingContent = { RadioButton(selected = choice == delete, onClick = null) },
                supportingContent = {
                    Text(
                        if (choice) {
                            stringResource(R.string.downloads_clear_frees, size)
                        } else {
                            stringResource(R.string.downloads_clear_keep)
                        },
                    )
                },
            ) {
                Text(
                    stringResource(
                        if (choice) R.string.downloads_delete_from_phone else R.string.downloads_remove_from_downloads,
                    ),
                )
            }
        }
    }
}

/** More (`ic_more_vert`): a `DropdownMenu` with "Clear downloaded", which asks first. */
@Composable
internal fun MoreMenu(onEvent: (DownloadsEvent) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                painter = painterResource(UiR.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.downloads_more),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.canonicalGlass(shape = RoundedCornerShape(16.dp), tint = GlassTint.Menu, sampling = GlassSampling.Fallback), containerColor = Color.Transparent, shadowElevation = 0.dp) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.downloads_clear_downloaded)) },
                onClick = {
                    expanded = false
                    onEvent(DownloadsEvent.ClearDownloaded)
                },
                colors = MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
            )
        }
    }
}
