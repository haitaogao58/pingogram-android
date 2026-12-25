package dev.kyralabs.pingogram.core.ui.music

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.kyralabs.pingogram.core.domain.repository.MusicPlayMode
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassSlider
import dev.kyralabs.pingogram.core.ui.glass.GlassSettings
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.image.TdlibFileImage

/** One row of the player's queue or favourites list (stage 8.9). */
data class MusicPlayerTrack(
    val key: String,
    val title: String,
    val performer: String,
    val durationSeconds: Int,
    val coverFileId: Int?,
    val isCurrent: Boolean = false,
)

/**
 * Stage 8.9: the full-screen music player, QQ-Music style — a vinyl record (deliberately not liquid glass)
 * that turns while [isPlaying], the cover at its centre, title and performer bottom-left with the heart at
 * their right, a seek bar, and mode / previous / play-pause / next / queue along the bottom. The background is
 * the global wallpaper blurred, or a plain surface without one. [progress] is 0–1, read as it changes.
 * The queue button opens a sheet with 正在播放 and 音乐收藏; favourites remove on long press.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicVinylPlayer(
    title: String,
    performer: String,
    coverFileId: Int?,
    isPlaying: Boolean,
    isFavourite: Boolean,
    progress: () -> Float,
    durationSeconds: Int,
    mode: MusicPlayMode,
    queue: List<MusicPlayerTrack>,
    favourites: List<MusicPlayerTrack>,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onCycleMode: () -> Unit,
    onToggleFavourite: () -> Unit,
    onPlayQueue: (Int) -> Unit,
    onPlayFavourite: (Int) -> Unit,
    onRemoveFavourite: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var sheetOpen by remember { mutableIntStateOf(0) } // 0 closed, 1 queue, 2 favourites tab first
    Box(modifier.fillMaxSize()) {
        if (GlassSettings.backgroundUri != null) {
            Box(Modifier.fillMaxSize().blur(28.dp).glassAuroraBackground())
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.35f)))
        } else {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        }
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassRoundButton(R.drawable.ic_keyboard_arrow_down, "收起播放器", onClose)
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.weight(1f))
            VinylDisc(coverFileId, isPlaying, Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Stage 9.5: both lines always occupy their height, so
                // switching between a track with a performer and one
                // without cannot shove the seek bar and controls.
                Column(Modifier.weight(1f)) {
                    Text(
                        title.ifBlank { "音频" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        performer.ifBlank { " " },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GlassRoundButton(
                    if (isFavourite) R.drawable.ic_favorite_filled else R.drawable.ic_favorite,
                    if (isFavourite) "取消收藏" else "收藏",
                    onToggleFavourite,
                    tint = if (isFavourite) Color(0xFFE5484D) else MaterialTheme.colorScheme.onSurface,
                )
            }
            SeekBar(progress, durationSeconds, onSeek)
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModeButton(mode, onCycleMode)
                GlassRoundButton(R.drawable.ic_skip_previous_filled, "上一首", onPrevious)
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .canonicalGlass(CircleShape, GlassTint.Surface, GlassSampling.Half)
                        .clickable(onClick = onPlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(
                            if (isPlaying) R.drawable.ic_pause_filled else R.drawable.ic_play_arrow_filled,
                        ),
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        modifier = Modifier.size(36.dp),
                    )
                }
                GlassRoundButton(R.drawable.ic_skip_next_filled, "下一首", onNext)
                GlassRoundButton(R.drawable.ic_format_list_bulleted, "播放列表", { sheetOpen = 1 })
            }
        }
    }
    if (sheetOpen != 0) {
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = 0 },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        ) {
            QueueSheet(
                queue = queue,
                favourites = favourites,
                onPlayQueue = {
                    sheetOpen = 0
                    onPlayQueue(it)
                },
                onPlayFavourite = {
                    sheetOpen = 0
                    onPlayFavourite(it)
                },
                onRemoveFavourite = onRemoveFavourite,
            )
        }
    }
}

@Composable
private fun VinylDisc(
    coverFileId: Int?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    // Stage 9.5: the angle accumulates only while playing and holds
    // where it stopped on pause; the old infinite transition snapped
    // back to 0 the moment isPlaying went false, so the disc visibly
    // jumped on every pause. Read in the layer phase only.
    val angle = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (true) {
                angle.animateTo(
                    angle.value + 360f,
                    tween(18_000, easing = LinearEasing),
                )
                angle.snapTo(angle.value % 360f)
            }
        }
    }
    Box(
        modifier
            .size(300.dp)
            .graphicsLayer { rotationZ = angle.value },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            drawCircle(Color(0xFF141414), radius)
            for (ring in 1..7) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.07f),
                    radius = radius * (0.98f - ring * 0.055f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f),
                )
            }
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = radius * 0.72f,
                center = Offset(size.width * 0.36f, size.height * 0.30f),
            )
        }
        Box(
            Modifier
                .size(150.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (coverFileId != null) {
                AsyncImage(
                    model = TdlibFileImage(coverFileId),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Icon(
                    painterResource(R.drawable.ic_music_note),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(Modifier.size(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface))
    }
}

@Composable
private fun SeekBar(
    progress: () -> Float,
    durationSeconds: Int,
    onSeek: (Float) -> Unit,
) {
    var dragging by remember { mutableFloatStateOf(-1f) }
    val shown = if (dragging >= 0f) dragging else progress().coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        GlassSlider(
            value = shown,
            valueRange = 0f..1f,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                if (dragging >= 0f) onSeek(dragging)
                dragging = -1f
            },
        )
        // Stage 9.5: fixed-width clocks, so 9:59 -> 10:00 cannot
        // shift the row while playing or scrubbing.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                formatClock((shown * durationSeconds).toInt()),
                modifier = Modifier.width(56.dp),
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                formatClock(durationSeconds),
                modifier = Modifier.width(56.dp),
                style = MaterialTheme.typography.labelMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
    }
}

@Composable
private fun ModeButton(
    mode: MusicPlayMode,
    onClick: () -> Unit,
) {
    val label =
        when (mode) {
            MusicPlayMode.SingleLoop -> "单首循环"
            MusicPlayMode.ListLoop -> "列表循环"
            MusicPlayMode.Shuffle -> "随机"
            MusicPlayMode.Reverse -> "列表反转"
        }
    // Stage 9.5: fixed width — the label changes length per mode
    // (随机 vs 单首循环) and used to shove the whole control row.
    Box(
        Modifier
            .width(88.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .canonicalGlass(RoundedCornerShape(50), GlassTint.Surface, GlassSampling.Half)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun GlassRoundButton(
    icon: Int,
    description: String,
    onClick: () -> Unit,
    tint: Color = Color.Unspecified,
) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .canonicalGlass(CircleShape, GlassTint.Surface, GlassSampling.Half)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = description, tint = tint, modifier = Modifier.size(24.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun QueueSheet(
    queue: List<MusicPlayerTrack>,
    favourites: List<MusicPlayerTrack>,
    onPlayQueue: (Int) -> Unit,
    onPlayFavourite: (Int) -> Unit,
    onRemoveFavourite: (Int) -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    // Stage 9.5: fixed sheet height — switching 正在播放/音乐收藏 or
    // an empty list used to resize the sheet and jump the content.
    Column(Modifier.fillMaxWidth().height(520.dp).padding(horizontal = 20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            SheetTab("正在播放", tab == 0) { tab = 0 }
            SheetTab("音乐收藏", tab == 1) { tab = 1 }
        }
        Spacer(Modifier.height(8.dp))
        val tracks = if (tab == 0) queue else favourites
        if (tracks.isEmpty()) {
            Text(
                if (tab == 0) "队列里还没有歌曲" else "还没有收藏，点播放页的爱心收藏",
                modifier = Modifier.padding(vertical = 24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                itemsIndexed(tracks, key = { _, track -> track.key }) { index, track ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { if (tab == 0) onPlayQueue(index) else onPlayFavourite(index) },
                                onLongClick = { if (tab == 1) onRemoveFavourite(index) },
                            )
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.title.ifBlank { "音频" },
                                color =
                                    if (track.isCurrent) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                fontWeight = if (track.isCurrent) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (track.performer.isNotBlank()) {
                                Text(
                                    track.performer,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Text(formatClock(track.durationSeconds), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SheetTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Text(
        label,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        color =
            if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun formatClock(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    return "%d:%02d".format(safe / 60, safe % 60)
}

/**
 * Stage 8.9: a song tapped outside the chat feature (shared media) asks the app's music player to open it;
 * the player host collects these. Features share no code, so the request crosses through here.
 */
object MusicPlayerRequests {
    private val mutable =
        kotlinx.coroutines.flow.MutableSharedFlow<Pair<Long, Long>>(extraBufferCapacity = 4)
    val requests: kotlinx.coroutines.flow.SharedFlow<Pair<Long, Long>> = mutable

    fun play(
        chatId: Long,
        messageId: Long,
    ) {
        mutable.tryEmit(chatId to messageId)
    }
}
