package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kyralabs.pingogram.core.ui.R as UiR
import kotlinx.coroutines.launch

/**
 * Stage 7.0 评论抽屉（参考图 media-ref-douyin-comments）：下半屏**白底圆角、不用液态玻璃**
 * （规格明示），标题「评论 N」+ 关闭 X，列表头像/名字/文本/图片缩略/时间，底部输入框
 * 「发条评论，说说你的感受」+ 发送。打开时视频继续播、不缩画面（本层只是盖在 pager 上的
 * overlay，不发暂停事件）；下拉标题区或点抽屉外关闭，且手势被本层吞掉、不误触竖滑翻页。
 *
 * 状态来自 [MediaViewerUiState.Content.comments]，三态严格分开（Stage 7.3）：
 * [MediaCommentsState.Unavailable]（真无评论功能）显示「作者未开启评论」且不可发；
 * [MediaCommentsState.Empty]（已开启、0 条）显示「抢个首评」可发；
 * [MediaCommentsState.Failed]（加载失败）显示错误+重试，不冒充未开启、不另弹吐司；
 * [MediaCommentsState.Loading] 小圈。关闭发 [MediaViewerEvent.CloseComments]，
 * 重试发 [MediaViewerEvent.RetryComments]，发送发 [MediaViewerEvent.SendComment]。
 */
@Composable
internal fun MediaCommentsDrawer(
    content: MediaViewerUiState.Content,
    onEvent: (MediaViewerEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = content.comments
    if (state is MediaCommentsState.Closed) return
    val close = { onEvent(MediaViewerEvent.CloseComments) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    // Stage 9.5: the drawer used to appear at full height in one
    // frame — the whole lower screen jumped. It now slides in by
    // layer translation only (no layout change, video untouched).
    val enterOffset = remember { androidx.compose.animation.core.Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        enterOffset.animateTo(
            0f,
            androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing),
        )
    }
    val scope = rememberCoroutineScope()
    val closeThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    Box(modifier.fillMaxSize()) {
        // 抽屉外区域：点按关闭；竖拖被吞，不落到 pager 翻页。
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "关闭评论",
                ) { close() }
                .draggable(
                    state = rememberDraggableState { },
                    orientation = Orientation.Vertical,
                ),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.62f)
                .imePadding()
                .graphicsLayer { translationY = dragOffset.coerceAtLeast(0f) + enterOffset.value * size.height }
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(Color.White)
                // 抽屉本体吞掉点按，避免穿透到上面的关闭层。
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { },
        ) {
            // 标题行可下拉关闭（抖音同款）；列表区滚动不与关闭手势抢。
            Row(
                Modifier
                    .fillMaxWidth()
                    .draggable(
                        state = rememberDraggableState { delta ->
                            dragOffset = (dragOffset + delta).coerceAtLeast(0f)
                        },
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocity ->
                            if (dragOffset > closeThresholdPx || velocity > 1200f) {
                                close()
                            } else {
                                scope.launch {
                                    animate(dragOffset, 0f) { value, _ ->
                                        dragOffset = value
                                    }
                                }
                            }
                        },
                    )
                    .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val count = content.current.replyCount
                    ?: (state as? MediaCommentsState.Loaded)?.comments?.size
                Text(
                    text = if (count != null) "评论 ${formatDouyinCount(count)}" else "评论",
                    color = Color(0xFF161823),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF1F1F2))
                        .clickable(role = Role.Button, onClickLabel = "关闭评论") { close() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(UiR.drawable.ic_close),
                        contentDescription = "关闭评论",
                        tint = Color(0xFF161823),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            HorizontalDivider(color = Color(0xFFF1F1F2))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state) {
                    MediaCommentsState.Loading -> CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center).size(28.dp),
                        color = Color(0xFFFE2C55),
                        strokeWidth = 2.5.dp,
                    )

                    MediaCommentsState.Unavailable -> DrawerHint("作者未开启评论")

                    is MediaCommentsState.Failed -> DrawerError(
                        onRetry = { onEvent(MediaViewerEvent.RetryComments) },
                    )

                    MediaCommentsState.Empty -> DrawerHint("抢个首评")
                    is MediaCommentsState.Loaded -> {
                        if (state.comments.isEmpty()) {
                            DrawerHint("抢个首评")
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(state.comments, key = { it.id }) { comment ->
                                    CommentRow(comment)
                                }
                            }
                        }
                    }

                    MediaCommentsState.Closed -> Unit
                }
            }
            // Stage 7.3: the input only where sending can actually land — an
            // open thread with its comments (or none yet). Unavailable, Failed
            // and Loading have no thread to send into; showing it there ate
            // the typed text silently.
            if (state is MediaCommentsState.Empty || state is MediaCommentsState.Loaded) {
                CommentInput(onSend = { text -> onEvent(MediaViewerEvent.SendComment(text)) })
            }
        }
    }
}

/** 加载失败态（Stage 7.3）：错误文案+重试钮，区别于「作者未开启评论」。 */
@Composable
private fun DrawerError(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "评论加载失败", color = Color(0xFF8A8B91), fontSize = 15.sp)
        Box(
            Modifier
                .padding(top = 12.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFFFE2C55))
                .clickable(role = Role.Button, onClickLabel = "重试加载评论") { onRetry() }
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Text(text = "重试", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun DrawerHint(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = text, color = Color(0xFF8A8B91), fontSize = 15.sp)
    }
}

/** 一条评论：头像 + 名字（灰）/文本（黑）/图片缩略/时间（灰），照参考图。 */
@Composable
private fun CommentRow(comment: MediaCommentItem) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        // 白底上占位圆需深色字：MediaAvatar 占位为白字半透明圆，抽屉里单独包一层灰底。
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color(0xFFE8E8EA)),
            contentAlignment = Alignment.Center,
        ) {
            MediaAvatar(
                fileId = comment.avatarFileId,
                name = comment.sender,
                size = 36.dp,
                contentDescription = comment.sender,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text = comment.sender, color = Color(0xFF8A8B91), fontSize = 13.sp)
            if (comment.text.isNotEmpty()) {
                Text(
                    text = comment.text,
                    color = Color(0xFF161823),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (comment.imageFileId != null) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(160.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFF1F1F2)),
                ) {
                    ViewerImage(comment.imageFileId, COMMENT_IMAGE_DECODE_PX, COMMENT_IMAGE_DECODE_PX, Modifier.fillMaxSize())
                }
            }
            Text(
                text = comment.date,
                color = Color(0xFFB0B1B7),
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** 底部输入：灰圆角框「发条评论，说说你的感受」+ 发送钮（有字才亮）。 */
@Composable
private fun CommentInput(onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val canSend = text.isNotBlank()
    val send = {
        if (canSend) {
            onSend(text.trim())
            text = ""
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.White)
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(50))
                .background(Color(0xFFF1F1F2))
                .padding(horizontal = 16.dp, vertical = 11.dp),
        ) {
            if (text.isEmpty()) {
                Text(text = "发条评论，说说你的感受", color = Color(0xFF8A8B91), fontSize = 15.sp)
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = TextStyle(color = Color(0xFF161823), fontSize = 15.sp),
                cursorBrush = SolidColor(Color(0xFFFE2C55)),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "发条评论，说说你的感受" },
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (canSend) Color(0xFFFE2C55) else Color(0xFFF1F1F2))
                .clickable(role = Role.Button, onClickLabel = "发送评论", enabled = canSend) { send() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(UiR.drawable.ic_send_filled),
                contentDescription = "发送评论",
                tint = if (canSend) Color.White else Color(0xFFB0B1B7),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private const val COMMENT_IMAGE_DECODE_PX = 480
