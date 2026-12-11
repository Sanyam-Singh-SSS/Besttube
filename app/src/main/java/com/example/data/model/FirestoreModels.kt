package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

enum class SponsorAction(val label: String) {
    AUTO_SKIP("Auto-skip"),
    PROMPT("Manual prompt"),
    HIGHLIGHT("Seekbar only"),
    OFF("Off");

    companion object {
        fun fromRaw(raw: String?): SponsorAction =
            entries.firstOrNull { it.name == raw } ?: AUTO_SKIP
    }
}

enum class VideoQualityPref(val label: String) {
    AUTO("AUTO"),
    Q1080("1080p"),
    Q720("720p"),
    Q480("480p"),
    Q360("360p");

    companion object {
        fun fromLabel(raw: String?): VideoQualityPref =
            entries.firstOrNull { it.label == raw } ?: AUTO
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "PulseTube User",
    val photoUrl: String? = null,
    val themeMode: String = ThemeMode.DARK.name,
    val dynamicColor: Boolean = true,
    val amoledBlack: Boolean = false,
    val defaultQuality: String = "AUTO",
    val defaultSpeed: Double = 1.0,
    val backgroundPlayback: Boolean = true,
    val autoPip: Boolean = true,
    val captionsEnabled: Boolean = false,
    val sponsorBlockEnabled: Boolean = true,
    val sponsorAction: String = SponsorAction.AUTO_SKIP.name,
    val introAction: String = SponsorAction.PROMPT.name,
    val outroAction: String = SponsorAction.HIGHLIGHT.name,
    val selfPromoAction: String = SponsorAction.AUTO_SKIP.name,
    val interactionAction: String = SponsorAction.HIGHLIGHT.name,
    val returnDislikeEnabled: Boolean = true,
    val autoPlayNext: Boolean = true,
    val showShortsTab: Boolean = true,
    val swipeGesturesEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedThemeMode(): ThemeMode = ThemeMode.fromRaw(themeMode)
    fun actionForCategory(category: String): SponsorAction = when (category) {
        "sponsor" -> SponsorAction.fromRaw(sponsorAction)
        "intro" -> SponsorAction.fromRaw(introAction)
        "outro" -> SponsorAction.fromRaw(outroAction)
        "selfpromo" -> SponsorAction.fromRaw(selfPromoAction)
        "interaction" -> SponsorAction.fromRaw(interactionAction)
        else -> SponsorAction.HIGHLIGHT
    }
}

@Keep
@IgnoreExtraProperties
data class SubscriptionDoc(
    @DocumentId val id: String = "",
    val channelId: String = "",
    val channelTitle: String = "",
    val channelHandle: String? = null,
    val avatarUrl: String? = null,
    val subscriberText: String? = null,
    @ServerTimestamp val subscribedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WatchHistoryDoc(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val title: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val channelAvatarUrl: String? = null,
    val thumbnailUrl: String = "",
    val durationText: String = "",
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val viewsText: String? = null,
    val shortVideo: Boolean = false,
    @ServerTimestamp val watchedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlaylistDoc(
    @DocumentId val id: String = "",
    val title: String = "",
    val description: String? = null,
    val systemList: Boolean = false,
    val thumbnailUrl: String? = null,
    val itemCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlaylistVideoDoc(
    @DocumentId val id: String = "",
    val videoId: String = "",
    val title: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val thumbnailUrl: String = "",
    val durationText: String = "",
    val durationMs: Long = 0L,
    @ServerTimestamp val addedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SearchHistoryDoc(
    @DocumentId val id: String = "",
    val query: String = "",
    @ServerTimestamp val searchedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
