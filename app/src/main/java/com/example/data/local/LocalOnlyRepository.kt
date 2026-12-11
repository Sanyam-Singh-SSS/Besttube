package com.example.data.local

import android.content.Context
import com.example.data.firebase.CloudSyncRepository
import com.example.data.firebase.PulseDataRepository
import com.example.data.model.PlaylistDoc
import com.example.data.model.PlaylistVideoDoc
import com.example.data.model.SearchHistoryDoc
import com.example.data.model.SubscriptionDoc
import com.example.data.model.UserProfile
import com.example.data.model.VideoItem
import com.example.data.model.WatchHistoryDoc
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Pure on-device repository used when the user chooses Device-Only mode (e.g. on microG
 * devices without Google Play Services). Performs zero Firebase or Firestore network calls.
 */
class LocalOnlyRepository(context: Context) : PulseDataRepository {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val profileFlow = MutableStateFlow(loadProfile())
    private val subscriptionsFlow = MutableStateFlow(loadSubscriptions())
    private val historyFlow = MutableStateFlow(loadWatchHistory())
    private val playlistsFlow = MutableStateFlow(loadPlaylists())
    private val playlistItemsFlow = MutableStateFlow(loadAllPlaylistItems())
    private val searchHistoryFlow = MutableStateFlow(loadSearchHistory())

    companion object {
        private const val PREFS_NAME = "pulsetube_local_store"
        private const val KEY_PROFILE = "profile_json"
        private const val KEY_SUBS = "subs_json"
        private const val KEY_HISTORY = "history_json"
        private const val KEY_PLAYLISTS = "playlists_json"
        private const val KEY_PLAYLIST_ITEMS = "playlist_items_json"
        private const val KEY_SEARCH = "search_json"
    }

    override suspend fun ensureUserInitialized(
        userId: String,
        displayName: String?,
        photoUrl: String?
    ): Result<Unit> = runCatching {
        synchronized(lock) {
            val current = profileFlow.value
            if (current.userId.isBlank()) {
                val initProfile = current.copy(
                    id = userId,
                    userId = userId,
                    displayName = displayName?.takeIf { it.isNotBlank() } ?: "PulseTube Local",
                    photoUrl = photoUrl,
                    createdAt = Timestamp.now(),
                    updatedAt = Timestamp.now()
                )
                profileFlow.value = initProfile
                persistProfile(initProfile)
            }
            val currentPlaylists = playlistsFlow.value.toMutableList()
            var changed = false
            if (currentPlaylists.none { it.id == CloudSyncRepository.PLAYLIST_WATCH_LATER }) {
                currentPlaylists.add(
                    PlaylistDoc(
                        id = CloudSyncRepository.PLAYLIST_WATCH_LATER,
                        title = "Watch Later",
                        description = "Videos saved to watch later",
                        systemList = true,
                        itemCount = 0L,
                        createdAt = Timestamp.now(),
                        updatedAt = Timestamp.now()
                    )
                )
                changed = true
            }
            if (currentPlaylists.none { it.id == CloudSyncRepository.PLAYLIST_LIKED_VIDEOS }) {
                currentPlaylists.add(
                    PlaylistDoc(
                        id = CloudSyncRepository.PLAYLIST_LIKED_VIDEOS,
                        title = "Liked Videos",
                        description = "Videos you liked on PulseTube",
                        systemList = true,
                        itemCount = 0L,
                        createdAt = Timestamp.now(),
                        updatedAt = Timestamp.now()
                    )
                )
                changed = true
            }
            if (changed) {
                playlistsFlow.value = currentPlaylists
                persistPlaylists(currentPlaylists)
            }
        }
    }

    override fun observeProfile(userId: String): Flow<UserProfile> = profileFlow

