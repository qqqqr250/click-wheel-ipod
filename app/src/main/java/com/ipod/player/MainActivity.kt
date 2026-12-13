package com.ipod.player

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ipod.player.data.Diag
import com.ipod.player.data.YouTubeWeb
import com.ipod.player.player.Player
import com.ipod.player.ui.IpodApp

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
        // A blank, hidden YouTube page that mints the proof-of-origin token and
        // decrypts the SABR stream URL. It runs on its own thread and is created
        // on first use, so WebView startup never stalls the click wheel.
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
