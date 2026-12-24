package com.andrerinas.openheadunit.utils

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.os.PowerManager

object ScreenPower {

    /** True when the screen is lit, null when it cannot be read. */
    fun isInteractive(context: Context): Boolean? = try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 20) pm.isInteractive else pm.isScreenOn
    } catch (e: Exception) {
        null
    }

    /** True when a keyguard is up, null when it cannot be read. */
    fun isKeyguardLocked(context: Context): Boolean? = try {
        (context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
    } catch (e: Exception) {
        null
    }

    /**
     * Asks the system to dismiss the keyguard over [activity]. A keyguard with no PIN, pattern or
     * password goes away; a secure one shows its own unlock screen, so nothing here unlocks a unit.
     */
    fun requestDismissKeyguard(activity: Activity, who: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || isKeyguardLocked(activity) != true) return
        AppLog.i("$who: screen-on asks the system to dismiss the keyguard")
        try {
            val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(activity, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { AppLog.i("$who: the keyguard was dismissed") }
                override fun onDismissCancelled() { AppLog.i("$who: the keyguard stays up (the user did not unlock)") }
                override fun onDismissError() { AppLog.w("$who: the system refused to dismiss the keyguard") }
            })
        } catch (e: Exception) {
            AppLog.w("$who: keyguard dismiss request failed: ${e.message}")
        }
    }

    /**
     * OpenDash Auto has no device admin: an active one blocks uninstalling the app, so OpenDash and
     * its Companion could not remove it. Without it the screen cannot be turned off from here.
     */
    @Suppress("UNUSED_PARAMETER")
    fun hasLockGrant(context: Context): Boolean = false

    /** Always false: see [hasLockGrant]. */
    @Suppress("UNUSED_PARAMETER")
    fun turnOff(context: Context): Boolean = false

    /** A two-second bright wake lock that lights a dark panel; on a lit one it shows nothing. */
    @Suppress("DEPRECATION")
    fun wakeBriefly(context: Context) {
        try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            val flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE
            pm.newWakeLock(flags, "HeadunitRevived::ExternalPowerWake").acquire(2_000)
        } catch (_: Exception) {
        }
    }
}
