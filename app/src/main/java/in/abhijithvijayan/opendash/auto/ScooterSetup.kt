package `in`.abhijithvijayan.opendash.auto

import android.content.SharedPreferences

/**
 * Brings a stored setup back to what a scooter can use, once per install (and again after a
 * reset). A rider who chose USB, Self Mode or car launcher mode on an older build, or imported a
 * backup from a car head unit, keeps none of it: the home card then always means Wi-Fi.
 */
object ScooterSetup {

    const val KEY_APPLIED = "opendash-scooter-setup"
    const val VERSION = 1

    private const val KEY_CONNECTION_MODES = "connection-modes"
    private const val KEY_LAST_CONNECTION_TYPE = "last-connection-type"

    /** Keys of features the scooter cannot use; their getters are held off by [ScooterScope] too. */
    private val DROPPED_KEYS = listOf(
        "enable-car-launcher",
        "auto-start-self-mode",
        "auto-start-on-usb",
        "auto-connect-single-usb",
        "listen-for-usb-devices",
        "auto-request-usb-permission",
        "usb-wireless-dongle",
        "usb-connect-on-plug-in",
        "use-libusb",
    )

    /** True when it changed something. */
    fun apply(prefs: SharedPreferences): Boolean {
        if (prefs.getInt(KEY_APPLIED, 0) >= VERSION) return false
        val edit = prefs.edit()
        edit.putStringSet(KEY_CONNECTION_MODES, ScooterScope.CONNECTION_MODES.map { it.key }.toSet())
        val last = prefs.getString(KEY_LAST_CONNECTION_TYPE, "") ?: ""
        if (last != "" && last != "wifi") {
            edit.putString(KEY_LAST_CONNECTION_TYPE, "")
                .putString("last-connection-ip", "")
                .putString("last-connection-usb-device", "")
        }
        DROPPED_KEYS.forEach { edit.remove(it) }
        edit.putInt(KEY_APPLIED, VERSION).apply()
        return true
    }
}
