package com.ipod.player.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.ipod.player.data.Song
import kotlin.math.min
import java.util.Locale

@Composable
fun IpodMenuScreen(
    title: String,
    rows: List<MenuRow>,
    selectedIndex: Int,
    startIndex: Int,
    splitScreen: Boolean = false,
    modifier: Modifier = Modifier,
    header: (@Composable (Dp) -> Unit)? = null,
    headerFraction: Float = 0.30f,
) {
    val battery = rememberBatteryLevel()
    val playing = com.ipod.player.player.Player.isPlaying

    BoxWithConstraints(modifier) {
        val statusH = maxHeight * 0.155f
        val headerH = if (header != null) maxHeight * headerFraction else 0.dp
        val visibleRows = if (header != null) 4 else VISIBLE_ROWS
        val rowH = (maxHeight - statusH - headerH) / visibleRows
        Column(Modifier.fillMaxSize()) {
            StatusBar(title, playing, battery, statusH)
            val end = min(startIndex + visibleRows, rows.size)
            if (splitScreen) {
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .weight(1.28f)
                            .fillMaxSize()
                            .background(IpodColors.ScreenBg)
                    ) {
                        header?.invoke(headerH)
                        for (i in startIndex until end) {
                            MenuRowView(
                                row = rows[i],
                                selected = i == selectedIndex,
                                rowHeight = rowH,
                                compact = true,
                            )
                        }
                    }
                    PreviewPane(
                        row = rows.getOrNull(selectedIndex),
                        modifier = Modifier.weight(1f).fillMaxSize(),
                    )
                }
            } else {
                header?.invoke(headerH)
                for (i in startIndex until end) {
                    MenuRowView(
                        row = rows[i],
                        selected = i == selectedIndex,
                        rowHeight = rowH,
                    )
                }
            }
        }
    }
}

