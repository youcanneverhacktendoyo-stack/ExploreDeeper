package com.picoxr.exploredeeper.game

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.animation.AnimationPlayConfig
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.animation.AnimationTransitionMode
import com.pico.spatial.core.ecs.resource.AnimationResource
import java.io.Closeable

class ExplorerAvatarAnimator : Closeable {
    private var target: Entity? = null
    private var clips = emptyMap<String, AnimationResource>()
    private var playback: AnimationPlaybackController? = null
    private var oneShot: AnimationResource? = null
    private var current: AvatarMotion? = null
    private var deathPoseHeld = false

    fun attach(avatar: Entity) {
        target = avatar.findSkeletonRootEntity(includeDisabled = true).firstOrNull()
        clips = target?.getAnimationResources()?.associateBy { it.getName() }.orEmpty()
        Log.i("ExplorerAnimation", "skeleton=${target != null} clips=${clips.keys}")
        require(target != null && AvatarMotion.entries.all { clips.containsKey(it.name) }) {
            "Explorer skeleton must expose all locomotion clips"
        }
    }

    fun play(motion: AvatarMotion, restart: Boolean = false) {
        val entity = target ?: return
        if (current == motion && !restart) return
        val resource = clips[motion.name] ?: return
        val previousPlayback = playback
        val previousOneShot = oneShot
        oneShot = motion.playbackRepeatCount?.let(resource::repeat)
        playback = entity.playAnimation(
            oneShot ?: resource,
            AnimationPlayConfig(
                transitionDuration = if (motion == AvatarMotion.LAND || motion == AvatarMotion.HIT) 0.06f else 0.14f,
                transitionMode = AnimationTransitionMode.STOP_AND_CROSSFADE,
            ),
        )
        previousPlayback?.close()
        previousOneShot?.close()
        current = motion
        deathPoseHeld = false
        Log.i("ExplorerAnimation", "motion=$motion valid=${playback?.valid}")
    }

    fun holdDeathPose() {
        val controller = playback ?: return
        if (current != AvatarMotion.DEATH || deathPoseHeld || !controller.valid) return
        val duration = controller.getDuration()
        if (duration <= 0f || (controller.getTime() < duration - .06f && !controller.isComplete())) return
        controller.setTime((duration - .001f).coerceAtLeast(0f))
        controller.pause()
        deathPoseHeld = true
        Log.i("ExplorerAnimation", "deathPoseHeld time=${controller.getTime()} duration=$duration paused=${controller.isPaused()}")
    }

    fun playbackStatus(): String {
        val controller = playback
        return if (controller == null || !controller.valid) "$current invalid" else
            "$current time=${controller.getTime()} duration=${controller.getDuration()} paused=${controller.isPaused()} complete=${controller.isComplete()}"
    }

    fun isDeathPoseHeld(): Boolean = current == AvatarMotion.DEATH && deathPoseHeld && playback?.valid == true &&
        playback?.isPaused() == true

    override fun close() {
        playback?.stop()
        playback?.close()
        oneShot?.close()
        playback = null
        oneShot = null
        clips = emptyMap()
        target = null
        current = null
        deathPoseHeld = false
    }
}
