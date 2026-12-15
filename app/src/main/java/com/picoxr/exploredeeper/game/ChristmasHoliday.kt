package com.picoxr.exploredeeper.game

/**
 * Seasonal Christmas grotto layered over the entrance of the validated 720 m
 * course.  This is deliberately a view/seasonal overlay, not a ninth biome:
 * the eight geological bands, their hazard mix, and the platform validation
 * contracts stay untouched.
 */
object ChristmasHoliday {
    const val DISPLAY_NAME = "圣诞奇境 · 雪松竖井"

    /** The grotto is fully dressed from the well lip down to this depth. */
    const val FULL_DEPTH = 34f

    /** Decorative tiles and snow finish fading out by this depth. */
    const val DEPTH_LIMIT = 58f

    /** HUD uses the seasonal name a little deeper than the visible snow line. */
    const val LABEL_DEPTH = 68f

    fun weight(depth: Float): Float {
        if (depth <= FULL_DEPTH) return 1f
        if (depth >= DEPTH_LIMIT) return 0f
        val t = ((DEPTH_LIMIT - depth) / (DEPTH_LIMIT - FULL_DEPTH)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun isActive(depth: Float): Boolean = depth < DEPTH_LIMIT

    fun labelDepth(depth: Float): Boolean = depth < LABEL_DEPTH

    /**
     * The glowing guide star drifts toward the next guaranteed landing.  Only
     * the validated primary route is considered; bonus branches stay optional.
     */
    fun guidePlatform(
        platforms: List<RunPlatform>,
        depth: Float,
        brokenPlatformIds: Set<Int> = emptySet(),
    ): RunPlatform? = platforms.asSequence()
        .filter { it.id < ProceduralCourseGenerator.BONUS_ID_BASE }
        .filter { it.id !in brokenPlatformIds }
        .filter { -it.baseCenter.y > depth + 0.35f }
        .minByOrNull { -it.baseCenter.y }
}
