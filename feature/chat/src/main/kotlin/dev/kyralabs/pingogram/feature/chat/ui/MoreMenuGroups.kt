package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialHorizontalDivider as HorizontalDivider
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint

/**
 * Stage 3 (owner screenshot): one single glass panel for [items] and the
 * [destructive] ones (error role, after a divider) instead of two split
 * panels with the chat showing through between/inside them. A dropdown is
 * its own window and cannot sample the backdrop, so translucent glass
 * fallback (GlassSampling.Fallback) with a readable surface tint.
 */
@Composable
internal fun MoreMenuGroups(
    items: List<BarAction>,
    destructive: List<BarAction>,
    onPick: (BarAction) -> Unit,
) {
    val error = MaterialTheme.colorScheme.error
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShape(0, 1),
        modifier =
            Modifier.chatGlass(
                shape = MenuDefaults.groupShape(0, 1).shape,
                tint = GlassTint.Menu,
                sampling = GlassSampling.Fallback,
            ),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        items.forEach { item ->
            DropdownMenuItem(
                text = { Text(stringResource(item.label)) },
                onClick = { onPick(item) },
                leadingIcon = { Icon(painterResource(item.icon), contentDescription = null) },
                colors = MenuDefaults.itemColors().copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (items.isNotEmpty() && destructive.isNotEmpty()) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        destructive.forEach { item ->
            DropdownMenuItem(
                text = { Text(stringResource(item.label)) },
                onClick = { onPick(item) },
                leadingIcon = { Icon(painterResource(item.icon), contentDescription = null) },
                colors = MenuDefaults.itemColors(textColor = error, leadingIconColor = error).copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
