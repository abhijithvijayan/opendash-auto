package com.andrerinas.openheadunit.utils

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mock

class CarLauncherSettingsPolicyTest {

    private var savedLogger: AppLog.Logger? = null

    @Before
    fun setUp() {
        savedLogger = AppLog.LOGGER
        AppLog.LOGGER = object : AppLog.Logger {
            override fun println(priority: Int, tag: String, msg: String) {}
        }
    }

    @After
    fun tearDown() {
        savedLogger?.let { AppLog.LOGGER = it }
    }

    @Test
    fun `when car launcher is not active, raw settings are respected`() {
        val mockContext = mock(Context::class.java)
        val mockPrefs = mock(SharedPreferences::class.java)
        val mockPm = mock(PackageManager::class.java)

        `when`(mockContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mockPrefs)
        `when`(mockContext.packageManager).thenReturn(mockPm)

        `when`(mockPrefs.getBoolean(eq(Settings.KEY_ENABLE_CAR_LAUNCHER), eq(false))).thenReturn(false)
        `when`(mockPrefs.getBoolean(eq("kill-on-disconnect"), eq(false))).thenReturn(true)
        `when`(mockPrefs.getBoolean(eq("reopen-on-reconnection"), eq(true))).thenReturn(true)
        `when`(mockPrefs.getInt(eq("aa-exit-action"), eq(Settings.ExitAction.DISCONNECT.value)))
            .thenReturn(Settings.ExitAction.OEM_LAUNCHER.value)

        val settings = Settings(mockContext)
        assertFalse(settings.isCarLauncherActive)
        assertTrue(settings.killOnDisconnect)
        assertTrue(settings.reopenOnReconnection)
        assertEquals(Settings.ExitAction.OEM_LAUNCHER, settings.aaExitAction)
    }

    @Test
    fun `a stored car launcher mode never turns on, so nothing is overridden`() {
        val mockContext = mock(Context::class.java)
        val mockPrefs = mock(SharedPreferences::class.java)
        val mockPm = mock(PackageManager::class.java)

        `when`(mockContext.getSharedPreferences(anyString(), anyInt())).thenReturn(mockPrefs)
        `when`(mockContext.packageManager).thenReturn(mockPm)

        // Car launcher is enabled
        `when`(mockPrefs.getBoolean(eq(Settings.KEY_ENABLE_CAR_LAUNCHER), eq(false))).thenReturn(true)
        // Stored settings that would conflict or cause unwanted behavior
        `when`(mockPrefs.getBoolean(eq("kill-on-disconnect"), eq(false))).thenReturn(true)
        `when`(mockPrefs.getBoolean(eq("reopen-on-reconnection"), eq(true))).thenReturn(true)
        `when`(mockPrefs.getInt(eq("aa-exit-action"), eq(Settings.ExitAction.DISCONNECT.value)))
            .thenReturn(Settings.ExitAction.OEM_LAUNCHER.value)

        val settings = Settings(mockContext)
        // OpenDash Auto: OpenDash is the home app, whatever an old build or a backup stored.
        assertFalse(settings.enableCarLauncher)
        assertFalse(settings.isCarLauncherActive)
        assertTrue(settings.killOnDisconnect)
        assertTrue(settings.reopenOnReconnection)
        assertEquals(Settings.ExitAction.OEM_LAUNCHER, settings.aaExitAction)
        // Raw preferences are preserved:
        assertTrue(settings.rawKillOnDisconnect)
        assertTrue(settings.rawReopenOnReconnection)
        assertEquals(Settings.ExitAction.OEM_LAUNCHER, settings.rawAaExitAction)
    }
}
