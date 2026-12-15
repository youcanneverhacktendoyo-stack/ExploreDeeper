package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Read-only movement through the actual stage. Never mutates the playable run. */
class DepthSurvey {
    data class Status(val active: Boolean = false, val descending: Boolean = false, val meters: Int = 0)
    private sealed interface Command {
        data object Descend : Command
        data object Pause : Command
        data object Exit : Command
        data class Inspect(val depth: Float) : Command
    }
    private val queue = AtomicReference<Command?>(null)
    private val mutable = MutableStateFlow(Status())
    val state = mutable.asStateFlow()
    val currentDepth: Float? get() = if (state.value.active) depth else null
    @Volatile private var depth = 0f
    private var speed = 0f
    var entryFraction: Float = 1f
        private set

    fun descend() { queue.set(Command.Descend) }
    fun pause() { queue.set(Command.Pause) }
    fun exit() { queue.set(Command.Exit) }
    fun inspect(depth: Float) {
        if (depth.isFinite()) queue.set(Command.Inspect(depth.coerceIn(0f, FallingRunController.CORE_DEPTH_METERS)))
    }

    /** A slow lateral pass gives the side rooms parallax while preserving the headset's orientation. */
    fun positionAt(depth: Float): MotionVector3 {
        fun ease(t: Float): Float {
            val k = t.coerceIn(0f, 1f)
            return k * k * (3f - 2f*k)
        }
        val entry = FallingRunController.RUN_ENTRY_POSITION
        val approach = ease(entryFraction)
        // The observation lane runs beyond the platform sweeps; it isn't a
        // falling player disguised as a camera. Enter it after the narrow throat.
        var lateral = 5.15f * ease((depth - 3.8f) / 31f)
        var inset = 0f
        for ((center, x, z) in OBSERVATION_WINDOWS) {
            val weight = 1f - ease(abs(depth - center) / 13f)
            lateral += weight*x
            inset += weight*z
        }
        val arrival = ease((depth - 710f) / 10f)
        return MotionVector3(entry.x * approach + lateral, -depth,
            entry.z * approach + inset - 1.85f*arrival)
    }

    fun frame(delta: Float, runDepth: Float): Float? {
        val old = state.value
        var active = old.active
        var descending = old.descending
        when (val command = queue.getAndSet(null)) {
            Command.Descend -> {
                if (!active) {
                    depth = runDepth.coerceIn(0f, FallingRunController.CORE_DEPTH_METERS)
                    entryFraction = if (depth < .01f) 0f else 1f
                }
                active = true
                descending = true
            }
            Command.Pause -> { descending = false; speed = 0f }
            Command.Exit -> { active = false; descending = false; speed = 0f }
            is Command.Inspect -> {
                active = true
                descending = false
                speed = 0f
                depth = command.depth
                entryFraction = 1f
            }
            null -> Unit
        }
        if (descending) {
            val dt = delta.coerceIn(0f, .10f)
            if (entryFraction < 1f) {
                entryFraction = (entryFraction + dt / 1.35f).coerceAtMost(1f)
            } else {
                val remaining = FallingRunController.CORE_DEPTH_METERS - depth
                val iceApproach = 1f - (abs(depth - ExpeditionLandmark.ICEFALL.depth) / 16f).coerceIn(0f, 1f)
                val maxSpeed = 8f - 4.3f * iceApproach * iceApproach * (3f - 2f*iceApproach)
                speed = min(speed + dt * 5.5f, min(maxSpeed, 1.5f + remaining * .85f))
                depth = min(FallingRunController.CORE_DEPTH_METERS, depth + speed * dt)
            }
            if (depth >= FallingRunController.CORE_DEPTH_METERS) {
                descending = false
                speed = 0f
            }
        }
        val next = Status(active, descending, depth.roundToInt())
        if (next != old) mutable.value = next
        return if (active) depth else null
    }

    private companion object {
        data class Pass(val center: Float, val x: Float, val z: Float)
        val OBSERVATION_WINDOWS = listOf(
            Pass(40f, -.10f, -.68f), Pass(83f, .34f, -.39f), Pass(172f, -.10f, .50f),
            Pass(264f, .26f, -.61f), Pass(374f, -.09f, .34f), Pass(474f, .21f, .58f),
            Pass(576f, -.10f, .49f), Pass(668f, .24f, -.61f),
        )
    }
}
