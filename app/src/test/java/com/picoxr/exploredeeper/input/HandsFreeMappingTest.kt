package com.picoxr.exploredeeper.input

import com.picoxr.exploredeeper.motion.MotionQuaternion
import com.picoxr.exploredeeper.motion.MotionVector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreeMappingTest {

    private val identity = MotionQuaternion()

    @Test
    fun identityHeadForwardIsNegativeZ() {
        val f = HandsFreeMapping.horizontalForward(identity)
        assertEquals(0f, f.x, 1e-4f)
        assertEquals(-1f, f.y, 1e-4f)
    }

    @Test
    fun gazeStraightAheadProducesForwardStick() {
        // Identity quaternion forward is -Z.
        val gaze = identity
        val stick = HandsFreeMapping.directionToStick(
            HandsFreeMapping.horizontalForward(gaze), identity,
        )
        assertEquals(0f, stick.x, 1e-3f)
        assertEquals(1f, stick.y, 1e-3f)
    }

    @Test
    fun gazeToTheRightProducesPositiveXStick() {
        // Rotate -90° about Y so forward (-Z) points toward +X.
        val gaze = MotionQuaternion(x = 0f, y = -0.7071f, z = 0f, w = 0.7071f)
        val stick = HandsFreeMapping.directionToStick(
            HandsFreeMapping.horizontalForward(gaze), identity,
        )
        assertTrue("x=${stick.x}", stick.x > 0.9f)
        assertEquals(0f, stick.y, 1e-2f)
    }

    @Test
    fun pinchMapsToJumpAndFistMapsToAbility() {
        val intent = HandsFreeMapping.map(
            HandsFreeObservation(
                head = identity,
                gaze = identity,
                gazeFresh = true,
                rightPinch = 0.9f,
            ),
        )
        assertTrue(intent.jumpPressed)
        assertFalse(intent.abilityPressed)
        assertFalse(intent.steering)
    }

    @Test
    fun fistMapsToAbilityEvenWithoutPinch() {
        val intent = HandsFreeMapping.map(
            HandsFreeObservation(
                head = identity,
                leftFist = true,
                leftPinch = 0.1f,
            ),
        )
        assertTrue(intent.abilityPressed)
        assertFalse(intent.jumpPressed)
    }

    @Test
    fun openHandCurlIsNotFist() {
        // Fingertips far from wrist (open palm).
        val wrist = MotionVector3(0f, 0f, 0f)
        val palm = MotionVector3(0f, 0.1f, 0f)
        val tips = listOf(
            MotionVector3(0f, 0.35f, 0f),
            MotionVector3(0f, 0.40f, 0f),
            MotionVector3(0f, 0.38f, 0f),
            MotionVector3(0f, 0.32f, 0f),
        )
        val curl = HandsFreeMapping.fistCurl(wrist, palm, tips)
        assertFalse(HandsFreeMapping.isFist(curl))
    }

    @Test
    fun closedFistCurlIsDetected() {
        val wrist = MotionVector3(0f, 0f, 0f)
        val palm = MotionVector3(0f, 0.1f, 0f)
        val tips = listOf(
            MotionVector3(0f, 0.12f, 0.02f),
            MotionVector3(0f, 0.13f, 0.01f),
            MotionVector3(0f, 0.12f, 0f),
            MotionVector3(0f, 0.11f, -0.01f),
        )
        val curl = HandsFreeMapping.fistCurl(wrist, palm, tips)
        assertTrue("curl=$curl", HandsFreeMapping.isFist(curl))
    }

    @Test
    fun staleGazeFallsBackToAim() {
        val intent = HandsFreeMapping.map(
            HandsFreeObservation(
                head = identity,
                gaze = identity,
                gazeFresh = false,
                leftAim = identity,
                leftAimFresh = true,
                leftPinch = .9f,
            ),
        )
        assertEquals(HandsFreeMapping.SteeringSource.LEFT_AIM, intent.source)
        assertTrue(intent.steering)
    }

    @Test
    fun pointingAsideDoesNotSnapTurnWithoutAController() {
        // Right-hand aim pointing hard to the right (+X).
        val rightAim = MotionQuaternion(x = 0f, y = -0.7071f, z = 0f, w = 0.7071f)
        val intent = HandsFreeMapping.map(
            HandsFreeObservation(
                head = identity,
                rightAim = rightAim,
                rightAimFresh = true,
            ),
        )
        assertEquals(0f, intent.turnStickX, 0.01f)
    }

    @Test
    fun lookingDownDoesNotCauseForwardDriftEvenWhilePinched() {
        val down = MotionQuaternion(x = -.7071068f, w = .7071068f)
        val intent = HandsFreeMapping.map(HandsFreeObservation(
            gaze = down, gazeFresh = true, leftPinch = 1f,
        ))
        assertFalse(intent.steering)
        assertEquals(0f, intent.moveStick.y, .001f)
    }

    @Test
    fun noFreshTrackingProducesNeutralIntent() {
        val intent = HandsFreeMapping.map(HandsFreeObservation(head = identity))
        assertFalse(intent.steering)
        assertFalse(intent.jumpPressed)
        assertFalse(intent.abilityPressed)
        assertEquals(0f, intent.turnStickX, 0f)
    }
}
