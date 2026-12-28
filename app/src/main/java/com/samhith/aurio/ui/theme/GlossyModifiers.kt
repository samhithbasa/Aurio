package com.samhith.aurio.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * ===================================================================================
 * Apple Liquid Glass & Frosted Glass Material System (iOS 18 / Apple Music Vibrancy)
 *
 * Implements the 5 optical pillars of realistic physical glass:
 * 1. Dual-tone specular rim border (directional Fresnel refraction)
 * 2. Translucent multi-stop frosted glass matrix
 * 3. Diagonal light catch & surface gloss sheen
 * 4. Ambient backlight diffusion & colored glow
 * 5. Optical depth with diffused drop shadows
 * ===================================================================================
 */

/**
 * Apple Liquid Glass Card.
 * Produces a physical, translucent frosted glass surface with razor-sharp specular rim lighting.
 */
fun Modifier.appleGlassCard(
    cornerRadius: Dp = 24.dp,
    elevation: Dp = 6.dp,
    gradient: Brush = AppleGlassCardGradient,
    borderAlpha: Float = 0.90f,
    backgroundColor: Color? = null,
    strokeWidth: Dp = 1.0.dp,
    glowColor: Color = Color.Transparent
): Modifier = this
    .then(
        if (glowColor != Color.Transparent) {
            Modifier.drawBehind {
                drawRoundRect(
                    color = glowColor,
                    size = size,
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                )
            }
        } else Modifier
    )
    .shadow(
        elevation = elevation,
        shape = RoundedCornerShape(cornerRadius),
        spotColor = if (glowColor != Color.Transparent) glowColor.copy(alpha = 0.35f) else Color(0x20556080),
        ambientColor = Color(0x103E4460)
    )
    .clip(RoundedCornerShape(cornerRadius))
    .background(backgroundColor?.let { Brush.linearGradient(listOf(it, it)) } ?: gradient)
    .border(
        width = strokeWidth,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.88f * borderAlpha),
                Color.White.copy(alpha = 0.40f * borderAlpha),
                Color(0xFFC4BFE0).copy(alpha = 0.22f * borderAlpha)
            ),
            start = Offset(0f, 0f),
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        ),
        shape = RoundedCornerShape(cornerRadius)
    )
    .drawWithContent {
        drawContent()
        // Diagonal glass refractive sheen across top-left quadrant
        val sheenHeight = size.height * 0.46f
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.42f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width * 0.70f, sheenHeight)
            ),
            size = Size(size.width, sheenHeight),
            cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
        )
    }

/** Alias for backwards compatibility */
fun Modifier.appleGlossyCard(
    cornerRadius: Dp = 24.dp,
    elevation: Dp = 6.dp,
    borderAlpha: Float = 0.90f
): Modifier = this.appleGlassCard(
    cornerRadius = cornerRadius,
    elevation = elevation,
    borderAlpha = borderAlpha
)

/**
 * Apple Liquid Glass Pill (for filter chips, toggle tabs, category buttons).
 * - Selected: Vibrant Apple Glass gradient with neon backlight glow and brilliant white rim
 * - Unselected: Translucent frosted glass capsule with subtle specular reflection
 */
fun Modifier.appleGlassPill(
    isSelected: Boolean = true,
    cornerRadius: Dp = 100.dp,
    elevation: Dp = if (isSelected) 6.dp else 2.dp,
    selectedGradient: Brush = AppleGlassActiveGradient,
    unselectedGradient: Brush = AppleGlassPillGradient
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = RoundedCornerShape(cornerRadius),
        spotColor = if (isSelected) Color(0x456B8AFF) else Color(0x1C5C6484),
        ambientColor = Color(0x103E4460)
    )
    .clip(RoundedCornerShape(cornerRadius))
    .background(if (isSelected) selectedGradient else unselectedGradient)
    .border(
        width = 1.0.dp,
        brush = if (isSelected) {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.92f),
                    Color(0xFF7894FF).copy(alpha = 0.50f)
                )
            )
        } else {
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.88f),
                    Color(0xFFD4D0E6).copy(alpha = 0.35f)
                )
            )
        },
        shape = RoundedCornerShape(cornerRadius)
    )
    .drawWithContent {
        drawContent()
        val sheenH = size.height * 0.48f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isSelected) 0.45f else 0.35f),
                    Color.White.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = sheenH
            ),
            size = Size(size.width, sheenH),
            cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
        )
    }

/** Alias for backwards compatibility */
fun Modifier.appleGlossyPill(
    isSelected: Boolean,
    cornerRadius: Dp = 100.dp
): Modifier = this.appleGlassPill(
    isSelected = isSelected,
    cornerRadius = cornerRadius
)

