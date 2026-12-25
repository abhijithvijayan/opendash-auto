package `in`.abhijithvijayan.opendash.auto

/**
 * What the wake over Bluetooth has come to: whether a phone is connected for calls and music while
 * Android Auto stays shut, and the log line of a round. Pure, so it is unit tested.
 */
object WakeReport {

    /** Past the first wake that may go out over a held calls link (90 s), with room for its rounds. */
    const val HELD_TOO_LONG_MS = 120_000L

    /**
     * Whether to say the phone is connected but Android Auto has not started: it held the scooter's
     * calls link, never opened Android Auto, and no further wake is coming.
     *
     * @param heldSinceMs when the calls link first stood a wake down, 0 when it does not now.
     */
    fun connectedButSilent(
        heldThisArming: Boolean,
        openedAndroidAuto: Boolean,
        wakesSpent: Boolean,
        wakesOverLink: Int,
        heldSinceMs: Long,
        nowMs: Long,
    ): Boolean = when {
        !heldThisArming || openedAndroidAuto -> false
        wakesSpent -> true
        else -> wakesOverLink == 0 && heldSinceMs > 0L && nowMs - heldSinceMs >= HELD_TOO_LONG_MS
    }

    /** `bt/wake`: state names and counts only. [recordListed] is null when the phone's records are not known. */
    fun line(outcome: String, callsLink: Boolean?, wakesOverLink: Int, gaveUp: Boolean, recordListed: Boolean?): String =
        "outcome=${outcome.lowercase()} calls_link=${known(callsLink)} over_link=$wakesOverLink " +
            "gave_up=$gaveUp aa_record=${known(recordListed)}"

    /** `bt/candidates`: LogRedact hides what follows a bare "phone=", so every count has its own prefix. */
    fun candidatesLine(verdicts: Map<String, Int>, hiddenReasons: Map<String, Int>, listingAndroidAuto: Int): String =
        (verdicts.map { "n_${it.key}=${it.value}" } +
            (if (verdicts.isEmpty()) listOf("n_paired=0") else emptyList()) +
            "n_aa_record=$listingAndroidAuto" +
            (if (hiddenReasons.isEmpty()) emptyList() else listOf("hidden=" + hiddenReasons.entries.joinToString(",") { "${it.key}:${it.value}" }))
            ).joinToString(" ")

    private fun known(value: Boolean?): String = value?.toString() ?: "unknown"
}