    override suspend fun updateProfilePreferences(
        userId: String,
        updates: Map<String, Any?>
    ): Result<Unit> = runCatching {
        synchronized(lock) {
            var p = profileFlow.value
            (updates["displayName"] as? String)?.let { p = p.copy(displayName = it) }
            (updates["themeMode"] as? String)?.let { p = p.copy(themeMode = it) }
            (updates["dynamicColor"] as? Boolean)?.let { p = p.copy(dynamicColor = it) }
            (updates["amoledBlack"] as? Boolean)?.let { p = p.copy(amoledBlack = it) }
            (updates["defaultQuality"] as? String)?.let { p = p.copy(defaultQuality = it) }
            (updates["defaultSpeed"] as? Number)?.let { p = p.copy(defaultSpeed = it.toDouble()) }
            (updates["backgroundPlayback"] as? Boolean)?.let { p = p.copy(backgroundPlayback = it) }
            (updates["autoPip"] as? Boolean)?.let { p = p.copy(autoPip = it) }
            (updates["captionsEnabled"] as? Boolean)?.let { p = p.copy(captionsEnabled = it) }
            (updates["sponsorBlockEnabled"] as? Boolean)?.let { p = p.copy(sponsorBlockEnabled = it) }
            (updates["sponsorAction"] as? String)?.let { p = p.copy(sponsorAction = it) }
            (updates["introAction"] as? String)?.let { p = p.copy(introAction = it) }
            (updates["outroAction"] as? String)?.let { p = p.copy(outroAction = it) }
            (updates["selfPromoAction"] as? String)?.let { p = p.copy(selfPromoAction = it) }
            (updates["interactionAction"] as? String)?.let { p = p.copy(interactionAction = it) }
            (updates["returnDislikeEnabled"] as? Boolean)?.let { p = p.copy(returnDislikeEnabled = it) }
            (updates["autoPlayNext"] as? Boolean)?.let { p = p.copy(autoPlayNext = it) }
            (updates["showShortsTab"] as? Boolean)?.let { p = p.copy(showShortsTab = it) }
            (updates["swipeGesturesEnabled"] as? Boolean)?.let { p = p.copy(swipeGesturesEnabled = it) }
            p = p.copy(updatedAt = Timestamp.now())
            profileFlow.value = p
            persistProfile(p)
        }
    }

    override fun observeSubscriptions(userId: String): Flow<List<SubscriptionDoc>> = subscriptionsFlow

    override suspend fun subscribeToChannel(
        userId: String,
        channelId: String,
        channelTitle: String,
        channelHandle: String?,
        avatarUrl: String?,
        subscriberText: String?
    ): Result<Unit> = runCatching {
        synchronized(lock) {
            val safeId = CloudSyncRepository.sanitizeDocId(channelId, "ch")
            val doc = SubscriptionDoc(
                id = safeId,
                channelId = safeId,
                channelTitle = channelTitle.trim().ifBlank { "Channel" }.take(150),
                channelHandle = channelHandle?.take(100),
                avatarUrl = avatarUrl?.take(500),
                subscriberText = subscriberText?.take(60),
                subscribedAt = Timestamp.now()
            )
            val updated = listOf(doc) + subscriptionsFlow.value.filterNot { it.channelId == safeId }
            subscriptionsFlow.value = updated
            persistSubscriptions(updated)
        }
    }

    override suspend fun unsubscribeFromChannel(userId: String, channelId: String): Result<Unit> = runCatching {
        synchronized(lock) {
            val safeId = CloudSyncRepository.sanitizeDocId(channelId, "ch")
            val updated = subscriptionsFlow.value.filterNot { it.channelId == safeId || it.id == safeId }
            subscriptionsFlow.value = updated
            persistSubscriptions(updated)
        }
    }

    override fun observeWatchHistory(userId: String): Flow<List<WatchHistoryDoc>> = historyFlow

