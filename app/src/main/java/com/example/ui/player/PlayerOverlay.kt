package com.example.ui.player

import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.firebase.findActivity
import com.example.data.model.UserProfile
import com.example.data.model.VideoItem
import com.example.player.PlayerController
import com.example.player.PlayerSheetMode
import com.example.player.PlayerUiState
import com.example.ui.components.CompactVideoRow
import com.example.ui.components.formatCompactCount
import com.example.ui.components.formatDurationMs
import com.example.ui.components.shareYouTubeVideo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerOverlay(
    controller: PlayerController,
    state: PlayerUiState,
    profile: UserProfile,
    isLiked: Boolean,
    isWatchLater: Boolean,
    isSubscribed: Boolean,
    isInPipMode: Boolean,
    miniBottomOffset: Dp,
    onToggleLike: (VideoItem) -> Unit,
    onToggleWatchLater: (VideoItem) -> Unit,
    onSavePlaylist: (VideoItem) -> Unit,
    onToggleSubscribe: (String, String, String?, String?) -> Unit,
    onOpenChannel: (String) -> Unit,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val currentVideo = state.currentVideo ?: return

    var showPlaybackSheet by remember { mutableStateOf(false) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var descriptionExpanded by remember { mutableStateOf(false) }

    // Manage orientation cleanly when entering/exiting Fullscreen
    DisposableEffect(state.sheetMode) {
        if (state.sheetMode == PlayerSheetMode.FULLSCREEN) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Back press collapses Fullscreen -> Expanded -> Mini
    BackHandler(enabled = state.sheetMode == PlayerSheetMode.FULLSCREEN || state.sheetMode == PlayerSheetMode.EXPANDED) {
        if (state.sheetMode == PlayerSheetMode.FULLSCREEN) {
            controller.toggleFullscreen()
        } else {
            controller.minimize()
        }
    }

    // Picture-in-Picture mode renders ONLY the clean player surface
    if (isInPipMode) {
        PlayerControlsSurface(
            exoPlayer = controller.exoPlayer,
            state = state,
            gesturesEnabled = false,
            isInPipMode = true,
            onMinimize = {},
            onTogglePlayPause = controller::togglePlayPause,
            onSeekTo = controller::seekTo,
            onSeekBy = controller::seekBy,
            onPlayNext = controller::playNextInQueue,
            onToggleFullscreen = {},
            onEnterPip = {},
            onOpenSettingsSheet = {},
            onOpenChaptersSheet = {},
            onToggleCaptions = {},
            onRetry = controller::retryCurrentVideo,
            onSkipPromptedSegment = {},
            onDismissPromptSegment = {},
            onUndoSponsorSkip = {},
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    // Fullscreen Landscape Player
    if (state.sheetMode == PlayerSheetMode.FULLSCREEN) {
        PlayerControlsSurface(
            exoPlayer = controller.exoPlayer,
            state = state,
            gesturesEnabled = profile.swipeGesturesEnabled,
            isInPipMode = false,
            onMinimize = controller::minimize,
            onTogglePlayPause = controller::togglePlayPause,
            onSeekTo = controller::seekTo,
            onSeekBy = controller::seekBy,
            onPlayNext = controller::playNextInQueue,
            onToggleFullscreen = controller::toggleFullscreen,
            onEnterPip = onEnterPip,
            onOpenSettingsSheet = { showPlaybackSheet = true },
            onOpenChaptersSheet = { showChaptersSheet = true },
            onToggleCaptions = {
                if (state.captionsEnabled) {
                    controller.selectCaption(null)
                } else {
                    val firstCap = state.streamBundle?.captions?.firstOrNull()
                    if (firstCap != null) controller.selectCaption(firstCap) else showPlaybackSheet = true
                }
            },
            onRetry = controller::retryCurrentVideo,
            onSkipPromptedSegment = controller::skipPromptedSegment,
            onDismissPromptSegment = controller::dismissPromptSegment,
            onUndoSponsorSkip = controller::undoLastSponsorSkip,
            modifier = Modifier.fillMaxSize()
        )
    }

    // Expanded Full Watch Sheet
    AnimatedVisibility(
        visible = state.sheetMode == PlayerSheetMode.EXPANDED,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
        ) + fadeIn(),
        exit = slideOutVertically(
            targetOffsetY = { it / 2 },
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
        ) + fadeOut()
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                PlayerControlsSurface(
                    exoPlayer = controller.exoPlayer,
                    state = state,
                    gesturesEnabled = profile.swipeGesturesEnabled,
                    isInPipMode = false,
                    onMinimize = controller::minimize,
                    onTogglePlayPause = controller::togglePlayPause,
                    onSeekTo = controller::seekTo,
                    onSeekBy = controller::seekBy,
                    onPlayNext = controller::playNextInQueue,
                    onToggleFullscreen = controller::toggleFullscreen,
                    onEnterPip = onEnterPip,
                    onOpenSettingsSheet = { showPlaybackSheet = true },
                    onOpenChaptersSheet = { showChaptersSheet = true },
                    onToggleCaptions = {
                        if (state.captionsEnabled) {
                            controller.selectCaption(null)
                        } else {
                            val firstCap = state.streamBundle?.captions?.firstOrNull()
                            if (firstCap != null) controller.selectCaption(firstCap) else showPlaybackSheet = true
                        }
                    },
                    onRetry = controller::retryCurrentVideo,
                    onSkipPromptedSegment = controller::skipPromptedSegment,
                    onDismissPromptSegment = controller::dismissPromptSegment,
                    onUndoSponsorSkip = controller::undoLastSponsorSkip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                )

                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .navigationBarsPadding()
                ) {
                    // Title, Views, Expandable Description
                    item(key = "meta") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { descriptionExpanded = !descriptionExpanded }
                                .padding(vertical = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    text = currentVideo.title,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (descriptionExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = "Toggle description",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val metaLine = listOf(
                                state.streamBundle?.viewsText?.ifBlank { currentVideo.viewsText }.orEmpty(),
                                state.streamBundle?.publishedText?.ifBlank { currentVideo.publishedText }.orEmpty()
                            ).filter { it.isNotBlank() }.joinToString(" • ")
                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (descriptionExpanded && !state.streamBundle?.description.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp)
                                ) {
                                    Text(
                                        text = state.streamBundle?.description.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Channel Row + Subscribe Pill
                    item(key = "channel") {
                        val bundle = state.streamBundle
                        val chId = bundle?.channelId?.ifBlank { currentVideo.channelId } ?: currentVideo.channelId
                        val chName = bundle?.channelName?.ifBlank { currentVideo.channelName } ?: currentVideo.channelName
                        val chAvatar = bundle?.channelAvatarUrl?.ifBlank { currentVideo.channelAvatarUrl } ?: currentVideo.channelAvatarUrl
                        val subText = bundle?.subscriberText.orEmpty()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (chId.isNotBlank()) {
                                            controller.minimize()
                                            onOpenChannel(chId)
                                        }
                                    }
                            ) {
                                if (chAvatar.isNotBlank()) {
                                    AsyncImage(
                                        model = chAvatar,
                                        contentDescription = chName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(chName.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        if (chId.isNotBlank()) {
                                            controller.minimize()
                                            onOpenChannel(chId)
                                        }
                                    }
                            ) {
                                Text(
                                    text = chName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (subText.isNotBlank()) {
                                    Text(
                                        text = subText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    onToggleSubscribe(chId, chName, chAvatar.ifBlank { null }, subText.ifBlank { null })
                                },
                                shape = RoundedCornerShape(22.dp),
                                colors = if (isSubscribed) {
                                    ButtonDefaults.filledTonalButtonColors()
                                } else {
                                    ButtonDefaults.buttonColors()
                                },
                                modifier = Modifier.testTag("player_subscribe_button")
                            ) {
                                Text(if (isSubscribed) "Subscribed" else "Subscribe")
                            }
                        }
                    }

                    // Expressive Action Pills + Return YouTube Dislike Bar
                    item(key = "actions") {
                        val ryd = state.dislikeStats
                        val likeText = ryd?.likes?.takeIf { it > 0 }?.let { formatCompactCount(it) }
                            ?: state.streamBundle?.likeCountText?.ifBlank { "Like" }
                            ?: "Like"
                        val dislikeText = if (profile.returnDislikeEnabled && ryd != null && ryd.dislikes > 0) {
                            formatCompactCount(ryd.dislikes)
                        } else "Dislike"

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { onToggleLike(currentVideo) }
                                                    .padding(horizontal = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isLiked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                                                    contentDescription = "Like video",
                                                    tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(likeText, style = MaterialTheme.typography.labelLarge)
                                            }
                                            Spacer(Modifier.width(10.dp))
                                            Box(
                                                modifier = Modifier
                                                    .width(1.dp)
                                                    .height(18.dp)
                                                    .background(MaterialTheme.colorScheme.outlineVariant)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.ThumbDown,
                                                contentDescription = "Dislike count",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = dislikeText,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                item {
                                    AssistChip(
                                        onClick = controller::toggleAudioOnly,
                                        label = { Text(if (state.audioOnlyMode) "Audio Only ON" else "Audio Only") },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.Headphones,
                                                contentDescription = null,
                                                tint = if (state.audioOnlyMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        },
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                }

                                item {
                                    AssistChip(
                                        onClick = { showPlaybackSheet = true },
                                        label = { Text("${state.selectedQualityLabel} • ${state.playbackSpeed}x") },
                                        leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                }

                                if (!state.streamBundle?.chapters.isNullOrEmpty()) {
                                    item {
                                        AssistChip(
                                            onClick = { showChaptersSheet = true },
                                            label = { Text("Chapters (${state.streamBundle?.chapters?.size})") },
                                            leadingIcon = { Icon(Icons.Rounded.ViewList, contentDescription = null) },
                                            shape = RoundedCornerShape(20.dp)
                                        )
                                    }
                                }

                                item {
                                    AssistChip(
                                        onClick = { onToggleWatchLater(currentVideo) },
                                        label = { Text(if (isWatchLater) "Saved Later" else "Watch Later") },
                                        leadingIcon = {
                                            Icon(
                                                if (isWatchLater) Icons.Rounded.Check else Icons.Rounded.BookmarkBorder,
                                                contentDescription = null
                                            )
                                        },
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                }

                                item {
                                    AssistChip(
                                        onClick = { onSavePlaylist(currentVideo) },
                                        label = { Text("Playlist") },
                                        leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null) },
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                }

                                item {
                                    AssistChip(
                                        onClick = onEnterPip,
                                        label = { Text("PiP") },
                                        leadingIcon = { Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = null) },
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                }

                                item {
                                    AssistChip(
                                        onClick = { shareYouTubeVideo(context, currentVideo.videoId, currentVideo.title) },
                                        label = { Text("Share") },
                                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                }
                            }

                            // Like / Dislike Visual Ratio Bar when Return YouTube Dislike is active
                            if (profile.returnDislikeEnabled && ryd != null && (ryd.likes + ryd.dislikes) > 0L) {
                                val ratio = (ryd.likes.toFloat() / (ryd.likes + ryd.dislikes).toFloat()).coerceIn(0f, 1f)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(ratio)
                                                .height(4.dp)
                                                .background(MaterialTheme.colorScheme.tertiary)
                                        )
                                    }
                                    Text(
                                        text = "${(ratio * 100).toInt()}% liked",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Comments Preview Card
                    item(key = "comments_preview") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .clickable { showCommentsSheet = true }
                                .testTag("player_comments_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Comment,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (state.comments.isNotEmpty()) "Comments (${state.comments.size})" else "Comments",
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                                when {
                                    state.isLoadingComments -> {
                                        Text(
                                            text = "Loading top comments...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    state.comments.isNotEmpty() -> {
                                        val top = state.comments.first()
                                        Text(
                                            text = "${top.authorName}: ${top.text}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    else -> {
                                        Text(
                                            text = "Tap to view comments for this video.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Up Next Queue
                    if (state.upNextQueue.isNotEmpty()) {
                        item(key = "up_next_header") {
                            Text(
                                text = "Up Next",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                        items(state.upNextQueue.take(15), key = { "next_${it.videoId}" }) { nextVideo ->
                            CompactVideoRow(
                                video = nextVideo,
                                onClick = { controller.playVideo(nextVideo, 0L, state.audioOnlyMode) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Floating Morphing Expressive Mini-Player
    AnimatedVisibility(
        visible = state.sheetMode == PlayerSheetMode.MINI,
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = miniBottomOffset + 8.dp, start = 12.dp, end = 12.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            val progress = if (state.durationMs > 0L) {
                (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 8.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (dragAmount < -18f) controller.expand()
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            if (kotlin.math.abs(dragAmount) > 65f) controller.closePlayer()
                        }
                    }
                    .clickable(onClick = controller::expand)
                    .testTag("floating_mini_player")
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 72.dp, height = 42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black)
                        ) {
                            AsyncImage(
                                model = currentVideo.thumbnailUrl,
                                contentDescription = currentVideo.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentVideo.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentVideo.channelName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        IconButton(
                            onClick = controller::togglePlayPause,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play"
                            )
                        }

                        IconButton(
                            onClick = controller::closePlayer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close mini player"
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .height(3.dp)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }
            }
        }
    }

    // Playback Settings Sheet (Quality / Speed / Captions / Audio-Only)
    if (showPlaybackSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPlaybackSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Playback Options", style = MaterialTheme.typography.titleLarge)

                // Quality
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Video Quality", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.availableQualities) { q ->
                            val selected = q == state.selectedQualityLabel && !state.audioOnlyMode
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        controller.selectQuality(q)
                                        showPlaybackSheet = false
                                    }
                            ) {
                                Text(
                                    text = q,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                // Speed
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Playback Speed", style = MaterialTheme.typography.titleSmall)
                    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(speeds) { sp ->
                            val selected = kotlin.math.abs(state.playbackSpeed - sp) < 0.01f
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        controller.setPlaybackSpeed(sp)
                                        showPlaybackSheet = false
                                    }
                            ) {
                                Text(
                                    text = "${sp}x",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }

                // Captions
                val captions = state.streamBundle?.captions.orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.ClosedCaption, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Captions / Subtitles", style = MaterialTheme.typography.titleSmall)
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            val offSelected = state.selectedCaption == null
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (offSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        controller.selectCaption(null)
                                        showPlaybackSheet = false
                                    }
                            ) {
                                Text(
                                    text = "Off",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (offSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                        items(captions) { cap ->
                            val selected = state.selectedCaption?.languageCode == cap.languageCode &&
                                state.selectedCaption.name == cap.name
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        controller.selectCaption(cap)
                                        showPlaybackSheet = false
                                    }
                            ) {
                                Text(
                                    text = cap.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Chapters Bottom Sheet
    if (showChaptersSheet) {
        val chapters = state.streamBundle?.chapters.orEmpty()
        ModalBottomSheet(
            onDismissRequest = { showChaptersSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Chapters", style = MaterialTheme.typography.titleLarge)
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(340.dp)
                ) {
                    items(chapters) { ch ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    controller.seekTo(ch.startMs)
                                    showChaptersSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = formatDurationMs(ch.startMs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = ch.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Comments Bottom Sheet
    if (showCommentsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCommentsSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Comments", style = MaterialTheme.typography.titleLarge)
                if (state.isLoadingComments) {
                    Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (state.comments.isEmpty()) {
                    Text(
                        text = "No comments loaded for this video.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.height(420.dp)
                    ) {
                        items(state.comments, key = { it.id }) { comment ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        if (comment.authorAvatarUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = comment.authorAvatarUrl,
                                                contentDescription = comment.authorName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(comment.authorName.take(1).uppercase(), style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                    Column {
                                        Text(
                                            text = comment.authorName,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                        if (comment.publishedText.isNotBlank()) {
                                            Text(
                                                text = comment.publishedText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = comment.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "👍 ${comment.likeCountText}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (comment.replyCountText.isNotBlank()) {
                                        Text(
                                            text = comment.replyCountText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                        }
                    }
                }
            }
        }
    }
}
