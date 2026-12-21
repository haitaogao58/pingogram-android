package dev.kyralabs.pingogram.core.ui.glass

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardElevation
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.ChipColors
import androidx.compose.material3.ChipElevation
import androidx.compose.material3.ChipShapes
import androidx.compose.material3.FloatingActionButtonElevation
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.ListItem as MaterialListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField as MaterialOutlinedTextField
import androidx.compose.material3.RadioButtonColors
import androidx.compose.material3.SegmentedListItem as MaterialSegmentedListItem
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SelectableChipElevation
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.Text
import androidx.compose.material3.TextField as MaterialTextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.material3.TextFieldLabelScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Stage 3.1 global glass (owner: "所有组件都要用上玻璃…直到所有组件按钮实现
 * 液态玻璃"): Material component names keep their call sites, but every one
 * renders through the liquid-glass pipeline ([liquidGlass] / [GlassButton] /
 * [GlassIconButton] / [GlassSlider] / glass switch), driven by the one
 * [GlassParams] slider set. Import aliases point the old Material names here.
 * Independent-window surfaces (menus/sheets/dialogs) use sampleBackdrop=false
 * translucent fallback at their own central outlets.
 *
 * Sampling contract (bug 13): every wrapper here defaults to
 * sampleBackdrop = false — translucent glass (tint, sheen, highlight rim
 * and the in-page edge, all driven by the same [GlassParams] sliders)
 * with no drawBackdrop lens. These components live in page content, long
 * lists and independent windows, where a lens per button/chip/card was
 * the main 120 Hz cost and, across windows, sampled an undefined
 * backdrop. Real refraction is for the floating layer: hand-placed
 * [GlassButton]/[GlassIconButton]/liquidGlass call sites (bottom bar,
 * folder bar, chat/composer floaters, FABs) keep sampling, and a wrapper
 * call site that genuinely floats can pass sampleBackdrop = true.
 */

@Composable
private fun glassTint(container: Color?, fallback: Color): Color {
    val scheme = MaterialTheme.colorScheme
    if (container == null || container == Color.Unspecified || container.alpha == 0f) return fallback
    // Solid Material containers become translucent glass of the same hue;
    // alpha itself is scaled by the tint slider inside drawGlassSurface.
    return container.copy(alpha = GlassCanonical.PRIMARY_TINT_ALPHA)
}

/**
 * Base alpha of an in-page row/card tint before the tint slider
 * (drawGlassSurface multiplies by tintScale, default 1). Stage 3.9 round 2:
 * lowered from 0.38 — at 0.38 of solid `surface` over the aurora the rows
 * read as grey plastic, nothing like the canonical bar pill
 * ([GlassCanonical.SURFACE_TINT_ALPHA] = 0.05). Rows do not sample the
 * backdrop, so they cannot go as low as the bar: there is no blur under
 * the text, the aurora bands show through unsoftened, and supporting text
 * (onSurfaceVariant) needs the extra separation. 0.15 is 3x the canonical
 * pill, the top of the reviewers' 0.10-0.15 range; the silhouette is
 * carried by the in-page edge, sheen and highlight rim, not the fill.
 * Rollback point: this one constant (rows, cards, progress pill).
 */
internal const val ROW_TINT_ALPHA = 0.15f

/** A caller-supplied [BorderStroke], drawn over the glass surface. */
private fun Modifier.glassBorder(border: BorderStroke?, shape: Shape): Modifier =
    if (border == null) this else border(border, shape)

/**
 * A caller-supplied elevation, honoured as a shadow under the glass.
 * Glass itself is flat and every wrapper defaults elevation to null, so
 * nothing changes unless a call site explicitly asks for elevation —
 * which used to be silently swallowed.
 */
private fun Modifier.glassShadow(elevation: Dp, shape: Shape): Modifier =
    if (elevation > 0.dp) shadow(elevation, shape, clip = false) else this

@Composable
// ButtonElevation.shadowElevation is internal in material3 (CI-verified), so a caller
// elevation cannot be resolved to a shadow here; glass stays flat (wrapper
// defaults are null, so nothing changes unless a call site asks).
private fun ButtonElevation?.shadowDp(enabled: Boolean, interactionSource: MutableInteractionSource?): Dp = 0.dp

@Composable
// CardElevation.shadowElevation is internal in material3 (CI-verified), so a caller
// elevation cannot be resolved to a shadow here; glass stays flat (wrapper
// defaults are null, so nothing changes unless a call site asks).
private fun CardElevation?.shadowDp(enabled: Boolean, interactionSource: MutableInteractionSource?): Dp = 0.dp

@Composable
// ChipElevation.shadowElevation is internal in material3 (CI-verified), so a caller
// elevation cannot be resolved to a shadow here; glass stays flat (wrapper
// defaults are null, so nothing changes unless a call site asks).
private fun ChipElevation?.shadowDp(enabled: Boolean, interactionSource: MutableInteractionSource?): Dp = 0.dp

@Composable
// SelectableChipElevation.shadowElevation is internal in material3 (CI-verified), so a caller
// elevation cannot be resolved to a shadow here; glass stays flat (wrapper
// defaults are null, so nothing changes unless a call site asks).
private fun SelectableChipElevation?.shadowDp(enabled: Boolean, interactionSource: MutableInteractionSource?): Dp = 0.dp

@Composable
// FloatingActionButtonElevation.shadowElevation is internal in material3, so a
// caller elevation cannot be resolved to a shadow here; glass FABs stay flat
// (the wrapper default is null, so nothing changes unless a call site asks).
private fun FloatingActionButtonElevation?.shadowDp(): Dp = 0.dp

@Composable
private fun buttonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    colors: ButtonColors?,
    contentPadding: PaddingValues?,
    shape: Shape,
    sampleBackdrop: Boolean = false,
    border: BorderStroke? = null,
    shadowElevation: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit,
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier.glassShadow(shadowElevation, shape).glassBorder(border, shape),
        enabled = enabled,
        shape = shape,
        tint = glassTint(
            if (enabled) colors?.containerColor else colors?.disabledContainerColor ?: colors?.containerColor,
            GlassCanonical.surfaceTint(MaterialTheme.colorScheme),
        ),
        contentColor = (if (enabled) colors?.contentColor else colors?.disabledContentColor ?: colors?.contentColor)
            ?: Color.Unspecified,
        contentPadding = contentPadding ?: PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        compactSample = true,
        content = content,
    )
}

