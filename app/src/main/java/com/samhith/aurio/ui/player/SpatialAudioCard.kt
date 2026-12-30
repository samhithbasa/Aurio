package com.samhith.aurio.ui.player

import com.samhith.aurio.ui.theme.ClayOnPrimary
import com.samhith.aurio.ui.theme.ClayAccentText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samhith.aurio.data.player.SpatialAudioManager
import com.samhith.aurio.data.player.SpatialMode
import com.samhith.aurio.ui.dialogs.SpatialModeSelector
import com.samhith.aurio.ui.theme.ClayPrimary
import com.samhith.aurio.ui.theme.ClayInset
import com.samhith.aurio.ui.theme.ClayLabel
import com.samhith.aurio.ui.theme.ClaySecondaryLabel
import com.samhith.aurio.ui.theme.ClaySurface
import com.samhith.aurio.ui.theme.appleGlassCard
import com.samhith.aurio.ui.theme.appleGlassPill
import com.samhith.aurio.ui.theme.AppleGlassCardGradient
import com.samhith.aurio.ui.theme.AppleGlassPillGradient
import kotlin.math.cos
import kotlin.math.sin

/**
 * Spatial Audio control in the player: a live view of where the sound is around your head, the
 * mode selector, and a shortcut into the full settings.
 *
 * The dots are driven by the audio engine itself, so they hop exactly when the sound hops, and the
 * head pulses on every beat the engine detects.
 */
@Composable
fun SpatialAudioCard(
    spatialAudioManager: SpatialAudioManager,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mode by spatialAudioManager.mode.collectAsState()
    val isActive = mode != SpatialMode.OFF

    Column(
        modifier = modifier
            .fillMaxWidth()
            .appleGlassCard(
                cornerRadius = 20.dp,
                elevation = 6.dp,
                gradient = if (isActive) AppleGlassCardGradient else AppleGlassPillGradient,
                strokeWidth = 1.1.dp,
                glowColor = if (isActive) ClayPrimary.copy(alpha = 0.28f) else Color.Transparent
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.samhith.aurio.ui.components.Spatial3DSoundDome(
                spatialAudioManager = spatialAudioManager,
                mode = mode,
                modifier = Modifier.size(44.dp),
                isInteractive = false
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                CardText(
                    text = "Spatial Audio",
                    color = ClayLabel,
                    size = 13.5,
                    weight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(1.dp))
                CardText(
                    text = when (mode) {
                        SpatialMode.OFF -> "Best with headphones"
                        SpatialMode.EIGHT_D -> "Whole track travels around you"
                        SpatialMode.SIXTEEN_D -> "Vocals on one side · beats on the other"
                    },
                    color = if (isActive) ClayAccentText else ClaySecondaryLabel,
                    size = 11.0,
                    weight = FontWeight.Medium
                )
            }

            AnimatedVisibility(visible = isActive, enter = fadeIn(), exit = fadeOut()) {
                Box(
                    modifier = Modifier
                        .appleGlassPill(elevation = 2.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpenSettings
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    CardText(text = "Adjust", color = ClayOnPrimary, size = 11.5, weight = FontWeight.SemiBold)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        SpatialModeSelector(
            selected = mode,
            onSelect = { spatialAudioManager.setMode(it) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** What the audio engine is doing right now, sampled once per frame. */
private data class OrbitFrame(
    val angle: Float,
    val beatAngle: Float,
    val airAngle: Float,
    val beatGlow: Float
)

/**
 * Top-down view of the listener: the ring is the path around the head, the dot is the sound.
 * Angle 0 is in front (top), +90 degrees is the right ear.
 */
@Composable
private fun LiveOrbit(
    spatialAudioManager: SpatialAudioManager,
    mode: SpatialMode,
    modifier: Modifier = Modifier
) {
    val isActive = mode != SpatialMode.OFF
    val frame by produceState(
        OrbitFrame(0f, Math.PI.toFloat(), (Math.PI / 2).toFloat(), 0f),
        isActive
    ) {
        while (isActive) {
            withFrameNanos { now ->
                val sinceBeat = (now - spatialAudioManager.lastBeatAtNanos).coerceAtLeast(0L)
                // Bright on the beat, fading over ~250 ms
                val glow = (1f - sinceBeat / BEAT_GLOW_NANOS).coerceIn(0f, 1f)
                value = OrbitFrame(
                    spatialAudioManager.liveAngle,
                    spatialAudioManager.liveBeatAngle,
                    spatialAudioManager.liveAirAngle,
                    glow
                )
            }
        }
    }

    Canvas(modifier = modifier) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val orbitRadius = radius * 0.78f

        drawCircle(
            color = if (isActive) ClayPrimary.copy(alpha = 0.25f + 0.25f * frame.beatGlow) else ClayInset,
            radius = orbitRadius,
            center = center,
            style = Stroke(width = radius * 0.08f)
        )

        // The listener's head: swells a little on each beat
        drawCircle(
            color = if (isActive) ClayPrimary.copy(alpha = 0.18f + 0.3f * frame.beatGlow) else ClayInset,
            radius = radius * (0.24f + 0.07f * frame.beatGlow),
            center = center
        )

        if (!isActive) return@Canvas

        fun positionOf(angle: Float) = Offset(
            x = center.x + orbitRadius * sin(angle),
            y = center.y - orbitRadius * cos(angle)
        )

        if (mode == SpatialMode.SIXTEEN_D) {
            // Beat dot on opposite side / counter orbit
            drawSound(positionOf(frame.beatAngle), radius, ClayPrimary.copy(alpha = 0.85f), frame.beatGlow)
            // Air percussion shimmer
            drawSound(positionOf(frame.airAngle), radius, ClayPrimary.copy(alpha = 0.45f), frame.beatGlow)
        }
        // Vocal/Melody dot
        drawSound(positionOf(frame.angle), radius, ClayPrimary, frame.beatGlow)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSound(
    position: Offset,
    radius: Float,
    color: Color,
    beatGlow: Float
) {
    drawCircle(
        color = color.copy(alpha = color.alpha * (0.18f + 0.22f * beatGlow)),
        radius = radius * (0.28f + 0.12f * beatGlow),
        center = position
    )
    drawCircle(color = color, radius = radius * 0.14f, center = position)
}

@Composable
private fun CardText(text: String, color: Color, size: Double, weight: FontWeight) {
    Text(
        text = text,
        color = color,
        fontSize = size.sp,
        fontFamily = FontFamily.SansSerif,
        fontWeight = weight,
        maxLines = 1
    )
}

private const val BEAT_GLOW_NANOS = 250_000_000f
