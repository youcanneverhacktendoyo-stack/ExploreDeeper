package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.game.CaveTheme
import com.picoxr.exploredeeper.game.GeologicalPassage
import com.picoxr.exploredeeper.game.ShaftBoundary
import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.abs
import kotlin.math.max

private const val COLOR_EPSILON = 0.0005f
private const val REAR_FILL_INTENSITY = 2200f
private const val WARM_LIGHT_INTENSITY = 3600f
private const val COLD_LIGHT_INTENSITY = 1750f

data class CompletedSceneFrame(
    val sequence: Long = 0L,
    val depth: Float = 0f,
    val yawDegrees: Float = 0f,
    val completedNanos: Long = 0L,
)

/**
 * Debug-only deterministic photo camera driven by the DUMP-protected playtest
 * broadcast. It reuses the clean preview path (HUD/hands/avatar culled) but lets
 * the review harness place the eye on the tuned survey lane and aim horizontally.
 * Defaults to null so release and normal play are unaffected.
 */
data class PhotoCamera(
    val x: Float,
    val y: Float,
    val z: Float,
    val yawDegrees: Float,
    val pitchDegrees: Float = 0f,
    val showAvatar: Boolean = false,
)

/** Per-theme ambient light palette for the four scene lights. */
private data class ThemeAmbient(
    val fill: Color4,
    val rearFill: Color4,
    val entranceWarm: Color4,
    val abyssCold: Color4,
    val fillIntensity: Float,
)

private val THEME_AMBIENT: Map<CaveTheme, ThemeAmbient> = mapOf(
    // SEDIMENTARY_CAVERNS: warm tan daylight
    CaveTheme.SEDIMENTARY_CAVERNS to ThemeAmbient(
        fill = Color4(0.72f, 0.66f, 0.58f, 1f),
        rearFill = Color4(0.78f, 0.74f, 0.68f, 1f),
        entranceWarm = Color4(1f, 0.62f, 0.30f, 1f),
        abyssCold = Color4(0.22f, 0.38f, 0.48f, 1f),
        fillIntensity = 3300f,
    ),
    // FROZEN_PERMAFROST: cool blue
    CaveTheme.FROZEN_PERMAFROST to ThemeAmbient(
        fill = Color4(0.50f, 0.72f, 0.92f, 1f),
        rearFill = Color4(0.60f, 0.78f, 0.96f, 1f),
        entranceWarm = Color4(0.55f, 0.72f, 0.95f, 1f),
        abyssCold = Color4(0.18f, 0.42f, 0.72f, 1f),
        fillIntensity = 2700f,
    ),
    // ABANDONED_MINE: dim orange/amber
    CaveTheme.ABANDONED_MINE to ThemeAmbient(
        fill = Color4(0.72f, 0.50f, 0.28f, 1f),
        rearFill = Color4(0.78f, 0.56f, 0.34f, 1f),
        entranceWarm = Color4(1f, 0.50f, 0.18f, 1f),
        abyssCold = Color4(0.22f, 0.28f, 0.32f, 1f),
        fillIntensity = 2300f,
    ),
    // LAVA_RIFT: hot red-orange
    CaveTheme.LAVA_RIFT to ThemeAmbient(
        fill = Color4(0.65f, 0.57f, 0.50f, 1f),
        rearFill = Color4(0.53f, 0.48f, 0.45f, 1f),
        entranceWarm = Color4(1f, 0.42f, 0.12f, 1f),
        abyssCold = Color4(0.28f, 0.08f, 0.04f, 1f),
        fillIntensity = 2800f,
    ),
    // GRANITE_MANTLE: neutral slate
    CaveTheme.GRANITE_MANTLE to ThemeAmbient(
        fill = Color4(0.58f, 0.64f, 0.70f, 1f),
        rearFill = Color4(0.66f, 0.72f, 0.78f, 1f),
        entranceWarm = Color4(0.78f, 0.74f, 0.68f, 1f),
        abyssCold = Color4(0.16f, 0.22f, 0.30f, 1f),
        fillIntensity = 2400f,
    ),
    // ANCIENT_RUINS: green-teal runes
    CaveTheme.ANCIENT_RUINS to ThemeAmbient(
        fill = Color4(0.63f, 0.63f, 0.56f, 1f),
        rearFill = Color4(0.63f, 0.64f, 0.57f, 1f),
        entranceWarm = Color4(0.62f, 0.82f, 0.72f, 1f),
        abyssCold = Color4(0.14f, 0.32f, 0.28f, 1f),
        fillIntensity = 2600f,
    ),
    // CORE_ANOMALY: purple-violet
    CaveTheme.CORE_ANOMALY to ThemeAmbient(
        fill = Color4(0.56f, 0.62f, 0.69f, 1f),
        rearFill = Color4(0.63f, 0.67f, 0.71f, 1f),
        entranceWarm = Color4(0.70f, 0.52f, 0.92f, 1f),
        abyssCold = Color4(0.18f, 0.10f, 0.36f, 1f),
        fillIntensity = 2500f,
    ),
    // INFINITE_ABYSS: deep violet-blue
    CaveTheme.INFINITE_ABYSS to ThemeAmbient(
        fill = Color4(0.49f, 0.51f, 0.55f, 1f),
        rearFill = Color4(0.55f, 0.59f, 0.63f, 1f),
        entranceWarm = Color4(0.56f, 0.42f, 0.82f, 1f),
        abyssCold = Color4(0.12f, 0.06f, 0.28f, 1f),
        fillIntensity = 2650f,
    ),
)

