package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.sqrt

/** Contact surface shared with the continuous cavern. All coordinates are in course space. */
object ShaftBoundary {
    const val CENTER_X = -1.65f
    const val CENTER_Z = -2.25f
    const val RADIUS_X = 7.15f
    const val RADIUS_Z = 7.85f
    private const val WALL_CLEARANCE = .85f
    private const val THROAT_RADIUS = 1.08f

    fun confine(proposed: MotionVector3, playerRadius: Float, firstDrop: Boolean): MotionVector3 {
        val rx = if (firstDrop) THROAT_RADIUS else RADIUS_X - WALL_CLEARANCE - playerRadius
        val rz = if (firstDrop) THROAT_RADIUS else RADIUS_Z - WALL_CLEARANCE - playerRadius
        val cx = if (firstDrop) FallingRunController.RUN_ENTRY_POSITION.x else CENTER_X
        val cz = if (firstDrop) FallingRunController.RUN_ENTRY_POSITION.z else CENTER_Z
        val x = (proposed.x - cx) / rx
        val z = (proposed.z - cz) / rz
        val lengthSquared = x * x + z * z
        if (lengthSquared <= 1f) return proposed
        val scale = 1f / sqrt(lengthSquared)
        return proposed.copy(x = cx + x * scale * rx, z = cz + z * scale * rz)
    }
}
