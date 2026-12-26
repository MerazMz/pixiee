package me.meraz.pixiee.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

class PixieeHaptics(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        mgr?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val supportsPredefinedTick: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            vibrator?.areAllEffectsSupported(VibrationEffect.EFFECT_TICK) ==
            Vibrator.VIBRATION_EFFECT_SUPPORT_YES

    private val supportsPredefinedClick: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            vibrator?.areAllEffectsSupported(VibrationEffect.EFFECT_CLICK) ==
            Vibrator.VIBRATION_EFFECT_SUPPORT_YES

    private var lastScrubTickMs: Long = 0L

    fun monthTick() {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val effect = if (supportsPredefinedTick) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        } else {
            VibrationEffect.createOneShot(18L, 210)
        }
        vib.vibrate(effect)
    }

    /** Crisp, lightly throttled tick for scrubbing smoothly along the scrollbar. */
    fun scrubTick() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastScrubTickMs < 55L) return
        lastScrubTickMs = now
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val effect = if (supportsPredefinedTick) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        } else {
            VibrationEffect.createOneShot(10L, 120)
        }
        vib.vibrate(effect)
    }

    /** Soft cue when the hold completes and the Void chip can slide. */
    fun voidArmed() {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val effect = if (supportsPredefinedTick) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        } else {
            VibrationEffect.createOneShot(10L, 95)
        }
        vib.vibrate(effect)
    }

    /** Slightly firmer, still light, when the slide reaches Photos. */
    fun voidReached() {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val effect = if (supportsPredefinedClick) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        } else {
            VibrationEffect.createOneShot(14L, 130)
        }
        vib.vibrate(effect)
    }

    fun selectConfirm() {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val effect = if (supportsPredefinedClick) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        } else {
            VibrationEffect.createOneShot(28L, 255)
        }
        vib.vibrate(effect)
    }
}

@Composable
fun rememberPixieeHaptics(): PixieeHaptics {
    val context = LocalContext.current.applicationContext
    return remember(context) { PixieeHaptics(context) }
}
