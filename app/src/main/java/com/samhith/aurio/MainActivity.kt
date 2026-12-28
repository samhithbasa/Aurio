package com.samhith.aurio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

import com.samhith.aurio.data.auth.AuthRepository
import com.samhith.aurio.data.auth.UserAccount
import com.samhith.aurio.data.music.MusicRepository
import com.samhith.aurio.data.music.SearchCategory
import com.samhith.aurio.data.network.NetworkMonitor
import com.samhith.aurio.data.player.AudioPlayerManager
import com.samhith.aurio.data.player.AurioDynamicIslandOverlayManager
import com.samhith.aurio.ui.auth.AuthScreen

import com.samhith.aurio.ui.artists.ArtistDetailItem
import com.samhith.aurio.ui.artists.ArtistDetailScreen
import com.samhith.aurio.ui.artists.PopularArtistsSeeAllScreen
import com.samhith.aurio.ui.foryou.ForYouSeeAllScreen
import com.samhith.aurio.ui.home.HomeScreen
import com.samhith.aurio.ui.network.NoNetworkScreen
import com.samhith.aurio.ui.player.FullPlayerScreen
import com.samhith.aurio.ui.popular.PopularSeeAllScreen
import com.samhith.aurio.ui.recent.RecentlyPlayedSeeAllScreen
import com.samhith.aurio.ui.search.SearchSeeAllScreen
import com.samhith.aurio.ui.listentogether.ListenTogetherScreen
import com.samhith.aurio.ui.listentogether.PopularRoomsSeeAllScreen
import com.samhith.aurio.ui.listentogether.RoomScreen
import com.samhith.aurio.data.download.DownloadManager
import com.samhith.aurio.data.library.LibraryRepository
import com.samhith.aurio.data.room.Room
import com.samhith.aurio.data.room.RoomSessionManager
import com.samhith.aurio.data.settings.AppSettingsManager
import com.samhith.aurio.data.voice.VoiceAssistantManager
import com.samhith.aurio.ui.components.AurioBottomBanner
import com.samhith.aurio.ui.components.VoiceEnrollmentDialog
import com.samhith.aurio.ui.voice.VoiceBottomWaveOverlay
import com.samhith.aurio.ui.components.HomeTab
import com.samhith.aurio.ui.library.DownloadsScreen
import com.samhith.aurio.ui.library.LibraryScreen
import com.samhith.aurio.ui.library.LikedSongsScreen
import com.samhith.aurio.ui.library.PlaylistsSeeAllScreen
import com.samhith.aurio.ui.library.SpotifyImportDialog
import com.samhith.aurio.ui.profile.ProfileScreen
import com.samhith.aurio.ui.splash.SplashScreen
import com.samhith.aurio.ui.theme.AurioTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.samhith.aurio.ui.theme.AppleBackground
import com.samhith.aurio.ui.components.AppleAmbientGlassCanvas

enum class AppNavScreen {
    SPLASH,
    AUTH,
    HOME,
    FOR_YOU_SEE_ALL,
    RECENTLY_PLAYED_SEE_ALL,
    POPULAR_SEE_ALL,
    POPULAR_ARTISTS_SEE_ALL,
    ARTIST_DETAIL,
    SEARCH_SEE_ALL,
    LISTEN_TOGETHER,
    ROOM,
    POPULAR_ROOMS_SEE_ALL,
    LIBRARY,
    LIKED_SONGS,
    DOWNLOADS,
    PLAYLISTS_SEE_ALL,
    PROFILE
}

class MainActivity : ComponentActivity() {

    private val openFullPlayerRequest = kotlinx.coroutines.flow.MutableStateFlow(false)

    companion object {
        val pendingTargetScreen = kotlinx.coroutines.flow.MutableStateFlow<AppNavScreen?>(null)
        val pendingSearchQuery = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

        fun navigateTo(screen: AppNavScreen) {
            pendingTargetScreen.value = screen
        }

        fun triggerSearch(query: String) {
            pendingSearchQuery.value = query
        }
    }

