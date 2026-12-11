package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.PlaylistDoc
import com.example.data.model.PlaylistVideoDoc
import com.example.data.model.SearchHistoryDoc
import com.example.data.model.SponsorAction
import com.example.data.model.SubscriptionDoc
import com.example.data.model.ThemeMode
import com.example.data.model.UserProfile
import com.example.data.model.VideoItem
import com.example.data.model.WatchHistoryDoc
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.UUID

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : PulseDataRepository {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val PLAYLIST_WATCH_LATER = "watch_later"
        const val PLAYLIST_LIKED_VIDEOS = "liked_videos"
        private val VALID_ID_REGEX = Regex("[^a-zA-Z0-9_\\-]")

        fun sanitizeDocId(raw: String, prefix: String = "id"): String {
            val cleaned = raw.replace(VALID_ID_REGEX, "_").take(110)
            return if (cleaned.isNotBlank()) cleaned else "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        }

        fun hashQueryId(query: String): String {
            val bytes = MessageDigest.getInstance("SHA-256")
                .digest(query.trim().lowercase().toByteArray())
            return "q_" + bytes.take(12).joinToString("") { "%02x".format(it) }
        }
    }

    private fun requireUserId(expectedUid: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUid != null && uid != expectedUid) {
            throw IllegalStateException("Signed-in user changed; refusing cross-user write.")
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    override suspend fun ensureUserInitialized(
        userId: String,
        displayName: String?,
        photoUrl: String?
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = userDoc(uid)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                val safeName = (displayName?.trim().takeIf { !it.isNullOrBlank() } ?: "PulseTube User").take(100)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "photoUrl" to photoUrl?.take(500),
                    "themeMode" to ThemeMode.DARK.name,
                    "dynamicColor" to true,
                    "amoledBlack" to false,
                    "defaultQuality" to "AUTO",
                    "defaultSpeed" to 1.0,
                    "backgroundPlayback" to true,
                    "autoPip" to true,
                    "captionsEnabled" to false,
                    "sponsorBlockEnabled" to true,
                    "sponsorAction" to SponsorAction.AUTO_SKIP.name,
                    "introAction" to SponsorAction.PROMPT.name,
                    "outroAction" to SponsorAction.HIGHLIGHT.name,
                    "selfPromoAction" to SponsorAction.AUTO_SKIP.name,
                    "interactionAction" to SponsorAction.HIGHLIGHT.name,
                    "returnDislikeEnabled" to true,
                    "autoPlayNext" to true,
                    "showShortsTab" to true,
                    "swipeGesturesEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            ensureSystemPlaylist(uid, PLAYLIST_WATCH_LATER, "Watch Later", "Videos saved to watch later")
            ensureSystemPlaylist(uid, PLAYLIST_LIKED_VIDEOS, "Liked Videos", "Videos you liked on PulseTube")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun ensureSystemPlaylist(
        uid: String,
        playlistId: String,
        title: String,
        description: String
    ) {
        val ref = userDoc(uid).collection("playlists").document(playlistId)
        val snap = ref.get().await()
        if (!snap.exists()) {
            val payload = mapOf(
                "title" to title,
                "description" to description,
                "systemList" to true,
                "itemCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
        }
    }

    override fun observeProfile(userId: String): Flow<UserProfile> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            userDoc(uid)
                .snapshots()
                .map { snap ->
                    snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: UserProfile(id = uid, userId = uid)
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, OperationType.GET, path, error)
                    throw error
                }
        )
    }

    override suspend fun updateProfilePreferences(userId: String, updates: Map<String, Any?>): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val allowed = updates
                .filterValues { it != null }
                .toMutableMap()
            allowed["updatedAt"] = FieldValue.serverTimestamp()
            userDoc(uid).update(allowed).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    override fun observeSubscriptions(userId: String): Flow<List<SubscriptionDoc>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/subscriptions"
        emitAll(
            userDoc(uid).collection("subscriptions")
                .orderBy("subscribedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SubscriptionDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, OperationType.LIST, path, error)
                    throw error
                }
        )
    }

    override suspend fun subscribeToChannel(
        userId: String,
        channelId: String,
        channelTitle: String,
        channelHandle: String?,
        avatarUrl: String?,
        subscriberText: String?
    ): Result<Unit> {
        val safeId = sanitizeDocId(channelId, "ch")
        val path = "users/$userId/subscriptions/$safeId"
        return try {
            val uid = requireUserId(userId)
            val safeTitle = channelTitle.trim().ifBlank { "Channel" }.take(150)
            val ref = userDoc(uid).collection("subscriptions").document(safeId)
            val existing = ref.get().await()
            if (existing.exists()) {
                val updateMap = mapOf(
                    "channelTitle" to safeTitle,
                    "channelHandle" to channelHandle?.take(100),
                    "avatarUrl" to avatarUrl?.take(500),
                    "subscriberText" to subscriberText?.take(60)
                ).filterValues { it != null }
                ref.update(updateMap).await()
            } else {
                val payload = mapOf(
                    "channelId" to safeId,
                    "channelTitle" to safeTitle,
                    "channelHandle" to channelHandle?.take(100),
                    "avatarUrl" to avatarUrl?.take(500),
                    "subscriberText" to subscriberText?.take(60),
                    "subscribedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun unsubscribeFromChannel(userId: String, channelId: String): Result<Unit> {
        val safeId = sanitizeDocId(channelId, "ch")
        val path = "users/$userId/subscriptions/$safeId"
        return try {
            val uid = requireUserId(userId)
            userDoc(uid).collection("subscriptions").document(safeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override fun observeWatchHistory(userId: String): Flow<List<WatchHistoryDoc>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/watchHistory"
        emitAll(
            userDoc(uid).collection("watchHistory")
                .orderBy("watchedAt", Query.Direction.DESCENDING)
                .limit(100)
                .snapshots()
                .map { snap ->
                    snap.toObjects(WatchHistoryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, OperationType.LIST, path, error)
                    throw error
                }
        )
    }

    override suspend fun recordWatchProgress(
        userId: String,
        video: VideoItem,
        positionMs: Long,
        durationMs: Long
    ): Result<Unit> {
        val safeId = sanitizeDocId(video.videoId, "vid").take(64)
        val path = "users/$userId/watchHistory/$safeId"
        return try {
            val uid = requireUserId(userId)
            val ref = userDoc(uid).collection("watchHistory").document(safeId)
            val safeDuration = maxOf(0L, durationMs)
            val safePos = maxOf(0L, positionMs)
            val safeTitle = video.title.trim().ifBlank { "Video" }.take(300)
            val safeChannel = video.channelName.trim().ifBlank { "Creator" }.take(150)

            val snap = ref.get().await()
            if (snap.exists()) {
                val updates = mapOf(
                    "title" to safeTitle,
                    "channelId" to video.channelId.take(128),
                    "channelName" to safeChannel,
                    "channelAvatarUrl" to video.channelAvatarUrl.takeIf { it.isNotBlank() }?.take(500),
                    "thumbnailUrl" to video.thumbnailUrl.take(500),
                    "durationText" to video.durationText.take(32),
                    "durationMs" to safeDuration,
                    "positionMs" to safePos,
                    "viewsText" to video.viewsText.takeIf { it.isNotBlank() }?.take(60),
                    "shortVideo" to video.shortVideo,
                    "watchedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.update(updates).await()
            } else {
                val payload = mapOf(
                    "videoId" to safeId,
                    "title" to safeTitle,
                    "channelId" to video.channelId.take(128),
                    "channelName" to safeChannel,
                    "channelAvatarUrl" to video.channelAvatarUrl.takeIf { it.isNotBlank() }?.take(500),
                    "thumbnailUrl" to video.thumbnailUrl.take(500),
                    "durationText" to video.durationText.take(32),
                    "durationMs" to safeDuration,
                    "positionMs" to safePos,
                    "viewsText" to video.viewsText.takeIf { it.isNotBlank() }?.take(60),
                    "shortVideo" to video.shortVideo,
                    "watchedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun removeWatchHistoryItem(userId: String, videoId: String): Result<Unit> {
        val safeId = sanitizeDocId(videoId, "vid").take(64)
        val path = "users/$userId/watchHistory/$safeId"
        return try {
            val uid = requireUserId(userId)
            userDoc(uid).collection("watchHistory").document(safeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun clearWatchHistory(userId: String): Result<Unit> {
        val path = "users/$userId/watchHistory"
        return try {
            val uid = requireUserId(userId)
            val docs = userDoc(uid).collection("watchHistory").get().await().documents
            docs.chunked(250).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override fun observePlaylists(userId: String): Flow<List<PlaylistDoc>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/playlists"
        emitAll(
            userDoc(uid).collection("playlists")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PlaylistDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, OperationType.LIST, path, error)
                    throw error
                }
        )
    }

    override fun observePlaylistItems(userId: String, playlistId: String): Flow<List<PlaylistVideoDoc>> = flow {
        val uid = requireUserId(userId)
        val safePl = sanitizeDocId(playlistId, "pl")
        val path = "users/$uid/playlists/$safePl/items"
        emitAll(
            userDoc(uid).collection("playlists").document(safePl).collection("items")
                .orderBy("addedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PlaylistVideoDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, OperationType.LIST, path, error)
                    throw error
                }
        )
    }

    override suspend fun createPlaylist(userId: String, title: String, description: String?): Result<String> {
        val plId = "pl_" + UUID.randomUUID().toString().replace("-", "").take(16)
        val path = "users/$userId/playlists/$plId"
        return try {
            val uid = requireUserId(userId)
            val safeTitle = title.trim().take(120)
            require(safeTitle.isNotEmpty()) { "Playlist title cannot be empty" }
            val payload = mapOf(
                "title" to safeTitle,
                "description" to description?.trim()?.takeIf { it.isNotEmpty() }?.take(500),
                "systemList" to false,
                "itemCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            userDoc(uid).collection("playlists").document(plId).set(payload).await()
            Result.success(plId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun deletePlaylist(userId: String, playlistId: String): Result<Unit> {
        val safePl = sanitizeDocId(playlistId, "pl")
        val path = "users/$userId/playlists/$safePl"
        return try {
            val uid = requireUserId(userId)
            require(safePl != PLAYLIST_WATCH_LATER && safePl != PLAYLIST_LIKED_VIDEOS) {
                "System playlists cannot be deleted"
            }
            val plRef = userDoc(uid).collection("playlists").document(safePl)
            val items = plRef.collection("items").get().await().documents
            items.chunked(250).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            plRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun addVideoToPlaylist(userId: String, playlistId: String, video: VideoItem): Result<Unit> {
        val safePl = sanitizeDocId(playlistId, "pl")
        val safeVid = sanitizeDocId(video.videoId, "vid").take(64)
        val path = "users/$userId/playlists/$safePl/items/$safeVid"
        return try {
            val uid = requireUserId(userId)
            val plRef = userDoc(uid).collection("playlists").document(safePl)
            val itemRef = plRef.collection("items").document(safeVid)
            val existing = itemRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "videoId" to safeVid,
                    "title" to video.title.trim().ifBlank { "Video" }.take(300),
                    "channelId" to video.channelId.take(128),
                    "channelName" to video.channelName.trim().ifBlank { "Creator" }.take(150),
                    "thumbnailUrl" to video.thumbnailUrl.take(500),
                    "durationText" to video.durationText.take(32),
                    "durationMs" to maxOf(0L, video.durationMs),
                    "addedAt" to FieldValue.serverTimestamp()
                )
                itemRef.set(payload).await()
                val plSnap = plRef.get().await()
                if (plSnap.exists()) {
                    val count = (plSnap.getLong("itemCount") ?: 0L) + 1L
                    plRef.update(
                        mapOf(
                            "itemCount" to count,
                            "thumbnailUrl" to video.thumbnailUrl.take(500),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun removeVideoFromPlaylist(userId: String, playlistId: String, videoId: String): Result<Unit> {
        val safePl = sanitizeDocId(playlistId, "pl")
        val safeVid = sanitizeDocId(videoId, "vid").take(64)
        val path = "users/$userId/playlists/$safePl/items/$safeVid"
        return try {
            val uid = requireUserId(userId)
            val plRef = userDoc(uid).collection("playlists").document(safePl)
            val itemRef = plRef.collection("items").document(safeVid)
            val existing = itemRef.get().await()
            if (existing.exists()) {
                itemRef.delete().await()
                val plSnap = plRef.get().await()
                if (plSnap.exists()) {
                    val count = maxOf(0L, (plSnap.getLong("itemCount") ?: 1L) - 1L)
                    plRef.update(
                        mapOf(
                            "itemCount" to count,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override fun observeSearchHistory(userId: String): Flow<List<SearchHistoryDoc>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/searchHistory"
        emitAll(
            userDoc(uid).collection("searchHistory")
                .orderBy("searchedAt", Query.Direction.DESCENDING)
                .limit(20)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SearchHistoryDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, OperationType.LIST, path, error)
                    throw error
                }
        )
    }

    override suspend fun saveSearchQuery(userId: String, query: String): Result<Unit> {
        val clean = query.trim().take(200)
        if (clean.isEmpty()) return Result.success(Unit)
        val qId = hashQueryId(clean)
        val path = "users/$userId/searchHistory/$qId"
        return try {
            val uid = requireUserId(userId)
            userDoc(uid).collection("searchHistory").document(qId)
                .set(
                    mapOf(
                        "query" to clean,
                        "searchedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteSearchQuery(userId: String, queryId: String): Result<Unit> {
        val safeId = sanitizeDocId(queryId, "q")
        val path = "users/$userId/searchHistory/$safeId"
        return try {
            val uid = requireUserId(userId)
            userDoc(uid).collection("searchHistory").document(safeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun clearSearchHistory(userId: String): Result<Unit> {
        val path = "users/$userId/searchHistory"
        return try {
            val uid = requireUserId(userId)
            val docs = userDoc(uid).collection("searchHistory").get().await().documents
            docs.chunked(250).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logStreamErrorIfActive(
        uid: String,
        op: OperationType,
        path: String,
        error: Throwable
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, op, path)
        }
    }
}
