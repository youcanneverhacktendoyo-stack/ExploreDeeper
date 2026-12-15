package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.game.CaveTheme
import com.picoxr.exploredeeper.game.PlatformInfrastructurePlanner
import com.picoxr.exploredeeper.game.PlatformMount
import com.picoxr.exploredeeper.game.RunPlatform
import com.picoxr.exploredeeper.game.ShaftWallProfile
import com.picoxr.exploredeeper.game.StructuralSpan
import com.picoxr.exploredeeper.motion.MotionVector3
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Fixed wall supports stay in course space; the carriage follows the actual collision platform. */
class PlatformInfrastructure(private val factory: ExploreDeeperSceneFactory) {
    private class Slot(
        val pair: List<Entity>,
        val rails: Entity,
        val carriage: Entity,
    ) {
        var id: Int? = null
        var mount: PlatformMount? = null
        fun hide() {
            pair.forEach { it.components[TransformComponent::class.java]?.scaleVector = HIDDEN }
            rails.components[TransformComponent::class.java]?.scaleVector = HIDDEN
            carriage.components[TransformComponent::class.java]?.scaleVector = HIDDEN
            id = null
            mount = null
        }
    }
    private var slots: List<Slot> = emptyList()
    private var wall: ShaftWallProfile? = null
    private val placementCache = mutableMapOf<Int, PlatformMount>()
    private val assignments = mutableMapOf<Int, Slot>()
    private val desired = mutableSetOf<Int>()

    suspend fun populate(world: Entity, profile: ShaftWallProfile) {
        wall = profile
        val built = mutableListOf<Slot>()
        repeat(40) { index ->
            fun part(name: String): Entity = factory.infrastructurePart(name).apply {
                setName("SupportPool_${index}_$name")
                components[TransformComponent::class.java]?.scaleVector = HIDDEN
            }.also(world::addChild)
            built += Slot(List(2) { part("IronSupport") }, part("GuideRails"), part("GuideCarriage"))
            if (index % 4 == 3) delay(12)
        }
        slots = built
    }

    fun update(platforms: List<RunPlatform>, time: Float) {
        val profile = wall ?: return
        desired.clear()
        platforms.forEach { desired += it.id }
        val entry = assignments.entries.iterator()
        while (entry.hasNext()) {
            val (id, slot) = entry.next()
            if (id !in desired) {
                slot.hide()
                entry.remove()
            }
        }
        platforms.forEach { platform ->
            val slot = assignments[platform.id] ?: slots.firstOrNull { it.id == null }?.also {
                val mount = placementCache.getOrPut(platform.id) { PlatformInfrastructurePlanner.mount(platform, profile) }
                it.id = platform.id
                it.mount = mount
                assignments[platform.id] = it
                val heavy = platform.theme == CaveTheme.ABANDONED_MINE || platform.theme == CaveTheme.CORE_ANOMALY
                fit(it.pair[0], mount.left, heavy)
                fit(it.pair[1], mount.right, heavy)
                val rails = mount.railsCenter
                if (rails != null) it.rails.components[TransformComponent::class.java]?.apply {
                    position = rails.vector()
                    scaleVector = Vector3(mount.railsLength, 1f, platform.halfDepth * 2f)
                }
            } ?: return@forEach
            val rails = slot.mount?.railsCenter ?: return@forEach
            val center = platform.centerAt(time)
            slot.carriage.components[TransformComponent::class.java]?.apply {
                position = Vector3(center.x, rails.y, rails.z)
                scaleVector = Vector3((platform.halfWidth * 1.2f).coerceAtMost(1f), 1f, platform.halfDepth * 2f)
            }
        }
    }

    private fun fit(entity: Entity, span: StructuralSpan, heavy: Boolean) {
        val a = span.seat
        val b = span.embed
        val dy = b.y - a.y
        val dz = b.z - a.z
        val length = sqrt(dy*dy + dz*dz)
        val halfPitch = atan2(-dy, abs(dz)) * .5f
        val s = sin(halfPitch)
        val c = cos(halfPitch)
        entity.components[TransformComponent::class.java]?.apply {
            position = Vector3(a.x, (a.y+b.y)*.5f, (a.z+b.z)*.5f)
            quaternion = if (dz >= 0f) Quat(s, 0f, 0f, c) else Quat(0f, c, -s, 0f)
            scaleVector = Vector3(if (heavy) 1f else .58f, if (heavy) 1f else .57f, length)
        }
    }

    private fun MotionVector3.vector() = Vector3(x, y, z)
    private companion object {
        val HIDDEN = Vector3(.0001f)
    }
}
