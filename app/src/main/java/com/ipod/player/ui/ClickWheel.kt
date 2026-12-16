package com.ipod.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

private enum class Zone { None, Center, Menu, Next, PlayPause, Previous }

private class WheelActions(
    val onTurn: (Float) -> Unit,
    val onScroll: (Int) -> Unit,
    val onMenu: () -> Unit,
    val onSelect: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onPlayPause: () -> Unit,
)

@Composable
fun ClickWheel(
    size: Dp,
    onTurn: (Float) -> Unit,
    onScroll: (Int) -> Unit,
    onMenu: () -> Unit,
    onSelect: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPlayPause: () -> Unit,
    hapticsEnabled: Boolean = true,
    tickDegrees: Float = 20f,
    modifier: Modifier = Modifier,
) {
    var pressed by remember { mutableStateOf(Zone.None) }
    val haptics = LocalHapticFeedback.current
    val hapticsEnabledState = rememberUpdatedState(hapticsEnabled)
    val tickDegreesState = rememberUpdatedState(tickDegrees)
    val actions = rememberUpdatedState(
        WheelActions(
            onTurn = onTurn,
            onScroll = onScroll,
            onMenu = onMenu,
            onSelect = onSelect,
            onPrevious = onPrevious,
            onNext = onNext,
            onPlayPause = onPlayPause,
        )
    )
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
    }

    Box(modifier.size(size).clip(CircleShape)) {
        Canvas(Modifier.fillMaxSize()) {
            drawWheel(pressed, labelPaint)
        }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    wheelGestures(
                        actions = actions,
                        haptics = haptics,
                        hapticsEnabled = { hapticsEnabledState.value },
                        tickDegrees = { tickDegreesState.value },
                        onPressedChange = { pressed = it },
                    )
                }
        )
    }
}

private suspend fun PointerInputScope.wheelGestures(
    actions: androidx.compose.runtime.State<WheelActions>,
    haptics: HapticFeedback,
    hapticsEnabled: () -> Boolean,
    tickDegrees: () -> Float,
    onPressedChange: (Zone) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    val w = size.width.toFloat()
    val h = size.height.toFloat()
    val cx = w / 2f
    val cy = h / 2f
    val radius = min(w, h) / 2f
    val centerRadius = radius * 0.355f
    val slop = 10f * density

    val downDx = down.position.x - cx
    val downDy = down.position.y - cy
    val downDist = hypot(downDx, downDy)
    val zone = zoneFor(down.position, w, h, centerRadius)
    onPressedChange(zone)

    var lastAngle = atan2(downDy, downDx)
    var accumulated = 0f
    var totalMove = 0f
    var lastX = down.position.x
    var lastY = down.position.y
    var lastTime = down.uptimeMillis

    try {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break

            val p = change.position
            val move = hypot(p.x - lastX, p.y - lastY)
            totalMove += move

            if (downDist > centerRadius * 1.05f && move > 0f) {
                val angle = atan2(p.y - cy, p.x - cx)
                var deltaDegrees = Math.toDegrees((angle - lastAngle).toDouble()).toFloat()
                if (deltaDegrees > 180f) deltaDegrees -= 360f
                if (deltaDegrees < -180f) deltaDegrees += 360f
                lastAngle = angle

                val now = change.uptimeMillis
                val dt = (now - lastTime).coerceAtLeast(1L)
                val speed = abs(deltaDegrees) / dt // degrees per millisecond
                val acceleration = 1f + (speed * 4f).coerceIn(0f, 1.8f)
                accumulated += deltaDegrees * acceleration
                lastTime = now

                actions.value.onTurn(deltaDegrees * acceleration)

                val steps = (accumulated / tickDegrees()).toInt()
                if (steps != 0) {
                    actions.value.onScroll(steps)
                    accumulated -= steps * tickDegrees()
                    if (hapticsEnabled()) hapticTick(haptics)
                    repeat(abs(steps).coerceAtMost(4)) { WheelSound.play() }
                }
            }

            lastX = p.x
            lastY = p.y
            change.consume()
        }
    } finally {
        onPressedChange(Zone.None)
    }

    if (totalMove < slop) {
        if (hapticsEnabled() && zone != Zone.None) {
            hapticTick(haptics)
        }
        when (zone) {
            Zone.Center -> {
                WheelSound.play()
                actions.value.onSelect()
            }

            Zone.Menu -> {
                WheelSound.play()
                actions.value.onMenu()
            }

            Zone.Previous -> {
                WheelSound.play()
                actions.value.onPrevious()
            }

            Zone.Next -> {
                WheelSound.play()
                actions.value.onNext()
            }

            Zone.PlayPause -> {
                WheelSound.play()
                actions.value.onPlayPause()
            }

            Zone.None -> Unit
        }
    }
}

