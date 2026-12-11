package com.ipod.player.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.IBinder
import com.ipod.player.MainActivity
import com.ipod.player.R

class PlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 1

        const val ACTION_TOGGLE = "com.ipod.player.TOGGLE"
        const val ACTION_NEXT = "com.ipod.player.NEXT"
        const val ACTION_PREVIOUS = "com.ipod.player.PREVIOUS"
        const val ACTION_STOP = "com.ipod.player.STOP"

        fun ensureRunning(context: Context) {
            context.startForegroundService(Intent(context, PlaybackService::class.java))
        }
    }

    private lateinit var notificationManager: NotificationManager

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                Player.pause()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Player.init(this)
        notificationManager = getSystemService(NotificationManager::class.java)
        createChannel()
        Player.setStateListener { updateNotification() }
        registerReceiver(
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        when (intent?.action) {
            ACTION_TOGGLE -> Player.toggle()
            ACTION_NEXT -> Player.next()
            ACTION_PREVIOUS -> Player.previous()
            ACTION_STOP -> {
                Player.pause()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        Player.setStateListener(null)
        try {
            unregisterReceiver(noisyReceiver)
        } catch (_: IllegalArgumentException) {
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateNotification() {
        val song = Player.current ?: return
        notificationManager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val song = Player.current
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun action(action: String, icon: Int, requestCode: Int): Notification.Action {
            val intent = PendingIntent.getService(
                this,
                requestCode,
                Intent(this, PlaybackService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return Notification.Action.Builder(icon, action, intent).build()
        }

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_note)
            .setContentTitle(song?.title ?: "iPod")
            .setContentText(song?.artist ?: "Nothing playing")
            .setContentIntent(openApp)
            .setOngoing(Player.isPlaying)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action(ACTION_PREVIOUS, R.drawable.ic_prev, 11))
            .addAction(
                action(
                    ACTION_TOGGLE,
                    if (Player.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    12,
                )
            )
            .addAction(action(ACTION_NEXT, R.drawable.ic_next, 13))

        return builder.build()
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Music playback controls"
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }
}
