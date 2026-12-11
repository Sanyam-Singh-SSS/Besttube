package com.example.data.youtube

import android.util.Log
import com.example.data.model.DislikeStats
import com.example.data.model.SponsorSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

class EnrichmentClient(
    private val okHttpClient: OkHttpClient = InnerTubeClient.defaultOkHttpClient()
) {
    companion object {
        private const val TAG = "EnrichmentClient"
        private const val SPONSOR_BLOCK_API = "https://sponsor.ajay.app/api/skipSegments"
        private const val RYD_API = "https://returnyoutubedislikeapi.com/votes"
    }

    suspend fun fetchSponsorSegments(videoId: String): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext emptyList()
        try {
            val categories = URLEncoder.encode(
                """["sponsor","intro","outro","selfpromo","interaction","music_offtopic","filler"]""",
                "UTF-8"
            )
            val url = "$SPONSOR_BLOCK_API?videoID=${URLEncoder.encode(videoId, "UTF-8")}&categories=$categories"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.code == 404 || !resp.isSuccessful) return@withContext emptyList()
                val raw = resp.body?.string() ?: return@withContext emptyList()
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val seg = obj.optJSONArray("segment") ?: continue
                        if (seg.length() < 2) continue
                        val startMs = (seg.optDouble(0, 0.0) * 1000.0).toLong()
                        val endMs = (seg.optDouble(1, 0.0) * 1000.0).toLong()
                        if (endMs > startMs) {
                            add(
                                SponsorSegment(
                                    uuid = obj.optString("UUID", "$videoId-$i"),
                                    category = obj.optString("category", "sponsor"),
                                    startMs = startMs,
                                    endMs = endMs,
                                    actionType = obj.optString("actionType", "skip")
                                )
                            )
                        }
                    }
                }.sortedBy { it.startMs }
            }
        } catch (e: Exception) {
            Log.w(TAG, "SponsorBlock fetch failed: ${e.message}")
            emptyList()
        }
    }

    suspend fun fetchDislikeStats(videoId: String): DislikeStats? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        try {
            val url = "$RYD_API?videoId=${URLEncoder.encode(videoId, "UTF-8")}"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()

            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val raw = resp.body?.string() ?: return@withContext null
                val json = JSONObject(raw)
                DislikeStats(
                    videoId = videoId,
                    likes = json.optLong("likes", 0L),
                    dislikes = json.optLong("dislikes", 0L),
                    rating = json.optDouble("rating", 0.0)
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "ReturnYouTubeDislike fetch failed: ${e.message}")
            null
        }
    }
}
