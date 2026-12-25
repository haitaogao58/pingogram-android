package dev.kyralabs.pingogram.core.ui.glass

import android.os.SystemClock
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecureTextField as MaterialSecureTextField
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost as MaterialSnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.kyralabs.pingogram.core.ui.R
import kotlinx.coroutines.delay

/**
 * Stage 3.1 second wave: dialogs, snackbars, top bars, toggle buttons and
 * secure fields join the glass pipeline. Dialogs and snackbars live in
 * independent windows, so they use the translucent glass surface
 * (GlassSampling.Fallback) driven by the same [GlassParams] sliders; top
 * bars float over the aurora backdrop and sample it at the Half tier.
 * Stage 4.2b: container colours classify onto GlassTint roles.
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
    val tint = glassTintRole(containerColor, MaterialTheme.colorScheme, GlassTint.Dialog)
    // Stage 5.5: modal window — container is snapshot glass (GlassTint.Dialog),
    // rows inside must not sample the activity recording from the wrong window.
    androidx.compose.runtime.CompositionLocalProvider(LocalGlassModalSurface provides true) {
    MaterialAlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.clip(shape).canonicalGlass(shape = shape, tint = tint, sampling = GlassSampling.Fallback),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = Color.Transparent,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = 0.dp,
        properties = properties,
    )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialBasicAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    MaterialBasicAlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        properties = properties,
    ) {
      androidx.compose.runtime.CompositionLocalProvider(LocalGlassModalSurface provides true) {
        Box(
            Modifier
                .clip(DialogShape)
                .canonicalGlass(
                    shape = DialogShape,
                    tint = GlassTint.Dialog,
                    sampling = GlassSampling.Fallback,
                ),
        ) { content() }
      }
    }
}

/**
 * Stage 6.3: every snackbar/toast in the app is the same liquid-glass pill,
 * through this host or the two [GlassMaterialSnackbar] overloads; bot
 * callback answers reach the chat host, so they get the pill too.
 *
 * Stage 7.5 (owner: error toast is a big capsule covering the composer and
 * the newest message for seconds): the pill is small now. It hugs a single
 * ellipsised line (max 320dp wide, 36dp tall, tight padding) instead of
 * Material's 48dp-minimum multi-line bar (max 420dp), floats centred with an
 * 8dp gap above whatever sits below it (the composer in a chat, the
 * floating bar in the shell), and the host caps how long any toast stays:
 * 2s with no action, 5s with one (retry/undo/open), whatever duration the
 * caller asked for — Short was 4s, Long 10s, and an action with no duration
 * was Indefinite (forwarded/open, permission settings), which is how a
 * toast could hang over the newest message indefinitely. The one
 * deliberate Indefinite (link resolving, with Cancel) also caps at 5s: the
 * cancel affordance goes, the resolve itself continues and its result
 * toast follows. The host also drops a repeat of the same message+action
 * that becomes current within 2.5s of the previous one ending, so queued
 * duplicates never flash the pill again back to back (stage 6.9 dedupes
 * chat errors by source; this is the UI-layer backstop for every page).
 * Glass is unchanged: canonicalGlass, GlassTint.Surface, Half sampling,
 * no border (stage 4.2b iron rule).
 */
@Composable
private fun GlassToastPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 8.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

private val ToastPillShape = RoundedCornerShape(50)

@Composable
private fun Modifier.toastPillGlass(shape: Shape = ToastPillShape): Modifier =
    widthIn(max = 320.dp)
        .wrapContentWidth()
        .clip(shape)
        .canonicalGlass(
            shape = shape,
            tint = GlassTint.Surface,
            sampling = GlassSampling.Half,
        )

/** How long a toast with no action stays, whatever duration was asked for. */
private const val TOAST_PLAIN_MS = 2_000L

/** How long a toast with an action (retry/undo/open/cancel) stays at most. */
private const val TOAST_ACTION_MS = 5_000L

/** A repeat of the same message+action ending this recently is dropped. */
private const val TOAST_DEDUP_MS = 2_500L

@Composable
fun GlassMaterialSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    snackbar: @Composable (SnackbarData) -> Unit = { data ->
        GlassMaterialSnackbar(snackbarData = data)
    },
) {
    // Stage 7.5: duration cap + same-message dedup, for every caller of
    // every host (see the section comment). Dismissing here completes the
    // caller's showSnackbar as Dismissed, exactly as a timeout would.
    val current = hostState.currentSnackbarData
    var lastKey by remember { mutableStateOf<String?>(null) }
    var lastEndedAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(current) {
        val data = current ?: return@LaunchedEffect
        val key = data.visuals.message + "\u0000" + (data.visuals.actionLabel ?: "")
        if (key == lastKey && SystemClock.elapsedRealtime() - lastEndedAt < TOAST_DEDUP_MS) {
            data.dismiss()
            return@LaunchedEffect
        }
        try {
            delay(if (data.visuals.actionLabel == null) TOAST_PLAIN_MS else TOAST_ACTION_MS)
            if (hostState.currentSnackbarData === data) data.dismiss()
        } finally {
            lastKey = key
            lastEndedAt = SystemClock.elapsedRealtime()
        }
    }
    MaterialSnackbarHost(hostState = hostState, modifier = modifier, snackbar = snackbar)
}

