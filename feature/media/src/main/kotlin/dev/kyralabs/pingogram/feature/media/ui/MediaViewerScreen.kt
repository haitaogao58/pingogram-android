package dev.kyralabs.pingogram.feature.media.ui

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.material3.Icon
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSnackbarHost as SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.PreviewParameter
import dev.kyralabs.pingogram.core.domain.model.FileState
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassBackdrop
import dev.kyralabs.pingogram.core.ui.glass.glassBackdropSource
import dev.kyralabs.pingogram.core.ui.glass.rememberGlassBackdrop
import dev.kyralabs.pingogram.core.ui.navigation.CoverBelow
import dev.kyralabs.pingogram.core.ui.navigation.PostponeOverlayEnter
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.preview.PingogramVariantPreviews
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.core.ui.theme.PingogramDarkTheme
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.core.ui.theme.pagePopProgressSpec
import dev.kyralabs.pingogram.core.ui.theme.pagePushProgressSpec
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.transition.rememberEnterSettled
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.ui.preview.MediaViewerPreviewStates
import dev.kyralabs.pingogram.feature.media.ui.preview.PreviewImages
import dev.kyralabs.pingogram.feature.media.ui.zoom.ViewerZoomIndicator
import dev.kyralabs.pingogram.feature.media.ui.zoom.ZoomState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The full-screen media viewer (`REQUIREMENTS.md` FR-C10; `docs/DESIGN_SYSTEM.md` §5–6, §9): a full-bleed [Scaffold]
 * on the theme's `scrim`, edge to edge, in the dark theme of the app's colors ([PingogramDarkTheme]), as immersive
 * media is.
 *
 * - **Pages**: a [HorizontalPager] of [MediaViewerUiState.Content.items], keyed by message id, so loading older media
 *   in front keeps the page shown; newer media to the end. Each page is a [MediaPage]. The page the pager settles on
 *   goes to the view model ([MediaViewerEvent.PageSettled]). While the photo is zoomed in, the pager does not turn.
 * - **Chrome**: [ViewerTopBar] (back, sender and date, "3 of 120") and [ViewerBottomBar] (caption, a video's controls,
 *   and the floating toolbar of actions, [ViewerToolbar]: Forward, Share and Save where Telegram allows them, and
 *   More with "Show in chat", Copy and Delete where TDLib allows it), faded in and out on the motion scheme's effects
 *   springs when the media is tapped; hidden, the system bars hide too ([ImmersiveSystemBars]). Delete asks first
 *   ([DeleteMediaDialog]); on Android 8–9 the reason for the storage permission shows when the state asks for it
 *   ([StorageRationaleDialog]).
 * - **Leaving**: predictive back ([PredictiveBackDismiss]) shrinks the content towards 90% and fades the background
 *   with the gesture; a swipe down (or up) while not zoomed moves the content with the finger and fades the background,
 *   closing past a threshold or with a fling, else springing back on the default spatial spring ([DismissState]).
 *   Both call [onBack]. With animations off (reduced motion), the springs snap.
 * - **States**: a [LoadingIndicator] while the first media loads, an error with "Try again", and "This media is no
 *   longer available"; the top bar's back button in each. As an overlay destination, the viewer comes in only once it
 *   is past loading ([PostponeOverlayEnter]), so the opened photo has a page to grow into.
 * - **Keyboard and mouse** (`docs/DESIGN_SYSTEM.md` §9): the pages take the focus as they show; Left and Right turn
 *   them (mirrored in right-to-left layouts), Space plays or pauses a video ([pagesKeys]); +, − and 0 zoom the photo
 *   and Esc closes the viewer wherever the focus is ([viewerKeys]); the wheel with Ctrl zooms around the pointer.
 * - **Accessibility**: each page says what it is ("Photo, 3 of 120, Ada Lovelace, Oct 18, 9:41 AM, caption"), and
 *   offers turning to the older and newer page, zooming in and out, and showing a spoiler as custom actions; a tap
 *   (double tap with TalkBack) shows or hides the chrome.
 *
 * @param videoSurface draws the player's video in the page of the item in the player; the route passes Media3's
 *   `PlayerSurface`, previews and tests nothing.
 */