@Composable
fun GlassMaterialButton(
    onClick: () -> Unit,
    shapes: ButtonShapes? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = GlassRowShape,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = buttonImpl(
    onClick, modifier, enabled, colors, contentPadding, shapes?.shape ?: shape, sampleBackdrop,
    border, elevation.shadowDp(enabled, interactionSource), content,
)

@Composable
fun GlassMaterialFilledTonalButton(
    onClick: () -> Unit,
    shapes: ButtonShapes? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = GlassRowShape,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = buttonImpl(
    onClick, modifier, enabled,
    colors ?: ButtonColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        disabledContainerColor = Color.Transparent,
        disabledContentColor = Color.Unspecified,
    ),
    contentPadding, shapes?.shape ?: shape, sampleBackdrop, border,
    elevation.shadowDp(enabled, interactionSource), content,
)

@Composable
fun GlassMaterialOutlinedButton(
    onClick: () -> Unit,
    shapes: ButtonShapes? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = GlassRowShape,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = buttonImpl(
    onClick, modifier, enabled, colors, contentPadding, shapes?.shape ?: shape, sampleBackdrop,
    border, elevation.shadowDp(enabled, interactionSource), content,
)

@Composable
fun GlassMaterialTextButton(
    onClick: () -> Unit,
    shapes: ButtonShapes? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = GlassRowShape,
    colors: ButtonColors? = null,
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues? = null,
    interactionSource: MutableInteractionSource? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = buttonImpl(
    onClick, modifier, enabled, colors, contentPadding, shapes?.shape ?: shape, sampleBackdrop,
    border, elevation.shadowDp(enabled, interactionSource), content,
)

@Composable
private fun iconButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    colors: IconButtonColors?,
    sampleBackdrop: Boolean = false,
    shape: Shape = CircleShape,
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        size = 42.dp,
        shape = shape,
        tint = glassTint(
            if (enabled) colors?.containerColor else colors?.disabledContainerColor ?: colors?.containerColor,
            GlassCanonical.surfaceTint(MaterialTheme.colorScheme),
        ),
        contentColor = (if (enabled) colors?.contentColor else colors?.disabledContentColor ?: colors?.contentColor)
            ?: Color.Unspecified,
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        compactSample = true,
        content = content,
    )
}

@Composable
fun GlassMaterialIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: IconButtonShapes? = null,
    shape: Shape? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable () -> Unit,
) = iconButtonImpl(onClick, modifier, enabled, colors, sampleBackdrop, shape ?: shapes?.shape ?: CircleShape, content)

