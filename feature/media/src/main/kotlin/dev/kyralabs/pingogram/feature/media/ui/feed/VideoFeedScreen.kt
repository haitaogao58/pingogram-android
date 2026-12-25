package dev.kyralabs.pingogram.feature.media.ui.feed

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialSnackbarHost as SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import dev.kyralabs.pingogram.core.common.ErrorToastGuard
import dev.kyralabs.pingogram.core.domain.model.VideoFeedMode
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.file.ExternalFileResult
import dev.kyralabs.pingogram.core.ui.file.mimeTypeOfFile
import dev.kyralabs.pingogram.core.ui.file.shareTdlibFile
import dev.kyralabs.pingogram.core.ui.file.tdlibFileUri
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassBackdrop
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassFrosted
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.glassBackdropSource
import dev.kyralabs.pingogram.core.ui.glass.rememberGlassBackdrop
import dev.kyralabs.pingogram.core.ui.text.errorMessage
import dev.kyralabs.pingogram.core.ui.text.isDebuggable
import dev.kyralabs.pingogram.core.ui.theme.PingogramDarkTheme
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.feature.media.pip.VideoPipActivity
import dev.kyralabs.pingogram.feature.media.ui.DouyinChrome
import dev.kyralabs.pingogram.feature.media.ui.DouyinImmersiveOverlay
import dev.kyralabs.pingogram.feature.media.ui.ViewerMedia
import dev.kyralabs.pingogram.feature.media.ui.rememberDouyinImmersiveGestures
import dev.kyralabs.pingogram.feature.media.ui.rememberDouyinImmersiveState
import dev.kyralabs.pingogram.feature.media.ui.LocalCachedImages
import dev.kyralabs.pingogram.feature.media.ui.LocalFileProgress
import dev.kyralabs.pingogram.feature.media.ui.MediaCommentsDrawer
import dev.kyralabs.pingogram.feature.media.ui.MediaCommentsState
import dev.kyralabs.pingogram.feature.media.ui.MediaPage
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEffect
import dev.kyralabs.pingogram.feature.media.ui.MediaViewerEvent
import dev.kyralabs.pingogram.feature.media.ui.ViewerDialogs
import dev.kyralabs.pingogram.feature.media.ui.douyinPageTap
import dev.kyralabs.pingogram.feature.media.ui.douyinTextStyle
import dev.kyralabs.pingogram.feature.media.ui.rememberCachedImages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The video feed （刷视频， Stage 7.8), pushed full screen: hoists its [VideoFeedViewModel], plays and pauses with
 * the screen's lifecycle, and handles its effects as the media viewer's route does (snackbars through the stage
 * 7.5 guard, share sheet, storage permission, picture-in-picture). [onShowInChat] pushes the conversation above
 * the feed, so back returns here; [onForward] opens the forward sheet above it and [notices] shows what came of
 * forwarding in the feed's snackbar host.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun VideoFeedRoute(
    onBack: () -> Unit,
    onShowInChat: (chatId: Long, messageId: Long) -> Unit,
    modifier: Modifier = Modifier,
    onForward: (chatId: Long, messageIds: List<Long>) -> Unit = { _, _ -> },
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    notices: @Composable (SnackbarHostState) -> Unit = {},
    viewModel: VideoFeedViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onEvent(MediaViewerEvent.Started)
        onStopOrDispose { viewModel.onEvent(MediaViewerEvent.Stopped) }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    VideoFeedEffects(
        effects = viewModel.effects,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onShowInChat = onShowInChat,
        onForward = onForward,
    )
    notices(snackbarHostState)
    val context = LocalContext.current
    val canPictureInPicture =
        remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    val progress = viewModel.downloadProgress.collectAsStateWithLifecycle()
    val fileProgress = remember(progress) { { fileId: Int -> progress.value[fileId] } }
    CompositionLocalProvider(
        LocalFileProgress provides fileProgress,
        LocalCachedImages provides rememberCachedImages(),
    ) {
        VideoFeedScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onPageSettled = viewModel::onPageSettled,
            onModeChange = viewModel::setMode,
            onRetry = viewModel::retry,
            onBack = onBack,
            modifier = modifier.testTag(VIDEO_FEED_TEST_TAG),
            snackbarHostState = snackbarHostState,
            canPictureInPicture = canPictureInPicture,
            onOpenProfile = onOpenProfile,
            onOpenChatInfo = onOpenChatInfo,
            videoSurface = { surfaceModifier ->
                PlayerSurface(
                    player = viewModel.surfacePlayer,
                    modifier = surfaceModifier,
                    surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                )
            },
        )
    }
}

