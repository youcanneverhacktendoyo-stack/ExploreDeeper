package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.game.ExpeditionLandmark
import com.picoxr.exploredeeper.game.FallingRunController
import com.picoxr.exploredeeper.game.FallingRunState
import com.picoxr.exploredeeper.game.RunPhase
import com.picoxr.exploredeeper.game.RunPlatform
import com.picoxr.exploredeeper.game.ShaftBoundary
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Fixed-depth architecture and a physical set of lamps on the next landing surface. */
class ExpeditionVisuals(private val factory: ExploreDeeperSceneFactory) {
    private data class LandmarkSlot(val landmark: ExpeditionLandmark, val entity: Entity, var visible: Boolean = false)
    private val landmarks = mutableListOf<LandmarkSlot>()
    private var landingLamps: Entity? = null
    private data class Lamp(val depth: Float, val light: PointLightComponent, val peak: Float, val range: Float, var gain: Float = 0f)
    private val chamberLamps = mutableListOf<Lamp>()
    private var targetVisible = false
    private val hidden = Vector3(.0001f)

    suspend fun populate(world: Entity) {
        for (landmark in ExpeditionLandmark.entries) {
            val entity = factory.createLandmark(landmark)
            world.addChild(entity)
            landmarks.add(LandmarkSlot(landmark, entity))
            addStationLights(world, landmark)
            delay(12)
        }
        landingLamps = factory.createLandingLamps().also(world::addChild)
    }

    fun update(state: FallingRunState, target: RunPlatform?) {
        val depth = -state.position.y
        for (slot in landmarks) {
            val visible = abs(depth - slot.landmark.depth) < 62f
            if (visible != slot.visible) {
                slot.visible = visible
                slot.entity.components[TransformComponent::class.java]?.scaleVector = if (visible) Vector3(1f) else hidden
            }
        }
        lightChamber(depth)
        if (target != null) {
            val center = target.centerAt(state.elapsedSeconds)
            landingLamps?.components?.get(TransformComponent::class.java)?.apply {
                position = Vector3(center.x, center.y + .013f, center.z)
                scaleVector = Vector3(2f * target.halfWidth, 1f, 2f * target.halfDepth)
            }
            targetVisible = true
        } else if (targetVisible) {
            targetVisible = false
            landingLamps?.components?.get(TransformComponent::class.java)?.scaleVector = hidden
        }
    }

    private fun addStationLights(world: Entity, source: ExpeditionLandmark) {
        fun fixed(name: String, x: Float, y: Float, z: Float, color: Color4, peak: Float, radius: Float) {
            val light = PointLightComponent(color, 0f, radius)
            world.addChild(Entity().apply {
                setName("${source.name}_$name")
                components[TransformComponent::class.java]?.position =
                    Vector3(x + ShaftBoundary.CENTER_X, y - source.depth, z + ShaftBoundary.CENTER_Z)
                components.set(light)
            })
            chamberLamps += Lamp(source.depth, light, peak, radius + 10f)
        }
        val warm = Color4(1f,.78f,.53f,1f)
        val cold = Color4(.64f,.83f,1f,1f)
        when (source) {
            ExpeditionLandmark.LANTERN_LEDGE -> {
                val a = Math.toRadians(source.azimuth.toDouble())
                fixed("WellLamp", 5f*sin(a).toFloat(), 1f, 5f*cos(a).toFloat(), warm, 2900f, 12f)
            }
            ExpeditionLandmark.ICEFALL -> {
                fixed("IceApronLamp", -2.65f,-4.83f,-5.51f,cold,8500f,18f)
                fixed("IceApronFill", 2.4f,-4.83f,-5.51f,Color4(.82f,.91f,1f,1f),4600f,15f)
                fixed("NearWallIceBounce", 4.6f,-2.7f,-2.1f,Color4(.76f,.88f,1f,1f),4900f,13f)
            }
            ExpeditionLandmark.CORE -> {
                fixed("BoreKey", -3.33f,2.79f,-14.23f,warm,15500f,26f)
                fixed("BoreFill", 3.33f,2.79f,-13.95f,cold,9800f,23f)
                fixed("WalkwayLight", -1.94f,-.74f,-3.55f,warm,6200f,17f)
            }
            ExpeditionLandmark.MAGMA_SEAM ->
                fixed("HotCleft", -1.2f,-4.8f,-8.8f,Color4(1f,.43f,.18f,1f),6900f,21f)
            else -> fixed("WallGrazing", -3.2f,2.2f,-7.2f,
                if (source == ExpeditionLandmark.CORE_CONDUIT || source == ExpeditionLandmark.BLACK_CHAMBER ||
                    source == ExpeditionLandmark.QUARTZ_FAULT) cold else warm,5600f,19f)
        }
    }

    /** Fixed lighting blends between stations without jumping to a different wall. */
    private fun lightChamber(depth: Float) {
        for (lamp in chamberLamps) {
            val t = (1f - (abs(depth - lamp.depth) - 8f) / (lamp.range - 8f)).coerceIn(0f, 1f)
            val strength = lamp.peak * t * t * (3f - 2f*t)
            if (abs(strength - lamp.gain) > .4f || (strength == 0f && lamp.gain != 0f)) {
                lamp.light.intensity = strength
                lamp.gain = strength
            }
        }
    }
}
