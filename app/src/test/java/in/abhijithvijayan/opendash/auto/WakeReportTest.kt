package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.wifi.modes.nativeaa.HandsFreeWakeEscalationPolicy
import `in`.abhijithvijayan.opendash.applog.LogRedact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeReportTest {
    private fun silent(
        held: Boolean = true, opened: Boolean = false, spent: Boolean = false,
        overLink: Int = 0, since: Long = 1_000, now: Long = 1_000,
    ) = WakeReport.connectedButSilent(held, opened, spent, overLink, since, now)

    @Test fun `spent wakes on a phone that held the calls link say so`() {
        assertTrue(silent(spent = true, overLink = 1, since = 0))
    }

    @Test fun `a phone that opened Android Auto is never called silent`() {
        assertFalse(silent(opened = true, spent = true))
    }

    @Test fun `a phone without the calls link is never said to be connected for calls`() {
        assertFalse(silent(held = false, spent = true))
    }

    @Test fun `a held link no wake may go over is told after the wait`() {
        assertFalse(silent(now = 1_000 + WakeReport.HELD_TOO_LONG_MS - 1))
        assertTrue(silent(now = 1_000 + WakeReport.HELD_TOO_LONG_MS))
        assertFalse("a wake went out and its rounds still run", silent(overLink = 1, now = 1_000_000))
        assertTrue(WakeReport.HELD_TOO_LONG_MS > HandsFreeWakeEscalationPolicy.ESCALATE_AFTER_MS)
    }

    @Test fun `the counts survive redaction`() {
        val line = WakeReport.candidatesLine(mapOf("phone" to 2, "not_a_phone" to 1), mapOf("audio_device" to 1), 1)
        assertEquals("n_phone=2 n_not_a_phone=1 n_aa_record=1 hidden=audio_device:1", line)
        assertEquals(line, LogRedact.clean(line))
        assertEquals("n_paired=0 n_aa_record=0", WakeReport.candidatesLine(emptyMap(), emptyMap(), 0))
    }

    @Test fun `the wake line survives redaction`() {
        val line = WakeReport.line("HELD_LINK", true, 1, false, null)
        assertEquals("outcome=held_link calls_link=true over_link=1 gave_up=false aa_record=unknown", line)
        assertEquals(line, LogRedact.clean(line))
    }
}
