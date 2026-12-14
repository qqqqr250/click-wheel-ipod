package com.ipod.player.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

enum class DeviceColor(val label: String, val swatch: Color) {
    Silver("Silver", Color(0xFFD9DADF)),
    Black("Black", Color(0xFF292A2E)),
    Blue("Blue", Color(0xFF7098BF)),
    Pink("Pink", Color(0xFFD69AA9)),
    Green("Green", Color(0xFF91B9A0)),
}

enum class ScreenTheme(val label: String) {
    Light("Light"),
    Dark("Dark"),
}

class AppearanceStore(context: Context) {

    private companion object {
        const val PREFS = "ipod_appearance"
        const val KEY_DEVICE = "device_color"
        const val KEY_SCREEN = "screen_theme"
        const val KEY_CLICK = "click_sounds"
    }

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var deviceColor: DeviceColor
        get() = DeviceColor.entries.firstOrNull {
            it.name == prefs.getString(KEY_DEVICE, null)
        } ?: DeviceColor.Silver
        set(value) {
            prefs.edit().putString(KEY_DEVICE, value.name).apply()
        }

    var screenTheme: ScreenTheme
        get() = ScreenTheme.entries.firstOrNull {
            it.name == prefs.getString(KEY_SCREEN, null)
        } ?: ScreenTheme.Light
        set(value) {
            prefs.edit().putString(KEY_SCREEN, value.name).apply()
        }

    var clickSounds: Boolean
        get() = prefs.getBoolean(KEY_CLICK, true)
        set(value) {
            prefs.edit().putBoolean(KEY_CLICK, value).apply()
        }
}

data class IpodPalette(
    val backdrop: Color,
    val bodyTop: Color,
    val bodyMid: Color,
    val bodyBottom: Color,
    val bodyEdge: Color,
    val wheelLight: Color,
    val wheelMid: Color,
    val wheelDark: Color,
    val wheelEdge: Color,
    val wheelHighlight: Color,
    val wheelGroove: Color,
    val wheelLabel: Color,
    val wheelCenterTop: Color,
    val wheelCenterBottom: Color,
    val wheelTouch: Color,
    val bezel: Color,
    val screenBg: Color,
    val screenText: Color,
    val screenDim: Color,
    val screenStatus: Color,
    val selectTop: Color,
    val selectBottom: Color,
    val selectText: Color,
    val divider: Color,
)

private data class BodyPalette(
    val backdrop: Color,
    val top: Color,
    val mid: Color,
    val bottom: Color,
    val wheelLight: Color,
    val wheelMid: Color,
    val wheelDark: Color,
    val wheelEdge: Color,
    val wheelHighlight: Color,
    val wheelGroove: Color,
    val wheelLabel: Color,
    val centerTop: Color,
    val centerBottom: Color,
    val wheelTouch: Color,
    val bezel: Color,
)

private data class ScreenPalette(
    val bg: Color,
    val text: Color,
    val dim: Color,
    val status: Color,
    val selectTop: Color,
    val selectBottom: Color,
    val divider: Color,
)

private fun bodyPalette(color: DeviceColor): BodyPalette = when (color) {
    DeviceColor.Silver -> BodyPalette(
        backdrop = Color(0xFF121214),
        top = Color(0xFFF4F4F6),
        mid = Color(0xFFE4E4E8),
        bottom = Color(0xFFC4C4CA),
        wheelLight = Color(0xFFFCFCFD),
        wheelMid = Color(0xFFEDEDF0),
        wheelDark = Color(0xFFC8C8CF),
        wheelEdge = Color(0x1F000000),
        wheelHighlight = Color(0x30FFFFFF),
        wheelGroove = Color(0x16000000),
        wheelLabel = Color(0xFF74747A),
        centerTop = Color(0xFFFFFFFF),
        centerBottom = Color(0xFFF1F1F4),
        wheelTouch = Color(0x14000000),
        bezel = Color(0xFF0E0E10),
    )

    DeviceColor.Black -> BodyPalette(
        backdrop = Color(0xFF08090B),
        top = Color(0xFF55565B),
        mid = Color(0xFF35363B),
        bottom = Color(0xFF191A1D),
        wheelLight = Color(0xFF67686D),
        wheelMid = Color(0xFF48494E),
        wheelDark = Color(0xFF2A2B2F),
        wheelEdge = Color(0x66000000),
        wheelHighlight = Color(0x24FFFFFF),
        wheelGroove = Color(0x33000000),
        wheelLabel = Color(0xFFE7E7EB),
        centerTop = Color(0xFF5B5C61),
        centerBottom = Color(0xFF3D3E43),
        wheelTouch = Color(0x22FFFFFF),
        bezel = Color(0xFF050506),
    )

    DeviceColor.Blue -> BodyPalette(
        backdrop = Color(0xFF0C1218),
        top = Color(0xFFA9C7E2),
        mid = Color(0xFF7FA4C7),
        bottom = Color(0xFF587EA3),
        wheelLight = Color(0xFFF8FBFE),
        wheelMid = Color(0xFFE5EFF7),
        wheelDark = Color(0xFFC2D3E2),
        wheelEdge = Color(0x22000000),
        wheelHighlight = Color(0x38FFFFFF),
        wheelGroove = Color(0x18000000),
        wheelLabel = Color(0xFF5A7188),
        centerTop = Color(0xFFFFFFFF),
        centerBottom = Color(0xFFE9F1F8),
        wheelTouch = Color(0x14000000),
        bezel = Color(0xFF0B1219),
    )

    DeviceColor.Pink -> BodyPalette(
        backdrop = Color(0xFF170C10),
        top = Color(0xFFF2C7D2),
        mid = Color(0xFFD99CAB),
        bottom = Color(0xFFB47485),
        wheelLight = Color(0xFFFFFAFB),
        wheelMid = Color(0xFFF7E8EC),
        wheelDark = Color(0xFFE1C7CF),
        wheelEdge = Color(0x22000000),
        wheelHighlight = Color(0x38FFFFFF),
        wheelGroove = Color(0x18000000),
        wheelLabel = Color(0xFF8F6470),
        centerTop = Color(0xFFFFFFFF),
        centerBottom = Color(0xFFF8EBEF),
        wheelTouch = Color(0x14000000),
        bezel = Color(0xFF170C10),
    )

    DeviceColor.Green -> BodyPalette(
        backdrop = Color(0xFF0B140E),
        top = Color(0xFFC4E0CC),
        mid = Color(0xFF9DC4AB),
        bottom = Color(0xFF769B85),
        wheelLight = Color(0xFFF9FCFA),
        wheelMid = Color(0xFFE8F2EB),
        wheelDark = Color(0xFFCADDD1),
        wheelEdge = Color(0x22000000),
        wheelHighlight = Color(0x38FFFFFF),
        wheelGroove = Color(0x18000000),
        wheelLabel = Color(0xFF5F7D6B),
        centerTop = Color(0xFFFFFFFF),
        centerBottom = Color(0xFFEDF4EF),
        wheelTouch = Color(0x14000000),
        bezel = Color(0xFF0B140E),
    )
}

