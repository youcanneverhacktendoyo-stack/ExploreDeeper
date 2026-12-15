package com.picoxr.exploredeeper.input

import com.picoxr.exploredeeper.motion.MotionQuaternion
import com.picoxr.exploredeeper.motion.MotionVector2
import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure, SDK-free mapping from eye-gaze + hand-tracking observations to the
 * same [com.picoxr.exploredeeper.motion.PlayerInputFrame] vocabulary the
 * controller path uses. Keeping this free of Android/PICO types lets the
 * steering/gesture rules be unit tested on the JVM.
 *
 * Control scheme (hands-free, controller-free):
 *  - Steering: hold left pinch, then look toward the landing (hand aim can substitute).
 *  - Primary action (start / retry): right thumb-index pinch.
 *  - Skill / grip: closed fist on either hand.
 *
 * All directions are projected onto the horizontal plane and expressed in the
 * HMD-local frame, so the existing controller stick -> world movement transform
 * in FallingRunController applies unchanged.
 */
object HandsFreeMapping {
    const val PINCH_THRESHOLD = 0.62f
    const val FIST_CURL_THRESHOLD = 0.95f
    const val MAX_STICK = 1f

    enum class SteeringSource { NONE, GAZE, LEFT_AIM, RIGHT_AIM }

    data class Intent(
        val moveStick: MotionVector2 = MotionVector2(),
        val turnStickX: Float = 0f,
        val jumpPressed: Boolean = false,
        val abilityPressed: Boolean = false,
        val steering: Boolean = false,
        val source: SteeringSource = SteeringSource.NONE,
    )

    /** Horizontal forward (world X,Z) from a rotation quaternion, matching the
     *  convention used by FallingRunController.horizontalForward. */
    fun horizontalForward(q: MotionQuaternion): MotionVector2 {
        val x = -(2f * (q.x * q.z + q.w * q.y))
        val z = -(1f - 2f * (q.x * q.x + q.y * q.y))
        val length = sqrt(x * x + z * z)
        return if (length < 1e-5f) MotionVector2(0f, -1f)
        else MotionVector2(x / length, z / length)
    }

    /** Right vector (world X,Z) for the same convention. */
    fun horizontalRight(forward: MotionVector2): MotionVector2 =
        MotionVector2(-forward.y, forward.x)

    /**
     * Convert a world-space horizontal direction into a head-local stick where
     * y = forward and x = right (identical to a physical thumbstick).
     */
    fun directionToStick(direction: MotionVector2, head: MotionQuaternion): MotionVector2 {
        val f = horizontalForward(head)
        val r = horizontalRight(f)
        val length = sqrt(direction.x * direction.x + direction.y * direction.y)
        if (length < 1e-5f) return MotionVector2()
        val dx = direction.x / length
        val dz = direction.y / length
        var stickX = r.x * dx + r.y * dz
        var stickY = f.x * dx + f.y * dz
        val magnitude = sqrt(stickX * stickX + stickY * stickY)
        if (magnitude > MAX_STICK && magnitude > 1e-5f) {
            stickX /= magnitude
            stickY /= magnitude
        }
        return MotionVector2(stickX, stickY)
    }

    /**
     * Finger-curl metric in [0,~3]: mean distance of the four fingertips to the
     * palm, normalized by the wrist->palm hand scale. A relaxed open hand keeps
     * fingertips far from the palm (~2-3); a closed fist tucks them against it
     * (~0.1-0.8).
     */
    fun fistCurl(
        wrist: MotionVector3,
        palm: MotionVector3,
        fingertips: List<MotionVector3>,
    ): Float {
        if (fingertips.size < 3) return 0f
        val handScale = distance(wrist, palm).coerceAtLeast(0.05f)
        var sum = 0f
        fingertips.forEach { tip -> sum += distance(tip, palm) / handScale }
        return (sum / fingertips.size).coerceIn(0f, 3f)
    }

    fun isFist(curl: Float): Boolean = curl <= FIST_CURL_THRESHOLD

    fun map(observation: HandsFreeObservation): Intent {
        val pinchHeld = observation.rightPinch >= PINCH_THRESHOLD
        val fist = observation.leftFist || observation.rightFist
        if (observation.leftPinch < PINCH_THRESHOLD) {
            return Intent(jumpPressed = pinchHeld, abilityPressed = fist)
        }

        // Steering direction priority: gaze -> left aim -> right aim.
        var rotation: MotionQuaternion? = null
        var source = SteeringSource.NONE
        when {
            observation.gazeFresh && observation.gaze != null -> {
                rotation = observation.gaze
                source = SteeringSource.GAZE
            }
            observation.leftAimFresh && observation.leftAim != null -> {
                rotation = observation.leftAim
                source = SteeringSource.LEFT_AIM
            }
            observation.rightAimFresh && observation.rightAim != null -> {
                rotation = observation.rightAim
                source = SteeringSource.RIGHT_AIM
            }
        }

        var stick = MotionVector2()
        var steering = false
        if (rotation != null) {
            // A straight-down sightline must not be normalized into full forward speed.
            val vertical = 2f * (rotation.w * rotation.x - rotation.y * rotation.z)
            val projected = sqrt((1f - vertical * vertical).coerceAtLeast(0f))
            val strength = ((projected - .14f) / .58f).coerceIn(0f, 1f)
            val direction = directionToStick(horizontalForward(rotation), observation.head)
            stick = MotionVector2(direction.x * strength, direction.y * strength)
            steering = strength > .18f
        }

        return Intent(
            moveStick = stick,
            jumpPressed = pinchHeld,
            abilityPressed = fist,
            steering = steering,
            source = source,
        )
    }

    private fun distance(a: MotionVector3, b: MotionVector3): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

/** Raw, SDK-independent observation assembled by HandsFreeTracking. */
data class HandsFreeObservation(
    val head: MotionQuaternion = MotionQuaternion(),
    val gaze: MotionQuaternion? = null,
    val leftAim: MotionQuaternion? = null,
    val rightAim: MotionQuaternion? = null,
    val gazeFresh: Boolean = false,
    val leftAimFresh: Boolean = false,
    val rightAimFresh: Boolean = false,
    val leftPinch: Float = 0f,
    val rightPinch: Float = 0f,
    val leftFist: Boolean = false,
    val rightFist: Boolean = false,
)
