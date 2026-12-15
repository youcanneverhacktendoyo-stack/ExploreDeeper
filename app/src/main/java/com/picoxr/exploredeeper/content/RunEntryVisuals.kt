package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.game.FallingRunController
import com.picoxr.exploredeeper.game.FallingRunState
import com.picoxr.exploredeeper.game.RunPhase
import kotlin.math.cos
import kotlin.math.sin

/** The stone cover sits on the masonry lip, cracks underfoot and drops into the well. */
class RunEntryVisuals {
    private val cover = Entity.load("asset://models/entrance/fractured_well_cover.glb")
    private val fragments = List(8) { index ->
        requireNotNull(cover.findEntity("CoverFragment_$index")) { "Missing well-cover fragment $index" }
    }
    val root = Entity().apply {
        setName("BreakableVerticalWellCover")
        val well = FallingRunController.RUN_ENTRY_POSITION
        components[TransformComponent::class.java]?.position = Vector3(well.x, .085f, well.z)
        addChild(cover)
    }
    private var visible = true

    fun update(state: FallingRunState, previewing: Boolean) {
        val sealed = state.phase == RunPhase.READY || state.phase == RunPhase.ENTERING || state.phase == RunPhase.COUNTDOWN
        val age = state.elapsedSeconds
        val show = !previewing && (sealed || age < 1.25f)
        if (visible != show) {
            visible = show
            root.components[TransformComponent::class.java]?.scaleVector = Vector3(if (show) 1f else .0001f)
        }
        if (!show) return
        val crack = if (state.phase == RunPhase.COUNTDOWN) (state.phaseSeconds / 3f).coerceIn(0f, 1f) * .026f else 0f
        fragments.forEachIndexed { index, fragment ->
            val angle = (index + .5) * Math.PI / 4
            val spread = if (sealed) crack else .026f + age * .18f
            fragment.components[TransformComponent::class.java]?.apply {
                position = Vector3(cos(angle).toFloat() * spread,
                    if (sealed) sin(state.phaseSeconds * 24f + index) * crack * .13f else -age * age * (3.8f + index * .18f),
                    sin(angle).toFloat() * spread)
                eulerAngles = if (sealed) EulerAngles(0f, 0f, 0f)
                    else EulerAngles(age * (35f + index * 3f), age * 12f, age * (index - 3) * 8f)
            }
        }
    }
}