@Composable
fun GlassMaterialFilledIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: IconButtonShapes? = null,
    shape: Shape? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable () -> Unit,
) = iconButtonImpl(onClick, modifier, enabled, colors, sampleBackdrop, shape ?: shapes?.shape ?: CircleShape, content)

@Composable
fun GlassMaterialFilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: IconButtonShapes? = null,
    shape: Shape? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable () -> Unit,
) = iconButtonImpl(onClick, modifier, enabled, colors, sampleBackdrop, shape ?: shapes?.shape ?: CircleShape, content)

@Composable
fun GlassMaterialIconToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconToggleButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: IconToggleButtonShapes? = null,
    shape: Shape? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = { onCheckedChange(!checked) },
        modifier = modifier,
        enabled = enabled,
        size = 42.dp,
        shape = shape ?: shapes?.shape ?: CircleShape,
        tint = glassTint(
            if (checked) colors?.checkedContainerColor else colors?.containerColor,
            if (checked) {
                GlassCanonical.selectedTint(MaterialTheme.colorScheme)
            } else {
                GlassCanonical.surfaceTint(MaterialTheme.colorScheme)
            },
        ),
        contentColor = (if (checked) colors?.checkedContentColor else colors?.contentColor) ?: Color.Unspecified,
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        compactSample = true,
        content = content,
    )
}

@Composable
fun GlassMaterialFilledTonalIconToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconToggleButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: IconToggleButtonShapes? = null,
    shape: Shape? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable () -> Unit,
) = GlassMaterialIconToggleButton(
    checked, onCheckedChange, modifier, enabled, colors, interactionSource, shapes, shape, sampleBackdrop, content,
)

@Composable
fun GlassMaterialFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation? = null,
    interactionSource: MutableInteractionSource? = null,
    // A FAB floats over scrolling content: real refraction by default.
    sampleBackdrop: Boolean = true,
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        modifier = modifier.glassShadow(elevation.shadowDp(), shape),
        size = 56.dp,
        shape = shape,
        tint = glassTint(
            if (containerColor == Color.Unspecified) MaterialTheme.colorScheme.primaryContainer else containerColor,
            GlassCanonical.selectedTint(MaterialTheme.colorScheme),
        ),
        contentColor = contentColor,
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        // A FAB refracts by default but is a small floater: half-resolution
        // compact sampling, not the bottom bar's canonical full sample.
        compactSample = true,
        content = content,
    )
}

@Composable
fun GlassMaterialExtendedFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = GlassRowShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation? = null,
    interactionSource: MutableInteractionSource? = null,
    expanded: Boolean = true,
    sampleBackdrop: Boolean = true,
    contentPadding: PaddingValues? = null,
    icon: @Composable () -> Unit = {},
    text: @Composable () -> Unit = {},
    content: @Composable RowScope.() -> Unit = {},
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier.glassShadow(elevation.shadowDp(), shape),
        shape = shape,
        tint = glassTint(
            if (containerColor == Color.Unspecified) MaterialTheme.colorScheme.primaryContainer else containerColor,
            GlassCanonical.selectedTint(MaterialTheme.colorScheme),
        ),
        contentColor = contentColor,
        contentPadding = contentPadding ?: PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        compactSample = true,
    ) {
        icon()
        if (expanded) text()
        content()
    }
}

@Composable
private fun chipImpl(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    selected: Boolean,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
    sampleBackdrop: Boolean = false,
    shape: Shape = RoundedCornerShape(50),
    containerColor: Color? = null,
    contentColor: Color? = null,
    border: BorderStroke? = null,
    shadowElevation: Dp = 0.dp,
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier.glassShadow(shadowElevation, shape).glassBorder(border, shape),
        enabled = enabled,
        shape = shape,
        tint = glassTint(
            containerColor,
            if (selected) {
                GlassCanonical.selectedTint(MaterialTheme.colorScheme)
            } else {
                GlassCanonical.surfaceTint(MaterialTheme.colorScheme)
            },
        ),
        contentColor = contentColor ?: Color.Unspecified,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        sampleBackdrop = sampleBackdrop,
        edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
        compactSample = true,
    ) {
        leadingIcon?.invoke()
        label()
        trailingIcon?.invoke()
    }
}

