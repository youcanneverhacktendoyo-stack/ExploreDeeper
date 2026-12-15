package com.picoxr.exploredeeper.motion

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin

enum class MotionTransformMode { PLAYER_ENTITY, WORLD_FROM_PLAYER }

data class MotionTransform(
    val position: MotionVector3,
    val yawDegrees: Float,
)

/** Converts motion state to an SDK-independent transform so posture behavior stays unit-testable. */
fun PlayerMotionState.toMotionTransform(mode: MotionTransformMode): MotionTransform {
    val playerY = position.y + eyeHeightMeters
    if (mode == MotionTransformMode.PLAYER_ENTITY) {
        return MotionTransform(
            position = MotionVector3(position.x, playerY, position.z),
            yawDegrees = yawDegrees,
        )
    }

    val inverseYaw = -yawDegrees
    val radians = Math.toRadians(inverseYaw.toDouble())
    val cosYaw = cos(radians).toFloat()
    val sinYaw = sin(radians).toFloat()
    val negativeX = -position.x
    val negativeZ = -position.z
    return MotionTransform(
        position = MotionVector3(
            negativeX * cosYaw - negativeZ * sinYaw,
            -playerY,
            negativeX * sinYaw + negativeZ * cosYaw,
        ),
        yawDegrees = inverseYaw,
    )
}

class PlayerMotionComponent() : Component() {
    var inputSource: PlayerInputSource? = null
    var controller: PlayerMotionController = PlayerMotionController()
    var config: PlayerMotionConfig = PlayerMotionConfig()
    var transformMode: MotionTransformMode = MotionTransformMode.PLAYER_ENTITY

    constructor(
        inputSource: PlayerInputSource,
        controller: PlayerMotionController = PlayerMotionController(),
        config: PlayerMotionConfig = PlayerMotionConfig(),
        transformMode: MotionTransformMode = MotionTransformMode.PLAYER_ENTITY,
    ) : this() {
        this.inputSource = inputSource
        this.controller = controller
        this.config = config
        this.transformMode = transformMode
    }
}

/** Consumes cached input on the ECS update thread and owns all Entity mutations. */
class PlayerMotionSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val condition = EntityQueryCondition.hasComponent(PlayerMotionComponent::class.java)
        context.scene.queryEntity(condition).forEach { entity ->
            val motion = entity.components[PlayerMotionComponent::class.java] ?: return@forEach
            val inputSource = motion.inputSource ?: return@forEach
            val state = motion.controller.update(
                input = inputSource.snapshot(),
                deltaSeconds = context.deltaTime,
                config = motion.config,
            )
            val transform = state.toMotionTransform(motion.transformMode)
            entity.components[TransformComponent::class.java]?.apply {
                position = Vector3(transform.position.x, transform.position.y, transform.position.z)
                eulerAngles = EulerAngles(0f, transform.yawDegrees, 0f)
            }
        }
    }
}
