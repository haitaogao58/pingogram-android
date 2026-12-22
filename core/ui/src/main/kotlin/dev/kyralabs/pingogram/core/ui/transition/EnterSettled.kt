package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first

/**
 * Whether the way in of the destination this is composed in ([LocalNavAnimatedVisibilityScope]) has ended. What is
 * heavy to compose and not needed for the way in waits for it, so it does not drop the transition's frames: the media
 * viewer's bottom bar (`docs/audit/performance-review-2026-11.md`, M2), a conversation's messages that were not ready
 * when it opened (`docs/audit/smoothness-audit-2026-12.md`, F1). Once true it stays true, also on the way out. True at
 * once without a destination's transition (previews, tests of a screen alone) and for a destination restored on screen.
 */
/**
 * Stage 6.5: whether a covering layer's slide-in (CoveringPanes, the
 * chat over the list) has settled enough for heavy content to compose.
 * A conversation opened from the list is not a navigation destination —
 * the Chats tab's transition is already Visible — so the nav check
 * alone settled on the first frame and the message list composed in
 * the middle of the cover slide, dropping its frames (owner: 点进频道
 * 卡一瞬, 不跟手). CoveringPanes provides this for its cover content;
 * null everywhere else.
 */
val LocalCoverSettled = compositionLocalOf<(() -> Boolean)?> { null }

@Composable
fun rememberEnterSettled(): Boolean {
    val transition = LocalNavAnimatedVisibilityScope.current?.transition
    val coverSettled = LocalCoverSettled.current
    var settled by remember(transition, coverSettled) {
        mutableStateOf(
            (transition == null || transition.currentState == EnterExitState.Visible) &&
                (coverSettled?.invoke() ?: true),
        )
    }
    if (!settled) {
        LaunchedEffect(transition, coverSettled) {
            snapshotFlow {
                (transition == null || transition.currentState == EnterExitState.Visible) &&
                    (coverSettled?.invoke() ?: true)
            }.first { it }
            settled = true
        }
    }
    return settled
}
