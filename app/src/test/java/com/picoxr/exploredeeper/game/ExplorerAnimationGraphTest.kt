package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorerAnimationGraphTest {
    @Test
    fun transientClipsPlayOnceRatherThanZeroTimes() {
        listOf(AvatarMotion.JUMP_START, AvatarMotion.LAND, AvatarMotion.HIT, AvatarMotion.DEATH).forEach { motion ->
            assertEquals(1, motion.playbackRepeatCount)
        }
        listOf(AvatarMotion.IDLE, AvatarMotion.RUN, AvatarMotion.FALL_LOOP, AvatarMotion.ROCKET_DIVE).forEach { motion ->
            assertEquals(null, motion.playbackRepeatCount)
        }
    }

    @Test
    fun failurePoseIsStableAndDiveUsesDedicatedClip() {
        val failed = FallingRunState(phase = RunPhase.FAILED, elapsedSeconds = 1f)
        assertEquals(ExplorerAnimationGraph.evaluate(failed, MotionVector2(), 1f),
            ExplorerAnimationGraph.evaluate(failed.copy(elapsedSeconds = 20f), MotionVector2(1f, 1f), 20f))
        assertEquals(AvatarMotion.ROCKET_DIVE, ExplorerAnimationGraph.evaluate(
            FallingRunState(phase = RunPhase.FALLING, diveTargetPlatformId = 10), MotionVector2(), 10f).motion)
        assertEquals(AvatarMotion.DEATH, ExplorerAnimationGraph.evaluate(
            failed.copy(diveTargetPlatformId = 10), MotionVector2(), 10f).motion)
    }
    @Test
    fun lobbyFreeRoamUsesTheRunClipAndEntryKeepsRunning() {
        val state = FallingRunState(phase = RunPhase.READY, elapsedSeconds = 0.2f)
        val idle = ExplorerAnimationGraph.evaluate(state, MotionVector2(), 5f)
        val holdingForward = ExplorerAnimationGraph.evaluate(state, MotionVector2(1f, 0f), 5f)
        val run = ExplorerAnimationGraph.evaluate(state.copy(phase = RunPhase.ENTERING), MotionVector2(), 5f)

        assertEquals(AvatarMotion.IDLE, idle.motion)
        assertEquals(AvatarMotion.RUN, holdingForward.motion)
        assertEquals(AvatarMotion.RUN, run.motion)
    }

    @Test
    fun risingFallingAndLandingMapToDistinctActions() {
        val rising = ExplorerAnimationGraph.evaluate(
            FallingRunState(phase = RunPhase.FALLING, verticalVelocity = 3f), MotionVector2(), 5f,
        )
        val falling = ExplorerAnimationGraph.evaluate(
            FallingRunState(phase = RunPhase.FALLING, verticalVelocity = -7f), MotionVector2(), 5f,
        )
        val landing = ExplorerAnimationGraph.evaluate(
            FallingRunState(phase = RunPhase.LANDING_BUFFER, phaseSeconds = 0.05f), MotionVector2(), 5f,
        )

        assertEquals(AvatarMotion.JUMP_START, rising.motion)
        assertEquals(AvatarMotion.FALL_LOOP, falling.motion)
        assertEquals(AvatarMotion.LAND, landing.motion)
        assertEquals(1f, landing.verticalScale, 0f)
        assertEquals(1f, falling.verticalScale, 0f)
        assertEquals(1f, rising.horizontalScale, 0f)
        assertTrue(falling.leftArmRoll < 0f && falling.rightArmRoll > 0f)
    }

    @Test
    fun hitTemporarilyOverridesLocomotionAndDeathWinsAfterFailure() {
        val state = FallingRunState(phase = RunPhase.FALLING, verticalVelocity = -5f)
        assertEquals(AvatarMotion.HIT, ExplorerAnimationGraph.evaluate(state, MotionVector2(), 0.1f).motion)
        assertEquals(AvatarMotion.FALL_LOOP, ExplorerAnimationGraph.evaluate(state, MotionVector2(), 1f).motion)
        assertEquals(
            AvatarMotion.DEATH,
            ExplorerAnimationGraph.evaluate(state.copy(phase = RunPhase.FAILED), MotionVector2(), 0.1f).motion,
        )
    }
}
