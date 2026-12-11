package com.example.ui.player

import android.content.Context
import android.media.AudioManager
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.data.firebase.findActivity
import com.example.data.model.SponsorSegment
import com.example.data.model.VideoChapter
import com.example.player.PlayerSheetMode
import com.example.player.PlayerUiState
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.sponsorCategoryColor
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
fun PlayerControlsSurface(
    exoPlayer: ExoPlayer,
    state: PlayerUiState,
    gesturesEnabled: Boolean,
    isInPipMode: Boolean,
    onMinimize: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onPlayNext: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onOpenChaptersSheet: () -> Unit,
    onToggleCaptions: () -> Unit,
    onRetry: () -> Unit,
    onSkipPromptedSegment: () -> Unit,
    onDismissPromptSegment: () -> Unit,
    onUndoSponsorSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudIsBrightness by remember { mutableStateOf(true) }
    var gestureHudFraction by remember { mutableFloatStateOf(0.5f) }
    var seekRippleText by remember { mutableStateOf<String?>(null) }

    var brightnessAccum by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
        )
    }
    var volumeAccum by remember {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        mutableFloatStateOf(cur.toFloat() / max.toFloat())
    }

    LaunchedEffect(controlsVisible, state.isPlaying, isInPipMode) {
        if (controlsVisible && state.isPlaying && !isInPipMode) {
            delay(3500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(seekRippleText) {
        if (seekRippleText != null) {
            delay(750L)
            seekRippleText = null
        }
    }

    val currentChapter = remember(state.streamBundle?.chapters, state.positionMs) {
        val chapters = state.streamBundle?.chapters.orEmpty()
        chapters.lastOrNull { it.startMs <= state.positionMs }
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .onSizeChanged { boxSize = it }
            .pointerInput(gesturesEnabled, isInPipMode, boxSize) {
                if (isInPipMode) return@pointerInput
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = { offset ->
                        if (boxSize.width > 0) {
                            if (offset.x < boxSize.width / 2f) {
                                onSeekBy(-10_000L)
                                seekRippleText = "-10s"
                            } else {
                                onSeekBy(10_000L)
                                seekRippleText = "+10s"
                            }
                        }
                    }
                )
            }
            .pointerInput(gesturesEnabled, isInPipMode, boxSize) {
                if (!gesturesEnabled || isInPipMode) return@pointerInput
                detectVerticalDragGestures(
                    onDragEnd = { gestureHudLabel = null },
                    onDragCancel = { gestureHudLabel = null },
                    onVerticalDrag = { change, dragAmount ->
                        if (boxSize.height <= 0 || boxSize.width <= 0) return@detectVerticalDragGestures
                        val delta = -dragAmount / (boxSize.height * 0.85f)
                        val isLeft = change.position.x < boxSize.width / 2f
                        if (isLeft) {
                            brightnessAccum = (brightnessAccum + delta).coerceIn(0.05f, 1.0f)
                            activity?.window?.let { win ->
                                val lp = win.attributes
                                lp.screenBrightness = brightnessAccum
                                win.attributes = lp
                            }
                            gestureHudIsBrightness = true
                            gestureHudFraction = brightnessAccum
                            gestureHudLabel = "${(brightnessAccum * 100).roundToInt()}%"
                        } else {
                            volumeAccum = (volumeAccum + delta).coerceIn(0f, 1f)
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                            val targetVol = (volumeAccum * maxVol).roundToInt().coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                            gestureHudIsBrightness = false
                            gestureHudFraction = volumeAccum
                            gestureHudLabel = "${(volumeAccum * 100).roundToInt()}%"
                        }
                    }
                )
            }
    ) {
        // Video Surface or Audio-Only Artwork
        if (state.audioOnlyMode) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = state.currentVideo?.thumbnailUrl,
                    contentDescription = state.currentVideo?.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Audio-Only Mode",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Loading / Buffering spinner
        if ((state.isLoadingStream || state.isBuffering) && state.streamError == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Stream Error Overlay
        if (state.streamError != null && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.8f))
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = state.streamError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White
                    )
                    Button(onClick = onRetry, shape = RoundedCornerShape(20.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Retry Stream")
                    }
                }
            }
        }

        // Double-Tap Seek Ripple Pill
        AnimatedVisibility(
            visible = seekRippleText != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.72f)
            ) {
                Text(
                    text = seekRippleText.orEmpty(),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        }

        // Brightness / Volume Swipe Gesture HUD Pill
        AnimatedVisibility(
            visible = gestureHudLabel != null && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.Black.copy(alpha = 0.78f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (gestureHudIsBrightness) Icons.Rounded.Brightness6 else Icons.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(gestureHudFraction)
                                .height(6.dp)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                    Text(
                        text = gestureHudLabel.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        // Interactive Controls Overlay (hidden in PiP)
        AnimatedVisibility(
            visible = controlsVisible && !isInPipMode && state.streamError == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.65f),
                                Color.Black.copy(alpha = 0.15f),
                                Color.Black.copy(alpha = 0.75f)
                            )
                        )
                    )
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = if (state.sheetMode == PlayerSheetMode.FULLSCREEN) onToggleFullscreen else onMinimize,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_collapse_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Minimize player",
                            tint = Color.White
                        )
                    }

                    if (state.sheetMode == PlayerSheetMode.FULLSCREEN) {
                        Text(
                            text = state.currentVideo?.title.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }

                    IconButton(
                        onClick = onToggleCaptions,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (state.captionsEnabled) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                            contentDescription = "Toggle captions",
                            tint = if (state.captionsEnabled) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }

                    IconButton(
                        onClick = onEnterPip,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_pip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Picture in Picture",
                            tint = Color.White
                        )
                    }

                    IconButton(
                        onClick = onOpenSettingsSheet,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Quality and speed",
                            tint = Color.White
                        )
                    }
                }

                // Center Play / Rewind / Forward Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(26.dp)
                ) {
                    IconButton(
                        onClick = { onSeekBy(-10_000L) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastRewind,
                            contentDescription = "Rewind 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onTogglePlayPause)
                            .testTag("player_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { onSeekBy(10_000L) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FastForward,
                            contentDescription = "Forward 10 seconds",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    if (state.upNextQueue.isNotEmpty()) {
                        IconButton(
                            onClick = onPlayNext,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next video",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                // Bottom Bar: Timestamps, Chapter Pill, Quality Badge, Fullscreen + SponsorBlock Scrubber
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${formatDurationMs(state.positionMs)} / ${formatDurationMs(state.durationMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )

                        if (currentChapter != null) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(onClick = onOpenChaptersSheet)
                            ) {
                                Text(
                                    text = currentChapter.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenSettingsSheet)
                        ) {
                            Text(
                                text = "${state.selectedQualityLabel} • ${state.playbackSpeed}x",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }

                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("player_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = if (state.sheetMode == PlayerSheetMode.FULLSCREEN) {
                                    Icons.Rounded.FullscreenExit
                                } else {
                                    Icons.Rounded.Fullscreen
                                },
                                contentDescription = "Toggle fullscreen",
                                tint = Color.White
                            )
                        }
                    }

                    SponsorBlockScrubber(
                        positionMs = state.positionMs,
                        bufferedMs = state.bufferedPositionMs,
                        durationMs = state.durationMs,
                        segments = state.sponsorSegments,
                        chapters = state.streamBundle?.chapters.orEmpty(),
                        onSeekTo = onSeekTo
                    )
                }
            }
        }

        // SponsorBlock Manual Skip Prompt Pill
        if (state.activePromptSegment != null && !isInPipMode) {
            val seg = state.activePromptSegment
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 56.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Skip ${seg.label}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.clickable(onClick = onSkipPromptedSegment)
                    )
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.inversePrimary,
                        modifier = Modifier.clickable(onClick = onDismissPromptSegment)
                    )
                }
            }
        }

        // SponsorBlock Auto-Skipped Undo Toast Pill
        if (state.skippedBanner != null && !isInPipMode) {
            val banner = state.skippedBanner
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = Color.Black.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 56.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clickable(onClick = onUndoSponsorSkip)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Skipped ${banner.segment.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                    Icon(
                        imageVector = Icons.Rounded.Undo,
                        contentDescription = "Undo skip",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Undo",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SponsorBlockScrubber(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    segments: List<SponsorSegment>,
    chapters: List<VideoChapter>,
    onSeekTo: (Long) -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    var dragging by remember { mutableStateOf(false) }
    var dragPosMs by remember { mutableLongStateOf(positionMs) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    val displayedPos = if (dragging) dragPosMs else positionMs
    val safeDuration = durationMs.coerceAtLeast(1L)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                    onSeekTo((frac * safeDuration).toLong())
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        val frac = (offset.x / widthPx).coerceIn(0f, 1f)
                        dragPosMs = (frac * safeDuration).toLong()
                    },
                    onHorizontalDrag = { change, _ ->
                        val frac = (change.position.x / widthPx).coerceIn(0f, 1f)
                        dragPosMs = (frac * safeDuration).toLong()
                    },
                    onDragEnd = {
                        dragging = false
                        onSeekTo(dragPosMs)
                    },
                    onDragCancel = { dragging = false }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
        ) {
            val trackHeight = if (dragging) 6.dp.toPx() else 4.dp.toPx()
            val cy = size.height / 2f
            val top = cy - trackHeight / 2f
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            // Track background
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, top),
                size = Size(size.width, trackHeight),
                cornerRadius = corner
            )

            // Buffered progress
            val bufFrac = (bufferedMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.45f),
                topLeft = Offset(0f, top),
                size = Size(size.width * bufFrac, trackHeight),
                cornerRadius = corner
            )

            // Active played progress
            val playFrac = (displayedPos.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
            drawRoundRect(
                color = primaryColor,
                topLeft = Offset(0f, top),
                size = Size(size.width * playFrac, trackHeight),
                cornerRadius = corner
            )

            // SponsorBlock colored segment overlays
            segments.forEach { seg ->
                val startFrac = (seg.startMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                val endFrac = (seg.endMs.toFloat() / safeDuration.toFloat()).coerceIn(startFrac, 1f)
                val segWidth = ((endFrac - startFrac) * size.width).coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    color = sponsorCategoryColor(seg.category),
                    topLeft = Offset(startFrac * size.width, top),
                    size = Size(segWidth, trackHeight),
                    cornerRadius = corner
                )
            }

            // Chapter notch dividers
            chapters.drop(1).forEach { ch ->
                val chFrac = (ch.startMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                val x = chFrac * size.width
                drawLine(
                    color = Color.Black,
                    start = Offset(x, top - 1.dp.toPx()),
                    end = Offset(x, top + trackHeight + 1.dp.toPx()),
                    strokeWidth = 2.dp.toPx()
                )
            }

            // Scrubber thumb
            val thumbRadius = if (dragging) 8.dp.toPx() else 6.dp.toPx()
            drawCircle(
                color = primaryColor,
                radius = thumbRadius,
                center = Offset(size.width * playFrac, cy)
            )
        }
    }
}
