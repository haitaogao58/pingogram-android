package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import dev.kyralabs.pingogram.core.ui.component.PausableLoadingIndicator
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.text.userContent
import dev.kyralabs.pingogram.core.ui.theme.BubbleColors
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.reminders.ChipColors
import dev.kyralabs.pingogram.feature.chat.ui.reminders.LocalReminderChips
import dev.kyralabs.pingogram.feature.chat.ui.reminders.ReminderChip
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.BubbleSchedule
import dev.kyralabs.pingogram.feature.chat.ui.scheduled.repeatLabel
import dev.kyralabs.pingogram.feature.chat.ui.secret.selfDestructShortText
import dev.kyralabs.pingogram.feature.chat.ui.translation.BubbleTranslation
import dev.kyralabs.pingogram.feature.chat.ui.translation.isPending
import dev.kyralabs.pingogram.feature.chat.ui.translation.isSummary
import dev.kyralabs.pingogram.feature.chat.ui.translation.translationLabel
import java.text.NumberFormat
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * A translation's label ("Translated from Spanish" after the translate symbol, "Translating…" after a loading
 * indicator), a self-destruct timer ("30s" after a timer icon), a scheduled message's mark (the schedule-send symbol,
 * and "Daily" after the repeat symbol where it repeats), "edited", a reminder ([ReminderChip]), the time ("When
 * online" for a message that waits for the other user), and the state of an outgoing message, in `labelSmall` with
 * tabular figures; a failed message's state is its [NotSentLabel] instead. Shown where [ChatItem.Bubble.showsTime]
 * says, which a translated bubble always does.
 */
@Composable
internal fun BubbleMeta(
    bubble: ChatItem.Bubble,
    colors: BubbleColors,
    modifier: Modifier = Modifier,
) {
    MetaRow(
        bubble = bubble,
        color = colors.secondaryContent,
        statusTint = { it.tint(colors) },
        chipColors = ChipColors(colors.block, colors.accent),
        modifier = modifier,
    )
}

/**
 * [BubbleMeta] on a `mediaOverlay` pill, for bare content and media without a caption: everything in
 * `onMediaOverlay`, which stays legible on any picture.
 */
@Composable
internal fun OverlayMeta(
    bubble: ChatItem.Bubble,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.pingogramColors
    MetaRow(
        bubble = bubble,
        color = colors.onMediaOverlay,
        statusTint = { colors.onMediaOverlay },
        chipColors = ChipColors.onBackground(),
        modifier =
            modifier
                .background(colors.mediaOverlay, CircleShape)
                .padding(horizontal = MaterialTheme.spacing.small, vertical = MaterialTheme.spacing.extraSmall),
    )
}

/**
 * [BubbleMeta] on the conversation's background, for content shown without a bubble or pill (emoji only): the time in
 * `onSurfaceVariant`, a read message's checks in `primary`.
 */
@Composable
internal fun SurfaceMeta(
    bubble: ChatItem.Bubble,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    MetaRow(
        bubble = bubble,
        color = scheme.onSurfaceVariant,
        statusTint = { status -> if (status == OutgoingStatus.Read) scheme.primary else scheme.onSurfaceVariant },
        chipColors = ChipColors.onBackground(),
        modifier = modifier,
    )
}

@Composable
private fun MetaRow(
    bubble: ChatItem.Bubble,
    color: Color,
    statusTint: @Composable (OutgoingStatus) -> Color,
    chipColors: ChipColors,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val style = MaterialTheme.typography.labelSmall
        bubble.translation?.let { TranslationMark(it, color, style) }
        bubble.selfDestructSeconds?.let { SelfDestructTimer(it, color, style) }
        bubble.schedule?.let { ScheduleMark(it, color, style) }
        // The views of a channel post, after the visibility symbol (docs/DESIGN_SYSTEM.md §13.7).
        if (bubble.views > 0) PostViews(bubble.views, color, style)
        if (bubble.isEdited) Text(stringResource(R.string.chat_edited), color = color, style = style)
        // The message's reminder, before the time (the owner's board 29c).
        LocalReminderChips.current?.let { chips ->
            chips.labelFor(bubble.id)?.let { ReminderChip(it, chipColors, onClick = { chips.open(bubble.id) }) }
        }
        if (bubble.schedule is BubbleSchedule.WhenOnline) {
            Text(stringResource(R.string.scheduled_meta_when_online), color = color, maxLines = 1, style = style)
        } else {
            Text(bubble.time, color = color, maxLines = 1, style = style.userContent)
        }
        bubble.status?.takeIf { it != OutgoingStatus.Failed }?.let { StatusIcon(it, statusTint) }
    }
}

