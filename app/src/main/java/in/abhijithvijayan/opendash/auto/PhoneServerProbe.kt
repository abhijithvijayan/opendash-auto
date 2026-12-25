package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.UnresponsivePeerPolicy
import com.andrerinas.openheadunit.connection.wifi.WifiLauncherMode

/**
 * Lets the default Bluetooth route (Native AA) also use Android Auto's head unit server when the
 * rider has started it, so there is no connection mode to choose.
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

    /** Why not to dial now, or null to go ahead. */
    fun refusal(
        sessionBusy: Boolean,
        userExited: Boolean,
        handshakeInFlight: Boolean,
        phoneJoining: Boolean,
    ): String? = when {
        sessionBusy -> "a connection is live or being set up"
        userExited -> "the rider ended Android Auto"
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
