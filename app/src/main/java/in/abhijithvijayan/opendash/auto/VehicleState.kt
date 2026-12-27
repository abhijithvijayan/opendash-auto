package `in`.abhijithvijayan.opendash.auto

import `in`.abhijithvijayan.opendash.projection.ProjectionContract as C

/**
 * One [C.MSG_VEHICLE] snapshot. Every field is optional: null is "OpenDash does not know", and
 * nothing is sent to the phone for it.
 */
data class VehicleState(
    val batteryPct: Int? = null,
    val rangeKm: Double? = null,
    val lowBattery: Boolean? = null,
    val capacityWh: Int? = null,
    val whPerKm: Double? = null,
    val charging: Boolean? = null,
    val speedKmh: Double? = null,
    val riding: Boolean? = null,
    val gear: String? = null,
    val night: Boolean? = null,
    val locked: Boolean? = null,
    val phoneHeld: Boolean? = null,
    val make: String? = null,
    val model: String? = null,
    val year: String? = null,
) {
    companion object {
        /** Reads a snapshot through [get] (a Bundle's `get`), dropping any value of the wrong type. */
        fun from(get: (String) -> Any?): VehicleState = VehicleState(
            batteryPct = (get(C.K_BATTERY_PCT) as? Number)?.toInt(),
            rangeKm = (get(C.K_RANGE_KM) as? Number)?.toDouble()?.takeIf { it.isFinite() },
            lowBattery = get(C.K_LOW_BATTERY) as? Boolean,
            capacityWh = (get(C.K_CAPACITY_WH) as? Number)?.toInt(),
            whPerKm = (get(C.K_WH_PER_KM) as? Number)?.toDouble()?.takeIf { it.isFinite() },
            charging = get(C.K_CHARGING) as? Boolean,
            speedKmh = (get(C.K_SPEED_KMH) as? Number)?.toDouble()?.takeIf { it.isFinite() },
            riding = get(C.K_RIDING) as? Boolean,
            gear = get(C.K_GEAR) as? String,
            night = get(C.K_NIGHT) as? Boolean,
            locked = get(C.K_LOCKED) as? Boolean,
            phoneHeld = get(C.K_PHONE_HELD) as? Boolean,
            make = (get(C.K_MAKE) as? String)?.takeIf { it.isNotBlank() },
            model = (get(C.K_MODEL) as? String)?.takeIf { it.isNotBlank() },
            year = (get(C.K_YEAR) as? String ?: (get(C.K_YEAR) as? Number)?.toInt()?.toString())
                ?.takeIf { it.isNotBlank() },
        )
    }
}