@Composable
internal fun MediaViewerScreen(
    state: MediaViewerUiState,
    onEvent: (MediaViewerEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    videoSurface: @Composable (Modifier) -> Unit = {},
    canPictureInPicture: Boolean = false,
    dragOut: MediaDragOut? = null,
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
) {
    // The photo grows out of its bubble into its page: the viewer comes in once it has one.
    PostponeOverlayEnter(ready = state !is MediaViewerUiState.Loading)
    val appDark = isDarkTheme()
    PingogramDarkTheme {
        val content = state as? MediaViewerUiState.Content
        val settled = rememberEnterSettled()
        // The player's surface comes once the way in has settled, not inside the box the container transform measures
        // again in every frame of it; until then the page shows the video's thumbnail, as before its first frame.
        val surface = if (settled) videoSurface else NoVideoSurface
        val chrome = rememberSaveable(saver = ChromeState.Saver) { ChromeState() }
        val touchExploration = rememberTouchExploration()
        SideEffect { chrome.keptShown = touchExploration }
        val dismiss = rememberDismissState()
        // Every way out closes the viewer once, however quickly the next one follows (DismissState.dismiss).
        val leave = remember(dismiss, onBack) { { dismiss.dismiss(onBack) } }
        // Stage 7.0 抖音版（默认开，actions.douyinStyle）：无顶/底栏、竖滑翻页、右侧栏 chrome；
        // 原版完整保留。切换只换 chrome/pager 方向，ViewModel/播放器不重建、进度不丢。
        val douyin = content?.actions?.douyinStyle == true
        ImmersiveSystemBars(hidden = content != null && !chrome.visible && !douyin, appDark = appDark)
        val zoom = remember { ZoomState() }
        val zoomed by remember(zoom) { derivedStateOf { zoom.isZoomed } }
        val commentsOpen = content != null && content.comments !is MediaCommentsState.Closed
        var moreOpen by remember { mutableStateOf(false) }
        // Stage 8.0 双指清屏 + 长按两侧调速锁定（与刷视频流共用覆盖层）。
        val immersive = rememberDouyinImmersiveState()
        // Stage 9.2 返回分层：评论抽屉/菜单/清屏开着时返回先关覆盖层回图片界面，
        // 页面级预测返回禁用；都关了再返回才退媒体页回对话。
        val overlayOpen = commentsOpen || moreOpen || immersive.clearScreen
        PredictiveBackDismiss(dismiss, onBack, enabled = !overlayOpen)
        BackHandler(enabled = overlayOpen) {
            when {
                commentsOpen -> onEvent(MediaViewerEvent.CloseComments)
                moreOpen -> moreOpen = false
                else -> immersive.clearScreen = false
            }
        }
        val toastScope = rememberCoroutineScope()
        val toast: (String) -> Unit = remember(snackbarHostState, toastScope) {
            { message -> toastScope.launch { snackbarHostState.showSnackbar(message) } }
        }
        // 双击爱心爆裂动画（抖音同款）；已点赞只爆裂不取消。
        var heartBurstKey by remember { mutableIntStateOf(0) }
        var heartBurstVisible by remember { mutableStateOf(false) }
        LaunchedEffect(heartBurstKey) {
            if (heartBurstKey > 0) {
                heartBurstVisible = true
                delay(650)
                heartBurstVisible = false
            }
        }
        val onDoubleTapHeart: () -> Unit = {
            heartBurstKey++
            if (content?.current?.heartChosen == false) onEvent(MediaViewerEvent.ToggleHeart)
        }
        // 抖音版视频循环：播到尾（playing→停且进度≈1）自动重播。播放层另有 setLoopVideos
        // 可由 ViewModel 接线走 Exo REPEAT_MODE_ONE（无缝）；此处 UI 兜底保证抖音版必循环、
        // 原版播一次不回归。用户恰在 ≥99.9% 处暂停会被当作播完重播（极小概率，已注明）。
        var wasPlaying by remember { mutableStateOf(false) }
        val playbackNow = content?.playback
        LaunchedEffect(douyin, playbackNow?.messageId, playbackNow?.isPlaying) {
            val pb = playbackNow
            if (
                douyin && pb != null && wasPlaying && !pb.isPlaying && pb.showsFrame &&
                pb.progress() >= 0.999f && content.current.media is ViewerMedia.Clip
            ) {
                onEvent(MediaViewerEvent.PlayPause)
            }
            wasPlaying = pb?.isPlaying == true
        }
        val scrim = MaterialTheme.colorScheme.scrim
        // Stage 6.1 (owner: 媒体页也是): the pages themselves are the recorded backdrop, so the
        // top/bottom chrome refracts the photo under it like every other floating pill. The
        // recording wraps only the pages; chrome sits in Scaffold slots outside it and samples
        // via LocalGlassBackdrop — the chat screen's exact position relationship. Paging moves
        // the recorded layer, so sampling follows the page turn. A playing video's surface is
        // not Compose-drawn and cannot be recorded; its thumbnail/minithumbnail layers under it
        // are, so video chrome refracts those (same colours, softened by the glass blur).
        val mediaBackdrop = rememberGlassBackdrop()
        BoxWithConstraints(modifier.fillMaxSize().viewerKeys(zoom, zoomable = content?.current?.zooms == true, leave)) {
            val height = constraints.maxHeight.toFloat()
            Box(Modifier.matchParentSize().drawBehind { drawRect(scrim, alpha = 1f - dismiss.fraction(height)) })
            // The opaque scrim hides the screen below while nothing drags or gestures the viewer away: it is not drawn
            // under it then, nor its stickers and indicators played (docs/PERFORMANCE.md, "Overdraw").
            val opaque = remember(dismiss, height) { { dismiss.fraction(height) == 0f } }
            CoverBelow(opaque)
            Scaffold(
                topBar = {
                  if (!douyin) CompositionLocalProvider(LocalGlassBackdrop provides mediaBackdrop) {
                    Chrome(visible = chrome.visible || content == null, dismiss, height) {
                        // The position comes with the neighbouring pages, once the way in has settled.
                        ViewerTopBar(content?.current, content?.takeIf { settled }?.position, leave)
                    }
                  }
                },
                bottomBar = {
                  if (!douyin) CompositionLocalProvider(LocalGlassBackdrop provides mediaBackdrop) {
                    if (content != null) {
                        // While zoomed the zoom's indicator takes the toolbar's place (board 25).
                        Chrome(visible = chrome.visible && !zoomed, dismiss, height, afterEnter = true) {
                            ViewerBottomBar(
                                content.current,
                                content.playback,
                                onEvent,
                                modifier = Modifier.testTag(MEDIA_VIEWER_SETTLED_TEST_TAG),
                                actions = actionsOf(content, onEvent),
                                canPictureInPicture = canPictureInPicture,
                            )
                        }
                    }
                  }
                },
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                // The media is full bleed; the chrome takes its own insets.
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
            ) { innerPadding ->
                if (douyin) {
                    // 抖音版：无下滑关闭/上滑 PiP（返回箭头 + 系统返回退出，PiP 走小按钮）；
                    // 评论抽屉/···菜单打开时锁翻页（竖滑+横滑），抽屉/菜单手势不误触 pager。
                    CompositionLocalProvider(LocalGlassBackdrop provides mediaBackdrop) {
                      // Stage 8.0 手势挂祖先 Box（sibling 全屏命中会饿死 pager/按钮）。
                      val immersiveGestures = rememberDouyinImmersiveGestures(
                          enabled = content.current.media is ViewerMedia.Clip && !commentsOpen && !moreOpen,
                          currentSpeed = content.actions.speed,
                          onEvent = onEvent,
                          state = immersive,
                      )
                      Box(Modifier.fillMaxSize().then(immersiveGestures)) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(mediaBackdrop)) {
                            ViewerContent(
                                state, chrome, zoom, onEvent, surface, Modifier.fillMaxSize(), dragOut,
                                douyin = true,
                                pagingEnabled = !commentsOpen && !moreOpen,
                                onDoubleTapHeart = onDoubleTapHeart,
                                onLongPress = { if (immersive.adjustingSpeed == null) moreOpen = true },
                            )
                        }
                        DouyinChrome(
                            content = content,
                            onEvent = onEvent,
                            onBack = leave,
                            canPictureInPicture = canPictureInPicture,
                            zoomed = zoomed,
                            toast = toast,
                            moreOpen = moreOpen,
                            onMoreOpenChange = { moreOpen = it },
                            onOpenProfile = onOpenProfile,
                            onOpenChatInfo = onOpenChatInfo,
                            clearScreen = immersive.clearScreen,
                            onSpeedChosen = { immersive.lockedSpeed = it.takeIf { s -> s != 1f } },
                        )
                        DouyinImmersiveOverlay(content = content, onEvent = onEvent, state = immersive)
                        AnimatedVisibility(
                            visible = heartBurstVisible && !immersive.clearScreen,
                            enter = scaleIn(initialScale = 0.4f) + fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.Center),
                        ) {
                            Icon(
                                painter = painterResource(UiR.drawable.ic_favorite_filled),
                                contentDescription = null,
                                tint = Color(0xFFFE2C55),
                                modifier = Modifier.size(96.dp),
                            )
                        }
                        MediaCommentsDrawer(content, onEvent)
                      }
                    }
                } else {
                // A swipe up takes a playing video into picture-in-picture instead of closing the viewer.
                val swipeUp = { onEvent(MediaViewerEvent.PictureInPicture) }
                val exits = DismissExits(height, onBack, swipeUp.takeIf { canPictureInPicture && content.playsVideo })
                DismissibleContent(dismiss, zoom, exits) {
                    Box(Modifier.fillMaxSize().glassBackdropSource(mediaBackdrop)) {
                        ViewerContent(state, chrome, zoom, onEvent, surface, Modifier.padding(innerPadding), dragOut)
                    }
                    // Inside the dismissible content, so a swipe that starts on them still closes or goes to PiP.
                    if (content != null) {
                        CompositionLocalProvider(LocalGlassBackdrop provides mediaBackdrop) {
                            CenterChrome(content, chrome, dismiss, height, onEvent)
                        }
                    }
                }
                }
            }
            CompositionLocalProvider(LocalGlassBackdrop provides mediaBackdrop) {
                ViewerZoomIndicator(zoom, visible = chrome.visible && !immersive.clearScreen)
            }
        }
        if (content != null) ViewerDialogs(content, onEvent)
    }
}

