package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.connection.wifi.direct.StationStandDownMode
import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import com.andrerinas.openheadunit.aap.VehicleTypePolicy
import com.andrerinas.openheadunit.utils.AnnouncedDensityPolicy
import com.andrerinas.openheadunit.utils.Settings

/**
 * What OpenDash Auto starts with on a scooter's head unit: a 7 inch 5:3 landscape panel,
 * 1280x768 or 800x480. Every one is only a default; the rider can change it in Settings.
 */
object ScooterDefaults {

    /**
     * 800x480 is the only Android Auto video tier with the panels' own 5:3 shape, so it fills
     * either panel with square pixels and no margins, and it is the lightest stream to decode
     * on the SDM450 and to carry over Wi-Fi.
     */
    val RESOLUTION = Settings.Resolution._800x480

    /**
     * The highest density that keeps Android Auto's full layout (748x450 dp) on an 800x480 canvas:
     * min(800*160/748, 480*160/450) = 170. On a 7 inch panel that canvas is ~133 px per inch, so
     * 170 draws everything ~1.3x its nominal size, which reads at arm's length on a scooter; above
     * 170 the phone switches to its reduced layout.
     */
    val DPI: Int = AnnouncedDensityPolicy.huigMaxDpi(RESOLUTION.width, RESOLUTION.height)

    const val CODEC = "H.264"
    val ORIENTATION = Settings.ScreenOrientation.LANDSCAPE
    const val VEHICLE_TYPE = VehicleTypePolicy.MOTORCYCLE
    /** The name the phone shows for the scooter in its Android Auto history. */
    const val DISPLAY_NAME = "OpenDash"
    const val HEAD_UNIT_MAKE = "OpenDash"
    const val HEAD_UNIT_MODEL = "OpenAuto"

    /**
     * Volume stays on the scooter, which plays Android Auto's sound. Sent to the phone, a press came
     * back over Bluetooth as a new level, was taken for another press, and ran the volume down to 0.
     */
    const val VOLUME_KEYS_TO_PHONE = false

    /** Leaving the phone's hotspot for a better Wi-Fi Direct band would cut the head unit server and the internet. */
    val STATION_STAND_DOWN = StationStandDownMode.NEVER

    /** Android Auto offers 30 or 60 frames a second: 60 only where the panel refreshes that fast. */
    fun fpsFor(refreshHz: Float): Int = if (refreshHz >= 59f) 60 else 30

    fun fps(context: Context): Int {
        val refresh = if (android.os.Build.VERSION.SDK_INT < 17) null else try {
            (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                ?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
        } catch (e: Exception) {
            null
        }
        return fpsFor(refresh ?: 60f)
    }
}
