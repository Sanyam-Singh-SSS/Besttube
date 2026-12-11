package com.example.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.CloudSyncRepository
import com.example.data.firebase.PulseDataRepository
import com.example.data.model.ChannelDetails
import com.example.data.model.HomeCategory
import com.example.data.model.PlaylistDoc
import com.example.data.model.PlaylistVideoDoc
import com.example.data.model.SearchHistoryDoc
import com.example.data.model.SearchResults
import com.example.data.model.SearchTypeFilter
import com.example.data.model.SubscriptionDoc
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VideoItem
import com.example.data.model.WatchHistoryDoc
import com.example.data.youtube.EnrichmentClient
import com.example.data.youtube.InnerTubeClient
import com.example.data.youtube.RecommendationRepository
import com.example.data.youtube.YouTubeSessionStore
import com.example.player.PlayerController
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val selectedCategory: HomeCategory = HomeCategory.FOR_YOU,
    val videos: List<VideoItem> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null
)

data class ShortsUiState(
    val shorts: List<VideoItem> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)

data class SubscriptionsUiState(
    val selectedChannelId: String? = null,
    val feedVideos: List<VideoItem> = emptyList(),
    val isLoadingFeed: Boolean = false,
    val error: String? = null
)

data class SearchUiState(
    val query: String = "",
    val submittedQuery: String = "",
    val filter: SearchTypeFilter = SearchTypeFilter.ALL,
    val suggestions: List<String> = emptyList(),
    val results: SearchResults = SearchResults(),
    val isSearching: Boolean = false,
    val error: String? = null
)

