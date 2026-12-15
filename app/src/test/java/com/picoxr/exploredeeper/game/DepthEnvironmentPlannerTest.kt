package com.picoxr.exploredeeper.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class DepthEnvironmentPlannerTest {
    @Test
    fun theRecycledShaftNeverPiercesTheAuthoredVaultAboveTheFloor() {
        val centers = (0 until DepthEnvironmentPlanner.SHELL_SLOTS).mapNotNull {
            DepthEnvironmentPlanner.shellCenter(it, 0f)
        }
        assertTrue(centers.all { it.y + DepthEnvironmentPlanner.SHELL_HEIGHT / 2f <= .0001f })
        assertEquals(-DepthEnvironmentPlanner.SHELL_HEIGHT / 2f, centers.first().y, .0001f)
    }

    @Test
    fun continuousShellHasNoAxialGapsAndRemainsBounded() {
        for (depth in 0..720 step 3) {
            val centers = (0 until DepthEnvironmentPlanner.SHELL_SLOTS).mapNotNull {
                DepthEnvironmentPlanner.shellCenter(it, depth.toFloat())
            }.sortedByDescending { it.y }
            assertTrue(centers.size in 3..5)
            assertTrue(centers.any { kotlin.math.abs(it.y + depth) <= DepthEnvironmentPlanner.SHELL_HEIGHT / 2f })
            centers.zipWithNext().forEach { (upper, lower) ->
                assertEquals(DepthEnvironmentPlanner.SHELL_HEIGHT, upper.y - lower.y, .0001f)
                assertEquals(upper.x, lower.x, 0f)
                assertEquals(upper.z, lower.z, 0f)
            }
        }
    }
    @Test
    fun eachHorizontalRingHasOneBiomeAndIceDoesNotAppearInEarlyCaverns() {
        for (depth in listOf(60f, 76f, 84f, 100f, 156f, 164f)) {
            val placements = CaveTheme.entries.flatMap { theme ->
                (0 until DepthEnvironmentPlanner.SLOTS_PER_THEME).mapNotNull { slot ->
                    DepthEnvironmentPlanner.placement(theme, slot, depth)
                }
            }
            placements.groupBy { (it.position.y / 7.6f).roundToInt() }.values.forEach { ring ->
                assertEquals(6, ring.size)
                assertEquals(1, ring.map { it.theme }.distinct().size)
            }
            if (depth == 60f) assertTrue(placements.all { it.theme == CaveTheme.SEDIMENTARY_CAVERNS })
        }
    }
    @Test
    fun decorativeModulesAreStaggeredInsteadOfRepeatingAnAlignedGrid() {
        val placements = (6 until 12).mapNotNull {
            DepthEnvironmentPlanner.placement(CaveTheme.FROZEN_PERMAFROST, it, 120f)
        }
        assertEquals(6, placements.size)
        assertTrue(placements.map { it.position.y }.distinct().size > 3)
        assertTrue(placements.map { it.scale }.distinct().size > 3)
    }

    @Test
    fun modulePlacementSurvivesPoolSlotReassignment() {
        val before = DepthEnvironmentPlanner.placement(CaveTheme.FROZEN_PERMAFROST, 12, 120f)
        val after = DepthEnvironmentPlanner.placement(CaveTheme.FROZEN_PERMAFROST, 6, 128f)
        assertTrue(before != null)
        assertEquals(before, after)
    }
    @Test
    fun platformMarksReflectMotionAndKeepDangerKinds() {
        val platform = RunPlatform(1, com.picoxr.exploredeeper.motion.MotionVector3(), 1f, 1f,
            CaveTheme.SEDIMENTARY_CAVERNS, movementAmplitude = .8f)
        assertEquals(PlatformKind.MOVING, platform.readabilityKind)
        assertEquals(PlatformKind.CRUMBLING, platform.copy(kind = PlatformKind.CRUMBLING).readabilityKind)
        assertEquals(PlatformKind.BOUNCE, platform.copy(kind = PlatformKind.BOUNCE).readabilityKind)
        assertEquals(PlatformKind.NORMAL, platform.copy(movementAmplitude = 0f).readabilityKind)
    }

    @Test
    fun poolRemainsBoundedThroughoutTheFullCourse() {
        for (depth in 0..720 step 2) {
            val placements = CaveTheme.entries.flatMap { theme ->
                (0 until DepthEnvironmentPlanner.SLOTS_PER_THEME).mapNotNull { slot ->
                    DepthEnvironmentPlanner.placement(theme, slot, depth.toFloat())
                }
            }
            assertTrue(placements.size <= 18)
            assertTrue(placements.isNotEmpty())
            assertEquals(placements.size, placements.map { it.position }.distinct().size)
        }
    }

    @Test
    fun neighborsOverlapAcrossTheBiomeBoundaryWithoutCoincidentTiles() {
        val themes = CaveTheme.entries.flatMap { theme ->
            (0 until DepthEnvironmentPlanner.SLOTS_PER_THEME).mapNotNull { slot ->
                DepthEnvironmentPlanner.placement(theme, slot, 80f)?.theme
            }
        }.toSet()
        assertEquals(setOf(CaveTheme.SEDIMENTARY_CAVERNS, CaveTheme.FROZEN_PERMAFROST), themes)
    }

    @Test
    fun modulesStayOutsideThePlayableShaft() {
        for (depth in 20..720 step 5) {
            CaveTheme.entries.forEach { theme ->
                for (slot in 0 until DepthEnvironmentPlanner.SLOTS_PER_THEME) {
                    val placement = DepthEnvironmentPlanner.placement(theme, slot, depth.toFloat()) ?: continue
                    when (slot % 6) {
                        0 -> assertTrue(placement.position.x + 1.2f * placement.scale.z < ProceduralCourseGenerator.SHAFT_INNER_MIN_X)
                        1 -> assertTrue(placement.position.x - 1.2f * placement.scale.z > ProceduralCourseGenerator.SHAFT_INNER_MAX_X)
                        2, 3 -> assertTrue(placement.position.z < -8f)
                        else -> assertTrue(placement.position.z > 4f)
                    }
                }
            }
        }
    }

    @Test
    fun eachDepthBandKeepsItsOwnIdentity() {
        listOf(30f, 120f, 200f, 300f, 400f, 500f, 600f, 690f)
            .zip(CaveTheme.entries).forEach { (depth, theme) ->
                assertEquals(theme, DepthEnvironmentPlanner.activeTheme(depth))
            }
    }
}
