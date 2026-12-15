package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionQuaternion
import com.picoxr.exploredeeper.motion.MotionVector2
import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import com.picoxr.exploredeeper.motion.TurnMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

enum class RunPhase { READY, ENTERING, COUNTDOWN, FALLING, LANDING_BUFFER, FAILED, COMPLETE }
enum class DiveSkill { ROCKET_DIVE, LAYER_SKIP, GUARDIAN_SHIELD }

enum class CaveTheme {
    SEDIMENTARY_CAVERNS,
    FROZEN_PERMAFROST,
    ABANDONED_MINE,
    LAVA_RIFT,
    GRANITE_MANTLE,
    ANCIENT_RUINS,
    CORE_ANOMALY,
    INFINITE_ABYSS,
}

enum class PlatformKind { NORMAL, MOVING, CRUMBLING, BOUNCE }

enum class HazardKind { SPIKES, PENDULUM, FLAME, FROST_FIELD, LAVA_POOL }

data class RunPlatform(
    val id: Int,
    val baseCenter: MotionVector3,
    val halfWidth: Float,
    val halfDepth: Float,
    val theme: CaveTheme,
    val kind: PlatformKind = PlatformKind.NORMAL,
    val movementAmplitude: Float = 0f,
    val movementSpeed: Float = 0f,
    val riskTier: Int = 0,
) {
    val readabilityKind: PlatformKind
        get() = if (kind == PlatformKind.NORMAL && movementAmplitude > 0f) PlatformKind.MOVING else kind

    /** The floating deck eases smoothly into and out of each reversal. */
    fun centerAt(elapsedSeconds: Float): MotionVector3 {
        if (movementAmplitude <= 0f || movementSpeed <= 0f) return baseCenter
        val cycle = normalizedTravel(elapsedSeconds)
        val fraction = if (cycle <= 1f) cycle else 2f - cycle
        val offset = movementAmplitude * (2f * rampedPosition(fraction) - 1f)
        return baseCenter.copy(x = baseCenter.x + offset)
    }

    fun horizontalVelocityAt(elapsedSeconds: Float): Float {
        if (movementAmplitude <= 0f || movementSpeed <= 0f) return 0f
        val cycle = normalizedTravel(elapsedSeconds)
        val fraction = if (cycle <= 1f) cycle else 2f - cycle
        val u = (minOf(fraction, 1f - fraction) / STOP_ZONE).coerceIn(0f, 1f)
        val ease = u * u * (3f - 2f * u) / (1f - STOP_ZONE)
        return movementSpeed * ease * if (cycle <= 1f) 1f else -1f
    }

    fun horizontalDirectionAt(elapsedSeconds: Float): Float {
        if (movementAmplitude <= 0f || movementSpeed <= 0f) return 0f
        val travel = movementAmplitude * 2f
        val segment = floor((elapsedSeconds * movementSpeed + movementAmplitude) / travel).toInt()
        return if (segment % 2 == 0) 1f else -1f
    }

    private fun normalizedTravel(time: Float): Float =
        ((time * movementSpeed / (2f * movementAmplitude) + .5f) % 2f + 2f) % 2f

    private fun rampedPosition(t: Float): Float {
        fun integrated(u: Float) = u*u*u*(1f - .5f*u)
        val width = STOP_ZONE
        val speed = 1f - width
        return when {
            t <= width -> width * integrated(t / width) / speed
            t >= 1f - width -> 1f - width * integrated((1f-t) / width) / speed
            else -> (t - width*.5f) / speed
        }
    }

    private companion object { const val STOP_ZONE = .13f }
}

data class RunHazard(
    val id: Int,
    val kind: HazardKind,
    val baseCenter: MotionVector3,
    val halfExtents: MotionVector3,
    val theme: CaveTheme,
    val movementAmplitude: Float = 0f,
    val movementSpeed: Float = 0f,
    val cycleSeconds: Float = 2.4f,
    val activeSeconds: Float = 0.8f,
    val warningSeconds: Float = 0.45f,
) {
    fun centerAt(elapsedSeconds: Float): MotionVector3 = when (kind) {
        HazardKind.PENDULUM -> baseCenter.copy(
            x = baseCenter.x + sin(elapsedSeconds * movementSpeed) * movementAmplitude,
        )
        else -> baseCenter
    }

    fun phaseAt(elapsedSeconds: Float): HazardPhase = when (kind) {
        HazardKind.FLAME -> {
            val phase = elapsedSeconds % cycleSeconds
            when {
                phase < warningSeconds -> HazardPhase.WARNING
                phase < warningSeconds + activeSeconds -> HazardPhase.ACTIVE
                else -> HazardPhase.DORMANT
            }
        }
        HazardKind.PENDULUM -> {
            // Bobbing pendulum: warning in the last 0.4s of each sweep cycle,
            // covering the instant it's about to cross the player's path.
            val period = (Math.PI * 2f / movementSpeed).toFloat().coerceAtLeast(2f)
            val withinCycle = elapsedSeconds % period
            when {
                withinCycle >= period - 0.4f -> HazardPhase.WARNING
                else -> HazardPhase.ACTIVE
            }
        }
        HazardKind.SPIKES, HazardKind.FROST_FIELD, HazardKind.LAVA_POOL -> {
            // Pulse hazards: warning ramps up in the final 25% of their cycle.
            val period = cycleSeconds
            val pct = (elapsedSeconds % period) / period
            when {
                pct < 0.75f -> HazardPhase.ACTIVE
                pct < 1f -> HazardPhase.WARNING
                else -> HazardPhase.DORMANT
            }
        }
    }
}

enum class HazardPhase { DORMANT, WARNING, ACTIVE }

enum class PickupKind { SHIELD, TIME_SLOW, AIR_DASH, SAFETY_ROPE, ABYSS_SHARD, ENERGY_CELL, GOLD_COIN, HEART }

data class RunPickup(
    val id: Int,
    val kind: PickupKind,
    val center: MotionVector3,
    val radius: Float = 0.35f,
    val platformId: Int? = null,
)

