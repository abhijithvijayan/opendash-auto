package com.andrerinas.openheadunit.utils

import android.app.Application
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The device-storage copy of "is USB chosen" that the attach screen reads before unlock.
 * OpenDash Auto: the scooter's USB port is out of reach, so it never reads as chosen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class SettingsUsbSelectedMirrorTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun `with nothing stored USB is not chosen`() {
        assertFalse(Settings.isUsbSelected(context))
    }

    @Test fun `choosing USB never sets the mirror`() {
        val settings = Settings(context)
        settings.connectionModes = setOf(Settings.ConnectionMode.WIFI, Settings.ConnectionMode.USB)
        assertFalse(Settings.isUsbSelected(context))
        settings.connectionModes = emptySet()
        assertFalse(Settings.isUsbSelected(context))
    }

    @Test fun `reset leaves the mirror off`() {
        val settings = Settings(context)
        settings.reset()
        assertFalse(Settings.isUsbSelected(context))
    }
}