class DepthEnvironmentVisuals {
    @Volatile var completedFrame = CompletedSceneFrame()
        private set
    @Volatile var freezeRunForReview: Boolean = false
    private data class Shell(val entity: Entity, val origin: Vector3, var visible: Boolean = false)
    @Volatile private var shells: List<Shell> = emptyList()
    private var chamberBounce: Entity? = null
    private var observedShell = Int.MIN_VALUE
    @Volatile var previewDepth: Float? = null
    @Volatile var previewCountdown: Int? = null
    @Volatile var previewYaw: Float? = null
    @Volatile var photoCamera: PhotoCamera? = null
    @Volatile var renderedDepth: Float = 0f
        private set

    /** Scene factory — holds the four ambient light entities we mutate each frame. */
    var factory: ExploreDeeperSceneFactory? = null

    /** Damage pulse: when > 0, CaveFillLight briefly tints red. Counted down per-frame. */
    @Volatile private var damagePulseFrames: Int = 0

    /** Last values written to each light entity; skips SDK writes while unchanged. */
    private class LightApplyState {
        var color: Color4? = null
        var intensity: Float = Float.NaN
    }
    private val fillApply = LightApplyState()
    private val rearFillApply = LightApplyState()
    private val bounceApply = LightApplyState()
    private val warmApply = LightApplyState()
    private val coldApply = LightApplyState()

    /** Called when a damage hit is recorded (from FallingRunSystem). */
    fun triggerDamagePulse() {
        damagePulseFrames = 18 // ~0.3s @ 60fps
    }

    suspend fun populate(parent: Entity) {
        val sections = Entity.load("asset://models/expedition/stratified_shaft.glb").apply {
            setName("ContinuousStratifiedShaft")
            components[TransformComponent::class.java]?.position =
                Vector3(ShaftBoundary.CENTER_X, 0f, ShaftBoundary.CENTER_Z)
        }
        shells = List(GeologicalPassage.SEGMENT_COUNT) { slot ->
            val name = "Stratum_" + slot.toString().padStart(2, '0')
            val part = requireNotNull(sections.findEntity(name)) { "Missing shaft section $name" }
            val transform = checkNotNull(part.components[TransformComponent::class.java])
            val origin = Vector3(0f, -slot * GeologicalPassage.SEGMENT_METRES, 0f)
            transform.position = Vector3(0f, -1200f, 0f)
            transform.scaleVector = Vector3(.0001f)
            Shell(part, origin)
        }
        parent.addChild(sections)
        chamberBounce = Entity().apply {
            setName("ContinuouslyBlendedRockBounce")
            components.set(PointLightComponent(Color4(.62f, .68f, .74f, 1f), 0f, 9f))
        }.also(parent::addChild)
    }