    override suspend fun recordWatchProgress(
        userId: String,
        video: VideoItem,
        positionMs: Long,
        durationMs: Long
    ): Result<Unit> = runCatching {
        synchronized(lock) {
            val safeId = CloudSyncRepository.sanitizeDocId(video.videoId, "vid").take(64)
            val now = Timestamp.now()
            val existing = historyFlow.value.firstOrNull { it.videoId == safeId }
            val doc = WatchHistoryDoc(
                id = safeId,
                videoId = safeId,
                title = video.title.trim().ifBlank { "Video" }.take(300),
                channelId = video.channelId.take(128),
                channelName = video.channelName.trim().ifBlank { "Creator" }.take(150),
                channelAvatarUrl = video.channelAvatarUrl.takeIf { it.isNotBlank() }?.take(500),
                thumbnailUrl = video.thumbnailUrl.take(500),
                durationText = video.durationText.take(32),
                durationMs = maxOf(0L, durationMs),
                positionMs = maxOf(0L, positionMs),
                viewsText = video.viewsText.takeIf { it.isNotBlank() }?.take(60),
                shortVideo = video.shortVideo,
                watchedAt = now,
                createdAt = existing?.createdAt ?: now
            )
            val updated = (listOf(doc) + historyFlow.value.filterNot { it.videoId == safeId }).take(100)
            historyFlow.value = updated
            persistWatchHistory(updated)
        }
    }

    override suspend fun removeWatchHistoryItem(userId: String, videoId: String): Result<Unit> = runCatching {
        synchronized(lock) {
            val safeId = CloudSyncRepository.sanitizeDocId(videoId, "vid").take(64)
            val updated = historyFlow.value.filterNot { it.videoId == safeId || it.id == safeId }
            historyFlow.value = updated
            persistWatchHistory(updated)
        }
    }

    override suspend fun clearWatchHistory(userId: String): Result<Unit> = runCatching {
        synchronized(lock) {
            historyFlow.value = emptyList()
            persistWatchHistory(emptyList())
        }
    }

    override fun observePlaylists(userId: String): Flow<List<PlaylistDoc>> = playlistsFlow

    override fun observePlaylistItems(userId: String, playlistId: String): Flow<List<PlaylistVideoDoc>> {
        val safePl = CloudSyncRepository.sanitizeDocId(playlistId, "pl")
        return playlistItemsFlow.map { it[safePl].orEmpty() }
    }

    override suspend fun createPlaylist(
        userId: String,
        title: String,
        description: String?
    ): Result<String> = runCatching {
        val safeTitle = title.trim().take(120)
        require(safeTitle.isNotEmpty()) { "Playlist title cannot be empty" }
        val plId = "pl_" + UUID.randomUUID().toString().replace("-", "").take(16)
        synchronized(lock) {
            val doc = PlaylistDoc(
                id = plId,
                title = safeTitle,
                description = description?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                systemList = false,
                itemCount = 0L,
                createdAt = Timestamp.now(),
                updatedAt = Timestamp.now()
            )
            val updated = listOf(doc) + playlistsFlow.value
            playlistsFlow.value = updated
            persistPlaylists(updated)
        }
        plId
    }

    override suspend fun deletePlaylist(userId: String, playlistId: String): Result<Unit> = runCatching {
        val safePl = CloudSyncRepository.sanitizeDocId(playlistId, "pl")
        require(
            safePl != CloudSyncRepository.PLAYLIST_WATCH_LATER &&
                safePl != CloudSyncRepository.PLAYLIST_LIKED_VIDEOS
        ) { "System playlists cannot be deleted" }
        synchronized(lock) {
            val updatedPls = playlistsFlow.value.filterNot { it.id == safePl }
            playlistsFlow.value = updatedPls
            persistPlaylists(updatedPls)

            val updatedItems = playlistItemsFlow.value.toMutableMap().apply { remove(safePl) }
            playlistItemsFlow.value = updatedItems
            persistAllPlaylistItems(updatedItems)
        }
    }

