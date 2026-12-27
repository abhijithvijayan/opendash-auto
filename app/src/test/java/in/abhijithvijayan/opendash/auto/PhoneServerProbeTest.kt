package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.UnresponsivePeerPolicy
import com.andrerinas.openheadunit.connection.wifi.WifiLauncherMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneServerProbeTest {
    private fun refusal(busy: Boolean = false, exited: Boolean = false, handshake: Boolean = false, joining: Boolean = false) =
        PhoneServerProbe.refusal(busy, exited, handshake, joining)

    @Test fun onlyTheDefaultRouteIsLimitedToTheGateway() {
        assertTrue(PhoneServerProbe.gatewayOnly(WifiLauncherMode.NATIVE))
        for (mode in WifiLauncherMode.entries - WifiLauncherMode.NATIVE) assertFalse("$mode", PhoneServerProbe.gatewayOnly(mode))
    }

    @Test fun nothingElseMayBeUnderWay() {
        assertNull(refusal())
        assertNotNull(refusal(busy = true))
        assertNotNull(refusal(exited = true))
        assertNotNull(refusal(handshake = true))
        assertNotNull(refusal(joining = true))
    }

    @Test fun aStackPutBackToListenLooksOnlyWithOpenAutoOnScreen() {
        assertNotNull(PhoneServerProbe.refusal(sessionBusy = false, userExited = false, listeningBehind = true))
        assertNull(PhoneServerProbe.refusal(sessionBusy = false, userExited = false, listeningBehind = false))
    }

    @Test fun theChosenServerIsLookedForOnWifiAlone() {
        assertTrue(PhoneServerProbe.waitsForWifi(WifiLauncherMode.AUTO, wifiJoined = false))
        assertFalse(PhoneServerProbe.waitsForWifi(WifiLauncherMode.AUTO, wifiJoined = true))
        for (mode in WifiLauncherMode.entries - WifiLauncherMode.AUTO) {
            assertFalse("$mode", PhoneServerProbe.waitsForWifi(mode, wifiJoined = false))
            assertFalse("$mode", PhoneServerProbe.wifiOnly(mode))
        }
        assertTrue(PhoneServerProbe.wifiOnly(WifiLauncherMode.AUTO))
    }

    @Test fun theGatewayIsDialledOnlyOnAJoinedNetwork() {
        assertEquals("192.168.43.1", PhoneServerProbe.target("192.168.43.20", "192.168.43.1"))
        // dhcpInfo keeps the last network's gateway after the scooter has left it.
        assertNull(PhoneServerProbe.target(null, "192.168.43.1"))
        assertNull(PhoneServerProbe.target("192.168.43.20", null))
        assertNull(PhoneServerProbe.target("192.168.43.20", "0.0.0.0"))
        assertNull(PhoneServerProbe.target("192.168.43.1", "192.168.43.1"))
    }

    @Test fun aHomeRouterIsNotCalledAPhoneHotspot() {
        assertFalse(PhoneServerProbe.onPhoneHotspot("192.168.1.1", metered = false))
        assertTrue(PhoneServerProbe.onPhoneHotspot("192.168.187.15", metered = true))
        assertTrue(PhoneServerProbe.onPhoneHotspot("192.168.43.1", metered = false))
        assertFalse(PhoneServerProbe.onPhoneHotspot(null, metered = true))
    }

    @Test fun aSilentServerIsLeftAloneLonger() {
        assertEquals(PhoneServerProbe.AFTER_SESSION_MS, PhoneServerProbe.delayAfterSessionMs(0))
        assertEquals(PhoneServerProbe.AFTER_SESSION_MS, PhoneServerProbe.delayAfterSessionMs(2))
        assertEquals(UnresponsivePeerPolicy.BACKOFF_RESCAN_MS, PhoneServerProbe.delayAfterSessionMs(3))
        assertEquals(UnresponsivePeerPolicy.LAST_TIER_RESCAN_MS, PhoneServerProbe.delayAfterSessionMs(10))
    }
}