data class FallingRunConfig(
    // Lobby walk is 2.71 m (origin to RUN_ENTRY_POSITION). At 1.35 s the average
    // pace is 2.01 m/s, matching the authored 2.0 m/s RUN clip so feet do not skate;
    // smoothstep still ramps root velocity to zero at both ends for the IDLE crossfades.
    val entryWalkSeconds: Float = 1.35f,
    val entryCountdownSeconds: Float = 3f,
    val diveSkill: DiveSkill = DiveSkill.ROCKET_DIVE,
    val diveEnergyCost: Int = 3,
    val rocketDiveMeters: Float = 24f,
    val layerSkipCount: Int = 3,
    val diveSpeed: Float = 12f,
    val guardianCoinCost: Int = 6,
    val guardianDurationSeconds: Float = 8f,
    val horizontalSpeed: Float = 2f,
    val gravity: Float = 7.5f,
    val maximumFallSpeed: Float = 8f,
    val initialFallSpeed: Float = 1.2f,
    val stickDeadZone: Float = 0.18f,
    val landingTolerance: Float = 0.12f,
    val landingBufferSeconds: Float = 0.32f,
    val failureDelaySeconds: Float = 2f,
    val eyeHeightMeters: Float = 1.65f,
    val startingLives: Int = 3,
    /** Hearts can heal above the starting three lives, never past this cap. */
    val maximumLives: Int = 5,
    val heartFirstSpawnSeconds: Float = 9f,
    val heartSpawnIntervalSeconds: Float = 20f,
    val heartLifetimeSeconds: Float = 16f,
    val testingUnlimitedLives: Boolean = false,
    val damageInvulnerabilitySeconds: Float = 0.9f,
    val playerCollisionRadius: Float = 0.18f,
    val crumbleHoldSeconds: Float = 0.42f,
    val bounceSpeed: Float = 3.6f,
    val timeSlowSeconds: Float = 4f,
    val timeSlowScale: Float = 0.55f,
    val airDashMeters: Float = 1.2f,
    val centerLandingBonus: Int = 75,
    val landingComboPoints: Int = 25,
    val pickupPoints: Int = 100,
    val depthPointsPerMeter: Int = 10,
    val maximumMissDistance: Float = 14f,
    val terminalFallGraceDistance: Float = 2.2f,
    val respawnHeightAbovePlatform: Float = 0.12f,
    val turnMode: TurnMode = TurnMode.Snap(),
)

data class FallingRunState(
    val phase: RunPhase = RunPhase.READY,
    val position: MotionVector3 = MotionVector3(),
    val verticalVelocity: Float = 0f,
    val yawDegrees: Float = 0f,
    val elapsedSeconds: Float = 0f,
    val phaseSeconds: Float = 0f,
    val maximumDepth: Float = 0f,
    val combo: Int = 0,
    val lastLandedPlatformId: Int? = null,
    val lastIntactCheckpointId: Int? = null,
    val lastLandingWasCentered: Boolean = false,
    val lives: Int = 3,
    val invulnerabilitySeconds: Float = 0f,
    val brokenPlatformIds: Set<Int> = emptySet(),
    val lastHazardId: Int? = null,
    val shieldCharges: Int = 0,
    val airDashCharges: Int = 0,
    val timeSlowSeconds: Float = 0f,
    val collectedPickupIds: Set<Int> = emptySet(),
    val safetyRopeCharges: Int = 0,
    val abyssShards: Int = 0,
    val bonusScore: Int = 0,
    val score: Int = 0,
    val highestCombo: Int = 0,
    val safeLandings: Int = 0,
    val damageHits: Int = 0,
    val inputCommittedSinceLanding: Boolean = false,
    val passiveLandingStreak: Int = 0,
    val awaitingDrop: Boolean = false,
    val landingImpactSpeed: Float = 0f,
    val diveEnergy: Int = 0,
    val diveTargetPlatformId: Int? = null,
    val diveSeconds: Float = 0f,
    val skillsUsed: Int = 0,
    val goldCoins: Int = 0,
    val coinsCollected: Int = 0,
    val guardianSeconds: Float = 0f,
    val guardianActivations: Int = 0,
    val warningActive: Boolean = false,
    val heartsHealed: Int = 0,
    /** Countdown opened by walking onto the well; stepping back out returns to the chamber. */
    val lobbyCountdown: Boolean = false,
) {
    fun canRetry(config: FallingRunConfig): Boolean =
        (phase == RunPhase.FAILED || phase == RunPhase.COMPLETE) && phaseSeconds >= config.failureDelaySeconds
}

