package com.loupixdeck.pad.deck

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import com.loupixdeck.pad.protocol.VibrationStep
import kotlin.math.roundToInt

/** Plays the vibrations of the host, if the device has a motor and its user allows touch vibration. */
class DeckVibrator(context: Context) {
    private val vibrator = context.getSystemService(Vibrator::class.java)

    fun play(steps: List<VibrationStep>) {
        stop()
        val audible = steps.filter { it.ms > 0 }
        // The system refuses a vibration without any strength.
        if (audible.none { it.amplitude() > 0 } || vibrator?.hasVibrator() != true) return

        val timings = LongArray(audible.size) { audible[it].ms.toLong() }
        val canVary = vibrator.hasAmplitudeControl()
        val amplitudes = IntArray(audible.size) {
            val amplitude = audible[it].amplitude()
            if (canVary || amplitude == 0) amplitude else VibrationEffect.DEFAULT_AMPLITUDE
        }
        val effect = VibrationEffect.createWaveform(timings, amplitudes, -1)
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            vibrator.vibrate(effect)
        }
    }

    fun stop() {
        vibrator?.cancel()
    }

    /** At least 1 for any strength above 0, because 0 is a pause. */
    private fun VibrationStep.amplitude() =
        if (strength <= 0) 0 else (strength * MAX_AMPLITUDE).roundToInt().coerceIn(1, MAX_AMPLITUDE)

    private companion object {
        const val MAX_AMPLITUDE = 255
    }
}
