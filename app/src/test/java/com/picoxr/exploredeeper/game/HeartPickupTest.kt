package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class HeartPickupTest {
    private fun deck(id: Int, y: Float) =
        RunPlatform(id, MotionVector3(0f, y, 0f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS)

    @Test
    fun heartRestoresOneLife() {
        val heart = RunPickup(1, PickupKind.HEART, MotionVector3(0f, -.4f, 0f), .6f)
        val controller = FallingRunController(platforms = emptyList(), hazards = emptyList(), pickups = listOf(heart),
            initialState = FallingRunState(phase = RunPhase.FALLING, verticalVelocity = -4f, lives = 2))
        controller.update(PlayerInputFrame(), .1f, FallingRunConfig(gravity = 0f))
        assertEquals(3, controller.state.lives)
        assertEquals(1, controller.state.heartsHealed)
        assertTrue(1 in controller.state.collectedPickupIds)
    }

    @Test
    fun heartHealingStopsAtTheConfiguredCap() {
        val heart = RunPickup(1, PickupKind.HEART, MotionVector3(0f, -.4f, 0f), .6f)
        val controller = FallingRunController(platforms = emptyList(), hazards = emptyList(), pickups = listOf(heart),
            initialState = FallingRunState(phase = RunPhase.FALLING, verticalVelocity = -4f, lives = 5))
        controller.update(PlayerInputFrame(), .1f, FallingRunConfig(gravity = 0f, maximumLives = 5))
        assertEquals(5, controller.state.lives)
        assertEquals(1, controller.state.heartsHealed)
    }

    @Test
    fun heartsRefreshOnLowerStationaryDecksWhileResting() {
        val controller = FallingRunController(
            platforms = listOf(deck(1, 0f), deck(2, -6.8f)),
            hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.LANDING_BUFFER, lastLandedPlatformId = 1,
                awaitingDrop = true),
        )
        val config = FallingRunConfig(heartFirstSpawnSeconds = .2f, heartSpawnIntervalSeconds = 100f)
        controller.update(PlayerInputFrame(), .1f, config)
        assertTrue(controller.activeHearts().isEmpty())
        controller.update(PlayerInputFrame(), .1f, config)
        val heart = controller.activeHearts().single()
        assertEquals(PickupKind.HEART, heart.kind)
        assertEquals(-6.48f, heart.center.y, .001f)
        assertTrue(abs(heart.center.x) <= .5f && abs(heart.center.z) <= .5f)
        assertEquals(RunPhase.LANDING_BUFFER, controller.state.phase)
    }

    @Test
    fun heartsExpireAndNeverSpawnAtFullHealth() {
        val resting = FallingRunController(
            platforms = listOf(deck(1, 0f), deck(2, -6.8f)),
            hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.LANDING_BUFFER, lastLandedPlatformId = 1,
                awaitingDrop = true),
        )
        val config = FallingRunConfig(heartFirstSpawnSeconds = .1f, heartSpawnIntervalSeconds = 100f,
            heartLifetimeSeconds = .3f)
        resting.update(PlayerInputFrame(), .1f, config)
        assertEquals(1, resting.activeHearts().size)
        repeat(4) { resting.update(PlayerInputFrame(), .1f, config) }
        assertTrue(resting.activeHearts().isEmpty())

        val healthy = FallingRunController(
            platforms = listOf(deck(1, 0f), deck(2, -6.8f)),
            hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.LANDING_BUFFER, lastLandedPlatformId = 1,
                awaitingDrop = true, lives = 5),
        )
        repeat(6) { healthy.update(PlayerInputFrame(), .1f, config) }
        assertTrue(healthy.activeHearts().isEmpty())
    }

    @Test
    fun heartsArePartOfTheRenderablePickupSet() {
        val controller = FallingRunController(
            platforms = listOf(deck(1, 0f), deck(2, -6.8f)),
            hazards = emptyList(), pickups = emptyList(),
            initialState = FallingRunState(phase = RunPhase.LANDING_BUFFER, lastLandedPlatformId = 1,
                awaitingDrop = true),
        )
        controller.update(PlayerInputFrame(), .1f, FallingRunConfig(heartFirstSpawnSeconds = .05f))
        val placement = PickupVisualPlanner.visible(controller, controller.state).singleOrNull { it.pickup.kind == PickupKind.HEART }
        assertNotNull(placement)
        assertEquals(controller.activeHearts().first().center, placement!!.center)
    }
}
