package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlin.math.sin

class RocketEquipmentVisuals(factory: ExploreDeeperSceneFactory) {
    val root = Entity()
    private val exhaust = List(4) { factory.createRocketJet(it).also(root::addChild) }

    fun load(avatar: Entity) {
        root.addChild(Entity.load("asset://models/player/rocket_equipment.glb"))
        root.components[TransformComponent::class.java]?.scaleVector = Vector3(.0001f)
        avatar.addChild(root)
    }

    fun update(active: Boolean, elapsedSeconds: Float) {
        root.components[TransformComponent::class.java]?.scaleVector = Vector3(if (active) 1f else .0001f)
        exhaust.forEachIndexed { index, entity ->
            val inner = index % 2 == 1
            val pulse = 1f + sin(elapsedSeconds * 21f + index / 2) * .035f
            val length = (if (inner) .15f else .27f) * pulse
            entity.components[TransformComponent::class.java]?.apply {
                position = Vector3(if (index < 2) -.115f else .115f, .857f + length * .5f, -.17f)
                scaleVector = if (active) Vector3(if (inner) .025f else .071f, length, if (inner) .025f else .071f)
                    else Vector3(.0001f)
            }
        }
    }
}
