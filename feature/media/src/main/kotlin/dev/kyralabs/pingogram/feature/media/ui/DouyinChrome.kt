package dev.kyralabs.pingogram.feature.media.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.text.resolve
import dev.kyralabs.pingogram.feature.media.R
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Stage 7.0 抖音版 chrome（特皮批准仿抖音）：无顶栏/底栏/黑胶。左上小返回箭头；右侧竖排
 * 头像/爱心/评论/星星/转发（+视频 PiP 小钮、··· 菜单）；左下 `@作者` + 文案展开；底部视频
 * 细进度条（可拖、含缓冲段）或图片相册分段指示。按钮为 canonicalGlass 玻璃圆钮采样媒体
 * （铁标准：底栏同款、零描边零假高光），图标白 + 阴影，亮图上可见。竖滑翻页在
 * [MediaViewerScreen] 的 VerticalPager；本层只画 chrome、不抢翻页手势（按钮各自 clickable）。
 *
 * 文案暂硬编码简体中文（本 fork 以简体中文为准；strings.xml 所有权不在本子任务，合并时可迁）。
 */
@Suppress("LongParameterList") // 内容、事件、返回、PiP 可用性、缩放态、吐司与菜单开关。
@Composable
internal fun DouyinChrome(
    content: MediaViewerUiState.Content,
    onEvent: (MediaViewerEvent) -> Unit,
    onBack: () -> Unit,
    canPictureInPicture: Boolean,
    zoomed: Boolean,
    toast: (String) -> Unit,
    moreOpen: Boolean,
    onMoreOpenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    // Stage 7.8 刷视频：feed 自带顶栏（返回 + 顺序/随机切换），chrome 不再画返回钮，
    // ···菜单也不给「切换到原版」（feed 只有抖音版一种形态）。
    feedMode: Boolean = false,
    // Stage 8.0 双指清屏：全部 chrome 不画，只剩覆盖层的暂停/倍速保留钮。
    clearScreen: Boolean = false,
    // Stage 9.2: ···菜单选速直写锁定值（替代原 overlay 同步 effect 的竞态写法）。
    onSpeedChosen: (Float) -> Unit = {},
) {
    if (clearScreen) return
    val item = content.current
    Box(modifier.fillMaxSize()) {
        // 底部渐变压暗，左下文案在亮图上可读（非描边/假高光，只是抖音同款 scrim）。
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(220.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))),
        )
        // 左上小返回箭头（抖音版无顶栏，退出靠它 + 系统返回）；feed 的返回在它自己的顶栏。
        if (!feedMode) Box(
            Modifier
                .align(Alignment.TopStart)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 8.dp, top = 8.dp)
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
        // 左下 @作者 + 文案（给右侧栏留宽）。
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 14.dp, end = 96.dp, bottom = 26.dp),
        ) {
            Text(
                text = "@" + item.sender.resolve(),
                color = Color.White,
                style = douyinTextStyle(17.sp, FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.caption.text.isNotEmpty() && !item.isHidden) {
                ExpandableCaption(caption = item.caption, key = item.chatId * 31 + item.messageId, collapsedLines = 2)
            }
            Text(
                text = item.date,
                color = Color.White.copy(alpha = 0.75f),
                style = douyinTextStyle(12.sp, FontWeight.Normal),
                maxLines = 1,
            )
            // Stage 7.8 刷视频来源行：点按跳回原会话定位（ShowInChat，feed 按当前项的
            // chatId/messageId 回 effect）。查看器 sourceTitle 为空，不显示、无回归。
            if (item.sourceTitle.isNotEmpty()) {
                Text(
                    text = "来自 " + item.sourceTitle,
                    color = Color.White.copy(alpha = 0.9f),
                    style = douyinTextStyle(13.sp, FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable(role = Role.Button, onClickLabel = "在聊天中显示") {
                            onEvent(MediaViewerEvent.ShowInChat)
                        },
                )
            }
        }
        // 右侧竖排栏；图片缩放时淡出（计划 §2），返回箭头保留。
        AnimatedVisibility(
            visible = !zoomed,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd),
        ) {
            DouyinRail(
                content, onEvent, canPictureInPicture, toast, moreOpen, onMoreOpenChange,
                onOpenProfile, onOpenChatInfo, feedMode, onSpeedChosen,
            )
        }
        // 底部：视频细进度条 / 图片相册分段指示。
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 2.dp, vertical = 6.dp),
        ) {
            val playback = content.playback?.takeIf { it.messageId == item.messageId }
            when {
                item.media is ViewerMedia.Clip && playback != null ->
                    DouyinProgressBar(playback) { fraction -> onEvent(MediaViewerEvent.Seek(fraction)) }

                item.media is ViewerMedia.Image ->
                    DouyinAlbumSegments(content.items, content.currentIndex)
            }
        }
    }
}

