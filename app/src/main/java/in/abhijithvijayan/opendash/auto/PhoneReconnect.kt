package `in`.abhijithvijayan.opendash.auto

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import `in`.abhijithvijayan.opendash.projection.ProjectionContract as C

/**
 * When OpenDash is asked to drop the phone's Bluetooth and connect it again.
 *
 * Android Auto on the phone starts from a Bluetooth connection event. A phone that was connected
 * for calls before this app listened gives itself none, and a wake over the held link is refused.
 * Android 13 lets no app cycle the radio, but OpenDash can reconnect the one phone through the
 * scooter's own service. Pure, so each rule is a unit test.
 */
object PhoneReconnectPolicy {

    /** A phone that never ran Android Auto here: nothing says it would start by itself. */
    const val NEW_PHONE_MS = 10_000L

    /** One that has: it takes up to about 45 s to start by itself, and is not to be cut off in it. */
    const val KNOWN_PHONE_MS = 45_000L

    /** Kept past an arming, or a bring-up the reconnect itself causes would ask again, for ever. */
    const val COOLDOWN_MS = 120_000L

    enum class Outcome {
        /** OpenDash is at it: leave the phone alone until it has had its time. */
        STARTED,

        /** Not now (locked, moving, a call): the next round may ask again. */
        LATER,

        /** This OpenDash or this scooter cannot: the older ways go on, and it is not asked again. */
        CANNOT,
    }

    fun waitMs(ranAndroidAutoHere: Boolean): Long = if (ranAndroidAutoHere) KNOWN_PHONE_MS else NEW_PHONE_MS

    /** [lastStartedMs] is the last reconnect in this process, 0 for none. */
    fun mayAsk(
        wakesPhone: Boolean,
        phoneLinked: Boolean,
        openedAndroidAuto: Boolean,
        sessionInProgress: Boolean,
        callActive: Boolean,
        lastStartedMs: Long,
        nowMs: Long,
    ): Boolean = wakesPhone && phoneLinked && !openedAndroidAuto && !sessionInProgress && !callActive &&
        (lastStartedMs <= 0L || nowMs - lastStartedMs >= COOLDOWN_MS)

    fun outcome(code: Int, answer: String?): Outcome = when {
        code != C.PAGE_ANSWERED -> Outcome.CANNOT
        answer == C.RECONNECT_STARTED -> Outcome.STARTED
        answer == C.RECONNECT_BUSY || answer == C.PAGE_LOCKED || answer == C.PAGE_MOVING -> Outcome.LATER
        else -> Outcome.CANNOT
    }
}

/** Asks OpenDash ([C.ACTION_RECONNECT_PHONE]). */
internal object PhoneReconnect {
    /** elapsedRealtime of the last one OpenDash started. */
    @Volatile var lastStartedMs = 0L

    /** OpenDash's answer and what it means; the answer is "none" from an OpenDash too old to know. */
    suspend fun ask(context: Context): Pair<PhoneReconnectPolicy.Outcome, String> {
        if (ContextCompat.checkSelfPermission(context, C.PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            return PhoneReconnectPolicy.Outcome.CANNOT to "no_permission"
        }
        val (code, answer) = withTimeoutOrNull(BluetoothPageAnswer.WAIT_MS) { send(context.applicationContext) } ?: (0 to null)
        return PhoneReconnectPolicy.outcome(code, answer) to (answer ?: "none")
    }

    private suspend fun send(app: Context): Pair<Int, String?> = suspendCancellableCoroutine { waiting ->
        try {
            app.sendOrderedBroadcast(
                Intent(C.ACTION_RECONNECT_PHONE)
                    .setComponent(ComponentName(C.OPENDASH, C.PAGE_RECEIVER))
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra(C.K_APP, C.APP_ANDROID_AUTO),
                null,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        if (waiting.isActive) waiting.resume(resultCode to resultData)
                    }
                },
                Handler(Looper.getMainLooper()), 0, null, null,
            )
        } catch (e: Exception) {
            if (waiting.isActive) waiting.resume(0 to null)
        }
    }
}
