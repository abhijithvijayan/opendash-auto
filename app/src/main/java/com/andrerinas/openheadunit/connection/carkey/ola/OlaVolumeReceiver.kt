package com.andrerinas.openheadunit.connection.carkey.ola

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.andrerinas.openheadunit.connection.carkey.CarKeyReceiver
import com.andrerinas.openheadunit.input.LockedInputPolicy
import com.andrerinas.openheadunit.utils.AppLog
import `in`.abhijithvijayan.opendash.applog.AppEventLog
import `in`.abhijithvijayan.opendash.auto.HandlebarTriplePress

/**
 * Ola S1 handlebar volume. The buttons never become key events: the dash only steps STREAM_MUSIC,
 * which is what Android Auto plays on, so the volume is left to the dash. OpenDash Auto: three
 * quick presses one way skip a track ([HandlebarTriplePress]).
 *
 * A step is never answered with a volume key to the phone. The phone sets its new level on this
 * unit over Bluetooth (AVRCP absolute volume), which looks like another press: that loop took the
 * volume to 0 on a rider's Gen 1 (2026-12-25).
 */
class OlaVolumeReceiver internal constructor(
    private val press: ((Context, Int) -> Unit)?,
) : BroadcastReceiver(), CarKeyReceiver {

    constructor() : this(null)

    private var context: Context? = null
    private var audioManager: AudioManager? = null
    private val triplePress = HandlebarTriplePress()
    private val handler = Handler(Looper.getMainLooper())
    private val settle = Runnable { settled() }

    override val isSupported = true
    override val isSUNeeded = false
    override val isSessionScoped = true
    // Volume steps need no learning, so the keymap screen skips it.
    override val servesLearning = false

    override fun isSupportedOn(context: Context): Boolean = runCatching {
        context.packageManager.getPackageInfo(MOVE_OS_PACKAGE, 0)
    }.isSuccess

    override fun register(context: Context) {
        if (this.context != null) return
        audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        // Exported because the framework sends this broadcast to every app.
        ContextCompat.registerReceiver(
            context, this, IntentFilter(VOLUME_CHANGED_ACTION), ContextCompat.RECEIVER_EXPORTED,
        )
        this.context = context
        AppLog.i("OlaVolumeReceiver: armed")
    }

    override fun unregister() {
        val registeredOn = context ?: return
        context = null
        audioManager = null
        handler.removeCallbacks(settle)
        triplePress.settled()
        try {
            registeredOn.unregisterReceiver(this)
        } catch (e: IllegalArgumentException) {
            AppLog.w("OlaVolumeReceiver: was not registered: ${e.message}")
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || intent.getIntExtra(EXTRA_STREAM_TYPE, -1) != AudioManager.STREAM_MUSIC) return
        // A locked unit keeps every volume key, so three presses are only volume.
        if (LockedInputPolicy.engaged) return
        triplePress.step(
            from = intent.getIntExtra(EXTRA_PREV_VALUE, -1),
            to = intent.getIntExtra(EXTRA_VALUE, -1),
            nowMs = SystemClock.uptimeMillis(),
        )
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, HandlebarTriplePress.WINDOW_MS)
    }

    private fun settled() {
        val context = context ?: return
        val skip = triplePress.settled() ?: return
        if (LockedInputPolicy.engaged) return
        val key = if (skip.next) KeyEvent.KEYCODE_MEDIA_NEXT else KeyEvent.KEYCODE_MEDIA_PREVIOUS
        AppLog.i("OlaVolumeReceiver: triple press, sending keycode $key to the phone")
        AppEventLog.event("handlebar/skip", "next=${skip.next}", forward = false)
        audioManager?.let { setMusicVolume(it, skip.volumeBefore) }
        press?.invoke(context, key)
            ?: handleClick(context, key, source = ROUTE, downTime = SystemClock.uptimeMillis())
    }

    private fun setMusicVolume(audio: AudioManager, index: Int) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        } catch (e: SecurityException) {
            AppLog.w("OlaVolumeReceiver: could not set the dash volume: ${e.message}")
        }
    }

    internal companion object {
        const val ROUTE = "carkey-ola"
        const val MOVE_OS_PACKAGE = "com.olaelectric.hmiclient"
        // AudioManager's hidden names for the broadcast the framework sends on every volume change.
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        const val EXTRA_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        const val EXTRA_PREV_VALUE = "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"
    }
}
