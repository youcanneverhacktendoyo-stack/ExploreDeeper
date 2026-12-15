package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardianSkillTest {
    private val config = FallingRunConfig(diveSkill = DiveSkill.GUARDIAN_SHIELD, gravity = 0f)

    @Test
    fun coinFollowsMovingPlatformAndBrokenSupportCannotBeCollected() {
        val platform = RunPlatform(1, MotionVector3(), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS,
            movementAmplitude = 1f, movementSpeed = 1f)
        val pickup = RunPickup(2, PickupKind.GOLD_COIN, MotionVector3(.34f, .26f, 0f), .65f, platformId = 1)
        val controller = FallingRunController(platforms = listOf(platform), pickups = listOf(pickup), hazards = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, brokenPlatformIds = setOf(1)))
        assertEquals(1.34f, controller.pickupCenterAt(pickup, 1f).x, .001f)
        controller.update(PlayerInputFrame(), .01f, config)
        assertEquals(0, controller.state.goldCoins)
    }

    @Test
    fun simultaneousCoinAndEnergyAreBothCollectedWithoutBankingDepth() {
        val pickups = listOf(PickupKind.ENERGY_CELL, PickupKind.GOLD_COIN).mapIndexed { index, kind ->
            RunPickup(index, kind, MotionVector3(), .6f)
        }
        val controller = FallingRunController(platforms = emptyList(), hazards = emptyList(), pickups = pickups,
            initialState = FallingRunState(phase = RunPhase.FALLING))
        controller.update(PlayerInputFrame(), .01f, config)
        assertEquals(2, controller.state.collectedPickupIds.size)
        assertEquals(1, controller.state.goldCoins)
        assertEquals(1, controller.state.diveEnergy)
        assertEquals(0f, controller.state.maximumDepth, 0f)
        assertEquals(0, controller.state.safeLandings)
    }

    @Test
    fun sixCoinsActivateOnceAndDoNotConsumeAirDashOrEnergy() {
        val controller = FallingRunController(platforms = emptyList(), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, goldCoins = 6, diveEnergy = 3,
                airDashCharges = 1))
        repeat(3) { controller.update(PlayerInputFrame(abilityPressed = true), .01f, config) }
        assertEquals(0, controller.state.goldCoins)
        assertEquals(1, controller.state.guardianActivations)
        assertEquals(1, controller.state.skillsUsed)
        assertEquals(3, controller.state.diveEnergy)
        assertEquals(1, controller.state.airDashCharges)
        assertTrue(controller.state.guardianSeconds in 7.9f..8f)
    }

    @Test
    fun insufficientCoinsNeverActivate() {
        val controller = FallingRunController(platforms = emptyList(), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, goldCoins = 5))
        controller.update(PlayerInputFrame(abilityPressed = true), .01f, config)
        assertEquals(5, controller.state.goldCoins)
        assertEquals(0, controller.state.guardianActivations)
    }

    @Test
    fun guardianBlocksEveryHazardAndPreservesDisposableShields() {
        HazardKind.entries.forEach { kind ->
            val hazard = RunHazard(1, kind, MotionVector3(), MotionVector3(1f, 1f, 1f),
                CaveTheme.SEDIMENTARY_CAVERNS, warningSeconds = 0f)
            val controller = FallingRunController(platforms = emptyList(), hazards = listOf(hazard), pickups = emptyList(),
                initialState = FallingRunState(phase = RunPhase.FALLING, guardianSeconds = 8f, shieldCharges = 1))
            controller.update(PlayerInputFrame(), .01f, config)
            assertEquals(kind.name, 3, controller.state.lives)
            assertEquals(kind.name, 0, controller.state.damageHits)
            assertEquals(kind.name, 1, controller.state.shieldCharges)
        }
    }

    @Test
    fun expiredGuardianNoLongerBlocksDamage() {
        val hazard = RunHazard(1, HazardKind.SPIKES, MotionVector3(), MotionVector3(1f, 1f, 1f),
            CaveTheme.SEDIMENTARY_CAVERNS)
        val controller = FallingRunController(platforms = emptyList(), hazards = listOf(hazard), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, guardianSeconds = .05f))
        controller.update(PlayerInputFrame(), .1f, config)
        assertEquals(0f, controller.state.guardianSeconds, 0f)
        assertEquals(2, controller.state.lives)
        assertEquals(1, controller.state.damageHits)
    }

    @Test
    fun guardianCannotPreventFatalMissOrBankFreeFallDepth() {
        val controller = FallingRunController(platforms = emptyList(), hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.FALLING, guardianSeconds = 8f, lives = 1,
                verticalVelocity = -14f))
        repeat(40) { controller.update(PlayerInputFrame(), .1f, config) }
        assertEquals(RunPhase.FAILED, controller.state.phase)
        assertEquals(0, controller.state.lives)
        assertEquals(0f, controller.state.maximumDepth, 0f)
        assertEquals(0f, controller.state.guardianSeconds, 0f)
    }
}
