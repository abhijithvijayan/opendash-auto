package `in`.abhijithvijayan.opendash.auto

import `in`.abhijithvijayan.opendash.auto.HandlebarTriplePress.Skip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandlebarTriplePressTest {

    private val t = HandlebarTriplePress()

    /** Volume levels 300 ms apart, unless [gapMs] says otherwise. */
    private fun levels(vararg level: Int, gapMs: Long = 300) =
        level.toList().zipWithNext().forEachIndexed { i, (from, to) -> t.step(from, to, 1000 + i * gapMs) }

    @Test fun `three quick ups skip to the next track, back at the level before them`() {
        levels(6, 7, 8, 9)
        assertEquals(Skip(next = true, volumeBefore = 6), t.settled())
        assertNull("one skip for one triple press", t.settled())
    }

    @Test fun `three quick downs go back a track`() {
        levels(9, 8, 7, 6)
        assertEquals(Skip(next = false, volumeBefore = 9), t.settled())
    }

    @Test fun `any other number of presses is volume`() {
        levels(6, 7, 8)
        assertNull(t.settled())
        levels(6, 7, 8, 9, 10)
        assertNull(t.settled())
        levels(3, 4, 5, 6, 7, 8, 9)
        assertNull(t.settled())
    }

    @Test fun `slow or mixed presses are volume`() {
        levels(6, 7, 8, 9, gapMs = HandlebarTriplePress.WINDOW_MS + 1)
        assertNull(t.settled())
        levels(6, 7, 6, 7)
        assertNull(t.settled())
    }

    @Test fun `a level set in one go is no press, and ends a run`() {
        levels(7, 0)
        assertNull(t.settled())
        levels(6, 7, 8, 4, 5)
        assertNull(t.settled())
        // Putting the level back after a skip comes in as such a change.
        levels(6, 7, 8, 9, 6)
        assertNull(t.settled())
    }

    @Test fun `unknown and unchanged levels are ignored`() {
        t.step(-1, 7, 0)
        t.step(7, 7, 10)
        assertNull(t.settled())
    }
}
