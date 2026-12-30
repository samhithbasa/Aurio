package com.samhith.aurio.ui.player

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberUpdatedState
import com.samhith.aurio.ui.theme.ClayOnPrimary
import com.samhith.aurio.ui.theme.ClayAccentText
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.samhith.aurio.data.download.DownloadManager
import com.samhith.aurio.data.download.DownloadStatus
import com.samhith.aurio.data.music.SongItem
import com.samhith.aurio.data.player.AudioPlayerManager
import com.samhith.aurio.data.player.RepeatMode
import com.samhith.aurio.data.settings.AppSettingsManager
import com.samhith.aurio.ui.auth.aurioGlow
import androidx.compose.material.icons.filled.Vibration
import com.samhith.aurio.ui.dialogs.EqualizerDialog
import com.samhith.aurio.ui.dialogs.LyricsSheet
import com.samhith.aurio.ui.dialogs.MusicHapticsDialog
import com.samhith.aurio.ui.dialogs.QueueBottomSheet
import com.samhith.aurio.ui.dialogs.SleepTimerDialog
import com.samhith.aurio.ui.dialogs.SongActionDialog
import com.samhith.aurio.ui.library.AddToPlaylistSheet
import androidx.compose.ui.draw.shadow
import com.samhith.aurio.ui.theme.ClayBackground
import com.samhith.aurio.ui.theme.ClayLabel
import com.samhith.aurio.ui.theme.ClayPrimary
import com.samhith.aurio.ui.theme.ClaySurface
import com.samhith.aurio.ui.theme.ClayInset
import com.samhith.aurio.ui.theme.ClaySecondaryLabel
import com.samhith.aurio.ui.theme.ClayPrimaryGradient
import com.samhith.aurio.ui.theme.ClayLilac
import com.samhith.aurio.ui.theme.appleGlassCard
import com.samhith.aurio.ui.theme.appleGlassCircle
import com.samhith.aurio.ui.theme.appleGlassPill
import com.samhith.aurio.ui.theme.AppleGlassCardGradient
import com.samhith.aurio.ui.theme.AppleGlassPillGradient
import com.samhith.aurio.data.player.SpatialMode
import com.samhith.aurio.ui.dialogs.SpatialAudioDialog
import com.samhith.aurio.ui.components.HighQualityArtwork
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

