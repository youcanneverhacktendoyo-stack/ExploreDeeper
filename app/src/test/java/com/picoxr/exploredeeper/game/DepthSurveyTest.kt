package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DepthSurveyTest {
    @Test
    fun continuousSurveyAdvancesAcrossEveryBoundaryWithoutChangingTheRun() {
        val route = DepthSurvey()
        route.descend()
        var depth = 0f
        val checked = mutableSetOf<Float>()
        repeat(1100) {
            val next = requireNotNull(route.frame(.1f, 0f))
            assertTrue(next in depth..(depth + .801f))
            GeologicalPassage.boundaries.filterTo(checked) { it in depth..next }
            depth = next
        }
        assertEquals(GeologicalPassage.boundaries.toSet(), checked)
        assertEquals(720f, depth, .001f)
        assertFalse(route.state.value.descending)
        route.exit()
        assertNull(route.frame(.1f, 3.4f))
    }

    @Test
    fun surveyCanPauseOrInspectDeepRockWithoutStartingADescent() {
        val route = DepthSurvey()
        route.inspect(661f)
        assertEquals(661f, route.frame(.016f, 0f)!!, .0001f)
        route.descend()
        assertTrue(route.frame(.09f, 0f)!! > 661f)
        route.pause()
        val paused = route.frame(.1f, 0f)
        assertEquals(paused, route.frame(.1f, 0f))
    }

    @Test
    fun continuousSurveySlowsAtTheIcefallWithoutReturningToPractice() {
        val route = DepthSurvey()
        route.descend()
        var depth = 0f
        var stepsAtIce = 0
        var stepsBeforeIce = 0
        while (depth < 88f) {
            val next = requireNotNull(route.frame(.1f, 3.4f))
            assertTrue(next > depth)
            if (next in 78f..88f) stepsAtIce++
            if (next in 50f..60f) stepsBeforeIce++
            depth = next
        }
        assertTrue(stepsAtIce >= stepsBeforeIce + 5)
        assertTrue(route.state.value.descending)
    }

    @Test
    fun surveyLanePassesBesidePlatformsAndEasesToTheTerminalView() {
        val route = DepthSurvey()
        var previous = route.positionAt(0f)
        for (step in 1..2880) {
            val depth = step * .25f
            val pose = route.positionAt(depth)
            assertTrue(hypot(pose.x - previous.x, pose.z - previous.z) < .07f)
            if (depth >= 35f) {
                assertTrue(pose.x > ProceduralCourseGenerator.SHAFT_INNER_MAX_X + .20f)
            }
            assertEquals(pose, ShaftBoundary.confine(pose, .25f, false))
            previous = pose
        }
        assertTrue(previous.z < route.positionAt(710f).z - 1.7f)
    }

    @Test
    fun everyContactMixesBothNeighboringRocksWithoutAJump() {
        GeologicalPassage.boundaries.forEachIndexed { i, depth ->
            val c = GeologicalPassage.at(depth)
            assertEquals(CaveTheme.entries[i], c.upper)
            assertEquals(CaveTheme.entries[i+1], c.lower)
            assertEquals(.5f, c.fraction, 1e-6f)
            for (side in listOf(-1f, 1f)) {
                val edge = depth + side * GeologicalPassage.halfWidths[i]
                val a = GeologicalPassage.at(edge-.02f)
                val b = GeologicalPassage.at(edge+.02f)
                CaveTheme.entries.forEach { assertEquals(a.weight(it), b.weight(it), .00001f) }
            }
        }
    }

    @Test
    fun fallSpeedLimitDoesNotSnapAtBasaltContact() {
        val config = FallingRunConfig()
        val above = config.withDepth(249.99f).maximumFallSpeed
        val below = config.withDepth(250.01f).maximumFallSpeed
        assertEquals(above, below, .001f)
        assertEquals(8.3f, config.withDepth(250f).maximumFallSpeed, .001f)
    }

    @Test
    fun unlimitedPracticeMissesStillRespawnWithoutReducingLives() {
        val state = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(y = -20f), verticalVelocity = -8f)
        val normal = FallingRunController(platforms = emptyList(), hazards = emptyList(), initialState = state)
        val practice = FallingRunController(platforms = emptyList(), hazards = emptyList(), initialState = state)
        normal.update(PlayerInputFrame(), .1f, FallingRunConfig())
        practice.update(PlayerInputFrame(), .1f, FallingRunConfig(testingUnlimitedLives = true))
        assertEquals(2, normal.state.lives)
        assertEquals(3, practice.state.lives)
        assertEquals(RunPhase.LANDING_BUFFER, practice.state.phase)
        assertEquals(1, practice.state.damageHits)
        assertEquals(0, practice.state.score)
    }

    @Test
    fun missingLastDeckHitsTheRoomFloorWithoutBankingTheCore() {
        val x = FallingRunController.RUN_ENTRY_POSITION.x
        val lastSafe = RunPlatform(200, MotionVector3(x, -716.6f, -2.15f), .7f, .7f, CaveTheme.INFINITE_ABYSS)
        val core = lastSafe.copy(id = 201, baseCenter = MotionVector3(x, -720f, -2.15f), halfWidth = 1.7f, halfDepth = 1.7f)
        val overFloor = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(x+3.25f,-720.03f,-2.15f),
            verticalVelocity = -2f, lastLandedPlatformId = lastSafe.id, maximumDepth = 716.6f)
        val run = FallingRunController(platforms = listOf(lastSafe, core), hazards = emptyList(),
            pickups = emptyList(), initialState = overFloor)
        run.update(PlayerInputFrame(), .05f, FallingRunConfig())
        assertEquals(2, run.state.lives)
        assertEquals(RunPhase.LANDING_BUFFER, run.state.phase)
        assertEquals(lastSafe.id, run.state.lastLandedPlatformId)
        assertEquals(overFloor.maximumDepth, run.state.maximumDepth, 0f)
    }

    @Test
    fun landingOnTheLastDeckCompletesAndBanks720Meters() {
        val core = ProceduralCourseGenerator().generate().platforms.last()
        val run = FallingRunController(platforms = listOf(core), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, maximumDepth = 716.6f,
                position = core.baseCenter.copy(y = -719.91f), verticalVelocity = -3f,
                inputCommittedSinceLanding = true))
        run.update(PlayerInputFrame(), .05f, FallingRunConfig())
        assertEquals(RunPhase.COMPLETE, run.state.phase)
        assertEquals(720f, run.state.maximumDepth, 0f)
        assertEquals(core.id, run.state.lastLandedPlatformId)
        assertTrue(run.state.score > 0)
    }
}
