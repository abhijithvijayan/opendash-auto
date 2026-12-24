package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.aap.protocol.proto.Control
import com.andrerinas.openheadunit.aap.protocol.proto.Sensors
import com.google.protobuf.ByteString
import com.google.protobuf.CodedInputStream
import com.google.protobuf.CodedOutputStream
import com.google.protobuf.UnknownFieldSet
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * What the phone is told about the scooter, made from OpenDash's [VehicleState] only. Pure: no
 * Android, no state. A sensor whose input OpenDash did not send is not sent.
 */
object OpenDashSensors {

    /** Android Auto's sensor numbers; the ones past [Sensors.SensorType] are not in our proto. */
    const val FUEL = Sensors.SensorType.FUEL_LEVEL_VALUE
    const val SPEED = Sensors.SensorType.CAR_SPEED_VALUE
    const val DRIVING_STATUS = Sensors.SensorType.DRIVING_STATUS_VALUE
    const val NIGHT = Sensors.SensorType.NIGHT_VALUE
    const val ENERGY_MODEL = 23

    /** SensorSourceService fields our proto does not name: supported_fuel_types, supported_ev_connector_types. */
    private const val FIELD_FUEL_TYPES = 3
    private const val FIELD_CONNECTOR_TYPES = 4
    const val FUEL_TYPE_ELECTRIC = 10
    /** The scooter charges from its own charger and plug, which is none of Android Auto's named connectors. */
    const val EV_CONNECTOR_OTHER = 101

    /**
     * While riding the phone may not take typed input, change its settings, play video or show long
     * messages. Voice stays allowed (NO_VOICE_INPUT is left out of FULLY_RESTRICTED's bits): it is
     * the one way a rider should talk to the phone on the move.
     */
    val RIDING_RESTRICTIONS: Int =
        Sensors.SensorBatch.DrivingStatusData.Status.NO_VIDEO_VALUE or
            Sensors.SensorBatch.DrivingStatusData.Status.NO_KEYBOARD_INPUT_VALUE or
            Sensors.SensorBatch.DrivingStatusData.Status.NO_CONFIG_VALUE or
            Sensors.SensorBatch.DrivingStatusData.Status.LIMIT_MESSAGE_LEN_VALUE
    val UNRESTRICTED: Int = Sensors.SensorBatch.DrivingStatusData.Status.UNRESTRICTED_VALUE

    /** The sensors announced at service discovery while OpenDash is there. */
    fun announced(energyModel: Boolean): List<Int> =
        if (energyModel) listOf(FUEL, SPEED, ENERGY_MODEL) else listOf(FUEL, SPEED)

    /**
     * Adds what [announced] lists to the sensor source, plus the scooter's fuel and connector
     * types. Sensor 23 and both type lists are not in our proto, so they go as raw fields.
     */
    fun announce(sources: Control.Service.SensorSourceService.Builder, energyModel: Boolean) {
        val raw = UnknownFieldSet.newBuilder(sources.unknownFields)
        for (type in announced(energyModel)) {
            val known = Sensors.SensorType.forNumber(type)
            if (known != null) {
                sources.addSensors(Control.Service.SensorSourceService.Sensor.newBuilder().setType(known))
            } else {
                raw.mergeField(1, UnknownFieldSet.Field.newBuilder().addLengthDelimited(sensorBytes(type)).build())
            }
        }
        raw.mergeField(FIELD_FUEL_TYPES, UnknownFieldSet.Field.newBuilder().addVarint(FUEL_TYPE_ELECTRIC.toLong()).build())
        raw.mergeField(FIELD_CONNECTOR_TYPES, UnknownFieldSet.Field.newBuilder().addVarint(EV_CONNECTOR_OTHER.toLong()).build())
        sources.setUnknownFields(raw.build())
    }

    /** Every sensor type a sensor source announces, the ones our proto names and the raw ones. */
    fun announcedTypes(sources: Control.Service.SensorSourceService): Set<Int> {
        // A sensor our enum does not name comes back from a parse as a Sensor without a type,
        // its number kept in that Sensor's unknown field 1.
        val known = sources.sensorsList.mapNotNull {
            if (it.hasType()) it.type.number else it.unknownFields.getField(1)?.varintList?.firstOrNull()?.toInt()
        }
        val raw = sources.unknownFields.getField(1)?.lengthDelimitedList.orEmpty().mapNotNull { sensorType(it) }
        return (known + raw).toSet()
    }

    /** The type a SensorRequest asks for, including one our proto's enum does not name. */
    fun requestedType(request: Sensors.SensorRequest): Int? =
        if (request.hasType()) request.type.number
        else request.unknownFields.getField(1)?.varintList?.firstOrNull()?.toInt()

    private fun sensorBytes(type: Int): ByteString {
        val out = ByteString.newOutput()
        CodedOutputStream.newInstance(out).apply { writeInt32(1, type); flush() }
        return out.toByteString()
    }

