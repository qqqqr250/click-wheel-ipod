package com.ipod.player.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.ipod.player.data.YouTubeMusicApi

/** Opens YouTube Music, with a browser fallback when the app is not installed. */
object YouTubeLinks {

    private const val MUSIC_PACKAGE = "com.google.android.apps.youtube.music"
    private const val CONSOLE_URL = "https://console.cloud.google.com/apis/credentials"

    fun openApp(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(MUSIC_PACKAGE)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
        } else {
            openWeb(context, "https://music.youtube.com/")
        }
    }

    fun openPlaylist(context: Context, playlistId: String) {
        openMusicUrl(context, YouTubeMusicApi.playlistUrl(playlistId))
    }

    fun openTrack(context: Context, videoId: String, playlistId: String) {
        openMusicUrl(context, YouTubeMusicApi.trackUrl(videoId, playlistId))
    }

    fun openVideo(context: Context, videoId: String) {
        openMusicUrl(context, "https://music.youtube.com/watch?v=${Uri.encode(videoId)}")
    }

    fun openApiConsole(context: Context) {
        openWeb(context, CONSOLE_URL)
    }

    private fun openMusicUrl(context: Context, url: String) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .setPackage(MUSIC_PACKAGE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        } catch (_: ActivityNotFoundException) {
        }
        openWeb(context, url)
    }

    private fun openWeb(context: Context, url: String) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: ActivityNotFoundException) {
        }
    }
}
