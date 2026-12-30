package com.samhith.aurio.ui.components

import android.graphics.BlurMaskFilter
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samhith.aurio.ui.theme.AppleGlassActiveGradient
import com.samhith.aurio.ui.theme.ClayAccentText
import com.samhith.aurio.ui.theme.ClayInactiveIcon
import com.samhith.aurio.ui.theme.ClayOnPrimary
import com.samhith.aurio.ui.theme.ClaySecondaryLabel
import com.samhith.aurio.ui.theme.appleGlassCircle
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class HomeTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    LISTEN_TOGETHER("Listen", Icons.Default.People),
    LIBRARY("Library", Icons.Default.LibraryMusic),
    PROFILE("Profile", Icons.Default.Person)
}

private val BarHeight = 64.dp
private val BubbleRadius = 24.dp
private val BubbleCenterY = 4.dp                 // below the top edge of the bar
private val Overhang = BubbleRadius - BubbleCenterY + 2.dp
private val SideMargin = 12.dp
private val BottomMargin = 8.dp
private val TabsInset = 28.dp                    // keeps the curve clear of the rounded ends
private val CurveGap = 6.dp                      // even space between the bubble and the curve
private val HeldGrowth = 2.dp
private val Shoulder = 12.dp                     // radius of the soft turn from the edge into the curve
private val MaxCorner = 30.dp

/** The room a screen leaves free at its bottom for the shared bar (add navigationBarsPadding). */
val BottomNavBarSpace = Overhang + BarHeight + BottomMargin

/** Lets the page fade out behind the mini player and the bar, so nothing shows through the curve. */
fun Modifier.bottomFade(): Modifier = background(
    Brush.verticalGradient(
        0f to Color(0x00F4F2F8),
        0.45f to Color(0xF2F4F2F8),
        0.6f to Color(0xFFF4F2F8)
    )
)

/**
 * The one bottom bar of the app. A gold bubble sits in a round curve cut into the bar.
 * Tap a tab, or hold the bubble and slide it: the bubble and the curve follow the finger
 * together and settle on the nearest tab when it lets go.
 */
@Composable
fun CurvedBottomNavBar(
    selectedTab: HomeTab,
    onTabSelected: (HomeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = HomeTab.entries
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val currentTab by rememberUpdatedState(selectedTab)
    val currentOnTabSelected by rememberUpdatedState(onTabSelected)

    // Where the bubble is, counted in tabs. Only read while drawing, so moving it never recomposes the bar.
    val position = remember { Animatable(selectedTab.ordinal.toFloat()) }
    val held = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }

    val settle = spring<Float>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
    LaunchedEffect(selectedTab) {
        if (!isDragging) position.animateTo(selectedTab.ordinal.toFloat(), settle)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = SideMargin, end = SideMargin, bottom = BottomMargin)
            .height(Overhang + BarHeight)
    ) {
        val density = LocalDensity.current
        val tabWidth = (maxWidth - TabsInset * 2) / tabs.size
        val tabWidthPx = with(density) { tabWidth.toPx() }
        val insetPx = with(density) { TabsInset.toPx() }

        fun centerX(): Float =
            insetPx + tabWidthPx * (position.value.coerceIn(0f, tabs.lastIndex.toFloat()) + 0.5f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(tabWidthPx) {
                    awaitEachGesture {
                        // Initial pass: a slide is recognised before the tab under the finger takes it as a tap
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (abs(down.position.x - centerX()) > tabWidthPx / 2f) return@awaitEachGesture

                        scope.launch { held.animateTo(1f, spring(stiffness = Spring.StiffnessMedium)) }
                        val startPosition = position.value
                        var target = startPosition
                        var lastTab = startPosition.roundToInt()
                        var moved = false
                        var cancelled = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) {
                                cancelled = true
                                break
                            }
                            val dx = change.position.x - down.position.x
                            if (!moved && abs(dx) > viewConfiguration.touchSlop) {
                                moved = true
                                isDragging = true
                            }
                            if (moved) {
                                change.consume()
                                target = (startPosition + dx / tabWidthPx).coerceIn(0f, tabs.lastIndex.toFloat())
                                val goal = target
                                scope.launch { position.snapTo(goal) }
                                if (target.roundToInt() != lastTab) {
                                    lastTab = target.roundToInt()
                                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                            }
                            if (!change.pressed) break
                        }
                        isDragging = false
                        scope.launch { held.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) }
                        if (moved) {
                            val tab = if (cancelled) currentTab else tabs[target.roundToInt()]
                            scope.launch { position.animateTo(tab.ordinal.toFloat(), settle) }
                            if (tab != currentTab) currentOnTabSelected(tab)
                        }
                    }
                }
        ) {
            // The bar with its curve
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(BarHeight)
                    .drawWithCache {
                        val path = Path()
                        val shadow = Paint().asFrameworkPaint().apply {
                            isAntiAlias = true
                            color = android.graphics.Color.argb(70, 110, 104, 140)
                            maskFilter = BlurMaskFilter(9.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                        }
                        val fill = Brush.verticalGradient(listOf(Color.White, Color(0xFFF4F2F8), Color(0xFFEAE6F4)))
                        val rim = Brush.verticalGradient(listOf(Color.White, Color(0xFFD6D3E4)))
                        val rimStroke = Stroke(1.dp.toPx())
                        val restRadius = (BubbleRadius + CurveGap).toPx()
                        val shoulder = Shoulder.toPx()
                        val centerY = BubbleCenterY.toPx()
                        val widest = curveHalfWidth(restRadius + HeldGrowth.toPx(), shoulder, centerY)
                        // The rounded ends give way before the curve does, so it stays round on the outer tabs too
                        val corner = (insetPx + tabWidthPx / 2f - widest).coerceIn(0f, MaxCorner.toPx())
                        onDrawBehind {
                            path.setCurvedBar(
                                width = size.width,
                                height = size.height,
                                corner = corner,
                                centerX = centerX(),
                                centerY = centerY,
                                radius = restRadius + HeldGrowth.toPx() * held.value,
                                shoulder = shoulder
                            )
                            drawIntoCanvas { canvas ->
                                canvas.nativeCanvas.save()
                                canvas.nativeCanvas.translate(0f, 3.dp.toPx())
                                canvas.nativeCanvas.drawPath(path.asAndroidPath(), shadow)
                                canvas.nativeCanvas.restore()
                            }
                            drawPath(path, fill)
                            drawPath(path, rim, style = rimStroke)
                        }
                    }
            )

            // The gold bubble
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (centerX() - BubbleRadius.toPx()).roundToInt(),
                            (Overhang + BubbleCenterY - BubbleRadius).roundToPx()
                        )
                    }
                    .size(BubbleRadius * 2)
                    .graphicsLayer {
                        val s = 1f + 0.06f * held.value
                        scaleX = s
                        scaleY = s
                    }
                    .appleGlassCircle(
                        elevation = 7.dp,
                        gradient = AppleGlassActiveGradient,
                        shadowColor = Color(0x88AF8756)
                    )
            ) {
                tabs.forEach { tab ->
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = ClayOnPrimary,
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer {
                                val near = (1f - 1.6f * abs(position.value - tab.ordinal)).coerceIn(0f, 1f)
                                alpha = near
                                scaleX = 0.6f + 0.4f * near
                                scaleY = 0.6f + 0.4f * near
                            }
                    )
                }
            }

            // The tabs. Labels never move; the icon gives way as the curve arrives.
            tabs.forEach { tab ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = TabsInset + tabWidth * tab.ordinal)
                        .width(tabWidth)
                        .height(BarHeight)
                        .selectable(
                            selected = tab == selectedTab,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                            onClick = { onTabSelected(tab) }
                        )
                ) {
                    fun distance() = abs(position.value - tab.ordinal)
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = ClayInactiveIcon,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = 13.dp)
                            .size(22.dp)
                            .graphicsLayer {
                                val shown = ((distance() - 0.5f) / 0.4f).coerceIn(0f, 1f)
                                alpha = shown
                                translationY = (1f - shown) * 6.dp.toPx()
                            }
                    )
                    val labelPlace = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 9.dp)
                    NavLabel(tab.label, isActive = false, labelPlace.graphicsLayer {
                        alpha = distance().coerceIn(0f, 1f)
                    })
                    NavLabel(tab.label, isActive = true, labelPlace.clearAndSetSemantics { }.graphicsLayer {
                        alpha = (1f - distance()).coerceIn(0f, 1f)
                    })
                }
            }
        }
    }
}

