package com.example.player

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import com.example.data.model.CaptionTrack
import com.example.data.model.CommentItem
import com.example.data.model.DislikeStats
import com.example.data.model.SponsorAction
import com.example.data.model.SponsorSegment
import com.example.data.model.StreamBundle
import com.example.data.model.UserProfile
import com.example.data.model.VideoItem
import com.example.data.youtube.RecommendationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class PlayerSheetMode {
    HIDDEN,
    MINI,
    EXPANDED,
    FULLSCREEN
}

data class SkippedSegmentBanner(
    val segment: SponsorSegment,
    val previousPositionMs: Long
)

data class PlayerUiState(
    val sheetMode: PlayerSheetMode = PlayerSheetMode.HIDDEN,
    val currentVideo: VideoItem? = null,
    val streamBundle: StreamBundle? = null,
    val isLoadingStream: Boolean = false,
    val streamError: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val selectedQualityLabel: String = "AUTO",
    val availableQualities: List<String> = listOf("AUTO"),
    val playbackSpeed: Float = 1.0f,
    val audioOnlyMode: Boolean = false,
    val captionsEnabled: Boolean = false,
    val selectedCaption: CaptionTrack? = null,
    val sponsorSegments: List<SponsorSegment> = emptyList(),
    val activePromptSegment: SponsorSegment? = null,
    val skippedBanner: SkippedSegmentBanner? = null,
    val dislikeStats: DislikeStats? = null,
    val comments: List<CommentItem> = emptyList(),
    val isLoadingComments: Boolean = false,
    val upNextQueue: List<VideoItem> = emptyList()
)

