package com.samhith.aurio.ui.ai

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samhith.aurio.data.ai.AssistantTrainingState
import com.samhith.aurio.data.ai.AssistantWakeState
import com.samhith.aurio.ui.theme.ClayBackground
import com.samhith.aurio.ui.theme.ClayInset
import com.samhith.aurio.ui.theme.ClayLabel
import com.samhith.aurio.ui.theme.ClayLilac
import com.samhith.aurio.ui.theme.ClayMint
import com.samhith.aurio.ui.theme.ClayPeach
import com.samhith.aurio.ui.theme.ClayPrimary
import com.samhith.aurio.ui.theme.ClayPrimaryLight
import com.samhith.aurio.ui.theme.ClaySecondaryLabel
import com.samhith.aurio.ui.theme.ClaySurface
import kotlin.math.sin

/**
 * Apple Siri / Google Gemini Style Bottom Floating Sound Wave Overlay for Aurio.
 * When called, fluid glowing sine waves emerge and pulse directly from the bottom edge
 * of the mobile screen in real time with the user's voice intensity (rmsVolume),
 * complemented by a sleek frosted glass pill displaying live transcripts and quick OS action chips.
 */
@Composable
fun SiriWaveAssistantOverlay(
    isVisible: Boolean,
    state: AssistantWakeState,
    assistantName: String = "Aurio",
    trainingState: AssistantTrainingState = AssistantTrainingState(),
    liveTranscript: String,
    responseMessage: String?,
    rmsVolume: Float,
    onDismiss: () -> Unit,
    onChipClick: (String) -> Unit,
    onConfirmCustomName: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val assistantBitmap = remember {
        try {
            val stream = try {
                context.assets.open("Ai_Assistant.png")
            } catch (_: Exception) {
                context.assets.open("Ai_Assistannt.png")
            }
            BitmapFactory.decodeStream(stream)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    // Siri continuous wave animations
    val infiniteTransition = rememberInfiniteTransition(label = "SiriWaveAnim")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowPulse"
    )

    AnimatedVisibility(
        visible = isVisible,
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = tween(350, easing = FastOutSlowInEasing)
        ) + fadeIn(tween(250)),
        exit = slideOutVertically(
            targetOffsetY = { it },
            animationSpec = tween(300, easing = FastOutSlowInEasing)
        ) + fadeOut(tween(200)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentAlignment = Alignment.BottomCenter
        ) {
            // 1. Bottom Rising Pulsing Waves Canvas (Emerging from bottom edge of mobile screen)
            BottomPulsingWavesCanvas(
                wavePhase = wavePhase,
                rmsVolume = rmsVolume,
                glowPulse = glowPulse,
                isListening = state == AssistantWakeState.AWAKE_LISTENING,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            )

            // 2. Siri Floating Glass Pill Container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 28.dp,
                            shape = RoundedCornerShape(30.dp),
                            spotColor = ClayPrimary,
                            ambientColor = ClayPrimary
                        )
                        .clip(RoundedCornerShape(30.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    ClaySurface.copy(alpha = 0.95f),
                                    ClaySurface.copy(alpha = 0.97f),
                                    ClayBackground.copy(alpha = 0.98f)
                                )
                            )
                        )
                        .border(
                            width = 1.5.dp,
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    ClayPrimary,
                                    ClayLilac,
                                    ClayPrimaryLight,
                                    ClayPrimary
                                )
                            ),
                            shape = RoundedCornerShape(30.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Top Header: Avatar, Name, Status Badge, Close Button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Avatar with dynamic pulse
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .scale(if (state == AssistantWakeState.AWAKE_LISTENING) glowPulse else 1f)
                                        .clip(CircleShape)
                                        .border(1.5.dp, ClayPrimary, CircleShape)
                                        .background(ClaySurface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (assistantBitmap != null) {
                                        Image(
                                            bitmap = assistantBitmap,
                                            contentDescription = "$assistantName AI",
                                            modifier = Modifier.size(36.dp),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = "$assistantName AI",
                                            tint = ClayPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "$assistantName AI",
                                            color = ClayLabel,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    when (state) {
                                                        AssistantWakeState.AWAKE_LISTENING -> ClayPrimary.copy(alpha = 0.22f)
                                                        AssistantWakeState.PROCESSING -> ClayLilac.copy(alpha = 0.35f)
                                                        else -> ClayMint.copy(alpha = 0.35f)
                                                    }
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = when (state) {
                                                    AssistantWakeState.AWAKE_LISTENING -> "LISTENING 🎙️"
                                                    AssistantWakeState.PROCESSING -> "THINKING ⚡"
                                                    AssistantWakeState.SPEAKING -> "DONE ✨"
                                                    else -> "READY"
                                                },
                                                color = ClayPrimary,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Black,
                                                letterSpacing = 0.6.sp
                                            )
                                        }
                                    }
                                    Text(
                                        text = "OS & Music Intelligence",
                                        color = ClaySecondaryLabel,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(ClayInset)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = ClaySecondaryLabel,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Live transcript / assistant speech status
                        val displayText = when {
                            !responseMessage.isNullOrBlank() -> responseMessage
                            liveTranscript.isNotBlank() -> "\"$liveTranscript\""
                            state == AssistantWakeState.AWAKE_LISTENING -> "Listening... say 'Flashlight on', 'Open YouTube', or 'Play Starboy'"
                            state == AssistantWakeState.PROCESSING -> "Executing command..."
                            else -> "Ask Aurio anything..."
                        }

                        Text(
                            text = displayText,
                            color = if (!responseMessage.isNullOrBlank()) ClayLabel else ClayPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Quick Chips: Combined OS operations and Music Vibes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QuickChip("🔦 Flashlight") { onChipClick("Toggle flashlight") }
                            QuickChip("📱 Open YouTube") { onChipClick("Open YouTube") }
                            QuickChip("⏰ Alarm 7 AM") { onChipClick("Set alarm for 7 am") }
                            QuickChip("🔊 Volume 80%") { onChipClick("Phone volume 80 percent") }
                            QuickChip("⚙️ Bluetooth") { onChipClick("Open bluetooth") }
                            QuickChip("💬 WhatsApp") { onChipClick("Open WhatsApp") }
                            QuickChip("🎧 8D Audio") { onChipClick("Turn on 8d audio") }
                            QuickChip("⚡ Haptics On") { onChipClick("Turn on haptics") }
                            QuickChip("🔥 Workout") { onChipClick("Play workout hits") }
                            QuickChip("🌙 Chill Lofi") { onChipClick("Play chill lofi music") }
                            QuickChip("🎤 Lyrics") { onChipClick("Show lyrics") }
                            QuickChip("🔀 Shuffle") { onChipClick("Shuffle on") }
                            QuickChip("😴 Sleep 30m") { onChipClick("Sleep timer 30 minutes") }
                            QuickChip("❤️ Like") { onChipClick("Like this song") }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Renders multi-layer fluid pulsing sine waves emerging directly from the bottom edge
 * of the screen (y = size.height) up toward the center, reacting dynamically to rmsVolume.
 */
@Composable
private fun BottomPulsingWavesCanvas(
    wavePhase: Float,
    rmsVolume: Float,
    glowPulse: Float,
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val width = size.width
        val height = size.height

        // Dynamic amplitude based on mic input
        val baseAmp = if (isListening) (22f + (rmsVolume * 65f)) * glowPulse else 14f * glowPulse
        val waveBaseY = height

        // 1. Ambient bottom edge aura glow
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    ClayPrimary.copy(alpha = 0.08f * (0.8f + rmsVolume * 0.5f)),
                    ClayPrimary.copy(alpha = 0.28f * (0.8f + rmsVolume * 0.5f))
                ),
                startY = 0f,
                endY = height
            ),
            topLeft = androidx.compose.ui.geometry.Offset.Zero,
            size = size
        )

        // Wave configurations: (color, phaseOffset, frequency, ampMultiplier, strokeWidth)
        val waveConfigs = listOf(
            Triple(ClayLilac.copy(alpha = 0.45f), 0.50f, 1.8f),
            Triple(ClayMint.copy(alpha = 0.35f), 0.25f, 2.4f),
            Triple(ClayPrimaryLight.copy(alpha = 0.65f), 0.75f, 2.0f),
            Triple(ClayPrimary.copy(alpha = 0.85f), 0.00f, 1.5f)
        )

        for ((waveColor, phaseOffset, freq) in waveConfigs) {
            val path = Path()
            path.moveTo(0f, waveBaseY)

            val stepPx = 6
            var x = 0f
            while (x <= width) {
                val normalizedX = x / width
                // Envelope bell curve: peaks in screen center, tapers at extreme edges
                val envelope = sin(normalizedX * Math.PI).toFloat()
                val currentPhase = (wavePhase + phaseOffset) * 2 * Math.PI
                val yOffset = baseAmp * envelope * sin(normalizedX * freq * 2 * Math.PI + currentPhase).toFloat()
                val y = (waveBaseY - 16f - yOffset).coerceIn(4f, height)

                path.lineTo(x, y)
                x += stepPx
            }
            path.lineTo(width, waveBaseY)
            path.close()

            // Fill wave body down to bottom edge
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        waveColor.copy(alpha = waveColor.alpha * 0.7f),
                        waveColor.copy(alpha = 0.08f)
                    ),
                    startY = height - baseAmp * 1.5f,
                    endY = height
                ),
                style = Fill
            )

            // Crisp glowing crest line
            drawPath(
                path = path,
                color = waveColor,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            )
        }
    }
}

@Composable
private fun QuickChip(
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ClayInset)
            .border(1.dp, ClayInset, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = ClayLabel,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}
