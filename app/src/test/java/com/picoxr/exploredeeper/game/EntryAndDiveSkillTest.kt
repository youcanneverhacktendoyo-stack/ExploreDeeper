package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.audio.RunAudioEvents
import com.picoxr.exploredeeper.audio.RunSound
import com.picoxr.exploredeeper.motion.MotionVector2
import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class EntryAndDiveSkillTest {
    @Test
    fun comfortModeReachesTheFirstPlatformWithoutPrematureMissDamage() {
        val course = ProceduralCourseGenerator().generate()
        val controller = FallingRunController(platforms = course.platforms, hazards = emptyList(), pickups = emptyList())
        val config = GameSettings(reducedFallSpeed = true).toRunConfig().copy(entryWalkSeconds = 0f, entryCountdownSeconds = 0f)
        controller.update(PlayerInputFrame(jumpPressed = true), .1f, config)
        repeat(30) {
            if (controller.state.safeLandings == 0) controller.update(PlayerInputFrame(), .1f, config)
        }
        assertEquals(1, controller.state.safeLandings)
        assertEquals(3, controller.state.lives)
        assertEquals(0, controller.state.damageHits)
        assertEquals(3.4f, controller.state.maximumDepth, .001f)
    }

    @Test
    fun terminalSpeedStillAllowsTheNextPrimaryLandingAfterASafePlatform() {
        val platforms = listOf(
            RunPlatform(1, MotionVector3(0f, -3.4f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS),
            RunPlatform(2, MotionVector3(0f, -6.8f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS),
        )
        val controller = FallingRunController(platforms = platforms, hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(0f, -5.5f, 0f),
                verticalVelocity = -5.8f, lastLandedPlatformId = 1, maximumDepth = 3.4f,
                inputCommittedSinceLanding = true))
        val config = GameSettings(reducedFallSpeed = true).toRunConfig()
        repeat(3) { controller.update(PlayerInputFrame(), .1f, config) }
        assertEquals(2, controller.state.lastLandedPlatformId)
        assertEquals(3, controller.state.lives)
        assertEquals(6.8f, controller.state.maximumDepth, .001f)
    }

    @Test
    fun comfortModeMissCostsOneLifeOnlyAfterPassingTheNextPlatform() {
        val platform = RunPlatform(1, MotionVector3(0f, -3.4f, 0f), .5f, .5f, CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(platforms = listOf(platform), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(2f, -2.5f, 0f),
                verticalVelocity = -5.8f))
        val config = GameSettings(reducedFallSpeed = true).toRunConfig()
        controller.update(PlayerInputFrame(), .1f, config)
        assertEquals(3, controller.state.lives)
        controller.update(PlayerInputFrame(), .1f, config)
        assertEquals(2, controller.state.lives)
        assertEquals(0f, controller.state.maximumDepth, 0f)
        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
    }

    @Test
    fun countdownUsesTransitionTimeInsteadOfClampedPhysicsTime() {
        val controller = FallingRunController(initialState = FallingRunState(phase = RunPhase.COUNTDOWN))
        repeat(2) { controller.update(PlayerInputFrame(), .016f, FallingRunConfig(), transitionDeltaSeconds = 1f) }
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        controller.update(PlayerInputFrame(), .016f, FallingRunConfig(), transitionDeltaSeconds = 1f)
        assertEquals(RunPhase.FALLING, controller.state.phase)
    }

    @Test
    fun landingBufferCarriesThePlayerWithTheMovingPlatform() {
        val platform = RunPlatform(1, MotionVector3(0f, -3f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS,
            movementAmplitude = .8f, movementSpeed = .3f)
        val controller = FallingRunController(platforms = listOf(platform), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.LANDING_BUFFER, position = platform.baseCenter,
                lastLandedPlatformId = 1))
        controller.update(PlayerInputFrame(), .1f, FallingRunConfig())
        assertEquals(platform.centerAt(.1f).x, controller.state.position.x, .0001f)
    }

    private fun course() = (1..14).map { index ->
        RunPlatform(index, MotionVector3(0f, -index * 3.4f, 0f), .9f, .9f, CaveTheme.SEDIMENTARY_CAVERNS)
    }

    @Test
    fun entryWalkIsContinuousAndTheCoverSupportsPlayerForThreeSeconds() {
        val controller = FallingRunController()
        val config = FallingRunConfig()
        val start = controller.update(PlayerInputFrame(jumpPressed = true), .016f, config)
        assertEquals(RunPhase.ENTERING, start.phase)
        assertEquals(MotionVector3(), start.position)
        repeat(5) { controller.update(PlayerInputFrame(), .1f, config) }
        assertTrue(controller.state.position.x < 0f)
        assertTrue(controller.state.position.x > FallingRunController.RUN_ENTRY_POSITION.x)
        // Walk now takes 1.35 s: 0.5 s elapsed above, nine more 0.1 s ticks (1.4 s total) complete it.
        repeat(9) { controller.update(PlayerInputFrame(), .1f, config) }
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertEquals(FallingRunController.RUN_ENTRY_POSITION, controller.state.position)
        repeat(29) { controller.update(PlayerInputFrame(moveStick = MotionVector2(1f, 1f), jumpPressed = true), .1f, config) }
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertEquals(0f, controller.state.position.y, 0f)
        assertEquals(0, controller.state.score)
        controller.update(PlayerInputFrame(), .1f, config)
        assertEquals(RunPhase.FALLING, controller.state.phase)
        assertTrue(controller.state.verticalVelocity < 0f)
    }

    @Test
    fun entryWalkDurationMatchesTheRunClipPace() {
        val config = FallingRunConfig()
        val entry = FallingRunController.RUN_ENTRY_POSITION
        val distance = sqrt(entry.x * entry.x + entry.z * entry.z)
        // 2.71 m lobby walk averaged over entryWalkSeconds must track the authored 2.0 m/s RUN clip.
        assertEquals(2.0f, distance / config.entryWalkSeconds, .02f)

        val controller = FallingRunController()
        controller.update(PlayerInputFrame(jumpPressed = true), .016f, config)
        repeat(13) { controller.update(PlayerInputFrame(), .1f, config) }
        assertEquals(RunPhase.ENTERING, controller.state.phase)
        controller.update(PlayerInputFrame(), .1f, config)
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertEquals(FallingRunController.RUN_ENTRY_POSITION, controller.state.position)
    }

    @Test
    fun entryWalkTrapezoidHoldsAConstantPaceMiddleAndExactEndpoints() {
        val config = FallingRunConfig()
        val entry = FallingRunController.RUN_ENTRY_POSITION
        val distance = sqrt(entry.x * entry.x + entry.z * entry.z)
        val controller = FallingRunController()
        controller.update(PlayerInputFrame(jumpPressed = true), .016f, config)

        // Jump to exact fractions via transition time: f = 0.3, 0.5, 0.7 all sit in the plateau.
        val atThird = controller.let {
            it.update(PlayerInputFrame(), .405f, config, transitionDeltaSeconds = .405f)
            it.state.position
        }
        val atHalf = controller.let {
            it.update(PlayerInputFrame(), .27f, config, transitionDeltaSeconds = .27f)
            assertEquals(RunPhase.ENTERING, controller.state.phase)
            it.state.position
        }
        val atSevenTenths = controller.let {
            it.update(PlayerInputFrame(), .27f, config, transitionDeltaSeconds = .27f)
            it.state.position
        }
        // Symmetric profile: the midpoint is exactly half way.
        assertEquals(entry.x * .5f, atHalf.x, 1e-6f)
        assertEquals(entry.z * .5f, atHalf.z, 1e-6f)
        // Plateau pace is constant: equal time spans cover equal distances.
        val spanA = sqrt((atHalf.x - atThird.x).let { d -> d * d } + (atHalf.z - atThird.z).let { d -> d * d })
        val spanB = sqrt((atSevenTenths.x - atHalf.x).let { d -> d * d } + (atSevenTenths.z - atHalf.z).let { d -> d * d })
        assertEquals(spanA, spanB, 1e-5f)
        val plateauSpeed = (spanA + spanB) / .54f
        val expectedPlateau = distance / (config.entryWalkSeconds * (1f - FallingRunController.ENTRY_RAMP_FRACTION))
        assertEquals(expectedPlateau, plateauSpeed, .01f)
        assertTrue(plateauSpeed < 2.5f)

        // Fine-grained walk is strictly monotonic and ends exactly on the entry position.
        // 28 ticks (1.4 s) clears the 1.35 s walk despite float32 tick accumulation; COUNTDOWN holds position.
        val monotonic = FallingRunController()
        monotonic.update(PlayerInputFrame(jumpPressed = true), .016f, config)
        var previous = 0f
        repeat(28) {
            monotonic.update(PlayerInputFrame(), .05f, config)
            val travelled = sqrt(
                monotonic.state.position.x.let { it * it } + monotonic.state.position.z.let { it * it },
            )
            if (monotonic.state.phase == RunPhase.ENTERING) assertTrue(travelled > previous)
            previous = travelled
        }
        assertEquals(RunPhase.COUNTDOWN, monotonic.state.phase)
        assertEquals(entry, monotonic.state.position)
    }

    @Test
    fun countdownUiAndVoiceAdvanceOncePerDigitThenFracture() {
        val events = RunAudioEvents()
        val bridge = RunUiBridge(object : BestDepthStore {
            override fun readDepth() = 0
            override fun readScore() = 0
            override fun saveIfHigher(depthMeters: Int, score: Int) = depthMeters to score
        })
        val config = FallingRunConfig()
        events.update(FallingRunState())
        for ((seconds, digit, sound) in listOf(Triple(0f, 3, RunSound.COUNT_THREE),
            Triple(1f, 2, RunSound.COUNT_TWO), Triple(2f, 1, RunSound.COUNT_ONE))) {
            val state = FallingRunState(phase = RunPhase.COUNTDOWN, phaseSeconds = seconds)
            bridge.publish(state, config)
            assertEquals(digit, bridge.state.value.countdown)
            assertEquals(listOf(sound), events.update(state))
            assertTrue(events.update(state).isEmpty())
        }
        assertEquals(listOf(RunSound.COVER_BREAK), events.update(FallingRunState(phase = RunPhase.FALLING)))
    }

    @Test
    fun rocketConsumesThreeEnergyButOnlyBanksDepthAtItsTargetLanding() {
        val platforms = course()
        val controller = FallingRunController(platforms = platforms, hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, diveEnergy = 3))
        val config = FallingRunConfig()
        val launched = controller.update(PlayerInputFrame(abilityPressed = true), .1f, config)
        assertEquals(0, launched.diveEnergy)
        assertEquals(1, launched.skillsUsed)
        assertEquals(8, launched.diveTargetPlatformId)
        assertEquals(0f, launched.maximumDepth, 0f)
        repeat(45) {
            if (controller.state.safeLandings == 0) controller.update(PlayerInputFrame(), .1f, config)
        }
        assertEquals(1, controller.state.safeLandings)
        assertEquals(8, controller.state.lastLandedPlatformId)
        assertEquals(27.2f, controller.state.maximumDepth, .001f)
        assertEquals(3, controller.state.lives)
        assertEquals(null, controller.state.diveTargetPlatformId)
    }

    @Test
    fun layerSkipUsesTheFourthPlatformAndHeldGripCannotRetrigger() {
        val controller = FallingRunController(platforms = course(), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, diveEnergy = 9))
        val config = FallingRunConfig(diveSkill = DiveSkill.LAYER_SKIP)
        controller.update(PlayerInputFrame(abilityPressed = true), .1f, config)
        assertEquals(4, controller.state.diveTargetPlatformId)
        repeat(15) { controller.update(PlayerInputFrame(abilityPressed = true), .1f, config) }
        assertEquals(1, controller.state.skillsUsed)
        assertEquals(6, controller.state.diveEnergy)
        assertTrue(controller.state.maximumDepth >= 13.6f)
    }

    @Test
    fun unavailableTargetAndInsufficientEnergyDoNotConsumeCharges() {
        val controller = FallingRunController(platforms = course().take(2), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, diveEnergy = 3))
        controller.update(PlayerInputFrame(abilityPressed = true), .1f, FallingRunConfig())
        assertEquals(3, controller.state.diveEnergy)
        assertEquals(0, controller.state.skillsUsed)
        assertEquals(null, controller.state.diveTargetPlatformId)
    }

    @Test
    fun sweptPickupCollisionCollectsAnEnergyCellCrossedBetweenFrames() {
        val controller = FallingRunController(platforms = emptyList(), hazards = emptyList(),
            pickups = listOf(RunPickup(100, PickupKind.ENERGY_CELL, MotionVector3(0f, -.4f, 0f), .12f)),
            initialState = FallingRunState(phase = RunPhase.FALLING, verticalVelocity = -8f))
        controller.update(PlayerInputFrame(), .1f, FallingRunConfig())
        assertEquals(1, controller.state.diveEnergy)
        assertEquals(setOf(100), controller.state.collectedPickupIds)
        controller.update(PlayerInputFrame(), .1f, FallingRunConfig())
        assertEquals(1, controller.state.diveEnergy)
    }

    @Test
    fun generatedEnergyCellsSitOnStationaryPlatformsAndTheFirstLandingMatchesTheWell() {
        val generated = ProceduralCourseGenerator().generate()
        assertEquals(FallingRunController.RUN_ENTRY_POSITION,
            generated.platforms.first { it.id == 1 }.baseCenter.copy(y = 0f))
        val cells = generated.pickups.filter { it.kind == PickupKind.ENERGY_CELL }
        assertTrue(cells.size > 50)
        cells.forEach { cell ->
            val platform = generated.platforms.first { it.id == cell.id - 200_000 }
            assertEquals(platform.baseCenter.x, cell.center.x, 0f)
            assertEquals(platform.baseCenter.y + .32f, cell.center.y, 0f)
            assertEquals(0f, platform.movementAmplitude, 0f)
        }
    }
}
