package `in`.abhijithvijayan.opendash.auto

import kotlin.math.abs

/**
 * Three quick presses of the Ola handlebar's volume key in one direction skip a track: up is
 * next, down is previous. The dash reports a press only as one step of the music volume, and the
 * phone (over Bluetooth) and OpenDash's slider move that same volume. So a skip is exactly three
 * steps and then quiet: more than three is somebody changing the volume. Pure.
 */
class HandlebarTriplePress(private val windowMs: Long = WINDOW_MS) {

    /** Skip a track and put the volume back to [volumeBefore]: [next] true for the next track. */
    data class Skip(val next: Boolean, val volumeBefore: Int)

    private var up = false
    private var count = 0
    private var lastAtMs = 0L
    private var before = -1

    /** The music volume went [from] one level [to] another. */
    fun step(from: Int, to: Int, nowMs: Long) {
        if (from < 0 || to < 0 || from == to) return
        if (abs(to - from) != 1) {
            count = 0
            return
        }
        val rose = to > from
        if (count > 0 && rose == up && nowMs - lastAtMs in 0..windowMs) {
            count++
        } else {
            count = 1
            before = from
        }
        up = rose
        lastAtMs = nowMs
    }

    /** Asked once [WINDOW_MS] has passed without a step: the skip the run was, or null for volume. */
    fun settled(): Skip? {
        val skip = if (count == 3) Skip(next = up, volumeBefore = before) else null
        count = 0
        return skip
    }

    companion object {
        /** The most between two presses of one triple press, and the quiet that ends it. */
        const val WINDOW_MS = 450L
    }
}
