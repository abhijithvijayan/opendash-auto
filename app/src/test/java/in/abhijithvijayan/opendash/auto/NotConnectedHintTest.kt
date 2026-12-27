package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.ConnectionStage
import com.andrerinas.openheadunit.main.HomePrimaryPolicy.Status
import `in`.abhijithvijayan.opendash.auto.NotConnectedHint.Cause
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun `a phone that stays silent is told to pair again at once`() {
        assertEquals(Cause.PAIR_AGAIN, NotConnectedHint.cause(1, onPhoneHotspot = true, stage = ConnectionStage.PHONE_SILENT))
        assertEquals(0L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 1_000, stage = ConnectionStage.PHONE_SILENT))
    }

    @Test fun `a wake or the network coming up does not start the wait again`() {
        for (stage in listOf(ConnectionStage.PREPARING_NETWORK, ConnectionStage.CREATING_NETWORK, ConnectionStage.WAKING_PHONE)) {
            assertTrue("$stage", NotConnectedHint.stillWaiting(Status.CONNECTING, stage))
        }
        assertTrue(NotConnectedHint.stillWaiting(Status.READY, null))
        assertTrue(NotConnectedHint.stillWaiting(Status.WAITING, ConnectionStage.WAITING_FOR_PHONE))
    }

    @Test fun `a phone that answered does`() {
        assertFalse(NotConnectedHint.stillWaiting(Status.CONNECTING, ConnectionStage.PHONE_ANSWERED))
        assertFalse(NotConnectedHint.stillWaiting(Status.CONNECTING, null))
        assertFalse(NotConnectedHint.stillWaiting(Status.ACTIVE_SESSION, null))
        assertFalse(NotConnectedHint.stillWaiting(Status.RECONNECTING, ConnectionStage.WAITING_FOR_PHONE))
    }

    @Test fun `with Bluetooth off the way without it is offered at once, not pairing`() {
        assertEquals(Cause.BLUETOOTH_OFF, NotConnectedHint.cause(0, onPhoneHotspot = false, bluetoothOff = true))
        assertEquals(Cause.START_SERVER, NotConnectedHint.cause(0, onPhoneHotspot = true, bluetoothOff = true))
        assertEquals(0L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 1_000, bluetoothOff = true))
    }

    @Test fun `with the head unit server chosen no hint is about Bluetooth`() {
        for (paired in listOf(null, 0, 1)) for (iphone in listOf(true, false)) for (off in listOf(true, false)) {
            assertEquals(Cause.SERVER_CHOSEN, NotConnectedHint.cause(paired, false, ConnectionStage.SEARCHING, iphone, serverChosen = true, bluetoothOff = off))
            assertEquals(Cause.START_SERVER, NotConnectedHint.cause(paired, true, ConnectionStage.SEARCHING, iphone, serverChosen = true, bluetoothOff = off))
        }
    }

    @Test fun `it waits half a minute`() {
        assertEquals(30_000L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 1_000))
        assertEquals(1_000L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 30_000))
        assertEquals(0L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 60_000))
    }

    @Test fun `only an iPhone paired says so at once, whatever the step`() {
        assertEquals(Cause.ONLY_IPHONE, NotConnectedHint.cause(0, onPhoneHotspot = true, stage = ConnectionStage.PHONE_SILENT, iphonePaired = true))
        assertEquals(0L, NotConnectedHint.remainingMs(idleSinceMs = 1_000, nowMs = 1_000, onlyIphone = true))
        assertEquals(Cause.WAKE_PHONE, NotConnectedHint.cause(1, onPhoneHotspot = false, iphonePaired = true))
        assertEquals(Cause.WAKE_PHONE, NotConnectedHint.cause(null, onPhoneHotspot = false, iphonePaired = true))
    }
}
