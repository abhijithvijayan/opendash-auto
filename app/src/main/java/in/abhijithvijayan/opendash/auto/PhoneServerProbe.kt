package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.UnresponsivePeerPolicy
import com.andrerinas.openheadunit.connection.wifi.WifiLauncherMode

/**
 * Lets the default Bluetooth route (Native AA) also use Android Auto's head unit server when the
 * rider has started it, so a phone's hotspot needs no choice. A phone on the same router is only
 * looked for when the rider chose the head unit server in Settings (upstream's Auto mode).
 *
 * The server serves one connection and can stay deaf after one that is dropped, so this only ever
 * dials the gateway of the WiFi the scooter has joined (on a phone's hotspot, the phone itself), one
 * dial at a time, and only when nothing else is bringing a session up. Pure, so it is unit tested.
 */
object PhoneServerProbe {

    /** Time for the ended session's socket to go away before the server is dialled again. */
    const val AFTER_SESSION_MS = 2_000L

    /** Native looks at the gateway alone; the other modes keep their own sweep. */
    fun gatewayOnly(mode: WifiLauncherMode): Boolean = mode == WifiLauncherMode.NATIVE

    /**
     * The rider's own choice of the head unit server has nothing but Wi-Fi to go by: off every
     * Wi-Fi a sweep would only knock on the mobile network's addresses.
     */
    fun waitsForWifi(mode: WifiLauncherMode, wifiJoined: Boolean): Boolean =
        mode == WifiLauncherMode.AUTO && !wifiJoined

    /** The rider's own choice looks on the joined Wi-Fi and nowhere else. */
    fun wifiOnly(mode: WifiLauncherMode): Boolean = mode == WifiLauncherMode.AUTO

    /**
     * Why not to look now, or null to go ahead. [listeningBehind] is a stack put back to listen
     * (after Settings or an unlock) with OpenAuto not on screen: what is found would open over the
     * dashboard. On screen, the rider is waiting for it.
     */
    fun refusal(
        sessionBusy: Boolean,
        userExited: Boolean,
        handshakeInFlight: Boolean = false,
        phoneJoining: Boolean = false,
        listeningBehind: Boolean = false,
    ): String? = when {
        sessionBusy -> "a connection is live or being set up"
        userExited -> "the rider ended Android Auto"
        listeningBehind -> "only listening, and OpenAuto is not on screen"
        handshakeInFlight -> "a Bluetooth handshake is under way"
        phoneJoining -> "the phone is joining WiFi Direct"
        else -> null
    }

    /** The one address to dial, or null when the scooter is on no WiFi or the gateway is not a phone's. */
    fun target(stationIp: String?, gateway: String?): String? =
        gateway?.takeIf { stationIp != null && it != stationIp && it != "0.0.0.0" }

    /**
     * Whether the network joined is a phone's hotspot rather than any router. [target] is what may be
     * dialled there; Android marks its own hotspot as metered to whoever joins it, and older ones
     * always use one address.
     */
    fun onPhoneHotspot(target: String?, metered: Boolean): Boolean =
        target != null && (metered || target == ANDROID_HOTSPOT_GATEWAY)

    private const val ANDROID_HOTSPOT_GATEWAY = "192.168.43.1"

    /** When to look again after a session or attempt ended: a server that stays silent is left alone longer. */
    fun delayAfterSessionMs(silentFailures: Int): Long =
        if (silentFailures >= UnresponsivePeerPolicy.SILENT_FAILURES_BEFORE_BACKOFF) {
            UnresponsivePeerPolicy.rescanDelayMs(silentFailures)
        } else {
            AFTER_SESSION_MS
        }
}