private fun screenPalette(theme: ScreenTheme): ScreenPalette = when (theme) {
    ScreenTheme.Light -> ScreenPalette(
        bg = Color(0xFFE9EBEE),
        text = Color(0xFF17191D),
        dim = Color(0xFF4A4E55),
        status = Color(0xFF2A2D33),
        selectTop = Color(0xFF8AB1EC),
        selectBottom = Color(0xFF3C66BF),
        divider = Color(0x1F000000),
    )

    ScreenTheme.Dark -> ScreenPalette(
        bg = Color(0xFF111318),
        text = Color(0xFFF2F4F8),
        dim = Color(0xFF9BA1AB),
        status = Color(0xFFE7EAF0),
        selectTop = Color(0xFF557FCB),
        selectBottom = Color(0xFF29497F),
        divider = Color(0x26FFFFFF),
    )
}

private fun paletteFor(color: DeviceColor, theme: ScreenTheme): IpodPalette {
    val body = bodyPalette(color)
    val screen = screenPalette(theme)
    return IpodPalette(
        backdrop = body.backdrop,
        bodyTop = body.top,
        bodyMid = body.mid,
        bodyBottom = body.bottom,
        bodyEdge = Color(0x33000000),
        wheelLight = body.wheelLight,
        wheelMid = body.wheelMid,
        wheelDark = body.wheelDark,
        wheelEdge = body.wheelEdge,
        wheelHighlight = body.wheelHighlight,
        wheelGroove = body.wheelGroove,
        wheelLabel = body.wheelLabel,
        wheelCenterTop = body.centerTop,
        wheelCenterBottom = body.centerBottom,
        wheelTouch = body.wheelTouch,
        bezel = body.bezel,
        screenBg = screen.bg,
        screenText = screen.text,
        screenDim = screen.dim,
        screenStatus = screen.status,
        selectTop = screen.selectTop,
        selectBottom = screen.selectBottom,
        selectText = Color(0xFFFFFFFF),
        divider = screen.divider,
    )
}

/**
 * The active iPod skin. The properties stay uppercase so every existing
 * drawing site can keep reading them; changing [apply] swaps the values and
 * recomposes or redraws whatever is on screen.
 */
object IpodColors {

    private var active by mutableStateOf(paletteFor(DeviceColor.Silver, ScreenTheme.Light))

    fun apply(color: DeviceColor, theme: ScreenTheme) {
        active = paletteFor(color, theme)
    }

    val Backdrop: Color get() = active.backdrop

    val BodyTop: Color get() = active.bodyTop
    val BodyMid: Color get() = active.bodyMid
    val BodyBottom: Color get() = active.bodyBottom
    val BodyEdge: Color get() = active.bodyEdge

    val WheelLight: Color get() = active.wheelLight
    val WheelMid: Color get() = active.wheelMid
    val WheelDark: Color get() = active.wheelDark
    val WheelEdge: Color get() = active.wheelEdge
    val WheelHighlight: Color get() = active.wheelHighlight
    val WheelGroove: Color get() = active.wheelGroove
    val WheelLabel: Color get() = active.wheelLabel
    val WheelCenterTop: Color get() = active.wheelCenterTop
    val WheelCenterBottom: Color get() = active.wheelCenterBottom
    val WheelTouch: Color get() = active.wheelTouch

    val Bezel: Color get() = active.bezel
    val ScreenBg: Color get() = active.screenBg
    val ScreenText: Color get() = active.screenText
    val ScreenDim: Color get() = active.screenDim
    val ScreenStatus: Color get() = active.screenStatus

    val SelectTop: Color get() = active.selectTop
    val SelectBottom: Color get() = active.selectBottom
    val SelectText: Color get() = active.selectText

    val Divider: Color get() = active.divider
}