/** 右侧竖排：头像（无 +）/爱心/评论/星星/转发/PiP/···。 */
@Composable
private fun DouyinRail(
    content: MediaViewerUiState.Content,
    onEvent: (MediaViewerEvent) -> Unit,
    canPictureInPicture: Boolean,
    toast: (String) -> Unit,
    moreOpen: Boolean,
    onMoreOpenChange: (Boolean) -> Unit,
    onOpenProfile: ((userId: Long) -> Unit)? = null,
    onOpenChatInfo: ((chatId: Long) -> Unit)? = null,
    feedMode: Boolean = false,
    onSpeedChosen: (Float) -> Unit = {},
) {
    val item = content.current
    val actions = content.actions
    val blocked = actions.forwardAvailability == ForwardAvailability.Blocked
    Column(
        Modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(end = 10.dp, bottom = 34.dp)
            .width(76.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 作者头像：点头像进资料——用户进 ProfileRoute、频道/群（匿名管理员）进 ChatInfoRoute，
        // 与聊天标题同一套导航（回调由 app 层注入）；发送者未知或无回调时纯展示，不做假按钮。
        val openSender: (() -> Unit)? = item.senderChatId?.let { senderId ->
            if (item.senderIsChat) {
                onOpenChatInfo?.let { open -> { open(senderId) } }
            } else {
                onOpenProfile?.let { open -> { open(senderId) } }
            }
        }
        val senderName = item.sender.resolve()
        if (openSender != null) {
            Box(
                Modifier
                    .semantics { contentDescription = senderName }
                    .clickable(role = Role.Button, onClickLabel = "查看资料") { openSender() },
            ) {
                MediaAvatar(
                    fileId = item.senderAvatarFileId,
                    name = senderName,
                    size = 50.dp,
                )
            }
        } else {
            MediaAvatar(
                fileId = item.senderAvatarFileId,
                name = item.sender.resolve(),
                size = 50.dp,
                contentDescription = item.sender.resolve(),
            )
        }
        RailButton(
            icon = UiR.drawable.ic_favorite_filled,
            label = if (item.heartCount > 0) formatDouyinCount(item.heartCount) else "点赞",
            description = if (item.heartChosen) "取消点赞" else "点赞",
            tint = if (item.heartChosen) DouyinHeartRed else Color.White,
        ) { onEvent(MediaViewerEvent.ToggleHeart) }
        RailButton(
            icon = UiR.drawable.ic_mode_comment_filled,
            label = item.replyCount?.let { formatDouyinCount(it) } ?: "评论",
            description = "评论",
        ) { onEvent(MediaViewerEvent.OpenComments) }
        RailButton(
            icon = UiR.drawable.ic_star_filled,
            label = "收藏",
            description = if (actions.isFavorite) "取消收藏" else "收藏",
            tint = when {
                blocked -> Color.White.copy(alpha = 0.4f)
                actions.isFavorite -> DouyinStarYellow
                else -> Color.White
            },
            pending = actions.favoritePending,
        ) {
            // 受保护内容转不进收藏夹：置灰 + 点按提示，不发事件（计划 §6-1/8 推荐默认）。
            if (blocked) toast("作者不让转发，收藏不了") else onEvent(MediaViewerEvent.ToggleFavorite)
        }
        RailButton(
            icon = UiR.drawable.ic_forward,
            label = item.forwardCount?.let { formatDouyinCount(it) } ?: "转发",
            description = "转发",
            tint = if (blocked) Color.White.copy(alpha = 0.4f) else Color.White,
            subLabel = if (blocked) {
                if (actions.isChannel) "频道不允许转发" else "作者不让转发"
            } else {
                null
            },
        ) {
            when (actions.forwardAvailability) {
                ForwardAvailability.Allowed -> onEvent(MediaViewerEvent.Forward)
                ForwardAvailability.Blocked ->
                    toast(if (actions.isChannel) "频道不允许转发" else "作者不让转发")
                // Unknown：不标注、点击无误报，等权限确认后再点。
                ForwardAvailability.Unknown -> Unit
            }
        }
        if (canPictureInPicture && item.media is ViewerMedia.Clip) {
            RailButton(
                icon = R.drawable.ic_picture_in_picture,
                label = "小窗",
                description = stringResource(R.string.media_picture_in_picture),
                small = true,
            ) { onEvent(MediaViewerEvent.PictureInPicture) }
        }
        Box {
            RailButton(
                icon = UiR.drawable.ic_more_vert,
                label = "更多",
                description = stringResource(R.string.media_more),
                small = true,
            ) { onMoreOpenChange(true) }
            DouyinMoreMenu(content, moreOpen, onMoreOpenChange, onEvent, feedMode, onSpeedChosen)
        }
    }
}

/**
 * ···/长按菜单（玻璃，采样兜底档如原 More 菜单）：保存/分享/复制/在聊天中显示/静音/倍速/
 * 切换原版/删除，既有功能不丢。倍速展开为子页（复用 [SpeedItems]）。
 */
@Composable
private fun DouyinMoreMenu(
    content: MediaViewerUiState.Content,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onEvent: (MediaViewerEvent) -> Unit,
    feedMode: Boolean = false,
    onSpeedChosen: (Float) -> Unit = {},
) {
    val item = content.current
    val actions = content.actions
    var showsSpeeds by remember { mutableStateOf(false) }
    val close = {
        onExpandedChange(false)
        showsSpeeds = false
    }
    DropdownMenuPopup(expanded = expanded, onDismissRequest = close) {
        val choose = { event: MediaViewerEvent ->
            close()
            onEvent(event)
        }
        if (showsSpeeds && item.media is ViewerMedia.Clip) {
            val count = PlaybackSpeeds.size + 1
            MenuGroup(index = 0, count = 1) {
                DropdownMenuItem(
                    onClick = { showsSpeeds = false },
                    text = { Text(stringResource(R.string.media_speed)) },
                    shape = MenuDefaults.itemShape(0, count).shape,
                    leadingIcon = {
                        Icon(painterResource(UiR.drawable.ic_arrow_back), contentDescription = "返回")
                    },
                    colors = menuItemColors(),
                )
                SpeedItems(current = actions.speed, first = 1, count = count) {
                    onSpeedChosen(it)
                    choose(MediaViewerEvent.SetSpeed(it))
                }
            }
            return@DropdownMenuPopup
        }
        val saveLabel = stringResource(R.string.media_save)
        val shareLabel = stringResource(R.string.media_share)
        val copyLabel = stringResource(R.string.media_copy)
        val showInChatLabel = stringResource(R.string.media_show_in_chat)
        val speedLabel = stringResource(R.string.media_speed)
        val entries = buildList {
            if (actions.canSave) {
                add(MenuEntry(UiR.drawable.ic_download, saveLabel) { choose(MediaViewerEvent.Save) })
                add(MenuEntry(UiR.drawable.ic_share, shareLabel) { choose(MediaViewerEvent.Share) })
                if (item.media is ViewerMedia.Image) {
                    add(MenuEntry(UiR.drawable.ic_content_copy, copyLabel) { choose(MediaViewerEvent.Copy) })
                }
            }
            add(MenuEntry(UiR.drawable.ic_chat, showInChatLabel) { choose(MediaViewerEvent.ShowInChat) })
            if (item.media is ViewerMedia.Clip) {
                val muted = content.playback?.isMuted == true
                add(
                    MenuEntry(
                        if (muted) R.drawable.ic_volume_off_filled else R.drawable.ic_volume_up_filled,
                        if (muted) "取消静音" else "静音",
                    ) { choose(MediaViewerEvent.SetMuted(!muted)) },
                )
                add(MenuEntry(UiR.drawable.ic_tune, speedLabel) { showsSpeeds = true })
            }
            // feed 无原版可切（Stage 7.8）；删除同理，feed 的 canDelete 恒 false 已不显示。
            if (!feedMode) {
                add(MenuEntry(UiR.drawable.ic_star_filled, "切换到原版") {
                    choose(MediaViewerEvent.ToggleMediaStyle)
                })
            }
        }
        val groups = if (actions.canDelete) 2 else 1
        MenuGroup(index = 0, count = groups) {
            entries.forEachIndexed { index, entry ->
                DropdownMenuItem(
                    onClick = entry.onClick,
                    text = { Text(entry.label) },
                    shape = MenuDefaults.itemShape(index, entries.size).shape,
                    leadingIcon = { Icon(painterResource(entry.icon), contentDescription = null) },
                    colors = menuItemColors(),
                )
            }
        }
        if (actions.canDelete) {
            MenuGroup(index = 1, count = groups) {
                val error = MaterialTheme.colorScheme.error
                DropdownMenuItem(
                    onClick = { choose(MediaViewerEvent.Delete) },
                    text = { Text(stringResource(R.string.media_delete)) },
                    shape = MenuDefaults.itemShape(0, 1).shape,
                    leadingIcon = { Icon(painterResource(UiR.drawable.ic_delete), contentDescription = null) },
                    colors = MenuDefaults.itemColors(textColor = error, leadingIconColor = error)
                        .copy(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
                )
            }
        }
    }
}

private class MenuEntry(
    @DrawableRes val icon: Int,
    val label: String,
    val onClick: () -> Unit,
)

/** 菜单组：canonicalGlass 兜底采样（独立窗口），与原 More 菜单同款。 */
@Composable
private fun MenuGroup(
    index: Int,
    count: Int,
    content: @Composable () -> Unit,
) {
    val shape = MenuDefaults.groupShape(index = index, count = count).shape
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShape(index = index, count = count),
        modifier = Modifier.canonicalGlass(shape = shape, tint = GlassTint.Menu, sampling = GlassSampling.Fallback),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) { content() }
}

@Composable
private fun menuItemColors() =
    MenuDefaults.itemColors().copy(
        containerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
    )

/**
 * 右侧栏一钮：canonicalGlass 玻璃圆（采样媒体 Half 档）+ 白图标阴影 + 下方计数/小字。
 * [pending] 时圆内转小圈（收藏进行中）；[small] 为 PiP/··· 的小钮。
 */
@Suppress("LongParameterList") // 图标、计数、无障碍名、颜色与点按。
@Composable
private fun RailButton(
    @DrawableRes icon: Int,
    label: String,
    description: String,
    tint: Color = Color.White,
    subLabel: String? = null,
    pending: Boolean = false,
    small: Boolean = false,
    onClick: () -> Unit,
) {
    val disc = if (small) 40.dp else 50.dp
    Column(
        Modifier
            .width(76.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = description,
            ) { if (!pending) onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(disc)
                .canonicalGlass(shape = CircleShape, tint = GlassTint.TopBar, sampling = GlassSampling.Half),
            contentAlignment = Alignment.Center,
        ) {
            if (pending) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = description,
                    tint = tint,
                    modifier = Modifier.size(if (small) 20.dp else 28.dp),
                )
            }
        }
        Text(
            text = label,
            color = Color.White,
            style = douyinTextStyle(13.sp, FontWeight.Bold),
            maxLines = 1,
        )
        if (subLabel != null) {
            Text(
                text = subLabel,
                color = Color.White.copy(alpha = 0.85f),
                style = douyinTextStyle(10.sp, FontWeight.Normal),
                maxLines = 2,
            )
        }
    }
}

