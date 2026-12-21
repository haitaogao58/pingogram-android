package dev.kyralabs.pingogram.core.ui.transition

import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SharedTransitionScope.ResizeMode.Companion.RemeasureToBounds
import androidx.compose.animation.core.ExperimentalTransitionApi
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.createChildTransition
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth

/**
 * The [SharedTransitionScope] around the app's `NavHost` (`docs/DESIGN_SYSTEM.md` §5: container transform through
 * `SharedTransitionLayout`), for content that destinations share; null outside it (previews, a screen's own tests),
 * where nothing is shared. Provided with [ProvideSharedTransitionScope].
 */
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/**
 * The [SharedMediaShapes] of the [SharedTransitionScope] around the app's `NavHost` ([ProvideSharedTransitionScope]);
 * null outside it, where nothing is shared.
 */
val LocalSharedMediaShapes = staticCompositionLocalOf<SharedMediaShapes?> { null }

/**
 * The [AnimatedVisibilityScope] of the `NavHost` destination this content belongs to, which shared content follows
 * into and out of the screen; null outside a destination that provides it ([ProvideNavAnimatedVisibilityScope]).
 */
val LocalNavAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * [content] in [scope], the [SharedTransitionScope] around the app's `NavHost` ([LocalSharedTransitionScope]), with
 * the [SharedMediaShapes] its container transforms share ([LocalSharedMediaShapes]).
 */
@Composable
fun ProvideSharedTransitionScope(
    scope: SharedTransitionScope,
    content: @Composable () -> Unit,
) {
    val shapes = remember { SharedMediaShapes() }
    CompositionLocalProvider(
        LocalSharedTransitionScope provides scope,
        LocalSharedMediaShapes provides shapes,
        content = content,
    )
}

/** [content] as the content of the `NavHost` destination [scope] animates, for its shared content. */
@Composable
fun ProvideNavAnimatedVisibilityScope(
    scope: AnimatedVisibilityScope,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides scope, content = content)
}

/**
 * The corners the media of each message shows in the conversation, where the media viewer's side of the container
 * transform starts and ends (`docs/DESIGN_SYSTEM.md` §4: the media's clip in its bubble). The media of a bubble
 * publishes its clip while it is in the layout ([sharedMediaBounds]), and the viewer reads it in the draw phase, while
 * the bounds move ([sharedMediaViewerBounds]): only the conversation knows a bubble's corners (its place in the group,
 * a header, a caption), and they can change while the viewer is open (a newer message joins the group). The shapes
 * are immutable; what is published changes only as bubbles enter and leave the layout. Main thread only.
 */
@Stable
class SharedMediaShapes {
    private val published = HashMap<Long, PublishedMediaShapeNode>()

    /** Where the conversation shows its messages ([sharedMediaViewport]), which the media's way is clipped to. */
    internal val viewports = SharedMediaViewports()

    /**
     * What both sides of media in [bounds] are clipped to at its bubble, in the shared transition's coordinates: their
     * part within the viewport ([sharedMediaViewport]), or null where none of it shows. For a conversation's tests.
     */
    @VisibleForTesting
    fun clipAtBubble(bounds: Rect): Rect? = overlayClipRect(viewportClip(viewports.current, bounds, 1f), bounds)

    // The transitions of the viewer's pages that show each message's media and share it with its bubble, the newest
    // last; snapshot state, which each bubble reads for its own message.
    private val inViewer = mutableStateMapOf<Long, List<Transition<EnterExitState>>>()

    /**
     * Whether the media viewer shows the media of message [messageId] and shares it with its bubble
     * ([sharedMediaViewerBounds]): the bubble's media is then the side the viewer's grows out of, and shrinks back
     * into as the viewer leaves ([sharedMediaBounds]).
     */
    fun isInViewer(messageId: Long): Boolean = viewerTransition(messageId) != null

    /** The transition of the viewer's page that shares the media of message [messageId]; null while none does. */
    internal fun viewerTransition(messageId: Long): Transition<EnterExitState>? = inViewer[messageId]?.lastOrNull()

    /** The media last asked to open in the viewer ([opening]), until a page of the viewer shows it. */
    private var openingId by mutableStateOf<Long?>(null)

    /**
     * The media of message [messageId] is about to open in the viewer (a tap on it, or a screen reader's action): its
     * bubble sets up its side of the transform now ([sharedMediaBounds]), in the frame before the viewer composes,
     * so the transform starts from it as the viewer's first frame does.
     */
    fun opening(messageId: Long) {
        openingId = messageId
    }

