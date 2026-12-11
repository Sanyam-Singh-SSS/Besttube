package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.ChannelDetails
import com.example.data.model.SubscriptionDoc
import com.example.data.model.UiState
import com.example.data.model.VideoItem
import com.example.ui.components.CompactVideoRow
import com.example.ui.components.ExpressiveVideoCard
import com.example.ui.components.VideoCardSkeleton
import com.example.viewmodel.SubscriptionsUiState

@Composable
fun SubscriptionsScreen(
    subscriptionsState: UiState<List<SubscriptionDoc>>,
    subsUiState: SubscriptionsUiState,
    bottomPadding: Dp,
    onSelectChannelFilter: (List<SubscriptionDoc>, String?) -> Unit,
    onOpenChannel: (String) -> Unit,
    onVideoClick: (VideoItem) -> Unit,
    onWatchLaterClick: (VideoItem) -> Unit,
    onSavePlaylistClick: (VideoItem) -> Unit,
    onSearchClick: () -> Unit
) {
    val subscriptions = (subscriptionsState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(subscriptions.map { it.channelId }) {
        if (subscriptions.isNotEmpty() && subsUiState.feedVideos.isEmpty() && !subsUiState.isLoadingFeed) {
            onSelectChannelFilter(subscriptions, subsUiState.selectedChannelId)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Subscriptions",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = { onSelectChannelFilter(subscriptions, subsUiState.selectedChannelId) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh subscriptions")
                }
                IconButton(
                    onClick = onSearchClick,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "Find channels")
                }
            }
        }

        when (subscriptionsState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            is UiState.Error -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = subscriptionsState.message,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                }
            }

            is UiState.Success -> {
                if (subscriptions.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(72.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Subscriptions,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Your channels, synced in the cloud",
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Search for your favorite creators and tap Subscribe. Their newest uploads will appear right here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = onSearchClick,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.testTag("subs_discover_button")
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Discover Channels")
                            }
                        }
                    }
                } else {
                    // Horizontal Channel Avatar Strip
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(bottom = 10.dp)
                    ) {
                        item(key = "all_channels") {
                            val selected = subsUiState.selectedChannelId == null
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(64.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onSelectChannelFilter(subscriptions, null) }
                                    .padding(vertical = 4.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "All",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${subscriptions.size} ch",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }

                        items(subscriptions, key = { it.channelId }) { sub ->
                            val selected = subsUiState.selectedChannelId == sub.channelId
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(68.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (selected) {
                                            onOpenChannel(sub.channelId)
                                        } else {
                                            onSelectChannelFilter(subscriptions, sub.channelId)
                                        }
                                    }
                                    .padding(vertical = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .border(
                                            width = if (selected) 2.5.dp else 0.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .padding(2.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (!sub.avatarUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = sub.avatarUrl,
                                            contentDescription = sub.channelTitle,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = sub.channelTitle.take(1).uppercase(),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = sub.channelTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (subsUiState.selectedChannelId != null) {
                        val currentSub = subscriptions.firstOrNull { it.channelId == subsUiState.selectedChannelId }
                        if (currentSub != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = currentSub.channelTitle,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                FilledTonalButton(
                                    onClick = { onOpenChannel(currentSub.channelId) },
                                    shape = RoundedCornerShape(18.dp)
                                ) {
                                    Text("View Channel")
                                }
                            }
                        }
                    }

                    if (subsUiState.isLoadingFeed) {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomPadding + 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(4) { VideoCardSkeleton() }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomPadding + 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(subsUiState.feedVideos, key = { it.videoId }) { video ->
                                ExpressiveVideoCard(
                                    video = video,
                                    onClick = { onVideoClick(video) },
                                    onChannelClick = { onOpenChannel(video.channelId) },
                                    onWatchLaterClick = { onWatchLaterClick(video) },
                                    onSavePlaylistClick = { onSavePlaylistClick(video) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ChannelScreenOverlay(
    channelState: UiState<ChannelDetails>,
    subscribedChannelIds: Set<String>,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onToggleSubscribe: (ChannelDetails) -> Unit,
    onVideoClick: (VideoItem) -> Unit
) {
    BackHandler(onBack = onBack)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = (channelState as? UiState.Success)?.data?.title ?: "Channel",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when (channelState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(channelState.message, color = MaterialTheme.colorScheme.error)
                    }
                }
                is UiState.Success -> {
                    val details = channelState.data
                    val isSub = details.channelId in subscribedChannelIds
                    var selectedTab by remember { mutableIntStateOf(0) }

                    LazyColumn(
                        contentPadding = PaddingValues(bottom = bottomPadding + 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (details.bannerUrl.isNotBlank()) {
                            item {
                                AsyncImage(
                                    model = details.bannerUrl,
                                    contentDescription = "${details.title} banner",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp)
                                        .padding(horizontal = 16.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(68.dp)
                                ) {
                                    if (details.avatarUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = details.avatarUrl,
                                            contentDescription = details.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = details.title.take(1).uppercase(),
                                                style = MaterialTheme.typography.headlineSmall
                                            )
                                        }
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = details.title,
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                    val subMeta = listOf(details.handle, details.subscriberText)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                    if (subMeta.isNotBlank()) {
                                        Text(
                                            text = subMeta,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = { onToggleSubscribe(details) },
                                shape = RoundedCornerShape(24.dp),
                                colors = if (isSub) {
                                    ButtonDefaults.filledTonalButtonColors()
                                } else {
                                    ButtonDefaults.buttonColors()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .height(48.dp)
                                    .testTag("channel_subscribe_button")
                            ) {
                                if (isSub) {
                                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (isSub) "Subscribed" else "Subscribe")
                            }
                        }

                        item {
                            TabRow(selectedTabIndex = selectedTab) {
                                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Videos") })
                                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Shorts") })
                                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("About") })
                            }
                        }

                        when (selectedTab) {
                            0 -> {
                                items(details.videos, key = { it.videoId }) { video ->
                                    CompactVideoRow(
                                        video = video,
                                        onClick = { onVideoClick(video) },
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                            1 -> {
                                if (details.shorts.isEmpty()) {
                                    item {
                                        Text(
                                            text = "No Shorts listed in this channel's recent uploads.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(24.dp)
                                        )
                                    }
                                } else {
                                    items(details.shorts, key = { it.videoId }) { video ->
                                        CompactVideoRow(
                                            video = video,
                                            onClick = { onVideoClick(video) },
                                            modifier = Modifier.padding(horizontal = 16.dp)
                                        )
                                    }
                                }
                            }
                            2 -> {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(20.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                    ) {
                                        Text(
                                            text = details.description.ifBlank { "No channel description available." },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