/**
 * Full-screen music player layout matching the user's reference design.
 * Features large ambient glow album artwork, reactive scrubbable seek slider,
 * Shuffle, Repeat modes, Previous, Next, Play/Pause, Share, Download,
 * Interactive Queue Sheet with drag-to-reorder, Sleep Timer dialog, and Equalizer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    playerManager: AudioPlayerManager,
    onCollapse: () -> Unit,
    onOpenVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onCollapse)
    val context = LocalContext.current

    val currentSong by playerManager.currentSong.collectAsState()
    val isPlaying by playerManager.isPlaying.collectAsState()
    val isBuffering by playerManager.isBuffering.collectAsState()
    val playbackPositionMs by playerManager.playbackPositionMs.collectAsState()
    val durationMs by playerManager.durationMs.collectAsState()
    val isShuffleEnabled by playerManager.isShuffleEnabled.collectAsState()
    val repeatMode by playerManager.repeatMode.collectAsState()
    val playingFrom by playerManager.playingFrom.collectAsState()
    val queue by playerManager.queue.collectAsState()
    val currentIndex by playerManager.currentIndex.collectAsState()
    val likedSongIds by playerManager.likedSongIds.collectAsState()
    val sleepTimerMinutes by playerManager.sleepTimerMinutes.collectAsState()
    val isUnlimitedQueue by playerManager.isUnlimitedQueueEnabled.collectAsState()

    val downloadManager = remember { DownloadManager.getInstance() }
    val settingsManager = remember { AppSettingsManager.getInstance(context) }
    val downloadStates by downloadManager.downloadStates.collectAsState()
    val downloadedSongs by downloadManager.downloadedSongs.collectAsState()

    val currentDownloadState = currentSong?.let { downloadStates[it.id] }
    val isDownloaded = currentSong?.let { song ->
        downloadedSongs.any { it.id == song.id } || currentDownloadState?.status == DownloadStatus.COMPLETED
    } ?: false
    val isDownloading = currentDownloadState?.status == DownloadStatus.DOWNLOADING || currentDownloadState?.status == DownloadStatus.ENQUEUED

    val isLiked = currentSong?.let { likedSongIds.contains(it.id) } ?: false
    val isHapticsEnabled by playerManager.musicHapticsManager.isEnabled.collectAsState()
    val isBeatActive by playerManager.musicHapticsManager.isBeatActive.collectAsState()

    val spatialAudioManager = remember { playerManager.spatialAudioManager }
    val spatialMode by spatialAudioManager.mode.collectAsState()

    // Modals & BottomSheets State
    var showSpatialDialog by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showEqualizerDialog by remember { mutableStateOf(false) }
    var showHapticsDialog by remember { mutableStateOf(false) }
    var showSongOptionsDialog by remember { mutableStateOf(false) }
    var songForPlaylistSheet by remember { mutableStateOf<SongItem?>(null) }


    // Scrubber drag state
    var isDraggingSlider by remember { mutableStateOf(false) }
    var dragProgress by remember { mutableFloatStateOf(0f) }

    val currentFraction = remember(playbackPositionMs, durationMs, isDraggingSlider, dragProgress) {
        if (isDraggingSlider) {
            dragProgress
        } else if (durationMs > 0) {
            (playbackPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else 0f
    }

    // Glow pulse transition
    val infiniteTransition = rememberInfiniteTransition(label = "artwork_glow")
    val glowIntensity by infiniteTransition.animateFloat(
        initialValue = if (isPlaying) 0.35f else 0.15f,
        targetValue = if (isPlaying) 0.55f else 0.15f,
        animationSpec = infiniteRepeatable(tween(2000), AnimRepeatMode.Reverse),
        label = "glow_alpha"
    )

    fun formatTime(ms: Long): String {
        val totalSeconds = (ms / 1000).coerceAtLeast(0)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format("%d:%02d", minutes, seconds)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { /* Intercept all touches on empty spaces to prevent background clicks */ }
            )
    ) {
        // --- APPLE MUSIC DYNAMIC LIVING BACKDROP ---
        // 1. Oversized dynamic blurred artwork
        if (currentSong != null && currentSong!!.thumbnailUrl.isNotBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(currentSong!!.thumbnailUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .scale(1.4f)
                    .blur(72.dp),
                contentScale = ContentScale.Crop
            )
        }

        // 2. Animated chromatic glass blooms mesh
        val infiniteMesh = rememberInfiniteTransition(label = "player_ambient_mesh")
        val meshAngle by infiniteMesh.animateFloat(
            initialValue = 0f, targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(26000, easing = LinearEasing), AnimRepeatMode.Restart),
            label = "mesh_angle"
        )
        Canvas(modifier = Modifier.fillMaxSize()) {
            val rad = Math.toRadians(meshAngle.toDouble())
            val c1 = Offset(
                (size.width * 0.30f + cos(rad) * size.width * 0.22f).toFloat(),
                (size.height * 0.28f + sin(rad) * size.height * 0.16f).toFloat()
            )
            val c2 = Offset(
                (size.width * 0.70f - cos(rad * 0.85) * size.width * 0.24f).toFloat(),
                (size.height * 0.68f - sin(rad * 0.85) * size.height * 0.18f).toFloat()
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ClayPrimary.copy(alpha = 0.40f), Color.Transparent),
                    center = c1,
                    radius = size.width * 0.80f
                ),
                radius = size.width * 0.80f,
                center = c1
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ClayLilac.copy(alpha = 0.35f), Color.Transparent),
                    center = c2,
                    radius = size.width * 0.85f
                ),
                radius = size.width * 0.85f,
                center = c2
            )
        }

        // 3. Apple Frosted Glass Scrim with subtle specular shimmer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xB8FFFFFF),
                            Color(0xA8FAF8FC),
                            Color(0xCCEAE6F4)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Top Bar Navigation & Context
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Collapse Button (Down Chevron)
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .appleGlassCircle(elevation = 2.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onCollapse
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Collapse Player",
                        tint = ClayLabel,
                        modifier = Modifier.size(28.dp)
                    )
                }

                // Playing From Header
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "PLAYING FROM",
                        color = ClaySecondaryLabel,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        fontFamily = FontFamily.SansSerif
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = playingFrom,
                        color = ClayLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.SansSerif
                    )
                }

                // Share Button
                Box(
                        modifier = Modifier
                            .size(40.dp)
                            .appleGlassCircle(elevation = 2.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    currentSong?.let { song ->
                                        val sendIntent = Intent().apply {
                                            action = Intent.ACTION_SEND
                                            putExtra(Intent.EXTRA_TEXT, "Listening to ${song.title} by ${song.artist} on Aurio Music \uD83C\uDFB5")
                                            type = "text/plain"
                                        }
                                        context.startActivity(Intent.createChooser(sendIntent, "Share Song"))
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share",
                            tint = ClayLabel,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. 3D Holographic Album Artwork with Parallax Tilt, Vinyl Extrusion & Specular Sheen
            val artSwipeOffset = remember { Animatable(0f) }
            val artLift = remember { Animatable(0f) }
            var artTouch by remember { mutableStateOf<Offset?>(null) }
            val artSwipeScope = rememberCoroutineScope()
            val artSwipeThreshold = with(LocalDensity.current) { 80.dp.toPx() }
            val currentOnOpenVideo by rememberUpdatedState(onOpenVideo)

            // Sideways: next or previous song. Up: the video of this song.
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .aspectRatio(1f)
                    .pointerInput(Unit) {
                        var isSideways: Boolean? = null
                        var total = Offset.Zero
                        fun letGo() {
                            artTouch = null
                            artSwipeScope.launch { artLift.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
                        }
                        detectDragGestures(
                            onDragStart = {
                                isSideways = null
                                total = Offset.Zero
                            },
                            onDragEnd = {
                                val sideways = isSideways == true
                                if (!sideways && total.y <= -artSwipeThreshold) currentOnOpenVideo()
                                letGo()
                                artSwipeScope.launch {
                                    val width = size.width.toFloat()
                                    when {
                                        sideways && total.x <= -artSwipeThreshold -> {
                                            artSwipeOffset.animateTo(-width, tween(150))
                                            playerManager.playNext()
                                            artSwipeOffset.snapTo(width * 0.45f)
                                        }

                                        sideways && total.x >= artSwipeThreshold -> {
                                            artSwipeOffset.animateTo(width, tween(150))
                                            playerManager.playPrevious(forcePreviousTrack = true)
                                            artSwipeOffset.snapTo(-width * 0.45f)
                                        }
                                    }
                                    artSwipeOffset.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                }
                            },
                            onDragCancel = {
                                letGo()
                                artSwipeScope.launch { artSwipeOffset.animateTo(0f, spring()) }
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                total += amount
                                // The very first step can be empty, so the direction waits for a real move
                                if (total == Offset.Zero) return@detectDragGestures
                                val sideways = isSideways ?: (abs(total.x) > abs(total.y)).also { isSideways = it }
                                artTouch = Offset(
                                    (change.position.x / size.width * 2f - 1f).coerceIn(-1f, 1f),
                                    (change.position.y / size.height * 2f - 1f).coerceIn(-1f, 1f)
                                )
                                artSwipeScope.launch {
                                    if (sideways) artSwipeOffset.snapTo(artSwipeOffset.value + amount.x)
                                    else artLift.snapTo((artLift.value + amount.y).coerceAtMost(0f))
                                }
                            }
                        )
                    }
                    .graphicsLayer { translationY = artLift.value * 0.6f },
                contentAlignment = Alignment.Center
            ) {
                com.samhith.aurio.ui.components.Holographic3DArtworkCard(
                    artworkUrl = currentSong?.thumbnailUrl,
                    title = currentSong?.title,
                    isPlaying = isPlaying,
                    swipeOffset = artSwipeOffset.value,
                    touch = artTouch,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = currentSong != null, onClick = onOpenVideo)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowUp, null, tint = ClayAccentText, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Swipe up for the video", color = ClayAccentText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            // 3. Track Title, Artist, & Like Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentSong?.title ?: "Feel Every Beat",
                        color = ClayLabel,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = currentSong?.artist?.ifBlank { currentSong?.album?.ifBlank { "Aurio Music" } } ?: "Aurio Music",
                        color = ClaySecondaryLabel,
                        fontSize = 15.sp,
                        fontFamily = FontFamily.SansSerif,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Everything else for this song: play next, add to a playlist, share
                IconButton(
                    onClick = { showSongOptionsDialog = true },
                    enabled = currentSong != null,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "More options",
                        tint = ClaySecondaryLabel,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Heart / Like Button
                IconButton(
                    onClick = { currentSong?.let { playerManager.toggleLikeSong(it) } },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Like Song",
                        tint = if (isLiked) ClayAccentText else ClaySecondaryLabel,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // 4. Scrubbable Progress Bar & Timestamps
            Column(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = currentFraction,
                    onValueChange = {
                        isDraggingSlider = true
                        dragProgress = it
                    },
                    onValueChangeFinished = {
                        if (durationMs > 0) {
                            val targetMs = (dragProgress * durationMs).toLong()
                            playerManager.seekTo(targetMs)
                        }
                        isDraggingSlider = false
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = ClayPrimary,
                        activeTrackColor = ClayPrimary,
                        inactiveTrackColor = ClayInset
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val displayedPos = if (isDraggingSlider) (dragProgress * durationMs).toLong() else playbackPositionMs
                    Text(
                        text = formatTime(displayedPos),
                        color = ClaySecondaryLabel,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.SansSerif
                    )
                    Text(
                        text = formatTime(durationMs),
                        color = ClaySecondaryLabel,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.SansSerif
                    )
                }
            }

            // 5. Main Playback Controls: Shuffle, Previous, Play/Pause, Next, Repeat
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Shuffle Button
                IconButton(
                    onClick = { playerManager.toggleShuffle() },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (isShuffleEnabled) ClayAccentText else ClaySecondaryLabel,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Previous Button
                IconButton(
                    onClick = { playerManager.playPrevious() },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Previous",
                        tint = ClayLabel,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // Large Liquid Glass Play/Pause Button
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .shadow(
                            elevation = 10.dp,
                            shape = CircleShape,
                            spotColor = ClayPrimary.copy(alpha = 0.50f),
                            ambientColor = Color(0x18000000)
                        )
                        .clip(CircleShape)
                        .background(ClayPrimaryGradient)
                        .border(
                            width = 1.4.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.95f),
                                    Color.White.copy(alpha = 0.35f),
                                    Color(0x30000000)
                                )
                            ),
                            shape = CircleShape
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { playerManager.togglePlayPause() }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    // Top specular shine
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(37.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.50f),
                                        Color.White.copy(alpha = 0.12f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    if (isBuffering) {
                        CircularProgressIndicator(
                            color = ClayOnPrimary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(32.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = ClayOnPrimary,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                }

                // Next Button
                IconButton(
                    onClick = { playerManager.playNext() },
                    modifier = Modifier.size(52.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Next",
                        tint = ClayLabel,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // Repeat Mode Button
                IconButton(
                    onClick = { playerManager.toggleRepeat() },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        contentDescription = "Repeat",
                        tint = if (repeatMode != RepeatMode.OFF) ClayAccentText else ClaySecondaryLabel,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // 6. Lyrics Clickable Pill
            Box(
                modifier = Modifier
                    .appleGlassPill(elevation = 2.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showLyricsSheet = true }
                    )
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lyrics,
                        contentDescription = null,
                        tint = ClayOnPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Lyrics",
                        color = ClayOnPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = 0.4.sp
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "Show Lyrics",
                        tint = ClayOnPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }


            // 7. Spatial Audio: its own card, so the tool row below keeps its six actions
            SpatialAudioCard(
                spatialAudioManager = spatialAudioManager,
                onOpenSettings = { showSpatialDialog = true }
            )

            Spacer(modifier = Modifier.height(10.dp))

            // 8. Apple Frosted Glass Bottom Tool Container (Queue, Sleep, EQ, Haptics, Save, Auto)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .appleGlassCard(
                        cornerRadius = 24.dp,
                        elevation = 8.dp,
                        gradient = AppleGlassCardGradient,
                        strokeWidth = 1.dp
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Action 1: Queue
                    BottomToolButton(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        label = "Queue",
                        badge = "${queue.size}",
                        onClick = { showQueueSheet = true }
                    )

                    // Action 2: Sleep
                    BottomToolButton(
                        icon = Icons.Default.Bedtime,
                        label = "Sleep",
                        isActive = sleepTimerMinutes != null,
                        badge = if (sleepTimerMinutes != null && sleepTimerMinutes != -1) "${sleepTimerMinutes}m" else null,
                        onClick = { showSleepDialog = true }
                    )

                    // Action 3: EQ
                    BottomToolButton(
                        icon = Icons.Default.Tune,
                        label = "EQ",
                        onClick = { showEqualizerDialog = true }
                    )

                    // Action 4: Haptics (Beat Vibration)
                    BottomToolButton(
                        icon = Icons.Default.Vibration,
                        label = "Haptics",
                        isActive = isHapticsEnabled,
                        badge = if (isHapticsEnabled && isBeatActive && isPlaying) "●" else null,
                        onClick = { showHapticsDialog = true }
                    )

                    // Action 5: Download / Offline
                    DownloadToolButton(
                        isDownloaded = isDownloaded,
                        isDownloading = isDownloading,
                        progress = currentDownloadState?.progress ?: 0f,
                        onClick = {
                            currentSong?.let { song ->
                                if (!isDownloaded && !isDownloading) {
                                    downloadManager.downloadSong(song)
                                }
                            }
                        }
                    )

                    // Action 6: Unlimited Queue (Auto)
                    BottomToolButton(
                        icon = Icons.Default.AllInclusive,
                        label = "Auto",
                        isActive = isUnlimitedQueue,
                        onClick = {
                            playerManager.toggleUnlimitedQueue()
                        }
                    )
                }
            }
        }

        // --- BOTTOM SHEETS & DIALOGS ---

        if (showSpatialDialog) {
            SpatialAudioDialog(
                spatialAudioManager = spatialAudioManager,
                onDismiss = { showSpatialDialog = false }
            )
        }

        if (showLyricsSheet) {
            LyricsSheet(
                song = currentSong,
                playbackPositionMs = playbackPositionMs,
                onSeekTo = { posMs ->
                    playerManager.seekTo(posMs)
                },
                onDismiss = { showLyricsSheet = false }
            )
        }

        if (showQueueSheet) {
            QueueBottomSheet(
                currentSong = currentSong,
                queue = queue,
                currentIndex = currentIndex,
                isPlaying = isPlaying,
                isShuffleEnabled = isShuffleEnabled,
                onDismiss = { showQueueSheet = false },
                onSongClick = { index ->
                    playerManager.jumpToQueueIndex(index)
                },
                onRemoveSong = { index ->
                    playerManager.removeFromQueue(index)
                },
                onReorder = { from, to ->
                    playerManager.reorderQueue(from, to)
                },
                onToggleShuffle = {
                    playerManager.toggleShuffle()
                }
            )
        }

        if (showSleepDialog) {
            SleepTimerDialog(
                currentMinutes = sleepTimerMinutes,
                onDismiss = { showSleepDialog = false },
                onSetTimer = { mins ->
                    playerManager.setSleepTimer(mins)
                },
                onCancelTimer = {
                    playerManager.cancelSleepTimer()
                }
            )
        }

        if (showEqualizerDialog) {
            EqualizerDialog(
                equalizerManager = playerManager.equalizerManager,
                onDismiss = { showEqualizerDialog = false }
            )
        }

        if (showHapticsDialog) {
            MusicHapticsDialog(
                musicHapticsManager = playerManager.musicHapticsManager,
                isPlaying = isPlaying,
                onDismiss = { showHapticsDialog = false }
            )
        }

        // Snapshot the song at the moment the dialog opens, so its action lambdas act on a
        // stable value rather than re-reading the live `currentSong` state at click-time —
        // otherwise if playback stops/changes while this dialog is open, tapping any action
        // (Add to Queue, Share, etc.) would null-assert-crash.
        val dialogSong = currentSong
        if (showSongOptionsDialog && dialogSong != null) {
            SongActionDialog(
                song = dialogSong,
                isLiked = isLiked,
                onDismiss = { showSongOptionsDialog = false },
                onAddToQueue = { playerManager.addToQueue(dialogSong) },
                onPlayNext = { playerManager.playNextInQueue(dialogSong) },
                onToggleLike = { playerManager.toggleLikeSong(dialogSong) },
                onAddToPlaylist = { songForPlaylistSheet = dialogSong },
                onShare = {
                    val sendIntent = Intent().apply {
                        action = Intent.ACTION_SEND
                        putExtra(Intent.EXTRA_TEXT, "Listening to ${dialogSong.title} by ${dialogSong.artist} on Aurio Music 🎵")
                        type = "text/plain"
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share Song"))
                },
                onPlayNow = { playerManager.playSong(dialogSong) }
            )
        }

        // --- ADD TO PLAYLIST SHEET ---
        songForPlaylistSheet?.let { song ->
            AddToPlaylistSheet(
                song = song,
                onDismiss = { songForPlaylistSheet = null }
            )
        }
    }
}

/**
 * Download action with a real progress ring.
 *
 * While a song downloads the ring fills with the actual percentage, and falls back to a spinning
 * ring when the server does not report a file size.
 */
@Composable
private fun DownloadToolButton(
    isDownloaded: Boolean,
    isDownloading: Boolean,
    progress: Float,
    onClick: () -> Unit
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "DownloadProgress"
    )

    // A gentle pop when the download lands
    val savedScale by animateFloatAsState(
        targetValue = if (isDownloaded) 1f else 0.8f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "DownloadSavedScale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isDownloading) {
                if (progress > 0.01f) {
                    CircularProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier.size(28.dp),
                        color = ClayPrimary,
                        trackColor = ClayInset,
                        strokeWidth = 2.5.dp,
                        strokeCap = StrokeCap.Round
                    )
                } else {
                    // Size unknown: keep it moving so it never looks stalled
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = ClayPrimary,
                        trackColor = ClayInset,
                        strokeWidth = 2.5.dp,
                        strokeCap = StrokeCap.Round
                    )
                }
            }

            Icon(
                imageVector = if (isDownloaded) Icons.Default.CheckCircle else Icons.Default.Download,
                contentDescription = "Download",
                tint = if (isDownloaded || isDownloading) ClayAccentText else ClaySecondaryLabel,
                modifier = Modifier
                    .size(if (isDownloading) 14.dp else 22.dp)
                    .scale(if (isDownloaded) savedScale else 1f)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = when {
                isDownloaded -> "Saved"
                isDownloading && progress > 0.01f -> "${(animatedProgress * 100).toInt()}%"
                isDownloading -> "Saving"
                else -> "Download"
            },
            color = if (isDownloaded || isDownloading) ClayAccentText else ClaySecondaryLabel,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.SansSerif,
            fontWeight = if (isDownloaded || isDownloading) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun BottomToolButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean = false,
    badge: String? = null,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) ClayAccentText else ClaySecondaryLabel,
                modifier = Modifier.size(22.dp)
            )
            if (!badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(ClayPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = badge,
                        color = ClayOnPrimary,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = if (isActive) ClayAccentText else ClaySecondaryLabel,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.SansSerif,
            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}