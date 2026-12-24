package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.aap.protocol.proto.Control
import com.andrerinas.openheadunit.aap.protocol.proto.Sensors
import com.google.protobuf.CodedInputStream
import `in`.abhijithvijayan.opendash.projection.ProjectionContract as C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenDashSensorsTest {

    private val full = VehicleState(
        batteryPct = 64, rangeKm = 81.6, lowBattery = false, capacityWh = 2900, whPerKm = 31.5,
        speedKmh = 36.0, riding = true, night = true, make = "Ola", model = "S1 Pro", year = "2022",
    )

    @Test fun vehicleStateReadsTheContractKeysAndDropsWrongTypes() {
        val bundle = mapOf<String, Any?>(
            C.K_BATTERY_PCT to 64, C.K_RANGE_KM to 81.6, C.K_LOW_BATTERY to false, C.K_CAPACITY_WH to 2900,
            C.K_WH_PER_KM to 31.5, C.K_SPEED_KMH to 36.0, C.K_RIDING to true, C.K_NIGHT to true,
            C.K_MAKE to "Ola", C.K_MODEL to "S1 Pro", C.K_YEAR to "2022", C.K_CHARGING to "yes",
        )
        val v = VehicleState.from { bundle[it] }
        assertEquals(full, v)
        assertNull(v.charging)
        assertEquals(VehicleState(), VehicleState.from { null })
    }

    @Test fun fuelCarriesBatteryRangeAndLowWarning() {
        val fuel = OpenDashSensors.fuel(full.copy(lowBattery = true))!!.getFuelData(0)
        assertEquals(64, fuel.fuellevel)
        assertEquals(82, fuel.range)
        assertTrue(fuel.lowfuel)
    }

    @Test fun fuelLeavesOutWhatOpenDashDidNotSend() {
        val fuel = OpenDashSensors.fuel(VehicleState(batteryPct = 120))!!.getFuelData(0)
        assertEquals(100, fuel.fuellevel)
        assertFalse(fuel.hasRange())
        assertFalse(fuel.hasLowfuel())
        assertNull(OpenDashSensors.fuel(VehicleState(rangeKm = 40.0, lowBattery = true)))
    }

    @Test fun speedIsMetresPerSecondTimesAThousand() {
        assertEquals(10_000, OpenDashSensors.speed(full)!!.getSpeedData(0).speedE3)
        assertEquals(0, OpenDashSensors.speed(VehicleState(speedKmh = 0.0))!!.getSpeedData(0).speedE3)
        assertNull(OpenDashSensors.speed(VehicleState()))
        assertNull(OpenDashSensors.speed(VehicleState(speedKmh = -1.0)))
    }

    @Test fun ridingRestrictsEverythingButVoice() {
        val status = OpenDashSensors.drivingStatus(full)!!
        assertEquals(27, status)
        assertEquals(0, status and Sensors.SensorBatch.DrivingStatusData.Status.NO_VOICE_INPUT_VALUE)
        assertEquals(OpenDashSensors.UNRESTRICTED, OpenDashSensors.drivingStatus(full.copy(riding = false)))
        assertNull(OpenDashSensors.drivingStatus(VehicleState()))
        assertEquals(27, OpenDashSensors.batchFor(OpenDashSensors.DRIVING_STATUS, full)!!.getDrivingStatus(0).status)
    }

    @Test fun energyModelNeedsTheCapacity() {
        assertNull(OpenDashSensors.energyModel(full.copy(capacityWh = null)))
        assertNull(OpenDashSensors.energyModel(full.copy(batteryPct = null)))
        assertNull(OpenDashSensors.energyModel(full.copy(capacityWh = 0)))
        // Maps drops a model whose current energy is 0.
        assertNull(OpenDashSensors.energyModel(full.copy(batteryPct = 0)))
    }

    @Test fun energyModelSendsCurrentEnergyCapacityAndConsumption() {
        val model = energyModelFields(OpenDashSensors.energyModel(full)!!)
        val battery = fields(model.getValue(1).single() as ByteArray)
        assertEquals(1856, quantity(battery.getValue(3).single() as ByteArray))
        assertEquals(2900, quantity(battery.getValue(4).single() as ByteArray))
        val roadLoad = fields(model.getValue(2).single() as ByteArray)
        val a = fields(roadLoad.getValue(1).single() as ByteArray)
        assertEquals(31.5f * 3.6f, java.lang.Float.intBitsToFloat((a.getValue(1).single() as Int)), 0.001f)
        assertEquals(setOf(1, 2), model.keys)
    }

    @Test fun energyModelWithoutConsumptionHasOnlyTheBattery() {
        val model = energyModelFields(OpenDashSensors.energyModel(full.copy(whPerKm = null))!!)
        assertEquals(setOf(1), model.keys)
    }

    @Test fun announcementAddsFuelSpeedAndTheRawEnergyModel() {
        val sources = Control.Service.SensorSourceService.newBuilder()
            .addSensors(Control.Service.SensorSourceService.Sensor.newBuilder().setType(Sensors.SensorType.DRIVING_STATUS))
        OpenDashSensors.announce(sources, energyModel = true)
        val built = sources.build()
        assertEquals(
            setOf(Sensors.SensorType.DRIVING_STATUS_VALUE, OpenDashSensors.FUEL, OpenDashSensors.SPEED, 23),
            OpenDashSensors.announcedTypes(built),
        )
        // Round trip: the phone reads sensor 23, electric fuel and the "other" connector. Our proto2
        // enum lacks 23, so its Sensor parses without the required type: a partial parse keeps it.
        val reparsed = Control.Service.SensorSourceService.parser().parsePartialFrom(built.toByteArray())
        assertEquals(listOf(10L), reparsed.unknownFields.getField(3).varintList)
        assertEquals(listOf(101L), reparsed.unknownFields.getField(4).varintList)
        assertTrue(23 in OpenDashSensors.announcedTypes(reparsed))
    }

    @Test fun announcementWithoutCapacityLeavesTheEnergyModelOut() {
        val sources = Control.Service.SensorSourceService.newBuilder()
        OpenDashSensors.announce(sources, energyModel = false)
        assertEquals(setOf(OpenDashSensors.FUEL, OpenDashSensors.SPEED), OpenDashSensors.announcedTypes(sources.build()))
    }

    @Test fun aStartRequestForTheEnergyModelIsRead() {
        val raw = byteArrayOf(0x08, 23, 0x10, 0x01)
        val request = Sensors.SensorRequest.newBuilder().mergeFrom(raw).buildPartial()
        assertEquals(23, OpenDashSensors.requestedType(request))
        val fuel = Sensors.SensorRequest.newBuilder().setType(Sensors.SensorType.FUEL_LEVEL).setMinUpdatePeriod(1).build()
        assertEquals(OpenDashSensors.FUEL, OpenDashSensors.requestedType(fuel))
    }

    private fun energyModelFields(batch: Sensors.SensorBatch): Map<Int, List<Any>> =
        fields(batch.unknownFields.getField(23).lengthDelimitedList.single().toByteArray())

    private fun quantity(bytes: ByteArray): Int = fields(bytes).getValue(1).single() as Int

    /** Field number to values: Int for varints and fixed32, ByteArray for length-delimited. */
    private fun fields(bytes: ByteArray): Map<Int, List<Any>> {
        val input = CodedInputStream.newInstance(bytes)
        val out = LinkedHashMap<Int, MutableList<Any>>()
        while (true) {
            val tag = input.readTag()
            if (tag == 0) return out
            val value: Any = when (tag and 7) {
                0 -> input.readInt32()
                2 -> input.readByteArray()
                5 -> input.readFixed32()
                else -> error("wire type ${tag and 7}")
            }
            out.getOrPut(tag ushr 3) { mutableListOf() }.add(value)
        }
    }
}
