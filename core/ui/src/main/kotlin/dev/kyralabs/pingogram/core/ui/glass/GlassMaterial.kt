package dev.kyralabs.pingogram.core.ui.glass

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.IconToggleButtonShapes
import androidx.compose.material3.ListItem as MaterialListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField as MaterialOutlinedTextField
import androidx.compose.material3.RadioButtonColors
import androidx.compose.material3.SegmentedListItem as MaterialSegmentedListItem
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.SelectableChipElevation
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.TextField as MaterialTextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.material3.TextFieldLabelScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.R
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch

/**
 * Stage 3.1 global glass (owner: "所有组件都要用上玻璃…直到所有组件按钮实现
 * 液态玻璃"): Material component names keep their call sites, but every one
 * renders through the liquid-glass pipeline ([canonicalGlass] / [GlassButton] /
 * [GlassIconButton] / [GlassSlider] / miuix switch), driven by the one
 * [GlassParams] slider set. Import aliases point the old Material names here.
 * Independent-window surfaces (menus/sheets/dialogs) use the
 * GlassSampling.Fallback translucent tier at their own central outlets.
 * Stage 4.2b: Material container colours are classified onto GlassTint
 * roles (glassTintRole) — no raw colour or alpha reaches the glass.
 */

@Composable
private fun glassTint(container: Color?, fallback: GlassTint): GlassTint =
    // Solid Material containers become the translucent glass role of the
    // same hue (stage 4.2b classification; alpha is the role's recipe).
    glassTintRole(container, MaterialTheme.colorScheme, fallback)

@Composable
private fun buttonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    colors: ButtonColors?,
    contentPadding: PaddingValues?,
    shape: Shape,
    content: @Composable RowScope.() -> Unit,
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        tint = glassTint(colors?.containerColor, GlassTint.Surface),
        contentColor = colors?.contentColor ?: Color.Unspecified,
        contentPadding = contentPadding ?: PaddingValues(horizontal = 18.dp, vertical = 10.dp),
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
    content: @Composable RowScope.() -> Unit,
) = buttonImpl(onClick, modifier, enabled, colors, contentPadding, shape, content)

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
    content: @Composable RowScope.() -> Unit,
) = buttonImpl(
    onClick, modifier, enabled,
    colors ?: ButtonColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        disabledContainerColor = Color.Transparent,
        disabledContentColor = Color.Unspecified,
    ),
    contentPadding, shape, content,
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
    content: @Composable RowScope.() -> Unit,
) = buttonImpl(onClick, modifier, enabled, colors, contentPadding, shape, content)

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
    content: @Composable RowScope.() -> Unit,
) = buttonImpl(onClick, modifier, enabled, colors, contentPadding, shape, content)

@Composable
private fun iconButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    colors: IconButtonColors?,
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        size = 42.dp,
        tint = glassTint(colors?.containerColor, GlassTint.Surface),
        contentColor = colors?.contentColor ?: Color.Unspecified,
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
    content: @Composable () -> Unit,
) = iconButtonImpl(onClick, modifier, enabled, colors, content)

@Composable
fun GlassMaterialFilledIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: IconButtonShapes? = null,
    shape: Shape? = null,
    content: @Composable () -> Unit,
) = iconButtonImpl(onClick, modifier, enabled, colors, content)

@Composable
fun GlassMaterialFilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors? = null,
    interactionSource: MutableInteractionSource? = null,
    shapes: IconButtonShapes? = null,
    shape: Shape? = null,
    content: @Composable () -> Unit,
) = iconButtonImpl(onClick, modifier, enabled, colors, content)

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
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = { onCheckedChange(!checked) },
        modifier = modifier,
        enabled = enabled,
        size = 42.dp,
        tint = if (checked) { GlassTint.Selected } else { GlassTint.Surface },
        contentColor = (if (checked) colors?.checkedContentColor else colors?.contentColor) ?: Color.Unspecified,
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
    content: @Composable () -> Unit,
) = GlassMaterialIconToggleButton(checked, onCheckedChange, modifier, enabled, colors, interactionSource, shapes, shape, content)

