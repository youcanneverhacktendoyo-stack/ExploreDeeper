package com.picoxr.exploredeeper.motion

import kotlin.math.abs
import kotlin.math.sqrt

data class MotionVector2(val x: Float = 0f, val y: Float = 0f)

data class MotionVector3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f)

data class HeadPoseInput(
    val position: MotionVector3 = MotionVector3(),
    val rotation: MotionQuaternion = MotionQuaternion(),
)

data class MotionQuaternion(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val w: Float = 1f,
)

data class PlayerInputFrame(
    val headPose: HeadPoseInput = HeadPoseInput(),
    val moveStick: MotionVector2 = MotionVector2(),
    val turnStickX: Float = 0f,
    val jumpPressed: Boolean = false,
    val abilityPressed: Boolean = false,
    val leftHand: TrackedHandPose? = null,
    val rightHand: TrackedHandPose? = null,
)

/** Positions are in tracking space, like HeadPoseInput. */
data class TrackedHandPose(
    val palm: MotionVector3,
    val rotation: MotionQuaternion,
    val wrist: MotionVector3? = null,
    val fingers: List<FingerPose?> = emptyList(),
)

data class FingerPose(val base: MotionVector3, val bend: MotionVector3, val tip: MotionVector3)

fun interface PlayerInputSource {
    fun snapshot(): PlayerInputFrame
}

enum class PlayerPosture { SEATED, STANDING }

sealed interface TurnMode {
    data class Snap(val degrees: Float = 30f, val threshold: Float = 0.7f) : TurnMode

    data class Smooth(val degreesPerSecond: Float = 90f) : TurnMode
}

data class PlayerMotionConfig(
    val moveSpeedMetersPerSecond: Float = 2f,
    val jumpSpeedMetersPerSecond: Float = 3.8f,
    val gravityMetersPerSecondSquared: Float = 9.81f,
    val stickDeadZone: Float = 0.18f,
    val turnMode: TurnMode = TurnMode.Snap(),
    val posture: PlayerPosture = PlayerPosture.STANDING,
    val seatedEyeHeightMeters: Float = 1.2f,
    val standingEyeHeightMeters: Float = 1.65f,
    val physicalHopEnabled: Boolean = false,
    val physicalHopHeightMeters: Float = 0.08f,
    val physicalHopCooldownSeconds: Float = 0.45f,
)

data class PlayerMotionState(
    val position: MotionVector3 = MotionVector3(),
    val yawDegrees: Float = 0f,
    val verticalVelocity: Float = 0f,
    val grounded: Boolean = true,
    val eyeHeightMeters: Float = 1.65f,
)

/** Pure locomotion state machine. It intentionally has no Android or Spatial SDK dependencies. */
class PlayerMotionController(initialState: PlayerMotionState = PlayerMotionState()) {
    var state: PlayerMotionState = initialState
        private set

    private var jumpWasPressed = false
    private var snapTurnLatched = false
    private var calibratedHeadHeight: Float? = null
    private var previousHeadHeight: Float? = null
    private var physicalHopCooldown = 0f

