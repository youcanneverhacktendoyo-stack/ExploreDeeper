package com.picoxr.exploredeeper.audio

import com.picoxr.exploredeeper.game.FallingRunState
import com.picoxr.exploredeeper.game.RunHazard
import com.picoxr.exploredeeper.game.RunPhase
import kotlin.math.abs

enum class RunSound(val asset: String) {
    START("run_start"), LAND("landing_soft"), CENTERED_LAND("landing_centered"),
    DAMAGE("player_hit"), SHIELD("shield_block"), ROPE("rope_rescue"),
    PICKUP("pickup_chime"), FAILURE("run_failure"),
    COUNT_THREE("countdown_3"), COUNT_TWO("countdown_2"), COUNT_ONE("countdown_1"),
    COVER_BREAK("cover_break"), DIVE("rocket_dive"),
    GUARDIAN("guardian_activate"),
    HAZARD_WARNING("hazard_warning_tick"),
    MILESTONE("milestone_bell"),
    COMBO("combo_chime"),
}

class RunAudioEvents {
    private var previous: FallingRunState? = null
    private var lastWarningTick: Float = -1f
    private var lastMilestoneMeters: Int? = null

    fun update(run: FallingRunState): List<RunSound> {
        val before = previous
        previous = run
        if (before == null) return emptyList()
        if (run.phase == RunPhase.READY || run.elapsedSeconds < before.elapsedSeconds) {
            lastMilestoneMeters = null
            lastWarningTick = -1f
        }
        if (run.phase == RunPhase.READY) return emptyList()
        if (run.phase == RunPhase.ENTERING) return emptyList()
        if (run.phase == RunPhase.COUNTDOWN) {
            val digit = kotlin.math.ceil((3f - run.phaseSeconds - .0001f).toDouble()).toInt().coerceIn(1, 3)
            val previousDigit = if (before.phase == RunPhase.COUNTDOWN)
                kotlin.math.ceil((3f - before.phaseSeconds - .0001f).toDouble()).toInt().coerceIn(1, 3) else 0
            return if (digit == previousDigit) emptyList() else listOf(when (digit) {
                3 -> RunSound.COUNT_THREE
                2 -> RunSound.COUNT_TWO
                else -> RunSound.COUNT_ONE
            })
        }
        if (before.phase == RunPhase.COUNTDOWN && run.phase == RunPhase.FALLING) return listOf(RunSound.COVER_BREAK)
        if (run.elapsedSeconds < before.elapsedSeconds || before.phase == RunPhase.READY ||
            (before.phase == RunPhase.FAILED && run.phase != RunPhase.FAILED)
        ) return listOf(RunSound.START)
        val events = mutableListOf<RunSound>()
        if (run.guardianActivations > before.guardianActivations) events += RunSound.GUARDIAN
        else if (run.skillsUsed > before.skillsUsed) events += RunSound.DIVE
        val completed = run.phase == RunPhase.COMPLETE && before.phase != RunPhase.COMPLETE
        when {
            completed -> {
                if (run.safeLandings > before.safeLandings) events += if (run.lastLandingWasCentered)
                    RunSound.CENTERED_LAND else RunSound.LAND
                events += RunSound.MILESTONE
            }
            run.phase == RunPhase.FAILED && before.phase != RunPhase.FAILED -> events += RunSound.FAILURE
            run.damageHits > before.damageHits -> events += RunSound.DAMAGE
            run.safetyRopeCharges < before.safetyRopeCharges -> events += RunSound.ROPE
            run.shieldCharges < before.shieldCharges -> events += RunSound.SHIELD
            run.safeLandings > before.safeLandings -> events += if (run.lastLandingWasCentered) {
                RunSound.CENTERED_LAND
            } else {
                RunSound.LAND
            }
        }
        if (run.collectedPickupIds.size > before.collectedPickupIds.size) events += RunSound.PICKUP

        // Combo escalation chime
        val comboNow = run.combo
        val comboBefore = before.combo
        when {
            comboNow >= 10 && comboNow / 5 > comboBefore / 5 -> events += RunSound.COMBO
            comboNow >= 6 && comboNow / 3 > comboBefore / 3 -> events += RunSound.COMBO
        }

        // Hazard warning tick — throttle to every 0.6s
        if (run.warningActive && run.elapsedSeconds - lastWarningTick > 0.6f) {
            lastWarningTick = run.elapsedSeconds
            events += RunSound.HAZARD_WARNING
        }
        if (!run.warningActive) lastWarningTick = -1f

        // Milestone bell — every 100m
        val milestone = run.maximumDepth.toInt() / 100 * 100
        if (milestone > (lastMilestoneMeters ?: 0)) {
            lastMilestoneMeters = milestone
            if (!completed) events += RunSound.MILESTONE
        }

        return events
    }
}

fun nearbyAudioHazards(run: FallingRunState, hazards: List<RunHazard>): List<RunHazard> =
    if (run.phase != RunPhase.FALLING && run.phase != RunPhase.LANDING_BUFFER) emptyList() else hazards
        .filter { abs(it.baseCenter.y - run.position.y) < 12f }
        .sortedWith(compareBy<RunHazard> { abs(it.baseCenter.y - run.position.y) }.thenBy { it.id })
        .take(3)
