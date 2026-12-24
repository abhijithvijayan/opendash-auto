package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.aap.AapNavigationHelper
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NavigationManeuver.NavigationType
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NextTurnDetail.NextEvent
import com.andrerinas.openheadunit.aap.protocol.proto.NavigationStatus.NextTurnDetail.Side
import `in`.abhijithvijayan.opendash.projection.ProjectionContract as C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenDashNavTest {

    private val contractNames = setOf(
        C.MANEUVER_STRAIGHT, C.MANEUVER_LEFT, C.MANEUVER_RIGHT, C.MANEUVER_SLIGHT_LEFT, C.MANEUVER_SLIGHT_RIGHT,
        C.MANEUVER_SHARP_LEFT, C.MANEUVER_SHARP_RIGHT, C.MANEUVER_U_TURN, C.MANEUVER_ROUNDABOUT, C.MANEUVER_MERGE,
        C.MANEUVER_FORK_LEFT, C.MANEUVER_FORK_RIGHT, C.MANEUVER_ARRIVE, C.MANEUVER_DEPART, C.MANEUVER_UNKNOWN,
    )

    @Test fun everyClusterManeuverHasAContractName() {
        for (type in NavigationType.values()) {
            assertTrue("$type", OpenDashNav.maneuver(type) in contractNames)
        }
        assertEquals(C.MANEUVER_UNKNOWN, OpenDashNav.maneuver(null as NavigationType?))
    }

    @Test fun clusterManeuvers() {
        val expected = mapOf(
            NavigationType.DEPART to C.MANEUVER_DEPART,
            NavigationType.NAME_CHANGE to C.MANEUVER_STRAIGHT,
            NavigationType.STRAIGHT to C.MANEUVER_STRAIGHT,
            NavigationType.KEEP_LEFT to C.MANEUVER_SLIGHT_LEFT,
            NavigationType.KEEP_RIGHT to C.MANEUVER_SLIGHT_RIGHT,
            NavigationType.TURN_SLIGHT_LEFT to C.MANEUVER_SLIGHT_LEFT,
            NavigationType.TURN_NORMAL_RIGHT to C.MANEUVER_RIGHT,
            NavigationType.TURN_SHARP_LEFT to C.MANEUVER_SHARP_LEFT,
            NavigationType.U_TURN_RIGHT to C.MANEUVER_U_TURN,
            NavigationType.ON_RAMP_NORMAL_LEFT to C.MANEUVER_LEFT,
            NavigationType.OFF_RAMP_SLIGHT_RIGHT to C.MANEUVER_SLIGHT_RIGHT,
            NavigationType.FORK_LEFT to C.MANEUVER_FORK_LEFT,
            NavigationType.FORK_RIGHT to C.MANEUVER_FORK_RIGHT,
            NavigationType.MERGE_SIDE_UNSPECIFIED to C.MANEUVER_MERGE,
            NavigationType.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE to C.MANEUVER_ROUNDABOUT,
            NavigationType.DESTINATION_LEFT to C.MANEUVER_ARRIVE,
            NavigationType.FERRY_BOAT to C.MANEUVER_UNKNOWN,
            NavigationType.UNKNOWN to C.MANEUVER_UNKNOWN,
        )
        expected.forEach { (type, name) -> assertEquals("$type", name, OpenDashNav.maneuver(type)) }
    }

    @Test fun legacyEventsTakeTheirSide() {
        assertEquals(C.MANEUVER_LEFT, OpenDashNav.maneuver(NextEvent.TURN, Side.LEFT))
        assertEquals(C.MANEUVER_SHARP_RIGHT, OpenDashNav.maneuver(NextEvent.SHARP_TURN, Side.RIGHT))
        assertEquals(C.MANEUVER_SLIGHT_LEFT, OpenDashNav.maneuver(NextEvent.OFFRAMP, Side.LEFT))
        assertEquals(C.MANEUVER_FORK_RIGHT, OpenDashNav.maneuver(NextEvent.FORK, Side.RIGHT))
        assertEquals(C.MANEUVER_UNKNOWN, OpenDashNav.maneuver(NextEvent.TURN, Side.UNSPECIFIED))
        assertEquals(C.MANEUVER_UNKNOWN, OpenDashNav.maneuver(NextEvent.TURN, null))
        assertEquals(C.MANEUVER_U_TURN, OpenDashNav.maneuver(NextEvent.U_TURN, null))
        assertEquals(C.MANEUVER_ROUNDABOUT, OpenDashNav.maneuver(NextEvent.ROUNDABOUT_ENTER_AND_EXIT, null))
        assertEquals(C.MANEUVER_ARRIVE, OpenDashNav.maneuver(NextEvent.DESTINATION, null))
        assertEquals(C.MANEUVER_UNKNOWN, OpenDashNav.maneuver(NextEvent.FERRY_BOAT, null))
    }

    @Test fun updateFromTheClusterState() {
        val state = NavigationStatus.NavigationState.newBuilder().addSteps(
            NavigationStatus.NavigationStep.newBuilder()
                .setManeuver(NavigationStatus.NavigationManeuver.newBuilder().setType(NavigationType.TURN_NORMAL_LEFT))
                .setRoad(NavigationStatus.NavigationRoad.newBuilder().setName("MG Road"))
                .setCue(NavigationStatus.NavigationCue.newBuilder().addAlternateText("Turn left onto MG Road"))
        ).build()
        val position = NavigationStatus.NavigationCurrentPosition.newBuilder()
            .setStepDistance(NavigationStatus.NavigationStepDistance.newBuilder()
                .setDistance(NavigationStatus.NavigationDistance.newBuilder().setMeters(250)))
            .addDestinationDistances(NavigationStatus.NavigationDestinationDistance.newBuilder()
                .setDistance(NavigationStatus.NavigationDistance.newBuilder().setMeters(4200))
                .setTimeToArrivalSeconds(600))
            .build()
        val snapshot = AapNavigationHelper.NavigationSnapshot(
            navigationState = AapNavigationHelper.TimedMessage(state, 0),
            currentPosition = AapNavigationHelper.TimedMessage(position, 0),
        )
        assertEquals(
            NavUpdate(C.MANEUVER_LEFT, "Turn left onto MG Road", 250, "MG Road", 4200, 600, 1_000_600),
            OpenDashNav.update(snapshot, 1_000_000),
        )
    }

    @Suppress("DEPRECATION")
    @Test fun updateFromTheOlderTurnMessages() {
        val detail = NavigationStatus.NextTurnDetail.newBuilder()
            .setRoad("Ring Road").setNextTurn(NextEvent.TURN).setSide(Side.RIGHT).build()
        val distance = NavigationStatus.NextTurnDistanceEvent.newBuilder().setDistanceMeters(80).build()
        val snapshot = AapNavigationHelper.NavigationSnapshot(
            nextTurnDetail = AapNavigationHelper.TimedMessage(detail, 0),
            nextTurnDistance = AapNavigationHelper.TimedMessage(distance, 0),
        )
        assertEquals(NavUpdate(C.MANEUVER_RIGHT, null, 80, "Ring Road"), OpenDashNav.update(snapshot, 0))
    }

    @Test fun noManeuverNoUpdate() {
        assertNull(OpenDashNav.update(AapNavigationHelper.NavigationSnapshot(), 0))
    }

    @Test fun guidanceEndsWhenThePhoneSaysInactive() {
        val inactive = NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.INACTIVE
        assertFalse(OpenDashNav.guiding(inactive))
        assertFalse(OpenDashNav.guiding(NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.UNAVAILABLE))
        assertTrue(OpenDashNav.guiding(NavigationStatus.NavigationClusterStatus.NavigationStatusEnum.REROUTING))
        assertTrue(OpenDashNav.guiding(null))
        val snapshot = AapNavigationHelper.NavigationSnapshot(
            clusterStatus = AapNavigationHelper.TimedMessage(
                NavigationStatus.NavigationClusterStatus.newBuilder().setStatus(inactive).build(), 0),
            navigationState = AapNavigationHelper.TimedMessage(NavigationStatus.NavigationState.newBuilder().addSteps(
                NavigationStatus.NavigationStep.newBuilder().setManeuver(
                    NavigationStatus.NavigationManeuver.newBuilder().setType(NavigationType.STRAIGHT))).build(), 0),
        )
        assertNull(OpenDashNav.update(snapshot, 0))
    }
}
