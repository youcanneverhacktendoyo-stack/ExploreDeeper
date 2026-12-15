package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor

/** Radial samples produced with the same Blender function as the shipped shaft mesh. */
class ShaftWallProfile private constructor(
    private val spokes: Int,
    private val rows: Int,
    private val step: Float,
    private val coordinates: FloatArray,
) {
    fun wallZ(x: Float, depth: Float, direction: Float): Float {
        val localX = x - ShaftBoundary.CENTER_X
        val b = (depth / step).coerceIn(0f, (rows - 1).toFloat())
        val v = floor(b).toInt()
        val v1 = (v + 1).coerceAtMost(rows - 1)
        val fraction = b - v
        fun sample(spoke: Int, axis: Int): Float {
            val lower = coordinates[(v * spokes + spoke) * 2 + axis]
            val higher = coordinates[(v1 * spokes + spoke) * 2 + axis]
            return lower + (higher - lower) * fraction
        }
        var farthest = 0f
        var fromX = sample(spokes - 1, 0)
        var fromZ = sample(spokes - 1, 1)
        repeat(spokes) { spoke ->
            val toX = sample(spoke, 0)
            val toZ = sample(spoke, 1)
            if (localX >= minOf(fromX, toX) && localX < maxOf(fromX, toX)) {
                val at = (localX - fromX) / (toX - fromX)
                farthest = maxOf(farthest, (fromZ + at * (toZ - fromZ)) * direction)
            }
            fromX = toX
            fromZ = toZ
        }
        return ShaftBoundary.CENTER_Z + farthest * direction
    }

    companion object {
        fun read(input: InputStream): ShaftWallProfile {
            val bytes = input.use { it.readBytes() }
            require(bytes.size >= 16)
            require(bytes.copyOfRange(0, 4).contentEquals("EDW2".encodeToByteArray()))
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).apply { position(4) }
            val spokes = buf.int
            val rows = buf.int
            val step = buf.float
            require(spokes in 8..256 && rows in 2..4096 && step.isFinite() && step > 0f)
            require(buf.remaining() == 8 * spokes * rows)
            return ShaftWallProfile(spokes, rows, step, FloatArray(spokes * rows * 2) {
                buf.float.also { coordinate -> require(coordinate.isFinite() && abs(coordinate) < 32f) }
            })
        }
    }
}

data class StructuralSpan(val seat: MotionVector3, val embed: MotionVector3)

data class PlatformMount(
    val left: StructuralSpan,
    val right: StructuralSpan,
    val railsCenter: MotionVector3?,
    val railsLength: Float,
)

object PlatformInfrastructurePlanner {
    const val GUIDE_HEIGHT_BELOW_SURFACE = .41f

    fun mount(platform: RunPlatform, profile: ShaftWallProfile): PlatformMount {
        val center = platform.baseCenter
        val sliding = platform.movementAmplitude > 0f && platform.movementSpeed > 0f
        val embedY = center.y - 1.02f
        val side = when {
            abs(center.z - ShaftBoundary.CENTER_Z) >= .45f -> if (center.z > ShaftBoundary.CENTER_Z) 1f else -1f
            // Put center-lane brackets into the nearer face instead of spanning
            // a side chamber that the player is meant to see through.
            profile.wallZ(center.x, -embedY, 1f) - center.z <=
                center.z - profile.wallZ(center.x, -embedY, -1f) -> 1f
            else -> -1f
        }
        val spread = if (sliding) platform.movementAmplitude + platform.halfWidth * .19f else platform.halfWidth * .61f
        fun span(x: Float) = StructuralSpan(
            MotionVector3(x, center.y - if (sliding) .53f else .26f,
                center.z + side * platform.halfDepth * if (sliding) .572f else .23f),
            MotionVector3(x, embedY, profile.wallZ(x, -embedY, side) + side * .52f),
        )
        return PlatformMount(
            left = span(center.x - spread),
            right = span(center.x + spread),
            railsCenter = if (sliding) center.copy(y = center.y - GUIDE_HEIGHT_BELOW_SURFACE) else null,
            railsLength = if (sliding) 2f * (platform.movementAmplitude + platform.halfWidth * .53f + .11f) else 0f,
        )
    }
}