@Composable
fun GlassMaterialFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    elevation: FloatingActionButtonElevation? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        modifier = modifier,
        size = 56.dp,
        shape = shape,
        tint = glassTint(
            if (containerColor == Color.Unspecified) MaterialTheme.colorScheme.primaryContainer else containerColor,
            GlassTint.PrimaryContainerStrong,
        ),
        contentColor = contentColor,
        // A FAB floats over scrolling content: Half tier (stage 4.2b).
        sampling = GlassSampling.Half,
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
    icon: @Composable () -> Unit = {},
    text: @Composable () -> Unit = {},
    content: @Composable RowScope.() -> Unit = {},
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier,
        shape = shape,
        tint = glassTint(
            if (containerColor == Color.Unspecified) MaterialTheme.colorScheme.primaryContainer else containerColor,
            GlassTint.PrimaryContainerStrong,
        ),
        contentColor = contentColor,
        sampling = GlassSampling.Half,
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
) {
    GlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        tint = if (selected) { GlassTint.Selected } else { GlassTint.Surface },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        // Stage 5.8 (owner: 全仓遍历假玻璃): chips refract for real at
        // Half; in a modal window glassBody forces the fallback tier.
        sampling = GlassSampling.Half,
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
) = chipImpl(onClick, label, modifier, enabled, false, leadingIcon, trailingIcon)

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
) = chipImpl(onClick, label, modifier, enabled, false, icon, null)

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
) = chipImpl(onClick, label, modifier, enabled, selected, leadingIcon, trailingIcon)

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
) = chipImpl(onClick, label, modifier, enabled, selected, avatar ?: leadingIcon, trailingIcon)

@Composable
fun GlassMaterialCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: CheckboxColors? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val scheme = MaterialTheme.colorScheme
    // Stage 4.1: a 24 dp control must not refract — the 28 dp lens on a
    // 24 dp box fringed rainbow at the edge and washed the ring white
    // (owner screenshot). Fallback glass plus a smooth explicit ring:
    // outline while unchecked, primary while checked.
    Box(
        modifier = modifier
            .size(24.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(7.dp))
            .canonicalGlass(
                shape = RoundedCornerShape(7.dp),
                tint = if (checked) { GlassTint.Primary } else { GlassTint.Surface },
                sampling = GlassSampling.Fallback,
            )
            .border(
                width = 2.dp,
                color = if (checked) scheme.primary else scheme.outline.copy(alpha = 0.75f),
                shape = RoundedCornerShape(7.dp),
            )
            .then(
                if (onCheckedChange != null) {
                    Modifier.toggleable(
                        value = checked,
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
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier = Modifier.size(16.dp),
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
) {
    val scheme = MaterialTheme.colorScheme
    // Stage 4.1: as the checkbox — no refraction on a 24 dp circle (the
    // lens fringed and the unselected ring washed white, owner
    // screenshot). A smooth explicit ring instead: outline while
    // unselected, primary with a solid dot while selected.
    Box(
        modifier = modifier
            .size(24.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .canonicalGlass(
                shape = CircleShape,
                tint = if (selected) { GlassTint.Primary } else { GlassTint.Surface },
                sampling = GlassSampling.Fallback,
            )
            .border(
                width = 2.dp,
                color = if (selected) scheme.primary else scheme.outline.copy(alpha = 0.75f),
                shape = CircleShape,
            )
            .then(
                if (onClick != null) {
                    Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
            )
        }
    }
}

@Composable
fun GlassMaterialSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    MiuixSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, enabled = enabled)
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
        modifier = modifier.alpha(if (enabled) 1f else 0.45f),
    )
}

@Composable
fun GlassMaterialCard(
    modifier: Modifier = Modifier,
    shape: Shape = GlassRowShape,
    colors: CardColors? = null,
    elevation: CardElevation? = null,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(shape)
            .canonicalGlass(
                shape = shape,
                tint = glassTint(colors?.containerColor, GlassTint.Row),
                // Stage 5.8: cards refract the wallpaper at Half like
                // rows; modal windows force fallback in glassBody.
                sampling = GlassSampling.Half,
            ),
        content = content,
    )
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
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(shape)
            .canonicalGlass(
                shape = shape,
                tint = glassTint(colors?.containerColor, GlassTint.Row),
                sampling = GlassSampling.Half,
            )
            .then(
                Modifier.toggleable(value = false, enabled = enabled, role = Role.Button, onValueChange = { onClick() }),
            ),
        content = content,
    )
}