/**
 * The toolbar of actions on the current item of [content] ([ViewerToolbar]), with its full file's state for a Share,
 * Save or Copy that waits for it; Copy for photos only, the speed for videos only.
 */
private fun actionsOf(
    content: MediaViewerUiState.Content,
    onEvent: (MediaViewerEvent) -> Unit,
): @Composable () -> Unit {
    val media = content.current.media
    val file = ItemFile(media.fileId, content.files[media.fileId])
    val speed = content.actions.speed.takeIf { media is ViewerMedia.Clip }
    return {
        ViewerToolbar(content.actions, photoFileId = (media as? ViewerMedia.Image)?.fileId, file, speed, onEvent)
    }
}

/**
 * Where a drag of the page leaves to: down past a threshold of the page's [height], or with a fling, closes the viewer
 * ([onBack]); up hands the playing video to picture-in-picture ([onSwipeUp]) where it can, else it closes too.
 */
private class DismissExits(
    val height: Float,
    val onBack: () -> Unit,
    val onSwipeUp: (() -> Unit)?,
)

/**
 * [content] following [dismiss]: shrunk by a predictive back gesture, and moved by a vertical drag, which leaves
 * through [exits], else springs back on the motion scheme's default spatial spring. No drag while the photo is zoomed
 * in ([zoom]): it pans the photo then.
 */