    /** Whether the bubble of message [messageId] shares its media: about to open, or shown, in the viewer. */
    internal fun isShared(messageId: Long): Boolean = openingId == messageId || isInViewer(messageId)

    internal fun enterViewer(
        messageId: Long,
        transition: Transition<EnterExitState>,
    ) {
        inViewer[messageId] = inViewer[messageId].orEmpty() + transition
        if (openingId == messageId) openingId = null
    }

    internal fun leaveViewer(
        messageId: Long,
        transition: Transition<EnterExitState>,
    ) {
        val left = inViewer[messageId].orEmpty() - transition
        if (left.isEmpty()) inViewer.remove(messageId) else inViewer[messageId] = left
    }

    /** The corners the media of message [messageId] shows in its bubble; null while no bubble of it is laid out. */
    operator fun get(messageId: Long): CornerBasedShape? = published[messageId]?.shape

    internal fun publish(node: PublishedMediaShapeNode) {
        published[node.messageId] = node
    }

    /** Withdraws [node]'s shape, unless another bubble of its message has published one since. */
    internal fun withdraw(node: PublishedMediaShapeNode) {
        if (published[node.messageId] === node) published.remove(node.messageId)
    }
}

/**
 * The conversation's side of the container transform ([containerTransform]) of a photo, video or GIF between the
 * conversation and the media viewer (`docs/DESIGN_SYSTEM.md` §5): while the viewer, an overlay destination above the
 * conversation (`OverlayNavigator`), comes and goes, this content and the viewer's content of the same message
 * [messageId] share their bounds, which grow or shrink on the motion scheme's default spatial spring, the bubble's
 * media fading out above the viewer's and back in. Both are measured to the moving bounds, so a photo cropped in its
 * bubble uncrops as it grows. While they move they are drawn above both screens. This side keeps its own clip,
 * [shape], the media's clip in its bubble (the bubble's corners, square where a header or a caption joins the media),
 * scaled with it. The viewer's side morphs between [shape] and its own square corners, on the same spatial spring
 * ([sharedMediaViewerBounds]): [shape] is published for it in [LocalSharedMediaShapes], so both sides end on exactly
 * the bubble's corners, and nothing snaps when the transform ends. Neither side's corners take a mask: the overlay
 * clips both to a rectangle ([TransformCorners]).
 *
 * Each side simply comes and goes with its screen, sharing nothing, without the scopes (previews, tests, a screen
 * outside the `NavHost`), when not [enabled] (media the viewer does not show), with reduced motion
 * ([isReducedMotion]), and whenever the other side shows no content of [messageId] (the viewer paged to media the
 * conversation does not show, or that is not loaded yet).
 *
 * Only the bubble whose media is about to open ([SharedMediaShapes.opening], said by the conversation as it is asked
 * to open it) or a viewer's page shows ([SharedMediaShapes.isInViewer]) sets up its side of the transform; every other
 * one only publishes its corners. The transform runs as before, and the media of a conversation scrolling past costs
 * no transition, animation and shared state each.
 */
@Composable
fun Modifier.sharedMediaBounds(
    messageId: Long,
    shape: CornerBasedShape,
    enabled: Boolean = true,
): Modifier {
    val shapes =
        LocalSharedMediaShapes.current?.takeIf {
            enabled && LocalSharedTransitionScope.current != null && !isReducedMotion()
        } ?: return this
    val inViewer by remember(shapes, messageId) { derivedStateOf { shapes.isShared(messageId) } }
    return if (inViewer) {
        // The viewer is an overlay above the conversation, which stays on screen (core:ui's OverlayNavigator): the
        // media goes with the viewer, not with the conversation's own destination.
        val viewer = rememberViewerVisibility(shapes, messageId)
        // The bubble's side is scaled to the moving bounds, cropped as the bubble crops it, rather than measured anew
        // in every frame. It is drawn above the viewer's side, which never fades, and fades itself in the draw phase
        // on the fast effects spring, so it leaves the compositing early on the way in and is back early on the way
        // out; the viewer's side, measured to the bounds, is what uncrops the photo
        // (docs/audit/performance-review-2026-11.md, M1; m3-expressive-full-audit-2026-12.md, MV-01).
        containerTransformOf(
            SharedMediaKey(messageId),
            shape,
            FullBleedCounterpart,
            enabled = true,
            visibilityScope = viewer,
            resizeMode = BubbleResizeMode,
            fade = SharedFade.Above,
            // At the bubble while this side shows.
            viewport = ViewportClipping(shapes.viewports, atBubbleWhenShown = true),
            // The media clips itself to its corners in the bubble, inside the bounds.
            corners = TransformCorners.Content,
        ).then(PublishedMediaShapeElement(shapes, messageId, shape))
    } else {
        // No transform to set up: only the corners, for a viewer's page to read once it shows this media.
        then(PublishedMediaShapeElement(shapes, messageId, shape))
    }
}

