package com.samhith.aurio.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.samhith.aurio.data.voice.VoiceAssistantManager
import com.samhith.aurio.data.voice.VoiceProfileManager
import com.samhith.aurio.ui.theme.ClayCard
import com.samhith.aurio.ui.theme.ClayInset
import com.samhith.aurio.ui.theme.ClayLabel
import com.samhith.aurio.ui.theme.ClayLilac
import com.samhith.aurio.ui.theme.ClayMintDark
import com.samhith.aurio.ui.theme.ClayPrimary
import com.samhith.aurio.ui.theme.ClaySecondaryLabel

/**
 * Premium 3-Step Voice Enrollment Dialog.
 * 
 * Takes the user's voice pattern on first app launch or profile setup:
 * 1. Prompts the user to say "Hey Melo" 3 times.
 * 2. Captures 16x96 AST acoustic embeddings at each confirmed detection peak.
 * 3. Enrolls the normalized centroid voiceprint into VoiceProfileManager.
 * 4. Calibrates personal match threshold so the assistant only responds to the owner.
 */
@Composable
fun VoiceEnrollmentDialog(
    onDismiss: () -> Unit,
    onEnrollmentComplete: () -> Unit
) {
    val context = LocalContext.current
    val voiceProfileManager = remember { VoiceProfileManager.getInstance(context) }
    val assistantManager = remember { VoiceAssistantManager.getInstance(context) }
    val engine = assistantManager.wakeWordEngine

    var currentStep by remember { mutableIntStateOf(1) } // 1, 2, 3, or 4 (Done)
    val capturedSamples = remember { mutableStateListOf<FloatArray>() }
    var statusText by remember { mutableStateOf("Listening for 'Hey Melo'...") }
    var isProcessing by remember { mutableStateOf(false) }

    // Pulse animation for mic orb
    val pulseScale = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        pulseScale.animateTo(
            targetValue = 1.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            )
        )
    }

    // Permission check & launcher
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) {
            assistantManager.startListening()
        }
    }

    // Lifecycle: Hook engine enrollment callback and manage recording
    DisposableEffect(hasPermission) {
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            assistantManager.startListening()
            engine.onEnrollmentSampleCaptured = { embedding ->
                if (currentStep in 1..3 && !isProcessing) {
                    isProcessing = true
                    capturedSamples.add(embedding)

                    if (currentStep < 3) {
                        currentStep += 1
                        statusText = "Sample ${currentStep - 1} captured! Say 'Hey Melo' again"
                        isProcessing = false
                    } else {
                        // Step 3 captured! Enroll centroid voiceprint
                        currentStep = 4
                        statusText = "Personalizing your voice model..."
                        val success = voiceProfileManager.enroll(capturedSamples.toList())
                        if (success) {
                            statusText = "Voice Match Setup Complete!"
                        } else {
                            statusText = "Enrollment failed, please retry"
                        }
                        isProcessing = false
                    }
                }
            }
        }

        onDispose {
            engine.onEnrollmentSampleCaptured = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xDD000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.Center
        ) {
            // Card Container
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.90f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(ClayCard)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header Row (Title & Close Button)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Voice Match Setup",
                        color = ClayLabel,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif
                    )

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(ClayInset)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = ClaySecondaryLabel,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 3-Step Indicators
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (stepIndex in 1..3) {
                        val isCompleted = currentStep > stepIndex
                        val isCurrent = currentStep == stepIndex

                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isCompleted -> ClayMintDark
                                        isCurrent -> ClayPrimary
                                        else -> ClayInset
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCompleted) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Step Complete",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Text(
                                    text = "$stepIndex",
                                    color = if (isCurrent) Color.White else ClaySecondaryLabel,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Glowing Animated Center Orb
                Box(
                    modifier = Modifier
                        .size(110.dp)
                        .scale(if (currentStep < 4) pulseScale.value else 1f)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = if (currentStep == 4) listOf(ClayMintDark, ClayMintDark.copy(alpha = 0.3f))
                                else listOf(ClayPrimary, ClayLilac.copy(alpha = 0.25f))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (currentStep == 4) Icons.Default.Check else Icons.Default.Mic,
                        contentDescription = "Microphone",
                        tint = Color.White,
                        modifier = Modifier.size(44.dp)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Dynamic Instruction Prompt
                val promptText = when (currentStep) {
                    1 -> "Say \"Hey Melo\" in your natural voice"
                    2 -> "Say \"Hey Melo\" once more"
                    3 -> "One last time, say \"Hey Melo\""
                    else -> "You're all set! Aurio will now only respond to you."
                }

                Text(
                    text = promptText,
                    color = ClayLabel,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    fontFamily = FontFamily.SansSerif,
                    lineHeight = 22.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = statusText,
                    color = if (currentStep == 4) ClayMintDark else ClaySecondaryLabel,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    fontFamily = FontFamily.SansSerif
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Action Button
                if (currentStep == 4) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(ClayPrimary)
                            .clickable(onClick = {
                                onEnrollmentComplete()
                            }),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Start Listening Hands-Free",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        )
                    }
                } else {
                    Text(
                        text = "100% on-device • Strangers and music cannot wake your assistant",
                        color = ClaySecondaryLabel.copy(alpha = 0.7f),
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center,
                        fontFamily = FontFamily.SansSerif
                    )
                }
            }
        }
    }
}
