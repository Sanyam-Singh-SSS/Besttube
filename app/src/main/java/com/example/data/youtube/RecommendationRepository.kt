package com.example.data.youtube

import com.example.data.model.ChannelDetails
import com.example.data.model.CommentItem
import com.example.data.model.DislikeStats
import com.example.data.model.HomeCategory
import com.example.data.model.SearchResults
import com.example.data.model.SearchTypeFilter
import com.example.data.model.SponsorSegment
import com.example.data.model.StreamBundle
import com.example.data.model.SubscriptionDoc
import com.example.data.model.VideoItem
import com.example.data.model.WatchHistoryDoc
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class RecommendationRepository(
    val innerTube: InnerTubeClient,
    private val enrichment: EnrichmentClient,
    val sessionStore: YouTubeSessionStore
) {
    suspend fun loadHomeFeed(
        category: HomeCategory,
        subscriptions: List<SubscriptionDoc>,
        history: List<WatchHistoryDoc>
    ): List<VideoItem> = coroutineScope {
        when (category) {
            HomeCategory.SUBSCRIPTIONS -> {
                if (subscriptions.isEmpty()) return@coroutineScope emptyList()
                loadSubscriptionFeed(subscriptions)
            }
            HomeCategory.FOR_YOU -> {
                // If user linked native YouTube WebView session, prioritize authenticated InnerTube Home feed
                val homeDeferred = async { innerTube.fetchHomeFeed(useAuthenticatedSession = true) }

                // Also blend personalized recommendations from recent watch history & subscriptions
                val subSeeds = subscriptions.take(3).map { sub ->
                    async {
                        runCatching { innerTube.fetchChannelDetails(sub.channelId)?.videos?.take(3).orEmpty() }
                            .getOrDefault(emptyList())
                    }
                }
                val historySeed = history.firstOrNull()?.let { recent ->
                    async {
                        runCatching { innerTube.searchVideos("${recent.channelName} ${recent.title.take(32)}").videos.take(6) }
                            .getOrDefault(emptyList())
                    }
                }

                val baseHome = homeDeferred.await()
                val subVideos = subSeeds.awaitAll().flatten()
                val histRelated = historySeed?.await().orEmpty()

                val watchedIds = history.take(15).map { it.videoId }.toSet()
                val interleaved = buildList {
                    if (sessionStore.connected.value) {
                        addAll(baseHome)
                        addAll(subVideos)
                        addAll(histRelated)
                    } else {
                        // Interleave personalized seeds with live InnerTube discovery
                        val maxLen = maxOf(baseHome.size, subVideos.size, histRelated.size)
                        for (i in 0 until maxLen) {
                            subVideos.getOrNull(i)?.let(::add)
                            histRelated.getOrNull(i)?.let(::add)
                            baseHome.getOrNull(i)?.let(::add)
                        }
                    }
                }.distinctBy { it.videoId }

                // Lightly demote very recently watched videos so Home stays fresh
                val fresh = interleaved.filterNot { it.videoId in watchedIds }
                val seen = interleaved.filter { it.videoId in watchedIds }
                (fresh + seen).take(40)
            }
            HomeCategory.TRENDING -> innerTube.fetchExploreTrending()
            else -> innerTube.searchVideos(category.querySeed, null).videos
        }
    }

    suspend fun loadSubscriptionFeed(subscriptions: List<SubscriptionDoc>): List<VideoItem> = coroutineScope {
        if (subscriptions.isEmpty()) return@coroutineScope emptyList()
        subscriptions.take(10).map { sub ->
            async {
                runCatching {
                    innerTube.fetchChannelDetails(sub.channelId)?.videos?.take(5).orEmpty()
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten().distinctBy { it.videoId }
    }

    suspend fun loadShorts(): List<VideoItem> = innerTube.fetchShortsFeed()

    suspend fun search(query: String, filter: SearchTypeFilter): SearchResults =
        innerTube.searchVideos(query, filter.spParam)

    suspend fun suggestions(query: String): List<String> = innerTube.fetchSuggestions(query)

    suspend fun loadChannel(channelId: String): ChannelDetails? = innerTube.fetchChannelDetails(channelId)

    suspend fun loadStreamBundle(videoId: String): StreamBundle? = innerTube.fetchStreamBundle(videoId)

    suspend fun loadComments(videoId: String): List<CommentItem> = innerTube.fetchComments(videoId)

    suspend fun loadSponsorSegments(videoId: String): List<SponsorSegment> = enrichment.fetchSponsorSegments(videoId)

    suspend fun loadDislikeStats(videoId: String): DislikeStats? = enrichment.fetchDislikeStats(videoId)
}
