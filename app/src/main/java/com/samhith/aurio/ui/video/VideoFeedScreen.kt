package com.samhith.aurio.ui.video

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.samhith.aurio.data.music.InnertubeClient
import com.samhith.aurio.data.music.MusicRepository
import com.samhith.aurio.data.music.SongItem
import com.samhith.aurio.data.music.VideoFinder
import com.samhith.aurio.data.player.AudioPlayerManager
import com.samhith.aurio.ui.theme.ClayOnPrimary
import com.samhith.aurio.ui.theme.ClayPrimary
import com.samhith.aurio.ui.theme.ClayPrimaryLight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** One page of the feed. [isVideo] is true when the song's id already is a video. */
data class VideoEntry(val song: SongItem, val isVideo: Boolean = false)

private val Obsidian = Color(0xFF101115)
private val Pearl = Color(0xFFF4F2F8)
private val Silver = Color(0xFFB3AEC2)

/**
 * The video of the song that is playing, from its beginning. Swipe up for the next one:
 * first the songs that were already queued, then similar songs without an end.
 */
@Composable
fun VideoFeedScreen(
    start: List<VideoEntry>,
    playerManager: AudioPlayerManager,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(onClose)

    val entries = remember { mutableStateListOf<VideoEntry>().apply { addAll(start) } }
    // Videos found per page, best first. An empty list means there is none.
    val found = remember { mutableStateMapOf<Int, List<String>>() }
    var choice by remember { mutableIntStateOf(0) }
    var isExtending by remember { mutableStateOf(false) }
    var isShown by remember { mutableStateOf(false) }

    val pager = rememberPagerState { entries.size }
    val player = remember {
        VideoPlayerView(context).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val activity = context as? Activity
    fun turn(landscape: Boolean) {
        activity?.requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }
    BackHandler { if (isLandscape) turn(false) else close() }

    // The song waits while a video plays, and carries on afterwards
    var resumeSong by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        resumeSong = playerManager.isPlaying.value
        if (resumeSong) playerManager.pause()
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            player.release()
            if (resumeSong) playerManager.resume()
        }
    }
    // Someone started a song by voice or from the notification: the video makes room
    val songPlaying by playerManager.isPlaying.collectAsState()
    LaunchedEffect(songPlaying) { if (songPlaying) player.pause() }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Light clock and battery on the dark page
    DisposableEffect(Unit) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        val before = bars?.isAppearanceLightStatusBars ?: true
        bars?.isAppearanceLightStatusBars = false
        onDispose { bars?.isAppearanceLightStatusBars = before }
    }

    DisposableEffect(isLandscape) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (isLandscape) {
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    suspend fun find(page: Int) {
        val entry = entries.getOrNull(page) ?: return
        if (found[page] != null) return
        val others = VideoFinder.find(entry.song)
        found[page] = if (entry.isVideo) (listOf(entry.song.id) + others).distinct() else others
    }

    suspend fun extend() {
        if (isExtending) return
        isExtending = true
        try {
            val last = entries.lastIndex
            val seed = (last downTo 0).firstNotNullOfOrNull { found[it]?.firstOrNull() }
            val known = entries.map { songKey(it.song) }.toMutableSet()
            val similar = seed?.let { InnertubeClient.getInstance().getYoutubeNextRadio(it) }.orEmpty()
                .filter { songKey(it) !in known }
                .ifEmpty {
                    MusicRepository.getInstance().getSimilarAndTasteTracks(
                        entries.random().song, limit = 15, excludeIds = entries.map { it.song.id }.toSet()
                    )
                }
            entries.addAll(similar.filter { known.add(songKey(it)) }.map { VideoEntry(it) })
        } finally {
            isExtending = false
        }
    }

    // While a finger drags the video, the page it started on stays the current one
    var swipeFrom by remember { mutableStateOf<Int?>(null) }
    val page = swipeFrom ?: pager.settledPage
    LaunchedEffect(page) {
        choice = 0
        isShown = false
        player.stop()
        // An own video is known at once; its spare ones are looked up behind it
        entries.getOrNull(page)?.let { if (it.isVideo && found[page] == null) player.play(it.song.id) }
        launch { find(page); find(page + 1); if (page + 5 > entries.size) extend(); find(page + 1); find(page + 2) }
    }
    val videoId = found[page]?.getOrNull(choice)
    LaunchedEffect(page, videoId) {
        val id = videoId ?: return@LaunchedEffect
        if (!(entries[page].isVideo && choice == 0)) player.play(id)
        // Show the player even when autoplay is held back, so its own play button can be used
        delay(4000)
        isShown = true
    }
    // Nothing to see here: go on by itself, except on the song the listener asked for
    val hasNoVideo = found[page]?.let { choice >= it.size } == true
    LaunchedEffect(page, hasNoVideo) {
        if (hasNoVideo && page > 0 && page < entries.lastIndex) {
            delay(1200)
            pager.animateScrollToPage(page + 1)
        }
    }

    player.onState = { state ->
        when (state) {
            VideoPlayerView.State.PLAYING -> isShown = true
            VideoPlayerView.State.ENDED -> if (page < entries.lastIndex) scope.launch { pager.animateScrollToPage(page + 1) }
            else -> {}
        }
    }
    player.onUnavailable = { id ->
        val now = found[page]?.getOrNull(choice)
        if (now == null || id.isBlank() || id == now) {
            isShown = false
            choice++
        }
    }

    // Swipes that begin on the video
    var pulledDown by remember { mutableFloatStateOf(0f) }
    val closeDistance = with(density) { 90.dp.toPx() }
    player.onSwipe = { dy ->
        if (swipeFrom == null) swipeFrom = pager.settledPage
        val used = pager.dispatchRawDelta(-dy)
        if (pager.currentPage == 0 && abs(used) < 0.5f && dy > 0) pulledDown += dy
    }
    player.onSwipeEnd = { velocity ->
        val from = swipeFrom ?: pager.settledPage
        if (pulledDown > closeDistance && !isLandscape) {
            close()
        } else {
            val moved = pager.currentPage + pager.currentPageOffsetFraction - from
            val step = when {
                moved > 0.2f || (moved > 0.03f && velocity < -700f) -> 1
                moved < -0.2f || (moved < -0.03f && velocity > 700f) -> -1
                else -> 0
            }
            val goal = (from + step).coerceIn(0, entries.lastIndex.coerceAtLeast(0))
            scope.launch {
                try {
                    pager.animateScrollToPage(goal)
                } finally {
                    swipeFrom = null
                }
            }
        }
        pulledDown = 0f
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(Obsidian)) {
        val videoHeight = if (isLandscape) maxHeight else maxWidth * 9f / 16f
        val videoTop = if (isLandscape) 0.dp else (maxHeight - videoHeight) * 0.36f
        val fullHeight = maxHeight

        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = 0.2f)
        ) { index ->
            val entry = entries[index]
            val none = found[index]?.let { it.isEmpty() || (index == page && choice >= it.size) } == true
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(y = videoTop)
                        .fillMaxWidth()
                        .height(videoHeight)
                        .background(Color.Black)
                ) {
                    AsyncImage(
                        model = entry.song.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.45f,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (none) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("No video to show for this song", color = Pearl, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            found[index]?.firstOrNull()?.let { id ->
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    "Open in YouTube",
                                    color = ClayPrimaryLight,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { VideoPlayerView.openInYouTube(context, id) }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    } else {
                        CircularProgressIndicator(color = ClayPrimaryLight, strokeWidth = 2.5.dp, modifier = Modifier.size(34.dp))
                    }
                }

                if (!isLandscape) {
                    VideoDetails(
                        song = entry.song,
                        playerManager = playerManager,
                        onFullScreen = { turn(true) },
                        onListen = {
                            resumeSong = false
                            playerManager.playSong(entry.song, source = "Videos")
                            close()
                        },
                        modifier = Modifier.offset(y = videoTop + videoHeight)
                    )
                    if (index < entries.lastIndex || isExtending) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 14.dp)
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, null, tint = Silver, modifier = Modifier.size(22.dp))
                            Text(
                                text = entries.getOrNull(index + 1)?.let { "Next: ${it.song.title}" } ?: "Finding more videos",
                                color = Silver,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 40.dp)
                            )
                        }
                    }
                }
            }
        }

        // One player for all pages. It rides along with the page it belongs to.
        val shown by animateFloatAsState(if (isShown) 1f else 0f, label = "video_shown")
        AndroidView(
            factory = { player },
            modifier = Modifier
                .offset(y = videoTop)
                .then(if (isLandscape) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                .graphicsLayer {
                    alpha = shown
                    translationY = (page - pager.currentPage - pager.currentPageOffsetFraction) * fullHeight.toPx()
                }
        )

        if (!isLandscape) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(start = 20.dp, top = 10.dp)
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable { close() }
            ) {
                Icon(Icons.Default.KeyboardArrowDown, "Close video", tint = Pearl, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun VideoDetails(
    song: SongItem,
    playerManager: AudioPlayerManager,
    onFullScreen: () -> Unit,
    onListen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val likedIds by playerManager.likedSongIds.collectAsState()
    val isLiked = song.id in likedIds
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp)) {
        Text(song.title, color = Pearl, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(modifier = Modifier.height(4.dp))
        Text(song.artist, color = Silver, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(modifier = Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeedButton("Full screen", Icons.Default.Fullscreen, isMain = true, onClick = onFullScreen)
            FeedButton(
                if (isLiked) "Liked" else "Like",
                if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                onClick = { playerManager.toggleLikeSong(song) }
            )
            FeedButton("Song only", Icons.Default.MusicNote, onClick = onListen)
        }
    }
}

@Composable
private fun FeedButton(label: String, icon: ImageVector, isMain: Boolean = false, onClick: () -> Unit) {
    val ink = if (isMain) ClayOnPrimary else Pearl
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (isMain) ClayPrimary else Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp)
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(18.dp))
        Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun songKey(song: SongItem) = VideoFinder.plainTitle(song.title).lowercase()
