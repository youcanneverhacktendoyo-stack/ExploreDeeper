package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.game.FallingRunState
import com.picoxr.exploredeeper.game.RunPhase
import kotlin.math.sin

/**
 * Dresses the trailhead chamber and keeps it alive while the player free-roams above the
 * well. Deeper in the shaft the whole camp is culled with one scale write.
 */
class EntranceCampVisuals(private val factory: ExploreDeeperSceneFactory) {
    private var camp: EntranceCamp? = null
    private var lampLevels: List<Float> = emptyList()
    private var visible = true
    private var pulsing = false
    private var elapsed = 0f

    suspend fun populate(world: Entity) {
        val built = factory.createEntranceCamp()
        camp = built
        lampLevels = built.lamps.map { it.intensity }
        world.addChild(built.root)
    }

    fun update(state: FallingRunState, deltaSeconds: Float) {
        val built = camp ?: return
        val shown = -state.position.y < HIDE_BELOW_DEPTH
        if (shown != visible) {
            visible = shown
            built.root.components[TransformComponent::class.java]?.scaleVector =
                if (shown) Vector3(1f) else HIDDEN
            built.lamps.forEachIndexed { index, lamp ->
                lamp.intensity = if (shown) lampLevels.getOrElse(index) { lamp.intensity } else 0f
            }
        }
        if (!shown) return
        elapsed += deltaSeconds.coerceIn(0f, .2f)
        built.flames.forEachIndexed { index, flame ->
            val flicker = 1f + sin(elapsed * (9f + index * 2.3f) + index * 1.7f) * .18f
            val sway = sin(elapsed * (6f + index * 1.7f) + index) * 7f
            flame.components[TransformComponent::class.java]?.apply {
                scaleVector = Vector3(.17f * (2f - flicker), .30f * flicker, .17f * (2f - flicker))
                eulerAngles = EulerAngles(0f, index * 41f + elapsed * (2f + index), sway)
            }
        }
        built.hanging.forEachIndexed { index, glass ->
            glass.components[TransformComponent::class.java]?.eulerAngles =
                EulerAngles(0f, 0f, sin(elapsed * .9f + index * 1.4f) * 2.6f)
        }
        val counting = state.phase == RunPhase.COUNTDOWN && state.lobbyCountdown
        if (counting || pulsing) {
            pulsing = counting
            val pulse = if (counting) 1f + sin(state.phaseSeconds * 7f) * .45f else 1f
            built.markers.forEach { marker ->
                marker.components[TransformComponent::class.java]?.scaleVector =
                    Vector3(MARKER_WIDTH * pulse, MARKER_HEIGHT, MARKER_LENGTH * pulse)
            }
        }
    }

    fun clear() {
        camp = null
        lampLevels = emptyList()
        visible = true
        pulsing = false
        elapsed = 0f
    }

    private companion object {
        val HIDDEN = Vector3(.0001f)
        const val HIDE_BELOW_DEPTH = 9f
        const val MARKER_WIDTH = .09f
        const val MARKER_HEIGHT = .03f
        const val MARKER_LENGTH = .22f
    }
}
