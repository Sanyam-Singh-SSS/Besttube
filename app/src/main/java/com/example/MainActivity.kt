package com.example

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.CloudSyncRepository
import com.example.data.firebase.signOutUser
import com.example.data.local.LocalOnlyRepository
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VideoItem
import com.example.player.PlayerController
import com.example.player.PlayerSheetMode
import com.example.ui.player.PlayerOverlay
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChannelScreenOverlay
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SaveToPlaylistSheet
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreenOverlay
import com.example.ui.screens.ShortsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.theme.PulseTubeTheme
import com.example.viewmodel.PulseTubeViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PulseTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Rounded.Home, Icons.Outlined.Home),
    SHORTS("shorts", "Shorts", Icons.Rounded.Whatshot, Icons.Outlined.Whatshot),
    SUBSCRIPTIONS("subscriptions", "Subs", Icons.Rounded.Subscriptions, Icons.Outlined.Subscriptions),
    SEARCH("search", "Search", Icons.Rounded.Search, Icons.Outlined.Search),
    LIBRARY("library", "Library", Icons.Rounded.VideoLibrary, Icons.Outlined.VideoLibrary)
}

class MainActivity : ComponentActivity() {

    private val _isInPipMode = MutableStateFlow(false)
    val isInPipMode: StateFlow<Boolean> = _isInPipMode.asStateFlow()

    @Volatile
    private var activePlayerController: PlayerController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PulseTubeRoot(
                isInPipFlow = isInPipMode,
                onRegisterPlayerController = { activePlayerController = it },
                onEnterPip = { enterPipNow() }
            )
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (activePlayerController?.shouldEnterAutoPip() == true) {
            enterPipNow()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _isInPipMode.value = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        if (!isInPictureInPictureMode) {
            activePlayerController?.onAppMovedToBackground()
        }
    }

    private fun enterPipNow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        ) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }
}