/**
 * The compact pill itself: one ellipsised line, the action and dismiss as
 * tight inline targets the pill's own height. [actionOnNewLine] keeps its
 * Material meaning for a caller that asks (none does today); the default
 * inline layout is the small capsule.
 */
@Composable
private fun CompactToast(
    shape: Shape,
    contentColor: Color,
    actionOnNewLine: Boolean,
    action: (@Composable () -> Unit)?,
    dismissAction: (@Composable () -> Unit)?,
    content: @Composable RowScope.() -> Unit,
) {
    val trailing = action != null || dismissAction != null
    androidx.compose.runtime.CompositionLocalProvider(
        LocalContentColor provides contentColor,
        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
    ) {
        Box(
            Modifier
                .toastPillGlass(shape)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            if (actionOnNewLine && trailing) {
                Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { content() }
                    Row(
                        Modifier.align(Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        action?.invoke()
                        dismissAction?.invoke()
                    }
                }
            } else {
                Row(
                    Modifier
                        .heightIn(min = 36.dp)
                        .padding(start = 14.dp, end = if (trailing) 6.dp else 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    content()
                    action?.invoke()
                    dismissAction?.invoke()
                }
            }
        }
    }
}

@Composable
private fun ToastAction(label: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 36.dp)
            .clip(ToastPillShape)
            .clickable(role = Role.Button) { onClick() }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ToastDismiss(color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(ToastPillShape)
            .clickable(role = Role.Button) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.toast_dismiss),
            tint = color,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
fun GlassMaterialSnackbar(
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    dismissAction: (@Composable () -> Unit)? = null,
    actionOnNewLine: Boolean = false,
    shape: Shape = ToastPillShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    actionContentColor: Color = Color.Unspecified,
    dismissActionContentColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    // containerColor/action colours: the glass pill is the only container
    // (stage 4.2b); caller action/dismiss slots keep their own colours.
    GlassToastPill(modifier) {
        CompactToast(
            shape = shape,
            contentColor =
                if (contentColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface
                else contentColor,
            actionOnNewLine = actionOnNewLine,
            action = action,
            dismissAction = dismissAction,
        ) {
            Box(Modifier.weight(1f, fill = false)) { content() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Modifier.topBarGlass(@Suppress("UNUSED_PARAMETER") colors: TopAppBarColors?): Modifier {
    // Stage 9.3 (owner: 有一块遮挡): no full-width glass strip behind
    // top bars any more. The TopBar-tint band with its hard bottom
    // edge covered the wallpaper across the whole header and read as
    // an occluding slab, unlike the floating bar which is one pill.
    // The header is title + its own glass buttons only; the wallpaper
    // runs continuous behind them. A caller that passes an opaque
    // container colour still gets it from Material itself (the mirrors
    // below force transparent, as before).
    return this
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
    // Stage 6.1: a caller that wraps the bar in its own glass pill (media viewer)
    // turns the strip glass off so there is exactly one glass layer, same shape.
    glassEnabled: Boolean = true,
) = MaterialTopAppBar(
    title = title,
    modifier = if (glassEnabled) modifier.topBarGlass(colors) else modifier,
    navigationIcon = navigationIcon,
    actions = actions,
    windowInsets = windowInsets,
    colors = colors.copy(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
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
    colors = colors.copy(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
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
    colors = colors.copy(containerColor = Color.Transparent, scrolledContainerColor = Color.Transparent),
    scrollBehavior = scrollBehavior,
    titleHorizontalAlignment = titleHorizontalAlignment,
    collapsedHeight = collapsedHeight,
    expandedHeight = expandedHeight,
)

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
    // Stage 6.7: a caller that already draws the glass pill around the
    // button (folder tabs: shell + selected indicator) turns this layer
    // off, so exactly one glass layer exists — the wrapper's own pill
    // stacked a second SelectedStrong over the folder indicator and a
    // white Surface pill under every unselected label.
    glassEnabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    // Glass pill; the checked state carries the selected tint.
    // Stage 6.4: Selected (0.32) was near-invisible on black/dark
    // (shared-media tabs, default dark); SelectedStrong reads there.
    val tint = if (checked) GlassTint.SelectedStrong else GlassTint.Surface
    Box(
        modifier
            // Stage 6.7 (owner: 分段按钮难看): disabled dims the whole
            // pill as one piece; the shape never breaks into grey blocks.
            .alpha(if (enabled) 1f else 0.55f)
            .then(
                if (glassEnabled) {
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .canonicalGlass(shape = RoundedCornerShape(50), tint = tint, sampling = GlassSampling.Half)
                } else {
                    Modifier
                },
            ),
    ) {
        MaterialToggleButton(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            // Both containers transparent (stage 4.2b check): the glass
            // pill behind is the only tint, checked or not — no second
            // container layer over the glass.
            // Stage 4.5: forward the caller's colors (containers
            // forced transparent — the glass pill behind is the only
            // tint). Ignoring them left folder labels on Material's
            // default content colors: white on the pale shell.
            colors = (colors ?: androidx.compose.material3.ToggleButtonDefaults.colors()).copy(
                containerColor = Color.Transparent,
                checkedContainerColor = Color.Transparent,
                // Stage 6.7: the disabled container was never cleared,
                // so a disabled connected group (automatic backup with
                // no folder, contrast following the system) drew
                // Material's grey surfaceContainerHighest blocks inside
                // the glass pills — square-ish half-capsules over the
                // pill, labels at disabled alpha. Every container state
                // is transparent now; disabled reads from the pill alpha
                // above, and labels keep full-strength content colours.
                disabledContainerColor = Color.Transparent,
                contentColor = colors?.contentColor?.takeIf { it != Color.Unspecified }
                    ?: MaterialTheme.colorScheme.onSurface,
                // Stage 6.4: checked label on the stronger selected tint,
                // explicit so dark themes keep contrast.
                checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                disabledContentColor = MaterialTheme.colorScheme.onSurface,
            ),
            shapes = shapes ?: androidx.compose.material3.ToggleButtonDefaults.shapesFor(androidx.compose.material3.ButtonDefaults.MinHeight),
            interactionSource = interactionSource,
            elevation = null,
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
        modifier = modifier.glassRow(),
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
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        onTextLayout = onTextLayout,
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
    val tint = glassTintRole(containerColor, MaterialTheme.colorScheme, GlassTint.ErrorStrong)
    MaterialBadge(
        modifier = modifier.clip(RoundedCornerShape(50)).canonicalGlass(
            shape = RoundedCornerShape(50),
            tint = tint,
            sampling = GlassSampling.Fallback,
        ),
        containerColor = Color.Transparent,
        // Stage 6.7: a transparent content colour (folder badge bug)
        // must never render an invisible count.
        contentColor = if (contentColor != Color.Unspecified && contentColor.alpha == 0f) MaterialTheme.colorScheme.onPrimary else contentColor,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlassMaterialPlainTooltip(
    modifier: Modifier = Modifier,
    caretShape: Shape? = null,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).canonicalGlass(
            shape = RoundedCornerShape(12.dp),
            tint = GlassTint.Inverse,
            sampling = GlassSampling.Fallback,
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
        modifier.clip(RoundedCornerShape(16.dp)).canonicalGlass(
            shape = RoundedCornerShape(16.dp),
            tint = GlassTint.Dialog,
            sampling = GlassSampling.Fallback,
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
        modifier = modifier.clip(shape).canonicalGlass(
            shape = shape,
            tint = GlassTint.Dialog,
            sampling = GlassSampling.Fallback,
        ),
        dismissButton = dismissButton,
        shape = shape,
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
    shape: Shape = ToastPillShape,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
    actionContentColor: Color = Color.Unspecified,
    dismissActionContentColor: Color = Color.Unspecified,
) {
    val visuals = snackbarData.visuals
    GlassToastPill(modifier) {
        CompactToast(
            shape = shape,
            contentColor =
                if (contentColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface
                else contentColor,
            actionOnNewLine = actionOnNewLine,
            action = visuals.actionLabel?.let { label ->
                {
                    ToastAction(
                        label = label,
                        color =
                            if (actionContentColor == Color.Unspecified) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                actionContentColor
                            },
                        onClick = { snackbarData.performAction() },
                    )
                }
            },
            dismissAction = if (visuals.withDismissAction) {
                {
                    ToastDismiss(
                        color =
                            if (dismissActionContentColor == Color.Unspecified) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                dismissActionContentColor
                            },
                        onClick = { snackbarData.dismiss() },
                    )
                }
            } else {
                null
            },
        ) {
            Text(
                text = visuals.message,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
