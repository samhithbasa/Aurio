package com.samhith.aurio.ui.voice

import com.samhith.aurio.ui.theme.ClayOnPrimary
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samhith.aurio.data.voice.AssistantPhase
import com.samhith.aurio.data.voice.VoiceAssistantManager
import kotlin.math.PI
import kotlin.math.sin

/**
 * Modern, professional bottom-edge fluid audio wave overlay in sleek #2C2C38 graphite slate.
 * 
 * Features:
 * - Fluid multi-harmonic sinusoidal waves with specular crest highlights.
 * - Dynamic audio responsiveness reacting to the speaker's voice in real-time.
 * - Edge-to-edge breathing motion with organic bell-curve tapering.
 * - Minimalist floating glass pill displaying assistant status and song titles.
 */
@Composable
fun VoiceBottomWaveOverlay(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val assistantManager = VoiceAssistantManager.getInstance(context)
    val phase by assistantManager.phase.collectAsState()
    val voiceRms by assistantManager.voiceRms.collectAsState()
    val statusText by assistantManager.statusText.collectAsState()

    val isVisible = phase != AssistantPhase.IDLE

    // Smoothly interpolated RMS to avoid jerky rendering
    val animatedRms by animateFloatAsState(
        targetValue = voiceRms,
        animationSpec = tween(durationMillis = 80, easing = FastOutSlowInEasing),
        label = "AnimatedRms"
    )

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(tween(260)) + slideInVertically(
            initialOffsetY = { it / 3 },
            animationSpec = tween(300, easing = FastOutSlowInEasing)
        ),
        exit = fadeOut(tween(300)) + slideOutVertically(
            targetOffsetY = { it / 3 },
            animationSpec = tween(300, easing = FastOutSlowInEasing)
        ),
        modifier = modifier
    ) {
        val infiniteTransition = rememberInfiniteTransition(label = "VoiceWaveTransition")

        // Sweeping wave motion across the screen width
        val wavePhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "WavePhase"
        )

        // Fluid organic breathing cycle
        val breathPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "BreathPhase"
        )

        // Pulsing glow for the status capsule indicator
        val pulseScale by infiniteTransition.animateFloat(
            initialValue = 0.85f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "PulseScale"
        )

        val density = LocalDensity.current
        val baseAmpPx = with(density) { 16.dp.toPx() }
        val strokeWidthPx = with(density) { 2.dp.toPx() }

        // Core requested #2C2C38 graphite slate palette
        val primaryWaveColor = Color(0xFF1C1E26)
        val deepGraphiteColor = Color(0xFF101115)
        val midSlateColor = Color(0xFF8A6535)
        val lightSlateColor = Color(0xFFC99D54)
        val specularCrestColor = Color(0xFFE4BD70)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            // 1. Multi-harmonic sinusoidal canvas waves
            Canvas(modifier = Modifier.matchParentSize()) {
                val width = size.width
                val height = size.height
                val waveBaseY = height

                // Dynamic breathing amplitude
                val breathCycle = (0.75f + 0.25f * sin(breathPhase))
                val dynamicAmp = (baseAmpPx * breathCycle) + (animatedRms * 65.dp.toPx())

                // A. Atmospheric bottom vignette
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            primaryWaveColor.copy(alpha = 0.15f * (0.8f + animatedRms * 0.4f)),
                            primaryWaveColor.copy(alpha = 0.70f * (0.85f + animatedRms * 0.3f)),
                            primaryWaveColor.copy(alpha = 0.95f)
                        ),
                        startY = 0f,
                        endY = height
                    ),
                    topLeft = Offset.Zero,
                    size = size
                )

                // B. Layered wave curves: (FillColor, CrestStrokeColor, PhaseOffset, FrequencyMultiplier, BaseHeightOffset)
                data class WaveLayer(
                    val fillColor: Color,
                    val strokeColor: Color,
                    val phaseOffset: Float,
                    val freq: Float,
                    val heightOffset: Float
                )

                val waveLayers = listOf(
                    WaveLayer(
                        fillColor = deepGraphiteColor.copy(alpha = 0.85f),
                        strokeColor = primaryWaveColor.copy(alpha = 0.90f),
                        phaseOffset = 0.50f,
                        freq = 1.3f,
                        heightOffset = 18f
                    ),
                    WaveLayer(
                        fillColor = primaryWaveColor.copy(alpha = 0.75f),
                        strokeColor = midSlateColor.copy(alpha = 0.85f),
                        phaseOffset = 0.25f,
                        freq = 1.8f,
                        heightOffset = 14f
                    ),
                    WaveLayer(
                        fillColor = midSlateColor.copy(alpha = 0.55f),
                        strokeColor = lightSlateColor.copy(alpha = 0.90f),
                        phaseOffset = 0.75f,
                        freq = 2.1f,
                        heightOffset = 10f
                    ),
                    WaveLayer(
                        fillColor = lightSlateColor.copy(alpha = 0.30f),
                        strokeColor = specularCrestColor.copy(alpha = 0.95f),
                        phaseOffset = 0.00f,
                        freq = 1.5f,
                        heightOffset = 6f
                    )
                )

                val stepPx = 7
                for (layer in waveLayers) {
                    val path = Path()
                    path.moveTo(0f, waveBaseY)

                    var x = 0f
                    while (x <= width) {
                        val normalizedX = x / width
                        // Bell-curve envelope: peaks gently in the center, tapers gracefully at screen edges
                        val envelope = sin(normalizedX * PI).toFloat()
                        val currentPhase = (wavePhase + layer.phaseOffset) * 2 * PI
                        val yOffset = dynamicAmp * envelope * sin(normalizedX * layer.freq * 2 * PI + currentPhase).toFloat()
                        val y = (waveBaseY - layer.heightOffset - yOffset).coerceIn(6f, height)

                        path.lineTo(x, y)
                        x += stepPx
                    }
                    path.lineTo(width, waveBaseY)
                    path.close()

                    // Fill layer body
                    drawPath(
                        path = path,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                layer.fillColor,
                                primaryWaveColor.copy(alpha = 0.95f)
                            ),
                            startY = (height - dynamicAmp * 1.4f).coerceAtLeast(0f),
                            endY = height
                        ),
                        style = Fill
                    )

                    // Specular crest line
                    drawPath(
                        path = path,
                        color = layer.strokeColor,
                        style = Stroke(
                            width = strokeWidthPx,
                            cap = StrokeCap.Round
                        )
                    )
                }
            }

            // 2. Floating glass status pill
            Box(
                modifier = Modifier
                    .padding(bottom = 78.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xF01C1E26))
                    .border(1.dp, Color(0x55C99D54), RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    // Status glow dot
                    val dotColor = when (phase) {
                        AssistantPhase.LISTENING -> Color(0xFFE4BD70) // Siri/Gemini Cyan
                        AssistantPhase.THINKING -> Color(0xFFB3AEC2)  // Processing Lilac
                        AssistantPhase.RESPONDING -> Color(0xFFD4A95A) // Responding Emerald
                        else -> Color(0xFF8E8E93)
                    }

                    Box(
                        modifier = Modifier
                            .size(7.dp * pulseScale)
                            .clip(CircleShape)
                            .background(dotColor)
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = statusText,
                        color = ClayOnPrimary.copy(alpha = 0.92f),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.SansSerif,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
