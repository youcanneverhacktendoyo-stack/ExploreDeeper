package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.abs
import kotlin.random.Random

data class GeneratedCourse(
    val seed: Long,
    val platforms: List<RunPlatform>,
    val hazards: List<RunHazard>,
    val pickups: List<RunPickup>,
    val safeLayerDepths: List<Int>,
)

data class CourseValidation(val isPassable: Boolean, val firstInvalidPlatformId: Int? = null)

/** Per-theme distribution profile — controls how platforms/hazards/pickups distribute inside each
 *  of the 8 cave layers. Multipliers / period dividers so the generator stays deterministic. */
data class ThemeDistribution(
    val crumbleEvery: Int,
    val bounceEvery: Int,
    val movingEvery: Int,
    val hazardEvery: Int,
    val hazardAmplitudeMult: Float = 1f,
    val hazardSpeedMult: Float = 1f,
    val hazardExtentsMult: Float = 1f,
    val preferredHazard: HazardKind? = null,
    val pickupExtraEvery: Int = 11,
    val pickupBias: Map<PickupKind, Float> = emptyMap(),
) {
    init {
        require(crumbleEvery > 0 && bounceEvery > 0 && movingEvery > 0 && hazardEvery > 0)
    }
}

/** Deterministic vertical course builder. The primary route is created first and is always validated. */
class ProceduralCourseGenerator(
    private val maxDepthMeters: Int = 720,
    private val verticalStepMeters: Float = 3.4f,
) {
    fun generate(seed: Long = DEFAULT_SEED): GeneratedCourse {
        val random = Random(seed)
        val platforms = mutableListOf<RunPlatform>()
        val hazards = mutableListOf<RunHazard>()
        val pickups = mutableListOf<RunPickup>()
        val safeLayers = mutableListOf<Int>()
        var depth = verticalStepMeters
        var x = FallingRunController.RUN_ENTRY_POSITION.x
        var z = FallingRunController.RUN_ENTRY_POSITION.z
        var id = 1
        var branchId = BONUS_ID_BASE

        while (depth <= maxDepthMeters) {
            val coreArrival = depth == FallingRunController.CORE_DEPTH_METERS
            val tutorial = id <= TUTORIAL_DECKS
            val milestone = coreArrival || depth.toInt() / 100 > (depth - verticalStepMeters).toInt() / 100
            if (milestone && !coreArrival) safeLayers += (depth.toInt() / 100) * 100
            val difficulty = (depth / maxDepthMeters).coerceIn(0f, 1f)
            // Alternate across the shaft instead of stacking broad platforms almost
            // vertically. The guaranteed route remains reachable, but standing still no
            // longer chains automatic landings through the whole course.
            val direction = if (id % 2 == 0) 1f else -1f
            val shift = 1.18f + random.nextFloat() * (0.28f + difficulty * 0.16f)
            val proposedX = x + direction * shift
            x = when {
                milestone -> (x + direction * 0.95f).coerceIn(PRIMARY_MIN_X, PRIMARY_MAX_X)
                proposedX < PRIMARY_MIN_X || proposedX > PRIMARY_MAX_X ->
                    (x - direction * shift).coerceIn(PRIMARY_MIN_X, PRIMARY_MAX_X)
                else -> proposedX
            }
            if (tutorial) x = FallingRunController.RUN_ENTRY_POSITION.x + when (id) { 2 -> .34f; else -> 0f }
            z = if (milestone || tutorial) FallingRunController.RUN_ENTRY_POSITION.z else
                (FallingRunController.RUN_ENTRY_POSITION.z + random.nextFloat() * 0.8f - 0.4f)
            val halfSize = if (coreArrival) 1.7f else if (milestone) 1.35f else if (tutorial) 1.16f
                else (0.96f - difficulty * 0.34f).coerceAtLeast(0.58f)
            val profile = THEME_PROFILES[themeAt(depth)]!!
            val kind = when {
                milestone || tutorial -> PlatformKind.NORMAL
                id % profile.bounceEvery == 0 -> PlatformKind.BOUNCE
                id % profile.crumbleEvery == 0 -> PlatformKind.CRUMBLING
                id >= profile.movingEvery && id % profile.movingEvery == 0 -> PlatformKind.MOVING
                else -> PlatformKind.NORMAL
            }
            val primaryMoves = !tutorial && !milestone && id % 3 != 0
            val platform = RunPlatform(
                id = id,
                baseCenter = MotionVector3(x, -depth, z),
                halfWidth = halfSize,
                halfDepth = halfSize,
                theme = themeAt(depth),
                kind = kind,
                // Linear metres/second, not angular frequency. A 0.7-1.0 m half-range
                // gives a readable 1.4-2.0 m sweep and takes roughly 4-5 seconds
                // between reflections instead of jittering at the lane edge.
                movementAmplitude = if (primaryMoves) 0.68f + difficulty * 0.34f else 0f,
                movementSpeed = if (primaryMoves) 0.30f + difficulty * 0.16f else 0f,
            )
            platforms += platform
            if (id % 3 == 0) pickups += RunPickup(
                id = 200_000 + id,
                kind = PickupKind.ENERGY_CELL,
                center = platform.baseCenter.copy(y = platform.baseCenter.y + .32f),
                radius = .58f,
            )
            pickups += RunPickup(
                id = 300_000 + id,
                kind = PickupKind.GOLD_COIN,
                center = platform.baseCenter.copy(x = platform.baseCenter.x + .34f, y = platform.baseCenter.y + .26f),
                radius = .65f,
                platformId = platform.id,
            )
            if (coreArrival) break

            // Every vertical layer presents an actual choice: the guaranteed primary route
            // plus 0-3 optional landings. Early layers stay readable; deeper layers become
            // denser and more tactical without invalidating the validated primary route.
            val maximumChoices = when {
                milestone -> 3
                depth < 100f -> 2
                depth < 300f -> 3
                else -> 4
            }
            val choiceCount = if (milestone) 3 else 2 + random.nextInt(maximumChoices - 1)
            repeat(choiceCount - 1) { branchIndex ->
                val side = if ((branchIndex + id) % 2 == 0) -1f else 1f
                val laneOffset = 2.05f + branchIndex * 0.9f + random.nextFloat() * 0.42f
                val branchKind = when {
                    milestone -> PlatformKind.NORMAL
                    (id + branchIndex) % 7 == 0 -> PlatformKind.BOUNCE
                    (id + branchIndex) % 3 == 0 -> PlatformKind.CRUMBLING
                    else -> PlatformKind.MOVING
                }
                val branchHalfWidth = if (milestone) 0.82f else
                    (halfSize * (0.62f - branchIndex * 0.05f)).coerceAtLeast(0.42f)
                val branchHalfDepth = if (milestone) 0.76f else
                    (halfSize * 0.62f).coerceAtLeast(0.44f)
                val branchAmplitude = if (milestone) 0f else
                    0.92f + difficulty * 0.42f + branchIndex * 0.08f
                val branchCenterMin = SHAFT_INNER_MIN_X + branchHalfWidth + branchAmplitude
                val branchCenterMax = SHAFT_INNER_MAX_X - branchHalfWidth - branchAmplitude
                val branchZOffset = BRANCH_Z_OFFSETS[branchIndex]
                platforms += RunPlatform(
                    id = branchId++,
                    baseCenter = MotionVector3(
                        (x + side * laneOffset).coerceIn(branchCenterMin, branchCenterMax),
                        -depth - branchIndex * 0.16f,
                        (z + branchZOffset).coerceIn(BRANCH_MIN_Z, BRANCH_MAX_Z),
                    ),
                    halfWidth = branchHalfWidth,
                    halfDepth = branchHalfDepth,
                    theme = platform.theme,
                    kind = branchKind,
                    movementAmplitude = branchAmplitude,
                    movementSpeed = if (milestone) 0f else
                        0.34f + difficulty * 0.18f + branchIndex * 0.025f,
                    riskTier = 1 + branchIndex + (depth / 300f).toInt(),
                )
            }

            if (!milestone && id > 3 && id % profile.hazardEvery == 0) {
                val hazardKind = run {
                    val preferred = profile.preferredHazard
                    if (preferred != null && id % 8 != 0) preferred else when ((id / 4) % 3) {
                        0 -> HazardKind.SPIKES
                        1 -> HazardKind.PENDULUM
                        else -> HazardKind.FLAME
                    }
                }
                val hazardX = if (hazardKind == HazardKind.PENDULUM) 0f else
                    x + if (id % 8 == 0) halfSize * 0.62f else -halfSize * 0.62f
                val baseExtents = when (hazardKind) {
                    HazardKind.SPIKES -> MotionVector3(0.22f, 0.3f, 0.3f)
                    HazardKind.PENDULUM -> MotionVector3(0.2f, 0.65f, 0.24f)
                    HazardKind.FLAME -> MotionVector3(0.24f, 0.72f, 0.3f)
                    HazardKind.FROST_FIELD -> MotionVector3(0.62f, 0.12f, 0.52f)
                    HazardKind.LAVA_POOL -> MotionVector3(0.58f, 0.14f, 0.5f)
                }
                hazards += RunHazard(
                    id = hazards.size + 1,
                    kind = hazardKind,
                    baseCenter = MotionVector3(hazardX, -depth + 0.48f, z),
                    halfExtents = MotionVector3(
                        baseExtents.x * profile.hazardExtentsMult,
                        baseExtents.y * profile.hazardExtentsMult,
                        baseExtents.z * profile.hazardExtentsMult,
                    ),
                    theme = platform.theme,
                    movementAmplitude = (if (hazardKind == HazardKind.PENDULUM) 1.1f + difficulty * 0.4f else 0f) * profile.hazardAmplitudeMult,
                    movementSpeed = (1.05f + difficulty * 0.7f) * profile.hazardSpeedMult,
                )
            }
            if (!milestone && id % profile.pickupExtraEvery == 0) {
                // Routine utility pickups cycle through the five non-coin kinds. Every third
                // slot takes the theme's bias (e.g. air dash in permafrost, time slow in the
                // mine, safety rope in the abyss) so each biome plays differently.
                val routineIndex = id / profile.pickupExtraEvery
                val kind = routinePickupKind(platform.theme, routineIndex)
                pickups += RunPickup(
                    id = pickups.size + 1,
                    kind = kind,
                    center = MotionVector3(x, -depth + 0.9f, z),
                )
            }
            id++
            val nextDepth = depth + verticalStepMeters
            depth = if (maxDepthMeters.toFloat() == FallingRunController.CORE_DEPTH_METERS && nextDepth > maxDepthMeters &&
                maxDepthMeters - depth > .35f) maxDepthMeters.toFloat() else nextDepth
        }

        val course = GeneratedCourse(seed, platforms, hazards, pickups, safeLayers)
        check(validate(course).isPassable) { "Generated course $seed is not passable" }
        return course
    }

    fun validate(course: GeneratedCourse): CourseValidation {
        var previous = FallingRunController.RUN_ENTRY_POSITION
        course.platforms.filter { it.id < BONUS_ID_BASE }.forEach { platform ->
            val verticalGap = previous.y - platform.baseCenter.y
            val horizontalGap = maxOf(
                abs(previous.x - platform.baseCenter.x) - platform.halfWidth,
                abs(previous.z - platform.baseCenter.z) - platform.halfDepth,
            )
            if (verticalGap <= 0f || verticalGap > 4.25f || horizontalGap > 1.3f) {
                return CourseValidation(false, platform.id)
            }
            previous = platform.baseCenter
        }
        return CourseValidation(true)
    }

    /** Instance delegate retained for existing callers/tests; the mapping itself is stateless. */
    public fun themeAt(depth: Float): CaveTheme = themeAtDepth(depth)

    companion object {
        const val TUTORIAL_DECKS = 3
        const val DEFAULT_SEED = 20260923L

        /** Pure depth → theme mapping. Safe to call without allocating a generator. */
        fun themeAtDepth(depth: Float): CaveTheme = when {
            depth < 80f -> CaveTheme.SEDIMENTARY_CAVERNS
            depth < 160f -> CaveTheme.FROZEN_PERMAFROST
            depth < 250f -> CaveTheme.ABANDONED_MINE
            depth < 360f -> CaveTheme.LAVA_RIFT
            depth < 460f -> CaveTheme.GRANITE_MANTLE
            depth < 560f -> CaveTheme.ANCIENT_RUINS
            depth < 660f -> CaveTheme.CORE_ANOMALY
            else -> CaveTheme.INFINITE_ABYSS
        }
        const val BONUS_ID_BASE = 10_000
        const val SHAFT_INNER_MIN_X = -6.45f
        const val SHAFT_INNER_MAX_X = 3.15f

        /** Utility pickups that may appear in the routine slots away from platforms.
         *  Energy cells and coins are generated by their own dedicated rules. */
        val PICKUP_ROUTINE_KINDS: List<PickupKind> = listOf(
            PickupKind.SHIELD, PickupKind.TIME_SLOW, PickupKind.AIR_DASH,
            PickupKind.SAFETY_ROPE, PickupKind.ABYSS_SHARD,
        )

        /** Deterministic kind for routine pickup slot [routineIndex] inside [theme].
         *  Every third slot takes the theme's preferred pickup; the rest cycle evenly. */
        fun routinePickupKind(theme: CaveTheme, routineIndex: Int): PickupKind {
            val bias = THEME_PROFILES[theme]?.pickupBias?.entries?.maxByOrNull { it.value }?.key
            return if (bias != null && routineIndex % 3 == 0) bias else
                PICKUP_ROUTINE_KINDS[routineIndex % PICKUP_ROUTINE_KINDS.size]
        }
        private const val PRIMARY_MIN_X = -4.25f
        private const val PRIMARY_MAX_X = 0.95f
        private const val BRANCH_MIN_Z = -6.1f
        private const val BRANCH_MAX_Z = 1.8f
        private val BRANCH_Z_OFFSETS = floatArrayOf(-2.35f, 2.35f, -3.75f)

        /** Distinct hazard / platform / pickup distributions per cave theme.
         *  Read by both the generator (data layer) and the controller (physics layer). */
        val THEME_PROFILES: Map<CaveTheme, ThemeDistribution> = mapOf(
            CaveTheme.SEDIMENTARY_CAVERNS to ThemeDistribution(
                crumbleEvery = 15, bounceEvery = 13, movingEvery = 4, hazardEvery = 3,
                hazardExtentsMult = 1.1f, hazardAmplitudeMult = 0.9f, preferredHazard = HazardKind.SPIKES,
            ),
            CaveTheme.FROZEN_PERMAFROST to ThemeDistribution(
                crumbleEvery = 10, bounceEvery = 14, movingEvery = 3, hazardEvery = 3,
                hazardExtentsMult = 1.3f, hazardSpeedMult = 0.7f, preferredHazard = HazardKind.FROST_FIELD,
                pickupBias = mapOf(PickupKind.AIR_DASH to 2f),
            ),
            CaveTheme.ABANDONED_MINE to ThemeDistribution(
                crumbleEvery = 9, bounceEvery = 8, movingEvery = 4, hazardEvery = 3,
                hazardAmplitudeMult = 1.5f, preferredHazard = HazardKind.PENDULUM,
                pickupBias = mapOf(PickupKind.TIME_SLOW to 2f),
            ),
            CaveTheme.LAVA_RIFT to ThemeDistribution(
                crumbleEvery = 11, bounceEvery = 13, movingEvery = 4, hazardEvery = 3,
                hazardExtentsMult = 1.2f, hazardSpeedMult = 1.2f, preferredHazard = HazardKind.LAVA_POOL,
                pickupBias = mapOf(PickupKind.ABYSS_SHARD to 2f),
            ),
            CaveTheme.GRANITE_MANTLE to ThemeDistribution(
                crumbleEvery = 5, bounceEvery = 13, movingEvery = 4, hazardEvery = 3,
                hazardSpeedMult = 1.1f,
                pickupBias = mapOf(PickupKind.AIR_DASH to 2f),
            ),
            CaveTheme.ANCIENT_RUINS to ThemeDistribution(
                crumbleEvery = 10, bounceEvery = 9, movingEvery = 3, hazardEvery = 2,
                hazardAmplitudeMult = 1.3f, preferredHazard = HazardKind.PENDULUM,
            ),
            CaveTheme.CORE_ANOMALY to ThemeDistribution(
                crumbleEvery = 9, bounceEvery = 13, movingEvery = 3, hazardEvery = 2,
                hazardSpeedMult = 1.4f, hazardAmplitudeMult = 1.3f, hazardExtentsMult = 1.15f,
            ),
            CaveTheme.INFINITE_ABYSS to ThemeDistribution(
                crumbleEvery = 6, bounceEvery = 13, movingEvery = 3, hazardEvery = 2,
                hazardAmplitudeMult = 1.4f, hazardSpeedMult = 0.8f,
                pickupBias = mapOf(PickupKind.SAFETY_ROPE to 3f),
            ),
        )
    }
}
