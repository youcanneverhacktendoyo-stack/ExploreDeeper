package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector2
import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FallingRunControllerTest {
    @Test
    fun requiresPlayerActionBeforeFalling() {
        val controller = FallingRunController()

        controller.update(PlayerInputFrame(), 0.1f, FallingRunConfig())
        assertEquals(RunPhase.READY, controller.state.phase)

        controller.update(PlayerInputFrame(jumpPressed = true), 0.1f, FallingRunConfig())
        assertEquals(RunPhase.ENTERING, controller.state.phase)
    }

    @Test
    fun lobbyIsWalkableAndTheHudStillStartsAtTheActualWell() {
        val controller = FallingRunController()
        val config = FallingRunConfig()
        val steer = PlayerInputFrame(moveStick = MotionVector2(.42f, 1f))
        repeat(60) { controller.update(steer, .1f, config) }
        assertEquals(RunPhase.READY, controller.state.phase)
        assertEquals(0f, controller.state.elapsedSeconds, 0f)
        assertEquals(0f, controller.state.position.y, 0f)
        assertTrue(EntranceCave.horizontalDistance(controller.state.position) <=
            EntranceCave.ROAM_RADIUS - config.playerCollisionRadius + .001f)
        assertFalse(EntranceCave.onWell(controller.state.position))

        controller.update(PlayerInputFrame(), .1f, config, startRequested = true)
        repeat(15) { controller.update(PlayerInputFrame(), .1f, config) }
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertEquals(FallingRunController.RUN_ENTRY_POSITION, controller.state.position)
    }

    @Test
    fun highSpeedMovementAndDashStopAtCaveWall() {
        val previous = RunPlatform(11, MotionVector3(3f, -39f, ShaftBoundary.CENTER_Z),
            1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(platforms = listOf(previous), hazards = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING,
                position = MotionVector3(4.2f, -40f, ShaftBoundary.CENTER_Z),
                lastLandedPlatformId = previous.id, airDashCharges = 1))
        controller.update(PlayerInputFrame(moveStick = MotionVector2(1f, 0f), abilityPressed = true),
            .09f, FallingRunConfig(horizontalSpeed = 30f))
        assertEquals(ShaftBoundary.CENTER_X + ShaftBoundary.RADIUS_X - 1.03f,
            controller.state.position.x, .001f)
        assertEquals(ShaftBoundary.CENTER_Z, controller.state.position.z, .001f)
        assertEquals(3, controller.state.lives)
    }

    @Test
    fun finalLandingCompletesRunAndStopsDescent() {
        val course = ProceduralCourseGenerator().generate()
        val terminal = course.platforms.last()
        assertEquals(-720f, terminal.baseCenter.y, 0f)
        val controller = FallingRunController(generatedCourse = course, initialState = FallingRunState(
            phase = RunPhase.FALLING, position = terminal.baseCenter.copy(y = -719.7f), verticalVelocity = -7f,
        ))
        controller.update(PlayerInputFrame(), .09f, FallingRunConfig())
        assertEquals(RunPhase.COMPLETE, controller.state.phase)
        assertEquals(720f, controller.state.maximumDepth, 0f)
        repeat(40) { controller.update(PlayerInputFrame(moveStick = MotionVector2(0f, 1f)), .1f, FallingRunConfig()) }
        assertEquals(terminal.baseCenter, controller.state.position)
        assertEquals(3, controller.state.lives)
    }

    @Test
    fun landsOnReachablePlatformAndBuildsCombo() {
        val platform = RunPlatform(1, MotionVector3(0f, -1f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(platforms = listOf(platform), hazards = emptyList())
        val config = FallingRunConfig(initialFallSpeed = 2f, gravity = 8f, entryWalkSeconds = 0f, entryCountdownSeconds = 0f)
        controller.update(PlayerInputFrame(jumpPressed = true), 0.016f, config)

        repeat(20) {
            if (controller.state.phase != RunPhase.LANDING_BUFFER) {
                controller.update(PlayerInputFrame(), 0.05f, config)
            }
        }

        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
        assertEquals(1, controller.state.combo)
        assertEquals(1, controller.state.lastLandedPlatformId)
        assertTrue(controller.state.lastLandingWasCentered)
        // Every stable deck is a rest stop: the player holds until an explicit drop.
        repeat(7) { controller.update(PlayerInputFrame(), 0.05f, config) }
        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
        controller.update(PlayerInputFrame(), 0.05f, config, startRequested = true)
        assertEquals(RunPhase.FALLING, controller.state.phase)
    }

    @Test
    fun platformEdgeToleranceMakesNearMissLand() {
        val platform = RunPlatform(1, MotionVector3(0f, -1f, 0f), 0.5f, 0.5f, CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(
            platforms = listOf(platform),
            hazards = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(0.58f, -0.9f, 0f), verticalVelocity = -3f),
        )

        controller.update(PlayerInputFrame(), 0.05f, FallingRunConfig(landingTolerance = 0.1f))

        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
    }

    @Test
    fun missingPlatformsCostsLivesAndNeverBanksFreeFallDepth() {
        val controller = FallingRunController(
            platforms = emptyList(),
            hazards = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(2f, 0f, 0f), verticalVelocity = -2f),
        )
        val config = FallingRunConfig()

        repeat(160) {
            if (controller.state.phase != RunPhase.FAILED) {
                controller.update(PlayerInputFrame(), 0.1f, config, startRequested = controller.state.awaitingDrop)
            }
        }
        assertEquals(RunPhase.FAILED, controller.state.phase)
        assertEquals(0f, controller.state.maximumDepth, 0f)
        assertEquals(0, controller.state.score)
        assertEquals(3, controller.state.damageHits)
        assertFalse(controller.state.canRetry(config))

        repeat(20) { controller.update(PlayerInputFrame(), 0.1f, config) }
        assertTrue(controller.state.canRetry(config))
        controller.update(PlayerInputFrame(jumpPressed = true), 0.016f, config)
        assertEquals(RunPhase.COUNTDOWN, controller.state.phase)
        assertEquals(0f, controller.state.maximumDepth, 0f)
    }

    @Test
    fun longCourseRescuesAndHoldsAtLastSafePlatform() {
        val course = ProceduralCourseGenerator(maxDepthMeters = 720).generate(9)
        val safe = course.platforms.first()
        val controller = FallingRunController(
            generatedCourse = course,
            initialState = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(3.1f, -6.95f, -2.15f),
                verticalVelocity = -8f, lastLandedPlatformId = safe.id, maximumDepth = 3.4f),
        )
        repeat(160) {
            if (controller.state.phase != RunPhase.FAILED) {
                controller.update(PlayerInputFrame(), 0.1f, FallingRunConfig(maximumMissDistance = 14f))
            }
        }
        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
        assertTrue(controller.state.awaitingDrop)
        assertEquals(2, controller.state.lives)
        assertEquals(3.4f, controller.state.maximumDepth, 0f)
    }

    @Test
    fun horizontalAirControlCanReachOffsetRoute() {
        val controller = FallingRunController(
            platforms = emptyList(),
            hazards = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, verticalVelocity = -1f),
        )

        controller.update(
            PlayerInputFrame(moveStick = MotionVector2(1f, 0f)),
            0.1f,
            FallingRunConfig(horizontalSpeed = 2f, stickDeadZone = 0f),
        )

        assertEquals(0.2f, controller.state.position.x, 0.0001f)
    }

    @Test
    fun bouncePlatformImmediatelyLaunchesPlayerUpward() {
        val platform = RunPlatform(1, MotionVector3(0f, -1f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS, PlatformKind.BOUNCE)
        val controller = FallingRunController(
            platforms = listOf(platform),
            hazards = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(0f, -0.9f, 0f), verticalVelocity = -3f),
        )

        controller.update(PlayerInputFrame(), 0.05f, FallingRunConfig(bounceSpeed = 4f))

        assertEquals(RunPhase.FALLING, controller.state.phase)
        assertEquals(4f, controller.state.verticalVelocity, 0f)
    }

    @Test
    fun crumblingPlatformBreaksAfterItsHoldWindow() {
        val platform = RunPlatform(7, MotionVector3(0f, -1f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS, PlatformKind.CRUMBLING)
        val controller = FallingRunController(
            platforms = listOf(platform),
            hazards = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(0f, -0.9f, 0f), verticalVelocity = -3f),
        )
        val config = FallingRunConfig(crumbleHoldSeconds = 0.2f)

        controller.update(PlayerInputFrame(), 0.05f, config)
        repeat(4) { controller.update(PlayerInputFrame(), 0.05f, config) }

        assertEquals(RunPhase.FALLING, controller.state.phase)
        assertTrue(7 in controller.state.brokenPlatformIds)
    }

    @Test
    fun activeHazardsDamageOnceDuringInvulnerability() {
        val hazard = RunHazard(9, HazardKind.SPIKES, MotionVector3(), MotionVector3(1f, 1f, 1f), CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(
            platforms = emptyList(),
            hazards = listOf(hazard),
            initialState = FallingRunState(phase = RunPhase.FALLING),
        )
        val config = FallingRunConfig(gravity = 0f, initialFallSpeed = 0f)

        controller.update(PlayerInputFrame(), 0.05f, config)
        controller.update(PlayerInputFrame(), 0.05f, config)

        assertEquals(2, controller.state.lives)
        assertEquals(9, controller.state.lastHazardId)
        assertTrue(controller.state.invulnerabilitySeconds > 0f)
    }

    @Test
    fun thirdHazardHitEndsRun() {
        val hazard = RunHazard(9, HazardKind.SPIKES, MotionVector3(), MotionVector3(1f, 1f, 1f), CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(
            platforms = emptyList(),
            hazards = listOf(hazard),
            initialState = FallingRunState(phase = RunPhase.FALLING, lives = 1),
        )

        controller.update(PlayerInputFrame(), 0.05f, FallingRunConfig(gravity = 0f, initialFallSpeed = 0f))

        assertEquals(0, controller.state.lives)
        assertEquals(RunPhase.FAILED, controller.state.phase)
    }

    @Test
    fun shieldPickupAbsorbsNextHazardHit() {
        val pickup = RunPickup(1, PickupKind.SHIELD, MotionVector3())
        val hazard = RunHazard(
            2,
            HazardKind.FLAME,
            MotionVector3(),
            MotionVector3(1f, 1f, 1f),
            CaveTheme.SEDIMENTARY_CAVERNS,
            cycleSeconds = 2f,
            activeSeconds = 1f,
            warningSeconds = 0.1f,
        )
        val controller = FallingRunController(
            platforms = emptyList(),
            hazards = listOf(hazard),
            pickups = listOf(pickup),
            initialState = FallingRunState(phase = RunPhase.FALLING),
        )
        val config = FallingRunConfig(gravity = 0f, initialFallSpeed = 0f)

        controller.update(PlayerInputFrame(), 0.05f, config)

        assertEquals(3, controller.state.lives)
        assertEquals(1, controller.state.shieldCharges)
        controller.update(PlayerInputFrame(), 0.1f, config)
        assertEquals(3, controller.state.lives)
        assertEquals(0, controller.state.shieldCharges)
    }

    @Test
    fun timeSlowPickupActivatesTimedEffect() {
        val controller = FallingRunController(
            platforms = emptyList(),
            hazards = emptyList(),
            pickups = listOf(RunPickup(1, PickupKind.TIME_SLOW, MotionVector3())),
            initialState = FallingRunState(phase = RunPhase.FALLING),
        )

        controller.update(PlayerInputFrame(), 0.05f, FallingRunConfig(gravity = 0f))

        assertTrue(controller.state.timeSlowSeconds > 0f)
        assertTrue(1 in controller.state.collectedPickupIds)
    }

    @Test
    fun gripConsumesAirDashInStickDirection() {
        val controller = FallingRunController(
            platforms = emptyList(),
            hazards = emptyList(),
            pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, airDashCharges = 1),
        )

        controller.update(
            PlayerInputFrame(moveStick = MotionVector2(1f, 0f), abilityPressed = true),
            0.1f,
            FallingRunConfig(gravity = 0f, horizontalSpeed = 2f, stickDeadZone = 0f, airDashMeters = 1.2f),
        )

        assertEquals(1.4f, controller.state.position.x, 0.0001f)
        assertEquals(0, controller.state.airDashCharges)
    }

    @Test
    fun landingScoreIncludesComboAndCenterBonus() {
        val platform = RunPlatform(1, MotionVector3(0f, -1f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(
            platforms = listOf(platform),
            hazards = emptyList(),
            pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(0f, -0.9f, 0f), verticalVelocity = -3f),
        )

        controller.update(PlayerInputFrame(), 0.05f, FallingRunConfig(centerLandingBonus = 75, landingComboPoints = 25))

        assertEquals(110, controller.state.score)
        assertEquals(100, controller.state.bonusScore)
        assertEquals(1, controller.state.highestCombo)
        assertEquals(1, controller.state.safeLandings)
    }

    @Test
    fun scoreAddsDepthAndBonusesWithoutLosingEither() {
        val platform = RunPlatform(1, MotionVector3(0f, -2f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(
            platforms = listOf(platform),
            hazards = emptyList(),
            pickups = listOf(RunPickup(2, PickupKind.SHIELD, MotionVector3(0f, -2f, 0f))),
            initialState = FallingRunState(
                phase = RunPhase.FALLING,
                position = MotionVector3(0f, -1.9f, 0f),
                verticalVelocity = -3f,
            ),
        )

        controller.update(
            PlayerInputFrame(),
            0.05f,
            FallingRunConfig(centerLandingBonus = 75, landingComboPoints = 25, pickupPoints = 100),
        )

        assertEquals(200, controller.state.bonusScore)
        assertEquals(220, controller.state.score)
        assertEquals(1, controller.state.collectedPickupIds.size)
    }

    @Test
    fun safetyRopeReturnsPlayerToLastValidPlatformOnce() {
        val platform = RunPlatform(1, MotionVector3(0f, -1f, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(
            platforms = listOf(platform), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(
                phase = RunPhase.FALLING, position = MotionVector3(0f, -16f, 0f), verticalVelocity = -3f,
                lastLandedPlatformId = 1, safetyRopeCharges = 1,
            ),
        )
        controller.update(PlayerInputFrame(), 0.05f, FallingRunConfig())
        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
        assertEquals(0, controller.state.safetyRopeCharges)
        assertEquals(-0.88f, controller.state.position.y, 0.001f)
    }

    @Test
    fun terminalVelocityMissCostsOneLifeAndRespawnsAtLastSafePlatform() {
        val platform = RunPlatform(1, MotionVector3(0f, -4f, 0f), 0.5f, 0.5f, CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(
            platforms = listOf(platform), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(
                phase = RunPhase.FALLING, position = MotionVector3(2f, -7f, 0f),
                verticalVelocity = -8f, lastLandedPlatformId = 1, maximumDepth = 4f,
            ),
        )

        controller.update(PlayerInputFrame(), 0.05f, FallingRunConfig(maximumFallSpeed = 8f))

        assertEquals(2, controller.state.lives)
        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
        assertEquals(-3.88f, controller.state.position.y, 0.001f)
        assertEquals(4f, controller.state.maximumDepth, 0f)
    }

    @Test
    fun movingPlatformReflectsAtBothTravelBounds() {
        val platform = RunPlatform(1, MotionVector3(), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS, movementAmplitude = 1f, movementSpeed = 1f)

        assertEquals(0f, platform.centerAt(0f).x, 0.001f)
        assertEquals(1f, platform.centerAt(1f).x, 0.001f)
        assertEquals(-1f, platform.centerAt(3f).x, 0.001f)
        assertEquals(1f, platform.horizontalDirectionAt(0f), 0f)
        assertEquals(-1f, platform.horizontalDirectionAt(2f), 0f)
    }

    @Test
    fun slowMovingPlatformCompletesAFullLaneBeforeReversing() {
        val platform = RunPlatform(1, MotionVector3(), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS, movementAmplitude = 1.2f, movementSpeed = 0.4f)

        assertEquals(0f, platform.centerAt(0f).x, 0.001f)
        assertEquals(1.2f, platform.centerAt(3f).x, 0.001f)
        assertEquals(0f, platform.centerAt(6f).x, 0.001f)
        assertEquals(-1.2f, platform.centerAt(9f).x, 0.001f)
    }

    @Test
    fun hazardWarningOnlyRaisedByHazardsNearThePlayer() {
        val farHazard = RunHazard(
            1, HazardKind.FLAME, MotionVector3(100f, -60f, 0f),
            MotionVector3(1f, 1f, 1f), CaveTheme.SEDIMENTARY_CAVERNS,
        )
        val nearHazard = farHazard.copy(id = 2, baseCenter = MotionVector3(0f, -3f, 0f))
        val controller = FallingRunController(
            platforms = emptyList(),
            hazards = listOf(farHazard.copy(baseCenter = MotionVector3(0f, -60f, 0f)),
                farHazard.copy(baseCenter = MotionVector3(5f, -3f, 0f)),
                farHazard.copy(baseCenter = MotionVector3(0f, 3f, 0f))),
            initialState = FallingRunState(phase = RunPhase.FALLING),
        )
        controller.update(PlayerInputFrame(), 0.05f, FallingRunConfig(gravity = 0f, initialFallSpeed = 0f))
        assertFalse(controller.state.warningActive)

        val nearby = FallingRunController(
            platforms = emptyList(),
            hazards = listOf(nearHazard),
            initialState = FallingRunState(phase = RunPhase.FALLING),
        )
        nearby.update(PlayerInputFrame(), 0.05f, FallingRunConfig(gravity = 0f, initialFallSpeed = 0f))
        assertTrue(nearby.state.warningActive)
    }

    @Test
    fun platformThemeIndexCoversEveryPlatformExactlyOnce() {
        val controller = FallingRunController()
        val grouped = CaveTheme.entries.flatMap { controller.platformsOf(it) }

        assertEquals(controller.platforms.size, grouped.size)
    }
}