/** The feed's test tag, for tests. */
internal const val VIDEO_FEED_TEST_TAG = "video_feed"

/**
 * The feed itself: a vertical pager of videos in the Douyin chrome (the viewer's pages and rail), a glass top
 * bar of its own (back, the current mode, and the top-right mode menu), and glass capsule states while the
 * first batch loads, when there is nothing, and when loading failed — never a full-screen spinner. The pager
 * is keyed by the composite
 * (chatId, messageId), keeps one page beyond the viewport, and reports the settled page by index.
 */
@Suppress("LongParameterList") // State, events, navigation and the player's surface.
@Composable
internal fun VideoFeedScreen(
    state: VideoFeedUiState,
    onEvent: (MediaViewerEvent) -> Unit,
    onPageSettled: (Int) -> Unit,
    onModeChange: (VideoFeedMode) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    videoSurface: @Composable (Modifier) -> Unit = {},
    canPictureInPicture: Boolean = false,
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
) {
    PingogramDarkTheme {
        val backdrop = rememberGlassBackdrop()
        var moreOpen by remember { mutableStateOf(false) }
        var modeMenuOpen by remember { mutableStateOf(false) }
        // Stage 8.0 双指清屏 + 长按两侧调速锁定（与媒体抖音版共用覆盖层）。
        val immersive = rememberDouyinImmersiveState()
        val toastScope = rememberCoroutineScope()
        val toast: (String) -> Unit = remember(snackbarHostState, toastScope) {
            { message -> toastScope.launch { snackbarHostState.showSnackbar(message) } }
        }
        // Stage 8.0 手势挂祖先 Box（sibling 全屏命中会饿死 pager/按钮）。
        val readyContent = (state.phase as? VideoFeedUiState.Phase.Ready)?.content
        val immersiveGestures = rememberDouyinImmersiveGestures(
            enabled = readyContent != null &&
                readyContent.current.media is ViewerMedia.Clip &&
                readyContent.comments is MediaCommentsState.Closed && !moreOpen && !modeMenuOpen,
            currentSpeed = readyContent?.actions?.speed ?: 1f,
            onEvent = onEvent,
            state = immersive,
        )
        // Stage 9.2 返回分层（与单媒体页同款）：抽屉/菜单/清屏开着时返回先关覆盖层，
        // 都关了返回才由导航退刷视频流。
        val feedCommentsOpen = readyContent != null &&
            readyContent.comments !is MediaCommentsState.Closed
        BackHandler(enabled = feedCommentsOpen || moreOpen || modeMenuOpen || immersive.clearScreen) {
            when {
                feedCommentsOpen -> onEvent(MediaViewerEvent.CloseComments)
                moreOpen -> moreOpen = false
                modeMenuOpen -> modeMenuOpen = false
                else -> immersive.clearScreen = false
            }
        }
        Box(modifier.fillMaxSize().background(Color.Black).then(immersiveGestures)) {
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                when (val phase = state.phase) {
                    VideoFeedUiState.Phase.Loading -> FeedLoadingCapsule(Modifier.align(Alignment.Center))
                    VideoFeedUiState.Phase.Empty -> FeedMessageCard(
                        text = "暂无视频，去频道里逛逛",
                        action = "刷新",
                        onAction = onRetry,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    is VideoFeedUiState.Phase.Failed -> FeedMessageCard(
                        text = feedErrorText(phase.error),
                        action = "重试",
                        onAction = onRetry,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    is VideoFeedUiState.Phase.Ready -> {
                        val content = phase.content
                        var heartBurstKey by remember { mutableIntStateOf(0) }
                        var heartBurstVisible by remember { mutableStateOf(false) }
                        LaunchedEffect(heartBurstKey) {
                            if (heartBurstKey > 0) {
                                heartBurstVisible = true
                                delay(650)
                                heartBurstVisible = false
                            }
                        }
                        Box(Modifier.fillMaxSize().glassBackdropSource(backdrop)) {
                            FeedPager(
                                state = state,
                                phase = phase,
                                onEvent = onEvent,
                                onPageSettled = onPageSettled,
                                pagingEnabled = content.comments is MediaCommentsState.Closed &&
                                    !moreOpen && !modeMenuOpen,
                                onDoubleTapHeart = {
                                    heartBurstKey++
                                    if (!content.current.heartChosen) onEvent(MediaViewerEvent.ToggleHeart)
                                },
                                onLongPress = { if (immersive.adjustingSpeed == null) moreOpen = true },
                                videoSurface = videoSurface,
                            )
                        }
                        DouyinChrome(
                            content = content,
                            onEvent = onEvent,
                            onBack = onBack,
                            canPictureInPicture = canPictureInPicture,
                            zoomed = false,
                            toast = toast,
                            moreOpen = moreOpen,
                            onMoreOpenChange = { moreOpen = it },
                            onOpenProfile = onOpenProfile,
                            onOpenChatInfo = onOpenChatInfo,
                            feedMode = true,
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
                        ViewerDialogs(content, onEvent)
                        when {
                            phase.loadingMore -> FeedCapsule(
                                text = "加载更多…",
                                modifier = Modifier.align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(bottom = 96.dp),
                            )

                            phase.exhausted && content.currentIndex == when (state.mode) {
                                VideoFeedMode.Reverse -> 0
                                VideoFeedMode.Forward, VideoFeedMode.Random -> content.items.lastIndex
                            } -> FeedCapsule(
                                text = "已刷完",
                                modifier = Modifier.align(Alignment.BottomCenter)
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(bottom = 96.dp),
                            )
                        }
                    }
                }
                if (!immersive.clearScreen) FeedTopBar(
                    mode = state.mode,
                    menuOpen = modeMenuOpen,
                    onMenuOpenChange = { modeMenuOpen = it },
                    onModeChange = onModeChange,
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
            SnackbarHost(
                snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            )
        }
    }
}

/** The pages: one beyond the viewport each way, the player's surface only on the current page. */
@Suppress("LongParameterList") // State, phase, events, gestures and the player's surface.
@Composable
private fun FeedPager(
    state: VideoFeedUiState,
    phase: VideoFeedUiState.Phase.Ready,
    onEvent: (MediaViewerEvent) -> Unit,
    onPageSettled: (Int) -> Unit,
    pagingEnabled: Boolean,
    onDoubleTapHeart: () -> Unit,
    onLongPress: () -> Unit,
    videoSurface: @Composable (Modifier) -> Unit,
) {
    val content = phase.content
    val currentItems by rememberUpdatedState(content.items)
    val currentOnPageSettled by rememberUpdatedState(onPageSettled)
    // A fresh run (mode switch, retry) starts at the view model's starting item (the newest video; the last
    // item in reverse mode); coming back from a conversation or profile pushed above the feed recomposes this
    // with the view model's current item, so the feed resumes where it left off.
    val pagerState = remember(state.session) { PagerState(content.currentIndex) { currentItems.size } }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page -> currentOnPageSettled(page) }
    }
    // Reverse mode prepends older batches and shifts the current index by their size; move the pager with it
    // so the video on screen stays the same instead of jumping to whatever now sits at the old page.
    LaunchedEffect(pagerState, content.currentIndex, content.items.size) {
        if (pagerState.settledPage != content.currentIndex) {
            pagerState.scrollToPage(content.currentIndex)
        }
    }
    VerticalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        beyondViewportPageCount = 1,
        userScrollEnabled = pagingEnabled,
        key = { index ->
            val item = content.items[index]
            "${item.chatId}_${item.messageId}"
        },
    ) { page ->
        val item = content.items[page]
        val isCurrent = page == content.currentIndex
        MediaPage(
            item = item,
            files = content.files,
            playback = content.playback?.takeIf { isCurrent && it.messageId == item.messageId },
            onTap = douyinPageTap(item, onEvent),
            onPlay = { onEvent(MediaViewerEvent.PlayPause) },
            onCancelStream = { onEvent(MediaViewerEvent.CancelStream) },
            videoSurface = videoSurface,
            sharesBounds = false,
            onDoubleTap = onDoubleTapHeart.takeIf { isCurrent },
            onLongPress = onLongPress.takeIf { isCurrent },
        )
    }
}

/**
 * The feed's own top bar: a glass back circle at the left, the current mode as a glass capsule in the middle,
 * and the glass 调节 circle at the top right opening the one mode menu （正着刷/反着刷/随机刷， Stage 8.4).
 * Hidden with the rest of the top bar in clear-screen mode by the caller.
 */
@Composable
private fun FeedTopBar(
    mode: VideoFeedMode,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onModeChange: (VideoFeedMode) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .size(40.dp)
                .canonicalGlass(shape = CircleShape, tint = GlassTint.TopBar, sampling = GlassSampling.Half)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.media_back)) { onBack() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(UiR.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.media_back),
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .canonicalGlass(
                    shape = RoundedCornerShape(50),
                    tint = GlassTint.TopBar,
                    sampling = GlassSampling.Half,
                ).padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = mode.label,
                color = Color.White,
                style = douyinTextStyle(14.sp, FontWeight.Bold),
            )
        }
        Box(Modifier.align(Alignment.CenterEnd)) {
            Box(
                Modifier
                    .size(40.dp)
                    .canonicalGlass(shape = CircleShape, tint = GlassTint.TopBar, sampling = GlassSampling.Half)
                    .clickable(role = Role.Button, onClickLabel = "调节刷视频模式") { onMenuOpenChange(true) }
                    .semantics { contentDescription = "调节刷视频模式" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_tune),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            FeedModeMenu(
                expanded = menuOpen,
                selected = mode,
                onDismiss = { onMenuOpenChange(false) },
                onPick = { picked ->
                    onMenuOpenChange(false)
                    onModeChange(picked)
                },
            )
        }
    }
}

