package com.picoxr.exploredeeper.game

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** An estimate for a straight drop from a held checkpoint, never a landing decision. */
data class LandingPreview(
    val depthDecimeters: Int,
    val gapDecimeters: Int,
    val moving: Boolean,
    val alignment: Alignment,
) {
    enum class Alignment { ALIGNED, STEER, REPOSITION }

    companion object {
        fun from(run: FallingRunState, target: RunPlatform, config: FallingRunConfig): LandingPreview? {
            if (!run.awaitingDrop || run.phase != RunPhase.LANDING_BUFFER) return null
            val drop = run.position.y - target.baseCenter.y
            if (drop <= 0f) return null
            val profile = config.withDepth(-run.position.y)
            val gravity = profile.gravity.coerceAtLeast(.01f)
            val cap = profile.maximumFallSpeed.coerceAtLeast(.01f)
            val initial = config.initialFallSpeed.coerceIn(0f, cap)
            val rampTime = (cap - initial) / gravity
            val rampDistance = (cap + initial) * rampTime * .5f
            val time = if (drop < rampDistance) (sqrt(initial * initial + 2f * gravity * drop) - initial) / gravity
                else rampTime + (drop - rampDistance) / cap
            val effectiveTime = if (run.timeSlowSeconds > 0f) {
                val scale = config.timeSlowScale.coerceIn(.01f, 1f)
                val slowedSeconds = minOf(run.timeSlowSeconds, time / scale)
                time + slowedSeconds * (1f - scale)
            } else time
            val center = target.centerAt(run.elapsedSeconds + effectiveTime)
            val dx = (abs(run.position.x - center.x) - target.halfWidth).coerceAtLeast(0f)
            val dz = (abs(run.position.z - center.z) - target.halfDepth).coerceAtLeast(0f)
            val outside = sqrt(dx * dx + dz * dz)
            val alignment = when {
                dx == 0f && dz == 0f -> Alignment.ALIGNED
                // Keep a steering margin; don't suggest a full-stick frame-perfect drop.
                outside <= effectiveTime * profile.horizontalSpeed * .75f -> Alignment.STEER
                else -> Alignment.REPOSITION
            }
            return LandingPreview((-target.baseCenter.y * 10).roundToInt(), (drop * 10).roundToInt(),
                target.movementAmplitude > 0f && target.movementSpeed > 0f, alignment)
        }
    }
}
