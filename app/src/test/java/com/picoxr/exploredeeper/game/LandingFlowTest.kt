package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LandingFlowTest {
    @Test
    fun movingDeckPreviewAccountsForWhereTheDeckWillBeAtContact() {
        val hold = FallingRunState(phase = RunPhase.LANDING_BUFFER, position = MotionVector3(y = -10.2f),
            lastLandedPlatformId = 3, awaitingDrop = true)
        val deck = RunPlatform(4, hold.position.copy(y = -13.6f), .45f, .75f, CaveTheme.SEDIMENTARY_CAVERNS,
            movementAmplitude = 1f, movementSpeed = .75f)
        val now = checkNotNull(LandingPreview.from(hold, deck, FallingRunConfig()))
        assertEquals(136, now.depthDecimeters)
        assertEquals(34, now.gapDecimeters)
        assertTrue(now.moving)
        assertEquals(LandingPreview.Alignment.STEER, now.alignment)
        val returning = hold.copy(elapsedSeconds = 1.9f)
        assertEquals(LandingPreview.Alignment.ALIGNED,
            checkNotNull(LandingPreview.from(returning, deck, FallingRunConfig())).alignment)
    }

    @Test
    fun fallAfterCrumbleReturnsToAnIntactDeckWithoutScoringAgain() {
        val safe = RunPlatform(12, MotionVector3(y = -40.8f), .9f, .9f, CaveTheme.SEDIMENTARY_CAVERNS)
        val crumble = safe.copy(id = 13, baseCenter = safe.baseCenter.copy(y = -44.2f), kind = PlatformKind.CRUMBLING)
        val follow = safe.copy(id = 14, baseCenter = safe.baseCenter.copy(x = 3f, y = -47.6f))
        val controller = FallingRunController(platforms = listOf(safe, crumble, follow), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.LANDING_BUFFER, position = crumble.baseCenter,
                phaseSeconds = .5f, lastLandedPlatformId = crumble.id, lastIntactCheckpointId = safe.id,
                safeLandings = 2, maximumDepth = 44.2f, score = 490, bonusScore = 50))
        val config = FallingRunConfig()
        repeat(110) { controller.update(PlayerInputFrame(), .025f, config) }
        assertTrue(crumble.id in controller.state.brokenPlatformIds)
        assertEquals(safe.id, controller.state.lastLandedPlatformId)
        assertEquals(2, controller.state.lives)
        assertEquals(2, controller.state.safeLandings)
        assertEquals(490, controller.state.score)
        assertTrue(controller.state.awaitingDrop)
        assertEquals(follow.id, controller.nextLanding(controller.state)?.id)
    }

    @Test
    fun firstThreeDecksWaitForPlayerAndAreReachableWithoutJoystick() {
        val run = FallingRunController()
        val config = FallingRunConfig(entryWalkSeconds = 0f, entryCountdownSeconds = 0f)
        val input = PlayerInputFrame()
        run.update(input, .016f, config, startRequested = true)
        for (id in 1..3) {
            repeat(120) { run.update(input, .025f, config) }
            val landed = run.state
            assertEquals(id, landed.lastLandedPlatformId)
            assertEquals(RunPhase.LANDING_BUFFER, landed.phase)
            assertTrue(landed.awaitingDrop)
            assertTrue(landed.landingImpactSpeed > 2f)
            assertEquals(0, landed.damageHits)
            if (id < 3) {
                run.update(input, .025f, config, startRequested = true)
                assertEquals(RunPhase.FALLING, run.state.phase)
            }
        }
    }

    @Test
    fun losingFootingConsumesOneLifeAndHoldsTheCheckpoint() {
        val course = ProceduralCourseGenerator().generate()
        val safe = course.platforms.first()
        val controller = FallingRunController(
            generatedCourse = course, hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(
                phase = RunPhase.FALLING, position = safe.baseCenter.copy(x = 2.55f, y = -7.03f),
                verticalVelocity = -8f, lastLandedPlatformId = safe.id, safeLandings = 1,
                maximumDepth = 3.4f,
            ),
        )
        val config = FallingRunConfig()
        repeat(360) { controller.update(PlayerInputFrame(), .025f, config) }
        assertEquals(2, controller.state.lives)
        assertEquals(1, controller.state.damageHits)
        assertEquals(1, controller.state.safeLandings)
        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
        assertTrue(controller.state.awaitingDrop)
    }
}