class PulseTubeViewModel(
    appContext: Context,
    private val cloudRepo: PulseDataRepository,
    val currentUserId: String,
    userDisplayName: String?,
    userPhotoUrl: String?
) : ViewModel() {

    private val sessionStore = YouTubeSessionStore(appContext)
    private val innerTubeClient = InnerTubeClient(sessionStore = sessionStore)
    private val enrichmentClient = EnrichmentClient()
    val recommendationRepo = RecommendationRepository(innerTubeClient, enrichmentClient, sessionStore)

    val playerController = PlayerController(
        appContext = appContext,
        repository = recommendationRepo,
        onRecordProgress = { video, posMs, durMs ->
            viewModelScope.launch {
                cloudRepo.recordWatchProgress(currentUserId, video, posMs, durMs)
            }
        }
    )

    val youTubeSessionConnected: StateFlow<Boolean> = sessionStore.connected

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    // Cloud-synced Firestore StateFlows with two-tier CancellationException unwrapping
    val profileState: StateFlow<UiState<UserProfile>> = cloudRepo.observeProfile(currentUserId)
        .asSafeUiState("Failed to load profile")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val subscriptionsState: StateFlow<UiState<List<SubscriptionDoc>>> = cloudRepo.observeSubscriptions(currentUserId)
        .asSafeUiState("Failed to load subscriptions")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val watchHistoryState: StateFlow<UiState<List<WatchHistoryDoc>>> = cloudRepo.observeWatchHistory(currentUserId)
        .asSafeUiState("Failed to load watch history")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val playlistsState: StateFlow<UiState<List<PlaylistDoc>>> = cloudRepo.observePlaylists(currentUserId)
        .asSafeUiState("Failed to load playlists")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val searchHistoryState: StateFlow<UiState<List<SearchHistoryDoc>>> = cloudRepo.observeSearchHistory(currentUserId)
        .asSafeUiState("Failed to load search history")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val likedVideoIds: StateFlow<Set<String>> = cloudRepo.observePlaylistItems(currentUserId, CloudSyncRepository.PLAYLIST_LIKED_VIDEOS)
        .map { items -> items.map { it.videoId }.toSet() }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptySet())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val watchLaterIds: StateFlow<Set<String>> = cloudRepo.observePlaylistItems(currentUserId, CloudSyncRepository.PLAYLIST_WATCH_LATER)
        .map { items -> items.map { it.videoId }.toSet() }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            emit(emptySet())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    private val _selectedPlaylistId = MutableStateFlow<String?>(null)
    val selectedPlaylistId: StateFlow<String?> = _selectedPlaylistId.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedPlaylistItems: StateFlow<UiState<List<PlaylistVideoDoc>>> = _selectedPlaylistId
        .flatMapLatest { plId ->
            if (plId.isNullOrBlank()) {
                flowOf<UiState<List<PlaylistVideoDoc>>>(UiState.Success(emptyList()))
            } else {
                cloudRepo.observePlaylistItems(currentUserId, plId).asSafeUiState("Failed to load playlist videos")
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Success(emptyList()))

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _shortsState = MutableStateFlow(ShortsUiState())
    val shortsState: StateFlow<ShortsUiState> = _shortsState.asStateFlow()

    private val _subsUiState = MutableStateFlow(SubscriptionsUiState())
    val subsUiState: StateFlow<SubscriptionsUiState> = _subsUiState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _activeChannelState = MutableStateFlow<UiState<ChannelDetails>?>(null)
    val activeChannelState: StateFlow<UiState<ChannelDetails>?> = _activeChannelState.asStateFlow()

    private var suggestionJob: Job? = null
    private var homeJob: Job? = null
    private var subsFeedJob: Job? = null

    init {
        viewModelScope.launch {
            cloudRepo.ensureUserInitialized(currentUserId, userDisplayName, userPhotoUrl)
                .onFailure { Log.w(TAG, "Profile init warning: ${it.message}") }
        }
        viewModelScope.launch {
            profileState.collect { st ->
                if (st is UiState.Success) {
                    playerController.updateUserProfile(st.data)
                }
            }
        }
        loadHome(HomeCategory.FOR_YOU, refreshing = false)
        loadShorts()
    }

    private fun <T> Flow<T>.asSafeUiState(fallbackMsg: String): Flow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, fallbackMsg, rootError)
                emit(UiState.Error(rootError.localizedMessage ?: fallbackMsg))
            }

    fun selectHomeCategory(category: HomeCategory) {
        if (_homeState.value.selectedCategory == category && _homeState.value.videos.isNotEmpty()) return
        loadHome(category, refreshing = false)
    }

    fun refreshHome() {
        loadHome(_homeState.value.selectedCategory, refreshing = true)
    }

    private fun loadHome(category: HomeCategory, refreshing: Boolean) {
        homeJob?.cancel()
        _homeState.update {
            it.copy(
                selectedCategory = category,
                isLoading = !refreshing && it.videos.isEmpty(),
                isRefreshing = refreshing,
                error = null
            )
        }
        homeJob = viewModelScope.launch {
            try {
                val subs = (subscriptionsState.value as? UiState.Success)?.data.orEmpty()
                val hist = (watchHistoryState.value as? UiState.Success)?.data.orEmpty()
                val videos = recommendationRepo.loadHomeFeed(category, subs, hist)
                _homeState.update {
                    it.copy(
                        videos = videos,
                        isLoading = false,
                        isRefreshing = false,
                        error = if (videos.isEmpty() && category != HomeCategory.SUBSCRIPTIONS) {
                            "No videos returned. Pull down to refresh."
                        } else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _homeState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = e.localizedMessage ?: "Failed to load Home feed"
                    )
                }
            }
        }
    }

    fun loadShorts(forceReload: Boolean = false) {
        if (!forceReload && _shortsState.value.shorts.isNotEmpty()) return
        _shortsState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            try {
                val items = recommendationRepo.loadShorts()
                _shortsState.update {
                    it.copy(
                        shorts = items,
                        isLoading = false,
                        error = if (items.isEmpty()) "Couldn't load Shorts right now." else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _shortsState.update {
                    it.copy(isLoading = false, error = e.localizedMessage ?: "Failed to load Shorts")
                }
            }
        }
    }

    fun refreshSubscriptionsFeed(subscriptions: List<SubscriptionDoc>, filterChannelId: String? = _subsUiState.value.selectedChannelId) {
        subsFeedJob?.cancel()
        _subsUiState.update { it.copy(selectedChannelId = filterChannelId, isLoadingFeed = true, error = null) }
        if (subscriptions.isEmpty()) {
            _subsUiState.update { it.copy(feedVideos = emptyList(), isLoadingFeed = false) }
            return
        }
        subsFeedJob = viewModelScope.launch {
            try {
                val targetSubs = if (filterChannelId != null) {
                    subscriptions.filter { it.channelId == filterChannelId }
                } else {
                    subscriptions
                }
                val videos = recommendationRepo.loadSubscriptionFeed(targetSubs)
                _subsUiState.update { it.copy(feedVideos = videos, isLoadingFeed = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _subsUiState.update {
                    it.copy(isLoadingFeed = false, error = e.localizedMessage ?: "Failed to load subscription uploads")
                }
            }
        }
    }

    fun openChannel(channelId: String) {
        if (channelId.isBlank()) {
            emitToast("Channel ID unavailable for this item")
            return
        }
        _activeChannelState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val details = recommendationRepo.loadChannel(channelId)
                _activeChannelState.value = if (details != null) {
                    UiState.Success(details)
                } else {
                    UiState.Error("Couldn't load channel details")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _activeChannelState.value = UiState.Error(e.localizedMessage ?: "Failed to load channel")
            }
        }
    }

    fun closeChannel() {
        _activeChannelState.value = null
    }

    fun onSearchQueryChanged(query: String) {
        _searchState.update { it.copy(query = query) }
        suggestionJob?.cancel()
        if (query.isBlank()) {
            _searchState.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestionJob = viewModelScope.launch {
            delay(220L)
            val list = recommendationRepo.suggestions(query)
            _searchState.update { it.copy(suggestions = list) }
        }
    }

    fun submitSearch(query: String = _searchState.value.query, filter: SearchTypeFilter = _searchState.value.filter) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        suggestionJob?.cancel()
        _searchState.update {
            it.copy(
                query = clean,
                submittedQuery = clean,
                filter = filter,
                suggestions = emptyList(),
                isSearching = true,
                error = null
            )
        }
        viewModelScope.launch {
            cloudRepo.saveSearchQuery(currentUserId, clean)
            try {
                val results = recommendationRepo.search(clean, filter)
                _searchState.update { it.copy(results = results, isSearching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _searchState.update {
                    it.copy(isSearching = false, error = e.localizedMessage ?: "Search failed")
                }
            }
        }
    }

    fun selectSearchFilter(filter: SearchTypeFilter) {
        val q = _searchState.value.submittedQuery.ifBlank { _searchState.value.query }
        _searchState.update { it.copy(filter = filter) }
        if (q.isNotBlank()) submitSearch(q, filter)
    }

    fun clearSearchInput() {
        _searchState.update {
            it.copy(query = "", submittedQuery = "", suggestions = emptyList(), results = SearchResults(), error = null)
        }
    }

    fun deleteSearchHistoryItem(queryId: String) {
        viewModelScope.launch { cloudRepo.deleteSearchQuery(currentUserId, queryId) }
    }

    fun clearAllSearchHistory() {
        viewModelScope.launch {
            cloudRepo.clearSearchHistory(currentUserId)
            emitToast("Search history cleared")
        }
    }

    fun toggleSubscription(
        channelId: String,
        channelTitle: String,
        channelHandle: String? = null,
        avatarUrl: String? = null,
        subscriberText: String? = null
    ) {
        if (channelId.isBlank()) {
            emitToast("Channel info unavailable")
            return
        }
        val subs = (subscriptionsState.value as? UiState.Success)?.data.orEmpty()
        val isSub = subs.any { it.channelId == channelId }
        viewModelScope.launch {
            val res = if (isSub) {
                cloudRepo.unsubscribeFromChannel(currentUserId, channelId)
            } else {
                cloudRepo.subscribeToChannel(currentUserId, channelId, channelTitle, channelHandle, avatarUrl, subscriberText)
            }
            res.onSuccess {
                emitToast(if (isSub) "Unsubscribed from $channelTitle" else "Subscribed to $channelTitle")
            }.onFailure {
                emitToast("Sync error: ${it.localizedMessage ?: "couldn't update subscription"}")
            }
        }
    }

    fun toggleLikeVideo(video: VideoItem) {
        val liked = video.videoId in likedVideoIds.value
        viewModelScope.launch {
            val res = if (liked) {
                cloudRepo.removeVideoFromPlaylist(currentUserId, CloudSyncRepository.PLAYLIST_LIKED_VIDEOS, video.videoId)
            } else {
                cloudRepo.addVideoToPlaylist(currentUserId, CloudSyncRepository.PLAYLIST_LIKED_VIDEOS, video)
            }
            res.onSuccess {
                emitToast(if (liked) "Removed from Liked Videos" else "Added to Liked Videos")
            }
        }
    }

    fun toggleWatchLater(video: VideoItem) {
        val saved = video.videoId in watchLaterIds.value
        viewModelScope.launch {
            val res = if (saved) {
                cloudRepo.removeVideoFromPlaylist(currentUserId, CloudSyncRepository.PLAYLIST_WATCH_LATER, video.videoId)
            } else {
                cloudRepo.addVideoToPlaylist(currentUserId, CloudSyncRepository.PLAYLIST_WATCH_LATER, video)
            }
            res.onSuccess {
                emitToast(if (saved) "Removed from Watch Later" else "Saved to Watch Later")
            }
        }
    }

    fun addVideoToPlaylist(playlistId: String, playlistTitle: String, video: VideoItem) {
        viewModelScope.launch {
            cloudRepo.addVideoToPlaylist(currentUserId, playlistId, video)
                .onSuccess { emitToast("Saved to $playlistTitle") }
                .onFailure { emitToast("Failed to save to playlist") }
        }
    }

    fun removeVideoFromPlaylist(playlistId: String, videoId: String) {
        viewModelScope.launch {
            cloudRepo.removeVideoFromPlaylist(currentUserId, playlistId, videoId)
                .onSuccess { emitToast("Removed from playlist") }
        }
    }

    fun createPlaylist(title: String, description: String? = null) {
        viewModelScope.launch {
            cloudRepo.createPlaylist(currentUserId, title, description)
                .onSuccess { emitToast("Playlist \"$title\" created") }
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't create playlist") }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            cloudRepo.deletePlaylist(currentUserId, playlistId)
                .onSuccess {
                    if (_selectedPlaylistId.value == playlistId) _selectedPlaylistId.value = null
                    emitToast("Playlist deleted")
                }
        }
    }

    fun openPlaylist(playlistId: String?) {
        _selectedPlaylistId.value = playlistId
    }

    fun removeHistoryItem(videoId: String) {
        viewModelScope.launch { cloudRepo.removeWatchHistoryItem(currentUserId, videoId) }
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            cloudRepo.clearWatchHistory(currentUserId)
            emitToast("Watch history cleared")
        }
    }

    fun updatePreference(updates: Map<String, Any?>) {
        viewModelScope.launch {
            cloudRepo.updateProfilePreferences(currentUserId, updates)
                .onFailure { emitToast("Couldn't sync preference") }
        }
    }

    fun saveYouTubeSessionCookies(cookies: String): Boolean {
        val ok = sessionStore.saveCookies(cookies)
        if (ok) {
            emitToast("YouTube account connected! Refreshing recommendations...")
            loadHome(HomeCategory.FOR_YOU, refreshing = true)
        } else {
            emitToast("YouTube sign-in cookie not detected yet. Try signing in again.")
        }
        return ok
    }

    fun disconnectYouTubeSession() {
        sessionStore.clearSession()
        emitToast("Disconnected YouTube web session")
        loadHome(HomeCategory.FOR_YOU, refreshing = true)
    }

    fun emitToast(message: String) {
        _toastMessages.tryEmit(message)
    }

    override fun onCleared() {
        playerController.release()
        super.onCleared()
    }

    private companion object {
        const val TAG = "PulseTubeVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