    fun update(position: MotionVector3, entranceLight: Float = 1f, throatLight: Float = 1f) {
        val depth = -position.y
        val segment = (depth.coerceAtLeast(0f) / GeologicalPassage.SEGMENT_METRES).toInt()
        if (segment != observedShell) {
            shells.forEachIndexed { slot, shell ->
                val visible = slot in (segment - 2)..(segment + 2)
                if (visible != shell.visible) {
                    shell.visible = visible
                    shell.entity.components[TransformComponent::class.java]?.apply {
                        this.position = if (visible) shell.origin else Vector3(0f, -1200f, 0f)
                        scaleVector = Vector3(if (visible) 1f else .0001f)
                    }
                }
            }
            observedShell = segment
        }
        val passage = GeologicalPassage.at(depth)
        renderedDepth = depth
        val upper = THEME_AMBIENT.getValue(passage.upper)
        val ambient = if (passage.upper == passage.lower) upper
            else blendAmbient(upper, THEME_AMBIENT.getValue(passage.lower), passage.fraction)
        chamberBounce?.components?.get(TransformComponent::class.java)?.position =
            Vector3(ShaftBoundary.CENTER_X + 2.15f, position.y + 2.8f, ShaftBoundary.CENTER_Z - 3.5f)
        applyPoint(chamberBounce, ambient.fill, if (depth < 10f) (depth / 10f).coerceIn(0f, 1f) * 1200f else 1200f,
            bounceApply)

        val pulse = damagePulseFrames
        if (pulse > 0) damagePulseFrames = max(0, pulse - 1)
        val damageStrength = if (pulse > 0) pulse / 18f else 0f

        // Blend fill light toward red on damage
        val fillColor = if (damageStrength > 0) {
            lerpColor(ambient.fill, Color4(1f, 0.34f, 0.19f, 1f), damageStrength * .20f)
        } else ambient.fill
        // The sunlit entrance falls away. At depth a low fill preserves silhouettes while
        // the wall fixtures and local bounce supply form and specular highlights.
        val descentShade = ((depth - 4f) / 23f).coerceIn(0f, 1f)
        val fillIntensity = ambient.fillIntensity * (1f - .45f * descentShade) + 180f * damageStrength

        // Mutate the existing components in place only when a value actually changed,
        // avoiding four component allocations per frame during steady-state play.
        applyDirectional(factory?.caveFillLight, fillColor, fillIntensity, fillApply)
        applyDirectional(factory?.caveRearFillLight, ambient.rearFill,
            REAR_FILL_INTENSITY * (1f - .62f * descentShade), rearFillApply)
        applyPoint(factory?.entranceWarmLight, ambient.entranceWarm, WARM_LIGHT_INTENSITY * entranceLight, warmApply)
        applyPoint(factory?.abyssColdBounce, ambient.abyssCold, COLD_LIGHT_INTENSITY * throatLight, coldApply)
    }

    private fun applyDirectional(entity: Entity?, color: Color4, intensity: Float, state: LightApplyState) {
        val component = entity?.components?.get(DirectionalLightComponent::class.java) ?: return
        if (state.intensity != intensity) {
            component.intensity = intensity
            state.intensity = intensity
        }
        val previous = state.color
        if (previous == null || !colorApproxEquals(previous, color)) {
            component.color = color
            state.color = color
        }
    }

    private fun applyPoint(entity: Entity?, color: Color4, intensity: Float, state: LightApplyState) {
        val component = entity?.components?.get(PointLightComponent::class.java) ?: return
        if (state.intensity != intensity) {
            component.intensity = intensity
            state.intensity = intensity
        }
        val previous = state.color
        if (previous == null || !colorApproxEquals(previous, color)) {
            component.color = color
            state.color = color
        }
    }

    fun clear() {
        completedFrame = CompletedSceneFrame()
        shells = emptyList()
        freezeRunForReview = false
        chamberBounce = null
        previewDepth = null
        previewCountdown = null
        previewYaw = null
        photoCamera = null
        observedShell = Int.MIN_VALUE
        damagePulseFrames = 0
        listOf(fillApply, rearFillApply, warmApply, coldApply, bounceApply).forEach {
            it.color = null
            it.intensity = Float.NaN
        }
    }

    fun markFrameComplete(position: MotionVector3, yawDegrees: Float) {
        completedFrame = CompletedSceneFrame(completedFrame.sequence + 1L, -position.y,
            yawDegrees, System.nanoTime())
    }
}

private fun lerpColor(a: Color4, b: Color4, t: Float): Color4 = Color4(
    a.red + (b.red - a.red) * t,
    a.green + (b.green - a.green) * t,
    a.blue + (b.blue - a.blue) * t,
    a.alpha + (b.alpha - a.alpha) * t,
)

private fun blendAmbient(from: ThemeAmbient, to: ThemeAmbient, t: Float): ThemeAmbient = ThemeAmbient(
    fill = lerpColor(from.fill, to.fill, t),
    rearFill = lerpColor(from.rearFill, to.rearFill, t),
    entranceWarm = lerpColor(from.entranceWarm, to.entranceWarm, t),
    abyssCold = lerpColor(from.abyssCold, to.abyssCold, t),
    fillIntensity = from.fillIntensity + (to.fillIntensity - from.fillIntensity) * t,
)

private fun colorApproxEquals(a: Color4, b: Color4): Boolean =
    abs(a.red - b.red) < COLOR_EPSILON &&
        abs(a.green - b.green) < COLOR_EPSILON &&
        abs(a.blue - b.blue) < COLOR_EPSILON &&
        abs(a.alpha - b.alpha) < COLOR_EPSILON
