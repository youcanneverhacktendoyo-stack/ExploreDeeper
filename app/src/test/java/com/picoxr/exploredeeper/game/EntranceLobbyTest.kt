package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector2
import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntranceLobbyTest {
    private val config = FallingRunConfig()

    @Test
    fun walkingOntoTheWellOpensAThreeSecondCountdown() {
        val controller = FallingRunController(
            initialState = FallingRunState(position = FallingRunController.RUN_ENTRY_POSITION),
        )
        controller.update(PlayerInputFrame(), .1f, config)
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertTrue(controller.state.lobbyCountdown)
        assertEquals(0f, controller.state.elapsedSeconds, 0f)
        assertEquals(0f, controller.state.position.y, 0f)

        repeat(29) { controller.update(PlayerInputFrame(), .1f, config) }
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        repeat(3) { controller.update(PlayerInputFrame(), .1f, config) }
        assertEquals(RunPhase.FALLING, controller.state.phase)
        assertFalse(controller.state.lobbyCountdown)
        assertTrue(controller.state.verticalVelocity < 0f)
    }

    @Test
    fun walkingIntoTheWellFromTheChamberStartsTheCountdown() {
        val well = FallingRunController.RUN_ENTRY_POSITION
        val controller = FallingRunController(
            initialState = FallingRunState(position = MotionVector3(well.x + 1.6f, 0f, well.z)),
        )
        repeat(6) { controller.update(PlayerInputFrame(moveStick = MotionVector2(-1f, 0f)), .1f, config) }
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertTrue(controller.state.lobbyCountdown)
        assertFalse(EntranceCave.onWell(MotionVector3(well.x + 1.6f, 0f, well.z)))
    }

    @Test
    fun steppingOutOfTheWellCancelsTheCountdown() {
        val well = FallingRunController.RUN_ENTRY_POSITION
        val controller = FallingRunController(
            initialState = FallingRunState(position = MotionVector3(well.x + .4f, 0f, well.z)),
        )
        controller.update(PlayerInputFrame(), .1f, config)
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)

        // An untracked HMD faces -Z, so a negative stick walks toward +Z out of the ring.
        repeat(6) { controller.update(PlayerInputFrame(moveStick = MotionVector2(0f, -1f)), .1f, config) }
        assertEquals(RunPhase.READY, controller.state.phase)
        assertFalse(controller.state.lobbyCountdown)
        assertFalse(EntranceCave.onWell(controller.state.position))

        repeat(40) { controller.update(PlayerInputFrame(), .1f, config) }
        assertEquals(RunPhase.READY, controller.state.phase)
        assertEquals(0f, controller.state.position.y, 0f)
    }

    @Test
    fun retryCountdownCannotBeCancelledBySteering() {
        val controller = FallingRunController(
            initialState = FallingRunState(phase = RunPhase.FAILED, phaseSeconds = 3f, lives = 0),
        )
        assertTrue(controller.retry(config))
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertFalse(controller.state.lobbyCountdown)

        repeat(5) { controller.update(PlayerInputFrame(moveStick = MotionVector2(1f, 1f)), .1f, config) }
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertEquals(FallingRunController.RUN_ENTRY_POSITION, controller.state.position)
    }

    @Test
    fun chamberWalkStaysInsideTheRoamDisc() {
        val well = EntranceCave.WELL_CENTER
        val confined = EntranceCave.confine(MotionVector3(well.x + 12f, 0f, well.z - 9f), .18f)
        assertEquals(EntranceCave.ROAM_RADIUS - .18f, EntranceCave.horizontalDistance(confined), .001f)
        val inside = MotionVector3(well.x + .5f, 0f, well.z + .5f)
        assertEquals(inside, EntranceCave.confine(inside, .18f))
    }
}
