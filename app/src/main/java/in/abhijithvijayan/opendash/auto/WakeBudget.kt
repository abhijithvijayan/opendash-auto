package `in`.abhijithvijayan.opendash.auto

/**
 * How long, and for whom, a phone is woken over Bluetooth. A phone that can start Android Auto does
 * so within seconds of a wake; the wakes used to go on for hours at one that never would, and took
 * its Bluetooth again and again. When the time is up the stack only listens, so a phone that starts
 * by itself still gets in. Pure, so each case is a unit test.
 */
object WakeBudget {

    /** The rider opened OpenAuto or pressed Connect. Room for one reconnect by OpenDash. */
    const val ASKED_MS = 120_000L

    /** Nobody asked: the unlock put it back. Past [PhoneReconnectPolicy.KNOWN_PHONE_MS]. */
    const val AUTOMATIC_MS = 90_000L

    /** Unasked, only a phone that has run Android Auto here is woken. */
    fun mayWake(asked: Boolean, workedBefore: Boolean): Boolean = asked || workedBefore

    /** [sinceMs] is when the wakes began, 0 when none has. */
    fun spent(asked: Boolean, sinceMs: Long, nowMs: Long): Boolean =
        sinceMs > 0L && nowMs - sinceMs >= (if (asked) ASKED_MS else AUTOMATIC_MS)

    /** Opening OpenAuto is asking for Android Auto, whatever was cancelled or given up on before. */
    fun startsOnOpen(locked: Boolean, waking: Boolean, busy: Boolean): Boolean = !locked && !waking && !busy
}
