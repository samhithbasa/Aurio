package com.samhith.aurio.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.samhith.aurio.data.player.SpatialAudioManager
import com.samhith.aurio.data.player.SpatialMode
import com.samhith.aurio.ui.theme.ClayInset
import com.samhith.aurio.ui.theme.ClayPrimary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D Celestial Spherical Sound Dome with True 3D Perspective Projection,
 * Rotating Equatorial Orbit Rings, Z-Depth Occlusion, and Beat Resonance.
 */
@Composable
fun Spatial3DSoundDome(
    spatialAudioManager: SpatialAudioManager,
    mode: SpatialMode,
    modifier: Modifier = Modifier,
    isInteractive: Boolean = true
) {
    val isActive = mode != SpatialMode.OFF

    // Interactive 3D Viewing Camera Angles (Pitch & Yaw)
    val cameraPitch = remember { mutableFloatStateOf(0.42f) } // ~24 deg tilt down
    val cameraYaw = remember { mutableFloatStateOf(0f) }

    // Idle ambient rotation
    val idleTransition = rememberInfiniteTransition(label = "dome_ambient_rotation")
    val idleSpin by idleTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ambient_spin"
    )

    // Sample audio engine real-time angles & beat transients
    val frame by produceState(
        initialValue = DomeFrame(0f, PI.toFloat(), (PI / 2).toFloat(), 0f),
        key1 = isActive
    ) {
        while (isActive) {
            withFrameNanos { now ->
                val sinceBeat = (now - spatialAudioManager.lastBeatAtNanos).coerceAtLeast(0L)
                val glow = (1f - sinceBeat / BEAT_GLOW_NANOS).coerceIn(0f, 1f)
                value = DomeFrame(
                    angle = spatialAudioManager.liveAngle,
                    beatAngle = spatialAudioManager.liveBeatAngle,
                    airAngle = spatialAudioManager.liveAirAngle,
                    beatGlow = glow
                )
            }
        }
    }

    val dragModifier = if (isInteractive) {
        Modifier.pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                cameraYaw.floatValue += dragAmount.x * 0.012f
                cameraPitch.floatValue = (cameraPitch.floatValue - dragAmount.y * 0.012f)
                    .coerceIn(0.10f, 1.25f)
            }
        }
    } else Modifier

    Canvas(modifier = modifier.then(dragModifier)) {
        val w = size.width
        val h = size.height
        val center = Offset(w / 2f, h / 2f)
        val domeRadius = (size.minDimension / 2f) * 0.82f

        val currentPitch = cameraPitch.floatValue
        val currentYaw = cameraYaw.floatValue + (if (!isInteractive) idleSpin * 0.25f else 0f)

        // 3D Perspective Projection Function
        fun project3D(x: Float, y: Float, z: Float): ProjectedPoint {
            // 1. Rotate Yaw around Y-axis
            val cosYaw = cos(currentYaw)
            val sinYaw = sin(currentYaw)
            val x1 = x * cosYaw - z * sinYaw
            val z1 = x * sinYaw + z * cosYaw

            // 2. Rotate Pitch around X-axis
            val cosPitch = cos(currentPitch)
            val sinPitch = sin(currentPitch)
            val y2 = y * cosPitch - z1 * sinPitch
            val z2 = y * sinPitch + z1 * cosPitch

            // 3. Perspective divide
            val cameraDist = domeRadius * 2.8f
            val factor = cameraDist / (cameraDist - z2).coerceAtLeast(domeRadius * 0.4f)
            return ProjectedPoint(
                screenX = center.x + x1 * factor,
                screenY = center.y - y2 * factor,
                zDepth = z2,
                scale = factor
            )
        }

        // --- 1. CELESTIAL WIREFRAME GRID (EQUATOR & ORBIT RINGS) ---
        val ringSteps = 36
        val ringPathBack = Path()
        val ringPathFront = Path()

        for (i in 0..ringSteps) {
            val theta = (i.toFloat() / ringSteps) * (2 * PI).toFloat()
            val px = domeRadius * cos(theta)
            val py = 0f
            val pz = domeRadius * sin(theta)
            val proj = project3D(px, py, pz)

            if (i == 0) {
                ringPathBack.moveTo(proj.screenX, proj.screenY)
            } else {
                ringPathBack.lineTo(proj.screenX, proj.screenY)
            }
        }

        drawPath(
            path = ringPathBack,
            color = if (isActive) ClayPrimary.copy(alpha = 0.22f + 0.18f * frame.beatGlow) else ClayInset.copy(alpha = 0.6f),
            style = Stroke(width = domeRadius * 0.045f)
        )

        // Latitude ring (inclined orbit path)
        val orbitElevation = domeRadius * 0.35f
        val latitudePath = Path()
        for (i in 0..ringSteps) {
            val theta = (i.toFloat() / ringSteps) * (2 * PI).toFloat()
            val px = domeRadius * 0.88f * cos(theta)
            val py = orbitElevation * sin(theta) * 0.4f
            val pz = domeRadius * 0.88f * sin(theta)
            val proj = project3D(px, py, pz)
            if (i == 0) latitudePath.moveTo(proj.screenX, proj.screenY) else latitudePath.lineTo(proj.screenX, proj.screenY)
        }
        drawPath(
            path = latitudePath,
            color = if (isActive) ClayPrimary.copy(alpha = 0.12f) else ClayInset.copy(alpha = 0.35f),
            style = Stroke(width = domeRadius * 0.025f)
        )

        // --- 2. CALCULATE 3D SOUND SOURCE POSITIONS ---
        val soundSources = mutableListOf<SoundSource3D>()

        if (isActive) {
            // Main Vocal / Melody sound source
            val sx = domeRadius * sin(frame.angle)
            val sy = domeRadius * 0.18f * sin(frame.angle * 2f)
            val sz = -domeRadius * cos(frame.angle)
            val proj = project3D(sx, sy, sz)
            soundSources.add(
                SoundSource3D(
                    point = proj,
                    color = ClayPrimary,
                    radius = domeRadius * 0.16f,
                    glow = frame.beatGlow,
                    label = "Vocal"
                )
            )

            if (mode == SpatialMode.SIXTEEN_D) {
                // Beat counter-orbit source
                val bx = domeRadius * sin(frame.beatAngle)
                val by = -domeRadius * 0.20f * sin(frame.beatAngle * 2f)
                val bz = -domeRadius * cos(frame.beatAngle)
                soundSources.add(
                    SoundSource3D(
                        point = project3D(bx, by, bz),
                        color = ClayPrimary.copy(alpha = 0.85f),
                        radius = domeRadius * 0.13f,
                        glow = frame.beatGlow,
                        label = "Beat"
                    )
                )

                // Air percussion particle
                val ax = domeRadius * 0.92f * sin(frame.airAngle)
                val ay = domeRadius * 0.28f * cos(frame.airAngle)
                val az = -domeRadius * 0.92f * cos(frame.airAngle)
                soundSources.add(
                    SoundSource3D(
                        point = project3D(ax, ay, az),
                        color = Color(0xFFC99D54).copy(alpha = 0.65f),
                        radius = domeRadius * 0.10f,
                        glow = frame.beatGlow,
                        label = "Air"
                    )
                )
            }
        }

        // --- 3. DRAW OCCLUDED SOUNDS (BEHIND HEAD, Z < 0) ---
        soundSources.filter { it.point.zDepth < 0 }.forEach { sound ->
            drawSoundPoint3D(sound)
        }

        // --- 4. DRAW 3D LISTENER HEAD AT CENTER ---
        val headProj = project3D(0f, 0f, 0f)
        val headBaseRadius = domeRadius * (0.24f + 0.08f * frame.beatGlow) * headProj.scale

        // Head shadow
        drawCircle(
            color = Color.Black.copy(alpha = 0.08f),
            radius = headBaseRadius * 1.15f,
            center = Offset(headProj.screenX, headProj.screenY + headBaseRadius * 0.18f)
        )

        // Head core with ambient pulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    if (isActive) ClayPrimary.copy(alpha = 0.35f + 0.35f * frame.beatGlow) else ClayInset,
                    if (isActive) ClayPrimary.copy(alpha = 0.15f + 0.15f * frame.beatGlow) else ClayInset.copy(alpha = 0.5f)
                ),
                center = Offset(headProj.screenX, headProj.screenY),
                radius = headBaseRadius
            ),
            radius = headBaseRadius,
            center = Offset(headProj.screenX, headProj.screenY)
        )

        // Headphone headband in 3D perspective
        val earOffset = headBaseRadius * 1.15f
        drawCircle(
            color = if (isActive) ClayPrimary.copy(alpha = 0.85f) else ClayInset,
            radius = headBaseRadius * 0.28f,
            center = Offset(headProj.screenX - earOffset, headProj.screenY)
        )
        drawCircle(
            color = if (isActive) ClayPrimary.copy(alpha = 0.85f) else ClayInset,
            radius = headBaseRadius * 0.28f,
            center = Offset(headProj.screenX + earOffset, headProj.screenY)
        )

        // --- 5. DRAW FOREGROUND SOUNDS (IN FRONT OF HEAD, Z >= 0) ---
        soundSources.filter { it.point.zDepth >= 0 }.forEach { sound ->
            drawSoundPoint3D(sound)
        }
    }
}

