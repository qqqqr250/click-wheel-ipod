package com.ipod.player.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class TutorialZone { Scroll, Menu, Center, Playback }

private class TutorialStep(
    val title: String,
    val body: String,
    val zone: TutorialZone,
)

private val tutorialSteps = listOf(
    TutorialStep(
        title = "Turn the wheel",
        body = "Drag around the outer ring to scroll. A faster turn moves " +
            "further, just like the real click wheel.",
        zone = TutorialZone.Scroll,
    ),
    TutorialStep(
        title = "Press MENU",
        body = "The top of the wheel goes back one screen. Android's back " +
            "gesture does the same thing.",
        zone = TutorialZone.Menu,
    ),
    TutorialStep(
        title = "Choose",
        body = "Press the centre button to open the highlighted menu or play " +
            "the selected song.",
        zone = TutorialZone.Center,
    ),
    TutorialStep(
        title = "Playback",
        body = "The bottom button plays or pauses, and the sides skip tracks. " +
            "On Now Playing, turn the wheel to change volume.",
        zone = TutorialZone.Playback,
    ),
)

@Composable
fun TutorialOverlay(onDone: () -> Unit) {
    var page by remember { mutableIntStateOf(0) }
    val step = tutorialSteps[page]

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xCC000000)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.90f)
                .clip(RoundedCornerShape(22.dp))
                .background(IpodColors.ScreenBg)
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Using your iPod",
                color = IpodColors.ScreenText,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            TutorialWheel(zone = step.zone, size = 196.dp)
            Spacer(Modifier.height(14.dp))
            Text(
                text = step.title,
                color = IpodColors.ScreenText,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = step.body,
                color = IpodColors.ScreenDim,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tutorialSteps.indices.forEach { index ->
                    Box(
                        Modifier
                            .size(if (index == page) 7.dp else 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == page) IpodColors.SelectBottom
                                else IpodColors.ScreenDim.copy(alpha = 0.35f)
                            )
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDone) {
                    Text("Skip", color = IpodColors.ScreenDim)
                }
                TextButton(
                    onClick = {
                        if (page == tutorialSteps.lastIndex) onDone() else page++
                    }
                ) {
                    Text(
                        text = if (page == tutorialSteps.lastIndex) "Done" else "Next",
                        color = IpodColors.SelectBottom,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawRingSegment(
    center: Offset,
    radius: Float,
    innerRadius: Float,
    start: Float,
    sweep: Float,
    color: Color,
) {
    val mid = (radius + innerRadius) / 2f
    drawArc(
        color = color,
        startAngle = start,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = Offset(center.x - mid, center.y - mid),
        size = Size(mid * 2f, mid * 2f),
        style = Stroke(radius - innerRadius),
    )
}

@Composable
private fun TutorialWheel(zone: TutorialZone, size: Dp) {
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
    }
    val accent = IpodColors.SelectBottom

    Box(Modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = this.size.minDimension / 2f
            val centerRadius = radius * 0.355f

            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFFCFCFD), Color(0xFFEDEDF0), Color(0xFFC8C8CF)),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
            drawCircle(
                color = Color(0x33000000),
                radius = radius,
                center = center,
                style = Stroke(radius * 0.02f),
            )
            drawCircle(
                color = Color(0x2FFFFFFF),
                radius = radius - radius * 0.03f,
                center = center,
                style = Stroke(radius * 0.014f),
            )
            drawCircle(
                color = Color(0x14000000),
                radius = centerRadius + radius * 0.014f,
                center = center,
                style = Stroke(radius * 0.014f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color.White, Color(0xFFF1F1F4)),
                    center = center,
                    radius = centerRadius,
                ),
                radius = centerRadius,
                center = center,
            )
            drawCircle(
                color = Color(0x33000000),
                radius = centerRadius,
                center = center,
                style = Stroke(radius * 0.01f),
            )

            when (zone) {
                TutorialZone.Scroll -> {
                    drawArc(
                        color = accent.copy(alpha = 0.35f),
                        startAngle = -80f,
                        sweepAngle = 210f,
                        useCenter = false,
                        topLeft = Offset(
                            center.x - radius * 0.80f,
                            center.y - radius * 0.80f,
                        ),
                        size = Size(radius * 1.60f, radius * 1.60f),
                        style = Stroke(radius * 0.10f),
                    )
                    val angle = Math.toRadians(-35.0)
                    drawCircle(
                        color = accent,
                        radius = radius * 0.065f,
                        center = Offset(
                            center.x + radius * 0.80f * kotlin.math.cos(angle).toFloat(),
                            center.y + radius * 0.80f * kotlin.math.sin(angle).toFloat(),
                        ),
                    )
                }

                TutorialZone.Menu -> drawRingSegment(
                    center = center,
                    radius = radius,
                    innerRadius = centerRadius + radius * 0.014f,
                    start = 225f,
                    sweep = 90f,
                    color = accent.copy(alpha = 0.30f),
                )

                TutorialZone.Center -> drawCircle(
                    color = accent.copy(alpha = 0.30f),
                    radius = centerRadius,
                    center = center,
                )

                TutorialZone.Playback -> {
                    drawRingSegment(
                        center = center,
                        radius = radius,
                        innerRadius = centerRadius + radius * 0.014f,
                        start = 45f,
                        sweep = 90f,
                        color = accent.copy(alpha = 0.30f),
                    )
                    drawRingSegment(
                        center = center,
                        radius = radius,
                        innerRadius = centerRadius + radius * 0.014f,
                        start = 135f,
                        sweep = 90f,
                        color = accent.copy(alpha = 0.18f),
                    )
                    drawRingSegment(
                        center = center,
                        radius = radius,
                        innerRadius = centerRadius + radius * 0.014f,
                        start = 315f,
                        sweep = 90f,
                        color = accent.copy(alpha = 0.18f),
                    )
                }
            }

            // MENU label, drawn on the canvas so it scales with the wheel.
            labelPaint.textSize = radius * 0.15f
            labelPaint.color = Color(0xFF74747A).toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                "MENU",
                center.x,
                center.y - radius * 0.64f + labelPaint.textSize * 0.36f,
                labelPaint,
            )
        }

        Text(
            text = "◀◀",
            color = Color(0xFF74747A),
            fontSize = (size.value * 0.062f).sp,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = size * 0.10f),
        )
        Text(
            text = "▶▶",
            color = Color(0xFF74747A),
            fontSize = (size.value * 0.062f).sp,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = size * 0.10f),
        )
        Text(
            text = "▶❙❙",
            color = Color(0xFF74747A),
            fontSize = (size.value * 0.062f).sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = size * 0.10f),
        )
    }
}