@Composable
private fun DismissibleContent(
    dismiss: DismissState,
    zoom: ZoomState,
    exits: DismissExits,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val zoomed by remember(zoom) { derivedStateOf { zoom.isZoomed } }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .followingDismiss(dismiss)
                .layoutFollowingDismiss(dismiss)
                .draggable(
                    state = dismiss.draggableState,
                    orientation = Orientation.Vertical,
                    enabled = !zoomed && !dismiss.isDismissed,
                    onDragStarted = { dismiss.onDragStarted() },
                    onDragStopped = { velocity ->
                        dismiss.onDragStopped(
                            velocity,
                            exits.height,
                            settle,
                            scope,
                            exits.onSwipeUp,
                            onDismiss = exits.onBack,
                        )
                    },
                ),
        content = content,
    )
}

/**
 * The pages, or what shows instead of them. [modifier] keeps the states clear of the chrome; the pages ignore it. Until
 * the way in has settled ([rememberEnterSettled]), only the opened item's page: the neighbouring pages TDLib sends
 * meanwhile wait, so their coming neither composes the pager again nor composes their pages in the frames of the
 * container transform.
 */
@Composable
private fun ViewerContent(
    state: MediaViewerUiState,
    chrome: ChromeState,
    zoom: ZoomState,
    onEvent: (MediaViewerEvent) -> Unit,
    videoSurface: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    dragOut: MediaDragOut? = null,
    douyin: Boolean = false,
    pagingEnabled: Boolean = true,
    onDoubleTapHeart: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
) {
    OpenMediaTraceEffect(shown = state is MediaViewerUiState.Content)
    when (state) {
        MediaViewerUiState.Loading -> {
            val resources = LocalResources.current
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                DelayedLoadingIndicator(
                    Modifier.semantics { contentDescription = resources.getString(R.string.media_loading) },
                )
            }
        }

        is MediaViewerUiState.Error -> {
            ViewerError(state.error, onRetry = { onEvent(MediaViewerEvent.Retry) }, modifier)
        }

        MediaViewerUiState.Unavailable -> {
            ViewerUnavailable(modifier)
        }

        is MediaViewerUiState.Content -> {
            // Only what the pages show: the toolbar's actions, which come in while the viewer opens, as a state.
            val actions = rememberUpdatedState(state.actions)
            val pages =
                if (rememberEnterSettled()) {
                    PagerContent(state.items, state.currentIndex, state.count, state.files, state.playback, actions)
                } else {
                    PagerContent(persistentListOf(state.current), 0, null, state.files, state.playback, actions)
                }
            MediaPager(
                pages, chrome, zoom, onEvent, videoSurface, dragOut,
                douyin = douyin,
                pagingEnabled = pagingEnabled,
                onDoubleTapHeart = onDoubleTapHeart,
                onLongPress = onLongPress,
            )
        }
    }
}

/**
 * The chrome's bars, shown while [visible], fading in on the default and out on the fast effects spring, and with
 * the background while a gesture closes the viewer (on a page [height] pixels tall).
 */
@Composable
internal fun Chrome(
    visible: Boolean,
    dismiss: DismissState,
    height: Float,
    modifier: Modifier = Modifier,
    afterEnter: Boolean = false,
    content: @Composable () -> Unit,
) {
    // The bottom bar waits for the way in to end (rememberEnterSettled), then fades in; the top bar shows from the
    // start.
    if (afterEnter && !rememberEnterSettled()) return
    val motionScheme = MaterialTheme.motionScheme
    val visibleState = remember { MutableTransitionState(visible && !afterEnter) }
    visibleState.targetState = visible
    AnimatedVisibility(
        visibleState = visibleState,
        modifier = modifier.graphicsLayer { alpha = 1f - dismiss.fraction(height) },
        enter = fadeIn(motionScheme.defaultEffectsSpec()),
        exit = fadeOut(motionScheme.fastEffectsSpec()),
    ) {
        content()
    }
}

/**
 * The pages of [content], starting on its current item and keyed by message id; the page settled on goes to [onEvent]
 * by its message id and resets [zoom]. Only the settled page of a shown photo zooms, and only it moves between the
 * viewer and its bubble. A tap shows a spoiler, or else shows or hides [chrome]. With [dragOut], the settled page's
 * file can be dragged into another app where Telegram lets it leave the chat ([MediaActions.canSave]). Once the way in
 * has settled, the pages beside the shown one are composed too, so a swipe finds them decoded.
 */
