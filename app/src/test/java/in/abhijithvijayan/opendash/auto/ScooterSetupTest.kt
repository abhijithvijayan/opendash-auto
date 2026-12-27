package `in`.abhijithvijayan.opendash.auto

import android.app.Application
import android.content.Context
import com.andrerinas.openheadunit.connection.wifi.WifiLauncherMode
import com.andrerinas.openheadunit.connection.wifi.modes.helper.HelperStrategy
import com.andrerinas.openheadunit.main.HomePrimaryPolicy
import com.andrerinas.openheadunit.utils.HomeUiHelper
import com.andrerinas.openheadunit.utils.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ScooterSetupTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences(Settings.PREFS_NAME, Context.MODE_PRIVATE)

    @Before fun clear() {
        prefs.edit().clear().commit()
    }

    @Test fun `a fresh install is Wi-Fi only and the home card means Wi-Fi`() {
        val settings = Settings(context)
        assertEquals(setOf(Settings.ConnectionMode.WIFI), settings.connectionModes)
        assertFalse(settings.showsUsb())
        assertFalse(settings.showsSelf())
        val decision = HomePrimaryPolicy.decide(
            HomePrimaryPolicy.Input(
                chosen = HomeUiHelper.chosenConnections(settings),
                lastConnection = null,
                usbPhoneDetected = true,
                sessionActive = false,
                reconnectTarget = null,
                wifiScanning = false,
            )
        )
        assertEquals(HomePrimaryPolicy.Connection.WIFI, decision.primary)
        assertTrue(decision.barConnections.isEmpty())
    }

    @Test fun `an older USB, Self Mode and launcher setup is brought back to Wi-Fi once`() {
        prefs.edit()
            .putStringSet("connection-modes", setOf("usb", "self"))
            .putString("last-connection-type", "usb")
            .putString("last-connection-usb-device", "phone")
            .putBoolean("enable-car-launcher", true)
            .putBoolean("auto-start-on-usb", true)
            .putBoolean("auto-start-self-mode", true)
            .commit()
        val settings = Settings(context)
        assertTrue(settings.applyScooterSetup())
        assertEquals(setOf("wifi"), prefs.getStringSet("connection-modes", null))
        assertEquals("", settings.lastConnectionType)
        assertEquals("", settings.lastConnectionUsbDevice)
        assertFalse(prefs.contains("enable-car-launcher"))
        assertFalse(prefs.contains("auto-start-on-usb"))
        assertFalse(prefs.contains("auto-start-self-mode"))
        assertFalse(settings.applyScooterSetup())
    }

    @Test fun `a Wi-Fi last connection is kept`() {
        prefs.edit().putString("last-connection-type", "wifi").putString("last-connection-ip", "10.0.0.1").commit()
        Settings(context).applyScooterSetup()
        assertEquals("wifi", Settings(context).lastConnectionType)
        assertEquals("10.0.0.1", Settings(context).lastConnectionIp)
    }

    @Test fun `stored values cannot turn USB, Self Mode or the launcher back on`() {
        prefs.edit()
            .putStringSet("connection-modes", setOf("usb"))
            .putBoolean("enable-car-launcher", true)
            .putBoolean("listen-for-usb-devices", true)
            .putBoolean("auto-start-on-usb", true)
            .putBoolean("auto-start-self-mode", true)
            .commit()
        val settings = Settings(context)
        assertEquals(setOf(Settings.ConnectionMode.WIFI), settings.connectionModes)
        assertFalse(settings.enableCarLauncher)
        assertFalse(settings.isCarLauncherActive)
        assertFalse(settings.listenForUsbDevices)
        assertFalse(settings.autoStartOnUsb)
        assertFalse(settings.autoStartSelfMode)
        settings.enableCarLauncher = true
        assertFalse(settings.enableCarLauncher)
    }

    @Test fun `nothing opens OpenAuto by itself over the dashboard`() {
        prefs.edit()
            .putBoolean("auto-start-on-boot", true)
            .putBoolean("auto-start-on-screen-on", true)
            .putBoolean("auto-start-on-wifi", true)
            .putStringSet("auto-start-bt-macs", setOf("AA:BB:CC:DD:EE:FF"))
            .commit()
        val settings = Settings(context)
        assertFalse(settings.autoStartOnBoot)
        assertFalse(settings.autoStartOnScreenOn)
        assertFalse(settings.autoStartOnWifi)
        assertTrue(settings.autoStartBluetoothDeviceMacs.isEmpty())
        Settings.syncAutoStartOnBootToDeviceStorage(context, true)
        Settings.syncAutoStartBtMacsToDeviceStorage(context, setOf("AA:BB:CC:DD:EE:FF"))
        assertFalse(Settings.isAutoStartOnBootEnabled(context))
        assertTrue(Settings.getAutoStartBtMacs(context).isEmpty())
    }

    @Test fun `the scooter's identity, volume buttons and helper route cannot be changed`() {
        prefs.edit()
            .putString("vehicle-make", "Tesla")
            .putString("vehicle-display-name", "My car")
            .putInt("vehicle-type", 0)
            .putBoolean("right-hand-drive", true)
            .putStringSet("vehicle-car-bt-macs", setOf("AA:BB:CC:DD:EE:FF"))
            .putString("head-unit-make", "Google")
            .putBoolean("volume-keys-to-phone", true)
            .putInt("helper-connection-strategy", HelperStrategy.NEARBY_DEVICES.id)
            .commit()
        val settings = Settings(context)
        assertFalse(settings.hasStoredVehicleIdentity())
        assertEquals("OpenDash", settings.vehicleDisplayName)
        assertEquals(ScooterDefaults.VEHICLE_TYPE, settings.vehicleType)
        assertFalse(settings.rightHandDrive)
        assertTrue(settings.carBluetoothDeviceMacs.isEmpty())
        assertEquals("OpenDash", settings.headUnitMake)
        assertEquals("OpenAuto", settings.headUnitModel)
        assertFalse(settings.volumeKeysToPhone)
        assertEquals(HelperStrategy.WIFI_DIRECT, settings.helperConnectionStrategy)
    }

    @Test fun `an older wireless mode and car identity are brought back`() {
        prefs.edit()
            .putInt("wifi-connection-mode", WifiLauncherMode.HELPER.id)
            .putString("vehicle-model", "Model 3")
            .putString("vehicle-id", "kept-id")
            .commit()
        Settings(context).applyScooterSetup()
        assertEquals(WifiLauncherMode.NATIVE, Settings(context).wifiConnectionMode)
        assertFalse(prefs.contains("vehicle-model"))
        // The phone knows the scooter by this id: changing it would make it a new vehicle.
        assertEquals("kept-id", Settings(context).vehicleId)
    }

    @Test fun `the head unit server the rider chose stays chosen`() {
        Settings(context).applyScooterSetup()
        Settings(context).wifiConnectionMode = WifiLauncherMode.AUTO
        assertFalse(Settings(context).applyScooterSetup())
        assertEquals(WifiLauncherMode.AUTO, Settings(context).wifiConnectionMode)
        assertTrue("wifiConnectionMode" in ScooterSettings.BASIC)
    }

    @Test fun `a reset applies the scooter setup again`() {
        val settings = Settings(context)
        settings.reset()
        assertEquals(ScooterSetup.VERSION, prefs.getInt(ScooterSetup.KEY_APPLIED, 0))
        assertEquals(setOf("wifi"), prefs.getStringSet("connection-modes", null))
    }
}