@Composable
private fun PulseTubeRoot(
    isInPipFlow: StateFlow<Boolean>,
    onRegisterPlayerController: (PlayerController?) -> Unit,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val modePrefs = remember(context) {
        context.applicationContext.getSharedPreferences("pulsetube_app_mode", Context.MODE_PRIVATE)
    }
    val isFirebaseReady = remember(context) { FirebaseApp.getApps(context).isNotEmpty() }
    var useLocalOnly by remember { mutableStateOf(modePrefs.getBoolean("local_only_mode", false)) }
    var currentUser by remember {
        mutableStateOf(if (isFirebaseReady) Firebase.auth.currentUser else null)
    }

    if (isFirebaseReady) {
        DisposableEffect(Unit) {
            val listener = FirebaseAuth.AuthStateListener { auth ->
                currentUser = auth.currentUser
            }
            Firebase.auth.addAuthStateListener(listener)
            onDispose { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

    val user = currentUser
    when {
        user != null -> {
            key("cloud_${user.uid}") {
                PulseTubeAuthenticatedShell(
                    currentUserId = user.uid,
                    userDisplayName = user.displayName,
                    userPhotoUrl = user.photoUrl?.toString(),
                    isCloudSynced = true,
                    isInPipFlow = isInPipFlow,
                    onRegisterPlayerController = onRegisterPlayerController,
                    onEnterPip = onEnterPip,
                    onExitLocalMode = {}
                )
            }
        }
        useLocalOnly -> {
            key("local_device") {
                PulseTubeAuthenticatedShell(
                    currentUserId = "local_device",
                    userDisplayName = "PulseTube Local",
                    userPhotoUrl = null,
                    isCloudSynced = false,
                    isInPipFlow = isInPipFlow,
                    onRegisterPlayerController = onRegisterPlayerController,
                    onEnterPip = onEnterPip,
                    onExitLocalMode = {
                        modePrefs.edit().putBoolean("local_only_mode", false).apply()
                        useLocalOnly = false
                    }
                )
            }
        }
        else -> {
            LaunchedEffect(Unit) { onRegisterPlayerController(null) }
            PulseTubeTheme {
                AuthScreen(
                    isGoogleAuthAvailable = isFirebaseReady,
                    onAuthSuccess = {
                        if (isFirebaseReady) {
                            currentUser = Firebase.auth.currentUser
                        }
                    },
                    onContinueLocal = {
                        modePrefs.edit().putBoolean("local_only_mode", true).apply()
                        useLocalOnly = true
                    }
                )
            }
        }
    }
}

@Composable
private fun PulseTubeAuthenticatedShell(
    currentUserId: String,
    userDisplayName: String?,
    userPhotoUrl: String?,
    isCloudSynced: Boolean,
    isInPipFlow: StateFlow<Boolean>,
    onRegisterPlayerController: (PlayerController?) -> Unit,
    onEnterPip: () -> Unit,
    onExitLocalMode: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: PulseTubeViewModel = viewModel(
        key = "${if (isCloudSynced) "cloud" else "local"}_$currentUserId",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repo = if (isCloudSynced) {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    CloudSyncRepository(FirebaseFirestore.getInstance(databaseId))
                } else {
                    LocalOnlyRepository(app.applicationContext)
                }
                PulseTubeViewModel(
                    appContext = app.applicationContext,
                    cloudRepo = repo,
                    currentUserId = currentUserId,
                    userDisplayName = userDisplayName,
                    userPhotoUrl = userPhotoUrl
                )
            }
        }
    )

    DisposableEffect(vm) {
        onRegisterPlayerController(vm.playerController)
        onDispose { onRegisterPlayerController(null) }
    }

    // Request Android 13+ notification permission gracefully for background media controls
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val profileUi by vm.profileState.collectAsStateWithLifecycle()
    val profile = (profileUi as? UiState.Success)?.data ?: UserProfile(
        id = currentUserId,
        userId = currentUserId,
        displayName = userDisplayName ?: "PulseTube User",
        photoUrl = userPhotoUrl
    )

    val homeState by vm.homeState.collectAsStateWithLifecycle()
    val shortsState by vm.shortsState.collectAsStateWithLifecycle()
    val subscriptionsState by vm.subscriptionsState.collectAsStateWithLifecycle()
    val subsUiState by vm.subsUiState.collectAsStateWithLifecycle()
    val historyState by vm.watchHistoryState.collectAsStateWithLifecycle()
    val playlistsState by vm.playlistsState.collectAsStateWithLifecycle()
    val selectedPlaylistId by vm.selectedPlaylistId.collectAsStateWithLifecycle()
    val selectedPlaylistItemsState by vm.selectedPlaylistItems.collectAsStateWithLifecycle()
    val searchState by vm.searchState.collectAsStateWithLifecycle()
    val searchHistoryState by vm.searchHistoryState.collectAsStateWithLifecycle()
    val activeChannelState by vm.activeChannelState.collectAsStateWithLifecycle()
    val playerState by vm.playerController.state.collectAsStateWithLifecycle()
    val likedIds by vm.likedVideoIds.collectAsStateWithLifecycle()
    val watchLaterIds by vm.watchLaterIds.collectAsStateWithLifecycle()
    val youTubeConnected by vm.youTubeSessionConnected.collectAsStateWithLifecycle()
    val isInPipMode by isInPipFlow.collectAsStateWithLifecycle()

    val subscribedChannelIds = remember(subscriptionsState) {
        (subscriptionsState as? UiState.Success)?.data?.map { it.channelId }?.toSet().orEmpty()
    }
    val historyList = (historyState as? UiState.Success)?.data.orEmpty()
    val playlistsList = (playlistsState as? UiState.Success)?.data.orEmpty()

    var currentTab by remember { mutableStateOf(PulseTab.HOME) }
    var showSettings by remember { mutableStateOf(false) }
    var playlistPickerVideo by remember { mutableStateOf<VideoItem?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(vm) {
        vm.toastMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Pause main player if switching to Shorts tab so audio streams never collide
    LaunchedEffect(currentTab) {
        if (currentTab == PulseTab.SHORTS) {
            vm.playerController.pauseForShorts()
        }
    }

    val visibleTabs = remember(profile.showShortsTab) {
        if (profile.showShortsTab) PulseTab.entries else PulseTab.entries.filterNot { it == PulseTab.SHORTS }
    }
    if (currentTab !in visibleTabs) {
        currentTab = PulseTab.HOME
    }

    PulseTubeTheme(
        themeMode = profile.resolvedThemeMode(),
        dynamicColor = profile.dynamicColor,
        amoledBlack = profile.amoledBlack
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 700.dp
            val miniBarReserve = if (playerState.sheetMode == PlayerSheetMode.MINI) 76.dp else 0.dp

            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!isInPipMode) {
                        Scaffold(
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            contentWindowInsets = WindowInsets.safeDrawing,
                            bottomBar = {
                                if (!useNavigationRail && playerState.sheetMode != PlayerSheetMode.FULLSCREEN) {
                                    NavigationBar(
                                        windowInsets = WindowInsets.navigationBars,
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                    ) {
                                        visibleTabs.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { currentTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = { Text(tab.label) },
                                                modifier = Modifier.testTag("nav_tab_${tab.route}")
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        top = if (currentTab == PulseTab.SHORTS) 0.dp else innerPadding.calculateTopPadding(),
                                        bottom = if (useNavigationRail) 0.dp else innerPadding.calculateBottomPadding()
                                    )
                            ) {
                                if (useNavigationRail && playerState.sheetMode != PlayerSheetMode.FULLSCREEN) {
                                    NavigationRail(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .windowInsetsPadding(WindowInsets.navigationBars)
                                    ) {
                                        visibleTabs.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { currentTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = { Text(tab.label) },
                                                modifier = Modifier.testTag("rail_tab_${tab.route}")
                                            )
                                        }
                                    }
                                }

                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    when (currentTab) {
                                        PulseTab.HOME -> HomeScreen(
                                            homeState = homeState,
                                            profile = profile,
                                            history = historyList,
                                            youTubeConnected = youTubeConnected,
                                            bottomPadding = miniBarReserve,
                                            onSelectCategory = vm::selectHomeCategory,
                                            onRefresh = vm::refreshHome,
                                            onVideoClick = { video, resumeMs -> vm.playerController.playVideo(video, resumeMs) },
                                            onChannelClick = vm::openChannel,
                                            onWatchLaterClick = vm::toggleWatchLater,
                                            onSavePlaylistClick = { playlistPickerVideo = it },
                                            onSearchClick = { currentTab = PulseTab.SEARCH },
                                            onSettingsClick = { showSettings = true }
                                        )

                                        PulseTab.SHORTS -> ShortsScreen(
                                            shortsState = shortsState,
                                            likedIds = likedIds,
                                            subscribedChannelIds = subscribedChannelIds,
                                            repository = vm.recommendationRepo,
                                            bottomPadding = miniBarReserve,
                                            isScreenActive = currentTab == PulseTab.SHORTS &&
                                                !showSettings &&
                                                activeChannelState == null &&
                                                playerState.sheetMode != PlayerSheetMode.EXPANDED &&
                                                playerState.sheetMode != PlayerSheetMode.FULLSCREEN,
                                            onRetry = { vm.loadShorts(forceReload = true) },
                                            onToggleLike = vm::toggleLikeVideo,
                                            onToggleSubscribe = { short ->
                                                vm.toggleSubscription(short.channelId, short.channelName, avatarUrl = short.channelAvatarUrl.ifBlank { null })
                                            },
                                            onOpenInFullPlayer = { short -> vm.playerController.playVideo(short, 0L) }
                                        )

                                        PulseTab.SUBSCRIPTIONS -> SubscriptionsScreen(
                                            subscriptionsState = subscriptionsState,
                                            subsUiState = subsUiState,
                                            bottomPadding = miniBarReserve,
                                            onSelectChannelFilter = vm::refreshSubscriptionsFeed,
                                            onOpenChannel = vm::openChannel,
                                            onVideoClick = { vm.playerController.playVideo(it, 0L) },
                                            onWatchLaterClick = vm::toggleWatchLater,
                                            onSavePlaylistClick = { playlistPickerVideo = it },
                                            onSearchClick = { currentTab = PulseTab.SEARCH }
                                        )

                                        PulseTab.SEARCH -> SearchScreen(
                                            searchState = searchState,
                                            searchHistoryState = searchHistoryState,
                                            subscribedChannelIds = subscribedChannelIds,
                                            bottomPadding = miniBarReserve,
                                            onQueryChange = vm::onSearchQueryChanged,
                                            onSubmitSearch = { vm.submitSearch(it) },
                                            onClearInput = vm::clearSearchInput,
                                            onSelectFilter = vm::selectSearchFilter,
                                            onDeleteHistoryItem = vm::deleteSearchHistoryItem,
                                            onClearAllHistory = vm::clearAllSearchHistory,
                                            onVideoClick = { vm.playerController.playVideo(it, 0L) },
                                            onChannelClick = vm::openChannel,
                                            onToggleSubscribeChannel = { ch ->
                                                vm.toggleSubscription(
                                                    channelId = ch.channelId,
                                                    channelTitle = ch.title,
                                                    channelHandle = ch.handle.ifBlank { null },
                                                    avatarUrl = ch.avatarUrl.ifBlank { null },
                                                    subscriberText = ch.subscriberText.ifBlank { null }
                                                )
                                            },
                                            onWatchLaterClick = vm::toggleWatchLater,
                                            onSavePlaylistClick = { playlistPickerVideo = it }
                                        )

                                        PulseTab.LIBRARY -> LibraryScreen(
                                            profile = profile,
                                            historyState = historyState,
                                            playlistsState = playlistsState,
                                            selectedPlaylistId = selectedPlaylistId,
                                            selectedPlaylistItemsState = selectedPlaylistItemsState,
                                            bottomPadding = miniBarReserve,
                                            onPlayVideo = { video, resumeMs -> vm.playerController.playVideo(video, resumeMs) },
                                            onRemoveHistoryItem = vm::removeHistoryItem,
                                            onClearHistory = vm::clearWatchHistory,
                                            onOpenPlaylist = vm::openPlaylist,
                                            onCreatePlaylist = vm::createPlaylist,
                                            onDeletePlaylist = vm::deletePlaylist,
                                            onRemoveFromPlaylist = vm::removeVideoFromPlaylist,
                                            onOpenSettings = { showSettings = true }
                                        )
                                    }
                                }
                            }
                        }

                        // Channel Screen Overlay
                        val chState = activeChannelState
                        if (chState != null) {
                            ChannelScreenOverlay(
                                channelState = chState,
                                subscribedChannelIds = subscribedChannelIds,
                                bottomPadding = miniBarReserve,
                                onBack = vm::closeChannel,
                                onToggleSubscribe = { details ->
                                    vm.toggleSubscription(
                                        channelId = details.channelId,
                                        channelTitle = details.title,
                                        channelHandle = details.handle.ifBlank { null },
                                        avatarUrl = details.avatarUrl.ifBlank { null },
                                        subscriberText = details.subscriberText.ifBlank { null }
                                    )
                                },
                                onVideoClick = { vm.playerController.playVideo(it, 0L) }
                            )
                        }

                        // Settings Screen Overlay
                        if (showSettings) {
                            SettingsScreenOverlay(
                                profile = profile,
                                isCloudSynced = isCloudSynced,
                                youTubeConnected = youTubeConnected,
                                bottomPadding = miniBarReserve,
                                onBack = { showSettings = false },
                                onUpdatePref = vm::updatePreference,
                                onSaveYouTubeCookies = vm::saveYouTubeSessionCookies,
                                onDisconnectYouTube = vm::disconnectYouTubeSession,
                                onSignOut = {
                                    vm.playerController.closePlayer()
                                    showSettings = false
                                    if (isCloudSynced) {
                                        signOutUser(credentialManager, scope)
                                    } else {
                                        onExitLocalMode()
                                    }
                                }
                            )
                        }
                    }

                    // Hoisted Morphing Player Overlay (Fullscreen / Expanded / Floating Mini-Player / PiP)
                    val activeVideoId = playerState.currentVideo?.videoId.orEmpty()
                    val activeChId = playerState.streamBundle?.channelId?.ifBlank { playerState.currentVideo?.channelId.orEmpty() }
                        ?: playerState.currentVideo?.channelId.orEmpty()

                    PlayerOverlay(
                        controller = vm.playerController,
                        state = playerState,
                        profile = profile,
                        isLiked = activeVideoId in likedIds,
                        isWatchLater = activeVideoId in watchLaterIds,
                        isSubscribed = activeChId.isNotBlank() && activeChId in subscribedChannelIds,
                        isInPipMode = isInPipMode,
                        miniBottomOffset = if (useNavigationRail) 16.dp else 88.dp,
                        onToggleLike = vm::toggleLikeVideo,
                        onToggleWatchLater = vm::toggleWatchLater,
                        onSavePlaylist = { playlistPickerVideo = it },
                        onToggleSubscribe = { chId, chName, avatar, subText ->
                            vm.toggleSubscription(chId, chName, avatarUrl = avatar, subscriberText = subText)
                        },
                        onOpenChannel = vm::openChannel,
                        onEnterPip = onEnterPip
                    )

                    // Save-to-Playlist Bottom Sheet
                    val targetVideo = playlistPickerVideo
                    if (targetVideo != null) {
                        SaveToPlaylistSheet(
                            video = targetVideo,
                            playlists = playlistsList,
                            onDismiss = { playlistPickerVideo = null },
                            onSelectPlaylist = { pl -> vm.addVideoToPlaylist(pl.id, pl.title, targetVideo) },
                            onCreateNewPlaylist = { title -> vm.createPlaylist(title) }
                        )
                    }
                }
            }
        }
    }
}