@Composable
fun GlassMaterialAssistChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(50),
    colors: ChipColors? = null,
    elevation: ChipElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: ChipShapes? = null,
    sampleBackdrop: Boolean = false,
) = chipImpl(
    onClick, label, modifier, enabled, false, leadingIcon, trailingIcon, sampleBackdrop,
    shapes?.shape ?: shape, colors?.containerColor, colors?.labelColor, border,
    elevation.shadowDp(enabled, interactionSource),
)

@Composable
fun GlassMaterialSuggestionChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(50),
    colors: ChipColors? = null,
    elevation: ChipElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: ChipShapes? = null,
    sampleBackdrop: Boolean = false,
) = chipImpl(
    onClick, label, modifier, enabled, false, icon, null, sampleBackdrop,
    shapes?.shape ?: shape, colors?.containerColor, colors?.labelColor, border,
    elevation.shadowDp(enabled, interactionSource),
)

@Composable
fun GlassMaterialFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(50),
    colors: SelectableChipColors? = null,
    elevation: SelectableChipElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: ChipShapes? = null,
    sampleBackdrop: Boolean = false,
) = chipImpl(
    onClick, label, modifier, enabled, selected, leadingIcon, trailingIcon, sampleBackdrop,
    shapes?.shape ?: shape,
    if (selected) colors?.selectedContainerColor else colors?.containerColor,
    if (selected) colors?.selectedLabelColor else colors?.labelColor,
    border, elevation.shadowDp(enabled, interactionSource),
)

@Composable
fun GlassMaterialInputChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    avatar: (@Composable () -> Unit)? = null,
    shape: Shape = RoundedCornerShape(50),
    colors: SelectableChipColors? = null,
    elevation: SelectableChipElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: ChipShapes? = null,
    sampleBackdrop: Boolean = false,
) = chipImpl(
    onClick, label, modifier, enabled, selected, avatar ?: leadingIcon, trailingIcon, sampleBackdrop,
    shapes?.shape ?: shape,
    if (selected) colors?.selectedContainerColor else colors?.containerColor,
    if (selected) colors?.selectedLabelColor else colors?.labelColor,
    border, elevation.shadowDp(enabled, interactionSource),
)

@Composable
fun GlassMaterialCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: CheckboxColors? = null,
    interactionSource: MutableInteractionSource? = null,
    sampleBackdrop: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(24.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(7.dp))
            .liquidGlass(
                shape = RoundedCornerShape(7.dp),
                tint = glassTint(
                    if (checked) colors?.checkedBoxColor else colors?.uncheckedBoxColor,
                    if (checked) {
                        scheme.primary.copy(alpha = GlassCanonical.PRIMARY_TINT_ALPHA)
                    } else {
                        GlassCanonical.surfaceTint(scheme)
                    },
                ),
                sampleBackdrop = sampleBackdrop,
                edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
                compactSample = true,
            )
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = Role.Checkbox,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Text(
                "✓",
                color = colors?.checkedCheckmarkColor?.takeIf { it != Color.Unspecified } ?: scheme.onPrimary,
            )
        }
    }
}

@Composable
fun GlassMaterialRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: RadioButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    sampleBackdrop: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(24.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .liquidGlass(
                shape = CircleShape,
                tint = glassTint(
                    if (selected) colors?.selectedColor else colors?.unselectedColor,
                    if (selected) {
                        scheme.primary.copy(alpha = GlassCanonical.PRIMARY_TINT_ALPHA)
                    } else {
                        GlassCanonical.surfaceTint(scheme)
                    },
                ),
                sampleBackdrop = sampleBackdrop,
                edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
                compactSample = true,
            )
            .then(
                if (onClick != null) {
                    Modifier.selectable(
                        selected = selected,
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            // The inner dot is a plain disc, not a second glass surface.
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(scheme.onPrimary.copy(alpha = 0.9f)),
            )
        }
    }
}

/**
 * Glass switch (stage 3.9 round 2): the old body was a bare miuix
 * (HyperOS) switch — opaque solid track, no [GlassParams] sliders, and
 * [thumbContent]/[colors]/[interactionSource] silently swallowed, the
 * one control that bypassed the glass pipeline entirely. It now renders
 * like the glass checkbox/radio in this file: a translucent glass track
 * (primary tint when on, canonical surface tint when off, in-page edge,
 * sheen/highlight from the sliders) with a pale glass thumb that slides
 * on the Q-elastic spring. No backdrop sampling by default, so a list of
 * switches costs rects, not lenses, and there is no second glass layer
 * stacked under an opaque track. A null [onCheckedChange] is decorative
 * (the surrounding row toggles), matching the Material contract, but the
 * switch state is still announced. Note the app's live switch outlet is
 * CheckSwitch (core/ui/component), which still renders miuix directly;
 * this wrapper had no call sites. Rollback: restore the miuix body.
 */
