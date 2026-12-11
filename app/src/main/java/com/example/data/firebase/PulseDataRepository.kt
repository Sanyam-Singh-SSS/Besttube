package com.example.data.firebase

import com.example.data.model.PlaylistDoc
import com.example.data.model.PlaylistVideoDoc
import com.example.data.model.SearchHistoryDoc
import com.example.data.model.SubscriptionDoc
import com.example.data.model.UserProfile
import com.example.data.model.VideoItem
import com.example.data.model.WatchHistoryDoc
import kotlinx.coroutines.flow.Flow

interface PulseDataRepository {
    suspend fun ensureUserInitialized(
        userId: String,
        displayName: String?,
        photoUrl: String?
    ): Result<Unit>

    fun observeProfile(userId: String): Flow<UserProfile>

    suspend fun updateProfilePreferences(
        userId: String,
        updates: Map<String, Any?>
    ): Result<Unit>

    fun observeSubscriptions(userId: String): Flow<List<SubscriptionDoc>>

    suspend fun subscribeToChannel(
        userId: String,
        channelId: String,
        channelTitle: String,
        channelHandle: String? = null,
        avatarUrl: String? = null,
        subscriberText: String? = null
    ): Result<Unit>

    suspend fun unsubscribeFromChannel(userId: String, channelId: String): Result<Unit>

    fun observeWatchHistory(userId: String): Flow<List<WatchHistoryDoc>>

    suspend fun recordWatchProgress(
        userId: String,
        video: VideoItem,
        positionMs: Long,
        durationMs: Long
    ): Result<Unit>

    suspend fun removeWatchHistoryItem(userId: String, videoId: String): Result<Unit>

    suspend fun clearWatchHistory(userId: String): Result<Unit>

    fun observePlaylists(userId: String): Flow<List<PlaylistDoc>>

    fun observePlaylistItems(userId: String, playlistId: String): Flow<List<PlaylistVideoDoc>>

    suspend fun createPlaylist(
        userId: String,
        title: String,
        description: String? = null
    ): Result<String>

    suspend fun deletePlaylist(userId: String, playlistId: String): Result<Unit>

    suspend fun addVideoToPlaylist(
        userId: String,
        playlistId: String,
        video: VideoItem
    ): Result<Unit>

    suspend fun removeVideoFromPlaylist(
        userId: String,
        playlistId: String,
        videoId: String
    ): Result<Unit>

    fun observeSearchHistory(userId: String): Flow<List<SearchHistoryDoc>>

    suspend fun saveSearchQuery(userId: String, query: String): Result<Unit>

    suspend fun deleteSearchQuery(userId: String, queryId: String): Result<Unit>

    suspend fun clearSearchHistory(userId: String): Result<Unit>
}