/**
 * The media viewer's side of the container transform of [sharedMediaBounds]: full-bleed media of message [messageId],
 * with square corners, which morph from and back to the corners the media shows in its bubble, as the conversation
 * publishes them ([SharedMediaShapes]), so the way back ends on exactly those. Nothing is shared when not [enabled] (a
 * zoomed-in photo, which fades out with the screen instead).
 */
@Composable
fun Modifier.sharedMediaViewerBounds(
    messageId: Long,
    enabled: Boolean = true,
): Modifier {
    val shapes = LocalSharedMediaShapes.current
    val counterpart = remember(shapes, messageId) { viewerCounterpart(shapes, messageId) }
    val transition = LocalNavAnimatedVisibilityScope.current?.transition
    // A page that first composes while its screen is already on its way in (the viewer's first page came after the
    // overlay stopped waiting for it, core:ui's OVERLAY_ENTER_TIMEOUT_MILLIS) shares nothing until the way in ended:
    // it fades in with its screen, rather than its media jumping into the middle of a transform from the bubble. The
    // way out is the container transform again. Only such a page reads the transition's state in composition.
    val joinedLate =
        remember(transition) {
            transition != null &&
                transition.targetState == EnterExitState.Visible &&
                transition.currentState != EnterExitState.Visible
        }
    val comingIn = joinedLate && transition?.currentState != EnterExitState.Visible
    val shared =
        containerTransformOf(
            SharedMediaKey(messageId),
            FullBleedShape,
            counterpart,
            enabled && !comingIn,
            fade = SharedFade.Opaque,
            // At the bubble while this side, the viewer's, does not show.
            viewport = shapes?.let { ViewportClipping(it.viewports, atBubbleWhenShown = false) },
            corners = TransformCorners.Layers,
        )
    // The bubble's media follows this page's coming and going, on the same transition.
    if (shared !== this && shapes != null && transition != null) {
        DisposableEffect(shapes, messageId, transition) {
            shapes.enterViewer(messageId, transition)
            onDispose { shapes.leaveViewer(messageId, transition) }
        }
    }
    return shared
}

/**
 * The bubble's side of the media viewer's coming and going, for its media of message [messageId]: while a viewer's page
 * shares that media ([SharedMediaShapes.viewerTransition]), the inverse of that page's transition, a child of it, so
 * the bubble's media goes as the viewer's comes and comes back as it goes, frame by frame on one transition, which the
 * container transform needs to move its bounds; shown, without a transition of its own, otherwise. Only the bubbles
 * whose media the viewer takes or gives back compose again.
 */
@OptIn(ExperimentalTransitionApi::class) // createChildTransition: the bubble's side follows the viewer's transition.
@Composable
private fun rememberViewerVisibility(
    shapes: SharedMediaShapes,
    messageId: Long,
): AnimatedVisibilityScope {
    val viewer by remember(shapes, messageId) { derivedStateOf { shapes.viewerTransition(messageId) } }
    val transition =
        viewer?.createChildTransition(label = "sharedMedia") { state ->
            if (state == EnterExitState.Visible) EnterExitState.PostExit else EnterExitState.Visible
        } ?: updateTransition(EnterExitState.Visible, label = "sharedMedia")
    return remember(transition) { ViewerVisibility(transition) }
}

/** An [AnimatedVisibilityScope] of [transition], which content stays composed through. */
private class ViewerVisibility(
    override val transition: Transition<EnterExitState>,
) : AnimatedVisibilityScope

/**
 * A container transform between two destinations of the `NavHost` (`docs/DESIGN_SYSTEM.md` §5): while it moves between
 * them, this content and the other destination's content of the same [key] share their bounds, which grow into the
 * whole screen on the motion scheme's slow spatial spring and shrink back on its default one (§5.1, Q-03, as
 * material3's full-screen search bar expands and collapses), the two crossfading on its default effects spring. Both
 * are measured to the moving bounds. While they move they are drawn above both screens, clipped to a shape that
 * morphs from [counterpartShape], the other side's corners, to [shape], this side's, on the same spatial springs: e.g.
 * from a floating action button's corners to a screen's square ones and back.
 *
 * Each side simply comes and goes with its screen, sharing nothing, without the scopes (previews, tests, a screen
 * outside the `NavHost`), when not [enabled], with reduced motion ([isReducedMotion]), and whenever the other side
 * shows no content of [key]. [key] must be equal on both sides and on no other content, e.g. a data object.
 *
 * With [fixedLayout], this side is the whole screen, which grows out of the other side and shrinks back into it, and
 * is laid out at the size it ends at (from the transform's lookahead) and revealed by
 * the moving bounds from their top start, so its layout is measured once and every frame of the transform only clips
 * it; without, it is measured anew at every frame's bounds. A whole screen (New chat, search, a profile) keeps its
 * layout, as measuring its lists, bars and text anew in every frame made the transform stutter; small content (a
 * button, a photo) is measured anew.
 */
