package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.aap.AapNavigationHelper
import com.andrerinas.openheadunit.aap.NavigationRoadPolicy
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NavigationManeuver.NavigationType
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NextTurnDetail.NextEvent
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NextTurnDetail.Side
import `in`.abhijithvijayan.opendash.projection.ProjectionContract as C

/** One [C.MSG_NAV]: the phone's next maneuver and what is left of the route. Pure. */
data class NavUpdate(
    val maneuver: String,
    val instruction: String? = null,
    val turnDistanceM: Int? = null,
    val road: String? = null,
    val remainingM: Int? = null,
    val remainingS: Int? = null,
    val etaEpochS: Long? = null,
)

object OpenDashNav {

    /** Android Auto's instrument-cluster maneuver as one of the contract's `MANEUVER_` names. */
    fun maneuver(type: NavigationType?): String = when (type) {
        NavigationType.DEPART -> C.MANEUVER_DEPART
        NavigationType.NAME_CHANGE, NavigationType.STRAIGHT -> C.MANEUVER_STRAIGHT
        NavigationType.KEEP_LEFT, NavigationType.TURN_SLIGHT_LEFT,
        NavigationType.ON_RAMP_SLIGHT_LEFT, NavigationType.OFF_RAMP_SLIGHT_LEFT -> C.MANEUVER_SLIGHT_LEFT
        NavigationType.KEEP_RIGHT, NavigationType.TURN_SLIGHT_RIGHT,
        NavigationType.ON_RAMP_SLIGHT_RIGHT, NavigationType.OFF_RAMP_SLIGHT_RIGHT -> C.MANEUVER_SLIGHT_RIGHT
        NavigationType.TURN_NORMAL_LEFT, NavigationType.ON_RAMP_NORMAL_LEFT,
        NavigationType.OFF_RAMP_NORMAL_LEFT -> C.MANEUVER_LEFT
        NavigationType.TURN_NORMAL_RIGHT, NavigationType.ON_RAMP_NORMAL_RIGHT,
        NavigationType.OFF_RAMP_NORMAL_RIGHT -> C.MANEUVER_RIGHT
        NavigationType.TURN_SHARP_LEFT, NavigationType.ON_RAMP_SHARP_LEFT -> C.MANEUVER_SHARP_LEFT
        NavigationType.TURN_SHARP_RIGHT, NavigationType.ON_RAMP_SHARP_RIGHT -> C.MANEUVER_SHARP_RIGHT
        NavigationType.U_TURN_LEFT, NavigationType.U_TURN_RIGHT,
        NavigationType.ON_RAMP_U_TURN_LEFT, NavigationType.ON_RAMP_U_TURN_RIGHT -> C.MANEUVER_U_TURN
        NavigationType.FORK_LEFT -> C.MANEUVER_FORK_LEFT
        NavigationType.FORK_RIGHT -> C.MANEUVER_FORK_RIGHT
        NavigationType.MERGE_LEFT, NavigationType.MERGE_RIGHT, NavigationType.MERGE_SIDE_UNSPECIFIED -> C.MANEUVER_MERGE
        NavigationType.ROUNDABOUT_ENTER, NavigationType.ROUNDABOUT_EXIT,
        NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW, NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE,
        NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW, NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE -> C.MANEUVER_ROUNDABOUT
        NavigationType.DESTINATION, NavigationType.DESTINATION_STRAIGHT,
        NavigationType.DESTINATION_LEFT, NavigationType.DESTINATION_RIGHT -> C.MANEUVER_ARRIVE
        // Ferries and anything newer than this list have no contract name.
        else -> C.MANEUVER_UNKNOWN
    }

