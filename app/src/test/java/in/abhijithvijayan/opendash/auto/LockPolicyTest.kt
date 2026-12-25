package `in`.abhijithvijayan.opendash.auto

import `in`.abhijithvijayan.opendash.auto.LockPolicy.Action
import `in`.abhijithvijayan.opendash.auto.LockPolicy.Doing
import `in`.abhijithvijayan.opendash.auto.LockPolicy.Resume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockPolicyTest {
    private val policy = LockPolicy()

    private fun snapshot(locked: Boolean?, doing: Doing = Doing.NOTHING) = policy.onSnapshot(locked) { doing }

    @Test fun `a lock ends a session and the unlock brings it back`() {
        assertEquals(Action.Hold(Doing.SESSION), snapshot(true, Doing.SESSION))
        assertTrue(policy.holds)
        assertEquals(Action.None, snapshot(true))
        assertEquals(Action.Release(Resume.FULL), snapshot(false))
        assertFalse(policy.holds)
        assertEquals(Action.None, snapshot(false))
    }

    @Test fun `what comes back is what was going on`() {
        assertEquals(Resume.FULL, LockPolicy.resumeFor(Doing.CONNECTING))
        assertEquals(Resume.FULL, LockPolicy.resumeFor(Doing.WAKING))
        assertEquals(Resume.LISTEN, LockPolicy.resumeFor(Doing.LISTENING))
        assertEquals(Resume.NONE, LockPolicy.resumeFor(Doing.NOTHING))
    }

    @Test fun `a rider who had disconnected gets nothing back`() {
        snapshot(true, Doing.NOTHING)
        assertEquals(Action.Release(Resume.NONE), snapshot(false))
    }

    @Test fun `an OpenDash that says nothing about the lock changes nothing`() {
        assertEquals(Action.None, snapshot(null, Doing.SESSION))
        assertFalse(policy.holds)
        assertEquals(Action.None, snapshot(false, Doing.SESSION))
    }

    @Test fun `the link lost while locked starts nothing, and the next snapshot decides`() {
        snapshot(true, Doing.SESSION)
        policy.onLinkLost()
        assertFalse(policy.holds)
        assertEquals(Action.None, snapshot(null))
        // Still locked: the session it ended first is still owed.
        assertEquals(Action.Hold(Doing.NOTHING), snapshot(true))
        assertEquals(Action.Release(Resume.FULL), snapshot(false))
    }

    @Test fun `unlocked while the link was away`() {
        snapshot(true, Doing.SESSION)
        policy.onLinkLost()
        assertEquals(Action.Release(Resume.FULL), snapshot(false))
    }

    @Test fun `a phone that arrives on a locked scooter starts at the unlock`() {
        snapshot(true)
        policy.onStartRefused(wakes = true)
        assertEquals(Action.Release(Resume.FULL), snapshot(false))
    }

    @Test fun `a refused start of a cancelled stack only listens again`() {
        snapshot(true)
        policy.onStartRefused(wakes = false)
        assertEquals(Action.Release(Resume.LISTEN), snapshot(false))
    }

    @Test fun `a refusal with no lock owes nothing`() {
        policy.onStartRefused(wakes = true)
        assertEquals(Action.None, snapshot(false))
    }

    @Test fun `a rider's choice after the link went drops what was owed`() {
        snapshot(true, Doing.SESSION)
        policy.onLinkLost()
        policy.onRiderChoice()
        assertEquals(Action.None, snapshot(false))
    }

    @Test fun `what was going on is named by the furthest step`() {
        assertEquals(Doing.SESSION, LockPolicy.doing(session = true, connecting = true, stackUp = true, wakes = true))
        assertEquals(Doing.CONNECTING, LockPolicy.doing(session = false, connecting = true, stackUp = true, wakes = false))
        assertEquals(Doing.WAKING, LockPolicy.doing(session = false, connecting = false, stackUp = true, wakes = true))
        assertEquals(Doing.LISTENING, LockPolicy.doing(session = false, connecting = false, stackUp = true, wakes = false))
        assertEquals(Doing.NOTHING, LockPolicy.doing(session = false, connecting = false, stackUp = false, wakes = true))
    }

    @Test fun `the snapshot carries the lock, and an older OpenDash does not`() {
        val key = `in`.abhijithvijayan.opendash.projection.ProjectionContract.K_LOCKED
        assertEquals(true, VehicleState.from { if (it == key) true else null }.locked)
        assertEquals(null, VehicleState.from { null }.locked)
    }
}
