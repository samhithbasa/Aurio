package com.samhith.aurio.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.samhith.aurio.ui.auth.aurioGlow
import com.samhith.aurio.ui.theme.ClayPrimary
import com.samhith.aurio.ui.theme.ClaySurface
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 3D Holographic Album Artwork Card with Parallax Tilt, Dynamic Specular Glass Sheen,
 * and Spinning Vinyl Disc Extrusion.
 *
 * Combines 3D perspective projection (rotationX, rotationY, cameraDistance) with physical
 * touch tilt and swipe inertia.
 */
@Composable
fun Holographic3DArtworkCard(
    artworkUrl: String?,
    title: String?,
    isPlaying: Boolean,
    swipeOffset: Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()

    // Touch tilt offsets (degrees)
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }

    // Vinyl spin angle
    val vinylInfinite = rememberInfiniteTransition(label = "vinyl_spin")
    val vinylRotation by vinylInfinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_rotation"
    )

    // Dynamic vinyl peek-out transition
    val vinylSlide = remember { Animatable(if (isPlaying) 38f else 0f) }
    LaunchedEffect(isPlaying) {
        vinylSlide.animateTo(
            targetValue = if (isPlaying) 38f else 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            )
        )
    }

    // Glow pulse intensity
    val glowInfinite = rememberInfiniteTransition(label = "3d_art_glow")
    val glowAlpha by glowInfinite.animateFloat(
        initialValue = if (isPlaying) 0.38f else 0.16f,
        targetValue = if (isPlaying) 0.62f else 0.16f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
        label = "glow_pulse"
    )

    val normalizedSwipe = (swipeOffset / 400f).coerceIn(-1.5f, 1.5f)
    val currentRotY = normalizedSwipe * 24f + tiltX.value
    val currentRotX = -tiltY.value + (if (isPlaying) 2f else 0f)
    val currentRotZ = normalizedSwipe * 6f

    Box(
        modifier = modifier
            .fillMaxWidth(0.92f)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        // --- 1. PHYSICAL 3D VINYL DISC (Layer Behind Sleeve) ---
        if (vinylSlide.value > 1f) {
            Box(
                modifier = Modifier
                    .fillMaxSize(0.92f)
                    .offset { IntOffset((vinylSlide.value * density).roundToInt(), 0) }
                    .graphicsLayer {
                        rotationY = currentRotY * 0.7f
                        rotationX = currentRotX * 0.7f
                        cameraDistance = 14f * density
                    }
                    .shadow(elevation = 16.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(Color(0xFF111113)),
                contentAlignment = Alignment.Center
            ) {
                // Vinyl grooves & specular sheen
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .rotate(if (isPlaying) vinylRotation else 0f)
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = size.minDimension / 2f

                    // Micro groove rings
                    for (i in 4..18) {
                        val r = maxR * (0.35f + (i / 19f) * 0.60f)
                        drawCircle(
                            color = Color.White.copy(alpha = if (i % 2 == 0) 0.05f else 0.02f),
                            radius = r,
                            center = center,
                            style = Stroke(width = 1.2f)
                        )
                    }

                    // Anisotropic light catch sheen
                    drawCircle(
                        brush = Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.20f to Color.White.copy(alpha = 0.14f),
                            0.25f to Color.Transparent,
                            0.50f to Color.Transparent,
                            0.70f to Color.White.copy(alpha = 0.14f),
                            0.75f to Color.Transparent,
                            1.0f to Color.Transparent,
                            center = center
                        ),
                        radius = maxR,
                        center = center
                    )

                    // Center label ring
                    drawCircle(
                        color = ClayPrimary.copy(alpha = 0.85f),
                        radius = maxR * 0.32f,
                        center = center
                    )
                    drawCircle(
                        color = Color(0xFF0A0A0C),
                        radius = maxR * 0.08f,
                        center = center
                    )
                }
            }
        }

        // --- 2. 3D SLEEVE / HOLOGRAPHIC COVER ---
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(swipeOffset.roundToInt(), 0) }
                .graphicsLayer {
                    rotationX = currentRotX
                    rotationY = currentRotY
                    rotationZ = currentRotZ
                    cameraDistance = 14f * density
                    shadowElevation = (22.dp * (1f + (tiltY.value.coerceAtLeast(0f) / 15f))).toPx()
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            scope.launch {
                                tiltX.animateTo(0f, spring(stiffness = Spring.StiffnessLow))
                                tiltY.animateTo(0f, spring(stiffness = Spring.StiffnessLow))
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                tiltX.animateTo(0f, spring())
                                tiltY.animateTo(0f, spring())
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val pos = change.position
                            val normX = ((pos.x - w / 2f) / (w / 2f)).coerceIn(-1f, 1f)
                            val normY = ((pos.y - h / 2f) / (h / 2f)).coerceIn(-1f, 1f)
                            scope.launch {
                                tiltX.snapTo(normX * 12f)
                                tiltY.snapTo(normY * 12f)
                            }
                        }
                    )
                }
                .shadow(
                    elevation = 22.dp,
                    shape = RoundedCornerShape(28.dp),
                    spotColor = Color.Black.copy(alpha = 0.32f),
                    ambientColor = ClayPrimary.copy(alpha = 0.22f)
                )
                .aurioGlow(
                    color = ClayPrimary,
                    alpha = glowAlpha,
                    blurRadius = 42.dp
                )
                .clip(RoundedCornerShape(28.dp))
                .background(ClaySurface)
                .border(
                    width = 1.3.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            Color.White.copy(alpha = 0.45f),
                            Color(0x356B88FE)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(400f * (1f + tiltX.value / 20f), 400f * (1f + tiltY.value / 20f))
                    ),
                    shape = RoundedCornerShape(28.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            // Artwork Image
            if (!artworkUrl.isNullOrBlank()) {
                HighQualityArtwork(
                    url = artworkUrl,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = ClayPrimary,
                    modifier = Modifier.size(92.dp)
                )
            }

            // --- 3. DYNAMIC SPECULAR GLASS SHEEN ---
            Canvas(modifier = Modifier.fillMaxSize()) {
                val glareCenterX = size.width * (0.35f + tiltX.value / 25f)
                val glareCenterY = size.height * (0.35f + tiltY.value / 25f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.32f),
                            Color.White.copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(glareCenterX, glareCenterY),
                        radius = size.width * 0.85f
                    ),
                    radius = size.width * 0.85f,
                    center = Offset(glareCenterX, glareCenterY)
                )
            }
        }
    }
}
