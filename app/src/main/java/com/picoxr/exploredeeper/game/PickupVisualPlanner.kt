package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.abs

data class PickupVisualPlacement(val pickup: RunPickup, val center: MotionVector3)

object PickupVisualPlanner {
    const val SLOTS_PER_KIND = 20
    const val VIEW_DISTANCE_METERS = 30f

    fun visible(controller: FallingRunController, state: FallingRunState): List<PickupVisualPlacement> =
        (controller.pickups.asSequence() + controller.activeHearts().asSequence())
            .filter { it.id !in state.collectedPickupIds && it.platformId !in state.brokenPlatformIds }
            .filter { abs(it.center.y - state.position.y) < VIEW_DISTANCE_METERS }
            .map { PickupVisualPlacement(it, controller.pickupCenterAt(it, state.elapsedSeconds)) }
            .sortedWith(compareBy<PickupVisualPlacement> { abs(it.center.y - state.position.y) }
                .thenBy { it.pickup.id })
            .toList()
}
