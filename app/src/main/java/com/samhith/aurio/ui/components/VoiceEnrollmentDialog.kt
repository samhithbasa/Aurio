package com.samhith.aurio.ui.components

import com.samhith.aurio.ui.theme.ClayOnPrimary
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
import com.samhith.aurio.ui.theme.ClaySheet
import com.samhith.aurio.data.voice.VoiceAssistantManager
import com.samhith.aurio.ui.theme.ClayCard
import com.samhith.aurio.ui.theme.ClayInset
import com.samhith.aurio.ui.theme.ClayLabel
import com.samhith.aurio.ui.theme.ClayLilac
import com.samhith.aurio.ui.theme.ClayMintDark
import com.samhith.aurio.ui.theme.ClayPrimary
import com.samhith.aurio.ui.theme.ClaySecondaryLabel

/**
 * Checks that this phone hears "Hey Melo": the listener says it three times and sees each one counted.
 * Nothing is stored; the wake model already knows the phrase in many voices.
 */
@Composable
fun VoiceEnrollmentDialog(
    onDismiss: () -> Unit,
    onEnrollmentComplete: () -> Unit
) {
    val context = LocalContext.current
    val settings = remember { com.samhith.aurio.data.settings.AppSettingsManager.getInstance(context) }
    val assistantManager = remember { VoiceAssistantManager.getInstance(context) }
    val engine = assistantManager.wakeWordEngine

    var currentStep by remember { mutableIntStateOf(1) } // 1, 2, 3, or 4 (Done)
    var statusText by remember { mutableStateOf("Listening for 'Hey Melo'...") }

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
            engine.onSetupHeard = {
                if (currentStep < 4) {
                    currentStep += 1
                    statusText = if (currentStep < 4) "Heard you! Try it slower, or from further away" else "Hey Melo is ready"
                }
            }
        }

        onDispose {
            engine.onSetupHeard = null
            if (!settings.isHeyMeloEnabled.value) assistantManager.stopListening()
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
                    .background(ClaySheet)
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
                        text = "Hey Melo setup",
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
                                    tint = ClayOnPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Text(
                                    text = "$stepIndex",
                                    color = if (isCurrent) ClayOnPrimary else ClaySecondaryLabel,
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
                        tint = ClayOnPrimary,
                        modifier = Modifier.size(44.dp)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Dynamic Instruction Prompt
                val promptText = when (currentStep) {
                    1 -> "Say \"Hey Melo\" in your natural voice"
                    2 -> "Say \"Hey Melo\" once more"
                    3 -> "One last time, say \"Hey Melo\""
                    else -> "You're all set! Say \"Hey Melo\" any time."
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
                            color = ClayOnPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        )
                    }
                } else {
                    Text(
                        text = "Listening happens only on this phone. Nothing is recorded or sent.",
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