@Composable
fun GlassMaterialSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors? = null,
    interactionSource: MutableInteractionSource? = null,
    sampleBackdrop: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(dampingRatio = GlassSprings.popDamping, stiffness = 500f),
        label = "glassSwitchThumb",
    )
    Box(
        modifier = modifier
            .size(width = 52.dp, height = 32.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(50))
            .liquidGlass(
                shape = RoundedCornerShape(50),
                tint = glassTint(
                    when {
                        !enabled && checked -> colors?.disabledCheckedTrackColor
                        !enabled -> colors?.disabledUncheckedTrackColor
                        checked -> colors?.checkedTrackColor
                        else -> colors?.uncheckedTrackColor
                    },
                    if (checked) {
                        scheme.primary.copy(alpha = GlassCanonical.PRIMARY_TINT_ALPHA)
                    } else {
                        GlassCanonical.surfaceTint(scheme)
                    },
                ),
                sampleBackdrop = sampleBackdrop,
                edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
                compactSample = true,
            )
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onCheckedChange,
                    )
                } else {
                    Modifier.semantics {
                        role = Role.Switch
                        toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                    }
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = thumbOffset)
                .size(28.dp)
                .clip(CircleShape)
                .liquidGlass(
                    shape = CircleShape,
                    // The thumb stays near-opaque (it is the piece the
                    // finger reads), so a caller thumb color keeps its
                    // hue with an alpha floor instead of glassTint's cap.
                    tint = when {
                        !enabled && checked -> colors?.disabledCheckedThumbColor
                        !enabled -> colors?.disabledUncheckedThumbColor
                        checked -> colors?.checkedThumbColor
                        else -> colors?.uncheckedThumbColor
                    }?.takeIf { it != Color.Unspecified && it.alpha > 0f }
                        ?.let { it.copy(alpha = maxOf(it.alpha, 0.85f)) }
                        ?: Color.White.copy(alpha = 0.85f),
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                ),
            contentAlignment = Alignment.Center,
        ) {
            thumbContent?.invoke()
        }
    }
}

@Composable
fun GlassMaterialSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors? = null,
    interactionSource: MutableInteractionSource? = null,
    thumb: (@Composable () -> Unit)? = null,
    track: (@Composable () -> Unit)? = null,
) {
    // A caller that supplied its own colors/thumb/track/interactionSource
    // gets the Material mechanics with exactly those, instead of having
    // them silently swallowed by the glass slider (which takes none).
    if (colors != null || thumb != null || track != null || interactionSource != null) {
        val source = interactionSource ?: remember { MutableInteractionSource() }
        val resolvedColors = colors ?: androidx.compose.material3.SliderDefaults.colors()
        if (thumb == null && track == null) {
            androidx.compose.material3.Slider(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier,
                enabled = enabled,
                valueRange = valueRange,
                steps = steps,
                onValueChangeFinished = onValueChangeFinished,
                colors = resolvedColors,
                interactionSource = source,
            )
        } else {
            // The value overload has no thumb/track slots; the SliderState
            // overload does. The state follows the caller's value while the
            // finger does not hold it (same pattern as the export sliders).
            val sliderState = remember { androidx.compose.material3.SliderState(value, steps, valueRange) }
            androidx.compose.runtime.LaunchedEffect(value) {
                if (!sliderState.isDragging) sliderState.value = value
            }
            androidx.compose.material3.Slider(
                state = sliderState,
                onValueChange = { v ->
                    sliderState.value = v
                    onValueChange(v)
                },
                modifier = modifier,
                enabled = enabled,
                onValueChangeFinished = onValueChangeFinished,
                colors = resolvedColors,
                interactionSource = source,
                thumb = {
                    if (thumb != null) {
                        thumb()
                    } else {
                        Box(
                            Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .liquidGlass(
                                    shape = CircleShape,
                                    tint = GlassCanonical.selectedTint(MaterialTheme.colorScheme),
                                    sampleBackdrop = false,
                                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                                ),
                        )
                    }
                },
                track = { st ->
                    if (track != null) track() else androidx.compose.material3.SliderDefaults.Track(sliderState = st)
                },
            )
        }
        return
    }
    GlassSlider(
        value = value,
        valueRange = valueRange,
        onValueChange = { v ->
            if (steps > 0) {
                val step = (valueRange.endInclusive - valueRange.start) / (steps + 1)
                val snapped = valueRange.start + kotlin.math.round((v - valueRange.start) / step) * step
                onValueChange(snapped.coerceIn(valueRange.start, valueRange.endInclusive))
            } else {
                onValueChange(v)
            }
        },
        onValueChangeFinished = { onValueChangeFinished?.invoke() },
        // Disabled used to be alpha-only: the glass slider's gesture loop
        // still dragged and persisted values. Consume touches instead.
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (enabled) {
                    Modifier
                } else {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        }
                    }
                },
            ),
    )
}