@Composable
private fun MediaPager(
    content: PagerContent,
    chrome: ChromeState,
    zoom: ZoomState,
    onEvent: (MediaViewerEvent) -> Unit,
    videoSurface: @Composable (Modifier) -> Unit,
    dragOut: MediaDragOut? = null,
    douyin: Boolean = false,
    pagingEnabled: Boolean = true,
    onDoubleTapHeart: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
) {
    val zoomed by remember(zoom) { derivedStateOf { zoom.isZoomed } }
    val pagerState = rememberViewerPagerState(content.currentIndex, content.items)
    val shownId by rememberSettledPage(pagerState, content.items, zoom, onEvent)
    val scope = rememberCoroutineScope()
    // Taps, keys and screen readers turn the page as a swipe settles: on the default spatial spring.
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val turn: suspend (Int) -> Unit = { pagerState.animateScrollToPage(it, animationSpec = spec) }
    // Stage 7.4：抖音版横滑跟手横移量（px，draw 阶段读不重组）；松手翻页/回正后归零。
    val swipeOffset = remember { Animatable(0f) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // 横滑与竖滑同一把锁：缩放（横滑先平移图片、不切页）、评论抽屉/菜单打开时都不切。
    val horizontalEnabled = douyin && !zoomed && pagingEnabled
    LaunchedEffect(horizontalEnabled) {
        // 手势中途被锁（缩放/抽屉/切原版）时横移量直接归零，不留半截偏移。
        if (!horizontalEnabled) swipeOffset.snapTo(0f)
    }
    // Stage 7.0：抖音版竖滑（VerticalPager）翻全聊天媒体，原版横滑；同一 PagerState，
    // 切换样式不丢当前页/播放进度。缩放时锁页；评论抽屉打开时锁页（pagingEnabled=false）。
    // Stage 7.4：抖音版另加横滑切上一条/下一条（douyinHorizontalSwipe 驱动同一
    // PagerState），图片视频都支持；原版 HorizontalPager 本就有横滑，不动。
    val pageContent: @Composable PagerScope.(Int) -> Unit = { page ->
        val item = content.items[page]
        val isShown = item.messageId == shownId
        val pageZoom = zoom.takeIf { isShown && item.media is ViewerMedia.Image && !item.isHidden }
        val onTap = if (douyin) douyinPageTap(item, onEvent) else pageTap(item, chrome, onEvent)
        val info = PageInfo(item, page, content.items.size, content.count?.positionOf(page))
        val playback = content.playback?.takeIf { it.messageId == item.messageId }
        val onHold = { held: Boolean -> onEvent(MediaViewerEvent.HoldLivePhoto(item.messageId, held)) }
        val live = LiveActions(playing = playback != null, onHold).takeIf { item.isLivePhoto }
        MediaPage(
            item = item,
            files = content.files,
            playback = playback,
            onTap = onTap,
            onPlay = { onEvent(MediaViewerEvent.PlayPause) },
            onCancelStream = { onEvent(MediaViewerEvent.CancelStream) },
            videoSurface = videoSurface,
            sharesBounds = isShown,
            onSideTap =
                if (douyin) {
                    null
                } else {
                    sideTurn(page, content.items.size) { scope.launch { turn(it) } }
                        .takeIf { !item.isHidden && !chrome.keptShown }
                },
            modifier =
                Modifier.pageSemantics(
                    page = info,
                    chromeVisible = douyin || chrome.visible,
                    zoomed = isShown && zoomed,
                    actions =
                        pageActions(
                            info,
                            pageZoom,
                            isShown && zoomed,
                            scope,
                            live,
                            if (isShown) content.actions.value else null,
                            onEvent,
                            turn,
                        ),
                    onTap = onTap.takeUnless { chrome.keptShown && !item.isHidden },
                ),
            zoom = pageZoom,
            onHold = onHold.takeIf { item.isLivePhoto },
            // 抖音版长按开菜单，与拖出文件手势冲突，故抖音版不拖出。
            onDragOut = if (douyin) null else dragOut.forPage(content.files, item, isShown) { content.actions.value.canSave },
            onDoubleTap = onDoubleTapHeart.takeIf { douyin && isShown },
            onLongPress = onLongPress.takeIf { douyin && isShown },
        )
    }
    val baseModifier =
        Modifier.fillMaxSize().pagesKeys(pagerState, content.current, content.playback, zoom, onEvent)
    // 横滑手势在外层、graphicsLayer 横移在内层：手势坐标不随页面横移漂移，无反馈环。
    val pagerModifier =
        if (douyin) {
            baseModifier
                .douyinHorizontalSwipe(horizontalEnabled, rtl, pagerState, swipeOffset, scope)
                .graphicsLayer { translationX = swipeOffset.value }
        } else {
            baseModifier
        }
    val beyond = if (rememberEnterSettled()) 1 else 0
    if (douyin) {
        VerticalPager(
            state = pagerState,
            modifier = pagerModifier,
            pageSpacing = MaterialTheme.spacing.large,
            beyondViewportPageCount = beyond,
            userScrollEnabled = !zoomed && pagingEnabled,
            key = { index -> content.items[index].messageId },
            pageContent = pageContent,
        )
    } else {
        HorizontalPager(
            state = pagerState,
            modifier = pagerModifier,
            pageSpacing = MaterialTheme.spacing.large,
            beyondViewportPageCount = beyond,
            userScrollEnabled = !zoomed && pagingEnabled,
            key = { index -> content.items[index].messageId },
            pageContent = pageContent,
        )
    }
}

/**
 * Stage 7.4 抖音版横滑切上一条/下一条（特皮反馈：竖滑版无法左右滑动，图片视频都一样）。
 * 竖滑仍是 [VerticalPager] 本体；本手势只在横向意图明确时认领，松手驱动同一
 * [pagerState] 翻一页（与竖滑/原版共用 PagerState 与 ViewModel，播放进度、相册分段
 * 指示都走既有 settled 回写，不另设状态）。认领后页面跟手横移（[offset]，由调用方
 * graphicsLayer 画），松手达阈值或甩动则翻页且横移同 iOS 曲线（pagePushProgressSpec，
 * 320ms CubicBezier(0.32,0.72,0,1)）回正，未达阈值横移回弹（pagePopProgressSpec）不翻页，
 * 可拖回取消。首/末条向外拖带阻力、松手回弹。
 *
 * 手势仲裁（Main pass，本层在 pager 外层，内层先处理）：
 * - 竖向先占优或移动已被内层消费（VerticalPager 竖滑、缩放平移、文案滚动）即放弃
 *   本次手势，竖滑照常；横向占优（|dx| 过 slop 且 > 1.5|dy|）才认领并消费后续移动，
 *   竖滑的 slop 检测见消费即取消，双轴不打架。斜滑同帧双过 slop 时内层竖滑先消费，
 *   归竖滑（抖音主轴）。
 * - [enabled] 为假（图片缩放中、评论抽屉/···菜单打开、原版）整层不装：缩放时横滑
 *   只平移图片不切页（平移到边缘也不切，须先缩回；需求允许的兜底）。
 * - 第二根手指落下（捏合）立即取消认领、横移回弹不翻页；长按已触发（菜单）后
 *   再拖不认领；翻页/竖滑动画进行中（isScrollInProgress）不认领，防连滑错页。
 * - 落点在抖音 chrome 区域不认领：右侧按钮栏、底部进度条/相册分段条与文案下部、
 *   左上返回钮（[inDouyinChromeZone]）——进度条横拖 seek、按钮点按、文案展开都不误触。
 * - 点按/双击爱心/双击缩放/长按菜单不受影响：未认领前不消费任何事件。
 * 方向与原版 HorizontalPager 一致：左滑下一条、右滑上一条，RTL 镜像。
 */
@Suppress("LongParameterList") // 开关、方向、pager、横移量与协程域。
private fun Modifier.douyinHorizontalSwipe(
    enabled: Boolean,
    rtl: Boolean,
    pagerState: PagerState,
    offset: Animatable<Float, AnimationVector1D>,
    scope: CoroutineScope,
): Modifier = pointerInput(enabled, rtl) {
    if (!enabled) return@pointerInput
    val slop = viewConfiguration.touchSlop
    val flingVelocityPx = FLING_VELOCITY_DP_PER_SEC.dp.toPx()
    val turnDistancePx = TURN_DISTANCE_DP.dp.toPx()
    awaitPointerEventScope {
        while (true) {
            val downEvent = awaitPointerEvent(PointerEventPass.Main)
            val down = downEvent.changes.firstOrNull { it.changedToDown() }
            val startsSwipe =
                down != null &&
                    downEvent.changes.count { it.pressed } == 1 &&
                    !inDouyinChromeZone(down.position, size.width, size.height)
            if (down != null && startsSwipe) {
                val tracker = VelocityTracker()
                tracker.addPointerInputChange(down)
                var total = Offset.Zero
                var claimed = false
                var claimBase = 0f
                var released = false
                var tracking = true
                while (tracking) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    when {
                        // 手指消失或第二根手指落下（捏合缩放）：取消，不翻页。
                        change == null || event.changes.count { it.pressed } > 1 -> tracking = false
                        !change.pressed -> {
                            // 系统取消（来电/手势接管）只回弹不翻页，正常抬手才算松手。
                            released = change.changedToUp()
                            tracking = false
                            if (claimed) change.consume()
                        }
                        else -> {
                            total += change.position - change.previousPosition
                            tracker.addPointerInputChange(change)
                            if (!claimed) {
                                when {
                                    // 内层已消费（竖滑/缩放平移/滚动）：本次归它。
                                    change.isConsumed -> tracking = false
                                    abs(total.y) > slop && abs(total.y) >= abs(total.x) -> tracking = false
                                    abs(total.x) > slop && abs(total.x) > abs(total.y) * HORIZONTAL_DOMINANCE -> {
                                        val heldTooLong =
                                            change.uptimeMillis - down.uptimeMillis >
                                                viewConfiguration.longPressTimeoutMillis
                                        if (heldTooLong || pagerState.isScrollInProgress) {
                                            tracking = false
                                        } else {
                                            claimed = true
                                            // 回弹动画未完就再抓：以当前横移为基准，不跳变。
                                            claimBase = offset.value - total.x
                                        }
                                    }
                                }
                            }
                            if (claimed && tracking) {
                                change.consume()
                                val follow = followOffset(claimBase + total.x, total.x, rtl, pagerState, size.width)
                                scope.launch { offset.snapTo(follow) }
                            }
                        }
                    }
                }
                if (claimed) {
                    val target = pagerState.settledPage + horizontalStep(total.x, rtl)
                    val velocityX = tracker.calculateVelocity().x
                    val flung =
                        abs(velocityX) > flingVelocityPx &&
                            abs(total.x) > slop * FLING_MIN_SLOP_MULTIPLE &&
                            (velocityX > 0f) == (total.x > 0f)
                    val dragged =
                        abs(total.x) >= maxOf(turnDistancePx, size.width * TURN_WIDTH_FRACTION)
                    val turning = released && target in 0 until pagerState.pageCount && (dragged || flung)
                    scope.launch {
                        offset.animateTo(0f, if (turning) pagePushProgressSpec else pagePopProgressSpec)
                    }
                    if (turning) {
                        scope.launch {
                            pagerState.animateScrollToPage(target, animationSpec = pagePushProgressSpec)
                        }
                    }
                }
            }
        }
    }
}

