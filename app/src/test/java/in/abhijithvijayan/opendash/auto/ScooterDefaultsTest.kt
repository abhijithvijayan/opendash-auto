package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.utils.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

class ScooterDefaultsTest {
    @Test fun the5by3TierAtTheFullLayoutDensity() {
        assertEquals(Settings.Resolution._800x480, ScooterDefaults.RESOLUTION)
        assertEquals(170, ScooterDefaults.DPI)
    }

    @Test fun framesFollowThePanel() {
        assertEquals(60, ScooterDefaults.fpsFor(60f))
        assertEquals(60, ScooterDefaults.fpsFor(59.94f))
        assertEquals(30, ScooterDefaults.fpsFor(50f))
        assertEquals(30, ScooterDefaults.fpsFor(30f))
    }
}
