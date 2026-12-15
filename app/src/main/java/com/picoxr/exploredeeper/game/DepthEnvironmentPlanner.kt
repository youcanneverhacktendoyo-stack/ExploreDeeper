package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.roundToInt
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

data class EnvironmentTilePlacement(
    val theme: CaveTheme,
    val position: MotionVector3,
    val yawDegrees: Float,
    val scale: MotionVector3 = MotionVector3(1f, 1f, 1f),
)

object DepthEnvironmentPlanner {
    const val SLOTS_PER_THEME = 18
    const val SHELL_SLOTS = 5
    const val SHELL_HEIGHT = 24.32f
    private const val TILE_STEP = 7.6f
    private val wallAngles = floatArrayOf(270f, 90f, 210f, 150f, 330f, 30f)
    private val generator = ProceduralCourseGenerator()

    fun placement(theme: CaveTheme, slot: Int, depth: Float): EnvironmentTilePlacement? {
        require(slot in 0 until SLOTS_PER_THEME)
        val wall = slot % 6
        val layer = slot / 6 - 1
        val band = (depth / TILE_STEP).roundToInt() + layer
        val tileDepth = band * TILE_STEP
        if (tileDepth < -TILE_STEP || tileDepth > 724f) return null
        if (generator.themeAt(tileDepth.coerceAtLeast(0f)) != theme) return null
        val variation = ((band * 37 + wall * 17) % 31 + 31) % 31 / 30f
        val verticalVariation = ((band * 19 + wall * 11) % 23 + 23) % 23 / 22f
        val angle = Math.toRadians((wallAngles[wall] + (variation - .5f) * 10f).toDouble())
        val horizontal = sin(angle).toFloat()
        val longitudinal = cos(angle).toFloat()
        val yaw = -Math.toDegrees(atan2(-horizontal / ShaftBoundary.RADIUS_X,
            -longitudinal / ShaftBoundary.RADIUS_Z).toDouble()).toFloat()
        return EnvironmentTilePlacement(theme,
            MotionVector3(ShaftBoundary.CENTER_X + horizontal * ShaftBoundary.RADIUS_X,
                -tileDepth + (verticalVariation - .5f) * 2.2f,
                ShaftBoundary.CENTER_Z + longitudinal * ShaftBoundary.RADIUS_Z), yaw,
            MotionVector3(.80f + variation * .24f, .82f + verticalVariation * .18f, 1f))
    }

    fun shellCenter(slot: Int, depth: Float): MotionVector3? {
        require(slot in 0 until SHELL_SLOTS)
        val band = floor(depth.coerceAtLeast(0f) / SHELL_HEIGHT).toInt() + slot - 2
        // Above zero belongs to the closed Blender entrance vault.
        if (band < 0 || band * SHELL_HEIGHT > 748f) return null
        return MotionVector3(ShaftBoundary.CENTER_X, -(band + .5f) * SHELL_HEIGHT, ShaftBoundary.CENTER_Z)
    }

    fun activeTheme(depth: Float): CaveTheme = generator.themeAt(depth.coerceAtLeast(0f))
}