/** The three feed modes as the menu lists them, with what each one does. */
private val FeedModes =
    listOf(
        Triple(VideoFeedMode.Forward, "正着刷", "最新优先，上滑看更旧"),
        Triple(VideoFeedMode.Reverse, "反着刷", "从最新下滑看更旧，上滑回更新"),
        Triple(VideoFeedMode.Random, "随机刷", "打乱顺序，上滑开刷"),
    )

/** A mode's name for the top-bar capsule. */
private val VideoFeedMode.label: String
    get() = FeedModes.first { it.first == this }.second

/**
 * The mode menu anchored to the top-right 调节 button: one frosted canonical-glass group （薄 tint、真折射、
 * 零描边， as the Stage 8.2 filter menu), the current mode glass-highlighted with a check.
 */
@Composable
private fun FeedModeMenu(
    expanded: Boolean,
    selected: VideoFeedMode,
    onDismiss: () -> Unit,
    onPick: (VideoFeedMode) -> Unit,
) {
    CompositionLocalProvider(LocalGlassFrosted provides true) {
        DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismiss) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                modifier =
                    Modifier.canonicalGlass(
                        shape = MenuDefaults.groupShape(index = 0, count = 1).shape,
                        tint = GlassTint.Menu,
                        sampling = GlassSampling.Fallback,
                    ),
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
            ) {
                FeedModes.forEachIndexed { index, (mode, label, description) ->
                    val isCurrent = mode == selected
                    DropdownMenuItem(
                        onClick = { onPick(mode) },
                        text = {
                            Text(
                                label,
                                style =
                                    if (isCurrent) {
                                        MaterialTheme.typography.labelLargeEmphasized
                                    } else {
                                        MaterialTheme.typography.labelLarge
                                    },
                            )
                        },
                        supportingText = { Text(description) },
                        shape = MenuDefaults.itemShape(index, FeedModes.size).shape,
                        trailingContent =
                            if (isCurrent) {
                                { Icon(painter = painterResource(UiR.drawable.ic_check), contentDescription = null) }
                            } else {
                                null
                            },
                        colors =
                            MenuDefaults.itemColors().copy(
                                containerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                            ),
                        modifier =
                            if (isCurrent) {
                                Modifier.canonicalGlass(
                                    shape = MenuDefaults.itemShape(index, FeedModes.size).shape,
                                    tint = GlassTint.Selected,
                                    sampling = GlassSampling.Fallback,
                                )
                            } else {
                                Modifier
                            },
                    )
                }
            }
        }
    }
}