/**
 * The translate symbol and "Translated from Spanish" in the meta's color, or a loading indicator and "Translating…"
 * while Telegram translates; for a summary the list symbol and "Summary by Telegram", or "Summarizing…". The label
 * gives way first where the meta has no room for all of it. Screen readers hear it in the description.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.TranslationMark(
    translation: BubbleTranslation,
    color: Color,
    style: TextStyle,
) {
    val iconModifier = Modifier.size(MaterialTheme.sizes.inlineIconSmall)
    if (translation.isPending) {
        PausableLoadingIndicator(modifier = iconModifier, color = color)
    } else {
        val icon = if (translation.isSummary) UiR.drawable.ic_summarize else R.drawable.ic_translate
        Icon(painterResource(icon), contentDescription = null, modifier = iconModifier, tint = color)
    }
    Text(
        text = translationLabel(LocalResources.current, translation, LocalConfiguration.current.locales[0]),
        modifier = Modifier.weight(1f, fill = false),
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = style,
    )
}

/**
 * A scheduled message's mark (`REQUIREMENTS.md` FR-C5): the schedule-send symbol, then the repeat symbol and how often
 * ("Daily") where it repeats, which gives way first where the meta has no room for all of it; screen readers hear it
 * in the description.
 */
@Composable
private fun RowScope.ScheduleMark(
    schedule: BubbleSchedule,
    color: Color,
    style: TextStyle,
) {
    val iconModifier = Modifier.size(MaterialTheme.sizes.inlineIconSmall)
    Icon(painterResource(R.drawable.ic_schedule_send), contentDescription = null, modifier = iconModifier, tint = color)
    val repeatPeriod = (schedule as? BubbleSchedule.At)?.repeatPeriod ?: 0
    if (repeatPeriod > 0) {
        Icon(painterResource(R.drawable.ic_repeat), contentDescription = null, modifier = iconModifier, tint = color)
        Text(
            text = repeatLabel(LocalResources.current, repeatPeriod),
            modifier = Modifier.weight(1f, fill = false),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = style,
        )
    }
}

/** The timer icon and the timer in short ("30s"), in the meta's color; screen readers hear it in the description. */
@Composable
private fun SelfDestructTimer(
    seconds: Int,
    color: Color,
    style: TextStyle,
) {
    Icon(
        painter = painterResource(UiR.drawable.ic_timer),
        contentDescription = null,
        modifier = Modifier.size(MaterialTheme.sizes.inlineIconSmall),
        tint = color,
    )
    Text(selfDestructShortText(LocalResources.current, seconds), color = color, maxLines = 1, style = style)
}

/** The tint of an outgoing state in a bubble: the bubble's accent once read. */
private fun OutgoingStatus.tint(colors: BubbleColors): Color =
    if (this == OutgoingStatus.Read) colors.accent else colors.secondaryContent

/**
 * A clock while sending, an error when it failed, one check once sent, two once read, tinted by [tintOf]. A state
 * that changes while shown fades into the next on the fast effects spring, the send confirmation's
 * (`docs/DESIGN_SYSTEM.md` §5), its tint turning with it, all in the draw phase. One shown as it is, as a bubble
 * scrolling into view, composes no animation, so the list's scroll frames do not pay for it.
 */