@Composable
fun GlassMaterialCard(
    modifier: Modifier = Modifier,
    shape: Shape = GlassRowShape,
    colors: CardColors? = null,
    elevation: CardElevation? = null,
    border: BorderStroke? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    androidx.compose.runtime.CompositionLocalProvider(
        LocalContentColor provides (colors?.contentColor?.takeIf { it != Color.Unspecified }
            ?: LocalContentColor.current),
    ) {
        Column(
            modifier = modifier
                .glassShadow(elevation.shadowDp(enabled = true, interactionSource = null), shape)
                .clip(shape)
                .liquidGlass(
                    shape = shape,
                    tint = glassTint(
                        colors?.containerColor,
                        MaterialTheme.colorScheme.surface.copy(alpha = ROW_TINT_ALPHA),
                    ),
                    sampleBackdrop = sampleBackdrop,
                    edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
                    compactSample = true,
                )
                .glassBorder(border, shape),
            content = content,
        )
    }
}

@Composable
fun GlassMaterialCard(
    onClick: () -> Unit,
    shapes: ButtonShapes? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = GlassRowShape,
    colors: CardColors? = null,
    elevation: CardElevation? = null,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    sampleBackdrop: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val resolvedShape = shapes?.shape ?: shape
    androidx.compose.runtime.CompositionLocalProvider(
        LocalContentColor provides (
            (if (enabled) colors?.contentColor else colors?.disabledContentColor ?: colors?.contentColor)
                ?.takeIf { it != Color.Unspecified } ?: LocalContentColor.current
            ),
    ) {
        Column(
            modifier = modifier
                .glassShadow(elevation.shadowDp(enabled, interactionSource), resolvedShape)
                .clip(resolvedShape)
                .liquidGlass(
                    shape = resolvedShape,
                    tint = glassTint(
                        if (enabled) {
                            colors?.containerColor
                        } else {
                            colors?.disabledContainerColor ?: colors?.containerColor
                        },
                        MaterialTheme.colorScheme.surface.copy(alpha = ROW_TINT_ALPHA),
                    ),
                    sampleBackdrop = sampleBackdrop,
                    edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
                    compactSample = true,
                )
                .glassBorder(border, resolvedShape)
                // Stage 3.9 round 2: this was toggleable(value = false),
                // which announced a switch-like toggle that is always off
                // and flipped on every tap. A card that runs an action is
                // a button: clickable, with the caller's interactionSource.
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
            content = content,
        )
    }
}

@Composable
internal fun Modifier.glassRow(shape: Shape = GlassRowShape, containerColor: Color? = null): Modifier =
    // Stage 3.2 performance: rows are full-width and many on screen while
    // scrolling, so each one running the drawBackdrop lens was a main
    // scroll-jank cost. Rows use the cheap translucent fallback instead
    // (same tint, sheen and highlight rim, same GlassParams sliders, no
    // backdrop sampling, hence no chromatic-dispersion cost either); only
    // floating controls refract for real. The tint alpha is
    // [ROW_TINT_ALPHA] (stage 3.9 round 2, was 0.38 grey plastic); a
    // caller container color keeps its hue at that alpha instead of being
    // replaced by plain surface.
    clip(shape).liquidGlass(
        shape = shape,
        tint = containerColor
            ?.takeIf { it != Color.Unspecified && it.alpha > 0f }
            ?.copy(alpha = ROW_TINT_ALPHA)
            ?: MaterialTheme.colorScheme.surface.copy(alpha = ROW_TINT_ALPHA),
        sampleBackdrop = false,
        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
    )

