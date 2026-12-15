package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PickupVisualPlannerTest {
    @Test
    fun completeCoursesFitTheBoundedPoolWithoutHidingNearbyPickups() {
        for (seed in 0L until 50L) {
            val controller = FallingRunController(generatedCourse = ProceduralCourseGenerator().generate(seed))
            for (depth in 0..720 step 2) {
                val state = controller.state.copy(position = MotionVector3(0f, -depth.toFloat(), 0f))
                PickupVisualPlanner.visible(controller, state).groupBy { it.pickup.kind }.values.forEach {
                    assertTrue("Seed $seed depth $depth requires ${it.size} pickup slots",
                        it.size <= PickupVisualPlanner.SLOTS_PER_KIND)
                }
            }
        }
    }

    @Test
    fun collectedAndBrokenSupportPickupsCannotReappearInReusedSlots() {
        val platform = RunPlatform(1, MotionVector3(0f, -4f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS)
        val pickups = listOf(
            RunPickup(1, PickupKind.GOLD_COIN, platform.baseCenter, platformId = 1),
            RunPickup(2, PickupKind.ENERGY_CELL, platform.baseCenter),
            RunPickup(3, PickupKind.SHIELD, platform.baseCenter),
        )
        val controller = FallingRunController(platforms = listOf(platform), hazards = emptyList(), pickups = pickups)
        val state = controller.state.copy(brokenPlatformIds = setOf(1), collectedPickupIds = setOf(2))
        assertEquals(listOf(3), PickupVisualPlanner.visible(controller, state).map { it.pickup.id })
    }

    @Test
    fun movingCoinsRemainAlignedWithTheirLogicalSupport() {
        val platform = RunPlatform(1, MotionVector3(0f, -4f, 0f), 1f, 1f,
            CaveTheme.SEDIMENTARY_CAVERNS, movementAmplitude = 1f, movementSpeed = .5f)
        val coin = RunPickup(1, PickupKind.GOLD_COIN, platform.baseCenter.copy(x = .34f), platformId = 1)
        val controller = FallingRunController(platforms = listOf(platform), hazards = emptyList(), pickups = listOf(coin))
        val state = controller.state.copy(elapsedSeconds = 1.5f)
        assertEquals(platform.centerAt(state.elapsedSeconds).x + .34f,
            PickupVisualPlanner.visible(controller, state).single().center.x, .0001f)
    }

    @Test
    fun viewSelectionDoesNotModifyCourseOrAwardScore() {
        val controller = FallingRunController()
        val original = controller.state
        val count = controller.pickups.size
        for (depth in 0..720 step 5) {
            PickupVisualPlanner.visible(controller, original.copy(position = MotionVector3(0f, -depth.toFloat(), 0f)))
        }
        assertEquals(original, controller.state)
        assertEquals(count, controller.pickups.size)
    }
}
