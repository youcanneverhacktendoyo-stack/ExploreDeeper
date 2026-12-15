package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickupGuidanceTest {
    private val catalog = PickupKind.entries.mapIndexed { index, kind -> RunPickup(index + 1, kind, MotionVector3()) }
    private val config = FallingRunConfig()

    @Test
    fun everyKindExplainsItsEffectAndControls() {
        PickupKind.entries.forEach { kind ->
            val help = PickupGuidance.help(kind, config)
            assertTrue(help.title.isNotEmpty() && help.effect.isNotEmpty() && help.controls.isNotEmpty())
        }
        assertTrue(PickupGuidance.help(PickupKind.SHIELD, config).controls.contains("自动"))
        assertTrue(PickupGuidance.help(PickupKind.AIR_DASH, config).controls.contains("Grip"))
        assertTrue(PickupGuidance.help(PickupKind.SAFETY_ROPE, config).controls.contains("有效落地"))
    }

    @Test
    fun firstPickupDisplaysOnceAndRepeatedUpdatesDoNotRestartItsTimer() {
        val help = PickupHelpController(catalog)
        val run = FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f, collectedPickupIds = setOf(1))
        help.update(run, config, .1f)
        assertEquals("护盾", help.active?.title)
        repeat(6) { help.update(run, config, 1f) }
        assertNull(help.active)
        assertEquals("", help.notice)
    }

    @Test
    fun differentTypesAreQueuedInsteadOfReplacingTheFirstExplanation() {
        val help = PickupHelpController(catalog)
        val run = FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f, collectedPickupIds = setOf(1, 2))
        help.update(run, config, .1f)
        assertEquals("护盾", help.active?.title)
        repeat(6) { help.update(run, config, 1f) }
        assertEquals("时间沙漏", help.active?.title)
    }

    @Test
    fun energyThresholdQueuesTheSkillControlExplanation() {
        val help = PickupHelpController(catalog)
        help.update(FallingRunState(phase = RunPhase.FALLING, diveEnergy = 2), config, .1f)
        help.update(FallingRunState(phase = RunPhase.FALLING, diveEnergy = 3), config, .1f)
        assertEquals("技能已就绪", help.active?.title)
        assertTrue(help.active!!.controls.contains("Grip"))
        assertTrue(help.active!!.controls.contains("3"))
    }

    @Test
    fun retryClearsStalePickupNoticesWithoutRepeatingAnAlreadyShownType() {
        val help = PickupHelpController(catalog)
        help.update(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 10f, collectedPickupIds = setOf(1)), config, .1f)
        help.update(FallingRunState(phase = RunPhase.COUNTDOWN), config, .1f)
        assertNull(help.active)
        assertEquals("", help.notice)
        help.update(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f, collectedPickupIds = setOf(1)), config, .1f)
        assertNull(help.active)
        assertTrue(help.notice.contains("护盾"))
    }
}
