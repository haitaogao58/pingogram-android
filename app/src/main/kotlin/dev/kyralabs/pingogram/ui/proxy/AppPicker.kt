package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlassInteractive
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.ui.ProxyGlassPillButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PickableApp(
    val packageName: String,
    val label: String,
    val isSelf: Boolean,
)

/**
 * Stage 5.2 custom-mode app picker: a full-screen glass overlay listing the
 * launchable installed apps (icon + name + package), searchable, multi-select
 * with glass check circles — no Material checkbox/switch chrome anywhere.
 *
 * Ordering choice: this app is pinned first (labelled 本应用（Telegram 流量）),
 * then the apps that were already selected when the picker opened, then the
 * rest alphabetically. The sort key uses that opening snapshot, so ticking an
 * app never makes rows jump under the user's finger.
 *
 * Needs QUERY_ALL_PACKAGES (declared by the engine/manifest lane) or Android
 * 11+ package visibility hides most of the list.
 */
@Suppress("LongMethod") // Header, search and the app list in one overlay.
@Composable
internal fun AppPickerOverlay(
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    var apps by remember { mutableStateOf<List<PickableApp>?>(null) }
    var query by remember { mutableStateOf("") }
    // Snapshot for the stable sort described above; toggles update `selected`.
    val initiallySelected = remember { selected }
    val iconCache = remember { mutableMapOf<String, ImageBitmap?>() }

    BackHandler(onBack = onClose)

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            loadPickableApps(context.applicationContext, initiallySelected)
        }
    }

    val visible = remember(apps, query) {
        val all = apps ?: emptyList()
        val needle = query.trim()
        if (needle.isEmpty()) {
            all
        } else {
            all.filter {
                it.label.contains(needle, ignoreCase = true) ||
                    it.packageName.contains(needle, ignoreCase = true) ||
                    (it.isSelf && "本应用".contains(needle))
            }
        }
    }

    Box(modifier.fillMaxSize().glassAuroraBackground()) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding()
                .padding(horizontal = spacing.large),
        ) {
            Spacer(Modifier.height(spacing.extraLarge))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "选择应用",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "已选 ${selected.size} 个，勾选的应用走代理",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                ProxyGlassPillButton(text = "完成", selected = true, onClick = onClose)
            }
            Spacer(Modifier.height(spacing.medium))
            // Search field: glass, no Material TextField chrome.
            Box(
                Modifier.fillMaxWidth()
                    .canonicalGlass(
                        shape = RoundedCornerShape(28.dp),
                        tint = GlassTint.Surface,
                        sampling = GlassSampling.Half,
                    )
                    .padding(horizontal = spacing.large, vertical = spacing.medium),
            ) {
                if (query.isEmpty()) {
                    Text(
                        "搜索应用名或包名",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    singleLine = true,
                )
            }
            Spacer(Modifier.height(spacing.small))
            when {
                apps == null -> GlassNotice("正在加载应用列表…")
                visible.isEmpty() -> GlassNotice("没有匹配的应用")
                else -> LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    items(visible, key = { it.packageName }) { app ->
                        AppRow(
                            app = app,
                            checked = app.packageName in selected,
                            iconCache = iconCache,
                        ) { onToggle(app.packageName) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassNotice(text: String) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Box(
        Modifier.fillMaxWidth()
            .canonicalGlass(
                shape = RoundedCornerShape(28.dp),
                tint = GlassTint.Surface,
                sampling = GlassSampling.Half,
            )
            .padding(spacing.large),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun AppRow(
    app: PickableApp,
    checked: Boolean,
    iconCache: MutableMap<String, ImageBitmap?>,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    // Icons are decoded once per package and cached for the picker's lifetime;
    // rows are repeated small surfaces, so Fallback sampling (glass tier rule).
    val icon = remember(app.packageName) {
        if (iconCache.containsKey(app.packageName)) {
            iconCache[app.packageName]
        } else {
            loadAppIcon(context.applicationContext, app.packageName)
                .also { iconCache[app.packageName] = it }
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .canonicalGlassInteractive(
                shape = RoundedCornerShape(28.dp),
                tint = if (checked) GlassTint.Selected else GlassTint.Surface,
                sampling = GlassSampling.Fallback,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.large, vertical = spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                Modifier.size(48.dp)
                    .canonicalGlass(
                        shape = RoundedCornerShape(12.dp),
                        tint = GlassTint.SurfaceHighest,
                        sampling = GlassSampling.Fallback,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    app.label.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (app.isSelf) "本应用（Telegram 流量）" else app.label,
                style = if (checked) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (app.isSelf) "${app.label} · ${app.packageName}" else app.packageName,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Glass check circle instead of a Material checkbox: filled primary
        // with a tick when selected, an empty glass disc when not. No border.
        Box(
            Modifier.size(28.dp)
                .canonicalGlass(
                    shape = CircleShape,
                    tint = if (checked) GlassTint.Primary else GlassTint.SurfaceHighest,
                    sampling = GlassSampling.Fallback,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Text("✓", style = MaterialTheme.typography.labelLarge, color = colors.onPrimary)
            }
        }
    }
}

/**
 * Launchable, enabled apps only: system components without a launcher entry
 * would be noise in a per-app proxy list. This app is always included (it has
 * a launcher entry anyway) and pinned first.
 */
private fun loadPickableApps(
    context: Context,
    initiallySelected: Set<String>,
): List<PickableApp> {
    val packageManager = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val launchable = runCatching {
        packageManager.queryIntentActivities(launcherIntent, 0)
            .map { it.activityInfo.packageName }
            .toSet()
    }.getOrDefault(emptySet())
    val installed = runCatching {
        packageManager.getInstalledApplications(0)
    }.getOrDefault(emptyList<ApplicationInfo>())
    return installed
        .filter { it.enabled && (it.packageName in launchable || it.packageName == context.packageName) }
        .map { info ->
            PickableApp(
                packageName = info.packageName,
                label = runCatching {
                    packageManager.getApplicationLabel(info).toString()
                }.getOrDefault(info.packageName),
                isSelf = info.packageName == context.packageName,
            )
        }
        .distinctBy { it.packageName }
        .sortedWith(
            compareBy(
                { app: PickableApp -> if (app.isSelf) 0 else 1 },
                { app: PickableApp -> if (app.packageName in initiallySelected) 0 else 1 },
                { app: PickableApp -> app.label.lowercase() },
            ),
        )
}

/** Renders the app icon (adaptive icons included) into a 48dp-ish bitmap. */
private fun loadAppIcon(context: Context, packageName: String): ImageBitmap? {
    val drawable: Drawable = runCatching {
        context.packageManager.getApplicationIcon(packageName)
    }.getOrNull() ?: return null
    return runCatching {
        val sizePx = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()
}