    override suspend fun addVideoToPlaylist(
        userId: String,
        playlistId: String,
        video: VideoItem
    ): Result<Unit> = runCatching {
        val safePl = CloudSyncRepository.sanitizeDocId(playlistId, "pl")
        val safeVid = CloudSyncRepository.sanitizeDocId(video.videoId, "vid").take(64)
        synchronized(lock) {
            val map = playlistItemsFlow.value.toMutableMap()
            val list = map[safePl].orEmpty()
            if (list.none { it.videoId == safeVid }) {
                val item = PlaylistVideoDoc(
                    id = safeVid,
                    videoId = safeVid,
                    title = video.title.trim().ifBlank { "Video" }.take(300),
                    channelId = video.channelId.take(128),
                    channelName = video.channelName.trim().ifBlank { "Creator" }.take(150),
                    thumbnailUrl = video.thumbnailUrl.take(500),
                    durationText = video.durationText.take(32),
                    durationMs = maxOf(0L, video.durationMs),
                    addedAt = Timestamp.now()
                )
                val newList = listOf(item) + list
                map[safePl] = newList
                playlistItemsFlow.value = map
                persistAllPlaylistItems(map)

                val updatedPls = playlistsFlow.value.map { pl ->
                    if (pl.id == safePl) {
                        pl.copy(
                            itemCount = newList.size.toLong(),
                            thumbnailUrl = item.thumbnailUrl,
                            updatedAt = Timestamp.now()
                        )
                    } else pl
                }
                playlistsFlow.value = updatedPls
                persistPlaylists(updatedPls)
            }
        }
    }

    override suspend fun removeVideoFromPlaylist(
        userId: String,
        playlistId: String,
        videoId: String
    ): Result<Unit> = runCatching {
        val safePl = CloudSyncRepository.sanitizeDocId(playlistId, "pl")
        val safeVid = CloudSyncRepository.sanitizeDocId(videoId, "vid").take(64)
        synchronized(lock) {
            val map = playlistItemsFlow.value.toMutableMap()
            val list = map[safePl].orEmpty()
            val newList = list.filterNot { it.videoId == safeVid || it.id == safeVid }
            if (newList.size != list.size) {
                map[safePl] = newList
                playlistItemsFlow.value = map
                persistAllPlaylistItems(map)

                val updatedPls = playlistsFlow.value.map { pl ->
                    if (pl.id == safePl) {
                        pl.copy(
                            itemCount = newList.size.toLong(),
                            thumbnailUrl = newList.firstOrNull()?.thumbnailUrl,
                            updatedAt = Timestamp.now()
                        )
                    } else pl
                }
                playlistsFlow.value = updatedPls
                persistPlaylists(updatedPls)
            }
        }
    }

    override fun observeSearchHistory(userId: String): Flow<List<SearchHistoryDoc>> = searchHistoryFlow

    override suspend fun saveSearchQuery(userId: String, query: String): Result<Unit> = runCatching {
        val clean = query.trim().take(200)
        if (clean.isEmpty()) return@runCatching
        val qId = CloudSyncRepository.hashQueryId(clean)
        synchronized(lock) {
            val doc = SearchHistoryDoc(id = qId, query = clean, searchedAt = Timestamp.now())
            val updated = (listOf(doc) + searchHistoryFlow.value.filterNot { it.id == qId }).take(20)
            searchHistoryFlow.value = updated
            persistSearchHistory(updated)
        }
    }

    override suspend fun deleteSearchQuery(userId: String, queryId: String): Result<Unit> = runCatching {
        synchronized(lock) {
            val updated = searchHistoryFlow.value.filterNot { it.id == queryId }
            searchHistoryFlow.value = updated
            persistSearchHistory(updated)
        }
    }

    override suspend fun clearSearchHistory(userId: String): Result<Unit> = runCatching {
        synchronized(lock) {
            searchHistoryFlow.value = emptyList()
            persistSearchHistory(emptyList())
        }
    }

    // ---- Serialization Helpers ----

