package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.ConnectionStage
import `in`.abhijithvijayan.opendash.auto.ListenPolicy.Start
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenPolicyTest {
    private fun start(
        cancelled: Boolean = true, user: Boolean = false, native: Boolean = true,
        running: Boolean = false, force: Boolean = false, since: Long = 60_000,
    ) = ListenPolicy.automaticStart(cancelled, user, native, running, force, since)

    @Test fun `cancel while waiting or waking keeps the record`() {
        for (stage in listOf(null, ConnectionStage.CREATING_NETWORK, ConnectionStage.WAITING_FOR_PHONE, ConnectionStage.WAKING_PHONE)) {
            assertTrue("$stage", ListenPolicy.cancelKeepsRecord(true, ListenPolicy.phoneAnswered(stage)))
        }
    }

    @Test fun `cancel on a phone that answered takes the stack down`() {
        for (stage in listOf(ConnectionStage.PHONE_ANSWERED, ConnectionStage.PHONE_JOINING, ConnectionStage.CONNECTING)) {
            assertFalse("$stage", ListenPolicy.cancelKeepsRecord(true, ListenPolicy.phoneAnswered(stage)))
        }
    }

    @Test fun `with no record up there is nothing to keep`() {
        assertFalse(ListenPolicy.cancelKeepsRecord(nativeListening = false, phoneAnswered = false))
    }

    @Test fun `without a cancel, or asked for by hand, the start is whole`() {
        assertEquals(Start.FULL, start(cancelled = false))
        assertEquals(Start.FULL, start(user = true, since = 0))
    }

    @Test fun `after a cancel an automatic start only listens`() {
        assertEquals(Start.LISTEN_ONLY, start())
        assertEquals(Start.LISTEN_ONLY, start(running = true, force = true))
    }

    @Test fun `it leaves a running record alone and waits out the cancelled phone`() {
        assertEquals(Start.REFUSED, start(running = true))
        assertEquals(Start.REFUSED, start(since = ListenPolicy.AFTER_CANCEL_MS - 1))
        assertEquals(Start.REFUSED, start(native = false))
    }
}