/** Deterministic, SDK-free falling loop used by ECS and local tests. */
class FallingRunController(
    generatedCourse: GeneratedCourse = ProceduralCourseGenerator().generate(),
    val platforms: List<RunPlatform> = generatedCourse.platforms,
    val hazards: List<RunHazard> = generatedCourse.hazards,
    val pickups: List<RunPickup> = generatedCourse.pickups,
    val courseSeed: Long = generatedCourse.seed,
    initialState: FallingRunState = FallingRunState(),
) {
    @Volatile var state: FallingRunState = initialState
        private set
    private val runEntryPosition = platforms
        .firstOrNull { it.id < ProceduralCourseGenerator.BONUS_ID_BASE }
        ?.baseCenter
        ?.copy(y = 0f)
        ?: MotionVector3()

    private var actionWasPressed = false
    private var snapLatched = false
    private var abilityWasPressed = false
    private var entryOrigin = initialState.position
    private val platformsById = platforms.associateBy { it.id }
    private val platformsByTheme = platforms.groupBy { it.theme }
    /** Hearts refresh on stationary decks below the player, on a jittered timer. */
    private class ActiveHeart(val pickup: RunPickup, var age: Float = 0f)
    private val hearts = mutableListOf<ActiveHeart>()
    private val heartRandom = java.util.Random(courseSeed xor 0x5F3759DFL)
    private var heartClock = 0f
    private var nextHeartSeconds = -1f
    private var heartsSpawned = 0
    private val primaryRoute = platforms.filter { it.id < ProceduralCourseGenerator.BONUS_ID_BASE }
        .sortedByDescending { it.baseCenter.y }

    /** Live hearts for the renderer; positions are fixed in course space. */
    fun activeHearts(): List<RunPickup> = hearts.map { it.pickup }

    /** Platforms of one theme, pre-grouped once so the renderer never rescans the whole course. */
    fun platformsOf(theme: CaveTheme): List<RunPlatform> = platformsByTheme[theme].orEmpty()
    fun platformById(id: Int?): RunPlatform? = platformsById[id]

    fun nextLanding(run: FallingRunState): RunPlatform? = platformById(run.diveTargetPlatformId)
        ?: primaryRoute.firstOrNull {
            it.id != run.lastLandedPlatformId && it.id !in run.brokenPlatformIds &&
                it.baseCenter.y < run.position.y - .05f
        }

    fun pickupCenterAt(pickup: RunPickup, elapsedSeconds: Float): MotionVector3 {
        val platform = platformsById[pickup.platformId] ?: return pickup.center
        val current = platform.centerAt(elapsedSeconds)
        return pickup.center.copy(x = pickup.center.x + current.x - platform.baseCenter.x,
            z = pickup.center.z + current.z - platform.baseCenter.z)
    }

    fun retry(config: FallingRunConfig): Boolean {
        if (!state.canRetry(config)) return false
        state = FallingRunState(phase = if (config.entryCountdownSeconds > 0f) RunPhase.COUNTDOWN else RunPhase.FALLING,
            position = runEntryPosition, verticalVelocity = if (config.entryCountdownSeconds > 0f) 0f else -config.initialFallSpeed,
            lives = config.startingLives)
        actionWasPressed = false
        snapLatched = false
        abilityWasPressed = false
        hearts.clear()
        heartClock = 0f
        nextHeartSeconds = -1f
        heartsSpawned = 0
        return true
    }

    fun update(input: PlayerInputFrame, deltaSeconds: Float, config: FallingRunConfig,
        transitionDeltaSeconds: Float = deltaSeconds, startRequested: Boolean = false): FallingRunState {
        val dt = deltaSeconds.coerceIn(0f, 0.1f)
        val actionEdge = input.jumpPressed && !actionWasPressed
        val abilityEdge = input.abilityPressed && !abilityWasPressed
        actionWasPressed = input.jumpPressed
        abilityWasPressed = input.abilityPressed

        if (state.phase == RunPhase.READY) {
            // Free roam in the trailhead chamber. A / X or the HUD button keeps the
            // established quick start; walking onto the well opens the countdown here.
            val roamYaw = updateYaw(input.turnStickX, dt, config.turnMode)
            val roamSpeed = horizontalVelocity(input, roamYaw, config)
            val walked = EntranceCave.confine(state.position.copy(
                x = state.position.x + roamSpeed.x * dt,
                z = state.position.z + roamSpeed.y * dt,
            ), config.playerCollisionRadius)
            if (!actionEdge && !startRequested) {
                if (EntranceCave.onWell(walked)) {
                    state = state.copy(
                        phase = RunPhase.COUNTDOWN,
                        position = walked,
                        yawDegrees = normalizeDegrees(roamYaw),
                        phaseSeconds = 0f,
                        verticalVelocity = 0f,
                        lobbyCountdown = true,
                    )
                } else {
                    state = state.copy(position = walked, yawDegrees = normalizeDegrees(roamYaw))
                }
                return state
            }
            entryOrigin = walked
            state = FallingRunState(
                phase = if (config.entryWalkSeconds > 0f) RunPhase.ENTERING else
                    if (config.entryCountdownSeconds > 0f) RunPhase.COUNTDOWN else RunPhase.FALLING,
                position = if (config.entryWalkSeconds > 0f) walked else runEntryPosition,
                verticalVelocity = if (config.entryWalkSeconds <= 0f && config.entryCountdownSeconds <= 0f) -config.initialFallSpeed else 0f,
                lives = config.startingLives,
                yawDegrees = normalizeDegrees(roamYaw),
            )
            return state
        }
        if (state.phase == RunPhase.ENTERING) {
            val elapsed = state.phaseSeconds + transitionDeltaSeconds.coerceIn(0f, 1f)
            val fraction = (elapsed / config.entryWalkSeconds.coerceAtLeast(.001f)).coerceIn(0f, 1f)
            val ease = entryEase(fraction)
            state = state.copy(
                position = MotionVector3(entryOrigin.x + (runEntryPosition.x - entryOrigin.x) * ease, 0f,
                    entryOrigin.z + (runEntryPosition.z - entryOrigin.z) * ease),
                phase = if (fraction >= 1f) RunPhase.COUNTDOWN else RunPhase.ENTERING,
                phaseSeconds = if (fraction >= 1f) 0f else elapsed,
            )
            return state
        }
        if (state.phase == RunPhase.COUNTDOWN) {
            var position = state.position
            var countdownYaw = state.yawDegrees
            if (state.lobbyCountdown) {
                // The chamber countdown accepts steering; leaving the well cancels it.
                countdownYaw = normalizeDegrees(updateYaw(input.turnStickX, dt, config.turnMode))
                val roamSpeed = horizontalVelocity(input, countdownYaw, config)
                position = EntranceCave.confine(state.position.copy(
                    x = state.position.x + roamSpeed.x * dt,
                    z = state.position.z + roamSpeed.y * dt,
                ), config.playerCollisionRadius)
                if (!EntranceCave.onWell(position)) {
                    state = state.copy(
                        phase = RunPhase.READY,
                        position = position,
                        yawDegrees = countdownYaw,
                        phaseSeconds = 0f,
                        verticalVelocity = 0f,
                        lobbyCountdown = false,
                    )
                    return state
                }
            }
            val elapsed = state.phaseSeconds + transitionDeltaSeconds.coerceIn(0f, 1f)
            val released = elapsed + .0001f >= config.entryCountdownSeconds
            state = state.copy(phase = if (released) RunPhase.FALLING else RunPhase.COUNTDOWN,
                position = position,
                yawDegrees = countdownYaw,
                phaseSeconds = if (released) 0f else elapsed,
                verticalVelocity = if (released) -config.initialFallSpeed else 0f,
                lobbyCountdown = state.lobbyCountdown && !released)
            return state
        }
        if (state.phase == RunPhase.FAILED || state.phase == RunPhase.COMPLETE) {
            val failed = state.copy(phaseSeconds = state.phaseSeconds + dt)
            state = failed
            if (actionEdge) retry(config)
            return state
        }

        val elapsed = state.elapsedSeconds + dt
        var slowSeconds = (state.timeSlowSeconds - dt).coerceAtLeast(0f)
        // Game tuning uses the same metre-based transition as the physical shaft.
        val themeCfg = config.withDepth(-state.position.y)
        val simulationDt = dt * if (slowSeconds > 0f) config.timeSlowScale else 1f
        val yaw = updateYaw(input.turnStickX, dt, config.turnMode)
        val horizontal = horizontalVelocity(input, yaw, config)
        var nextPosition = state.position.copy(
            x = state.position.x + horizontal.x * dt,
            z = state.position.z + horizontal.y * dt,
        )
        var velocity = state.verticalVelocity
        var phase = state.phase
        var phaseSeconds = state.phaseSeconds + dt
        var combo = state.combo
        var landedId = state.lastLandedPlatformId
        var checkpointId = state.lastIntactCheckpointId
        var centered = state.lastLandingWasCentered
        var lives = state.lives.coerceAtMost(config.maximumLives)
        var invulnerability = (state.invulnerabilitySeconds - dt).coerceAtLeast(0f)
        var brokenPlatforms = state.brokenPlatformIds
        var lastHazardId = state.lastHazardId
        var shieldCharges = state.shieldCharges
        var airDashCharges = state.airDashCharges
        var collectedPickups = state.collectedPickupIds
        var safetyRopeCharges = state.safetyRopeCharges
        var abyssShards = state.abyssShards
        var bonusScore = state.bonusScore
        var highestCombo = state.highestCombo
        var safeLandings = state.safeLandings
        var damageHits = state.damageHits
        var inputCommitted = state.inputCommittedSinceLanding ||
            abs(input.moveStick.x) > config.stickDeadZone ||
            abs(input.moveStick.y) > config.stickDeadZone || abilityEdge
        var passiveLandingStreak = state.passiveLandingStreak
        var awaitingDrop = state.awaitingDrop
        var impactSpeed = state.landingImpactSpeed
        var diveEnergy = state.diveEnergy
        var diveTargetId = state.diveTargetPlatformId
        var diveSeconds = (state.diveSeconds - dt).coerceAtLeast(0f)
        var skillsUsed = state.skillsUsed
        var goldCoins = state.goldCoins
        var coinsCollected = state.coinsCollected
        var guardianSeconds = (state.guardianSeconds - dt).coerceAtLeast(0f)
        var guardianActivations = state.guardianActivations
        var guardianStarted = false
        var heartsHealed = state.heartsHealed
        if (abilityEdge && config.diveSkill == DiveSkill.GUARDIAN_SHIELD &&
            goldCoins >= config.guardianCoinCost && guardianSeconds <= 0f && diveTargetId == null &&
            (phase == RunPhase.FALLING || phase == RunPhase.LANDING_BUFFER)
        ) {
            goldCoins -= config.guardianCoinCost
            guardianSeconds = config.guardianDurationSeconds
            guardianActivations += 1
            skillsUsed += 1
            guardianStarted = true
        }
        if (abilityEdge && config.diveSkill != DiveSkill.GUARDIAN_SHIELD &&
            diveEnergy >= config.diveEnergyCost && diveTargetId == null &&
            (phase == RunPhase.FALLING || phase == RunPhase.LANDING_BUFFER)
        ) {
            val deeper = platforms.filter { it.id < ProceduralCourseGenerator.BONUS_ID_BASE &&
                it.baseCenter.y < state.position.y - .3f && it.id !in brokenPlatforms }
                .sortedByDescending { it.baseCenter.y }
            val target = if (config.diveSkill == DiveSkill.LAYER_SKIP) deeper.getOrNull(config.layerSkipCount)
                else deeper.firstOrNull { state.position.y - it.baseCenter.y >= config.rocketDiveMeters }
            if (target != null) {
                diveEnergy -= config.diveEnergyCost
                diveTargetId = target.id
                diveSeconds = (state.position.y - target.baseCenter.y) / config.diveSpeed + 2f
                skillsUsed += 1
                phase = RunPhase.FALLING
                phaseSeconds = 0f
                inputCommitted = true
            }
        }
        val diveTarget = platforms.firstOrNull { it.id == diveTargetId }
        val diving = diveTarget != null && diveSeconds > 0f
        if (diving) {
            val target = diveTarget!!.centerAt(elapsed)
            val response = (dt * 5f).coerceAtMost(1f)
            nextPosition = nextPosition.copy(x = state.position.x + (target.x - state.position.x) * response,
                z = state.position.z + (target.z - state.position.z) * response)
            velocity = -config.diveSpeed
            invulnerability = maxOf(invulnerability, .2f)
        } else if (diveTargetId != null) {
            diveTargetId = null
            velocity = -config.initialFallSpeed
        }

        if (abilityEdge && !diving && !guardianStarted && airDashCharges > 0 && phase == RunPhase.FALLING) {
            val dash = horizontalVelocity(input, yaw, config)
            val length = sqrt(dash.x * dash.x + dash.y * dash.y)
            if (length > 0.001f) {
                nextPosition = nextPosition.copy(
                    x = nextPosition.x + dash.x / length * config.airDashMeters,
                    z = nextPosition.z + dash.y / length * config.airDashMeters,
                )
                airDashCharges -= 1
            }
        }

        if (phase == RunPhase.FALLING) {
            velocity = if (diving) -config.diveSpeed else (velocity - themeCfg.gravity * simulationDt).coerceAtLeast(-themeCfg.maximumFallSpeed)
            nextPosition = nextPosition.copy(y = state.position.y + velocity * if (diving) dt else simulationDt)
            nextPosition = ShaftBoundary.confine(nextPosition, config.playerCollisionRadius,
                firstDrop = !diving && landedId == null && nextPosition.y >= -3.5f &&
                    runEntryPosition == RUN_ENTRY_POSITION)
            val landingCandidate = platforms.firstOrNull { platform ->
                platform.id != landedId &&
                    (!diving || platform.id == diveTargetId) &&
                    platform.id !in brokenPlatforms &&
                    crossedPlatform(state.position, nextPosition, platform, elapsed, config)
            }
            // One passive landing is a kindness. A second consecutive landing without
            // any directional commitment is ignored, preventing idle autoplay.
            val landed = landingCandidate.takeIf { inputCommitted || passiveLandingStreak == 0 }
            if (landed != null) {
                val center = landed.centerAt(elapsed)
                impactSpeed = -velocity
                nextPosition = nextPosition.copy(y = center.y)
                combo += 1
                highestCombo = maxOf(highestCombo, combo)
                safeLandings += 1
                passiveLandingStreak = if (inputCommitted) 0 else passiveLandingStreak + 1
                inputCommitted = false
                bonusScore += combo * config.landingComboPoints
                landedId = landed.id
                if (landed.kind != PlatformKind.CRUMBLING) checkpointId = landed.id
                if (diving) { diveTargetId = null; diveSeconds = 0f }
                centered = abs(nextPosition.x - center.x) <= landed.halfWidth * 0.35f &&
                    abs(nextPosition.z - center.z) <= landed.halfDepth * 0.35f
                if (centered) bonusScore += config.centerLandingBonus
                bonusScore += landed.riskTier * 150
                if (landed.baseCenter.y <= -CORE_DEPTH_METERS && landed.id < ProceduralCourseGenerator.BONUS_ID_BASE) {
                    phase = RunPhase.COMPLETE
                    phaseSeconds = 0f
                    velocity = 0f
                } else if (landed.kind == PlatformKind.BOUNCE) {
                    velocity = config.bounceSpeed
                    phase = RunPhase.FALLING
                    phaseSeconds = 0f
                } else {
                    velocity = 0f
                    phase = RunPhase.LANDING_BUFFER
                    phaseSeconds = 0f
                    // Stable decks are rest stops: the player may stand, plan the next
                    // landing and wait for a heart. Crumbling decks still break on schedule.
                    awaitingDrop = landed.kind != PlatformKind.CRUMBLING
                }
            }
        } else if (phase == RunPhase.LANDING_BUFFER) {
            val landed = platforms.firstOrNull { it.id == landedId }
            landed?.let {
                val previousCenter = it.centerAt(state.elapsedSeconds)
                val currentCenter = it.centerAt(elapsed)
                nextPosition = nextPosition.copy(x = nextPosition.x + currentCenter.x - previousCenter.x,
                    z = nextPosition.z + currentCenter.z - previousCenter.z)
                if (awaitingDrop) {
                    nextPosition = nextPosition.copy(
                        x = nextPosition.x.coerceIn(currentCenter.x - it.halfWidth, currentCenter.x + it.halfWidth),
                        z = nextPosition.z.coerceIn(currentCenter.z - it.halfDepth, currentCenter.z + it.halfDepth),
                    )
                }
            }
            val releaseSeconds = when {
                landed?.kind == PlatformKind.CRUMBLING -> config.crumbleHoldSeconds
                else -> config.landingBufferSeconds
            }
            if ((!awaitingDrop && phaseSeconds >= releaseSeconds) ||
                (awaitingDrop && (actionEdge || startRequested))) {
                if (landed?.kind == PlatformKind.CRUMBLING) {
                    brokenPlatforms = brokenPlatforms + landed.id
                }
                phase = RunPhase.FALLING
                phaseSeconds = 0f
                velocity = -config.initialFallSpeed
                if (awaitingDrop) {
                    inputCommitted = true
                    awaitingDrop = false
                }
            }
            nextPosition = ShaftBoundary.confine(nextPosition, config.playerCollisionRadius, firstDrop = false)
        }

        // Hearts refresh on a jittered timer while the player can still heal. They only
        // appear on intact stationary decks a few layers below the current rest stop.
        heartClock += dt
        hearts.forEach { it.age += dt }
        hearts.removeAll { it.age >= config.heartLifetimeSeconds || it.pickup.id in collectedPickups }
        if (nextHeartSeconds < 0f) nextHeartSeconds = config.heartFirstSpawnSeconds
        if (hearts.size < MAX_ACTIVE_HEARTS && lives < config.maximumLives &&
            (phase == RunPhase.FALLING || phase == RunPhase.LANDING_BUFFER) && heartClock >= nextHeartSeconds) {
            spawnHeart(nextPosition, brokenPlatforms)
            heartClock = 0f
            nextHeartSeconds = config.heartSpawnIntervalSeconds * (.78f + heartRandom.nextFloat() * .5f)
        }

        val activePickups = if (hearts.isEmpty()) pickups else pickups + hearts.map { it.pickup }
        activePickups.asSequence().filter { it.id !in collectedPickups && it.platformId !in brokenPlatforms }.filter { pickup ->
            val center = pickupCenterAt(pickup, elapsed)
            val segment = MotionVector3(nextPosition.x - state.position.x, nextPosition.y - state.position.y,
                nextPosition.z - state.position.z)
            val squaredLength = segment.x * segment.x + segment.y * segment.y + segment.z * segment.z
            val fraction = if (squaredLength > .000001f) (((center.x - state.position.x) * segment.x +
                (center.y - state.position.y) * segment.y + (center.z - state.position.z) * segment.z) /
                squaredLength).coerceIn(0f, 1f) else 1f
            val dx = state.position.x + segment.x * fraction - center.x
            val dy = state.position.y + segment.y * fraction - center.y
            val dz = state.position.z + segment.z * fraction - center.z
            dx * dx + dy * dy + dz * dz <= pickup.radius * pickup.radius
        }.forEach { pickup ->
            collectedPickups = collectedPickups + pickup.id
            if (pickup.kind != PickupKind.GOLD_COIN && pickup.kind != PickupKind.HEART) bonusScore += config.pickupPoints
            when (pickup.kind) {
                PickupKind.SHIELD -> shieldCharges += 1
                PickupKind.TIME_SLOW -> slowSeconds = config.timeSlowSeconds
                PickupKind.AIR_DASH -> airDashCharges += 1
                PickupKind.SAFETY_ROPE -> safetyRopeCharges = 1
                PickupKind.ABYSS_SHARD -> { abyssShards += 1; bonusScore += config.pickupPoints * 2 }
                PickupKind.ENERGY_CELL -> diveEnergy = (diveEnergy + 1).coerceAtMost(9)
                PickupKind.GOLD_COIN -> {
                    goldCoins = (goldCoins + 1).coerceAtMost(config.guardianCoinCost)
                    coinsCollected += 1
                }
                PickupKind.HEART -> {
                    lives = (lives + 1).coerceAtMost(config.maximumLives)
                    heartsHealed += 1
                }
            }
        }

        // Resolve visible pickups before hazards so a shield touched in the same frame is fair.
        if (phase != RunPhase.COMPLETE && invulnerability <= 0f && guardianSeconds <= 0f) {
            val hazard = hazards.firstOrNull { it.phaseAt(elapsed) == HazardPhase.ACTIVE && collides(nextPosition, it, elapsed, config) }
            if (hazard != null) {
                if (shieldCharges > 0) {
                    shieldCharges -= 1
                } else {
                    if (!config.testingUnlimitedLives) lives -= 1
                    combo = 0
                    damageHits += 1
                }
                invulnerability = config.damageInvulnerabilitySeconds
                lastHazardId = hazard.id
                if (lives <= 0) {
                    phase = RunPhase.FAILED
                    phaseSeconds = 0f
                    velocity = 0f
                }
            }
        }

        val lastContact = platformById(landedId)
        val rescue = lastContact?.takeIf { it.id !in brokenPlatforms }
            ?: platformById(checkpointId)?.takeIf { it.id !in brokenPlatforms }
        // Falling from a crumbling deck still gets a full attempt at its next
        // platform. Only the recovery destination moves to the intact deck.
        val lastSafeY = lastContact?.baseCenter?.y ?: runEntryPosition.y
        val fatalY = lastSafeY - config.maximumMissDistance
        val nextPrimaryY = platforms.asSequence().filter {
            it.id < ProceduralCourseGenerator.BONUS_ID_BASE && it.id !in brokenPlatforms &&
                it.baseCenter.y < lastSafeY - 0.08f
        }.maxOfOrNull { it.baseCenter.y }
        val terminalFallY = minOf(lastSafeY - themeCfg.terminalFallGraceDistance,
            nextPrimaryY?.minus(config.landingTolerance) ?: lastSafeY - themeCfg.terminalFallGraceDistance)
        val terminalFallMiss = velocity <= -themeCfg.maximumFallSpeed + 0.001f && nextPosition.y < terminalFallY
        val hitCoreFloor = phase == RunPhase.FALLING && nextPosition.y <= -CORE_FLOOR_DEPTH_METERS
        if (hitCoreFloor) {
            nextPosition = nextPosition.copy(y = -CORE_FLOOR_DEPTH_METERS)
            diveTargetId = null
            diveSeconds = 0f
        }
        if (hitCoreFloor || !diving && phase != RunPhase.FAILED && phase != RunPhase.COMPLETE &&
            (nextPosition.y < fatalY || terminalFallMiss)) {
            if (safetyRopeCharges > 0 && rescue != null) {
                val center = rescue.centerAt(elapsed)
                nextPosition = center.copy(y = center.y + config.respawnHeightAbovePlatform)
                landedId = rescue.id
                safetyRopeCharges = 0
                phase = RunPhase.LANDING_BUFFER
                awaitingDrop = true
                phaseSeconds = 0f
                velocity = 0f
                combo = 0
                inputCommitted = false
            } else {
                if (!config.testingUnlimitedLives) lives -= 1
                damageHits += 1
                combo = 0
                    inputCommitted = false
                if (lives <= 0) {
                    phase = RunPhase.FAILED
                    phaseSeconds = 0f
                    velocity = 0f
                } else {
                    val center = rescue?.centerAt(elapsed) ?: runEntryPosition
                    nextPosition = center.copy(y = center.y + config.respawnHeightAbovePlatform)
                    landedId = rescue?.id
                    phase = RunPhase.LANDING_BUFFER
                    awaitingDrop = true
                    phaseSeconds = 0f
                    velocity = 0f
                    invulnerability = config.damageInvulnerabilitySeconds
                }
            }
        }

        // Only a confirmed landing banks depth. Raw free-fall position must never award a
        // high score, otherwise ignoring every platform becomes the optimal strategy.
        val maximumDepth = if (safeLandings > state.safeLandings && landedId != null) {
            maxOf(state.maximumDepth, -platformsById.getValue(landedId).baseCenter.y)
        } else {
            state.maximumDepth
        }
        // Warn about a hazard a player can actually encounter in this fall.
        // Side branches and the passage above a held checkpoint stay quiet.
        val warningActive = phase == RunPhase.FALLING && hazards.any {
            val below = nextPosition.y - it.baseCenter.y
            if (below !in -it.halfExtents.y..HAZARD_WARNING_RADIUS_METERS || it.phaseAt(elapsed) != HazardPhase.WARNING) {
                false
            } else {
                val center = it.centerAt(elapsed)
                abs(center.x - nextPosition.x) <= it.halfExtents.x + 1.4f &&
                    abs(center.z - nextPosition.z) <= it.halfExtents.z + 1.4f
            }
        }
        state = state.copy(
            phase = phase,
            position = nextPosition,
            verticalVelocity = velocity,
            yawDegrees = normalizeDegrees(yaw),
            elapsedSeconds = elapsed,
            phaseSeconds = phaseSeconds,
            maximumDepth = maximumDepth,
            combo = combo,
            lastLandedPlatformId = landedId,
            lastIntactCheckpointId = checkpointId,
            lastLandingWasCentered = centered,
            lives = lives,
            invulnerabilitySeconds = invulnerability,
            brokenPlatformIds = brokenPlatforms,
            lastHazardId = lastHazardId,
            shieldCharges = shieldCharges,
            airDashCharges = airDashCharges,
            timeSlowSeconds = slowSeconds,
            collectedPickupIds = collectedPickups,
            safetyRopeCharges = safetyRopeCharges,
            abyssShards = abyssShards,
            bonusScore = bonusScore,
            score = maximumDepth.toInt() * config.depthPointsPerMeter + bonusScore,
            highestCombo = highestCombo,
            safeLandings = safeLandings,
            damageHits = damageHits,
            inputCommittedSinceLanding = inputCommitted,
            passiveLandingStreak = passiveLandingStreak,
            awaitingDrop = awaitingDrop && phase == RunPhase.LANDING_BUFFER,
            landingImpactSpeed = impactSpeed,
            diveEnergy = diveEnergy,
            diveTargetPlatformId = diveTargetId,
            diveSeconds = diveSeconds,
            skillsUsed = skillsUsed,
            goldCoins = goldCoins,
            coinsCollected = coinsCollected,
            guardianSeconds = if (phase == RunPhase.FAILED) 0f else guardianSeconds,
            guardianActivations = guardianActivations,
            warningActive = warningActive,
            heartsHealed = heartsHealed,
        )
        return state
    }

    /**
     * Trapezoidal lobby-walk profile over normalized time f ∈ [0,1]. The first and last
     * [ENTRY_RAMP_FRACTION] of the walk ramp root velocity with a smoothstep envelope
     * (zero velocity and zero acceleration at every joint), while the middle 70% holds a
     * constant pace that stays close to the authored 2.0 m/s RUN clip. Endpoints stay
     * exact: g(0)=0, g(1)=1, and the curve is symmetric around g(0.5)=0.5.
     */
    private fun entryEase(fraction: Float): Float {
        val f = fraction.coerceIn(0f, 1f)
        val p = ENTRY_RAMP_FRACTION
        val ramp = { u: Float -> u * u * u - 0.5f * u * u * u * u }
        return when {
            f <= p -> p * ramp(f / p) / (1f - p)
            f <= 1f - p -> (f - 0.5f * p) / (1f - p)
            else -> 1f - p * ramp((1f - f) / p) / (1f - p)
        }
    }

    /** Place one heart on a random intact, stationary deck 2-15 m below the player. */
    private fun spawnHeart(position: MotionVector3, broken: Set<Int>) {
        val candidates = primaryRoute.filter { platform ->
            platform.kind == PlatformKind.NORMAL && platform.movementAmplitude <= 0f &&
                platform.id !in broken &&
                platform.baseCenter.y <= position.y - 2f && platform.baseCenter.y >= position.y - 15f
        }
        if (candidates.isEmpty()) return
        val host = candidates[heartRandom.nextInt(candidates.size)]
        val x = host.baseCenter.x + (heartRandom.nextFloat() * 2f - 1f) * host.halfWidth * .5f
        val z = host.baseCenter.z + (heartRandom.nextFloat() * 2f - 1f) * host.halfDepth * .5f
        hearts += ActiveHeart(RunPickup(
            id = HEART_ID_BASE + heartsSpawned++,
            kind = PickupKind.HEART,
            center = MotionVector3(x, host.baseCenter.y + .32f, z),
            radius = .62f,
        ))
    }

    private fun collides(position: MotionVector3, hazard: RunHazard, elapsed: Float, config: FallingRunConfig): Boolean {
        val center = hazard.centerAt(elapsed)
        return abs(position.x - center.x) <= hazard.halfExtents.x + config.playerCollisionRadius &&
            abs(position.y - center.y) <= hazard.halfExtents.y + config.playerCollisionRadius &&
            abs(position.z - center.z) <= hazard.halfExtents.z + config.playerCollisionRadius
    }

    private fun crossedPlatform(
        from: MotionVector3,
        to: MotionVector3,
        platform: RunPlatform,
        elapsed: Float,
        config: FallingRunConfig,
    ): Boolean {
        val center = platform.centerAt(elapsed)
        if (from.y < center.y || to.y > center.y) return false
        val descent = from.y - to.y
        val t = if (descent > .0001f) ((from.y - center.y) / descent).coerceIn(0f, 1f) else 1f
        return abs(from.x + (to.x - from.x) * t - center.x) <= platform.halfWidth + config.landingTolerance &&
            abs(from.z + (to.z - from.z) * t - center.z) <= platform.halfDepth + config.landingTolerance
    }

    private fun horizontalVelocity(input: PlayerInputFrame, yaw: Float, config: FallingRunConfig): MotionVector2 {
        val stick = radialDeadZone(input.moveStick, config.stickDeadZone)
        val forward = horizontalForward(input.headPose.rotation)
        val right = MotionVector2(-forward.y, forward.x)
        val localX = right.x * stick.x + forward.x * stick.y
        val localZ = right.y * stick.x + forward.y * stick.y
        val radians = Math.toRadians(yaw.toDouble())
        return MotionVector2(
            (localX * cos(radians) - localZ * sin(radians)).toFloat() * config.horizontalSpeed,
            (localX * sin(radians) + localZ * cos(radians)).toFloat() * config.horizontalSpeed,
        )
    }

    private fun updateYaw(value: Float, dt: Float, mode: TurnMode): Float = when (mode) {
        is TurnMode.Smooth -> {
            snapLatched = false
            state.yawDegrees + axisDeadZone(value, 0.18f) * mode.degreesPerSecond * dt
        }
        is TurnMode.Snap -> {
            val active = abs(value) >= mode.threshold
            val result = if (active && !snapLatched) {
                state.yawDegrees + if (value > 0f) mode.degrees else -mode.degrees
            } else state.yawDegrees
            snapLatched = active
            result
        }
    }

    private fun radialDeadZone(value: MotionVector2, deadZone: Float): MotionVector2 {
        val magnitude = sqrt(value.x * value.x + value.y * value.y)
        if (magnitude <= deadZone) return MotionVector2()
        val adjusted = ((magnitude - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
        return MotionVector2(value.x / magnitude * adjusted, value.y / magnitude * adjusted)
    }

    private fun axisDeadZone(value: Float, deadZone: Float): Float =
        if (abs(value) <= deadZone) 0f
        else ((abs(value) - deadZone) / (1f - deadZone)).coerceIn(0f, 1f) * if (value < 0f) -1f else 1f

    private fun horizontalForward(q: MotionQuaternion): MotionVector2 {
        val x = -(2f * (q.x * q.z + q.w * q.y))
        val z = -(1f - 2f * (q.x * q.x + q.y * q.y))
        val length = sqrt(x * x + z * z)
        return if (length < 0.0001f || !length.isFinite()) MotionVector2(0f, -1f) else MotionVector2(x / length, z / length)
    }

    private fun normalizeDegrees(value: Float): Float {
        var result = value % 360f
        if (result > 180f) result -= 360f
        if (result <= -180f) result += 360f
        return result
    }

    companion object {
        val RUN_ENTRY_POSITION = MotionVector3(-1.65f, 0f, -2.15f)
        const val CORE_DEPTH_METERS = 720f
        const val CORE_FLOOR_DEPTH_METERS = 720.08f
        const val HEART_ID_BASE = 400_000
        private const val MAX_ACTIVE_HEARTS = 2

        /** Each end of the entry walk spends this fraction of the duration ramping velocity;
         *  0.15 → 0.203 s ramps at T=1.35 s, plateau pace 2.36 m/s, peak acceleration 1.78 g. */
        const val ENTRY_RAMP_FRACTION = 0.15f

        /** At most the following two platform levels can raise a fall warning. */
        const val HAZARD_WARNING_RADIUS_METERS = 7f

        fun samplePlatforms(): List<RunPlatform> = listOf(
            RunPlatform(1, MotionVector3(0f, -3f, -0.4f), 1.1f, 1.1f, CaveTheme.SEDIMENTARY_CAVERNS, PlatformKind.NORMAL),
            RunPlatform(2, MotionVector3(0.6f, -6f, -0.6f), 1f, 1f, CaveTheme.SEDIMENTARY_CAVERNS),
            RunPlatform(3, MotionVector3(-0.5f, -9f, -0.9f), 0.95f, 0.95f, CaveTheme.SEDIMENTARY_CAVERNS, PlatformKind.CRUMBLING),
            RunPlatform(4, MotionVector3(0.7f, -12f, -0.5f), 0.85f, 0.85f, CaveTheme.SEDIMENTARY_CAVERNS, PlatformKind.BOUNCE),
            RunPlatform(5, MotionVector3(-0.8f, -15f, -0.8f), 0.78f, 0.78f, CaveTheme.ABANDONED_MINE, PlatformKind.MOVING, 0.35f, 1.1f),
            RunPlatform(6, MotionVector3(0.8f, -18f, -0.5f), 0.72f, 0.72f, CaveTheme.ABANDONED_MINE, PlatformKind.MOVING, 0.5f, 1.35f),
            RunPlatform(7, MotionVector3(-0.6f, -21f, -0.9f), 0.68f, 0.68f, CaveTheme.ABANDONED_MINE, PlatformKind.CRUMBLING),
            RunPlatform(8, MotionVector3(0.5f, -24f, -0.5f), 0.62f, 0.62f, CaveTheme.ABANDONED_MINE, PlatformKind.BOUNCE),
        )

        fun sampleHazards(): List<RunHazard> = listOf(
            RunHazard(1, HazardKind.SPIKES, MotionVector3(-1.45f, -5.2f, -0.6f), MotionVector3(0.3f, 0.3f, 0.45f), CaveTheme.SEDIMENTARY_CAVERNS),
            RunHazard(2, HazardKind.PENDULUM, MotionVector3(0f, -10.5f, -0.7f), MotionVector3(0.22f, 0.7f, 0.3f), CaveTheme.SEDIMENTARY_CAVERNS, 1.45f, 1.4f),
            RunHazard(3, HazardKind.FLAME, MotionVector3(1.35f, -17f, -0.5f), MotionVector3(0.35f, 0.8f, 0.4f), CaveTheme.ABANDONED_MINE),
        )

        fun samplePickups(): List<RunPickup> = listOf(
            RunPickup(1, PickupKind.SHIELD, MotionVector3(0.55f, -5.45f, -0.55f)),
            RunPickup(2, PickupKind.TIME_SLOW, MotionVector3(-0.45f, -11.4f, -0.65f)),
            RunPickup(3, PickupKind.AIR_DASH, MotionVector3(-0.75f, -17.4f, -0.55f)),
        )
    }
}

/** Per-theme physics tweaks applied on top of FallingRunConfig base values.
 *  Gravity is adjusted to simulate local shaft conditions (colder → stiffer,
 *  denser core → heavier terminal fall). All shifts are small so the base
 *  tuning remains authoritative for casual play. */
data class ThemePhysicsShift(
    val gravityShift: Float = 0f,
    val maximumFallSpeedShift: Float = 0f,
    val horizontalSpeedShift: Float = 0f,
    val terminalGraceShift: Float = 0f,
) {
    companion object {
        val NONE = ThemePhysicsShift()
    }
}

private val THEME_PHYSICS: Map<CaveTheme, ThemePhysicsShift> = mapOf(
    CaveTheme.SEDIMENTARY_CAVERNS to ThemePhysicsShift(gravityShift = -0.4f, terminalGraceShift = 0.2f),
    CaveTheme.FROZEN_PERMAFROST to ThemePhysicsShift(gravityShift = -0.2f, horizontalSpeedShift = -0.3f),
    CaveTheme.ABANDONED_MINE to ThemePhysicsShift(horizontalSpeedShift = 0.2f),
    CaveTheme.LAVA_RIFT to ThemePhysicsShift(gravityShift = 0.3f, maximumFallSpeedShift = 0.6f),
    CaveTheme.GRANITE_MANTLE to ThemePhysicsShift(gravityShift = 0.2f, maximumFallSpeedShift = 0.4f),
    CaveTheme.ANCIENT_RUINS to ThemePhysicsShift(horizontalSpeedShift = 0.3f, terminalGraceShift = -0.2f),
    CaveTheme.CORE_ANOMALY to ThemePhysicsShift(gravityShift = 0.5f, maximumFallSpeedShift = 0.9f, horizontalSpeedShift = 0.2f),
    CaveTheme.INFINITE_ABYSS to ThemePhysicsShift(gravityShift = 0.7f, maximumFallSpeedShift = 1.2f, terminalGraceShift = -0.5f),
)

fun FallingRunConfig.withTheme(theme: CaveTheme): FallingRunConfig {
    return withShift(THEME_PHYSICS.getValue(theme))
}

internal fun FallingRunConfig.withDepth(depth: Float): FallingRunConfig {
    val passage = GeologicalPassage.at(depth)
    if (passage.upper == passage.lower) return withTheme(passage.upper)
    val a = THEME_PHYSICS.getValue(passage.upper)
    val b = THEME_PHYSICS.getValue(passage.lower)
    fun lerp(first: Float, last: Float) = first + (last - first) * passage.fraction
    return withShift(ThemePhysicsShift(
        gravityShift = lerp(a.gravityShift, b.gravityShift),
        maximumFallSpeedShift = lerp(a.maximumFallSpeedShift, b.maximumFallSpeedShift),
        horizontalSpeedShift = lerp(a.horizontalSpeedShift, b.horizontalSpeedShift),
        terminalGraceShift = lerp(a.terminalGraceShift, b.terminalGraceShift),
    ))
}

private fun FallingRunConfig.withShift(v: ThemePhysicsShift): FallingRunConfig {
    return copy(
        gravity = (gravity + v.gravityShift).coerceIn(4.5f, 9.5f),
        maximumFallSpeed = (maximumFallSpeed + v.maximumFallSpeedShift).coerceIn(4f, 11f),
        horizontalSpeed = (horizontalSpeed + v.horizontalSpeedShift).coerceIn(1.2f, 3.2f),
        terminalFallGraceDistance = (terminalFallGraceDistance + v.terminalGraceShift).coerceIn(1f, 3.5f),
    )
}