@Composable
fun IpodInputScreen(
    title: String,
    value: String,
    placeholder: String,
    hint: String,
    busyMessage: String? = null,
    keyboardVisible: Boolean,
    shift: Boolean,
    symbols: Boolean,
    rows: List<MenuRow>,
    selectedIndex: Int,
    onValueChange: (String) -> Unit,
    onBackspace: () -> Unit,
    onToggleShift: () -> Unit,
    onToggleSymbols: () -> Unit,
    onShowKeyboard: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val battery = rememberBatteryLevel()
    val playing = com.ipod.player.player.Player.isPlaying
    BoxWithConstraints(modifier.background(IpodColors.ScreenBg)) {
        val w = maxWidth
        val h = maxHeight
        val statusH = h * 0.155f
        val fieldAreaH = h * 0.235f
        val keyboardH = h - statusH - fieldAreaH
        Column(Modifier.fillMaxSize()) {
            StatusBar(title, playing, battery, statusH)
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(fieldAreaH)
                    .padding(horizontal = w * 0.045f, vertical = fieldAreaH * 0.06f),
                verticalArrangement = Arrangement.Center,
            ) {
                val fieldH = fieldAreaH * 0.54f
                val shape = RoundedCornerShape(fieldH * 0.20f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(fieldH)
                        .clip(shape)
                        .background(IpodColors.Divider)
                        .border(1.dp, IpodColors.SelectBottom.copy(alpha = 0.55f), shape)
                        .clickable { onShowKeyboard() }
                        .padding(horizontal = fieldH * 0.22f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    val fontSize = (fieldH.value * 0.42f).sp
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = IpodColors.ScreenDim.copy(alpha = 0.75f),
                            fontSize = fontSize,
                            maxLines = 1,
                        )
                    } else {
                        val shown = if (value.length > 34) "…" + value.takeLast(33) else value
                        Text(
                            text = buildAnnotatedString {
                                append(shown)
                                if (keyboardVisible) {
                                    withStyle(SpanStyle(color = IpodColors.SelectBottom)) {
                                        append("|")
                                    }
                                }
                            },
                            color = IpodColors.ScreenText,
                            fontSize = fontSize,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.height(fieldAreaH * 0.08f))
                if (busyMessage != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(fieldAreaH * 0.06f),
                    ) {
                        val spinner = (fieldAreaH.value * 0.22f).dp
                        CircularProgressIndicator(
                            modifier = Modifier.size(spinner),
                            color = IpodColors.SelectBottom,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = busyMessage,
                            color = IpodColors.SelectBottom,
                            fontSize = (fieldAreaH.value * 0.15f).sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(
                        text = hint,
                        color = IpodColors.ScreenDim,
                        fontSize = (fieldAreaH.value * 0.15f).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (keyboardVisible) {
                InAppKeyboard(
                    shift = shift,
                    symbols = symbols,
                    onKey = { onValueChange(value + it) },
                    onBackspace = onBackspace,
                    onToggleShift = onToggleShift,
                    onToggleSymbols = onToggleSymbols,
                    onSpace = { onValueChange(value + " ") },
                    onDone = onDone,
                    modifier = Modifier.fillMaxWidth().height(keyboardH),
                )
            } else {
                val visible = min(rows.size, 4)
                val rowH = if (visible > 0) keyboardH / visible else keyboardH
                for (i in 0 until visible) {
                    MenuRowView(
                        row = rows[i],
                        selected = i == selectedIndex,
                        rowHeight = rowH,
                    )
                }
            }
        }
    }
}

@Composable
fun InAppKeyboard(
    shift: Boolean,
    symbols: Boolean,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onToggleShift: () -> Unit,
    onToggleSymbols: () -> Unit,
    onSpace: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val gap = 4.dp
        val rowH = (maxHeight - gap * 5) / 4
        val small = (rowH.value * 0.33f).sp
        Column(
            Modifier.fillMaxSize().padding(horizontal = 5.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            if (!symbols) {
                listOf(
                    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
                    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
                ).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        row.forEach { ch ->
                            val label = if (shift) ch.uppercase() else ch
                            IpodKey(label, 1f, rowH) { onKey(label) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    IpodKey("Shift", 1.4f, rowH, active = shift, fontSize = small, onClick = onToggleShift)
                    listOf("z", "x", "c", "v", "b", "n", "m").forEach { ch ->
                        val label = if (shift) ch.uppercase() else ch
                        IpodKey(label, 1f, rowH) { onKey(label) }
                    }
                    IpodKey("DEL", 1.5f, rowH, fontSize = small, onClick = onBackspace)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    IpodKey("123", 1.4f, rowH, fontSize = small, onClick = onToggleSymbols)
                    IpodKey("space", 5.2f, rowH, fontSize = small, onClick = onSpace)
                    IpodKey("Done", 2.0f, rowH, primary = true, fontSize = small, onClick = onDone)
                }
            } else {
                listOf(
                    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                    listOf("-", "_", "=", "+", "/", ":", ";", "?", "!", "'"),
                ).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        row.forEach { ch ->
                            IpodKey(ch, 1f, rowH) { onKey(ch) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    IpodKey("DEL", 1.5f, rowH, fontSize = small, onClick = onBackspace)
                    listOf(".", ",", "@", "#", "$", "%", "&", "*").forEach { ch ->
                        IpodKey(ch, 1f, rowH) { onKey(ch) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    IpodKey("ABC", 1.4f, rowH, fontSize = small, onClick = onToggleSymbols)
                    IpodKey("space", 5.2f, rowH, fontSize = small, onClick = onSpace)
                    IpodKey("Done", 2.0f, rowH, primary = true, fontSize = small, onClick = onDone)
                }
            }
        }
    }
}

@Composable
private fun RowScope.IpodKey(
    label: String,
    weight: Float,
    rowHeight: Dp,
    primary: Boolean = false,
    active: Boolean = false,
    fontSize: TextUnit? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(rowHeight * 0.22f)
    val background = when {
        primary -> IpodColors.SelectBottom
        active -> IpodColors.SelectTop
        else -> IpodColors.Divider
    }
    val foreground = if (primary || active) IpodColors.SelectText else IpodColors.ScreenText
    Box(
        Modifier
            .weight(weight)
            .height(rowHeight)
            .clip(shape)
            .background(background)
            .clickable {
                WheelSound.play()
                WheelHaptics.tick()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = foreground,
            fontSize = fontSize ?: (rowHeight.value * 0.46f).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
fun IpodMessageHeader(
    message: String,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .height(height)
            .padding(horizontal = height * 0.12f, vertical = height * 0.05f),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = IpodColors.ScreenDim,
            fontSize = (height.value * 0.105f).sp,
            lineHeight = (height.value * 0.155f).sp,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.verticalScroll(rememberScrollState()),
        )
    }
}

@Composable
fun IpodBusyScreen(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
) {
    val battery = rememberBatteryLevel()
    val playing = com.ipod.player.player.Player.isPlaying
    BoxWithConstraints(modifier.background(IpodColors.ScreenBg)) {
        val w = maxWidth
        val h = maxHeight
        val statusH = h * 0.155f
        Column(Modifier.fillMaxSize()) {
            StatusBar(title, playing, battery, statusH)
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = w * 0.08f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val spinner = min(w.value * 0.14f, h.value * 0.20f).dp
                CircularProgressIndicator(
                    modifier = Modifier.size(spinner),
                    color = IpodColors.SelectBottom,
                    strokeWidth = spinner * 0.11f,
                )
                Spacer(Modifier.height(h * 0.05f))
                Text(
                    text = message,
                    color = IpodColors.ScreenDim,
                    fontSize = (h.value * 0.062f).sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PreviewPane(row: MenuRow?, modifier: Modifier) {
    val nowPlaying = com.ipod.player.player.Player.current
    val song = row?.art

    BoxWithConstraints(
        modifier.background(
            Brush.verticalGradient(
                listOf(Color(0xFF4A566B), Color(0xFF232A36), Color(0xFF161B24))
            )
        )
    ) {
        val paneW = maxWidth
        val paneH = maxHeight
        Box(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0x33FFFFFF))
        )

        if (row?.help != null) {
            val helpTitleSize = (paneH.value * 0.085f).sp
            val helpBodySize = (paneH.value * 0.058f).sp
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = paneW * 0.08f, vertical = paneH * 0.055f),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "SETTING",
                    color = Color(0xFFAEB9CC),
                    fontSize = (paneH.value * 0.038f).sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(paneH * 0.018f))
                Text(
                    text = row.title,
                    color = Color.White,
                    fontSize = helpTitleSize,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(paneH * 0.022f))
                Text(
                    text = row.help,
                    color = Color(0xCCFFFFFF),
                    fontSize = helpBodySize,
                    lineHeight = (paneH.value * 0.072f).sp,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.subtitle != null) {
                    Spacer(Modifier.height(paneH * 0.035f))
                    Box(
                        Modifier.background(
                            Color(0x26FFFFFF),
                            RoundedCornerShape(paneH * 0.012f),
                        )
                    ) {
                        Text(
                            text = row.subtitle,
                            color = Color(0xFFD7E4FF),
                            fontSize = (paneH.value * 0.050f).sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(
                                horizontal = paneW * 0.05f,
                                vertical = paneH * 0.010f,
                            ),
                        )
                    }
                }
            }
        } else if (song != null) {
            val art = min(paneW.value * 0.68f, paneH.value * 0.52f).dp
            Column(
                Modifier.fillMaxSize().padding(horizontal = paneW * 0.06f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PreviewArt(song, art)
                Spacer(Modifier.height(paneH * 0.035f))
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = (paneH.value * 0.070f).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = song.artist,
                    color = Color(0xB3FFFFFF),
                    fontSize = (paneH.value * 0.055f).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(horizontal = paneW * 0.08f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                NoteGlyph(
                    size = min(paneW.value * 0.32f, paneH.value * 0.22f).dp,
                    color = Color(0x66FFFFFF),
                )
                Spacer(Modifier.height(paneH * 0.03f))
                Text(
                    text = if (nowPlaying == null) "iPod" else "Now Playing",
                    color = Color(0xCCFFFFFF),
                    fontSize = (paneH.value * 0.048f).sp,
                    fontWeight = FontWeight.Medium,
                )
                if (nowPlaying != null) {
                    Text(
                        text = nowPlaying.title,
                        color = Color(0x99FFFFFF),
                        fontSize = (paneH.value * 0.036f).sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewArt(song: Song, size: Dp) {
    val context = LocalContext.current
    val art by produceState<ImageBitmap?>(initialValue = null, song.id, song.artworkUrl) {
        value = ArtworkCache.load(context, song)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CoverArt(art, size)
        Spacer(Modifier.height(size * 0.025f))
        CoverReflection(art, size)
    }
}

private const val VISIBLE_ROWS = 6

@Composable
private fun MenuRowView(
    row: MenuRow,
    selected: Boolean,
    rowHeight: Dp,
    compact: Boolean = false,
) {
    val titleSize = (rowHeight.value * 0.40f).sp
    val subtitleSize = (rowHeight.value * 0.32f).sp

    Box(Modifier.fillMaxWidth().height(rowHeight)) {
        if (selected) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(IpodColors.SelectTop, IpodColors.SelectBottom)
                        )
                    )
            )
        } else {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(1f.dp)
                    .background(IpodColors.Divider)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = rowHeight * (if (compact) 0.28f else 0.45f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (row.swatch != null) {
                Box(
                    Modifier
                        .size(rowHeight * 0.44f)
                        .clip(CircleShape)
                        .background(row.swatch)
                        .border(1.dp, IpodColors.ScreenDim.copy(alpha = 0.45f), CircleShape)
                )
                Spacer(Modifier.width(rowHeight * 0.22f))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = row.title,
                    color = if (selected) IpodColors.SelectText else IpodColors.ScreenText,
                    fontSize = titleSize,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (row.subtitle != null) {
                    Text(
                        text = row.subtitle,
                        color = if (selected) Color(0xCCFFFFFF) else IpodColors.ScreenDim,
                        fontSize = subtitleSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (row.check) {
                Checkmark(
                    color = if (selected) IpodColors.SelectText else IpodColors.SelectTop,
                    height = rowHeight * 0.36f,
                )
            }
            if (row.chevron) {
                Chevron(
                    color = if (selected) IpodColors.SelectText else IpodColors.ScreenText,
                    height = rowHeight * 0.36f,
                )
            }
        }
    }
}

@Composable
private fun Checkmark(color: Color, height: Dp) {
    Canvas(Modifier.size(height).padding(height * 0.10f)) {
        val path = Path().apply {
            moveTo(size.width * 0.08f, size.height * 0.52f)
            lineTo(size.width * 0.40f, size.height * 0.84f)
            lineTo(size.width * 0.94f, size.height * 0.16f)
        }
        drawPath(
            path,
            color,
            style = Stroke(width = size.width * 0.14f),
        )
    }
}

@Composable
private fun Chevron(color: Color, height: Dp) {
    Canvas(Modifier.height(height).width(height * 0.55f)) {
        val stroke = size.width * 0.22f
        val path = Path().apply {
            moveTo(size.width * 0.2f, size.height * 0.08f)
            lineTo(size.width * 0.75f, size.height * 0.5f)
            lineTo(size.width * 0.2f, size.height * 0.92f)
        }
        drawPath(path, color, style = Stroke(width = stroke))
    }
}

@Composable
fun IpodNowPlayingScreen(modifier: Modifier = Modifier) {
    val battery = rememberBatteryLevel()
    val song = com.ipod.player.player.Player.current
    val isPlaying = com.ipod.player.player.Player.isPlaying
    val positionMs = com.ipod.player.player.Player.positionMs
    val durationMs = com.ipod.player.player.Player.durationMs
    val shuffled = com.ipod.player.player.Player.shuffled
    val isLoading = com.ipod.player.player.Player.isLoading
    val repeatMode = com.ipod.player.player.Player.repeatMode
    val queue = com.ipod.player.player.Player.queue
    val queuePosition = song?.let { now ->
        queue.indexOfFirst { it.id == now.id && it.videoId == now.videoId }
    } ?: -1

    BoxWithConstraints(modifier) {
        val statusH = maxHeight * 0.155f
        val content = maxHeight - statusH
        val pad = maxWidth * 0.06f

        Column(Modifier.fillMaxSize()) {
            StatusBar("Now Playing", isPlaying, battery, statusH)

            if (song == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Nothing playing",
                        color = IpodColors.ScreenDim,
                        fontSize = (content.value * 0.075f).sp,
                    )
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = pad)) {
                    Spacer(Modifier.height(content * 0.035f))
                    Row(verticalAlignment = Alignment.Top) {
                        AlbumArt(song, content * 0.52f)
                        Spacer(Modifier.width(content * 0.045f))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                color = IpodColors.ScreenText,
                                fontSize = (content.value * 0.072f).sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = (content.value * 0.082f).sp,
                            )
                            Spacer(Modifier.height(content * 0.02f))
                            Text(
                                text = song.artist,
                                color = IpodColors.ScreenDim,
                                fontSize = (content.value * 0.056f).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = song.album,
                                color = IpodColors.ScreenDim.copy(alpha = 0.75f),
                                fontSize = (content.value * 0.05f).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (queuePosition >= 0 && queue.isNotEmpty()) {
                                Text(
                                    text = "${queuePosition + 1} of ${queue.size}",
                                    color = IpodColors.ScreenDim.copy(alpha = 0.65f),
                                    fontSize = (content.value * 0.044f).sp,
                                )
                            }
                            if (isLoading) {
                                Spacer(Modifier.height(content * 0.015f))
                                Text(
                                    text = "Loading from YouTube Music…",
                                    color = IpodColors.SelectBottom,
                                    fontSize = (content.value * 0.045f).sp,
                                )
                            }
                            val modes = buildList {
                                if (shuffled) add("Shuffle")
                                if (repeatMode != com.ipod.player.player.RepeatMode.Off) {
                                    add("Repeat ${repeatMode.label}")
                                }
                            }
                            if (modes.isNotEmpty()) {
                                Spacer(Modifier.height(content * 0.02f))
                                Text(
                                    text = modes.joinToString(" · "),
                                    color = IpodColors.ScreenDim.copy(alpha = 0.65f),
                                    fontSize = (content.value * 0.044f).sp,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    val progress = if (durationMs > 0) {
                        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    ProgressBar(progress, content)
                    Row(
                        Modifier.fillMaxWidth().padding(top = content * 0.012f),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            formatTime(positionMs),
                            color = IpodColors.ScreenDim,
                            fontSize = (content.value * 0.045f).sp,
                        )
                        Text(
                            formatTime(durationMs),
                            color = IpodColors.ScreenDim,
                            fontSize = (content.value * 0.045f).sp,
                        )
                    }
                    Spacer(Modifier.height(content * 0.04f))
                }
            }
        }
    }
}

@Composable
private fun AlbumArt(song: Song, size: Dp) {
    val context = LocalContext.current
    val art by produceState<ImageBitmap?>(initialValue = null, song.id) {
        value = ArtworkCache.load(context, song)
    }

    val shape = RoundedCornerShape(size * 0.05f)
    if (art != null) {
        Image(
            bitmap = art!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(shape),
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
            NoteGlyph(size * 0.3f, Color(0xFF9BA1AC))
        }
    }
}

@Composable
internal fun NoteGlyph(size: Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val head = w * 0.30f
        drawCircle(
            color = color,
            radius = head,
            center = Offset(w * 0.32f, h * 0.78f),
        )
        drawRect(
            color = color,
            topLeft = Offset(w * 0.54f, h * 0.08f),
            size = Size(w * 0.09f, h * 0.70f),
        )
        val flag = Path().apply {
            moveTo(w * 0.60f, h * 0.10f)
            lineTo(w * 0.92f, h * 0.24f)
            lineTo(w * 0.92f, h * 0.42f)
            lineTo(w * 0.60f, h * 0.30f)
            close()
        }
        drawPath(flag, color)
    }
}

@Composable
private fun ProgressBar(progress: Float, content: Dp) {
    val barHeight = content * 0.035f
    Canvas(Modifier.fillMaxWidth().height(barHeight)) {
        val trackH = size.height * 0.34f
        val top = (size.height - trackH) / 2f
        val radius = CornerRadius(trackH / 2f)
        drawRoundRect(
            color = Color(0x33000000),
            topLeft = Offset(0f, top),
            size = Size(size.width, trackH),
            cornerRadius = radius,
        )
        val fillW = size.width * progress
        if (fillW > trackH) {
            drawRoundRect(
                color = Color(0xFF3C66BF),
                topLeft = Offset(0f, top),
                size = Size(fillW, trackH),
                cornerRadius = radius,
            )
        }
        // Playhead
        val headX = (size.width * progress).coerceIn(trackH / 2f, size.width - trackH / 2f)
        drawCircle(
            color = Color(0xFF20345E),
            radius = size.height * 0.28f,
            center = Offset(headX, size.height / 2f),
        )
    }
}

@Composable
internal fun StatusBar(title: String, playing: Boolean, battery: Float, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height)) {
        if (playing) {
            Canvas(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = height * 0.35f)
                    .size(height * 0.30f)
            ) {
                val p = Path().apply {
                    moveTo(size.width * 0.18f, 0f)
                    lineTo(size.width * 0.92f, size.height / 2f)
                    lineTo(size.width * 0.18f, size.height)
                    close()
                }
                drawPath(p, IpodColors.ScreenStatus)
            }
        }
        Text(
            text = title,
            modifier = Modifier.align(Alignment.Center),
            color = IpodColors.ScreenText,
            fontSize = (height.value * 0.42f).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Battery(
            level = battery,
            height = height * 0.38f,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = height * 0.35f),
        )
    }
}

@Composable
private fun Battery(level: Float, height: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.height(height).width(height * 1.75f)) {
        val h = size.height
        val stroke = h * 0.11f
        val nubW = h * 0.16f
        val bodyW = size.width - nubW - stroke * 0.5f
        val color = IpodColors.ScreenStatus

        drawRoundRect(
            color = color,
            topLeft = Offset(stroke / 2f, stroke / 2f),
            size = Size(bodyW - stroke, h - stroke),
            cornerRadius = CornerRadius(h * 0.14f),
            style = Stroke(stroke),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(bodyW, h * 0.30f),
            size = Size(nubW * 0.7f, h * 0.4f),
            cornerRadius = CornerRadius(h * 0.05f),
        )

        val pad = stroke * 1.7f
        val maxFill = bodyW - stroke - pad * 2f
        val fillW = maxFill * level.coerceIn(0f, 1f)
        if (fillW > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset(pad, pad),
                size = Size(fillW, h - pad * 2f),
                cornerRadius = CornerRadius(h * 0.06f),
            )
        }
    }
}

@Composable
internal fun rememberBatteryLevel(): Float {
    val context = LocalContext.current
    var level by remember { mutableFloatStateOf(readBatteryLevel(context)) }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                level = batteryFrom(intent)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )
        onDispose { context.unregisterReceiver(receiver) }
    }
    return level
}

private fun readBatteryLevel(context: Context): Float {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    return intent?.let { batteryFrom(it) } ?: 1f
}

private fun batteryFrom(intent: Intent): Float {
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
    if (level < 0 || scale <= 0) return 1f
    return level.toFloat() / scale
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val minutes = total / 60
    val seconds = total % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