@Composable
fun Modifier.containerTransform(
    key: Any,
    shape: CornerBasedShape,
    counterpartShape: CornerBasedShape,
    enabled: Boolean = true,
    fixedLayout: Boolean = false,
): Modifier =
    // Stage 3.3 (owner direction + recorded bug): full-screen container
    // transforms are off. Every caller is a whole screen growing out of a
    // button/avatar (search, New chat, the header pages, profile/info):
    // the shared-bounds morph on the slow spring, crossfading two
    // translucent screens in the overlay, produced blank frames (only the
    // shell bar and the floating button icon), ghost double-exposure, and
    // keyboard-inset misalignment inside the scaled screen, repeatably on
    // search in/out. Those screens now use the one centre-expand
    // transition like every pushed page. Media bounds (sharedMediaBounds)
    // do not come through here and keep their transform.
    this

/**
 * [containerTransform] with the other side's corners read while the bounds move, in the draw phase ([counterpart]).
 * Returns this modifier itself when nothing is shared.
 */
@Composable
private fun Modifier.containerTransformOf(
    key: Any,
    shape: CornerBasedShape,
    counterpart: () -> CornerBasedShape,
    enabled: Boolean,
    fixedLayout: Boolean = false,
    visibilityScope: AnimatedVisibilityScope? = LocalNavAnimatedVisibilityScope.current,
    resizeMode: SharedTransitionScope.ResizeMode = RemeasureToBounds,
    fade: SharedFade = SharedFade.Crossfade,
    screenGrowth: Boolean = false,
    isScreen: Boolean = false,
    viewport: ViewportClipping? = null,
    corners: TransformCorners = TransformCorners.Overlay,
): Modifier {
    val transitionScope = LocalSharedTransitionScope.current
    val shares = enabled && !isReducedMotion()
    if (transitionScope == null || visibilityScope == null || !shares) return this
    val motionScheme = MaterialTheme.motionScheme
    val spatial = motionScheme.defaultSpatialSpec<Float>()
    // With [screenGrowth], growing into the whole screen runs on the slow spatial spring: the screen's side coming, or
    // the other side going (Q-03). The media viewer keeps the default one until its benchmark says otherwise (§5.1).
    val growing = if (screenGrowth) motionScheme.slowSpatialSpec<Float>() else spatial
    // This side's share of the transition: 1 while it shows, 0 while the other side does; drives the corners.
    val shown =
        visibilityScope.transition.animateFloat(
            transitionSpec = { if ((targetState == EnterExitState.Visible) == isScreen) growing else spatial },
            label = "containerTransformShape",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
    val clip =
        remember(shape, counterpart, shown, viewport, corners) {
            corners.overlayClip(counterpart, shape, viewport) { shown.value }
        }
    val boundsSpec = motionScheme.defaultSpatialSpec<Rect>()
    val growingBounds = if (screenGrowth) motionScheme.slowSpatialSpec<Rect>() else boundsSpec
    // The bounds grow on the slow spring and shrink on the default one, whichever side is measured.
    val boundsTransform =
        remember(boundsSpec, growingBounds) {
            BoundsTransform { initial, target -> if (target.area() > initial.area()) growingBounds else boundsSpec }
        }
    val target = remember { TargetConstraints() }
    val effects = motionScheme.defaultEffectsSpec<Float>()
    val bounds =
        with(transitionScope) {
            this@containerTransformOf.sharedBounds(
                sharedContentState = rememberSharedContentState(key),
                animatedVisibilityScope = visibilityScope,
                enter = fade.enter(effects),
                exit = fade.exit(effects),
                boundsTransform = boundsTransform,
                resizeMode = resizeMode,
                zIndexInOverlay = fade.zIndexInOverlay,
                clipInOverlayDuringTransition = clip,
            )
        }
    val shared = bounds.cornersInside(corners, counterpart, shape) { shown.value }
    return when {
        fixedLayout -> shared.measuredAtTarget(target)
        fade == SharedFade.Above -> shared.fadedInDraw(visibilityScope)
        else -> shared
    }
}

private fun Rect.area(): Float = width * height

/** The constraints content gets in the lookahead pass: those it ends the transform with. Read in the layout phase. */
private class TargetConstraints {
    var value: Constraints? = null
}

/**
 * Measures the content with the constraints of the lookahead pass ([target]) whatever the moving bounds give it, and
 * places it at their top start: as the constraints stay the same in every frame, Compose keeps its measurement, and
 * only this layout runs again.
 */
private fun Modifier.measuredAtTarget(target: TargetConstraints): Modifier =
    layout { measurable, constraints ->
        if (isLookingAhead) target.value = constraints
        val placeable = measurable.measure(target.value ?: constraints)
        layout(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height)) {
            placeable.place(0, 0)
        }
    }

