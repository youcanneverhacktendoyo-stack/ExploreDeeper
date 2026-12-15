package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector2
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

enum class AvatarMotion {
    IDLE, RUN, JUMP_START, FALL_LOOP, LAND, HIT, DEATH, ROCKET_DIVE;

    val playbackRepeatCount: Int?
        get() = when (this) {
            JUMP_START, LAND, HIT, DEATH -> 1
            else -> null
        }
}

data class AvatarJointPose(
    val motion: AvatarMotion,
    val bodyPitch: Float = 0f,
    val bodyRoll: Float = 0f,
    val verticalOffset: Float = 0f,
    val verticalScale: Float = 1f,
    val horizontalScale: Float = 1f,
    val leftArmPitch: Float = 0f,
    val rightArmPitch: Float = 0f,
    val leftArmRoll: Float = 0f,
    val rightArmRoll: Float = 0f,
    val leftLegPitch: Float = 0f,
    val rightLegPitch: Float = 0f,
)

/** Pure animation graph shared by the ECS renderer and JVM tests. */
object ExplorerAnimationGraph {
    fun evaluate(state: FallingRunState, moveStick: MotionVector2, hitSeconds: Float): AvatarJointPose {
        if (state.phase == RunPhase.FAILED) return AvatarJointPose(motion = AvatarMotion.DEATH)
        if (state.phase == RunPhase.READY) {
            // The trailhead chamber is walkable, so the explorer runs while the stick moves.
            val roam = sqrt(moveStick.x * moveStick.x + moveStick.y * moveStick.y).coerceIn(0f, 1f)
            if (roam > 0.18f) {
                val stride = sin(state.elapsedSeconds * 9f) * 28f * roam
                return AvatarJointPose(
                    motion = AvatarMotion.RUN, bodyPitch = 5f * roam,
                    leftArmPitch = -stride, rightArmPitch = stride, leftLegPitch = stride, rightLegPitch = -stride,
                )
            }
            return AvatarJointPose(motion = AvatarMotion.IDLE)
        }
        if (state.phase == RunPhase.COMPLETE)
            return AvatarJointPose(motion = AvatarMotion.IDLE)
        if (state.phase == RunPhase.ENTERING) return AvatarJointPose(motion = AvatarMotion.RUN, bodyPitch = 5f)
        if (state.phase == RunPhase.COUNTDOWN) return AvatarJointPose(motion = AvatarMotion.IDLE,
            bodyRoll = sin(state.phaseSeconds * 8f) * .7f)
        if (state.diveTargetPlatformId != null) return AvatarJointPose(motion = AvatarMotion.ROCKET_DIVE,
            bodyPitch = 12f)
        if (hitSeconds < HIT_DURATION_SECONDS) {
            val kick = 1f - hitSeconds / HIT_DURATION_SECONDS
            return AvatarJointPose(
                motion = AvatarMotion.HIT, bodyPitch = -12f * kick, bodyRoll = 22f * kick,
                verticalOffset = 0.035f * kick, leftArmPitch = -55f * kick, rightArmPitch = 42f * kick,
                leftArmRoll = -22f, rightArmRoll = 22f, leftLegPitch = 14f * kick, rightLegPitch = -14f * kick,
            )
        }
        if (state.phase == RunPhase.LANDING_BUFFER) {
            val impact = (1f - state.phaseSeconds / 0.32f).coerceIn(0f, 1f)
            return AvatarJointPose(
                motion = AvatarMotion.LAND, bodyPitch = 3f * impact,
                leftArmPitch = -32f * impact, rightArmPitch = -32f * impact,
                leftArmRoll = -14f * impact, rightArmRoll = 14f * impact,
                leftLegPitch = 26f * impact, rightLegPitch = 26f * impact,
            )
        }
        if (state.phase == RunPhase.FALLING) {
            if (state.verticalVelocity > 0.25f) {
                val lift = (state.verticalVelocity / 3.6f).coerceIn(0f, 1f)
                return AvatarJointPose(
                    motion = AvatarMotion.JUMP_START, bodyPitch = -5f * lift,
                    leftArmPitch = -42f * lift, rightArmPitch = -42f * lift,
                    leftArmRoll = -18f * lift, rightArmRoll = 18f * lift,
                    leftLegPitch = 28f * lift, rightLegPitch = 28f * lift,
                )
            }
            val fall = (abs(state.verticalVelocity) / 8f).coerceIn(0f, 1f)
            val flutter = sin(state.elapsedSeconds * 2.6f)
            return AvatarJointPose(
                motion = AvatarMotion.FALL_LOOP, bodyPitch = 6f + 7f * fall, bodyRoll = flutter * 1.5f,
                leftArmPitch = -52f - flutter * 9f, rightArmPitch = -52f + flutter * 9f,
                leftArmRoll = -34f, rightArmRoll = 34f,
                leftLegPitch = 13f + flutter * 8f, rightLegPitch = 13f - flutter * 8f,
            )
        }
        val movement = sqrt(moveStick.x * moveStick.x + moveStick.y * moveStick.y).coerceIn(0f, 1f)
        if (movement > 0.18f) {
            val stride = sin(state.elapsedSeconds * 9f) * 28f * movement
            return AvatarJointPose(
                motion = AvatarMotion.RUN, bodyPitch = 7f * movement, verticalOffset = abs(sin(state.elapsedSeconds * 9f)) * 0.025f,
                leftArmPitch = -stride, rightArmPitch = stride, leftLegPitch = stride, rightLegPitch = -stride,
            )
        }
        val breath = sin(state.elapsedSeconds * 2.2f)
        return AvatarJointPose(
            motion = AvatarMotion.IDLE, verticalOffset = breath * 0.008f,
            leftArmPitch = breath * 2f, rightArmPitch = -breath * 2f,
        )
    }

    const val HIT_DURATION_SECONDS = 0.42f
}