@Composable
private fun StatusIcon(
    status: OutgoingStatus,
    tintOf: @Composable (OutgoingStatus) -> Color,
) {
    val shown = remember { ShownStatus(status) }
    val change = remember(status) { shown.changeTo(status) }
    val tint = tintOf(status)
    val modifier = Modifier.size(MaterialTheme.sizes.inlineIconSmall)
    // Drawn as any icon unless fading, so a settled state looks exactly as one that never changed.
    if (change == null || change.isDone) {
        Icon(painter = painterResource(status.icon), contentDescription = null, modifier = modifier, tint = tint)
        return
    }
    val spec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    LaunchedEffect(change) {
        change.progress.animateTo(1f, spec)
        change.isDone = true
    }
    val fromTint = tintOf(change.from)
    val color = remember(change, tint, fromTint) { ColorProducer { lerp(fromTint, tint, change.progress.value) } }
    val from = painterResource(change.from.icon)
    Icon(
        painter = painterResource(status.icon),
        contentDescription = null,
        modifier =
            modifier
                .drawBehind { with(from) { draw(size, 1f - change.progress.value, ColorFilter.tint(color())) } }
                .graphicsLayer { alpha = change.progress.value },
        tint = color,
    )
}

private val OutgoingStatus.icon: Int
    get() =
        when (this) {
            OutgoingStatus.Pending -> UiR.drawable.ic_schedule
            OutgoingStatus.Failed -> UiR.drawable.ic_error
            OutgoingStatus.Sent -> UiR.drawable.ic_done
            OutgoingStatus.Read -> UiR.drawable.ic_done_all
        }

/** The state a [StatusIcon] last composed with, to tell a change while shown from a state shown as it is. */
private class ShownStatus(
    private var status: OutgoingStatus,
) {
    /** The change to [next], or null where it is the state already shown. */
    fun changeTo(next: OutgoingStatus): StatusChange? {
        val change = if (next != status) StatusChange(from = status) else null
        status = next
        return change
    }
}

/** A state fading out ([from]) as the next fades in, by [progress] from 0 to 1, until [isDone]. */
private class StatusChange(
    val from: OutgoingStatus,
) {
    val progress = Animatable(0f)
    var isDone by mutableStateOf(false)
}

/**
 * "Not sent · Tap to retry" under the bubble of a message that failed to send (`docs/DESIGN_SYSTEM.md` §2.2), with the
 * error icon, in `onErrorContainer` on an `errorContainer` pill; just "Not sent" where TDLib cannot send it again
 * ([canRetry]). With [canRetry] it is a button that sends the message again ([onRetry]), its touch target 48 dp tall
 * without the label taking more room ([touchTarget]). Inside a bubble's row, screen readers hear "not sent" in the
 * bubble's description and send it again through its custom action instead.
 */
@Composable
internal fun NotSentLabel(
    canRetry: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    val interactions = remember { MutableInteractionSource() }
    val target =
        if (canRetry) {
            Modifier.touchTarget(
                Modifier.clickable(interactions, indication = null, role = Role.Button, onClick = onRetry),
            )
        } else {
            Modifier
        }
    Row(
        modifier =
            modifier
                .then(target)
                .clip(CircleShape)
                .then(if (canRetry) Modifier.indication(interactions, ripple()) else Modifier)
                // Stage 5.1: error glass, same material as the bubble it hangs under.
                .chatGlass(shape = CircleShape, tint = GlassTint.Error)
                .padding(horizontal = spacing.small, vertical = spacing.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(UiR.drawable.ic_error),
            contentDescription = null,
            modifier = Modifier.size(MaterialTheme.sizes.inlineIconSmall),
            tint = scheme.onErrorContainer,
        )
        Text(
            text = stringResource(if (canRetry) R.string.chat_not_sent_retry else R.string.chat_not_sent),
            color = scheme.onErrorContainer,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
