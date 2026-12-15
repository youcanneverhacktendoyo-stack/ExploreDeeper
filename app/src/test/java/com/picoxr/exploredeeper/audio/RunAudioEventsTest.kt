package com.picoxr.exploredeeper.audio

import com.picoxr.exploredeeper.game.CaveTheme
import com.picoxr.exploredeeper.game.FallingRunState
import com.picoxr.exploredeeper.game.HazardKind
import com.picoxr.exploredeeper.game.RunHazard
import com.picoxr.exploredeeper.game.RunPhase
import com.picoxr.exploredeeper.motion.MotionVector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunAudioEventsTest {
    @Test
    fun completionAndMilestoneCanCoincideWithoutDoubleBell() {
        val events = RunAudioEvents()
        val fall = FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 30f, maximumDepth = 699f)
        events.update(fall)
        val done = fall.copy(phase = RunPhase.COMPLETE, maximumDepth = 720f, safeLandings = 1)
        assertEquals(listOf(RunSound.LAND, RunSound.MILESTONE), events.update(done))
        assertTrue(events.update(done).isEmpty())
        events.update(FallingRunState())
        events.update(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 2f))
        assertEquals(listOf(RunSound.MILESTONE),
            events.update(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 3f, maximumDepth = 100f)))
    }

    @Test
    fun guardianHasDistinctOneShotActivationCue() {
        val events = RunAudioEvents()
        val before = FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f)
        events.update(before)
        val active = before.copy(elapsedSeconds = 2f, guardianActivations = 1, skillsUsed = 1, guardianSeconds = 8f)
        assertEquals(listOf(RunSound.GUARDIAN), events.update(active))
        assertTrue(events.update(active.copy(elapsedSeconds = 3f, guardianSeconds = 7f)).isEmpty())
    }
    @Test
    fun startAndRetryPlayOnceWithoutReplayingPreviousDamage() {
        val events = RunAudioEvents()
        events.update(FallingRunState())
        assertEquals(listOf(RunSound.START), events.update(FallingRunState(phase = RunPhase.FALLING)))
        assertTrue(events.update(FallingRunState(phase = RunPhase.FALLING)).isEmpty())
        assertEquals(listOf(RunSound.FAILURE), events.update(FallingRunState(phase = RunPhase.FAILED, damageHits = 1)))
        assertEquals(listOf(RunSound.START), events.update(FallingRunState(phase = RunPhase.FALLING)))
    }

    @Test
    fun centeredLandingHasItsOwnSoundAndDoesNotRepeat() {
        val events = RunAudioEvents()
        events.update(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f))
        val landing = FallingRunState(phase = RunPhase.LANDING_BUFFER, elapsedSeconds = 2f, safeLandings = 1, lastLandingWasCentered = true)
        assertEquals(listOf(RunSound.CENTERED_LAND), events.update(landing))
        assertTrue(events.update(landing.copy(elapsedSeconds = 2.1f)).isEmpty())
    }

    @Test
    fun damageReplacesSameFrameLandingButPickupRemainsAudible() {
        val events = RunAudioEvents()
        events.update(FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f))
        assertEquals(
            listOf(RunSound.DAMAGE, RunSound.PICKUP),
            events.update(FallingRunState(phase = RunPhase.LANDING_BUFFER, elapsedSeconds = 2f, safeLandings = 1, damageHits = 1, collectedPickupIds = setOf(1))),
        )
    }

    @Test
    fun shieldAndRopeUseSeparateCues() {
        val events = RunAudioEvents()
        val before = FallingRunState(phase = RunPhase.FALLING, elapsedSeconds = 1f, shieldCharges = 1, safetyRopeCharges = 1)
        events.update(before)
        assertEquals(listOf(RunSound.SHIELD), events.update(before.copy(elapsedSeconds = 2f, shieldCharges = 0)))
        assertEquals(listOf(RunSound.ROPE), events.update(before.copy(elapsedSeconds = 3f, shieldCharges = 0, safetyRopeCharges = 0)))
    }

    @Test
    fun deepHazardsRemainAudibleWithAtMostThreeVoices() {
        val hazards = (1..100).map { id ->
            RunHazard(id, HazardKind.SPIKES, MotionVector3(0f, -id * 2f, 0f), MotionVector3(.2f, .2f, .2f), CaveTheme.ANCIENT_RUINS)
        }
        val run = FallingRunState(phase = RunPhase.FALLING, position = MotionVector3(0f, -160f, 0f))
        val nearby = nearbyAudioHazards(run, hazards)
        assertEquals(listOf(80, 79, 81), nearby.map { it.id })
        assertTrue(nearbyAudioHazards(run.copy(phase = RunPhase.READY), hazards).isEmpty())
        assertTrue(nearbyAudioHazards(run.copy(phase = RunPhase.FAILED), hazards).isEmpty())
    }
}
