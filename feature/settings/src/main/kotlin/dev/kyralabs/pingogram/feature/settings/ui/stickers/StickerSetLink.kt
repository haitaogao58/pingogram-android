package dev.kyralabs.pingogram.feature.settings.ui.stickers

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.domain.model.StickerSetKind
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.feature.settings.ui.stickers.set.StickerSetLinkAction

/** Set [name]'s link: `https://t.me/addstickers/<name>`, or `https://t.me/addemoji/<name>` for a set of emoji. */
internal fun stickerSetLink(
    name: String,
    kind: StickerSetKind = StickerSetKind.Stickers,
): String = "https://t.me/${stickerKindTexts(kind).linkPath}/$name"

/** Copies set [name]'s link ([stickerSetLink]) to the clipboard. */
internal fun Context.copyStickerSetLink(
    name: String,
    kind: StickerSetKind = StickerSetKind.Stickers,
) {
    val clip = ClipData.newPlainText(getString(R.string.sticker_set_link_label), stickerSetLink(name, kind))
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
}

/**
 * "Share" and "Copy link". Android 13 and later confirm a copy themselves; before, "Copy link" turns to "Link copied",
 * which screen readers say as it changes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun StickerSetLinkActions(onLink: (StickerSetLinkAction) -> Unit) {
    var copied by rememberSaveable { mutableStateOf(false) }
    val confirmsHere = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    Row {
        TextButton(onClick = { onLink(StickerSetLinkAction.Share) }, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.sticker_set_share), style = MaterialTheme.typography.labelLarge)
        }
        TextButton(
            onClick = {
                onLink(StickerSetLinkAction.Copy)
                copied = true
            },
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            shapes = ButtonDefaults.shapes(),
        ) {
            val label = if (copied && confirmsHere) R.string.sticker_set_link_copied else R.string.sticker_set_copy_link
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
        }
    }
}
