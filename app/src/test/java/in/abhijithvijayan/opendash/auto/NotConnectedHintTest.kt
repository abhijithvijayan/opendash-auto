package `in`.abhijithvijayan.opendash.auto

import `in`.abhijithvijayan.opendash.auto.NotConnectedHint.Cause
import org.junit.Assert.assertEquals
import org.junit.Test

class NotConnectedHintTest {
    @Test fun `no paired phone comes first`() {
        assertEquals(Cause.PAIR_PHONE, NotConnectedHint.cause(pairedPhones = 0, onPhoneHotspot = true))
    }

    @Test fun `on a phone hotspot the head unit server is the likely cause`() {
        assertEquals(Cause.START_SERVER, NotConnectedHint.cause(pairedPhones = 1, onPhoneHotspot = true))
    }

    @Test fun `otherwise the phone needs waking`() {
        assertEquals(Cause.WAKE_PHONE, NotConnectedHint.cause(pairedPhones = 2, onPhoneHotspot = false))
    }

    @Test fun `unreadable paired devices never report a missing phone`() {
        assertEquals(Cause.WAKE_PHONE, NotConnectedHint.cause(pairedPhones = null, onPhoneHotspot = false))
    }

    @Test fun `it waits half a minute`() {
        assertEquals(30_000L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 1_000))
        assertEquals(1_000L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 30_000))
        assertEquals(0L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 60_000))
    }
}