/**
 * 头像圆图：[fileId] 有则 [ViewerImage] 裁圆（TDLib 本地文件，Coil 解码）；无则首字占位圆。
 * 评论抽屉共用。
 */
@Composable
internal fun MediaAvatar(
    fileId: Int?,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.25f))
            .clearAndSetSemantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        if (fileId != null) {
            ViewerImage(fileId, AVATAR_DECODE_PX, AVATAR_DECODE_PX, Modifier.fillMaxSize())
        } else {
            Text(
                text = name.trim().firstOrNull()?.toString() ?: "?",
                color = Color.White,
                style = douyinTextStyle(18.sp, FontWeight.Bold),
            )
        }
    }
}

/**
 * 底部细进度条：3dp 轨，缓冲段白 40%、已播白，拖动/点按 seek（松手才发 [onSeek]，
 * 拖动中本地跟手）。进度在 draw 阶段读 snapshot，不重组。触摸高 28dp 好拖。
 */
@Composable
private fun DouyinProgressBar(
    playback: VideoPlayback,
    onSeek: (Float) -> Unit,
) {
    var scrub by remember(playback.messageId) { mutableFloatStateOf(-1f) }
    val progress = playback.progress
    val buffered = playback.buffered
    Box(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clearAndSetSemantics {
                contentDescription = "播放进度"
                stateDescription = "${(progress() * 100).toInt()}%"
                progressBarRangeInfo = ProgressBarRangeInfo(progress(), 0f..1f)
                setProgress { target ->
                    onSeek(target.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(playback.messageId) {
                detectTapGestures { offset -> onSeek((offset.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(playback.messageId) {
                detectHorizontalDragGestures(
                    onDragStart = { offset -> scrub = (offset.x / size.width).coerceIn(0f, 1f) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        scrub = (change.position.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        if (scrub >= 0f) onSeek(scrub)
                        scrub = -1f
                    },
                    onDragCancel = { scrub = -1f },
                )
            }
            .drawBehind {
                val trackHeight = 3.dp.toPx()
                val top = (size.height - trackHeight) / 2
                val radius = CornerRadius(trackHeight / 2)
                drawRoundRect(Color.White.copy(alpha = 0.3f), Offset(0f, top), Size(size.width, trackHeight), radius)
                val bufferedWidth = size.width * buffered().coerceIn(0f, 1f)
                if (bufferedWidth > 0f) {
                    drawRoundRect(
                        Color.White.copy(alpha = 0.55f),
                        Offset(0f, top),
                        Size(bufferedWidth, trackHeight),
                        radius,
                    )
                }
                val played = if (scrub >= 0f) scrub else progress().coerceIn(0f, 1f)
                val playedWidth = size.width * played
                if (playedWidth > 0f) {
                    drawRoundRect(Color.White, Offset(0f, top), Size(playedWidth, trackHeight), radius)
                }
                if (scrub >= 0f) {
                    drawCircle(Color.White, radius = 6.dp.toPx(), center = Offset(playedWidth, size.height / 2))
                }
            },
    )
}

/**
 * 图片相册分段指示：当前项所在同 [MediaItem.mediaAlbumId] 连续组（albumId=0 视为无相册），
 * 组内每张一段，当前段白、其余白 40%（参考图底部）。单张/无相册不显示。
 */
@Composable
private fun DouyinAlbumSegments(
    items: List<MediaItem>,
    currentIndex: Int,
) {
    val albumId = items.getOrNull(currentIndex)?.mediaAlbumId ?: 0L
    if (albumId == 0L) return
    var start = currentIndex
    while (start > 0 && items[start - 1].mediaAlbumId == albumId) start--
    var end = currentIndex
    while (end < items.lastIndex && items[end + 1].mediaAlbumId == albumId) end++
    val count = end - start + 1
    if (count <= 1) return
    Row(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .padding(horizontal = 10.dp)
            .clearAndSetSemantics {
                contentDescription = "相册第 ${currentIndex - start + 1} 张，共 $count 张"
            },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (start + index == currentIndex) Color.White else Color.White.copy(alpha = 0.4f),
                    ),
            )
        }
    }
}

/** 抖音计数格式：<1万原样，≥1万「x.x万」（5.9万），≥1亿「x.x亿」；整万去小数。 */
internal fun formatDouyinCount(count: Int): String = when {
    count < 10_000 -> count.toString()
    count < 100_000_000 -> trimDecimal(count / 10_000.0) + "万"
    else -> trimDecimal(count / 100_000_000.0) + "亿"
}

private fun trimDecimal(value: Double): String {
    val rounded = Math.round(value * 10) / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
}

/** 白字 + 柔阴影，亮图上可读（抖音同款；非描边）。 */
internal fun douyinTextStyle(
    size: androidx.compose.ui.unit.TextUnit,
    weight: FontWeight,
): TextStyle = TextStyle(
    fontSize = size,
    fontWeight = weight,
    shadow = Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 1f), 4f),
)

private val DouyinHeartRed = Color(0xFFFE2C55)
private val DouyinStarYellow = Color(0xFFFFB800)
private const val AVATAR_DECODE_PX = 144
