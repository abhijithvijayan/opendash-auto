package `in`.abhijithvijayan.opendash.auto

/**
 * Three quick presses of the Ola handlebar's volume key in one direction skip a track: up is
 * next, down is previous. The dash reports each press as one volume step (OlaVolumeReceiver pins
 * it in the middle, so every press is a step), and each step has already gone to the phone as a
 * volume key by the third, so the skip also takes back the two earlier steps. Pure.
 */
class HandlebarTriplePress(private val windowMs: Long = WINDOW_MS) {

    sealed class Action {
        /** Send this step to the phone as the volume key, as before. */
        object Volume : Action()

        /** Take back the two earlier steps, then skip: [next] true for the next track. */
        data class Skip(val next: Boolean) : Action()
    }

    private var up = false
    private var count = 0
    private var lastAtMs = 0L

    fun step(up: Boolean, nowMs: Long): Action {
        count = if (count > 0 && up == this.up && nowMs - lastAtMs in 0..windowMs) count + 1 else 1
        this.up = up
        lastAtMs = nowMs
        if (count < 3) return Action.Volume
        count = 0
        return Action.Skip(next = up)
    }

    companion object {
        /** The most between two presses of one triple press. */
        const val WINDOW_MS = 450L
    }
}
