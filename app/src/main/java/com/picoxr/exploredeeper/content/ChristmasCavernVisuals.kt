package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3

/** A grounded seasonal prop at the trailhead. The shaft is geology from here down. */
class ChristmasCavernVisuals {
    private var tree: Entity? = null
    private var shown = true

    fun populate(parent: Entity) {
        tree = Entity.load("asset://models/christmas/hero_tree.glb").apply {
            setName("TrailheadCedar")
            components[TransformComponent::class.java]?.apply {
                position = Vector3(2.72f, .06f, -2.75f)
                eulerAngles = EulerAngles(0f, -16f, 0f)
                scaleVector = Vector3(.80f)
            }
        }.also(parent::addChild)
    }

    fun update(depth: Float) {
        val visible = depth < 15f
        if (tree != null && visible != shown) {
            shown = visible
            tree?.components?.get(TransformComponent::class.java)?.scaleVector =
                if (visible) Vector3(.80f) else Vector3(.0001f)
        }
    }

    fun clear() { tree = null; shown = true }
}
