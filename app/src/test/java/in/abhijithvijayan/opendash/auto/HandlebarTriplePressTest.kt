package `in`.abhijithvijayan.opendash.auto

import `in`.abhijithvijayan.opendash.auto.HandlebarTriplePress.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class HandlebarTriplePressTest {

    @Test fun threeQuickUpsSkipToTheNextTrack() {
        val t = HandlebarTriplePress()
        assertEquals(Action.Volume, t.step(up = true, nowMs = 1000))
        assertEquals(Action.Volume, t.step(up = true, nowMs = 1300))
        assertEquals(Action.Skip(next = true), t.step(up = true, nowMs = 1600))
        // A fourth press starts over.
        assertEquals(Action.Volume, t.step(up = true, nowMs = 1800))
    }

    @Test fun threeQuickDownsGoBack() {
        val t = HandlebarTriplePress()
        t.step(up = false, nowMs = 0)
        t.step(up = false, nowMs = 400)
        assertEquals(Action.Skip(next = false), t.step(up = false, nowMs = 800))
    }

    @Test fun slowOrMixedPressesStayVolume() {
        val t = HandlebarTriplePress()
        t.step(up = true, nowMs = 0)
        t.step(up = true, nowMs = 300)
        assertEquals(Action.Volume, t.step(up = true, nowMs = 300 + HandlebarTriplePress.WINDOW_MS + 1))
        val mixed = HandlebarTriplePress()
        mixed.step(up = true, nowMs = 0)
        mixed.step(up = false, nowMs = 100)
        assertEquals(Action.Volume, mixed.step(up = true, nowMs = 200))
    }
}