class PlayerController(
    private val appContext: Context,
    private val repository: RecommendationRepository,
    private val onRecordProgress: (VideoItem, Long, Long) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val exoPlayer: ExoPlayer = PulsePlayerHolder.getOrCreatePlayer(appContext)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var userProfile: UserProfile = UserProfile()
    private val skippedSegmentIds = mutableSetOf<String>()
    private var loadJob: Job? = null
    private var tickerJob: Job? = null
    private var lastCheckpointMs: Long = 0L

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) {
                checkpointProgress(force = true)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val dur = exoPlayer.duration.takeIf { it > 0L } ?: _state.value.durationMs
            _state.update { it.copy(isBuffering = buffering, durationMs = dur) }
            if (playbackState == Player.STATE_ENDED) {
                checkpointProgress(force = true)
                if (userProfile.autoPlayNext) {
                    playNextInQueue()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "ExoPlayer error: ${error.errorCodeName} - ${error.message}")
            val bundle = _state.value.streamBundle
            // Automatic fallback to progressive stream if adaptive merge failed
            if (bundle != null && !_state.value.audioOnlyMode && bundle.progressiveStreams.isNotEmpty()) {
                val fallback = bundle.progressiveStreams.first()
                if (fallback.qualityLabel != _state.value.selectedQualityLabel) {
                    _state.update { it.copy(selectedQualityLabel = fallback.qualityLabel) }
                    attachMediaSource(bundle, fallback.qualityLabel, false, _state.value.selectedCaption, exoPlayer.currentPosition)
                    return
                }
            }
            _state.update {
                it.copy(
                    isBuffering = false,
                    streamError = "Stream playback error (${error.errorCodeName}). Tap Retry to reload."
                )
            }
        }
    }

    init {
        exoPlayer.addListener(playerListener)
        startPositionTicker()
    }

    fun updateUserProfile(profile: UserProfile) {
        userProfile = profile
        if (_state.value.currentVideo == null) {
            _state.update {
                it.copy(
                    selectedQualityLabel = profile.defaultQuality,
                    playbackSpeed = profile.defaultSpeed.toFloat(),
                    captionsEnabled = profile.captionsEnabled
                )
            }
        }
    }

    fun playVideo(video: VideoItem, startPositionMs: Long = 0L, startAudioOnly: Boolean = false) {
        checkpointProgress(force = true)
        loadJob?.cancel()
        skippedSegmentIds.clear()
        lastCheckpointMs = 0L

        val initialQuality = userProfile.defaultQuality
        val initialSpeed = userProfile.defaultSpeed.toFloat().coerceIn(0.25f, 3.0f)

        _state.update {
            it.copy(
                sheetMode = PlayerSheetMode.EXPANDED,
                currentVideo = video,
                streamBundle = null,
                isLoadingStream = true,
                streamError = null,
                isBuffering = true,
                positionMs = startPositionMs,
                durationMs = video.durationMs,
                selectedQualityLabel = initialQuality,
                playbackSpeed = initialSpeed,
                audioOnlyMode = startAudioOnly,
                captionsEnabled = userProfile.captionsEnabled,
                selectedCaption = null,
                sponsorSegments = emptyList(),
                activePromptSegment = null,
                skippedBanner = null,
                dislikeStats = null,
                comments = emptyList(),
                isLoadingComments = true
            )
        }

        PulsePlayerHolder.ensurePlaybackServiceStarted(appContext)

        loadJob = scope.launch {
            val streamDeferred = async { repository.loadStreamBundle(video.videoId) }
            val sponsorDeferred = async {
                if (userProfile.sponsorBlockEnabled) repository.loadSponsorSegments(video.videoId) else emptyList()
            }
            val dislikeDeferred = async {
                if (userProfile.returnDislikeEnabled) repository.loadDislikeStats(video.videoId) else null
            }
            val commentsDeferred = async { repository.loadComments(video.videoId) }

            val bundle = streamDeferred.await()
            if (bundle == null) {
                _state.update {
                    it.copy(
                        isLoadingStream = false,
                        isBuffering = false,
                        streamError = "Unable to resolve YouTube stream right now. Check connection and retry."
                    )
                }
                return@launch
            }

            val mergedVideo = video.copy(
                title = bundle.title.ifBlank { video.title },
                channelId = bundle.channelId.ifBlank { video.channelId },
                channelName = bundle.channelName.ifBlank { video.channelName },
                channelAvatarUrl = bundle.channelAvatarUrl.ifBlank { video.channelAvatarUrl },
                durationMs = bundle.durationMs.takeIf { it > 0L } ?: video.durationMs,
                viewsText = bundle.viewsText.ifBlank { video.viewsText }
            )

            val qualities = buildQualityOptions(bundle)
            val chosenQuality = resolveInitialQuality(userProfile.defaultQuality, qualities)
            val defaultCaption = if (userProfile.captionsEnabled) {
                bundle.captions.firstOrNull { it.languageCode.startsWith("en") && !it.autoGenerated }
                    ?: bundle.captions.firstOrNull { it.languageCode.startsWith("en") }
                    ?: bundle.captions.firstOrNull()
            } else null

            _state.update {
                it.copy(
                    currentVideo = mergedVideo,
                    streamBundle = bundle,
                    isLoadingStream = false,
                    streamError = null,
                    durationMs = bundle.durationMs.takeIf { d -> d > 0L } ?: it.durationMs,
                    availableQualities = qualities,
                    selectedQualityLabel = chosenQuality,
                    selectedCaption = defaultCaption,
                    upNextQueue = bundle.relatedVideos
                )
            }

            attachMediaSource(
                bundle = bundle,
                qualityLabel = chosenQuality,
                audioOnly = startAudioOnly,
                caption = defaultCaption,
                seekToMs = startPositionMs
            )
            exoPlayer.playbackParameters = PlaybackParameters(initialSpeed)
            onRecordProgress(mergedVideo, startPositionMs, bundle.durationMs)

            // Hydrate SponsorBlock, Return YouTube Dislike, and Comments concurrently
            val segments = sponsorDeferred.await()
            val dislikes = dislikeDeferred.await()
            _state.update {
                it.copy(
                    sponsorSegments = segments,
                    dislikeStats = dislikes
                )
            }

            val comments = commentsDeferred.await()
            _state.update {
                it.copy(
                    comments = comments,
                    isLoadingComments = false
                )
            }
        }
    }

    fun retryCurrentVideo() {
        val current = _state.value.currentVideo ?: return
        playVideo(current, _state.value.positionMs, _state.value.audioOnlyMode)
    }

    fun playNextInQueue() {
        val next = _state.value.upNextQueue.firstOrNull() ?: return
        playVideo(next, 0L, _state.value.audioOnlyMode)
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, maxOf(1L, _state.value.durationMs))
        exoPlayer.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        seekTo(exoPlayer.currentPosition + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val safe = speed.coerceIn(0.25f, 3.0f)
        exoPlayer.playbackParameters = PlaybackParameters(safe)
        _state.update { it.copy(playbackSpeed = safe) }
    }

    fun selectQuality(qualityLabel: String) {
        val bundle = _state.value.streamBundle ?: return
        val pos = exoPlayer.currentPosition
        _state.update { it.copy(selectedQualityLabel = qualityLabel, audioOnlyMode = false) }
        attachMediaSource(bundle, qualityLabel, false, _state.value.selectedCaption, pos)
    }

    fun toggleAudioOnly() {
        val bundle = _state.value.streamBundle ?: return
        val nextMode = !_state.value.audioOnlyMode
        val pos = exoPlayer.currentPosition
        _state.update { it.copy(audioOnlyMode = nextMode) }
        attachMediaSource(bundle, _state.value.selectedQualityLabel, nextMode, _state.value.selectedCaption, pos)
    }

    fun selectCaption(caption: CaptionTrack?) {
        val bundle = _state.value.streamBundle ?: return
        val pos = exoPlayer.currentPosition
        _state.update { it.copy(selectedCaption = caption, captionsEnabled = caption != null) }
        attachMediaSource(bundle, _state.value.selectedQualityLabel, _state.value.audioOnlyMode, caption, pos)
    }

    fun skipPromptedSegment() {
        val seg = _state.value.activePromptSegment ?: return
        val prev = exoPlayer.currentPosition
        skippedSegmentIds.add(seg.uuid)
        exoPlayer.seekTo(seg.endMs)
        _state.update {
            it.copy(
                activePromptSegment = null,
                skippedBanner = SkippedSegmentBanner(seg, prev)
            )
        }
    }

    fun dismissPromptSegment() {
        val seg = _state.value.activePromptSegment ?: return
        skippedSegmentIds.add(seg.uuid)
        _state.update { it.copy(activePromptSegment = null) }
    }

    fun undoLastSponsorSkip() {
        val banner = _state.value.skippedBanner ?: return
        exoPlayer.seekTo(banner.previousPositionMs)
        _state.update { it.copy(skippedBanner = null) }
    }

    fun dismissSkippedBanner() {
        _state.update { it.copy(skippedBanner = null) }
    }

    fun setSheetMode(mode: PlayerSheetMode) {
        _state.update { it.copy(sheetMode = mode) }
    }

    fun minimize() {
        if (_state.value.currentVideo != null) {
            _state.update { it.copy(sheetMode = PlayerSheetMode.MINI) }
        }
    }

    fun expand() {
        if (_state.value.currentVideo != null) {
            _state.update { it.copy(sheetMode = PlayerSheetMode.EXPANDED) }
        }
    }

    fun toggleFullscreen() {
        _state.update {
            it.copy(
                sheetMode = if (it.sheetMode == PlayerSheetMode.FULLSCREEN) {
                    PlayerSheetMode.EXPANDED
                } else {
                    PlayerSheetMode.FULLSCREEN
                }
            )
        }
    }

    fun closePlayer() {
        checkpointProgress(force = true)
        loadJob?.cancel()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _state.value = PlayerUiState()
    }

    fun onAppMovedToBackground() {
        if (!userProfile.backgroundPlayback && exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    fun shouldEnterAutoPip(): Boolean {
        val st = _state.value
        return userProfile.autoPip &&
            st.currentVideo != null &&
            st.isPlaying &&
            !st.audioOnlyMode &&
            (st.sheetMode == PlayerSheetMode.EXPANDED || st.sheetMode == PlayerSheetMode.FULLSCREEN)
    }

    fun pauseForShorts() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        }
    }

    @OptIn(UnstableApi::class)
    private fun attachMediaSource(
        bundle: StreamBundle,
        qualityLabel: String,
        audioOnly: Boolean,
        caption: CaptionTrack?,
        seekToMs: Long
    ) {
        val dsFactory = PulsePlayerHolder.createOkHttpDataSourceFactory()
        val metadata = MediaMetadata.Builder()
            .setTitle(bundle.title)
            .setArtist(bundle.channelName)
            .setArtworkUri(Uri.parse(bundle.thumbnailUrl))
            .build()

        val subtitleSource = caption?.let { track ->
            val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.baseUrl))
                .setMimeType(MimeTypes.TEXT_VTT)
                .setLanguage(track.languageCode)
                .setLabel(track.name)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            SingleSampleMediaSource.Factory(dsFactory).createMediaSource(subConfig, C.TIME_UNSET)
        }

        if (audioOnly) {
            val audioUrl = bundle.adaptiveAudioStreams.firstOrNull()?.url
                ?: bundle.progressiveStreams.firstOrNull()?.url
                ?: bundle.hlsManifestUrl
            if (audioUrl != null) {
                val mediaItem = MediaItem.Builder()
                    .setUri(audioUrl)
                    .setMediaMetadata(metadata)
                    .build()
                exoPlayer.setMediaItem(mediaItem, seekToMs)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
                return
            }
        }

        val targetHeight = qualityLabel.removeSuffix("p").toIntOrNull()
        val matchingAdaptiveVideo = if (targetHeight != null) {
            bundle.adaptiveVideoStreams.firstOrNull { it.height == targetHeight }
                ?: bundle.adaptiveVideoStreams.minByOrNull { kotlin.math.abs(it.height - targetHeight) }
        } else {
            bundle.adaptiveVideoStreams.firstOrNull { it.height <= 1080 }
                ?: bundle.adaptiveVideoStreams.firstOrNull()
        }
        val bestAudio = bundle.adaptiveAudioStreams.firstOrNull()

        val progressiveFallback = if (targetHeight != null) {
            bundle.progressiveStreams.firstOrNull { it.height == targetHeight }
                ?: bundle.progressiveStreams.firstOrNull()
        } else {
            bundle.progressiveStreams.firstOrNull()
        }

        val primarySource = when {
            matchingAdaptiveVideo != null && bestAudio != null -> {
                val vidItem = MediaItem.Builder()
                    .setUri(matchingAdaptiveVideo.url)
                    .setMediaMetadata(metadata)
                    .build()
                val audItem = MediaItem.Builder()
                    .setUri(bestAudio.url)
                    .build()
                val vSrc = ProgressiveMediaSource.Factory(dsFactory).createMediaSource(vidItem)
                val aSrc = ProgressiveMediaSource.Factory(dsFactory).createMediaSource(audItem)
                if (subtitleSource != null) {
                    MergingMediaSource(true, vSrc, aSrc, subtitleSource)
                } else {
                    MergingMediaSource(true, vSrc, aSrc)
                }
            }
            progressiveFallback != null -> {
                val item = MediaItem.Builder()
                    .setUri(progressiveFallback.url)
                    .setMediaMetadata(metadata)
                    .build()
                val src = ProgressiveMediaSource.Factory(dsFactory).createMediaSource(item)
                if (subtitleSource != null) MergingMediaSource(true, src, subtitleSource) else src
            }
            bundle.hlsManifestUrl != null -> {
                val item = MediaItem.Builder()
                    .setUri(bundle.hlsManifestUrl)
                    .setMediaMetadata(metadata)
                    .build()
                exoPlayer.setMediaItem(item, seekToMs)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
                return
            }
            else -> {
                _state.update {
                    it.copy(
                        isBuffering = false,
                        streamError = "No playable video stream returned by YouTube for this clip."
                    )
                }
                return
            }
        }

        exoPlayer.setMediaSource(primarySource, seekToMs)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private fun buildQualityOptions(bundle: StreamBundle): List<String> {
        val heights = (bundle.adaptiveVideoStreams.map { it.height } + bundle.progressiveStreams.map { it.height })
            .filter { it in 144..2160 }
            .distinct()
            .sortedDescending()
            .map { "${it}p" }
        return listOf("AUTO") + heights
    }

    private fun resolveInitialQuality(pref: String, available: List<String>): String {
        if (pref == "AUTO" || pref !in available) return "AUTO"
        return pref
    }

    private fun startPositionTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var tickCounter = 0
            while (isActive) {
                delay(250L)
                val st = _state.value
                if (st.currentVideo != null) {
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                    val dur = exoPlayer.duration.takeIf { it > 0L } ?: st.durationMs
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            bufferedPositionMs = buf,
                            durationMs = dur
                        )
                    }
                    evaluateSponsorBlock(pos)

                    tickCounter++
                    if (tickCounter % 40 == 0) { // Every ~10 seconds
                        checkpointProgress(force = false)
                    }
                }
            }
        }
    }

    private fun evaluateSponsorBlock(positionMs: Long) {
        if (!userProfile.sponsorBlockEnabled) return
        val segments = _state.value.sponsorSegments
        if (segments.isEmpty()) return

        val active = segments.firstOrNull { positionMs in it.startMs until it.endMs }
        if (active == null) {
            if (_state.value.activePromptSegment != null) {
                _state.update { it.copy(activePromptSegment = null) }
            }
            return
        }

        if (active.uuid in skippedSegmentIds) return

        when (userProfile.actionForCategory(active.category)) {
            SponsorAction.AUTO_SKIP -> {
                skippedSegmentIds.add(active.uuid)
                exoPlayer.seekTo(active.endMs)
                _state.update {
                    it.copy(
                        activePromptSegment = null,
                        skippedBanner = SkippedSegmentBanner(active, positionMs)
                    )
                }
                scope.launch {
                    delay(4500L)
                    _state.update { curr ->
                        if (curr.skippedBanner?.segment?.uuid == active.uuid) {
                            curr.copy(skippedBanner = null)
                        } else curr
                    }
                }
            }
            SponsorAction.PROMPT -> {
                if (_state.value.activePromptSegment?.uuid != active.uuid) {
                    _state.update { it.copy(activePromptSegment = active) }
                }
            }
            SponsorAction.HIGHLIGHT, SponsorAction.OFF -> Unit
        }
    }

    private fun checkpointProgress(force: Boolean) {
        val video = _state.value.currentVideo ?: return
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration.takeIf { it > 0L } ?: _state.value.durationMs
        if (!force && kotlin.math.abs(pos - lastCheckpointMs) < 5_000L) return
        lastCheckpointMs = pos
        onRecordProgress(video, pos, dur)
    }

    fun release() {
        checkpointProgress(force = true)
        tickerJob?.cancel()
        loadJob?.cancel()
        exoPlayer.removeListener(playerListener)
        scope.cancel()
    }

    private companion object {
        const val TAG = "PlayerController"
    }
}