    private fun sensorType(bytes: ByteString): Int? {
        val input = CodedInputStream.newInstance(bytes.toByteArray())
        while (true) {
            val tag = input.readTag()
            if (tag == 0) return null
            if (tag == (1 shl 3)) return input.readInt32()
            if (!input.skipField(tag)) return null
        }
    }

    /** FuelData: battery as the fuel level, the range in km, the low-battery warning. Needs the battery. */
    fun fuel(v: VehicleState): Sensors.SensorBatch? {
        val pct = v.batteryPct ?: return null
        val data = Sensors.SensorBatch.FuelData.newBuilder().setFuellevel(pct.coerceIn(0, 100))
        v.rangeKm?.takeIf { it >= 0 }?.let { data.range = it.roundToInt() }
        v.lowBattery?.let { data.lowfuel = it }
        return Sensors.SensorBatch.newBuilder().addFuelData(data).build()
    }

    /** SpeedData: speed_e3 is metres per second times 1000, as LocationData's speed. */
    fun speed(v: VehicleState): Sensors.SensorBatch? {
        val kmh = v.speedKmh?.takeIf { it >= 0 } ?: return null
        return Sensors.SensorBatch.newBuilder()
            .addSpeedData(Sensors.SensorBatch.SpeedData.newBuilder().setSpeedE3((kmh / 3.6 * 1000).roundToInt()))
            .build()
    }

    /** The driving status bits, or null when OpenDash did not say whether the rider is riding. */
    fun drivingStatus(v: VehicleState): Int? = v.riding?.let { if (it) RIDING_RESTRICTIONS else UNRESTRICTED }

    fun drivingStatusBatch(status: Int): Sensors.SensorBatch = Sensors.SensorBatch.newBuilder()
        .addDrivingStatus(Sensors.SensorBatch.DrivingStatusData.newBuilder().setStatus(status))
        .build()

    /**
     * The vehicle energy model (SensorBatch field 23), only once OpenDash has learned the pack's
     * capacity. Layout as recovered from Google Maps by github.com/willemcvu/egmp-aa-ev-feat
     * (reference/vehicle_energy_model.proto): battery (1) { current energy Wh (3), capacity Wh (4) },
     * each a Quantity { int32 value = 1 }. Maps drops a model whose current energy is 0, so an empty
     * battery sends none.
     *
     * Consumption, when OpenDash has measured it, goes as the road-load constant A (2.1.1, newtons):
     * a steady draw of W Wh per km is a force of W x 3600 J / 1000 m = 3.6 W N. No speed terms, no
     * loss tables and no charging curves: OpenDash does not know them, so none are sent.
     */
    fun energyModel(v: VehicleState): Sensors.SensorBatch? {
        val capacity = v.capacityWh?.takeIf { it > 0 } ?: return null
        val pct = v.batteryPct?.coerceIn(0, 100) ?: return null
        val current = (capacity.toLong() * pct / 100.0).roundToLong().toInt().coerceAtMost(capacity)
        if (current <= 0) return null

        val battery = message {
            writeBytes(3, quantity(current))
            writeBytes(4, quantity(capacity))
        }
        val model = message {
            writeBytes(1, battery)
            v.whPerKm?.takeIf { it > 0 }?.let { whPerKm ->
                val roadLoadA = message { writeFloat(1, (whPerKm * WH_PER_KM_TO_NEWTONS).toFloat()) }
                writeBytes(2, message { writeBytes(1, roadLoadA) })
            }
        }
        return Sensors.SensorBatch.newBuilder()
            .setUnknownFields(
                UnknownFieldSet.newBuilder()
                    .addField(ENERGY_MODEL, UnknownFieldSet.Field.newBuilder().addLengthDelimited(model).build())
                    .build()
            )
            .build()
    }

    const val WH_PER_KM_TO_NEWTONS = 3.6

    /** The sensors OpenDash Auto sends again whenever OpenDash's snapshot changes them. */
    val SENT_ON_CHANGE = listOf(FUEL, SPEED, ENERGY_MODEL, DRIVING_STATUS)

    /** The batch for one sensor type from this snapshot, or null when there is nothing to send. */
    fun batchFor(type: Int, v: VehicleState): Sensors.SensorBatch? = when (type) {
        FUEL -> fuel(v)
        SPEED -> speed(v)
        ENERGY_MODEL -> energyModel(v)
        DRIVING_STATUS -> drivingStatus(v)?.let { drivingStatusBatch(it) }
        else -> null
    }

    private fun quantity(value: Int): ByteString = message { writeInt32(1, value) }

    private inline fun message(write: CodedOutputStream.() -> Unit): ByteString {
        val bytes = ByteArrayOutputStream()
        CodedOutputStream.newInstance(bytes).apply { write(); flush() }
        return ByteString.copyFrom(bytes.toByteArray())
    }
}