private fun hapticTick(haptics: HapticFeedback) {
    // Direct vibrator first; Compose's built-in feedback is a fallback for
    // devices where the vibrator service cannot be reached.
    if (!WheelHaptics.tick()) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

private fun zoneFor(pos: Offset, w: Float, h: Float, centerRadius: Float): Zone {
    val dx = pos.x - w / 2f
    val dy = pos.y - h / 2f
    val dist = hypot(dx, dy)
    if (dist > min(w, h) / 2f * 1.02f) return Zone.None
    if (dist <= centerRadius) return Zone.Center
    val degrees = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
    return when {
        degrees > -135f && degrees <= -45f -> Zone.Menu       // top
        degrees > -45f && degrees <= 45f -> Zone.Next        // right
        degrees > 45f && degrees <= 135f -> Zone.PlayPause   // bottom
        else -> Zone.Previous                                // left
    }
}

private fun DrawScope.drawWheel(pressed: Zone, paint: Paint) {
    val w = size.width
    val h = size.height
    val radius = min(w, h) / 2f
    val c = Offset(w / 2f, h / 2f)
    val centerRadius = radius * 0.355f

    // Wheel body
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(IpodColors.WheelLight, IpodColors.WheelMid, IpodColors.WheelDark),
            center = c,
            radius = radius,
        ),
        radius = radius,
        center = c,
    )
    drawCircle(
        color = IpodColors.WheelEdge,
        radius = radius,
        center = c,
        style = Stroke(radius * 0.018f),
    )
    drawCircle(
        color = IpodColors.WheelHighlight,
        radius = radius - radius * 0.03f,
        center = c,
        style = Stroke(radius * 0.012f),
    )

    // Groove between ring and center button
    drawCircle(
        color = IpodColors.WheelGroove,
        radius = centerRadius + radius * 0.014f,
        center = c,
        style = Stroke(radius * 0.014f),
    )

    // Center button
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(IpodColors.WheelCenterTop, IpodColors.WheelCenterBottom),
            center = c,
            radius = centerRadius,
        ),
        radius = centerRadius,
        center = c,
    )
    drawCircle(
        color = IpodColors.WheelEdge,
        radius = centerRadius,
        center = c,
        style = Stroke(radius * 0.009f),
    )

    // Touch feedback
    when (pressed) {
        Zone.Center -> drawCircle(IpodColors.WheelTouch, radius = centerRadius, center = c)
        Zone.Menu -> drawCircle(
            IpodColors.WheelTouch, radius = radius * 0.24f,
            center = Offset(c.x, c.y - radius * 0.64f),
        )
        Zone.PlayPause -> drawCircle(
            IpodColors.WheelTouch, radius = radius * 0.24f,
            center = Offset(c.x, c.y + radius * 0.64f),
        )
        Zone.Previous -> drawCircle(
            IpodColors.WheelTouch, radius = radius * 0.24f,
            center = Offset(c.x - radius * 0.64f, c.y),
        )
        Zone.Next -> drawCircle(
            IpodColors.WheelTouch, radius = radius * 0.24f,
            center = Offset(c.x + radius * 0.64f, c.y),
        )
        Zone.None -> Unit
    }

    // MENU label
    val textSize = radius * 0.15f
    paint.textSize = textSize
    paint.color = IpodColors.WheelLabel.toArgb()
    drawContext.canvas.nativeCanvas.drawText(
        "MENU",
        c.x,
        c.y - radius * 0.64f + textSize * 0.36f,
        paint,
    )

    val glyph = radius * 0.125f
    drawPlayPauseGlyph(Offset(c.x, c.y + radius * 0.64f), glyph, IpodColors.WheelLabel)
    drawNextGlyph(Offset(c.x + radius * 0.64f, c.y), glyph, IpodColors.WheelLabel)
    scale(scaleX = -1f, scaleY = 1f, pivot = Offset(c.x - radius * 0.64f, c.y)) {
        drawNextGlyph(Offset(c.x - radius * 0.64f, c.y), glyph, IpodColors.WheelLabel)
    }
}

private fun DrawScope.drawPlayPauseGlyph(center: Offset, s: Float, color: Color) {
    val left = center.x - s * 1.05f
    val top = center.y - s * 0.5f
    val triangle = Path().apply {
        moveTo(left, top)
        lineTo(left + s * 0.85f, center.y)
        lineTo(left, top + s)
        close()
    }
    drawPath(triangle, color)

    val barW = s * 0.22f
    val bar1 = left + s * 1.05f
    val bar2 = bar1 + barW + s * 0.2f
    drawRect(color, topLeft = Offset(bar1, top), size = Size(barW, s))
    drawRect(color, topLeft = Offset(bar2, top), size = Size(barW, s))
}

private fun DrawScope.drawNextGlyph(center: Offset, s: Float, color: Color) {
    val top = center.y - s * 0.5f
    val triangleW = s * 0.6f
    val total = triangleW * 1.86f + s * 0.2f
    var x = center.x - total / 2f
    repeat(2) {
        val p = Path().apply {
            moveTo(x, top)
            lineTo(x + triangleW, center.y)
            lineTo(x, top + s)
            close()
        }
        drawPath(p, color)
        x += triangleW * 0.86f
    }
    drawRect(
        color,
        topLeft = Offset(x + triangleW * 0.14f, top),
        size = Size(s * 0.18f, s),
    )
}
