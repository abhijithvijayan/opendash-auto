package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.ConnectionStage
import com.andrerinas.openheadunit.connection.ConnectionStageTracker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeBudgetTest {
    @After fun down() {
        ConnectionStageTracker.clear()
        ScooterLock.phoneHeld = false
        ScooterLock.policy.reset()
    }

    @Test fun `unasked, only a phone that has worked here is woken`() {
        assertFalse(WakeBudget.mayWake(asked = false, workedBefore = false))
        assertTrue(WakeBudget.mayWake(asked = false, workedBefore = true))
        assertTrue("a first connection is the rider's to ask for", WakeBudget.mayWake(asked = true, workedBefore = false))
    }

    @Test fun `the wakes end, sooner when nobody asked`() {
        assertFalse("none has gone out", WakeBudget.spent(asked = true, sinceMs = 0, nowMs = 9_999_999))
        assertFalse(WakeBudget.spent(asked = true, sinceMs = 1_000, nowMs = 1_000 + WakeBudget.ASKED_MS - 1))
        assertTrue(WakeBudget.spent(asked = true, sinceMs = 1_000, nowMs = 1_000 + WakeBudget.ASKED_MS))
        assertTrue(WakeBudget.spent(asked = false, sinceMs = 1_000, nowMs = 1_000 + WakeBudget.AUTOMATIC_MS))
        assertTrue("a known phone gets its reconnect first", WakeBudget.AUTOMATIC_MS > PhoneReconnectPolicy.KNOWN_PHONE_MS)
    }

    @Test fun `opening OpenAuto asks again, unless locked or already at it`() {
        assertTrue(WakeBudget.startsOnOpen(locked = false, waking = false, busy = false))
        assertFalse(WakeBudget.startsOnOpen(locked = true, waking = false, busy = false))
        assertFalse(WakeBudget.startsOnOpen(locked = false, waking = true, busy = false))
        assertFalse(WakeBudget.startsOnOpen(locked = false, waking = false, busy = true))
    }

    @Test fun `spent wakes leave a quiet screen, but a silent phone is still said`() {
        ConnectionStageTracker.beginAttempt(ConnectionStage.WAKING_PHONE)
        ConnectionStageTracker.wakesSpent(connectedButSilent = false)
        assertNull(ConnectionStageTracker.stage.value)
        assertTrue(ConnectionStageTracker.listeningOnly)

        ConnectionStageTracker.beginAttempt(ConnectionStage.WAKING_PHONE)
        ConnectionStageTracker.wakesSpent(connectedButSilent = true)
        assertEquals(ConnectionStage.PHONE_SILENT, ConnectionStageTracker.stage.value)
        // A phone that starts by itself after all.
        ConnectionStageTracker.report(ConnectionStage.PHONE_ANSWERED)
        assertEquals(ConnectionStage.PHONE_ANSWERED, ConnectionStageTracker.stage.value)
    }

    @Test fun `the phone is left alone from the moment OpenDash lets it go`() {
        assertFalse(ScooterLock.keepsPhoneAway)
        ScooterLock.phoneHeld = true
        assertTrue(ScooterLock.keepsPhoneAway)
        assertFalse("a running session waits for the lock itself", ScooterLock.holds)
        ScooterLock.phoneHeld = false
        ScooterLock.policy.onSnapshot(true) { LockPolicy.Doing.NOTHING }
        assertTrue(ScooterLock.keepsPhoneAway)
    }

    @Test fun `the snapshot says it, and an older OpenDash does not`() {
        val key = `in`.abhijithvijayan.opendash.projection.ProjectionContract.K_PHONE_HELD
        assertEquals(true, VehicleState.from { if (it == key) true else null }.phoneHeld)
        assertNull(VehicleState.from { null }.phoneHeld)
    }
}
