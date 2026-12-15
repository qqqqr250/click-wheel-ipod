package com.ipod.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ipod.player.data.Album
import com.ipod.player.player.Player
import kotlin.math.abs
import kotlin.math.min

@Composable
fun IpodCoverFlowScreen(
    albums: List<Album>,
    selectedIndex: Int,
    style: CoverFlowStyle = CoverFlowStyle.Original,
    modifier: Modifier = Modifier,
) {
    val big = style == CoverFlowStyle.Big
    val battery = rememberBatteryLevel()
    val playing = Player.isPlaying

    BoxWithConstraints(modifier) {
        val statusH = maxHeight * 0.155f
        val contentH = maxHeight - statusH
        val screenW = maxWidth
        val animatedIndex by animateFloatAsState(
            targetValue = selectedIndex.toFloat(),
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
            label = "cover-flow-position",
        )

        Column(Modifier.fillMaxSize()) {
            StatusBar("Cover Flow", playing, battery, statusH)

            if (albums.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No albums found",
                        color = IpodColors.ScreenDim,
                        fontSize = (contentH.value * 0.065f).sp,
                    )
                }
            } else {
                val selected = selectedIndex.coerceIn(0, albums.lastIndex)
                val album = albums[selected]
                val carouselH = if (big) contentH * 0.73f else contentH * 0.67f
                val cover = if (big) {
                    min(screenW.value * 0.62f, carouselH.value * 0.90f).dp
                } else {
                    min(screenW.value * 0.42f, carouselH.value * 0.82f).dp
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(carouselH)
                ) {
                    albums.withIndex()
                        .filter { abs(it.index - animatedIndex) <= (if (big) 1.7f else 2.3f) }
                        .sortedByDescending { abs(it.index - animatedIndex) }
                        .forEach { (index, item) ->
                            CoverFlowItem(
                                album = item,
                                distance = index - animatedIndex,
                                cover = cover,
                                big = big,
                            )
                        }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = screenW * 0.10f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = album.title,
                        color = IpodColors.ScreenText,
                        fontSize = (contentH.value * 0.055f).sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = album.artist,
                        color = IpodColors.ScreenDim,
                        fontSize = (contentH.value * 0.042f).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.CoverFlowItem(
    album: Album,
    distance: Float,
    cover: Dp,
    big: Boolean,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val song = album.songs.firstOrNull()
    val art by produceState<ImageBitmap?>(
        initialValue = null,
        song?.id,
        song?.artworkUrl,
    ) {
        value = song?.let { ArtworkCache.load(context, it) }
    }

    val away = abs(distance)
    val scale = (1f - away * (if (big) 0.17f else 0.13f)).coerceIn(0.55f, 1f)
    val alpha = (1f - away * 0.20f).coerceIn(0.26f, 1f)
    val rotation = (-distance * (if (big) 30f else 40f)).coerceIn(-58f, 58f)
    val translate = with(density) { (cover * (if (big) 0.82f else 0.68f) * distance).toPx() }
    val camera = with(density) { 12f * density.density }

    Column(
        modifier = Modifier
            .align(Alignment.Center)
            .size(cover, cover * 1.20f)
            .graphicsLayer {
                translationX = translate
                scaleX = scale
                scaleY = scale
                rotationY = rotation
                cameraDistance = camera
                transformOrigin = TransformOrigin(0.5f, 0.42f)
                this.alpha = alpha
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CoverArt(art, cover)
        Spacer(Modifier.height(cover * 0.025f))
        CoverReflection(art, cover)
    }
}

@Composable
internal fun CoverArt(art: ImageBitmap?, size: Dp) {
    val shape = RoundedCornerShape(size * 0.05f)
    if (art != null) {
        Image(
            bitmap = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(shape),
        )
    } else {
        Box(
            Modifier
                .size(size)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF3C4048), Color(0xFF22252B))
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            NoteGlyph(size * 0.28f, Color(0xFF9BA1AC))
        }
    }
}

@Composable
internal fun CoverReflection(art: ImageBitmap?, size: Dp) {
    val height = size * 0.18f
    if (art == null) return
    Box(
        Modifier
            .width(size)
            .height(height)
            .clip(RoundedCornerShape(size * 0.02f))
    ) {
        Image(
            bitmap = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.24f,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { scaleY = -1f },
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, IpodColors.ScreenBg)
                    )
                )
        )
    }
}
