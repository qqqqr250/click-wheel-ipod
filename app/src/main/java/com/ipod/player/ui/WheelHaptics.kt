package com.ipod.player.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Short vibration for wheel steps and button presses. Uses the device's
 * Vibrator directly because Compose's TextHandleMove feedback is ignored by
 * some OEM skins (the phone simply does not buzz). Falls back to Compose's
 * haptic feedback if no vibrator can be reached.
 */
object WheelHaptics {

    @Volatile var enabled: Boolean = true

    private var vibrator: Vibrator? = null

    fun init(context: Context) {
        if (vibrator != null) return
        vibrator = runCatching {
            val app = context.applicationContext
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                    ?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    /**
     * Buzzes once for a wheel step or press. Returns false when the direct
     * vibrator is unavailable and the caller should try fallback feedback.
     */
    fun tick(): Boolean {
        if (!enabled) return true
        val v = vibrator ?: return false
        if (!v.hasVibrator()) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(
                    VibrationEffect.createOneShot(
                        20L,
                        VibrationEffect.DEFAULT_AMPLITUDE,
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(20L)
            }
            true
        }.getOrDefault(false)
    }
}
