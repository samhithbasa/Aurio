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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 3D Claymorphic Card Modifier.
 * Produces an inflated, puffy matte clay surface with:
 * - Dual layered soft ambient and directional drop shadows
 * - Top-left light catch highlight
 * - Smooth clay surface gradient
 */
fun Modifier.clayCard(
    cornerRadius: Dp = 24.dp,
    elevation: Dp = 6.dp,
    gradient: Brush = AppleGlassCardGradient,
    backgroundColor: Color? = null,
    borderAlpha: Float = 0.90f
): Modifier = this
    .shadow(
        elevation = elevation,
        shape = RoundedCornerShape(cornerRadius),
        spotColor = Color(0x209691B1),
        ambientColor = Color(0x10504B66)
    )
    .clip(RoundedCornerShape(cornerRadius))
    .background(backgroundColor?.let { Brush.linearGradient(listOf(it, it)) } ?: gradient)
    .border(
        width = 1.0.dp,
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.88f * borderAlpha),
                Color.White.copy(alpha = 0.40f * borderAlpha),
                Color(0xFFB3AEC2).copy(alpha = 0.22f * borderAlpha)
            ),
            start = Offset(0f, 0f),
            end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        ),
        shape = RoundedCornerShape(cornerRadius)
    )
    .drawWithContent {
        drawContent()
        // Top-left diffuse glass highlight sheen
        val highlightHeight = size.height * 0.46f
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.42f),
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                start = Offset(0f, 0f),
                end = Offset(size.width * 0.70f, highlightHeight)
            ),
            size = Size(size.width, highlightHeight),
            cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
        )
    }

/**
 * 3D Claymorphic Pill Modifier (for category filters, chips, toggle bars).
 * - Selected: Vibrant inflated Periwinkle Clay with soft colored glow
 * - Unselected: Soft White 3D Clay with subtle drop shadow
 */
fun Modifier.clayPill(
    isSelected: Boolean = true,
    cornerRadius: Dp = 100.dp,
    elevation: Dp = if (isSelected) 6.dp else 2.dp,
    selectedGradient: Brush = AppleGlassActiveGradient,
    unselectedGradient: Brush = AppleGlassPillGradient
): Modifier = this.appleGlassPill(
    isSelected = isSelected,
    cornerRadius = cornerRadius,
    elevation = elevation,
    selectedGradient = selectedGradient,
    unselectedGradient = unselectedGradient
)

/**
 * 3D Tactile Glass Button (for CTAs like "Create Room", "Join", "Import").
 */
fun Modifier.clayButton(
    gradient: Brush = AppleGlassActiveGradient,
    cornerRadius: Dp = 100.dp,
    elevation: Dp = 6.dp,
    backgroundColor: Color? = null
): Modifier = this.appleGlassButton(
    brush = backgroundColor?.let { androidx.compose.ui.graphics.SolidColor(it) } ?: gradient,
    cornerRadius = cornerRadius,
    elevation = elevation
)

/**
 * Apple Circular Glass Lens Modifier (for circular icon buttons, avatars, bubble indicators).
 */
fun Modifier.clayCircle(
    elevation: Dp = 5.dp,
    gradient: Brush = AppleGlassPillGradient,
    backgroundColor: Color? = null,
    shadowColor: Color = Color(0x229691B1)
): Modifier = this.appleGlassCircle(
    elevation = elevation,
    gradient = gradient,
    backgroundColor = backgroundColor,
    shadowColor = shadowColor
)

/**
 * Apple Frosted Glass Inset Trough Modifier (for Search Bar, Input Fields, Track Troughs).
 */
fun Modifier.clayInset(
    cornerRadius: Dp = 100.dp,
    backgroundColor: Color = AppleGlassUltraThin
): Modifier = this.appleGlassInset(
    cornerRadius = cornerRadius,
    backgroundColor = backgroundColor
)

/**
 * Soft Ambient Colored Glow for Clay Elements.
 */
fun Modifier.clayGlow(
    color: Color = ClayPrimary,
    alpha: Float = 0.30f,
    blurRadius: Dp = 16.dp,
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
