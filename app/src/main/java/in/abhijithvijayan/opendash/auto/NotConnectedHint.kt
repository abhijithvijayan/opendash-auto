package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.ConnectionStage
import com.andrerinas.openheadunit.main.HomePrimaryPolicy.Status

/**
 * What the home says when nothing has connected for a while: one likely cause and one button,
 * instead of a list of settings. Pure, so the order is a unit test.
 */
object NotConnectedHint {

    /** How long the home waits with nothing on its way before it says anything. */
    const val AFTER_MS = 30_000L

    enum class Cause {
        /** No paired Android phone: [Open Bluetooth]. */
        PAIR_PHONE,

        /** Only an iPhone is paired, which has no Android Auto: [Open Bluetooth]. */
        ONLY_IPHONE,

        /** The scooter is on a phone's hotspot and nothing answered there: [Show me]. */
        START_SERVER,

        /** The rider chose the head unit server and none has answered: [Show me]. */
        SERVER_CHOSEN,

        /** The scooter's Bluetooth is off, so no phone can be woken: [Show me] offers the server. */
        BLUETOOTH_OFF,

        /** The Bluetooth wake found the phone asleep or Android Auto closed: [Try again]. */
        WAKE_PHONE,

        /** The phone is connected for calls and music and no wake opened Android Auto: [Pair again]. */
        PAIR_AGAIN,
    }

    /**
     * Whether the home still has nothing but waiting to show. A wake or the network coming up goes
     * out every few seconds while the phone stays away, so those steps do not start the wait again;
     * a phone that answered does, and so does OpenDash reconnecting it, which "Try again" would cut off.
     */
    fun stillWaiting(status: Status, stage: ConnectionStage?): Boolean = when (status) {
        Status.READY, Status.WAITING, Status.SEARCHING -> true
        Status.CONNECTING -> stage == ConnectionStage.PREPARING_NETWORK ||
            stage == ConnectionStage.CREATING_NETWORK || stage == ConnectionStage.WAKING_PHONE
        else -> false
    }

    /**
     * [pairedPhones] is null when the paired devices cannot be read (no permission), so a phone
     * that is there is not reported missing. [onPhoneHotspot] is the scooter joined to a phone's own
     * hotspot, not to just any router. [stage] is the step the home shows. [iphonePaired] is an
     * iPhone among the paired devices. With [bluetoothOff] nothing reads as paired, so it goes
     * before every cause that looks at the paired devices.
     */
    fun cause(
        pairedPhones: Int?, onPhoneHotspot: Boolean, stage: ConnectionStage? = null, iphonePaired: Boolean = false,
        serverChosen: Boolean = false, bluetoothOff: Boolean = false,
    ): Cause = when {
        serverChosen -> if (onPhoneHotspot) Cause.START_SERVER else Cause.SERVER_CHOSEN
        bluetoothOff -> if (onPhoneHotspot) Cause.START_SERVER else Cause.BLUETOOTH_OFF
        onlyIphone(pairedPhones, iphonePaired) -> Cause.ONLY_IPHONE
        stage == ConnectionStage.PHONE_SILENT -> Cause.PAIR_AGAIN
        pairedPhones == 0 -> Cause.PAIR_PHONE
        onPhoneHotspot -> Cause.START_SERVER
        else -> Cause.WAKE_PHONE
    }

    fun onlyIphone(pairedPhones: Int?, iphonePaired: Boolean): Boolean = pairedPhones == 0 && iphonePaired

    /** Milliseconds until the hint is due, 0 when it shows now. [idleSinceMs] is when the wait began. */
    fun remainingMs(idleSinceMs: Long, nowMs: Long, stage: ConnectionStage? = null, onlyIphone: Boolean = false, bluetoothOff: Boolean = false): Long =
        // The silent step has waited for minutes already, and no wait makes an iPhone or a dead radio answer.
        if (onlyIphone || bluetoothOff || stage == ConnectionStage.PHONE_SILENT) 0L else (AFTER_MS - (nowMs - idleSinceMs)).coerceAtLeast(0)
}