/** The first batch is loading: a small glass capsule, not a full-screen spinner. */
@Composable
private fun FeedLoadingCapsule(modifier: Modifier = Modifier) {
    Row(
        modifier
            .canonicalGlass(shape = RoundedCornerShape(50), tint = GlassTint.TopBar, sampling = GlassSampling.Half)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
        Text("正在找视频…", color = Color.White, style = douyinTextStyle(14.sp, FontWeight.Bold))
    }
}

/** A small glass capsule of text (loading more, exhausted). */
@Composable
private fun FeedCapsule(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .canonicalGlass(shape = RoundedCornerShape(50), tint = GlassTint.TopBar, sampling = GlassSampling.Half)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(text, color = Color.White, style = douyinTextStyle(13.sp, FontWeight.Bold))
    }
}

/** The empty and failed states: a glass card with one glass pill action. */
@Composable
private fun FeedMessageCard(
    text: String,
    action: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .padding(horizontal = 32.dp)
            .canonicalGlass(
                shape = RoundedCornerShape(24.dp),
                tint = GlassTint.Surface,
                sampling = GlassSampling.Half,
            ).padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(text, color = Color.White, style = douyinTextStyle(15.sp, FontWeight.Bold))
        Box(
            Modifier
                .canonicalGlass(shape = RoundedCornerShape(50), tint = GlassTint.TopBar, sampling = GlassSampling.Half)
                .clickable(role = Role.Button, onClickLabel = action) { onAction() }
                .padding(horizontal = 22.dp, vertical = 9.dp),
        ) {
            Text(action, color = Color.White, style = douyinTextStyle(14.sp, FontWeight.Bold))
        }
    }
}