@Composable
fun GlassMaterialListItem(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    shapes: ListItemShapes = ListItemDefaults.shapes(),
    colors: ListItemColors = ListItemDefaults.colors(),
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
    content: @Composable () -> Unit,
) {
    MaterialListItem(
        modifier = modifier.glassRow(containerColor = colors.containerColor),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        verticalAlignment = verticalAlignment,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        colors = colors.copy(containerColor = Color.Transparent),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun GlassMaterialListItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    shapes: ListItemShapes = ListItemDefaults.shapes(),
    colors: ListItemColors = ListItemDefaults.colors(),
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    MaterialListItem(
        onClick = onClick,
        modifier = modifier.glassRow(containerColor = colors.containerColor),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        verticalAlignment = verticalAlignment,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        colors = colors.copy(containerColor = Color.Transparent),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun GlassMaterialListItem(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    shapes: ListItemShapes = ListItemDefaults.shapes(),
    colors: ListItemColors = ListItemDefaults.colors(),
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    MaterialListItem(
        selected = selected,
        onClick = onClick,
        modifier = modifier.glassRow(containerColor = colors.containerColor),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        verticalAlignment = verticalAlignment,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        colors = colors.copy(
            containerColor = Color.Transparent,
            selectedContainerColor = colors.selectedContainerColor
                .takeIf { it != Color.Unspecified && it.alpha > 0f }
                ?.copy(alpha = 0.35f)
                ?: MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
        ),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun GlassMaterialListItem(
    headlineContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.colors(),
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
) = GlassMaterialListItem(
    // Tonal elevation is replaced by the glass row tint; an explicit
    // shadow elevation is honoured as a shadow under the row.
    modifier = modifier.glassShadow(shadowElevation, GlassRowShape),
    leadingContent = leadingContent,
    trailingContent = trailingContent,
    overlineContent = overlineContent,
    supportingContent = supportingContent,
    colors = colors,
    contentPadding = contentPadding,
    content = headlineContent,
)

@Composable
fun GlassMaterialSegmentedListItem(
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.segmentedColors(),
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    content: @Composable () -> Unit,
) {
    MaterialSegmentedListItem(
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.glassRow(containerColor = colors.containerColor),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun GlassMaterialSegmentedListItem(
    onClick: () -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.segmentedColors(),
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    MaterialSegmentedListItem(
        onClick = onClick,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.glassRow(containerColor = colors.containerColor),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        verticalAlignment = verticalAlignment,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        content = content,
    )
}

@Composable
fun GlassMaterialSegmentedListItem(
    selected: Boolean,
    onClick: () -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    colors: ListItemColors = ListItemDefaults.segmentedColors(),
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    MaterialSegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.glassRow(containerColor = colors.containerColor),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        colors = colors.copy(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            selectedContainerColor = colors.selectedContainerColor
                .takeIf { it != Color.Unspecified && it.alpha > 0f }
                ?.copy(alpha = 0.35f)
                ?: MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
        ),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        verticalAlignment = verticalAlignment,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        content = content,
    )
}

@Composable
internal fun transparentFieldColors(colors: TextFieldColors?): TextFieldColors {
    val base = colors ?: TextFieldDefaults.colors()
    return base.copy(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        errorContainerColor = Color.Transparent,
    )
}

@Composable
fun GlassMaterialTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = GlassRowShape,
    colors: TextFieldColors? = null,
    contentPadding: PaddingValues = TextFieldDefaults.contentPaddingWithLabel(),
) {
    MaterialTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.glassRow(shape = shape),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        interactionSource = interactionSource,
        shape = shape,
        colors = transparentFieldColors(colors),
        // contentPadding is not forwarded: the value-based Material
        // overload has no such parameter (only the state overload does).
    )
}

@Composable
fun GlassMaterialTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = GlassRowShape,
    colors: TextFieldColors? = null,
    contentPadding: PaddingValues = TextFieldDefaults.contentPaddingWithLabel(),
) {
    MaterialTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.glassRow(shape = shape),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        interactionSource = interactionSource,
        shape = shape,
        colors = transparentFieldColors(colors),
        // contentPadding is not forwarded: the value-based Material
        // overload has no such parameter (only the state overload does).
    )
}

@Composable
fun GlassMaterialOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = GlassRowShape,
    colors: TextFieldColors? = null,
    contentPadding: PaddingValues = TextFieldDefaults.contentPaddingWithLabel(),
) {
    MaterialOutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.glassRow(shape = shape),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        interactionSource = interactionSource,
        shape = shape,
        colors = transparentFieldColors(colors),
        // contentPadding is not forwarded: the value-based Material
        // overload has no such parameter (only the state overload does).
    )
}

