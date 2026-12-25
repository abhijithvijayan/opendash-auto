package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.ConnectionStage

/**
 * When the Android Auto Bluetooth record stays up although nobody is being woken.
 *
 * A phone starts wireless Android Auto when it finds that record on a Bluetooth connection, so a
 * phone paired while the record is down never starts. Cancel therefore ends the wakes and leaves
 * the record. Pure, so each case is a unit test.
 */
object ListenPolicy {

    /** After Cancel on a phone that had already answered, how long before the record comes back. */
    const val AFTER_CANCEL_MS = 30_000L

    /** What an automatic bring-up may do. */
    enum class Start { FULL, LISTEN_ONLY, REFUSED }

    /**
     * Whether Cancel leaves the stack up and only stops the wakes. Not once the phone answered:
     * it is on its way in, and only taking the network down stops it.
     */
    fun cancelKeepsRecord(nativeListening: Boolean, phoneAnswered: Boolean): Boolean =
        nativeListening && !phoneAnswered

    fun phoneAnswered(stage: ConnectionStage?): Boolean =
        stage != null && stage.rank >= ConnectionStage.PHONE_ANSWERED.rank

    /** A bring-up after Cancel nobody asked for by hand may only listen, and only where nothing does. */
    fun automaticStart(
        cancelledByUser: Boolean,
        userRequested: Boolean,
        native: Boolean,
        running: Boolean,
        force: Boolean,
        sinceCancelMs: Long,
    ): Start = when {
        !cancelledByUser || userRequested -> Start.FULL
        !native || sinceCancelMs < AFTER_CANCEL_MS -> Start.REFUSED
        running && !force -> Start.REFUSED
        else -> Start.LISTEN_ONLY
    }
}
