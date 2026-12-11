package com.example.data.youtube

import android.util.Log
import com.example.data.model.AudioStreamFormat
import com.example.data.model.CaptionTrack
import com.example.data.model.ChannelDetails
import com.example.data.model.ChannelSummary
import com.example.data.model.CommentItem
import com.example.data.model.SearchResults
import com.example.data.model.StreamBundle
import com.example.data.model.VideoChapter
import com.example.data.model.VideoItem
import com.example.data.model.VideoStreamFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class InnerTubeClient(
    val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val sessionStore: YouTubeSessionStore? = null
) {
    companion object {
        private const val TAG = "InnerTubeClient"
        private const val BASE_URL = "https://www.youtube.com/youtubei/v1"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
        const val ANDROID_VR_USER_AGENT =
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        const val IOS_USER_AGENT =
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
        const val ANDROID_USER_AGENT =
            "com.google.android.youtube/20.10.38 (Linux; U; Android 14; en_US) gzip"

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        fun thumbnailFor(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }

    private fun webContext(): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "WEB")
            put("clientVersion", "2.20250312.04.00")
            put("hl", "en")
            put("gl", "US")
            put("utcOffsetMinutes", 0)
        })
    }

    private fun androidVrContext(): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "ANDROID_VR")
            put("clientVersion", "1.60.19")
            put("deviceMake", "Oculus")
            put("deviceModel", "Quest 3")
            put("androidSdkVersion", 32)
            put("osName", "Android")
            put("osVersion", "12L")
            put("hl", "en")
            put("gl", "US")
        })
    }

    private fun iosContext(): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "IOS")
            put("clientVersion", "20.10.4")
            put("deviceMake", "Apple")
            put("deviceModel", "iPhone16,2")
            put("osName", "iPhone")
            put("osVersion", "18.3.2.22D82")
            put("hl", "en")
            put("gl", "US")
        })
    }

    private fun androidContext(): JSONObject = JSONObject().apply {
        put("client", JSONObject().apply {
            put("clientName", "ANDROID")
            put("clientVersion", "20.10.38")
            put("androidSdkVersion", 34)
            put("osName", "Android")
            put("osVersion", "14")
            put("hl", "en")
            put("gl", "US")
        })
    }

    private suspend fun postInnerTube(
        endpoint: String,
        body: JSONObject,
        userAgent: String = WEB_USER_AGENT,
        clientIdHeader: String = "1",
        clientVersionHeader: String = "2.20250312.04.00",
        useAuthCookies: Boolean = false
    ): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val reqBuilder = Request.Builder()
                .url("$BASE_URL/$endpoint?prettyPrint=false")
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("User-Agent", userAgent)
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("X-YouTube-Client-Name", clientIdHeader)
                .header("X-YouTube-Client-Version", clientVersionHeader)

            if (useAuthCookies && sessionStore != null) {
                sessionStore.buildAuthHeaders().forEach { (k, v) ->
                    reqBuilder.header(k, v)
                }
            }

            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string()
                if (!response.isSuccessful || raw.isNullOrBlank()) {
                    Log.w(TAG, "InnerTube $endpoint HTTP ${response.code}")
                    return@withContext null
                }
                JSONObject(raw)
            }
        } catch (e: Exception) {
            Log.w(TAG, "InnerTube $endpoint failed: ${e.message}")
            null
        }
    }

    suspend fun fetchHomeFeed(useAuthenticatedSession: Boolean = true): List<VideoItem> {
        val body = JSONObject().apply {
            put("context", webContext())
            put("browseId", "FEwhat_to_watch")
        }
        val root = postInnerTube(
            endpoint = "browse",
            body = body,
            useAuthCookies = useAuthenticatedSession && (sessionStore?.connected?.value == true)
        )
        val extracted = mutableListOf<VideoItem>()
        if (root != null) {
            collectVideosRecursive(root, extracted, includeShorts = false)
        }
        val deduped = extracted.distinctBy { it.videoId }
        if (deduped.size >= 6) return deduped

        // Fallback to trending / popular browse if anonymous FEwhat_to_watch returns sign-in nudge
        val explore = fetchExploreTrending()
        return (deduped + explore).distinctBy { it.videoId }
    }

    suspend fun fetchExploreTrending(): List<VideoItem> {
        val body = JSONObject().apply {
            put("context", webContext())
            put("browseId", "FEtrending")
        }
        val root = postInnerTube("browse", body)
        val videos = mutableListOf<VideoItem>()
        if (root != null) {
            collectVideosRecursive(root, videos, includeShorts = false)
        }
        val distinct = videos.distinctBy { it.videoId }
        if (distinct.isNotEmpty()) return distinct
        return searchVideos("popular tech music science 4k", null).videos
    }

    suspend fun fetchShortsFeed(): List<VideoItem> {
        val results = mutableListOf<VideoItem>()
        val queries = listOf("trending shorts", "tech gadgets #shorts", "amazing moments #shorts")
        for (q in queries) {
            val sr = searchVideos(q, "EgIYAQ%3D%3D")
            results += sr.videos.map { it.copy(shortVideo = true) }
            if (results.size >= 18) break
        }
        return results
            .filter { it.videoId.isNotBlank() && (it.durationMs == 0L || it.durationMs <= 180_000L) }
            .distinctBy { it.videoId }
    }

    suspend fun searchVideos(query: String, spParam: String? = null): SearchResults {
        val clean = query.trim()
        if (clean.isEmpty()) return SearchResults()
        val body = JSONObject().apply {
            put("context", webContext())
            put("query", clean)
            if (!spParam.isNullOrBlank()) {
                put("params", spParam)
            }
        }
        val root = postInnerTube("search", body) ?: return SearchResults()
        val videos = mutableListOf<VideoItem>()
        val channels = mutableListOf<ChannelSummary>()
        collectVideosRecursive(root, videos, includeShorts = true)
        collectChannelsRecursive(root, channels)
        return SearchResults(
            videos = videos.distinctBy { it.videoId },
            channels = channels.distinctBy { it.channelId }
        )
    }

    suspend fun fetchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val url = "https://suggestqueries-clients6.youtube.com/complete/search?client=youtube&ds=yt&hl=en&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", WEB_USER_AGENT)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string() ?: return@withContext emptyList()
                val startIdx = raw.indexOf('[')
                val endIdx = raw.lastIndexOf(']')
                if (startIdx < 0 || endIdx <= startIdx) return@withContext emptyList()
                val arr = JSONArray(raw.substring(startIdx, endIdx + 1))
                val suggestionsArr = arr.optJSONArray(1) ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until minOf(suggestionsArr.length(), 10)) {
                        val entry = suggestionsArr.optJSONArray(i)
                        val text = entry?.optString(0)?.trim()
                        if (!text.isNullOrEmpty()) add(text)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Autocomplete failed: ${e.message}")
            emptyList()
        }
    }

    suspend fun fetchStreamBundle(videoId: String): StreamBundle? {
        // Try multiple InnerTube clients in priority order for reliable direct stream URLs
        val attempts = listOf(
            Triple(androidVrContext(), ANDROID_VR_USER_AGENT, "28" to "1.60.19"),
            Triple(iosContext(), IOS_USER_AGENT, "5" to "20.10.4"),
            Triple(androidContext(), ANDROID_USER_AGENT, "3" to "20.10.38"),
            Triple(webContext(), WEB_USER_AGENT, "1" to "2.20250312.04.00")
        )

        var playerJson: JSONObject? = null
        var bestProgressive = emptyList<VideoStreamFormat>()
        var bestAdaptiveVideo = emptyList<VideoStreamFormat>()
        var bestAdaptiveAudio = emptyList<AudioStreamFormat>()
        var bestHls: String? = null
        var bestCaptions = emptyList<CaptionTrack>()

        for ((ctx, ua, headerPair) in attempts) {
            val body = JSONObject().apply {
                put("context", ctx)
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
            val resp = postInnerTube(
                endpoint = "player",
                body = body,
                userAgent = ua,
                clientIdHeader = headerPair.first,
                clientVersionHeader = headerPair.second
            ) ?: continue

            if (playerJson == null && resp.has("videoDetails")) {
                playerJson = resp
            }

            val streamingData = resp.optJSONObject("streamingData")
            val hls = streamingData?.optString("hlsManifestUrl")?.takeIf { it.isNotBlank() }
            val prog = parseVideoFormats(streamingData?.optJSONArray("formats"), hasAudio = true)
            val adapAll = streamingData?.optJSONArray("adaptiveFormats")
            val adapVid = parseVideoFormats(adapAll, hasAudio = false)
            val adapAud = parseAudioFormats(adapAll)
            val caps = parseCaptions(resp)

            if (caps.isNotEmpty() && bestCaptions.isEmpty()) bestCaptions = caps
            if (hls != null && bestHls == null) bestHls = hls

            if (adapVid.isNotEmpty() && adapAud.isNotEmpty() && bestAdaptiveVideo.isEmpty()) {
                bestAdaptiveVideo = adapVid
                bestAdaptiveAudio = adapAud
            }
            if (prog.isNotEmpty() && bestProgressive.isEmpty()) {
                bestProgressive = prog
            }

            if (bestHls != null || (bestAdaptiveVideo.isNotEmpty() && bestAdaptiveAudio.isNotEmpty()) || bestProgressive.isNotEmpty()) {
                if (playerJson == null) playerJson = resp
                break
            }
        }

        val details = playerJson?.optJSONObject("videoDetails")
        val microformat = playerJson?.optJSONObject("microformat")
            ?.optJSONObject("playerMicroformatRenderer")

        val title = details?.optString("title")?.takeIf { it.isNotBlank() } ?: "YouTube Video"
        val channelId = details?.optString("channelId").orEmpty()
        val channelName = details?.optString("author")?.takeIf { it.isNotBlank() } ?: "Creator"
        val lengthSec = details?.optString("lengthSeconds")?.toLongOrNull() ?: 0L
        val description = details?.optString("shortDescription").orEmpty()
        val viewCountRaw = details?.optString("viewCount")?.toLongOrNull()
        val viewsText = viewCountRaw?.let { formatViews(it) } ?: ""
        val publishedText = microformat?.optString("publishDate").orEmpty()

        // Fetch /next for channel avatar, subscriber text, like count, official chapters, and related videos
        val nextInfo = fetchNextDetails(videoId)
        val mergedChapters = if (nextInfo.chapters.isNotEmpty()) {
            nextInfo.chapters
        } else {
            parseChaptersFromDescription(description, lengthSec * 1000L)
        }

        return StreamBundle(
            videoId = videoId,
            title = title,
            channelId = channelId.ifBlank { nextInfo.channelId },
            channelName = channelName,
            channelAvatarUrl = nextInfo.channelAvatarUrl,
            subscriberText = nextInfo.subscriberText,
            thumbnailUrl = thumbnailFor(videoId),
            description = description,
            viewsText = viewsText.ifBlank { nextInfo.viewsText },
            publishedText = nextInfo.publishedText.ifBlank { publishedText },
            likeCountText = nextInfo.likeCountText,
            durationMs = lengthSec * 1000L,
            hlsManifestUrl = bestHls,
            progressiveStreams = bestProgressive.sortedByDescending { it.height },
            adaptiveVideoStreams = bestAdaptiveVideo
                .filter { it.mimeType.contains("mp4", ignoreCase = true) || it.mimeType.contains("webm", ignoreCase = true) }
                .sortedWith(compareByDescending<VideoStreamFormat> { it.height }.thenByDescending { it.fps }),
            adaptiveAudioStreams = bestAdaptiveAudio.sortedByDescending { it.bitrate },
            captions = bestCaptions,
            chapters = mergedChapters,
            relatedVideos = nextInfo.relatedVideos
        )
    }

    private data class NextMetadata(
        val channelId: String = "",
        val channelAvatarUrl: String = "",
        val subscriberText: String = "",
        val viewsText: String = "",
        val publishedText: String = "",
        val likeCountText: String = "",
        val chapters: List<VideoChapter> = emptyList(),
        val relatedVideos: List<VideoItem> = emptyList(),
        val commentsToken: String? = null
    )

    private suspend fun fetchNextDetails(videoId: String): NextMetadata {
        val body = JSONObject().apply {
            put("context", webContext())
            put("videoId", videoId)
        }
        val root = postInnerTube("next", body) ?: return NextMetadata()

        var channelId = ""
        var channelAvatar = ""
        var subscriberText = ""
        var viewsText = ""
        var publishedText = ""
        var likeText = ""
        val chapters = mutableListOf<VideoChapter>()
        val related = mutableListOf<VideoItem>()

        // Walk twoColumnWatchNextResults
        val watchResults = root.optJSONObject("contents")
            ?.optJSONObject("twoColumnWatchNextResults")

        val primaryContents = watchResults?.optJSONObject("results")
            ?.optJSONObject("results")
            ?.optJSONArray("contents")

        if (primaryContents != null) {
            for (i in 0 until primaryContents.length()) {
                val obj = primaryContents.optJSONObject(i) ?: continue
                obj.optJSONObject("videoPrimaryInfoRenderer")?.let { prim ->
                    viewsText = extractText(
                        prim.optJSONObject("viewCount")?.optJSONObject("videoViewCountRenderer")?.optJSONObject("viewCount")
                    ).ifBlank { viewsText }
                    publishedText = extractText(prim.optJSONObject("dateText")).ifBlank { publishedText }
                    // Find like button label
                    likeText = findLikeLabel(prim) ?: likeText
                }
                obj.optJSONObject("videoSecondaryInfoRenderer")?.let { sec ->
                    val owner = sec.optJSONObject("owner")?.optJSONObject("videoOwnerRenderer")
                    if (owner != null) {
                        channelAvatar = bestThumb(owner.optJSONObject("thumbnail"))
                        subscriberText = extractText(owner.optJSONObject("subscriberCountText"))
                        channelId = owner.optJSONObject("navigationEndpoint")
                            ?.optJSONObject("browseEndpoint")
                            ?.optString("browseId").orEmpty()
                    }
                }
            }
        }

        // Extract official chapters from playerOverlays / engagementPanels
        collectChaptersRecursive(root, chapters)

        // Extract related videos from secondaryResults
        val secondary = watchResults?.optJSONObject("secondaryResults")
        if (secondary != null) {
            collectVideosRecursive(secondary, related, includeShorts = false)
        }

        val commentsToken = findCommentsContinuation(root)
        return NextMetadata(
            channelId = channelId,
            channelAvatarUrl = channelAvatar,
            subscriberText = subscriberText,
            viewsText = viewsText,
            publishedText = publishedText,
            likeCountText = likeText,
            chapters = chapters.distinctBy { it.startMs }.sortedBy { it.startMs },
            relatedVideos = related.filter { it.videoId != videoId }.distinctBy { it.videoId },
            commentsToken = commentsToken
        )
    }

    suspend fun fetchComments(videoId: String): List<CommentItem> {
        val nextBody = JSONObject().apply {
            put("context", webContext())
            put("videoId", videoId)
        }
        val nextRoot = postInnerTube("next", nextBody) ?: return emptyList()
        val token = findCommentsContinuation(nextRoot) ?: return emptyList()

        val contBody = JSONObject().apply {
            put("context", webContext())
            put("continuation", token)
        }
        val contRoot = postInnerTube("next", contBody) ?: return emptyList()
        val comments = mutableListOf<CommentItem>()
        collectCommentsRecursive(contRoot, comments)
        return comments.distinctBy { it.id }.take(40)
    }

    suspend fun fetchChannelDetails(channelId: String): ChannelDetails? {
        if (channelId.isBlank()) return null
        val body = JSONObject().apply {
            put("context", webContext())
            put("browseId", channelId)
            put("params", "EgZ2aWRlb3PyBgQKAjoA") // Videos tab
        }
        val root = postInnerTube("browse", body) ?: return null

        val metadata = root.optJSONObject("metadata")?.optJSONObject("channelMetadataRenderer")
        val header = root.optJSONObject("header")
        val c4Header = header?.optJSONObject("c4TabbedHeaderRenderer")
        val pageHeader = header?.optJSONObject("pageHeaderRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("pageHeaderViewModel")

        val title = metadata?.optString("title")?.takeIf { it.isNotBlank() }
            ?: c4Header?.optString("title")?.takeIf { it.isNotBlank() }
            ?: pageHeader?.optJSONObject("title")?.optJSONObject("dynamicTextViewModel")?.optJSONObject("text")?.optString("content")
            ?: "Channel"

        val description = metadata?.optString("description").orEmpty()
        val avatarUrl = bestThumb(metadata?.optJSONObject("avatar"))
            .ifBlank { bestThumb(c4Header?.optJSONObject("avatar")) }
            .ifBlank {
                pageHeader?.optJSONObject("image")
                    ?.optJSONObject("decoratedAvatarViewModel")
                    ?.optJSONObject("avatar")
                    ?.optJSONObject("avatarViewModel")
                    ?.optJSONObject("image")
                    ?.let { bestThumbFromSources(it) }.orEmpty()
            }

        val bannerUrl = bestThumb(c4Header?.optJSONObject("banner"))
            .ifBlank {
                pageHeader?.optJSONObject("banner")
                    ?.optJSONObject("imageBannerViewModel")
                    ?.optJSONObject("image")
                    ?.let { bestThumbFromSources(it) }.orEmpty()
            }

        val subscriberText = extractText(c4Header?.optJSONObject("subscriberCountText"))
            .ifBlank { extractChannelHeaderMeta(pageHeader) }
        val handle = extractText(c4Header?.optJSONObject("channelHandleText"))
            .ifBlank { metadata?.optString("vanityChannelUrl")?.substringAfterLast("/").orEmpty() }

        val videos = mutableListOf<VideoItem>()
        collectVideosRecursive(root, videos, includeShorts = true)
        val enrichedVideos = videos.distinctBy { it.videoId }.map {
            it.copy(
                channelId = channelId,
                channelName = it.channelName.ifBlank { title },
                channelAvatarUrl = it.channelAvatarUrl.ifBlank { avatarUrl }
            )
        }

        val shorts = enrichedVideos.filter { it.shortVideo || (it.durationMs in 1L..65_000L) }
        val regular = enrichedVideos.filterNot { it.shortVideo }

        return ChannelDetails(
            channelId = channelId,
            title = title,
            handle = handle,
            avatarUrl = avatarUrl,
            bannerUrl = bannerUrl,
            subscriberText = subscriberText,
            description = description,
            videos = regular.ifEmpty { enrichedVideos },
            shorts = shorts
        )
    }

    private fun extractChannelHeaderMeta(pageHeader: JSONObject?): String {
        val rows = pageHeader?.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows") ?: return ""
        val parts = mutableListOf<String>()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val mParts = row.optJSONArray("metadataParts") ?: continue
            for (j in 0 until mParts.length()) {
                val txt = mParts.optJSONObject(j)?.optJSONObject("text")?.optString("content")
                if (!txt.isNullOrBlank()) parts += txt
            }
        }
        return parts.firstOrNull { it.contains("subscriber", ignoreCase = true) } ?: parts.joinToString(" • ")
    }

    private fun parseVideoFormats(arr: JSONArray?, hasAudio: Boolean): List<VideoStreamFormat> {
        if (arr == null) return emptyList()
        val list = mutableListOf<VideoStreamFormat>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val url = obj.optString("url").takeIf { it.isNotBlank() } ?: continue
            val mime = obj.optString("mimeType")
            if (!mime.startsWith("video/", ignoreCase = true)) continue
            val height = obj.optInt("height", 0)
            val quality = obj.optString("qualityLabel").ifBlank { if (height > 0) "${height}p" else "Auto" }
            list += VideoStreamFormat(
                itag = obj.optInt("itag", 0),
                url = url,
                qualityLabel = quality,
                height = height,
                fps = obj.optInt("fps", 30),
                mimeType = mime,
                bitrate = obj.optLong("bitrate", 0L),
                hasAudio = hasAudio
            )
        }
        return list
    }

    private fun parseAudioFormats(arr: JSONArray?): List<AudioStreamFormat> {
        if (arr == null) return emptyList()
        val list = mutableListOf<AudioStreamFormat>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val url = obj.optString("url").takeIf { it.isNotBlank() } ?: continue
            val mime = obj.optString("mimeType")
            if (!mime.startsWith("audio/", ignoreCase = true)) continue
            val trackName = obj.optJSONObject("audioTrack")?.optString("displayName") ?: "Default"
            list += AudioStreamFormat(
                itag = obj.optInt("itag", 0),
                url = url,
                mimeType = mime,
                bitrate = obj.optLong("bitrate", 0L),
                language = trackName
            )
        }
        return list
    }

    private fun parseCaptions(playerJson: JSONObject): List<CaptionTrack> {
        val tracks = playerJson.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks") ?: return emptyList()
        val result = mutableListOf<CaptionTrack>()
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            val baseUrl = t.optString("baseUrl").takeIf { it.isNotBlank() } ?: continue
            val lang = t.optString("languageCode", "en")
            val name = extractText(t.optJSONObject("name")).ifBlank { lang.uppercase() }
            val kind = t.optString("kind")
            result += CaptionTrack(
                languageCode = lang,
                name = name,
                baseUrl = if (baseUrl.contains("fmt=")) baseUrl else "$baseUrl&fmt=vtt",
                autoGenerated = kind == "asr"
            )
        }
        return result
    }

    private fun parseChaptersFromDescription(description: String, totalDurationMs: Long): List<VideoChapter> {
        if (description.isBlank()) return emptyList()
        val regex = Regex("""(?m)^\s*(?:(\d{1,2}):)?(\d{1,2}):(\d{2})\s+[-–—:]?\s*(.{2,90})$""")
        val chapters = mutableListOf<VideoChapter>()
        regex.findAll(description).forEach { match ->
            val hours = match.groupValues[1].toLongOrNull() ?: 0L
            val mins = match.groupValues[2].toLongOrNull() ?: 0L
            val secs = match.groupValues[3].toLongOrNull() ?: 0L
            val startMs = ((hours * 3600L) + (mins * 60L) + secs) * 1000L
            val title = match.groupValues[4].trim()
            if (title.isNotEmpty() && (totalDurationMs == 0L || startMs < totalDurationMs)) {
                chapters += VideoChapter(title = title, startMs = startMs)
            }
        }
        return if (chapters.size >= 2) chapters.distinctBy { it.startMs }.sortedBy { it.startMs } else emptyList()
    }

    private fun collectChaptersRecursive(node: Any?, out: MutableList<VideoChapter>) {
        when (node) {
            is JSONObject -> {
                node.optJSONObject("chapterRenderer")?.let { ch ->
                    val title = extractText(ch.optJSONObject("title"))
                    val startMs = ch.optLong("timeRangeStartMillis", -1L)
                    if (title.isNotBlank() && startMs >= 0L) {
                        out += VideoChapter(
                            title = title,
                            startMs = startMs,
                            thumbnailUrl = bestThumb(ch.optJSONObject("thumbnail"))
                        )
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "chapterRenderer") continue
                    collectChaptersRecursive(node.opt(key), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectChaptersRecursive(node.opt(i), out)
                }
            }
        }
    }

    private fun collectVideosRecursive(
        node: Any?,
        out: MutableList<VideoItem>,
        includeShorts: Boolean
    ) {
        if (out.size >= 60) return
        when (node) {
            is JSONObject -> {
                node.optJSONObject("videoRenderer")?.let { parseVideoRenderer(it, false)?.let(out::add); return }
                node.optJSONObject("compactVideoRenderer")?.let { parseVideoRenderer(it, false)?.let(out::add); return }
                node.optJSONObject("gridVideoRenderer")?.let { parseVideoRenderer(it, false)?.let(out::add); return }
                node.optJSONObject("playlistVideoRenderer")?.let { parseVideoRenderer(it, false)?.let(out::add); return }
                node.optJSONObject("lockupViewModel")?.let { parseLockupViewModel(it)?.let(out::add); return }
                if (includeShorts) {
                    node.optJSONObject("reelItemRenderer")?.let { parseReelItem(it)?.let(out::add); return }
                    node.optJSONObject("shortsLockupViewModel")?.let { parseShortsLockup(it)?.let(out::add); return }
                }

                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key == "responseContext" || key == "trackingParams") continue
                    collectVideosRecursive(node.opt(key), out, includeShorts)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    collectVideosRecursive(node.opt(i), out, includeShorts)
                }
            }
        }
    }

    private fun parseVideoRenderer(obj: JSONObject, isShort: Boolean): VideoItem? {
        val videoId = obj.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = extractText(obj.optJSONObject("title")).ifBlank { return null }
        val ownerObj = obj.optJSONObject("ownerText")
            ?: obj.optJSONObject("longBylineText")
            ?: obj.optJSONObject("shortBylineText")
        val channelName = extractText(ownerObj).ifBlank { "YouTube Creator" }
        val channelId = extractChannelIdFromRuns(ownerObj)
        val avatar = bestThumb(
            obj.optJSONObject("channelThumbnailSupportedRenderers")
                ?.optJSONObject("channelThumbnailWithLinkRenderer")
                ?.optJSONObject("thumbnail")
        ).ifBlank {
            bestThumb(obj.optJSONObject("channelThumbnail"))
        }
        val durationText = extractText(obj.optJSONObject("lengthText"))
        val viewsText = extractText(obj.optJSONObject("shortViewCountText"))
            .ifBlank { extractText(obj.optJSONObject("viewCountText")) }
        val publishedText = extractText(obj.optJSONObject("publishedTimeText"))
        val thumb = bestThumb(obj.optJSONObject("thumbnail")).ifBlank { thumbnailFor(videoId) }
        val isLive = durationText.isBlank() && (
            viewsText.contains("watching", ignoreCase = true) ||
                obj.optJSONArray("badges")?.toString()?.contains("LIVE", ignoreCase = true) == true
            )
        val navShort = obj.optJSONObject("navigationEndpoint")?.has("reelWatchEndpoint") == true
        return VideoItem(
            videoId = videoId,
            title = title,
            channelId = channelId,
            channelName = channelName,
            channelAvatarUrl = avatar,
            thumbnailUrl = thumb,
            durationText = if (isLive) "LIVE" else durationText,
            durationMs = parseDurationMs(durationText),
            viewsText = viewsText,
            publishedText = publishedText,
            liveBroadcast = isLive,
            shortVideo = isShort || navShort
        )
    }

    private fun parseLockupViewModel(obj: JSONObject): VideoItem? {
        val videoId = obj.optString("contentId").takeIf { it.length == 11 } ?: return null
        val metadata = obj.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel") ?: return null
        val title = metadata.optJSONObject("title")?.optString("content")?.takeIf { it.isNotBlank() } ?: return null

        val rows = metadata.optJSONObject("metadata")
            ?.optJSONObject("contentMetadataViewModel")
            ?.optJSONArray("metadataRows")
        val parts = mutableListOf<String>()
        if (rows != null) {
            for (i in 0 until rows.length()) {
                val mParts = rows.optJSONObject(i)?.optJSONArray("metadataParts") ?: continue
                for (j in 0 until mParts.length()) {
                    val t = mParts.optJSONObject(j)?.optJSONObject("text")?.optString("content")
                    if (!t.isNullOrBlank()) parts += t
                }
            }
        }

        val channelName = parts.firstOrNull().orEmpty().ifBlank { "Creator" }
        val viewsText = parts.getOrNull(1).orEmpty()
        val publishedText = parts.getOrNull(2).orEmpty()

        val avatar = metadata.optJSONObject("image")
            ?.optJSONObject("decoratedAvatarViewModel")
            ?.optJSONObject("avatar")
            ?.optJSONObject("avatarViewModel")
            ?.optJSONObject("image")
            ?.let { bestThumbFromSources(it) }.orEmpty()

        val channelId = metadata.optJSONObject("image")
            ?.optJSONObject("decoratedAvatarViewModel")
            ?.optJSONObject("rendererContext")
            ?.optJSONObject("commandContext")
            ?.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId").orEmpty()

        val thumbModel = obj.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")
        val thumb = thumbModel?.optJSONObject("image")?.let { bestThumbFromSources(it) }
            ?.takeIf { it.isNotBlank() } ?: thumbnailFor(videoId)

        var duration = ""
        val overlays = thumbModel?.optJSONArray("overlays")
        if (overlays != null) {
            for (i in 0 until overlays.length()) {
                val badges = overlays.optJSONObject(i)
                    ?.optJSONObject("thumbnailOverlayBadgeViewModel")
                    ?.optJSONArray("thumbnailBadges") ?: continue
                for (j in 0 until badges.length()) {
                    val txt = badges.optJSONObject(j)
                        ?.optJSONObject("thumbnailBadgeViewModel")
                        ?.optString("text")
                    if (!txt.isNullOrBlank()) {
                        duration = txt
                        break
                    }
                }
            }
        }

        return VideoItem(
            videoId = videoId,
            title = title,
            channelId = channelId,
            channelName = channelName,
            channelAvatarUrl = avatar,
            thumbnailUrl = thumb,
            durationText = duration,
            durationMs = parseDurationMs(duration),
            viewsText = viewsText,
            publishedText = publishedText,
            liveBroadcast = duration.equals("LIVE", ignoreCase = true),
            shortVideo = false
        )
    }

    private fun parseReelItem(obj: JSONObject): VideoItem? {
        val videoId = obj.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = extractText(obj.optJSONObject("headline")).ifBlank { "YouTube Short" }
        val views = extractText(obj.optJSONObject("viewCountText"))
        val thumb = bestThumb(obj.optJSONObject("thumbnail")).ifBlank { thumbnailFor(videoId) }
        return VideoItem(
            videoId = videoId,
            title = title,
            channelId = "",
            channelName = "Shorts",
            thumbnailUrl = thumb,
            durationText = "Shorts",
            durationMs = 45_000L,
            viewsText = views,
            shortVideo = true
        )
    }

    private fun parseShortsLockup(obj: JSONObject): VideoItem? {
        val videoId = obj.optJSONObject("onTap")
            ?.optJSONObject("innertubeCommand")
            ?.optJSONObject("reelWatchEndpoint")
            ?.optString("videoId")?.takeIf { it.isNotBlank() } ?: return null
        val overlay = obj.optJSONObject("overlayMetadata")
        val title = overlay?.optJSONObject("primaryText")?.optString("content")?.ifBlank { "YouTube Short" } ?: "YouTube Short"
        val views = overlay?.optJSONObject("secondaryText")?.optString("content").orEmpty()
        val thumb = obj.optJSONObject("thumbnail")?.let { bestThumbFromSources(it) }
            ?.takeIf { it.isNotBlank() } ?: thumbnailFor(videoId)
        return VideoItem(
            videoId = videoId,
            title = title,
            channelId = "",
            channelName = "Shorts",
            thumbnailUrl = thumb,
            durationText = "Shorts",
            durationMs = 45_000L,
            viewsText = views,
            shortVideo = true
        )
    }

    private fun collectChannelsRecursive(node: Any?, out: MutableList<ChannelSummary>) {
        if (out.size >= 15) return
        when (node) {
            is JSONObject -> {
                node.optJSONObject("channelRenderer")?.let { ch ->
                    val cid = ch.optString("channelId").takeIf { it.isNotBlank() } ?: return
                    val title = extractText(ch.optJSONObject("title")).ifBlank { return }
                    val sub = extractText(ch.optJSONObject("videoCountText"))
                        .ifBlank { extractText(ch.optJSONObject("subscriberCountText")) }
                    val handle = extractText(ch.optJSONObject("subscriberCountText"))
                        .takeIf { it.startsWith("@") }.orEmpty()
                    out += ChannelSummary(
                        channelId = cid,
                        title = title,
                        handle = handle,
                        avatarUrl = bestThumb(ch.optJSONObject("thumbnail")),
                        subscriberText = sub,
                        description = extractText(ch.optJSONObject("descriptionSnippet"))
                    )
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectChannelsRecursive(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) collectChannelsRecursive(node.opt(i), out)
            }
        }
    }

    private fun findCommentsContinuation(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                if (node.optString("sectionIdentifier") == "comment-item-section") {
                    val token = findFirstToken(node)
                    if (token != null) return token
                }
                if (node.optString("targetId") == "engagement-panel-comments-section") {
                    val token = findFirstToken(node)
                    if (token != null) return token
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val found = findCommentsContinuation(node.opt(keys.next()))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findCommentsContinuation(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun findFirstToken(node: Any?): String? {
        when (node) {
            is JSONObject -> {
                val direct = node.optJSONObject("continuationCommand")?.optString("token")
                if (!direct.isNullOrBlank()) return direct
                val keys = node.keys()
                while (keys.hasNext()) {
                    val f = findFirstToken(node.opt(keys.next()))
                    if (f != null) return f
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val f = findFirstToken(node.opt(i))
                    if (f != null) return f
                }
            }
        }
        return null
    }

    private fun collectCommentsRecursive(node: Any?, out: MutableList<CommentItem>) {
        if (out.size >= 40) return
        when (node) {
            is JSONObject -> {
                // Classic commentRenderer
                node.optJSONObject("commentRenderer")?.let { c ->
                    val id = c.optString("commentId").ifBlank { "${out.size}" }
                    val text = extractText(c.optJSONObject("contentText"))
                    if (text.isNotBlank()) {
                        out += CommentItem(
                            id = id,
                            authorName = extractText(c.optJSONObject("authorText")).ifBlank { "Viewer" },
                            authorAvatarUrl = bestThumb(c.optJSONObject("authorThumbnail")),
                            publishedText = extractText(c.optJSONObject("publishedTimeText")),
                            text = text,
                            likeCountText = extractText(c.optJSONObject("voteCount")).ifBlank { "0" },
                            replyCountText = c.optInt("replyCount", 0).takeIf { it > 0 }?.let { "$it replies" }.orEmpty()
                        )
                    }
                    return
                }
                // Modern entityBatchUpdate commentEntityPayload
                node.optJSONObject("commentEntityPayload")?.let { payload ->
                    val props = payload.optJSONObject("properties")
                    val author = payload.optJSONObject("author")
                    val toolbar = payload.optJSONObject("toolbar")
                    val text = props?.optJSONObject("content")?.optString("content").orEmpty()
                    if (text.isNotBlank()) {
                        out += CommentItem(
                            id = props?.optString("commentId").orEmpty().ifBlank { "${out.size}" },
                            authorName = author?.optString("displayName").orEmpty().ifBlank { "Viewer" },
                            authorAvatarUrl = author?.optString("avatarThumbnailUrl").orEmpty(),
                            publishedText = props?.optString("publishedTime").orEmpty(),
                            text = text,
                            likeCountText = toolbar?.optString("likeCountNotliked").orEmpty().ifBlank { "0" },
                            replyCountText = toolbar?.optString("replyCount").orEmpty(),
                            heartByCreator = toolbar?.optString("heartActiveTooltip")?.isNotBlank() == true
                        )
                    }
                    return
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    collectCommentsRecursive(node.opt(keys.next()), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) collectCommentsRecursive(node.opt(i), out)
            }
        }
    }

    private fun findLikeLabel(prim: JSONObject): String? {
        val raw = prim.toString()
        val match = Regex("\"title\":\"([0-9.,]+[KMB]?)\"").find(raw)
        if (match != null) return match.groupValues[1]
        val alt = Regex("\"accessibilityLabel\":\"like this video along with ([0-9,]+) other").find(raw)
        return alt?.groupValues?.getOrNull(1)
    }

    private fun extractChannelIdFromRuns(obj: JSONObject?): String {
        val runs = obj?.optJSONArray("runs") ?: return ""
        for (i in 0 until runs.length()) {
            val bid = runs.optJSONObject(i)
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
            if (!bid.isNullOrBlank()) return bid
        }
        return ""
    }

    private fun extractText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText")
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun bestThumb(obj: JSONObject?): String {
        val arr = obj?.optJSONArray("thumbnails") ?: return ""
        var url = ""
        for (i in 0 until arr.length()) {
            val candidate = arr.optJSONObject(i)?.optString("url").orEmpty()
            if (candidate.isNotBlank()) url = candidate
        }
        return normalizeUrl(url)
    }

    private fun bestThumbFromSources(obj: JSONObject?): String {
        val arr = obj?.optJSONArray("sources") ?: return ""
        var url = ""
        for (i in 0 until arr.length()) {
            val candidate = arr.optJSONObject(i)?.optString("url").orEmpty()
            if (candidate.isNotBlank()) url = candidate
        }
        return normalizeUrl(url)
    }

    private fun normalizeUrl(url: String): String = when {
        url.startsWith("//") -> "https:$url"
        else -> url
    }

    private fun parseDurationMs(text: String): Long {
        if (text.isBlank() || !text.contains(":")) return 0L
        val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun formatViews(count: Long): String = when {
        count >= 1_000_000_000 -> "%.1fB views".format(count / 1_000_000_000.0)
        count >= 1_000_000 -> "%.1fM views".format(count / 1_000_000.0)
        count >= 1_000 -> "%.1fK views".format(count / 1_000.0)
        else -> "$count views"
    }
}