/** How a bubble's media follows the moving bounds: scaled to fill them, cropped as the bubble shows it. */
private val BubbleResizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.Crop)

/** Square corners, as full-bleed media has them in the media viewer: a [CornerBasedShape] the transform can morph. */
val FullBleedShape: CornerBasedShape = RoundedCornerShape(ZeroCornerSize)

/** The viewer's square corners, which media in a bubble morphs to and from. */
private val FullBleedCounterpart: () -> CornerBasedShape = { FullBleedShape }

/**
 * The corners the viewer's media of message [messageId] morphs from and back to: those its bubble publishes in
 * [shapes], read whenever the clip is drawn; square while there are none.
 */
internal fun viewerCounterpart(
    shapes: SharedMediaShapes?,
    messageId: Long,
): () -> CornerBasedShape = { shapes?.get(messageId) ?: FullBleedShape }

/** What the two sides of a container transform of message [messageId] share. */
@Immutable
private data class SharedMediaKey(
    val messageId: Long,
)

/** Publishes [shape] in [shapes] as the corners of message [messageId]'s media, while it is in the layout. */
private data class PublishedMediaShapeElement(
    val shapes: SharedMediaShapes,
    val messageId: Long,
    val shape: CornerBasedShape,
) : ModifierNodeElement<PublishedMediaShapeNode>() {
    override fun create() = PublishedMediaShapeNode(shapes, messageId, shape)

    override fun update(node: PublishedMediaShapeNode) = node.update(shapes, messageId, shape)

    override fun InspectorInfo.inspectableProperties() {
        name = "publishedMediaShape"
        properties["messageId"] = messageId
        properties["shape"] = shape
    }
}

/**
 * [shape] in [shapes] for message [messageId], from the moment the node is attached until it is detached: no
 * composition effect per bubble, and nothing kept for bubbles that left.
 */
internal class PublishedMediaShapeNode(
    private var shapes: SharedMediaShapes,
    var messageId: Long,
    var shape: CornerBasedShape,
) : Modifier.Node() {
    override fun onAttach() = shapes.publish(this)

    override fun onDetach() = shapes.withdraw(this)

    fun update(
        shapes: SharedMediaShapes,
        messageId: Long,
        shape: CornerBasedShape,
    ) {
        if (isAttached) this.shapes.withdraw(this)
        this.shapes = shapes
        this.messageId = messageId
        this.shape = shape
        if (isAttached) shapes.publish(this)
    }
}

/**
 * How a side of a shared media's transform is clipped toward the conversation's [viewports] ([viewportClip]): at the
 * bubble while the side shows when [atBubbleWhenShown] (the bubble's side), while it does not otherwise (the viewer's).
 */
internal data class ViewportClipping(
    val viewports: SharedMediaViewports,
    val atBubbleWhenShown: Boolean,
) {
    fun atBubble(shown: Float): Float = if (atBubbleWhenShown) shown else 1f - shown
}

/**
 * A rounded rectangle over the shared bounds whose corners go from those of [from] to those of [to] as [fraction] goes
 * from 0 to 1, both read while the bounds move, in the draw phase ([CornerMorph]). A spring's overshoot is kept
 * within the two.
 */
internal class MorphingClip(
    private val from: () -> CornerBasedShape,
    private val to: CornerBasedShape,
    private val fraction: () -> Float,
) : SharedTransitionScope.OverlayClip {
    private val path = Path()

    override fun getClipPath(
        sharedContentState: SharedTransitionScope.SharedContentState,
        bounds: Rect,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Path {
        val t = fraction().coerceIn(0f, 1f)
        // One rounded rectangle, never a path operation. The renderer clips to it directly while its corners share
        // one radius, as those of the screens and buttons this morphs between do; one whose corners differ, it draws
        // through a mask it makes in every frame, so media morphs its corners in layers instead (TransformCorners).
        path.rewind()
        path.addRoundRect(CornerMorph(from(), to).at(t, bounds, layoutDirection, density))
        return path
    }
}