private fun DrawScope.drawSoundPoint3D(sound: SoundSource3D) {
    val p = sound.point
    val r = sound.radius * p.scale
    val depthAlpha = if (p.zDepth >= 0) 1.0f else (0.35f + 0.65f * (p.zDepth / 100f + 1f).coerceIn(0f, 1f))
    val activeColor = sound.color.copy(alpha = sound.color.alpha * depthAlpha)

    // Glowing halo
    drawCircle(
        color = activeColor.copy(alpha = activeColor.alpha * (0.22f + 0.28f * sound.glow)),
        radius = r * (1.6f + 0.5f * sound.glow),
        center = Offset(p.screenX, p.screenY)
    )

    // Solid core
    drawCircle(
        color = activeColor,
        radius = r,
        center = Offset(p.screenX, p.screenY)
    )

    // Specular highlight on sphere surface
    drawCircle(
        color = Color.White.copy(alpha = 0.65f * depthAlpha),
        radius = r * 0.35f,
        center = Offset(p.screenX - r * 0.28f, p.screenY - r * 0.28f)
    )
}

private data class ProjectedPoint(
    val screenX: Float,
    val screenY: Float,
    val zDepth: Float,
    val scale: Float
)

private data class SoundSource3D(
    val point: ProjectedPoint,
    val color: Color,
    val radius: Float,
    val glow: Float,
    val label: String
)

private data class DomeFrame(
    val angle: Float,
    val beatAngle: Float,
    val airAngle: Float,
    val beatGlow: Float
)

private const val BEAT_GLOW_NANOS = 250_000_000f
