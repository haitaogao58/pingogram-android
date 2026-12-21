package dev.kyralabs.pingogram.core.ui.glass

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog as MaterialAlertDialog
import androidx.compose.material3.Badge as MaterialBadge
import androidx.compose.material3.BasicAlertDialog as MaterialBasicAlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar as MaterialCenterAlignedTopAppBar
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDialog as MaterialDatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField as MaterialSecureTextField
import androidx.compose.material3.Snackbar as MaterialSnackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost as MaterialSnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.material3.TextFieldLabelScope
import androidx.compose.material3.ToggleButton as MaterialToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonElevation
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.TopAppBar as MaterialTopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TwoRowsTopAppBar as MaterialTwoRowsTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/**
 * Stage 3.1 second wave: dialogs, snackbars, top bars, toggle buttons and
 * secure fields join the glass pipeline. Dialogs and snackbars live in
 * independent windows, so they use the translucent glass surface
 * (sampleBackdrop = false) driven by the same [GlassParams] sliders, with
 * the in-page edge so the silhouette reads on the light theme. Top bars
 * are full-width surfaces over the static aurora: refracting a flat glow
 * is invisible, so they use the same translucent glass instead of a
 * full-width lens every frame (bug 13); the floating controls inside
 * them keep their own refraction. Toggle buttons likewise default to
 * translucent glass (the folder bar's selected chip carries its own
 * refracting indicator; unselected chips are in-page glass).
 */

private val DialogShape = RoundedCornerShape(28.dp)

@Composable
fun GlassMaterialAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    shape: Shape = DialogShape,
    containerColor: Color = Color.Unspecified,
    iconContentColor: Color = Color.Unspecified,
    titleContentColor: Color = Color.Unspecified,
    textContentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
) {
    val tint =
        if (containerColor == Color.Unspecified || containerColor == Color.Transparent) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
        } else {
            containerColor.copy(alpha = maxOf(containerColor.alpha, 0.82f))
        }
    MaterialAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.clip(shape).liquidGlass(
            shape = shape,
            tint = tint,
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        ),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = Color.Transparent,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        // Tonal elevation is deliberately not forwarded: the glass tint
        // above replaces the tonal surface, and forwarding it would stack
        // a second opaque tonal overlay over the translucent tint.
        tonalElevation = 0.dp,
        properties = properties,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialBasicAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    shape: Shape = DialogShape,
    containerColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    val tint =
        if (containerColor == Color.Unspecified || containerColor == Color.Transparent) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
        } else {
            containerColor.copy(alpha = maxOf(containerColor.alpha, 0.82f))
        }
    MaterialBasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        properties = properties,
    ) {
        Box(
            Modifier
                .clip(shape)
                .liquidGlass(
                    shape = shape,
                    tint = tint,
                    sampleBackdrop = false,
                    edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
                ),
        ) { content() }
    }
}

@Composable
fun GlassMaterialSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    snackbar: @Composable (SnackbarData) -> Unit = { data ->
        val shape = RoundedCornerShape(16.dp)
        MaterialSnackbar(
            snackbarData = data,
            modifier = Modifier.clip(shape).liquidGlass(
                shape = shape,
                tint = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f),
                sampleBackdrop = false,
                edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
            ),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shape = shape,
        )
    },
) = MaterialSnackbarHost(hostState = hostState, modifier = modifier, snackbar = snackbar)

@Composable
fun GlassMaterialSnackbar(
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    dismissAction: (@Composable () -> Unit)? = null,
    actionOnNewLine: Boolean = false,
    shape: Shape = RoundedCornerShape(16.dp),
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    actionContentColor: Color = Color.Unspecified,
    dismissActionContentColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    val tint =
        if (containerColor == Color.Unspecified || containerColor == Color.Transparent) {
            MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f)
        } else {
            containerColor.copy(alpha = maxOf(containerColor.alpha, 0.82f))
        }
    MaterialSnackbar(
        modifier = modifier.clip(shape).liquidGlass(
            shape = shape,
            tint = tint,
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        ),
        action = action,
        dismissAction = dismissAction,
        actionOnNewLine = actionOnNewLine,
        shape = shape,
        containerColor = Color.Transparent,
        contentColor = contentColor,
        actionContentColor = actionContentColor,
        dismissActionContentColor = dismissActionContentColor,
        content = content,
    )
}