/** 横滑方向步进：左滑（[totalX] 为负）下一条 +1、右滑上一条 -1，[rtl] 镜像同原版横滑。 */
private fun horizontalStep(totalX: Float, rtl: Boolean): Int {
    val forward = if (totalX < 0f) 1 else -1
    return if (rtl) -forward else forward
}

/** 跟手横移量：首/末条向外拖只跟 [EDGE_RESISTANCE] 比例（橡皮筋），上限屏宽 [MAX_FOLLOW_FRACTION]。 */
private fun followOffset(
    raw: Float,
    totalX: Float,
    rtl: Boolean,
    pagerState: PagerState,
    width: Int,
): Float {
    val target = pagerState.settledPage + horizontalStep(totalX, rtl)
    val resisted = if (target in 0 until pagerState.pageCount) raw else raw * EDGE_RESISTANCE
    return resisted.coerceIn(-width * MAX_FOLLOW_FRACTION, width * MAX_FOLLOW_FRACTION)
}

/**
 * 落点是否在抖音 chrome 的触摸区（横滑不认领）：右侧按钮栏（宽 76dp + 右边距 10dp，
 * 底部锚定约 620dp 高）、底部进度条/分段条与文案下部 100dp、左上返回钮一带。
 * 区域外起手横滑仍可切条；区域内竖滑不受影响（本层不消费）。
 */