/** What the failed state says: the error in words, as the viewer's snackbars word it. */
@Composable
private fun feedErrorText(error: DomainError): String {
    val resources = LocalResources.current
    return "加载失败：" + errorMessage(resources, error, isDebuggable())
}

/**
 * Handles [effects] as the media viewer's route does: snackbars (user-action failures only, stage 7.5), the
 * share sheet, the clipboard, picture-in-picture (which then leaves the feed), the storage permission, and the
 * navigation effects.
 */
@Suppress("LongParameterList") // Effects, snackbars, events and where navigation leads.
@Composable
private fun VideoFeedEffects(
    effects: Flow<MediaViewerEffect>,
    snackbarHostState: SnackbarHostState,
    onEvent: (MediaViewerEvent) -> Unit,
    onBack: () -> Unit,
    onShowInChat: (chatId: Long, messageId: Long) -> Unit,
    onForward: (chatId: Long, messageIds: List<Long>) -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val resources = LocalResources.current
    val showErrorDetails = isDebuggable()
    val currentOnEvent by rememberUpdatedState(onEvent)
    val currentOnBack by rememberUpdatedState(onBack)
    val currentOnShowInChat by rememberUpdatedState(onShowInChat)
    val currentOnForward by rememberUpdatedState(onForward)
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            currentOnEvent(MediaViewerEvent.StoragePermissionResult(granted))
        }
    LaunchedEffect(effects) {
        val snackbars = FeedSnackbars(this, snackbarHostState)
        effects.collect { effect ->
            when (effect) {
                is MediaViewerEffect.ShowInChat -> currentOnShowInChat(effect.chatId, effect.messageId)
                is MediaViewerEffect.Forward -> currentOnForward(effect.chatId, listOf(effect.messageId))
                MediaViewerEffect.Close -> currentOnBack()
                is MediaViewerEffect.MakeSticker -> Unit
                is MediaViewerEffect.ShowError -> {
                    if (ErrorToastGuard.mayShow(effect.source, effect.error)) {
                        snackbars.show(errorMessage(resources, effect.error, showErrorDetails))
                    }
                }

                is MediaViewerEffect.ShareFile -> {
                    context.shareFeedFile(effect, resources.getString(R.string.media_share))?.let { failure ->
                        snackbars.show(resources.getString(failure))
                    }
                }

                is MediaViewerEffect.CopyImage -> {
                    context.copyFeedImage(effect, resources.getString(R.string.media_copy_label))?.let { message ->
                        snackbars.show(resources.getString(message))
                    }
                }

                MediaViewerEffect.OpenPictureInPicture -> {
                    VideoPipActivity.open(context)
                    currentOnBack()
                }

                MediaViewerEffect.CheckStoragePermission -> {
                    currentOnEvent(MediaViewerEvent.StoragePermissionChecked(activity.showsFeedStorageRationale()))
                }

                MediaViewerEffect.RequestStoragePermission -> {
                    permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }

                MediaViewerEffect.StoragePermissionDenied -> {
                    snackbars.show(
                        message = resources.getString(R.string.media_storage_denied),
                        actionLabel = resources.getString(R.string.media_storage_settings),
                        onAction = { context.openFeedAppSettings() },
                    )
                }

                else -> effect.feedSnackbarMessage?.let { snackbars.show(resources.getString(it)) }
            }
        }
    }
}

