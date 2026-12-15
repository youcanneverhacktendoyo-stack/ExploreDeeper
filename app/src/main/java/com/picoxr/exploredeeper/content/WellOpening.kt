package com.picoxr.exploredeeper.content

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An opaque near-field enclosure screens preparation; no partially loaded world is presented. */
class WellOpening {
    enum class Beat { LOADING, DISCOVERY, WELL, READY }

    private val mutableBeat = MutableStateFlow(Beat.LOADING)
    val beat = mutableBeat.asStateFlow()
    val curtain: Entity = Entity.load("asset://models/presence/loading_curtain.glb").apply {
        setName("OpaqueLoadingEnclosure")
        components[TransformComponent::class.java]?.apply {
            position = Vector3(0f, 1.55f, 0f)
            scaleVector = Vector3(1.18f)
        }
    }
    @Volatile var loaded: Boolean = false
        private set
    @Volatile var revealed: Boolean = false
        private set
    private var warmupFrames = 0
    private var elapsed = 0f
    private var started = false
    private var waitForRelease = false

    fun onSceneLoaded() { loaded = true }

    /** World runs behind the opaque enclosure for a few ECS frames before presenting it. */
    fun finishFrame(world: Entity) {
        if (revealed || !loaded) return
        warmupFrames++
        if (warmupFrames == 1) world.components[TransformComponent::class.java]?.scaleVector = Vector3(1f)
        if (warmupFrames >= 4) {
            curtain.components[TransformComponent::class.java]?.apply {
                position = Vector3(0f, -1000f, 0f)
                scaleVector = Vector3(.0001f)
            }
            revealed = true
            Log.i(TAG, "vault revealed after $warmupFrames prepared frames")
        }
    }

    fun advance(delta: Float, actionPressed: Boolean, preview: Boolean): Boolean {
        if (!revealed) return false
        if (mutableBeat.value == Beat.READY) {
            if (!actionPressed) waitForRelease = false
            return !waitForRelease
        }
        if (preview) {
            mutableBeat.value = Beat.READY
            return true
        }
        if (started) elapsed += delta else {
            started = true
            Log.i(TAG, "opening started")
        }
        mutableBeat.value = when {
            elapsed >= DURATION -> Beat.READY
            elapsed >= 1.65f -> Beat.WELL
            else -> Beat.DISCOVERY
        }
        if (mutableBeat.value == Beat.READY) {
            waitForRelease = actionPressed
            Log.i(TAG, "opening finished after ${elapsed}s")
        }
        return false
    }

    val entranceLight: Float get() = if (!revealed) .56f else .56f + .44f * smooth(elapsed / 2.4f)
    val throatLight: Float get() = if (!revealed) .38f else .38f + .62f * smooth((elapsed - 1.2f) / 2.8f)

    private fun smooth(value: Float): Float {
        val t = value.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private companion object {
        const val TAG = "ExploreOpening"
        const val DURATION = 4.6f
    }
}