    /** The older NextTurnDetail event; its side picks left or right, and a turn without one is unknown. */
    fun maneuver(event: NextEvent?, side: Side?): String {
        fun sided(left: String, right: String) = when (side) {
            Side.LEFT -> left
            Side.RIGHT -> right
            else -> C.MANEUVER_UNKNOWN
        }
        return when (event) {
            NextEvent.DEPART -> C.MANEUVER_DEPART
            NextEvent.NAME_CHANGE, NextEvent.STRAIGHT -> C.MANEUVER_STRAIGHT
            NextEvent.SLIGHT_TURN, NextEvent.ON_RAMP, NextEvent.OFFRAMP -> sided(C.MANEUVER_SLIGHT_LEFT, C.MANEUVER_SLIGHT_RIGHT)
            NextEvent.TURN -> sided(C.MANEUVER_LEFT, C.MANEUVER_RIGHT)
            NextEvent.SHARP_TURN -> sided(C.MANEUVER_SHARP_LEFT, C.MANEUVER_SHARP_RIGHT)
            NextEvent.U_TURN -> C.MANEUVER_U_TURN
            NextEvent.FORK -> sided(C.MANEUVER_FORK_LEFT, C.MANEUVER_FORK_RIGHT)
            NextEvent.MERGE -> C.MANEUVER_MERGE
            NextEvent.ROUNDABOUT_ENTER, NextEvent.ROUNDABOUT_EXIT, NextEvent.ROUNDABOUT_ENTER_AND_EXIT -> C.MANEUVER_ROUNDABOUT
            NextEvent.DESTINATION -> C.MANEUVER_ARRIVE
            else -> C.MANEUVER_UNKNOWN
        }
    }

    /** False once the phone says guidance is not running. */
    fun guiding(status: NavigationStatus.NavigationClusterStatus.NavigationStatusEnum?): Boolean =
        status != NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.INACTIVE &&
            status != NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.UNAVAILABLE

    /**
     * The update for this snapshot, or null when the phone has not said what the next maneuver is.
     * Same sources, in the same order, as the NAVIGATION_UPDATE broadcast: the instrument-cluster
     * state first, the older NextTurnDetail / NextTurnDistanceEvent after it.
     */
    @Suppress("DEPRECATION")
    fun update(snapshot: AapNavigationHelper.NavigationSnapshot, nowEpochS: Long): NavUpdate? {
        if (!guiding(snapshot.clusterStatus?.payload?.status)) return null
        val state = snapshot.navigationState?.payload
        val detail = snapshot.nextTurnDetail?.payload
        val turnDistance = snapshot.nextTurnDistance?.payload
        val position = snapshot.currentPosition?.payload

        val step = state?.stepsList?.firstOrNull()
        val stateManeuver = step?.takeIf { it.hasManeuver() }?.maneuver?.takeIf { it.hasType() }?.type
        val maneuver = when {
            stateManeuver != null -> maneuver(stateManeuver)
            detail != null && detail.hasNextTurn() -> maneuver(detail.nextTurn, detail.takeIf { it.hasSide() }?.side)
            else -> return null
        }

        val stepDistance = position?.takeIf { it.hasStepDistance() }?.stepDistance
        val turnDistanceM = stepDistance?.takeIf { it.hasDistance() && it.distance.hasMeters() }?.distance?.meters
            ?: turnDistance?.takeIf { it.hasDistanceMeters() }?.distanceMeters
        val destination = position?.destinationDistancesList?.firstOrNull()
        val remainingM = destination?.takeIf { it.hasDistance() && it.distance.hasMeters() }?.distance?.meters
        val remainingS = destination?.takeIf { it.hasTimeToArrivalSeconds() }?.timeToArrivalSeconds
            ?.takeIf { it >= 0 }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()

        return NavUpdate(
            maneuver = maneuver,
            instruction = step?.takeIf { it.hasCue() }?.cue?.alternateTextList?.firstOrNull { it.isNotBlank() },
            turnDistanceM = turnDistanceM?.takeIf { it >= 0 },
            road = NavigationRoadPolicy.maneuverRoad(state, detail),
            remainingM = remainingM?.takeIf { it >= 0 },
            remainingS = remainingS,
            etaEpochS = remainingS?.let { nowEpochS + it },
        )
    }
}