/**
 * Tactile Apple Glass Button (for primary actions, room creation, play buttons).
 */
fun Modifier.appleGlassButton(
    brush: Brush = AppleGlassActiveGradient,
    cornerRadius: Dp = 100.dp,
    elevation: Dp = 6.dp
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = RoundedCornerShape(cornerRadius),
        spotColor = Color(0x4A6B8AFF),
        ambientColor = Color(0x1C4A6EFF)
    )
    .clip(RoundedCornerShape(cornerRadius))
    .background(brush)
    .border(
        width = 1.0.dp,
        brush = Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.95f),
                Color(0xFF5A78F0).copy(alpha = 0.45f)
            )
        ),
        shape = RoundedCornerShape(cornerRadius)
    )
    .drawWithContent {
        drawContent()
        val sheenH = size.height * 0.46f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.45f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = sheenH
            ),
            size = Size(size.width, sheenH),
            cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
        )
    }

/** Alias for backwards compatibility */
fun Modifier.appleGlossyButton(
    brush: Brush = AppleGlassActiveGradient,
    cornerRadius: Dp = 100.dp,
    elevation: Dp = 6.dp
): Modifier = this.appleGlassButton(
    brush = brush,
    cornerRadius = cornerRadius,
    elevation = elevation
)

/**
 * Apple Circular Glass Lens (for circular buttons, close icons, profile badges).
 */
fun Modifier.appleGlassCircle(
    elevation: Dp = 5.dp,
    gradient: Brush = AppleGlassPillGradient,
    backgroundColor: Color? = null,
    shadowColor: Color = Color(0x22556080)
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = CircleShape,
        spotColor = shadowColor,
        ambientColor = Color(0x103E4460)
    )
    .clip(CircleShape)
    .background(backgroundColor?.let { Brush.linearGradient(listOf(it, it)) } ?: gradient)
    .border(
        width = 1.0.dp,
        brush = Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.92f),
                Color(0xFFCBC6E2).copy(alpha = 0.30f)
            )
        ),
        shape = CircleShape
    )
    .drawWithContent {
        drawContent()
        val sheenH = size.height * 0.48f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.45f),
                    Color.White.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = sheenH
            ),
            size = Size(size.width, sheenH),
            cornerRadius = CornerRadius(size.width / 2, size.width / 2)
        )
    }

/**
 * Apple Frosted Glass Inset Trough (for Search Bars, text inputs, scrubber tracks).
 */
fun Modifier.appleGlassInset(
    cornerRadius: Dp = 100.dp,
    backgroundColor: Color = AppleGlassUltraThin
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .background(backgroundColor)
    .border(
        width = 1.0.dp,
        brush = Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.85f),
                Color(0xFFD0CCE0).copy(alpha = 0.35f)
            )
        ),
        shape = RoundedCornerShape(cornerRadius)
    )
    .drawWithContent {
        drawContent()
        val innerSheenH = size.height * 0.32f
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0x12000000),
                    Color(0x04000000),
                    Color.Transparent
                ),
                startY = 0f,
                endY = innerSheenH
            ),
            size = Size(size.width, innerSheenH),
            cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
        )
    }

/**
 * Soft Ambient Colored Backlight Glow.
 */
fun Modifier.appleGlassGlow(
    color: Color = AppleGlassBlue,
    alpha: Float = 0.30f,
    blurRadius: Dp = 18.dp,
    offsetY: Dp = 4.dp
): Modifier = this.drawBehind {
    val transparentColor = color.copy(alpha = 0f).toArgb()
    val shadowColor = color.copy(alpha = alpha).toArgb()
    this.drawIntoCanvas {
        val paint = Paint()
        val frameworkPaint = paint.asFrameworkPaint()
        frameworkPaint.color = transparentColor
        frameworkPaint.setShadowLayer(
            blurRadius.toPx(),
            0f,
            offsetY.toPx(),
            shadowColor
        )
        it.drawRoundRect(
            0f,
            0f,
            this.size.width,
            this.size.height,
            this.size.height / 2,
            this.size.height / 2,
            paint
        )
    }
}

/** Alias for backwards compatibility */
fun Modifier.ClayPrimaryGlow(
    alpha: Float = 0.30f,
    blurRadius: Dp = 16.dp,
    offsetY: Dp = 4.dp
): Modifier = this.appleGlassGlow(
    color = ClayPrimary,
    alpha = alpha,
    blurRadius = blurRadius,
    offsetY = offsetY
)
