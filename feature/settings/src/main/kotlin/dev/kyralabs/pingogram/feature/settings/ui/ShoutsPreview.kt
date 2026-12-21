package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSurface as Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontStyle
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.experimentalTypography
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R

/**
 * "Shouts" (`docs/DESIGN_SYSTEM.md` §13.6): a switch whose one-line summary says what a shout is, over a small preview
 * of one ([ShoutsPreview]).
 */
@Composable
internal fun ShoutsItem(
    checked: Boolean,
    shapes: ListItemShapes,
    onCheckedChange: (Boolean) -> Unit,
) {
    SwitchItem(
        title = stringResource(R.string.settings_shouts),
        summary = stringResource(R.string.settings_shouts_summary),
        checked = checked,
        shapes = shapes,
        preview = { ShoutsPreview(checked) },
        onCheckedChange = onCheckedChange,
    )
}

/**
 * A sample word as a group shows it: while [shouts] are on, large and italic without a bubble, as the conversation's
 * shout at `displaySmall`'s size; while off, in an incoming bubble. One crossfades into the other on the fast effects
 * spring. Decorative: the summary says it for screen readers.
 */
@Composable
private fun ShoutsPreview(shouts: Boolean) {
    val word = stringResource(R.string.settings_shouts_sample)
    val colors = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = shouts,
        modifier = Modifier.clearAndSetSemantics {},
        transitionSpec = {
            fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) using
                SizeTransform(clip = false) { _, _ -> motion.fastSpatialSpec() }
        },
        label = "shoutsPreview",
    ) { shown ->
        if (shown) {
            Text(
                text = word,
                color = colors.onSurface,
                style =
                    MaterialTheme.experimentalTypography.displaySmallCondensed
                        .copy(fontStyle = FontStyle.Italic)
                        .userContent,
            )
        } else {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.surfaceContainerHigh,
                contentColor = colors.onSurface,
            ) {
                Text(
                    text = word,
                    modifier =
                        Modifier.padding(
                            horizontal = MaterialTheme.spacing.medium,
                            vertical = MaterialTheme.spacing.small,
                        ),
                    style = MaterialTheme.typography.bodyLarge.userContent,
                )
            }
        }
    }
}