/** One snackbar at a time in [scope], the newest replacing the one shown. */
private class FeedSnackbars(
    private val scope: CoroutineScope,
    private val hostState: SnackbarHostState,
) {
    private var shown: Job? = null

    fun show(
        message: String,
        actionLabel: String? = null,
        onAction: () -> Unit = {},
    ) {
        shown?.cancel()
        shown = scope.launch {
            val duration = if (actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Long
            val result = hostState.showSnackbar(message, actionLabel, duration = duration)
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

/** Hands the file of [effect] to the share sheet; what a snackbar says if that fails, null if it did not. */
@StringRes
private fun Context.shareFeedFile(
    effect: MediaViewerEffect.ShareFile,
    chooserTitle: String,
): Int? =
    when (shareTdlibFile(effect.path, effect.mimeType, chooserTitle)) {
        ExternalFileResult.Started -> null
        ExternalFileResult.NoApp -> R.string.media_no_share_app
        ExternalFileResult.Unavailable -> R.string.media_share_failed
    }

/** What a snackbar says for an effect that only shows one; null for the others. */
@get:StringRes
private val MediaViewerEffect.feedSnackbarMessage: Int?
    get() = when (this) {
        MediaViewerEffect.PlaybackFailed -> R.string.media_playback_failed
        MediaViewerEffect.ShareFailed -> R.string.media_share_failed
        MediaViewerEffect.SavedToGallery -> R.string.media_saved
        MediaViewerEffect.SaveFailed -> R.string.media_save_failed
        MediaViewerEffect.CopyFailed -> R.string.media_copy_failed
        else -> null
    }

/** Puts the photo of [effect] on the clipboard; what a snackbar says then, null for nothing. */
@StringRes
private fun Context.copyFeedImage(
    effect: MediaViewerEffect.CopyImage,
    label: String,
): Int? {
    val uri = tdlibFileUri(effect.path)
    val clipboard = getSystemService(ClipboardManager::class.java)
    if (uri == null || clipboard == null) return R.string.media_copy_failed
    val mimeType = mimeTypeOfFile(effect.path) ?: effect.mimeType
    clipboard.setPrimaryClip(ClipData(label, arrayOf(mimeType), ClipData.Item(uri)))
    return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) R.string.media_copied else null
}

/** Whether the system wants the reason for the storage permission shown before asking for it again. */
private fun Activity?.showsFeedStorageRationale(): Boolean =
    this != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)

/** Opens the app's page in the system settings, where its permissions are granted. */
private fun Context.openFeedAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
    } catch (_: ActivityNotFoundException) {
        // A device without the page: there is nothing else to open.
    }
}
