package com.example.ui.screens

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.model.DislikeStats
import com.example.data.model.VideoItem
import com.example.data.youtube.RecommendationRepository
import com.example.player.PulsePlayerHolder
import com.example.ui.components.formatCompactCount
import com.example.ui.components.shareYouTubeVideo
import com.example.viewmodel.ShortsUiState

@OptIn(UnstableApi::class)
@Composable
fun ShortsScreen(
    shortsState: ShortsUiState,
    likedIds: Set<String>,
    subscribedChannelIds: Set<String>,
    repository: RecommendationRepository,
    bottomPadding: Dp,
    isScreenActive: Boolean,
    onRetry: () -> Unit,
    onToggleLike: (VideoItem) -> Unit,
    onToggleSubscribe: (VideoItem) -> Unit,
    onOpenInFullPlayer: (VideoItem) -> Unit
) {
    val context = LocalContext.current

    if (shortsState.isLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    if (shortsState.shorts.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = shortsState.error ?: "No Shorts available right now",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium
                )
                Button(onClick = onRetry, shape = RoundedCornerShape(22.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Reload Shorts")
                }
            }
        }
        return
    }

    val shortsExoPlayer = remember(context) {
        ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(PulsePlayerHolder.createOkHttpDataSourceFactory()))
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            shortsExoPlayer.release()
        }
    }

    val pagerState = rememberPagerState(pageCount = { shortsState.shorts.size })
    var isPausedByUser by remember { mutableStateOf(false) }
    var currentDislikeStats by remember { mutableStateOf<DislikeStats?>(null) }
    var isResolvingShort by remember { mutableStateOf(true) }

    LaunchedEffect(isScreenActive) {
        if (!isScreenActive) {
            shortsExoPlayer.pause()
        } else if (!isPausedByUser) {
            shortsExoPlayer.play()
        }
    }

    val activeShort = shortsState.shorts.getOrNull(pagerState.currentPage)
    LaunchedEffect(activeShort?.videoId, isScreenActive) {
        val item = activeShort ?: return@LaunchedEffect
        if (!isScreenActive) return@LaunchedEffect
        isPausedByUser = false
        isResolvingShort = true
        currentDislikeStats = null
        shortsExoPlayer.stop()
        shortsExoPlayer.clearMediaItems()

        val bundle = repository.loadStreamBundle(item.videoId)
        val playableUrl = bundle?.progressiveStreams?.firstOrNull()?.url
            ?: bundle?.hlsManifestUrl
            ?: bundle?.adaptiveVideoStreams?.firstOrNull()?.url

        if (playableUrl != null) {
            shortsExoPlayer.setMediaItem(MediaItem.fromUri(playableUrl))
            shortsExoPlayer.prepare()
            shortsExoPlayer.playWhenReady = true
        }
        isResolvingShort = false
        currentDislikeStats = repository.loadDislikeStats(item.videoId)
    }

    VerticalPager(
        state = pagerState,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("shorts_vertical_pager")
    ) { page ->
        val shortItem = shortsState.shorts[page]
        val isCurrentPage = page == pagerState.currentPage
        val isLiked = shortItem.videoId in likedIds
        val isSubscribed = shortItem.channelId.isNotBlank() && shortItem.channelId in subscribedChannelIds

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    if (isCurrentPage) {
                        if (shortsExoPlayer.isPlaying) {
                            shortsExoPlayer.pause()
                            isPausedByUser = true
                        } else {
                            shortsExoPlayer.play()
                            isPausedByUser = false
                        }
                    }
                }
        ) {
            if (isCurrentPage) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { view ->
                        if (view.player !== shortsExoPlayer) {
                            view.player = shortsExoPlayer
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (!isCurrentPage || isResolvingShort) {
                AsyncImage(
                    model = shortItem.thumbnailUrl,
                    contentDescription = shortItem.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (isCurrentPage && isResolvingShort) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            if (isCurrentPage && isPausedByUser) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Resume Short",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
            }

            // Bottom dark gradient scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )

            // Right floating Expressive Action Rail
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = bottomPadding + 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ShortRailButton(
                    icon = if (isLiked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                    label = currentDislikeStats?.likes?.takeIf { isCurrentPage && it > 0 }?.let { formatCompactCount(it) } ?: "Like",
                    tint = if (isLiked) MaterialTheme.colorScheme.primary else Color.White,
                    onClick = { onToggleLike(shortItem) }
                )
                ShortRailButton(
                    icon = Icons.Rounded.ThumbDown,
                    label = currentDislikeStats?.dislikes?.takeIf { isCurrentPage && it > 0 }?.let { formatCompactCount(it) } ?: "Dislike",
                    tint = Color.White,
                    onClick = {}
                )
                ShortRailButton(
                    icon = Icons.Rounded.Comment,
                    label = "Watch",
                    tint = Color.White,
                    onClick = { onOpenInFullPlayer(shortItem) }
                )
                ShortRailButton(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    tint = Color.White,
                    onClick = { shareYouTubeVideo(context, shortItem.videoId, shortItem.title) }
                )
                ShortRailButton(
                    icon = Icons.Rounded.OpenInFull,
                    label = "Player",
                    tint = Color.White,
                    onClick = { onOpenInFullPlayer(shortItem) }
                )
            }

            // Bottom-left metadata & Subscribe pill
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.78f)
                    .padding(start = 16.dp, bottom = bottomPadding + 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(34.dp)
                    ) {
                        if (shortItem.channelAvatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = shortItem.channelAvatarUrl,
                                contentDescription = shortItem.channelName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = shortItem.channelName.take(1).uppercase(),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }

                    Text(
                        text = shortItem.channelName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    if (shortItem.channelId.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isSubscribed) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onToggleSubscribe(shortItem) }
                        ) {
                            Text(
                                text = if (isSubscribed) "Subscribed" else "Subscribe",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSubscribed) Color.White else MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Text(
                    text = shortItem.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ShortRailButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.45f),
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White
        )
    }
}