    private fun loadProfile(): UserProfile {
        val raw = prefs.getString(KEY_PROFILE, null) ?: return UserProfile(
            id = "local_device",
            userId = "local_device",
            displayName = "PulseTube Local"
        )
        return runCatching {
            val o = JSONObject(raw)
            UserProfile(
                id = o.optString("userId", "local_device"),
                userId = o.optString("userId", "local_device"),
                displayName = o.optString("displayName", "PulseTube Local"),
                photoUrl = o.optString("photoUrl", "").takeIf { it.isNotBlank() },
                themeMode = o.optString("themeMode", "DARK"),
                dynamicColor = o.optBoolean("dynamicColor", true),
                amoledBlack = o.optBoolean("amoledBlack", false),
                defaultQuality = o.optString("defaultQuality", "AUTO"),
                defaultSpeed = o.optDouble("defaultSpeed", 1.0),
                backgroundPlayback = o.optBoolean("backgroundPlayback", true),
                autoPip = o.optBoolean("autoPip", true),
                captionsEnabled = o.optBoolean("captionsEnabled", false),
                sponsorBlockEnabled = o.optBoolean("sponsorBlockEnabled", true),
                sponsorAction = o.optString("sponsorAction", "AUTO_SKIP"),
                introAction = o.optString("introAction", "PROMPT"),
                outroAction = o.optString("outroAction", "HIGHLIGHT"),
                selfPromoAction = o.optString("selfPromoAction", "AUTO_SKIP"),
                interactionAction = o.optString("interactionAction", "HIGHLIGHT"),
                returnDislikeEnabled = o.optBoolean("returnDislikeEnabled", true),
                autoPlayNext = o.optBoolean("autoPlayNext", true),
                showShortsTab = o.optBoolean("showShortsTab", true),
                swipeGesturesEnabled = o.optBoolean("swipeGesturesEnabled", true)
            )
        }.getOrElse {
            UserProfile(id = "local_device", userId = "local_device", displayName = "PulseTube Local")
        }
    }

    private fun persistProfile(p: UserProfile) {
        val o = JSONObject().apply {
            put("userId", p.userId)
            put("displayName", p.displayName)
            put("photoUrl", p.photoUrl ?: "")
            put("themeMode", p.themeMode)
            put("dynamicColor", p.dynamicColor)
            put("amoledBlack", p.amoledBlack)
            put("defaultQuality", p.defaultQuality)
            put("defaultSpeed", p.defaultSpeed)
            put("backgroundPlayback", p.backgroundPlayback)
            put("autoPip", p.autoPip)
            put("captionsEnabled", p.captionsEnabled)
            put("sponsorBlockEnabled", p.sponsorBlockEnabled)
            put("sponsorAction", p.sponsorAction)
            put("introAction", p.introAction)
            put("outroAction", p.outroAction)
            put("selfPromoAction", p.selfPromoAction)
            put("interactionAction", p.interactionAction)
            put("returnDislikeEnabled", p.returnDislikeEnabled)
            put("autoPlayNext", p.autoPlayNext)
            put("showShortsTab", p.showShortsTab)
            put("swipeGesturesEnabled", p.swipeGesturesEnabled)
        }
        prefs.edit().putString(KEY_PROFILE, o.toString()).apply()
    }