private fun Density.inDouyinChromeZone(position: Offset, width: Int, height: Int): Boolean {
    val inRail =
        position.x > width - DOUYIN_RAIL_ZONE_DP.dp.toPx() &&
            position.y > height - DOUYIN_RAIL_HEIGHT_DP.dp.toPx()
    val inBottom = position.y > height - DOUYIN_BOTTOM_ZONE_DP.dp.toPx()
    val inBack =
        position.x < DOUYIN_BACK_ZONE_DP.dp.toPx() &&
            position.y < DOUYIN_BACK_ZONE_HEIGHT_DP.dp.toPx()
    return inRail || inBottom || inBack
}

/** 横向认领占优比：|dx| 须超过 |dy| 的此倍数才算横滑意图明确。 */
private const val HORIZONTAL_DOMINANCE = 1.5f

/** 松手翻页的最小横拖距离（dp，与屏宽比例取大者）。 */
private const val TURN_DISTANCE_DP = 64

/** 松手翻页的最小横拖屏宽比例。 */
private const val TURN_WIDTH_FRACTION = 0.14f

/** 甩动翻页的最小横向速度（dp/s），且须已拖过 [FLING_MIN_SLOP_MULTIPLE] 倍 slop。 */
private const val FLING_VELOCITY_DP_PER_SEC = 700

private const val FLING_MIN_SLOP_MULTIPLE = 1.5f

/** 首/末条向外拖的跟手比例（橡皮筋阻力）。 */
private const val EDGE_RESISTANCE = 0.35f

/** 跟手横移上限（屏宽比例），拖满也不整页飞出。 */
private const val MAX_FOLLOW_FRACTION = 0.75f

/** 右侧按钮栏不认领横滑的宽度（dp）：栏宽 76 + 右边距 10 + 余量。 */
private const val DOUYIN_RAIL_ZONE_DP = 92

/** 右侧按钮栏自底部起不认领横滑的高度（dp）：头像+四钮+两小钮+间距+底距的约数。 */
private const val DOUYIN_RAIL_HEIGHT_DP = 620

/** 底部不认领横滑的高度（dp）：进度条/分段条（导航栏内边距 + 34）与文案下部。 */
private const val DOUYIN_BOTTOM_ZONE_DP = 100

/** 左上返回钮不认领横滑的宽度（dp）。 */
private const val DOUYIN_BACK_ZONE_DP = 64

/** 左上返回钮不认领横滑的高度（dp）：状态栏 + 钮高 40 + 边距的约数。 */
private const val DOUYIN_BACK_ZONE_HEIGHT_DP = 120

/** A live photo's custom actions: "Play live photo", or "Stop live photo" while it [playing], through [hold]. */
private class LiveActions(
    val playing: Boolean,
    val hold: (held: Boolean) -> Unit,
)

/**
 * What [MediaPager] shows of the viewer's content: its pages and their files, and the toolbar's [actions] as a state
 * read only where the shown page needs them, so their changes do not compose the pages again.
 */
@Immutable
private data class PagerContent(
    val items: ImmutableList<MediaItem>,
    val currentIndex: Int,
    val count: MediaCount?,
    val files: ImmutableMap<Int, FileState>,
    val playback: VideoPlayback?,
    val actions: State<MediaActions>,
) {
    val current: MediaItem get() = items[currentIndex]
}

/** The current item's position among the chat's media, null while unknown. */
private val MediaViewerUiState.Content.position: MediaPosition? get() = count?.positionOf(currentIndex)

/** No player surface: the pages show the video's thumbnail instead, while the viewer comes in. */
private val NoVideoSurface: @Composable (Modifier) -> Unit = {}

/** Page [index] of [count], showing [item] at [position] among the chat's media (null while unknown). */
private class PageInfo(
    val item: MediaItem,
    val index: Int,
    val count: Int,
    val position: MediaPosition?,
)

