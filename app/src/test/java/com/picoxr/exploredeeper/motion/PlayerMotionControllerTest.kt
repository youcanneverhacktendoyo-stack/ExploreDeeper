package com.picoxr.exploredeeper.motion

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerMotionControllerTest {
    @Test
    fun leftStickMovesHorizontallyRelativeToHeadYaw() {
        val controller = PlayerMotionController()
        val halfSqrt = sqrt(0.5f)

        val state = controller.update(
            input = PlayerInputFrame(
                headPose = HeadPoseInput(rotation = MotionQuaternion(0f, halfSqrt, 0f, halfSqrt)),
                moveStick = MotionVector2(0f, 1f),
            ),
            deltaSeconds = 0.1f,
            config = PlayerMotionConfig(moveSpeedMetersPerSecond = 2f, stickDeadZone = 0f),
        )

        assertEquals(-0.2f, state.position.x, 0.0001f)
        assertEquals(0f, state.position.z, 0.0001f)
    }

    @Test
    fun snapTurnTriggersOnceUntilStickReturnsToCenter() {
        val controller = PlayerMotionController()
        val config = PlayerMotionConfig(turnMode = TurnMode.Snap(degrees = 30f, threshold = 0.7f))

        assertEquals(30f, controller.update(PlayerInputFrame(turnStickX = 0.9f), 0.016f, config).yawDegrees, 0f)
        assertEquals(30f, controller.update(PlayerInputFrame(turnStickX = 0.9f), 0.016f, config).yawDegrees, 0f)
        controller.update(PlayerInputFrame(), 0.016f, config)
        assertEquals(60f, controller.update(PlayerInputFrame(turnStickX = 0.9f), 0.016f, config).yawDegrees, 0f)
    }

    @Test
    fun smoothTurnUsesTimeAndAnalogMagnitude() {
        val controller = PlayerMotionController()
        val state = controller.update(
            PlayerInputFrame(turnStickX = 1f),
            0.1f,
            PlayerMotionConfig(turnMode = TurnMode.Smooth(degreesPerSecond = 90f)),
        )

        assertEquals(9f, state.yawDegrees, 0.0001f)
    }

    @Test
    fun primaryButtonUsesDownEdgeAndReturnsToGround() {
        val controller = PlayerMotionController()
        val config = PlayerMotionConfig(jumpSpeedMetersPerSecond = 2f, gravityMetersPerSecondSquared = 10f)

        val launched = controller.update(PlayerInputFrame(jumpPressed = true), 0.1f, config)
        assertFalse(launched.grounded)
        assertTrue(launched.position.y > 0f)

        repeat(10) { controller.update(PlayerInputFrame(jumpPressed = true), 0.1f, config) }
        assertTrue(controller.state.grounded)
        assertEquals(0f, controller.state.position.y, 0f)
    }

    @Test
    fun postureBaselineAndPhysicalHopAreIndependent() {
        val controller = PlayerMotionController()
        val config = PlayerMotionConfig(
            posture = PlayerPosture.SEATED,
            seatedEyeHeightMeters = 1.15f,
            physicalHopEnabled = true,
            physicalHopHeightMeters = 0.08f,
        )

        val baseline = controller.update(
            PlayerInputFrame(headPose = HeadPoseInput(position = MotionVector3(0f, 1.1f, 0f))),
            0.016f,
            config,
        )
        assertEquals(1.15f, baseline.eyeHeightMeters, 0.0001f)

        val hopped = controller.update(
            PlayerInputFrame(headPose = HeadPoseInput(position = MotionVector3(0f, 1.2f, 0f))),
            0.016f,
            config,
        )
        assertFalse(hopped.grounded)
        assertTrue(hopped.verticalVelocity > 0f)
    }

    @Test
    fun stickDeadZoneSuppressesDrift() {
        val controller = PlayerMotionController()
        val state = controller.update(
            PlayerInputFrame(moveStick = MotionVector2(0.1f, 0.1f)),
            0.1f,
            PlayerMotionConfig(stickDeadZone = 0.2f),
        )

        assertEquals(MotionVector3(), state.position)
    }

    @Test
    fun postureEyeHeightParticipatesInBothTransformModes() {
        val state = PlayerMotionState(
            position = MotionVector3(1f, 0.4f, -2f),
            yawDegrees = 0f,
            eyeHeightMeters = 1.2f,
        )

        val player = state.toMotionTransform(MotionTransformMode.PLAYER_ENTITY)
        val world = state.toMotionTransform(MotionTransformMode.WORLD_FROM_PLAYER)

        assertEquals(MotionVector3(1f, 1.6f, -2f), player.position)
        assertEquals(MotionVector3(-1f, -1.6f, 2f), world.position)
    }
}