    private fun loadSubscriptions(): List<SubscriptionDoc> {
        val raw = prefs.getString(KEY_SUBS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SubscriptionDoc(
                    id = o.optString("channelId"),
                    channelId = o.optString("channelId"),
                    channelTitle = o.optString("channelTitle"),
                    channelHandle = o.optString("channelHandle", "").takeIf { it.isNotBlank() },
                    avatarUrl = o.optString("avatarUrl", "").takeIf { it.isNotBlank() },
                    subscriberText = o.optString("subscriberText", "").takeIf { it.isNotBlank() }
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistSubscriptions(list: List<SubscriptionDoc>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().apply {
                put("channelId", s.channelId)
                put("channelTitle", s.channelTitle)
                put("channelHandle", s.channelHandle ?: "")
                put("avatarUrl", s.avatarUrl ?: "")
                put("subscriberText", s.subscriberText ?: "")
            })
        }
        prefs.edit().putString(KEY_SUBS, arr.toString()).apply()
    }

    private fun loadWatchHistory(): List<WatchHistoryDoc> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                WatchHistoryDoc(
                    id = o.optString("videoId"),
                    videoId = o.optString("videoId"),
                    title = o.optString("title"),
                    channelId = o.optString("channelId"),
                    channelName = o.optString("channelName"),
                    channelAvatarUrl = o.optString("channelAvatarUrl", "").takeIf { it.isNotBlank() },
                    thumbnailUrl = o.optString("thumbnailUrl"),
                    durationText = o.optString("durationText"),
                    durationMs = o.optLong("durationMs", 0L),
                    positionMs = o.optLong("positionMs", 0L),
                    viewsText = o.optString("viewsText", "").takeIf { it.isNotBlank() },
                    shortVideo = o.optBoolean("shortVideo", false)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistWatchHistory(list: List<WatchHistoryDoc>) {
        val arr = JSONArray()
        list.forEach { h ->
            arr.put(JSONObject().apply {
                put("videoId", h.videoId)
                put("title", h.title)
                put("channelId", h.channelId)
                put("channelName", h.channelName)
                put("channelAvatarUrl", h.channelAvatarUrl ?: "")
                put("thumbnailUrl", h.thumbnailUrl)
                put("durationText", h.durationText)
                put("durationMs", h.durationMs)
                put("positionMs", h.positionMs)
                put("viewsText", h.viewsText ?: "")
                put("shortVideo", h.shortVideo)
            })
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    private fun loadPlaylists(): List<PlaylistDoc> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PlaylistDoc(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    description = o.optString("description", "").takeIf { it.isNotBlank() },
                    systemList = o.optBoolean("systemList", false),
                    thumbnailUrl = o.optString("thumbnailUrl", "").takeIf { it.isNotBlank() },
                    itemCount = o.optLong("itemCount", 0L)
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistPlaylists(list: List<PlaylistDoc>) {
        val arr = JSONArray()
        list.forEach { pl ->
            arr.put(JSONObject().apply {
                put("id", pl.id)
                put("title", pl.title)
                put("description", pl.description ?: "")
                put("systemList", pl.systemList)
                put("thumbnailUrl", pl.thumbnailUrl ?: "")
                put("itemCount", pl.itemCount)
            })
        }
        prefs.edit().putString(KEY_PLAYLISTS, arr.toString()).apply()
    }

    private fun loadAllPlaylistItems(): Map<String, List<PlaylistVideoDoc>> {
        val raw = prefs.getString(KEY_PLAYLIST_ITEMS, null) ?: return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = mutableMapOf<String, List<PlaylistVideoDoc>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val plId = keys.next()
                val arr = root.optJSONArray(plId) ?: continue
                result[plId] = (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    PlaylistVideoDoc(
                        id = o.optString("videoId"),
                        videoId = o.optString("videoId"),
                        title = o.optString("title"),
                        channelId = o.optString("channelId"),
                        channelName = o.optString("channelName"),
                        thumbnailUrl = o.optString("thumbnailUrl"),
                        durationText = o.optString("durationText"),
                        durationMs = o.optLong("durationMs", 0L)
                    )
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun persistAllPlaylistItems(map: Map<String, List<PlaylistVideoDoc>>) {
        val root = JSONObject()
        map.forEach { (plId, items) ->
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(JSONObject().apply {
                    put("videoId", item.videoId)
                    put("title", item.title)
                    put("channelId", item.channelId)
                    put("channelName", item.channelName)
                    put("thumbnailUrl", item.thumbnailUrl)
                    put("durationText", item.durationText)
                    put("durationMs", item.durationMs)
                })
            }
            root.put(plId, arr)
        }
        prefs.edit().putString(KEY_PLAYLIST_ITEMS, root.toString()).apply()
    }

    private fun loadSearchHistory(): List<SearchHistoryDoc> {
        val raw = prefs.getString(KEY_SEARCH, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SearchHistoryDoc(
                    id = o.optString("id"),
                    query = o.optString("query")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun persistSearchHistory(list: List<SearchHistoryDoc>) {
        val arr = JSONArray()
        list.forEach { q ->
            arr.put(JSONObject().apply {
                put("id", q.id)
                put("query", q.query)
            })
        }
        prefs.edit().putString(KEY_SEARCH, arr.toString()).apply()
    }
}
