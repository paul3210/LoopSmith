package com.loopsmith.game

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class HapticManager(context: Context) {

    private val vibrator: Vibrator? = resolveVibrator(context.applicationContext)

    @Volatile
    private var enabled: Boolean = true

    fun setEnabled(isEnabled: Boolean) {
        enabled = isEnabled
    }

    /**
     * Crisp 12ms micro-tick on close-call grazes.
     */
    fun vibrateGraze() {
        triggerOneShot(durationMs = 12L, amplitude = 95)
    }

    /**
     * Tactile 30ms pulse on successful loop closures.
     */
    fun vibrateLoopClosure() {
        triggerOneShot(durationMs = 30L, amplitude = 175)
    }

    /**
     * Distinct double pulse on overload or hazard collision.
     */
    fun vibrateCollision() {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return

        val timings = longArrayOf(0L, 42L, 55L, 68L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amplitudes = intArrayOf(0, 220, 0, 255)
                v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(timings, -1)
            }
        } catch (_: SecurityException) {
        }
    }

    private fun triggerOneShot(durationMs: Long, amplitude: Int) {
        if (!enabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255))
                v.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(durationMs)
            }
        } catch (_: SecurityException) {
        }
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }
}
