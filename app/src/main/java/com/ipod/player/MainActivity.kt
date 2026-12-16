package com.ipod.player

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ipod.player.data.Diag
import com.ipod.player.data.YouTubeAccount
import com.ipod.player.data.YouTubeWeb
import com.ipod.player.player.Player
import com.ipod.player.ui.AppearanceStore
import com.ipod.player.ui.IpodApp
import com.ipod.player.ui.IpodColors
import com.ipod.player.ui.WheelHaptics
import com.ipod.player.ui.WheelSound

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diag.installCrashHandler(this)
        Diag.i("iPod", "launch ${BuildConfig.VERSION_NAME} on Android ${Build.VERSION.RELEASE}")
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        Player.init(applicationContext)
        val appearance = AppearanceStore(this)
        IpodColors.apply(appearance.deviceColor, appearance.screenTheme)
        WheelSound.init(this)
        WheelSound.enabled = appearance.clickSounds
        WheelHaptics.init(this)
        WheelHaptics.enabled = appearance.haptics
        // Keep the saved Google session and WebView cookies in sync before
        // the UI reads the signed-in state. An in-place update keeps both;
        // this also restores either copy if one went missing.
        runCatching { YouTubeAccount.syncSessionOnStartup(applicationContext) }
        // A blank, hidden YouTube page that mints the proof-of-origin token and
        // decrypts the SABR stream URL. It is created on first use; WebView
        // requires its page and all calls to live on the UI thread.
        YouTubeWeb.register(this)
        val autoplayVideo = if (BuildConfig.DEBUG) intent.getStringExtra("playVideo") else null
        if (BuildConfig.DEBUG && intent.getBooleanExtra("forceSabr", false)) {
            YouTubeWeb.forceSabrForDebug()
        }
        setContent {
            IpodApp(autoplayVideoId = autoplayVideo)
        }
    }
}
