package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.utils.Settings

/**
 * What a scooter's head unit can never use. Each upstream setting that reads one of these is held
 * to it whatever is stored, so no import, broadcast or old value can bring the feature back.
 */
object ScooterScope {

    /** The head unit's USB port is inside the scooter: no rider can plug a phone into it. */
    const val USB = false

    /** Android Auto on the head unit itself needs the Android Auto app and Google Play Services. */
    const val SELF_MODE = false

    /** OpenDash is the home app: OpenAuto must never take that role. */
    const val CAR_LAUNCHER = false

    /**
     * Opening by itself at boot, screen-on, a Wi-Fi network or a phone's Bluetooth would put
     * OpenAuto over OpenDash's home screen. The rider opens it from OpenDash.
     */
    const val AUTO_START = false

    /** The connection types the scooter offers: Wi-Fi alone (an empty set would mean all of them). */
    val CONNECTION_MODES: Set<Settings.ConnectionMode> = setOf(Settings.ConnectionMode.WIFI)
}
