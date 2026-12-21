package dev.kyralabs.pingogram.feature.settings.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.core.ui.glass.GlassCanonical
import dev.kyralabs.pingogram.core.ui.glass.GlassRowShape
import dev.kyralabs.pingogram.core.ui.glass.GlassPanel
import dev.kyralabs.pingogram.core.ui.glass.GlassParams
import dev.kyralabs.pingogram.core.ui.glass.GlassSettings
import dev.kyralabs.pingogram.core.ui.glass.GlassSlider
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import java.util.Locale

/**
 * The liquid-glass parameters on the Appearance page (stage 1 on Settings home, moved
 * stage 2): the same 8 sliders as AiYuPlayer — refraction height/amount, chromatic
 * aberration, highlight, tint, sheen, blur, saturation — plus "Q弹强度" (bounce,
 * stage 2), writing [GlassSettings.params] live (every glass surface and spring in
 * the app follows at once) and persisting through [GlassSettings.save] when a drag
 * ends. Defaults are the player's tuned thin-surface values and the natural bounce;
 * "恢复默认" puts them all back, bounce included.
 */
@Composable
internal fun GlassSettingsSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val spacing = MaterialTheme.spacing
    val params = GlassSettings.params
    fun update(newParams: GlassParams) {
        GlassSettings.params = newParams
    }
    fun save() = GlassSettings.save(context)
    // AiYuPlayer custom background: SAF OpenDocument, persistable grant,
    // original image app-wide; restore returns to the aurora.
    val pickBackground = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? -> if (uri != null) GlassSettings.setBackground(context, uri) }

    // In-page panel holding eleven sliders: translucent glass, not a
    // full-width backdrop lens re-sampling while its own sliders drag.
    GlassPanel(
        modifier = modifier.fillMaxWidth(),
        shape = GlassRowShape,
        sampleBackdrop = false,
        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
    ) {
        Column(
            Modifier.padding(spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.glass_settings_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                GlassButton(
                    onClick = {
                        update(GlassParams())
                        save()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                ) {
                    Text(stringResource(R.string.glass_settings_reset), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                }
            }
            GlassParamSlider(
                label = stringResource(R.string.glass_refraction_height),
                value = params.refractionHeight,
                range = 0f..48f,
                format = { "%.0f".format(Locale.US, it) },
                onChange = { update(params.copy(refractionHeight = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_refraction_amount),
                value = params.refractionAmount,
                range = 0f..56f,
                format = { "%.0f".format(Locale.US, it) },
                onChange = { update(params.copy(refractionAmount = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_chromatic_aberration),
                value = params.chromaticAberration,
                range = 0f..1.5f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { update(params.copy(chromaticAberration = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_highlight),
                value = params.highlight,
                range = 0f..2f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { update(params.copy(highlight = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_tint_scale),
                value = params.tintScale,
                range = 0f..3f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { update(params.copy(tintScale = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_sheen),
                value = params.sheen,
                range = 0f..0.4f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { update(params.copy(sheen = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_background_blur),
                value = params.blur,
                range = 0f..12f,
                format = { "%.1f".format(Locale.US, it) },
                onChange = { update(params.copy(blur = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_saturation),
                value = params.saturation,
                range = 0.5f..2.5f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { update(params.copy(saturation = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_background_strength),
                value = params.backgroundStrength,
                range = 0f..1.5f,
                format = { "%.0f%%".format(Locale.US, it * 100f) },
                onChange = { update(params.copy(backgroundStrength = it)) },
                onFinished = ::save,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.glass_custom_background),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                GlassButton(
                    onClick = { pickBackground.launch(arrayOf("image/*")) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                ) { Text(stringResource(R.string.glass_custom_background_pick), maxLines = 1, style = MaterialTheme.typography.labelLarge) }
                if (GlassSettings.backgroundUri != null) {
                    GlassButton(
                        onClick = { GlassSettings.setBackground(context, null) },
                        modifier = Modifier.padding(start = spacing.small),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        sampleBackdrop = false,
                        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                    ) { Text(stringResource(R.string.glass_settings_reset), maxLines = 1, style = MaterialTheme.typography.labelLarge) }
                }
            }
            GlassParamSlider(
                label = stringResource(R.string.glass_custom_background_blur),
                value = params.backgroundBlur,
                range = 0f..30f,
                format = { "%.0f".format(Locale.US, it) },
                onChange = { update(params.copy(backgroundBlur = it)) },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.glass_bounce),
                value = params.bounce,
                range = 0f..1f,
                format = { "%.0f%%".format(Locale.US, it * 100f) },
                onChange = { update(params.copy(bounce = it)) },
                onFinished = ::save,
            )
        }
    }
}

/** One parameter: its label and value on a line, the glass slider under them. */
@Composable
private fun GlassParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = format(value),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
    GlassSlider(
        value = value,
        valueRange = range,
        onValueChange = onChange,
        onValueChangeFinished = onFinished,
        modifier = Modifier.fillMaxWidth(),
    )
}
