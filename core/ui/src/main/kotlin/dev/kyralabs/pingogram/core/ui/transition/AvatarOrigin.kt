package dev.kyralabs.pingogram.core.ui.transition

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.graphics.shapes.RoundedPolygon

/**
 * Stage 3.6 (owner direction): a page opens by expanding out of the avatar
 * (or badge) that was tapped and folds back into that same avatar on Back.
 *
 * The official Compose way is `SharedTransitionLayout` + `sharedBounds`
 * (developer.android.com shared element transitions; Jetsnack sample), and
 * this app already has that machinery — but its full-screen container
 * transform is exactly what produced the stage 3.3 fatal bug: returning
 * from search left a blank screen with a floating icon, both screens
 * ghosting translucent over each other, and the keyboard inset misaligned
 * inside the scaled screen. The shared-bounds overlay draws the moving
 * screen above both destinations and crossfades them; when the shared
 * element leaves before the target has drawn, nothing is on screen.
 *
 * So the origin is captured manually instead: every [dev.kyralabs.pingogram
 * .core.ui.component.Avatar] publishes its window bounds here, and the
 * transitions (CoveringPanes for the chat over the list, the NavHost's
 * pushed pages) clip-reveal the already-composed, opaque destination from
 * that rect, linearly, over the still-opaque screen below. Nothing is
 * drawn in an overlay, nothing crossfades, the destination is laid out
 * once at full size, and the keyboard inset never participates — the
 * blank/ghost failure mode has no path back in.
 *
 * Several avatars of one id can be on screen (list row, chat title, bubble
 * sender). All publish; [origin] picks the largest, which is the row/card
 * the owner tapped, not the smaller title or bubble avatar. Entries are
 * removed on dispose, so a closed chat's title avatar never shadows the
 * row on the next open.
 */
/** Stage 3.7: an avatar's window bounds and its actual shape polygon. */
class AvatarOrigin(val rect: Rect, val polygon: RoundedPolygon)

object AvatarOrigins {
    private val byId = HashMap<Long, LinkedHashMap<Any, AvatarOrigin>>()

    /** The shell's window size in px, for turning an origin into a fraction. */
    @Volatile
    var windowWidthPx: Int = 0

    @Volatile
    var windowHeightPx: Int = 0

    internal fun publish(id: Long, token: Any, rect: Rect, polygon: RoundedPolygon) {
        if (rect.width <= 0f || rect.height <= 0f) return
        val entries = byId.getOrPut(id) { LinkedHashMap() }
        val old = entries[token]?.rect
        // Scrolling rows report every frame; only a real move is stored.
        if (old == null || kotlin.math.abs(old.left - rect.left) > 1f ||
            kotlin.math.abs(old.top - rect.top) > 1f ||
            kotlin.math.abs(old.width - rect.width) > 1f
        ) {
            entries[token] = AvatarOrigin(rect, polygon)
        }
    }

    internal fun withdraw(id: Long, token: Any) {
        byId[id]?.remove(token)
        if (byId[id]?.isEmpty() == true) byId.remove(id)
    }

    /** The tapped card's avatar bounds and shape, or null. */
    fun origin(id: Long): AvatarOrigin? =
        byId[id]?.values?.maxByOrNull { it.rect.width * it.rect.height }
}

/** Publishes this avatar's window bounds as the expand origin of [id]. */
@Composable
fun Modifier.recordAvatarOrigin(id: Long, polygon: RoundedPolygon): Modifier {
    val token = remember { Any() }
    DisposableEffect(id, token) {
        onDispose { AvatarOrigins.withdraw(id, token) }
    }
    return this.onGloballyPositioned { AvatarOrigins.publish(id, token, it.boundsInWindow(), polygon) }
}