    private fun handleNavigationIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("OPEN_FULL_PLAYER", false)) {
            openFullPlayerRequest.value = true
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        AurioDynamicIslandOverlayManager.getInstance(this).setAppInForeground(true)
    }

    override fun onPause() {
        super.onPause()
        try {
            AudioPlayerManager.getInstance(this).savePlaybackState()
        } catch (_: Exception) {}
    }

    override fun onStop() {
        super.onStop()
        try {
            AudioPlayerManager.getInstance(this).savePlaybackState()
        } catch (_: Exception) {}
        AurioDynamicIslandOverlayManager.getInstance(this).setAppInForeground(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            AudioPlayerManager.getInstance(this).savePlaybackState()
        } catch (_: Exception) {}
        AurioDynamicIslandOverlayManager.getInstance(this).setAppInForeground(false)
    }

    override fun onStart() {
        super.onStart()
        AurioDynamicIslandOverlayManager.getInstance(this).setAppInForeground(true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AurioDynamicIslandOverlayManager.getInstance(this).setAppInForeground(true)
        handleNavigationIntent(intent)
        // Light Apple theme: always dark status/navigation icons, even when the phone is in dark mode
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        setContent {
            AurioTheme {
                val context = LocalContext.current
                val authRepository = remember { AuthRepository.getInstance(context) }
                val networkMonitor = remember { NetworkMonitor.getInstance(context) }
                val playerManager = remember { AudioPlayerManager.getInstance(context) }
                val musicRepository = remember { MusicRepository.getInstance().apply { initialize(context) } }
                val libraryRepository = remember { LibraryRepository.getInstance().apply { initialize(context) } }
                val downloadManager = remember { DownloadManager.getInstance().apply { initialize(context) } }
                val settingsManager = remember { AppSettingsManager.getInstance(context) }
                val isHeyMeloEnabled by settingsManager.isHeyMeloEnabled.collectAsState()
                val hasCompletedVoiceEnrollment by settingsManager.hasCompletedVoiceEnrollment.collectAsState()
                var showVoiceEnrollmentDialog by remember { mutableStateOf(false) }

                // Dedicated microphone permission launcher for assistant setup
                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    if (isGranted) {
                        if (!hasCompletedVoiceEnrollment) {
                            showVoiceEnrollmentDialog = true
                        } else if (isHeyMeloEnabled) {
                            VoiceAssistantManager.getInstance(context).startListening()
                        }
                    }
                }

                // Fresh install or re-enrollment: Request mic permission first, then open 3-take setup
                LaunchedEffect(hasCompletedVoiceEnrollment) {
                    if (!hasCompletedVoiceEnrollment) {
                        val hasMicPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!hasMicPermission) {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            showVoiceEnrollmentDialog = true
                        }
                    }
                }

                LaunchedEffect(isHeyMeloEnabled) {
                    if (isHeyMeloEnabled && ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        VoiceAssistantManager.getInstance(context).startListening()
                    }
                }

                val isOnline by networkMonitor.isOnline.collectAsState()
                val scope = rememberCoroutineScope()

                // Request Notification Permission on Android 13+ (API 33+) for media playback
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { /* Granted or dismissed */ }

                fun checkNotificationPermission() {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                // Load Logo once
                val logoBitmap: ImageBitmap? = remember {
                    try {
                        context.assets.open("Aurio_Logo.png").use { inputStream ->
                            BitmapFactory.decodeStream(inputStream)?.asImageBitmap()
                        }
                    } catch (_: Exception) {
                        null
                    }
                }

                val isOpeningFromNotification = remember {
                    intent?.getBooleanExtra("OPEN_FULL_PLAYER", false) == true || openFullPlayerRequest.value
                }
                val currentUser by authRepository.currentUserFlow.collectAsState()

                var currentScreen by remember {
                    mutableStateOf(
                        if (isOpeningFromNotification && authRepository.currentUserFlow.value != null) {
                            AppNavScreen.HOME
                        } else {
                            AppNavScreen.SPLASH
                        }
                    )
                }

                var isFullPlayerVisible by remember {
                    mutableStateOf(isOpeningFromNotification && authRepository.currentUserFlow.value != null)
                }
                var selectedArtist by remember { mutableStateOf<ArtistDetailItem?>(null) }
                var previousArtistScreen by remember { mutableStateOf(AppNavScreen.POPULAR_ARTISTS_SEE_ALL) }
                var activeSearchQuery by remember { mutableStateOf("") }
                var activeSearchCategory by remember { mutableStateOf(SearchCategory.ALL) }
                var activeRoom by remember { mutableStateOf<Room?>(null) }
                var showSpotifyImportDialog by remember { mutableStateOf(false) }

                // Floating Bottom Banner notification state
                var bannerMessage by remember { mutableStateOf("") }
                var isBannerVisible by remember { mutableStateOf(false) }
                var bannerJob by remember { mutableStateOf<Job?>(null) }

                fun showBanner(message: String) {
                    bannerJob?.cancel()
                    bannerMessage = message
                    isBannerVisible = true
                    bannerJob = scope.launch {
                        delay(3500)
                        isBannerVisible = false
                    }
                }

                val intentTargetScreen by pendingTargetScreen.collectAsState()
                val intentSearchQuery by pendingSearchQuery.collectAsState()

                LaunchedEffect(intentTargetScreen) {
                    intentTargetScreen?.let { target ->
                        if (currentScreen != AppNavScreen.SPLASH && currentScreen != AppNavScreen.AUTH) {
                            currentScreen = target
                            pendingTargetScreen.value = null
                        }
                    }
                }

                LaunchedEffect(intentSearchQuery) {
                    intentSearchQuery?.let { query ->
                        activeSearchQuery = query
                        activeSearchCategory = SearchCategory.ALL
                        if (currentScreen != AppNavScreen.SPLASH && currentScreen != AppNavScreen.AUTH) {
                            currentScreen = AppNavScreen.SEARCH_SEE_ALL
                        }
                        pendingSearchQuery.value = null
                    }
                }

                val shouldOpenFullPlayer by openFullPlayerRequest.collectAsState()
                LaunchedEffect(shouldOpenFullPlayer) {
                    if (shouldOpenFullPlayer) {
                        if (authRepository.currentUserFlow.value != null) {
                            if (currentScreen == AppNavScreen.SPLASH) {
                                currentScreen = AppNavScreen.HOME
                            }
                            isFullPlayerVisible = true
                            openFullPlayerRequest.value = false
                        }
                    }
                }

                LaunchedEffect(currentUser) {
                    if (currentUser != null) {
                        checkNotificationPermission()
                    }
                }

                AppleAmbientGlassCanvas(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val isOfflineAllowed = currentScreen == AppNavScreen.SPLASH ||
                                currentScreen == AppNavScreen.LIBRARY ||
                                currentScreen == AppNavScreen.DOWNLOADS ||
                                currentScreen == AppNavScreen.LIKED_SONGS ||
                                currentScreen == AppNavScreen.PLAYLISTS_SEE_ALL ||
                                currentScreen == AppNavScreen.PROFILE

                        AnimatedContent(
                            targetState = if (!isOnline && !isOfflineAllowed) null else currentScreen,
                            transitionSpec = {
                                fadeIn(tween(400)) togetherWith fadeOut(tween(300))
                            },
                            label = "screen_navigation"
                        ) { screen ->
                            if (screen == null) {
                                // No Network Offline Screen
                                NoNetworkScreen(
                                    logoBitmap = logoBitmap,
                                    onRetryClick = {
                                        val connected = networkMonitor.checkIsOnline()
                                        if (!connected) {
                                            showBanner("Still offline. Please check your connection ⚠️")
                                        } else {
                                            showBanner("Back online! 🎵")
                                        }
                                    },
                                    onGoToLibraryClick = {
                                        currentScreen = AppNavScreen.LIBRARY
                                    }
                                )
                            } else {
                                when (screen) {
                                    AppNavScreen.SPLASH -> {
                                        SplashScreen(
                                            logoBitmap = logoBitmap,
                                            onSplashFinished = {
                                                val dest = pendingTargetScreen.value ?: AppNavScreen.HOME
                                                currentScreen = if (currentUser != null) {
                                                    if (openFullPlayerRequest.value) {
                                                        isFullPlayerVisible = true
                                                        openFullPlayerRequest.value = false
                                                    }
                                                    dest
                                                } else {
                                                    AppNavScreen.AUTH
                                                }
                                                pendingTargetScreen.value = null
                                            }
                                        )
                                    }
                                    AppNavScreen.AUTH -> {
                                        AuthScreen(
                                            logoBitmap = logoBitmap,
                                            onLoginSuccess = { _ ->
                                                showBanner("Welcome to Aurio 🎵")
                                                currentScreen = AppNavScreen.HOME
                                            },
                                            onGoogleLoginSuccess = { _ ->
                                                showBanner("Welcome to Aurio 🎵")
                                                currentScreen = AppNavScreen.HOME
                                            },
                                            onRegistrationSuccess = {
                                                showBanner("Registration successful! Welcome to Aurio 🎵")
                                            }
                                        )
                                    }
                                    AppNavScreen.HOME -> {
                                        HomeScreen(
                                            user = currentUser,
                                            logoBitmap = logoBitmap,
                                            onSignOutClick = {
                                                RoomSessionManager.getInstance().leaveRoom()
                                                activeRoom = null
                                                authRepository.logout()
                                                currentScreen = AppNavScreen.AUTH
                                            },
                                            onSeeAllClick = { section ->
                                                when {
                                                    section.startsWith("search") -> {
                                                        val payload = section.removePrefix("search:").trim()
                                                        if (payload.contains(":")) {
                                                            val parts = payload.split(":", limit = 2)
                                                            activeSearchCategory = try { SearchCategory.valueOf(parts[0]) } catch (_: Exception) { SearchCategory.ALL }
                                                            activeSearchQuery = parts[1]
                                                        } else {
                                                            activeSearchCategory = SearchCategory.ALL
                                                            activeSearchQuery = payload
                                                        }
                                                        currentScreen = AppNavScreen.SEARCH_SEE_ALL
                                                    }
                                                    section == "for_you" -> currentScreen = AppNavScreen.FOR_YOU_SEE_ALL
                                                    section == "recently_played" -> currentScreen = AppNavScreen.RECENTLY_PLAYED_SEE_ALL
                                                    section == "popular" -> currentScreen = AppNavScreen.POPULAR_SEE_ALL
                                                    section == "artists" -> currentScreen = AppNavScreen.POPULAR_ARTISTS_SEE_ALL
                                                    section == "liked_songs" -> currentScreen = AppNavScreen.LIKED_SONGS
                                                }
                                            },
                                            onArtistClick = { artistProfile ->
                                                selectedArtist = ArtistDetailItem(
                                                    name = artistProfile.name,
                                                    imageUrl = artistProfile.imageUrl,
                                                    genre = "Popular Artist",
                                                    monthlyListeners = "60M+"
                                                )
                                                previousArtistScreen = AppNavScreen.HOME
                                                currentScreen = AppNavScreen.ARTIST_DETAIL
                                            },
                                            onOpenFullPlayer = {
                                                isFullPlayerVisible = true
                                            },
                                            onListenTogetherClick = {
                                                val liveRoom = RoomSessionManager.getInstance().activeRoom.value
                                                if (liveRoom != null) {
                                                    activeRoom = liveRoom
                                                    currentScreen = AppNavScreen.ROOM
                                                } else {
                                                    currentScreen = AppNavScreen.LISTEN_TOGETHER
                                                }
                                            },
                                            onLibraryClick = {
                                                currentScreen = AppNavScreen.LIBRARY
                                            },
                                            onProfileClick = {
                                                currentScreen = AppNavScreen.PROFILE
                                            }
                                        )
                                    }
                                    AppNavScreen.FOR_YOU_SEE_ALL -> {
                                        ForYouSeeAllScreen(
                                            onBackClick = {
                                                currentScreen = AppNavScreen.HOME
                                            },
                                            onLikedSongsClick = {
                                                currentScreen = AppNavScreen.LIKED_SONGS
                                            },
                                            onOpenFullPlayer = {
                                                isFullPlayerVisible = true
                                            }
                                        )
                                    }
                                    AppNavScreen.RECENTLY_PLAYED_SEE_ALL -> {
                                        RecentlyPlayedSeeAllScreen(
                                            onBackClick = {
                                                currentScreen = AppNavScreen.HOME
                                            },
                                            onOpenFullPlayer = {
                                                isFullPlayerVisible = true
                                            }
                                        )
                                    }
                                    AppNavScreen.POPULAR_SEE_ALL -> {
                                        PopularSeeAllScreen(
                                            onBackClick = {
                                                currentScreen = AppNavScreen.HOME
                                            },
                                            onOpenFullPlayer = {
                                                isFullPlayerVisible = true
                                            }
                                        )
                                    }
                                    AppNavScreen.POPULAR_ARTISTS_SEE_ALL -> {
                                        PopularArtistsSeeAllScreen(
                                            onBackClick = {
                                                currentScreen = AppNavScreen.HOME
                                            },
                                            onArtistClick = { artist ->
                                                selectedArtist = artist
                                                previousArtistScreen = AppNavScreen.POPULAR_ARTISTS_SEE_ALL
                                                currentScreen = AppNavScreen.ARTIST_DETAIL
                                            },
                                            onOpenFullPlayer = {
                                                isFullPlayerVisible = true
                                            }
                                        )
                                    }
                                    AppNavScreen.ARTIST_DETAIL -> {
                                        selectedArtist?.let { artist ->
                                            ArtistDetailScreen(
                                                artist = artist,
                                                onBackClick = {
                                                    currentScreen = previousArtistScreen
                                                },
                                                onOpenFullPlayer = {
                                                    isFullPlayerVisible = true
                                                }
                                            )
                                        } ?: run {
                                            currentScreen = AppNavScreen.HOME
                                        }
                                    }
                                    AppNavScreen.SEARCH_SEE_ALL -> {
                                        SearchSeeAllScreen(
                                            initialQuery = activeSearchQuery,
                                            initialCategory = activeSearchCategory,
                                            onBackClick = {
                                                currentScreen = AppNavScreen.HOME
                                            },
                                            onArtistClick = { artist ->
                                                selectedArtist = artist
                                                previousArtistScreen = AppNavScreen.SEARCH_SEE_ALL
                                                currentScreen = AppNavScreen.ARTIST_DETAIL
                                            },
                                            onOpenFullPlayer = {
                                                isFullPlayerVisible = true
                                            }
                                        )
                                    }
                                    AppNavScreen.LISTEN_TOGETHER -> {
                                        ListenTogetherScreen(
                                            onBackClick = { currentScreen = AppNavScreen.HOME },
                                            onRoomClick = { room ->
                                                activeRoom = room
                                                currentScreen = AppNavScreen.ROOM
                                            },
                                            onCreateRoom = { room ->
                                                activeRoom = room
                                                currentScreen = AppNavScreen.ROOM
                                            },
                                            onSeeAllPopularRooms = {
                                                currentScreen = AppNavScreen.POPULAR_ROOMS_SEE_ALL
                                            },
                                            onHomeClick = { currentScreen = AppNavScreen.HOME },
                                            onLibraryClick = { currentScreen = AppNavScreen.LIBRARY },
                                            onProfileClick = { currentScreen = AppNavScreen.PROFILE },
                                            onOpenFullPlayer = { isFullPlayerVisible = true }
                                        )
                                    }
                                    AppNavScreen.ROOM -> {
                                        val liveSessionRoom by RoomSessionManager.getInstance().activeRoom.collectAsState()
                                        val displayRoom = liveSessionRoom ?: activeRoom
                                        if (displayRoom != null) {
                                            RoomScreen(
                                                room = displayRoom,
                                                onBackClick = { currentScreen = AppNavScreen.LISTEN_TOGETHER },
                                                onHomeClick = { currentScreen = AppNavScreen.HOME },
                                                onLibraryClick = { currentScreen = AppNavScreen.LIBRARY },
                                                onProfileClick = { currentScreen = AppNavScreen.PROFILE },
                                                onOpenFullPlayer = { isFullPlayerVisible = true }
                                            )
                                        } else {
                                            currentScreen = AppNavScreen.LISTEN_TOGETHER
                                        }
                                    }
                                    AppNavScreen.POPULAR_ROOMS_SEE_ALL -> {
                                        PopularRoomsSeeAllScreen(
                                            onBackClick = { currentScreen = AppNavScreen.LISTEN_TOGETHER },
                                            onRoomClick = { room ->
                                                activeRoom = room
                                                currentScreen = AppNavScreen.ROOM
                                            },
                                            onHomeClick = { currentScreen = AppNavScreen.HOME },
                                            onLibraryClick = { currentScreen = AppNavScreen.LIBRARY },
                                            onOpenFullPlayer = { isFullPlayerVisible = true }
                                        )
                                    }
                                    AppNavScreen.LIBRARY -> {
                                        LibraryScreen(
                                            onLikedSongsClick = { currentScreen = AppNavScreen.LIKED_SONGS },
                                            onDownloadsClick = { currentScreen = AppNavScreen.DOWNLOADS },
                                            onPlaylistsSeeAllClick = { currentScreen = AppNavScreen.PLAYLISTS_SEE_ALL },
                                            onHomeClick = { currentScreen = AppNavScreen.HOME },
                                            onListenTogetherClick = {
                                                val liveRoom = RoomSessionManager.getInstance().activeRoom.value
                                                if (liveRoom != null) {
                                                    activeRoom = liveRoom
                                                    currentScreen = AppNavScreen.ROOM
                                                } else {
                                                    currentScreen = AppNavScreen.LISTEN_TOGETHER
                                                }
                                            },
                                            onProfileClick = { currentScreen = AppNavScreen.PROFILE },
                                            onOpenFullPlayer = { isFullPlayerVisible = true },
                                            onArtistClick = { artistProfile ->
                                                selectedArtist = ArtistDetailItem(
                                                    name = artistProfile.name,
                                                    imageUrl = artistProfile.imageUrl,
                                                    genre = "Followed Artist",
                                                    monthlyListeners = "Popular Artist"
                                                )
                                                previousArtistScreen = AppNavScreen.LIBRARY
                                                currentScreen = AppNavScreen.ARTIST_DETAIL
                                            }
                                        )
                                    }
                                    AppNavScreen.LIKED_SONGS -> {
                                        LikedSongsScreen(
                                            onBackClick = { currentScreen = AppNavScreen.LIBRARY },
                                            onHomeClick = { currentScreen = AppNavScreen.HOME },
                                            onListenTogetherClick = {
                                                val liveRoom = RoomSessionManager.getInstance().activeRoom.value
                                                if (liveRoom != null) {
                                                    activeRoom = liveRoom
                                                    currentScreen = AppNavScreen.ROOM
                                                } else {
                                                    currentScreen = AppNavScreen.LISTEN_TOGETHER
                                                }
                                            },
                                            onLibraryClick = { currentScreen = AppNavScreen.LIBRARY },
                                            onProfileClick = { currentScreen = AppNavScreen.PROFILE },
                                            onOpenFullPlayer = { isFullPlayerVisible = true }
                                        )
                                    }
                                    AppNavScreen.DOWNLOADS -> {
                                        DownloadsScreen(
                                            onBackClick = { currentScreen = AppNavScreen.LIBRARY },
                                            onHomeClick = { currentScreen = AppNavScreen.HOME },
                                            onListenTogetherClick = {
                                                val liveRoom = RoomSessionManager.getInstance().activeRoom.value
                                                if (liveRoom != null) {
                                                    activeRoom = liveRoom
                                                    currentScreen = AppNavScreen.ROOM
                                                } else {
                                                    currentScreen = AppNavScreen.LISTEN_TOGETHER
                                                }
                                            },
                                            onLibraryClick = { currentScreen = AppNavScreen.LIBRARY },
                                            onProfileClick = { currentScreen = AppNavScreen.PROFILE },
                                            onOpenFullPlayer = { isFullPlayerVisible = true }
                                        )
                                    }
                                    AppNavScreen.PLAYLISTS_SEE_ALL -> {
                                        PlaylistsSeeAllScreen(
                                            libraryRepository = libraryRepository,
                                            playerManager = playerManager,
                                            onBack = { currentScreen = AppNavScreen.LIBRARY },
                                            onNavigateTab = { tab ->
                                                when (tab) {
                                                    HomeTab.HOME -> currentScreen = AppNavScreen.HOME
                                                    HomeTab.LIBRARY -> currentScreen = AppNavScreen.LIBRARY
                                                    HomeTab.PROFILE -> currentScreen = AppNavScreen.PROFILE
                                                    HomeTab.LISTEN_TOGETHER -> {
                                                        val liveRoom = RoomSessionManager.getInstance().activeRoom.value
                                                        if (liveRoom != null) {
                                                            activeRoom = liveRoom
                                                            currentScreen = AppNavScreen.ROOM
                                                        } else {
                                                            currentScreen = AppNavScreen.LISTEN_TOGETHER
                                                        }
                                                    }
                                                }
                                            },
                                            onOpenFullPlayer = { isFullPlayerVisible = true },
                                            onOpenSpotifyImport = { showSpotifyImportDialog = true }
                                        )
                                    }
                                    AppNavScreen.PROFILE -> {
                                        ProfileScreen(
                                            user = currentUser,
                                            onUserUpdated = { /* Handled reactively via currentUserFlow */ },
                                            onLikedSongsClick = { currentScreen = AppNavScreen.LIKED_SONGS },
                                            onPlaylistsClick = { currentScreen = AppNavScreen.PLAYLISTS_SEE_ALL },
                                            onFollowingArtistsClick = { currentScreen = AppNavScreen.POPULAR_ARTISTS_SEE_ALL },
                                            onDownloadsClick = { currentScreen = AppNavScreen.DOWNLOADS },
                                            onHomeClick = { currentScreen = AppNavScreen.HOME },
                                            onListenTogetherClick = {
                                                val liveRoom = RoomSessionManager.getInstance().activeRoom.value
                                                if (liveRoom != null) {
                                                    activeRoom = liveRoom
                                                    currentScreen = AppNavScreen.ROOM
                                                } else {
                                                    currentScreen = AppNavScreen.LISTEN_TOGETHER
                                                }
                                            },
                                            onLibraryClick = { currentScreen = AppNavScreen.LIBRARY },
                                            onOpenFullPlayer = { isFullPlayerVisible = true },
                                            onSignOutClick = {
                                                RoomSessionManager.getInstance().leaveRoom()
                                                activeRoom = null
                                                authRepository.logout()
                                                currentScreen = AppNavScreen.AUTH
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Spotify Import Global Dialog
                        if (showSpotifyImportDialog) {
                            SpotifyImportDialog(
                                onDismiss = { showSpotifyImportDialog = false },
                                onImport = { name, url ->
                                    showSpotifyImportDialog = false
                                    libraryRepository.importSpotifyPlaylist(name, url) { success ->
                                        if (success) {
                                            showBanner("Spotify playlist imported to Library! 🎵")
                                        } else {
                                            showBanner("Could not import playlist. Please try again.")
                                        }
                                    }
                                }
                            )
                        }

                        // Full Screen Music Player Overlay (Accessible from ANY screen on MiniPlayer click)
                        AnimatedVisibility(
                            visible = isFullPlayerVisible,
                            enter = slideInVertically(
                                initialOffsetY = { it },
                                animationSpec = tween(350)
                            ) + fadeIn(tween(250)),
                            exit = slideOutVertically(
                                targetOffsetY = { it },
                                animationSpec = tween(300)
                            ) + fadeOut(tween(200))
                        ) {
                            FullPlayerScreen(
                                playerManager = playerManager,
                                onCollapse = { isFullPlayerVisible = false }
                            )
                        }

                        // Floating Bottom Banner with Aurio Logo and confirmation text
                        AurioBottomBanner(
                            message = bannerMessage,
                            isVisible = isBannerVisible,
                            logoBitmap = logoBitmap,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )

                        // Ambient Bottom Breathing Wave (Edge-to-Edge, Zero Dialog Box)
                        VoiceBottomWaveOverlay(
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }

                    if (showVoiceEnrollmentDialog) {
                        VoiceEnrollmentDialog(
                            onDismiss = { showVoiceEnrollmentDialog = false },
                            onEnrollmentComplete = {
                                settingsManager.setVoiceEnrollmentCompleted(true)
                                settingsManager.setHeyMeloEnabled(true)
                                showVoiceEnrollmentDialog = false
                            }
                        )
                    }
                }
            }
        }
    }
}