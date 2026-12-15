package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.game.FallingRunState
import com.picoxr.exploredeeper.game.RunPickup
import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.cos
import kotlin.math.sin

class PickupFeedbackVisuals(factory: ExploreDeeperSceneFactory, catalog: List<RunPickup>) {
    val root = Entity()
    private val byId = catalog.associateBy { it.id }
    private val sparks = List(24) { factory.createPickupSpark(it).also(root::addChild) }
    private val rings = List(2) { factory.createPickupRing(it).also(root::addChild) }
    private val centers = Array(2) { MotionVector3() }
    private val ages = floatArrayOf(10f, 10f)
    private var nextBank = 0
    private var observed = emptySet<Int>()

    fun update(state: FallingRunState, deltaSeconds: Float) {
        if (state.collectedPickupIds.size < observed.size) ages.fill(10f)
        ages.indices.forEach { ages[it] += deltaSeconds.coerceIn(0f, 1f) }
        (state.collectedPickupIds - observed).forEach { id ->
            byId[id]?.let {
                centers[nextBank] = if (it.platformId == null) it.center else state.position.copy(y = it.center.y)
                ages[nextBank] = 0f
                nextBank = (nextBank + 1) % 2
            }
        }
        observed = state.collectedPickupIds
        sparks.forEachIndexed { index, entity ->
            val bank = index / 12
            val age = ages[bank]
            val active = age < .95f
            val angle = (index % 12) * Math.PI / 6 + age * 2
            val center = centers[bank]
            val radius = .06f + age * (.4f + index % 3 * .09f)
            entity.components[TransformComponent::class.java]?.apply {
                position = Vector3(center.x + cos(angle).toFloat() * radius,
                    center.y + age * .55f - age * age * .2f, center.z + sin(angle).toFloat() * radius)
                scaleVector = Vector3(if (active) .07f * (1 - age / .95f) else .0001f)
                eulerAngles = EulerAngles(age * 90, index * 30f, age * 70)
            }
        }
        rings.forEachIndexed { bank, entity ->
            val age = ages[bank]
            val center = centers[bank]
            val active = age < .65f
            entity.components[TransformComponent::class.java]?.apply {
                position = Vector3(center.x, center.y + age * .12f, center.z)
                scaleVector = if (active) Vector3(.12f + age * 1.6f, .016f * (1 - age / .65f), .12f + age * 1.6f)
                    else Vector3(.0001f)
            }
        }
    }
}
