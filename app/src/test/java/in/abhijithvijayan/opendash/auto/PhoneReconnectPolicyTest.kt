package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.ConnectionStage
import com.andrerinas.openheadunit.connection.ConnectionStagePolicy
import com.andrerinas.openheadunit.connection.wifi.modes.nativeaa.HandsFreeWakeEscalationPolicy
import com.andrerinas.openheadunit.main.HomePrimaryPolicy.Status
import `in`.abhijithvijayan.opendash.auto.PhoneReconnectPolicy.Outcome
import `in`.abhijithvijayan.opendash.projection.ProjectionContract as C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneReconnectPolicyTest {
    private fun may(
        wakes: Boolean = true, linked: Boolean = true, opened: Boolean = false,
        session: Boolean = false, call: Boolean = false, last: Long = 0, now: Long = 500_000,
    ) = PhoneReconnectPolicy.mayAsk(wakes, linked, opened, session, call, last, now)

    @Test fun `a phone new here waits little, one that starts by itself is given its time`() {
        assertEquals(10_000L, PhoneReconnectPolicy.waitMs(ranAndroidAutoHere = false))
        assertEquals(45_000L, PhoneReconnectPolicy.waitMs(ranAndroidAutoHere = true))
        assertTrue(PhoneReconnectPolicy.KNOWN_PHONE_MS < HandsFreeWakeEscalationPolicy.ESCALATE_AFTER_MS)
    }

    @Test fun `asked only for a linked phone that is wanted and silent`() {
        assertTrue(may())
        assertFalse("cancelled, listening only or locked", may(wakes = false))
        assertFalse("nothing to drop", may(linked = false))
        assertFalse(may(opened = true))
        assertFalse(may(session = true))
        assertFalse("a call rides on the link", may(call = true))
    }

    @Test fun `a bring-up the reconnect causes does not ask again`() {
        assertFalse(may(last = 400_000, now = 400_000 + PhoneReconnectPolicy.COOLDOWN_MS - 1))
        assertTrue(may(last = 400_000, now = 400_000 + PhoneReconnectPolicy.COOLDOWN_MS))
        assertTrue(PhoneReconnectPolicy.COOLDOWN_MS > C.RECONNECT_QUIET_MS)
    }

    @Test fun `an OpenDash too old, or a scooter that cannot, is not asked again`() {
        assertEquals(Outcome.STARTED, PhoneReconnectPolicy.outcome(C.PAGE_ANSWERED, C.RECONNECT_STARTED))
        for (later in listOf(C.RECONNECT_BUSY, C.PAGE_LOCKED, C.PAGE_MOVING)) {
            assertEquals(Outcome.LATER, PhoneReconnectPolicy.outcome(C.PAGE_ANSWERED, later))
        }
        assertEquals(Outcome.CANNOT, PhoneReconnectPolicy.outcome(0, null))
        assertEquals(Outcome.CANNOT, PhoneReconnectPolicy.outcome(C.PAGE_ANSWERED, C.PAGE_UNAVAILABLE))
    }

    @Test fun `the step offers no Try again, is hidden while only listening, and gives way to a phone that answers`() {
        assertFalse(NotConnectedHint.stillWaiting(Status.CONNECTING, ConnectionStage.RECONNECTING_PHONE))
        assertNull(ConnectionStagePolicy.whileListeningOnly(ConnectionStage.RECONNECTING_PHONE))
        assertTrue(ConnectionStagePolicy.shouldApply(ConnectionStage.RECONNECTING_PHONE, ConnectionStage.PHONE_ANSWERED))
        assertFalse(ConnectionStagePolicy.shouldApply(ConnectionStage.RECONNECTING_PHONE, ConnectionStage.WAITING_FOR_PHONE))
    }
}