    fun update(input: PlayerInputFrame, deltaSeconds: Float, config: PlayerMotionConfig): PlayerMotionState {
        val dt = deltaSeconds.coerceIn(0f, MAX_DELTA_SECONDS)
        val headHeight = input.headPose.position.y
        if (headHeight.isFinite() && headHeight > 0.2f && calibratedHeadHeight == null) {
            calibratedHeadHeight = headHeight
        }

        val desiredEyeHeight = when (config.posture) {
            PlayerPosture.SEATED -> config.seatedEyeHeightMeters
            PlayerPosture.STANDING -> config.standingEyeHeightMeters
        }
        val measuredOffset = calibratedHeadHeight?.let { (headHeight - it).coerceIn(-0.45f, 0.45f) } ?: 0f
        val eyeHeight = desiredEyeHeight + measuredOffset

        val jumpEdge = input.jumpPressed && !jumpWasPressed
        jumpWasPressed = input.jumpPressed
        physicalHopCooldown = (physicalHopCooldown - dt).coerceAtLeast(0f)
        val previousHeight = previousHeadHeight
        val physicalHop =
            config.physicalHopEnabled &&
                state.grounded &&
                physicalHopCooldown == 0f &&
                previousHeight != null &&
                headHeight - previousHeight >= config.physicalHopHeightMeters
        if (headHeight.isFinite() && headHeight > 0.2f) previousHeadHeight = headHeight

        var verticalVelocity = state.verticalVelocity
        var grounded = state.grounded
        if ((jumpEdge || physicalHop) && grounded) {
            verticalVelocity = config.jumpSpeedMetersPerSecond
            grounded = false
            if (physicalHop) physicalHopCooldown = config.physicalHopCooldownSeconds
        }

        val yaw = updateYaw(input.turnStickX, dt, config.turnMode)
        val stick = applyRadialDeadZone(input.moveStick, config.stickDeadZone)
        val headForward = horizontalForward(input.headPose.rotation)
        val headRight = MotionVector2(-headForward.y, headForward.x)
        val localX = headRight.x * stick.x + headForward.x * stick.y
        val localZ = headRight.y * stick.x + headForward.y * stick.y
        val yawRadians = Math.toRadians(yaw.toDouble())
        val cosYaw = kotlin.math.cos(yawRadians).toFloat()
        val sinYaw = kotlin.math.sin(yawRadians).toFloat()
        val worldX = localX * cosYaw - localZ * sinYaw
        val worldZ = localX * sinYaw + localZ * cosYaw

        var y = state.position.y
        if (!grounded) {
            verticalVelocity -= config.gravityMetersPerSecondSquared * dt
            y += verticalVelocity * dt
            if (y <= 0f) {
                y = 0f
                verticalVelocity = 0f
                grounded = true
            }
        }

        state = PlayerMotionState(
            position = MotionVector3(
                x = state.position.x + worldX * config.moveSpeedMetersPerSecond * dt,
                y = y,
                z = state.position.z + worldZ * config.moveSpeedMetersPerSecond * dt,
            ),
            yawDegrees = normalizeDegrees(yaw),
            verticalVelocity = verticalVelocity,
            grounded = grounded,
            eyeHeightMeters = eyeHeight,
        )
        return state
    }

    private fun updateYaw(turnX: Float, dt: Float, mode: TurnMode): Float = when (mode) {
        is TurnMode.Smooth -> {
            snapTurnLatched = false
            state.yawDegrees + applyAxisDeadZone(turnX, 0.18f) * mode.degreesPerSecond * dt
        }
        is TurnMode.Snap -> {
            val active = abs(turnX) >= mode.threshold
            val next = if (active && !snapTurnLatched) {
                state.yawDegrees + if (turnX > 0f) mode.degrees else -mode.degrees
            } else {
                state.yawDegrees
            }
            snapTurnLatched = active
            next
        }
    }

    private fun applyRadialDeadZone(value: MotionVector2, deadZone: Float): MotionVector2 {
        val magnitude = sqrt(value.x * value.x + value.y * value.y)
        if (magnitude <= deadZone) return MotionVector2()
        val normalizedMagnitude = ((magnitude - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
        return MotionVector2(value.x / magnitude * normalizedMagnitude, value.y / magnitude * normalizedMagnitude)
    }

    private fun applyAxisDeadZone(value: Float, deadZone: Float): Float {
        if (abs(value) <= deadZone) return 0f
        return ((abs(value) - deadZone) / (1f - deadZone)).coerceIn(0f, 1f) * if (value < 0f) -1f else 1f
    }

    /** SDK Stage forward is -Z. Pitch/roll are retained in input, but walking uses projected head forward. */
    private fun horizontalForward(rotation: MotionQuaternion): MotionVector2 {
        val x = rotation.x
        val y = rotation.y
        val z = rotation.z
        val w = rotation.w
        val forwardX = -(2f * (x * z + w * y))
        val forwardZ = -(1f - 2f * (x * x + y * y))
        val length = sqrt(forwardX * forwardX + forwardZ * forwardZ)
        return if (length < 0.0001f || !length.isFinite()) MotionVector2(0f, -1f)
        else MotionVector2(forwardX / length, forwardZ / length)
    }

    private fun normalizeDegrees(value: Float): Float {
        var result = value % 360f
        if (result > 180f) result -= 360f
        if (result <= -180f) result += 360f
        return result
    }

    private companion object {
        const val MAX_DELTA_SECONDS = 0.1f
    }
}
