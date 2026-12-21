package dev.kyralabs.pingogram.feature.chat.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import dev.kyralabs.pingogram.core.domain.model.CallOutcome
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.component.LocalCallStarter
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.BubbleColors
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.chat.R
import dev.kyralabs.pingogram.feature.chat.ui.content.ContentIcon

/**
 * A call of a private chat as a bubble on its caller's side (`docs/DESIGN_SYSTEM.md` §6 "Call bubbles"): the bubble's
 * colors and its shape alone in a group, [CallBubbleText], and at the end the call's symbol on the bubble's accent
 * circle. A tap calls back the way the call went ([ChatItem.Service.callUserId]); screen readers hear one button with
 * the service text, the length and the time.
 */
@Composable
internal fun CallBubbleRow(
    item: ChatItem.Service,
    call: ChatItem.ServiceCall,
    theme: BubbleTheme,
    modifier: Modifier = Modifier,
    canCallBack: Boolean = true,
) {
    val calls = LocalCallStarter.current
    val callUserId = item.callUserId?.takeIf { canCallBack }
    val style = theme.styleOf(call.isOutgoing)
    val colors = style.colors
    val shape = theme.shapes.of(call.isOutgoing, joinsPrevious = false, joinsNext = false)
    val spoken = listOf(item.text.resolve(), call.duration, call.time).filterNotNull().joinToString(", ")
    val callBack = stringResource(R.string.chat_call_back)
    Row(modifier.fillMaxWidth(), horizontalArrangement = if (call.isOutgoing) Arrangement.End else Arrangement.Start) {
        Row(
            modifier =
                Modifier
                    .widthIn(max = MaterialTheme.sizes.bubbleMaxWidth)
                    .chatGlassBubble(style.tint, shape)
                    .then(
                        if (calls != null && callUserId != null) {
                            Modifier.clickable(onClickLabel = callBack, role = Role.Button) {
                                if (call.isVideo) calls.videoCall(callUserId) else calls.call(callUserId)
                            }
                        } else {
                            Modifier
                        },
                    )
                    // The button's role and click label stay; its words are the call's, not its texts'.
                    .clearAndSetSemantics { contentDescription = spoken }
                    .padding(
                        start = MaterialTheme.spacing.medium,
                        end = MaterialTheme.spacing.small,
                        top = MaterialTheme.spacing.small,
                        bottom = MaterialTheme.spacing.small,
                    ),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CallBubbleText(call, colors, Modifier.weight(1f, fill = false))
            ContentIcon(if (call.isVideo) UiR.drawable.ic_videocam else UiR.drawable.ic_call, colors)
        }
    }
}

/**
 * "Voice call" or "Video call" in `titleSmall`, below it the direction's symbol (`call_made`, `call_received`,
 * `call_missed`, `call_missed_outgoing`) with the call's length or how it went and the time in `labelMedium`
 * ("1:05 · 9:30 AM"), a missed call's symbol and word in `error`.
 */
@Composable
private fun CallBubbleText(
    call: ChatItem.ServiceCall,
    colors: BubbleColors,
    modifier: Modifier = Modifier,
) {
    val missed = call.outcome == CallOutcome.Missed
    val statusColor = if (missed) MaterialTheme.colorScheme.error else colors.secondaryContent
    val status = call.duration ?: stringResource(call.outcome.statusText())
    val line = stringResource(R.string.chat_call_status_and_time, status, call.time)
    val statusLine =
        remember(line, status, statusColor) {
            buildAnnotatedString {
                append(line)
                val start = line.indexOf(status)
                if (start >= 0) addStyle(SpanStyle(color = statusColor), start, start + status.length)
            }
        }
    Column(modifier) {
        Text(
            text = stringResource(if (call.isVideo) UiR.string.call_video else UiR.string.call_voice),
            color = colors.content,
            style = MaterialTheme.typography.titleSmall,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall),
        ) {
            Icon(
                painter = painterResource(call.directionIcon()),
                contentDescription = null,
                modifier = Modifier.size(MaterialTheme.sizes.inlineIconSmall),
                tint = statusColor,
            )
            Text(
                text = statusLine,
                color = colors.secondaryContent,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
            )
        }
    }
}

/** Figures of one width, so lengths and times line up from bubble to bubble. */
private const val TABULAR_FIGURES = "tnum"

@DrawableRes
private fun ChatItem.ServiceCall.directionIcon(): Int =
    when {
        outcome == CallOutcome.Missed -> UiR.drawable.ic_call_missed
        outcome == CallOutcome.Cancelled -> UiR.drawable.ic_call_missed_outgoing
        isOutgoing -> UiR.drawable.ic_call_made
        else -> UiR.drawable.ic_call_received
    }

/** How a call without a length went. */
private fun CallOutcome.statusText(): Int =
    when (this) {
        CallOutcome.Declined -> R.string.chat_call_declined
        CallOutcome.Cancelled -> R.string.chat_call_cancelled
        CallOutcome.Missed, CallOutcome.Answered -> R.string.chat_call_missed
    }
