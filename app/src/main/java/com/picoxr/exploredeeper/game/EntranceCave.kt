package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.hypot

/**
 * Free-roam rules for the trailhead chamber. The player may walk anywhere inside the
 * chamber disc before the run starts; standing inside the well mouth opens the
 * three-second countdown, and stepping back out cancels it.
 */
object EntranceCave {
    val WELL_CENTER: MotionVector3 = FallingRunController.RUN_ENTRY_POSITION

    /** Walkable radius around the well. Kept inside the vault floor and interior walls. */
    const val ROAM_RADIUS = 3.6f

    /** Mouth of the vertical well; the well cover and curb are wider than this ring. */
    const val WELL_TRIGGER_RADIUS = .9f

    fun onWell(position: MotionVector3): Boolean = horizontalDistance(position) <= WELL_TRIGGER_RADIUS

    fun horizontalDistance(position: MotionVector3): Float =
        hypot(position.x - WELL_CENTER.x, position.z - WELL_CENTER.z)

    /** Clamp a proposal to the chamber disc; height is untouched. */
    fun confine(proposed: MotionVector3, playerRadius: Float): MotionVector3 {
        val dx = proposed.x - WELL_CENTER.x
        val dz = proposed.z - WELL_CENTER.z
        val limit = (ROAM_RADIUS - playerRadius).coerceAtLeast(WELL_TRIGGER_RADIUS)
        val distance = hypot(dx, dz)
        if (distance <= limit || distance <= .0001f) return proposed
        val scale = limit / distance
        return proposed.copy(x = WELL_CENTER.x + dx * scale, z = WELL_CENTER.z + dz * scale)
    }
}