@Composable
internal fun Modifier.glassRow(
    // Stage 5.5 (owner: settings rows were flat while the account card was glass):
    // rows default to the chat-row tier — ChatRow tint, Half true refraction of the
    // global wallpaper backdrop. Inside a modal window glassBody forces Fallback.
    tint: GlassTint = GlassTint.ChatRow,
    sampling: GlassSampling = GlassSampling.Half,
): Modifier =
    // Stage 3.2 performance: rows are full-width and many on screen while
    // scrolling, so each one running the drawBackdrop lens was a main
    // scroll-jank cost. Rows use the cheap translucent fallback instead
    // (same tint, sheen and highlight rim, same GlassParams sliders, no
    // backdrop sampling); only floating controls refract for real.
    // Stage 4.3 exception (owner: every conversation row liquid glass
    // like the floating bar): the chat-list rows opt into Half-tier
    // true refraction of the static aurora backdrop (LocalGlassBackdrop
    // there is the background recording, not the list recording the
    // rows sit in, so no self-sampling). Half resolution per axis is
    // the scroll budget; never Full per row.
    clip(GlassRowShape).canonicalGlass(
        shape = GlassRowShape,
        tint = tint,
        sampling = sampling,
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    MaterialListItem(
        modifier = modifier.glassRow(glassTint, glassSampling),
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    MaterialListItem(
        onClick = onClick,
        modifier = modifier.glassRow(glassTint, glassSampling),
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    MaterialListItem(
        selected = selected,
        onClick = onClick,
        modifier = modifier.glassRow(if (selected) GlassTint.Selected else glassTint, glassSampling),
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
            // Stage 6.7: no flat selected overlay over the glass —
            // in dark theme it read as a solid grey plate. The
            // selected state is the Selected glass tint itself.
            selectedContainerColor = Color.Transparent,
        ),
        contentPadding = contentPadding,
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
) = GlassMaterialListItem(
    modifier = modifier,
    leadingContent = leadingContent,
    trailingContent = trailingContent,
    overlineContent = overlineContent,
    supportingContent = supportingContent,
    colors = colors,
    contentPadding = contentPadding,
    glassTint = glassTint,
    glassSampling = glassSampling,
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
    glassTint: GlassTint = GlassTint.ChatRow,
    glassSampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    MaterialSegmentedListItem(
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.glassRow(glassTint, glassSampling),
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
    glassTint: GlassTint = GlassTint.ChatRow,
    glassSampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    MaterialSegmentedListItem(
        onClick = onClick,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.glassRow(glassTint, glassSampling),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        colors = colors.copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        verticalAlignment = verticalAlignment,
        // Stage 7.9: onLongClick was declared but never forwarded, so every
        // long press on a segmented row (member menu, copy phone, shared
        // media) was silently dropped.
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
    glassTint: GlassTint = GlassTint.ChatRow,
    glassSampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    MaterialSegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        modifier = modifier.glassRow(if (selected) GlassTint.Selected else glassTint, glassSampling),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        colors = colors.copy(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            // Stage 6.7: no flat selected overlay over the glass —
            // in dark theme it read as a solid grey plate. The
            // selected state is the Selected glass tint itself.
            selectedContainerColor = Color.Transparent,
        ),
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        verticalAlignment = verticalAlignment,
        // Stage 7.9: onLongClick was declared but never forwarded, so every
        // long press on a segmented row (member menu, copy phone, shared
        // media) was silently dropped.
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
) {
    MaterialTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.glassRow(glassTint, glassSampling),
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
        shape = shape,
        colors = transparentFieldColors(colors),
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
) {
    MaterialTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.glassRow(glassTint, glassSampling),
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
        shape = shape,
        colors = transparentFieldColors(colors),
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
) {
    MaterialOutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.glassRow(glassTint, glassSampling),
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
        shape = shape,
        colors = transparentFieldColors(colors),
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    MaterialListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier.glassRow(if (checked) GlassTint.Selected else glassTint, glassSampling),
        enabled = enabled,
        leadingContent = leadingContent,
        trailingContent = trailingContent,
        overlineContent = overlineContent,
        supportingContent = supportingContent,
        verticalAlignment = verticalAlignment,
        shapes = shapes.copy(shape = GlassRowShape, pressedShape = GlassRowShape, selectedShape = GlassRowShape),
        colors = colors.copy(
            containerColor = Color.Transparent,
            // Stage 6.7: no flat selected overlay over the glass —
            // in dark theme it read as a solid grey plate. The
            // selected state is the Selected glass tint itself.
            selectedContainerColor = Color.Transparent,
        ),
        contentPadding = contentPadding,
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
) {
    MaterialTextField(
        state = state,
        modifier = modifier.glassRow(glassTint, glassSampling),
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
    glassTint: GlassTint = GlassTint.Row,
    glassSampling: GlassSampling = GlassSampling.Half,
) {
    MaterialOutlinedTextField(
        state = state,
        modifier = modifier.glassRow(glassTint, glassSampling),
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
    )
}

@Composable
fun GlassMaterialSlider(
    state: androidx.compose.material3.SliderState,
    // SliderState keeps its range internal in material3 1.5, so callers
    // whose state range is not 0f..1f pass it here for the track fill.
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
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
        colors = androidx.compose.material3.SliderDefaults.colors(
            thumbColor = Color.Transparent,
            activeTrackColor = scheme.primary.copy(alpha = 0.85f),
            inactiveTrackColor = scheme.surfaceVariant.copy(alpha = 0.45f),
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
        ),
        thumb = { st -> thumb?.invoke(st) ?: run {
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .canonicalGlass(shape = CircleShape, tint = GlassTint.Selected, sampling = GlassSampling.Fallback),
            )
        } },
        track = { st ->
            if (track != null) {
                track(st)
            } else {
                // Stage 9.4: the track itself is a canonical-glass
                // capsule with the glowing fill inside, the same look
                // as GlassSlider/GlassProgressBar, instead of the flat
                // Material track. Material still owns the mechanics
                // (drag, steps, accessibility); only the drawing is
                // glass. The thumb above is already a glass disc.
                // Stage 9.5: the fill is painted in the draw phase
                // (reading st.value there), not laid out by fraction
                // in composition — a drag or a playback tick must not
                // re-lay-out the track or the page around it.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(50))
                        .canonicalGlass(shape = RoundedCornerShape(50), sampling = GlassSampling.Fallback)
                        .drawWithContent {
                            drawContent()
                            val span = (valueRange.endInclusive - valueRange.start)
                                .takeIf { it > 0f } ?: 1f
                            val fraction =
                                ((st.value - valueRange.start) / span).coerceIn(0f, 1f)
                            if (fraction > 0f) {
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        listOf(
                                            scheme.primary.copy(alpha = 0.85f),
                                            scheme.primary.copy(alpha = 0.95f),
                                        ),
                                    ),
                                    size = androidx.compose.ui.geometry.Size(
                                        size.width * fraction,
                                        size.height,
                                    ),
                                )
                            }
                        },
                )
            }
        },
    )
}
