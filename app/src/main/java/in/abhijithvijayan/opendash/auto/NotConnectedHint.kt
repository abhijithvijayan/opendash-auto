package `in`.abhijithvijayan.opendash.auto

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

        /** The scooter is on a phone's hotspot and nothing answered there: [Show me]. */
        START_SERVER,

        /** The Bluetooth wake found the phone asleep or Android Auto closed: [Try again]. */
        WAKE_PHONE,
    }

    /**
     * [pairedPhones] is null when the paired devices cannot be read (no permission), so a phone
     * that is there is not reported missing. [onPhoneHotspot] is the scooter joined to a network
     * whose gateway could be a phone's head unit server.
     */
    fun cause(pairedPhones: Int?, onPhoneHotspot: Boolean): Cause = when {
        pairedPhones == 0 -> Cause.PAIR_PHONE
        onPhoneHotspot -> Cause.START_SERVER
        else -> Cause.WAKE_PHONE
    }

    /** Milliseconds until the hint is due, 0 when it shows now. [idleSinceMs] is when the wait began. */
    fun remainingMs(idleSinceMs: Long, nowMs: Long): Long = (AFTER_MS - (nowMs - idleSinceMs)).coerceAtLeast(0)
}