/**
 * What screen readers get of a page: what it shows ([pageDescription]), whether it is [zoomed] in, a click that shows
 * or hides the chrome (or shows a spoiler) through [onTap], and its custom [actions]. Every string is built in the
 * `semantics` block, only when something reads the semantics tree (`docs/PERFORMANCE.md` §4).
 */
@Composable
private fun Modifier.pageSemantics(
    page: PageInfo,
    chromeVisible: Boolean,
    zoomed: Boolean,
    actions: (Resources) -> List<CustomAccessibilityAction>,
    onTap: (() -> Unit)?,
): Modifier {
    val resources = LocalResources.current
    return semantics {
        contentDescription = pageDescription(resources, page.item, page.position)
        if (zoomed) stateDescription = resources.getString(R.string.media_zoomed_in)
        val clickLabel =
            when {
                page.item.isHidden -> R.string.media_show_spoiler
                chromeVisible -> R.string.media_hide_controls
                else -> R.string.media_show_controls
            }
        // With TalkBack the controls always show: the page has no tap to hide them (board 25).
        if (onTap != null) {
            onClick(label = resources.getString(clickLabel)) {
                onTap()
                true
            }
        }
        customActions = actions(resources)
    }
}

/**
 * The custom actions of a page for screen readers, built from the resources when the semantics are read: turn to the
 * older and newer page ([turn], in [scope]), zoom the photo in and out with [zoom], on the motion scheme's default
 * spatial spring (out only while [zoomed] in), play or stop a live photo ([live]), and save, share or delete the shown
 * media ([media]), as the toolbar does.
 */
@Suppress("LongParameterList") // The page, its zoom, its live photo, its actions, and how to turn pages.
@Composable
private fun pageActions(
    page: PageInfo,
    zoom: ZoomState?,
    zoomed: Boolean,
    scope: CoroutineScope,
    live: LiveActions?,
    media: MediaActions?,
    onEvent: (MediaViewerEvent) -> Unit,
    turn: suspend (page: Int) -> Unit,
): (Resources) -> List<CustomAccessibilityAction> {
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    return { resources ->
        fun action(
            @StringRes label: Int,
            perform: () -> Unit,
        ) = CustomAccessibilityAction(resources.getString(label)) {
            perform()
            true
        }
        listOfNotNull(
            action(R.string.media_show_older) { scope.launch { turn(page.index - 1) } }.takeIf { page.index > 0 },
            action(R.string.media_show_newer) { scope.launch { turn(page.index + 1) } }
                .takeIf { page.index < page.count - 1 },
            zoom?.let { action(R.string.media_zoom_in) { it.step(ZOOM_STEP, spec, scope) } },
            zoom?.takeIf { zoomed }?.let { action(R.string.media_zoom_out) { it.step(1 / ZOOM_STEP, spec, scope) } },
            live?.let {
                if (it.playing) {
                    action(R.string.media_live_stop) {
                        it.hold(false)
                    }
                } else {
                    action(R.string.media_live_play) { it.hold(true) }
                }
            },
            // The toolbar's own actions, on the photo itself (board 25), while none is under way.
            media
                ?.takeIf {
                    it.canSave && it.pending == null
                }?.let { action(R.string.media_save) { onEvent(MediaViewerEvent.Save) } },
            media
                ?.takeIf {
                    it.canSave && it.pending == null
                }?.let { action(R.string.media_share) { onEvent(MediaViewerEvent.Share) } },
            media?.takeIf { it.canDelete }?.let { action(R.string.media_delete) { onEvent(MediaViewerEvent.Delete) } },
        )
    }
}

/** "Photo, 3 of 120, Ada Lovelace, Oct 18, 9:41 AM, caption": what the page shows, for screen readers. */
private fun pageDescription(
    resources: Resources,
    item: MediaItem,
    position: MediaPosition?,
): String {
    val kind =
        when (item.media) {
            is ViewerMedia.Image -> if (item.isLivePhoto) R.string.media_live_photo else UiR.string.preview_photo
            is ViewerMedia.Clip -> UiR.string.preview_video
            is ViewerMedia.Gif -> UiR.string.preview_gif
        }
    val parts =
        listOfNotNull(
            resources.getString(kind),
            resources.getString(R.string.media_spoiler).takeIf { item.isHidden },
            position?.let { positionText(resources, it) },
            item.sender.resolve(resources),
            item.date,
            item.caption.text.takeIf { it.isNotEmpty() && !item.isHidden },
        )
    return parts.reduce { joined, part -> resources.getString(R.string.media_description_part, joined, part) }
}

/** Whether the photo of this item zooms: a photo, not hidden by a spoiler. */
internal val MediaItem.zooms: Boolean get() = media is ViewerMedia.Image && !isHidden

/** How much one "Zoom in" from an accessibility service or the keyboard zooms, and one "Zoom out" undoes. */
internal const val ZOOM_STEP = 2f

@PingogramPreviews
@PingogramVariantPreviews
@Composable
private fun MediaViewerScreenPreview(
    @PreviewParameter(MediaViewerPreviewStates::class) state: MediaViewerUiState,
) {
    PingogramPreview { PreviewImages { MediaViewerScreen(state = state, onEvent = {}, onBack = {}) } }
}