@Composable
fun GlassMaterialListItem(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    overlineContent: (@Composable () -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    shapes: ListItemShapes = ListItemDefaults.shapes(),
    colors: ListItemColors = ListItemDefaults.colors(),
    contentPadding: PaddingValues = ListItemDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    MaterialListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.glassRow(containerColor = colors.containerColor),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        verticalAlignment = verticalAlignment,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        colors = colors.copy(
            containerColor = Color.Transparent,
            selectedContainerColor = colors.selectedContainerColor
                .takeIf { it != Color.Unspecified && it.alpha > 0f }
                ?.copy(alpha = 0.35f)
                ?: MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
        ),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun GlassMaterialTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default,
    labelPosition: TextFieldLabelPosition = TextFieldLabelPosition.Attached(),
    label: (@Composable TextFieldLabelScope.() -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    inputTransformation: InputTransformation? = null,
    outputTransformation: OutputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.Default,
    onTextLayout: (Density.(() -> TextLayoutResult?) -> Unit)? = null,
    scrollState: ScrollState = ScrollState(0),
    shape: Shape = GlassRowShape,
    colors: TextFieldColors? = null,
    contentPadding: PaddingValues = TextFieldDefaults.contentPaddingWithLabel(),
    interactionSource: MutableInteractionSource? = null,
) {
    MaterialTextField(
        state = state,
        modifier = modifier.glassRow(shape = shape),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        labelPosition = labelPosition,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        inputTransformation = inputTransformation,
        outputTransformation = outputTransformation,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        lineLimits = lineLimits,
        onTextLayout = onTextLayout,
        scrollState = scrollState,
        shape = shape,
        colors = transparentFieldColors(colors),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    )
}

@Composable
fun GlassMaterialOutlinedTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle.Default,
    labelPosition: TextFieldLabelPosition = TextFieldLabelPosition.Attached(),
    label: (@Composable TextFieldLabelScope.() -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    inputTransformation: InputTransformation? = null,
    outputTransformation: OutputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.Default,
    onTextLayout: (Density.(() -> TextLayoutResult?) -> Unit)? = null,
    scrollState: ScrollState = ScrollState(0),
    shape: Shape = GlassRowShape,
    colors: TextFieldColors? = null,
    contentPadding: PaddingValues = TextFieldDefaults.contentPaddingWithLabel(),
    interactionSource: MutableInteractionSource? = null,
) {
    MaterialOutlinedTextField(
        state = state,
        modifier = modifier.glassRow(shape = shape),
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        labelPosition = labelPosition,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        inputTransformation = inputTransformation,
        outputTransformation = outputTransformation,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        lineLimits = lineLimits,
        onTextLayout = onTextLayout,
        scrollState = scrollState,
        shape = shape,
        colors = transparentFieldColors(colors),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    )
}

@Composable
fun GlassMaterialSlider(
    state: androidx.compose.material3.SliderState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChange: ((Float) -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors? = null,
    interactionSource: MutableInteractionSource? = null,
    thumb: (@Composable (androidx.compose.material3.SliderState) -> Unit)? = null,
    track: (@Composable (androidx.compose.material3.SliderState) -> Unit)? = null,
) {
    // SliderState keeps its range internal, so the state overload rides the
    // Material slider mechanics with a glass thumb and translucent track,
    // tinted from the same GlassParams-driven palette.
    val scheme = MaterialTheme.colorScheme
    androidx.compose.material3.Slider(
        state = state,
        modifier = modifier.alpha(if (enabled) 1f else 0.45f),
        enabled = enabled,
        onValueChange = { v -> if (onValueChange != null) onValueChange(v) else state.value = v },
        onValueChangeFinished = onValueChangeFinished,
        colors = colors ?: androidx.compose.material3.SliderDefaults.colors(
            thumbColor = Color.Transparent,
            activeTrackColor = scheme.primary.copy(alpha = 0.85f),
            inactiveTrackColor = scheme.surfaceVariant.copy(alpha = 0.45f),
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
        ),
        interactionSource = interactionSource ?: remember { MutableInteractionSource() },
        thumb = { st -> thumb?.invoke(st) ?: run {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .liquidGlass(
                        shape = CircleShape,
                        tint = GlassCanonical.selectedTint(scheme),
                        sampleBackdrop = false,
                        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                    ),
            )
        } },
        track = { st -> if (track != null) track(st) else androidx.compose.material3.SliderDefaults.Track(sliderState = st) },
    )
}
