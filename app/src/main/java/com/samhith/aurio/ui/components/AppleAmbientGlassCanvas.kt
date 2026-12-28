package com.samhith.aurio.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Living Apple Ambient Glass Canvas.
 * Emits soft, gentle floating radial ambient light blooms beneath the UI.
 * This provides the physical light source for the transparent frosted glass
 * cards, miniplayer, and curved bottom navigation bar to refract and diffuse.
 */
@Composable
fun AppleAmbientGlassCanvas(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ambient_glass_bloom")
    val drift1 by infiniteTransition.animateFloat(
        initialValue = -25f,
        targetValue = 25f,
        animationSpec = infiniteRepeatable(
            animation = tween(9000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drift1"
    )
    val drift2 by infiniteTransition.animateFloat(
        initialValue = 20f,
        targetValue = -20f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drift2"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Base clean satin canvas
            drawRect(color = Color(0xFFF2F1F8))

            // 1. Top-Right Periwinkle Glow Orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x387A96FE),
                        Color(0x167A96FE),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.85f + drift1, h * 0.18f + drift2),
                    radius = w * 0.78f
                )
            )

            // 2. Center-Left Soft Lilac Bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x30C4B5FD),
                        Color(0x12C4B5FD),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.15f + drift2, h * 0.52f + drift1),
                    radius = w * 0.82f
                )
            )

            // 3. Bottom-Right Peach/Rose Warm Glow Orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x28FECDD3),
                        Color(0x0EFECDD3),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.75f - drift1, h * 0.85f - drift2),
                    radius = w * 0.72f
                )
            )

            // 4. Subtle Top-Center Cyan Shimmer
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x1E38BDF8),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.45f + drift1, h * 0.05f),
                    radius = w * 0.55f
                )
            )
        }

        content()
    }
}