@Composable
private fun NavLabel(text: String, isActive: Boolean, modifier: Modifier) {
    Text(
        text = text,
        color = if (isActive) ClayAccentText else ClaySecondaryLabel,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFamily = FontFamily.SansSerif,
        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
    )
}

/** Half the width the curve takes from the top edge, shoulders included. */
private fun curveHalfWidth(radius: Float, shoulder: Float, centerY: Float): Float {
    val reach = radius + shoulder
    val drop = shoulder - centerY
    return sqrt(reach * reach - drop * drop)
}

/**
 * A bar with round ends and a curve made of three true arcs: a soft shoulder, a round cradle
 * that shares its centre with the bubble, and a second shoulder. Each arc meets the next one
 * without a corner.
 */
private fun Path.setCurvedBar(
    width: Float,
    height: Float,
    corner: Float,
    centerX: Float,
    centerY: Float,
    radius: Float,
    shoulder: Float
) {
    val half = curveHalfWidth(radius, shoulder, centerY)
    // How far each shoulder turns before it hands over to the cradle
    val turn = Math.toDegrees(acos(((shoulder - centerY) / (radius + shoulder)).toDouble())).toFloat()
    val endCorner = corner.coerceAtMost(height / 2f)

    reset()
    moveTo(endCorner, 0f)
    lineTo(centerX - half, 0f)
    arcTo(circle(centerX - half, shoulder, shoulder), -90f, turn, false)
    arcTo(circle(centerX, centerY, radius), 90f + turn, -2f * turn, false)
    arcTo(circle(centerX + half, shoulder, shoulder), -90f - turn, turn, false)
    lineTo(width - endCorner, 0f)
    arcTo(circle(width - endCorner, endCorner, endCorner), -90f, 90f, false)
    val low = height / 2.4f
    lineTo(width, height - low)
    arcTo(circle(width - low, height - low, low), 0f, 90f, false)
    lineTo(low, height)
    arcTo(circle(low, height - low, low), 90f, 90f, false)
    lineTo(0f, endCorner)
    arcTo(circle(endCorner, endCorner, endCorner), 180f, 90f, false)
    close()
}

private fun circle(x: Float, y: Float, r: Float) = Rect(center = Offset(x, y), radius = r)