/**
 * A top bar whose caller asked for a (near-)opaque container keeps that
 * container: no glass, and the colors are forwarded untouched. Stage 3.9
 * round 2 fix — previously the glass was skipped for opaque containers
 * but the colors were still forced transparent below, so such a bar
 * rendered with no surface at all. Otherwise the bar is translucent
 * glass: the caller container hue at a functional 0.35 alpha (content
 * scrolls under a top bar, so it mutes more than an in-page row's
 * [ROW_TINT_ALPHA]; scrolledContainerColor is replaced by this one tint).
 */
@OptIn(ExperimentalMaterial3Api::class)
private fun TopAppBarColors.isOpaqueContainer(): Boolean =
    containerColor != Color.Transparent && containerColor != Color.Unspecified && containerColor.alpha > 0.9f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Modifier.topBarGlass(colors: TopAppBarColors?): Modifier {
    if (colors != null && colors.isOpaqueContainer()) return this
    val container = colors?.containerColor
    return liquidGlass(
        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
        tint = container
            ?.takeIf { it != Color.Transparent && it != Color.Unspecified && it.alpha > 0f }
            ?.copy(alpha = 0.35f)
            ?: MaterialTheme.colorScheme.surface.copy(alpha = 0.35f),
        sampleBackdrop = false,
        edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
private fun TopAppBarColors.glassColors(): TopAppBarColors =
    if (isOpaqueContainer()) {
        this
    } else {
        copy(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent)
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: androidx.compose.foundation.layout.WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
    expandedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) = MaterialTopAppBar(
    title = title,
    modifier = modifier.topBarGlass(colors),
    navigationIcon = navigationIcon,
    actions = actions,
    windowInsets = windowInsets,
    colors = colors.glassColors(),
    scrollBehavior = scrollBehavior,
    expandedHeight = expandedHeight,
    contentPadding = contentPadding,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialCenterAlignedTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: androidx.compose.foundation.layout.WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
    expandedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) = MaterialCenterAlignedTopAppBar(
    title = title,
    modifier = modifier.topBarGlass(colors),
    navigationIcon = navigationIcon,
    actions = actions,
    windowInsets = windowInsets,
    colors = colors.glassColors(),
    scrollBehavior = scrollBehavior,
    expandedHeight = expandedHeight,
    contentPadding = contentPadding,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialTwoRowsTopAppBar(
    title: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: (@Composable (Boolean) -> Unit)? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    windowInsets: androidx.compose.foundation.layout.WindowInsets = TopAppBarDefaults.windowInsets,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
    titleHorizontalAlignment: androidx.compose.ui.Alignment.Horizontal = androidx.compose.ui.Alignment.Start,
    collapsedHeight: Dp = TopAppBarDefaults.TopAppBarExpandedHeight,
    expandedHeight: Dp = TopAppBarDefaults.LargeAppBarExpandedHeight,
) = MaterialTwoRowsTopAppBar(
    title = title,
    modifier = modifier.topBarGlass(colors),
    subtitle = subtitle,
    navigationIcon = navigationIcon,
    actions = actions,
    windowInsets = windowInsets,
    colors = colors.glassColors(),
    scrollBehavior = scrollBehavior,
    titleHorizontalAlignment = titleHorizontalAlignment,
    collapsedHeight = collapsedHeight,
    expandedHeight = expandedHeight,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun glassTintForToggle(checked: Boolean, colors: ToggleButtonColors?): Color {
    val container = if (checked) colors?.checkedContainerColor else colors?.containerColor
    if (container == null || container == Color.Unspecified || container.alpha == 0f) {
        return if (checked) {
            GlassCanonical.selectedTint(MaterialTheme.colorScheme)
        } else {
            GlassCanonical.surfaceTint(MaterialTheme.colorScheme)
        }
    }
    return container.copy(alpha = GlassCanonical.PRIMARY_TINT_ALPHA)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlassMaterialToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: ToggleButtonShapes? = null,
    colors: ToggleButtonColors? = null,
    elevation: ToggleButtonElevation? = null,
    interactionSource: androidx.compose.foundation.interaction.MutableInteractionSource? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    sampleBackdrop: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    // Glass pill; the checked state carries the selected tint. Caller
    // shapes/colors/elevation/interactionSource are forwarded (stage 3.9
    // round 2: they used to be swallowed); only the container colors are
    // replaced by the glass tint, content colors keep the caller's.
    val glassShape = shapes?.shape ?: RoundedCornerShape(50)
    val tint = glassTintForToggle(checked, colors)
    Box(
        modifier
            .clip(glassShape)
            .liquidGlass(
                shape = glassShape,
                tint = tint,
                sampleBackdrop = sampleBackdrop,
                edgeAlpha = if (sampleBackdrop) 0f else GlassCanonical.IN_PAGE_EDGE_ALPHA,
                compactSample = true,
            ),
    ) {
        MaterialToggleButton(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            shapes = shapes ?: androidx.compose.material3.ToggleButtonDefaults
                .shapesFor(androidx.compose.material3.ToggleButtonDefaults.MinHeight),
            colors = (colors ?: androidx.compose.material3.ToggleButtonDefaults.colors()).copy(
                containerColor = Color.Transparent,
                checkedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
            ),
            elevation = elevation,
            interactionSource = interactionSource,
            contentPadding = contentPadding,
            content = content,
        )
    }
}

@Composable
fun GlassMaterialSecureTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = TextStyle.Default,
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
) {
    MaterialSecureTextField(
        state = state,
        modifier = modifier.glassRow(shape = shape),
        enabled = enabled,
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
        // outputTransformation is not forwarded: a secure field's output
        // is the password mask, owned by the Material component.
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        onTextLayout = onTextLayout,
        // lineLimits/scrollState are not forwarded: SecureTextField has
        // no such parameters (single-line masked input owns its scroll).
        shape = shape,
        colors = transparentFieldColors(colors),
        contentPadding = contentPadding,
    )
}

@Composable
fun GlassMaterialBadge(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    content: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null,
) {
    val tint =
        if (containerColor == Color.Unspecified) {
            MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
        } else {
            containerColor.copy(alpha = maxOf(containerColor.alpha, 0.85f))
        }
    MaterialBadge(
        modifier = modifier.clip(RoundedCornerShape(50)).liquidGlass(
            shape = RoundedCornerShape(50),
            tint = tint,
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        ),
        containerColor = Color.Transparent,
        contentColor = contentColor,
        content = content,
    )
}

// caretShape is accepted for call-site compatibility but not drawn: the
// glass tooltip is a plain rounded surface with no caret (stage 3.9
// round 2 audit note; drawing one is a visual-design decision).
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialPlainTooltip(
    modifier: Modifier = Modifier,
    caretShape: Shape? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).liquidGlass(
            shape = RoundedCornerShape(12.dp),
            tint = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.85f),
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        ).padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.inverseOnSurface,
        ) { content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialRichTooltip(
    modifier: Modifier = Modifier,
    title: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    caretShape: Shape? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).liquidGlass(
            shape = RoundedCornerShape(16.dp),
            tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        ).padding(12.dp),
    ) {
        androidx.compose.foundation.layout.Column {
            title?.invoke()
            content()
            action?.invoke()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialDatePickerDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    shape: Shape = DialogShape,
    tonalElevation: Dp = 0.dp,
    colors: DatePickerColors? = null,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    MaterialDatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.clip(shape).liquidGlass(
            shape = shape,
            tint = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        ),
        dismissButton = dismissButton,
        shape = shape,
        // See GlassMaterialAlertDialog: glass tint replaces tonal surface.
        tonalElevation = 0.dp,
        colors = (colors ?: androidx.compose.material3.DatePickerDefaults.colors()).copy(
            containerColor = Color.Transparent,
        ),
        properties = properties,
        content = content,
    )
}

@Composable
fun GlassMaterialSnackbar(
    snackbarData: SnackbarData,
    modifier: Modifier = Modifier,
    actionOnNewLine: Boolean = false,
    shape: Shape = RoundedCornerShape(16.dp),
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    actionContentColor: Color = Color.Unspecified,
    dismissActionContentColor: Color = Color.Unspecified,
) {
    val tint =
        if (containerColor == Color.Unspecified || containerColor == Color.Transparent) {
            MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f)
        } else {
            containerColor.copy(alpha = maxOf(containerColor.alpha, 0.82f))
        }
    MaterialSnackbar(
        snackbarData = snackbarData,
        modifier = modifier.clip(shape).liquidGlass(
            shape = shape,
            tint = tint,
            sampleBackdrop = false,
            edgeAlpha = GlassCanonical.IN_PAGE_EDGE_ALPHA,
        ),
        actionOnNewLine = actionOnNewLine,
        shape = shape,
        containerColor = Color.Transparent,
        contentColor = contentColor,
        actionContentColor = actionContentColor,
        dismissActionContentColor = dismissActionContentColor,
    )
}
