package com.picoxr.exploredeeper.audio

import com.pico.spatial.core.ecs.AmbientAudioComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.resource.AudioResource
import com.picoxr.exploredeeper.game.HazardKind
import com.picoxr.exploredeeper.game.FallingRunState
import com.picoxr.exploredeeper.game.HazardPhase
import com.picoxr.exploredeeper.game.RunHazard
import com.picoxr.exploredeeper.game.RunPhase
import com.picoxr.exploredeeper.game.RunPlatform
import kotlin.math.abs
import kotlin.math.sqrt
import com.picoxr.exploredeeper.game.CaveTheme
import com.picoxr.exploredeeper.game.GeologicalPassage
import java.io.Closeable
import android.util.Log
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

/** Owns all SDK audio resources/controllers created for a run. */
class SpatialAudioRig(context: Context) : Closeable {
    private val resources = mutableListOf<AudioResource>()
    private val players = mutableListOf<AudioPlayerController>()
    private val cached = mutableMapOf<String, AudioResource>()
    private val soundPool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val soundIds = mutableMapOf<RunSound, Int>()
    private val impactIds = mutableMapOf<LandingSurface, Int>()
    private val readySounds = mutableSetOf<Int>()
    private val eventTracker = RunAudioEvents()
    private var feedbackEntity: Entity? = null
    private var fallWind: AudioPlayerController? = null
    private var windGain = 0f
    private var impactTimeNanos = Long.MIN_VALUE
    private val hazardSlots = mutableListOf<HazardVoice>()

    init {
        soundPool.setOnLoadCompleteListener { _, soundId, status ->
            if (status == 0) readySounds += soundId
            else Log.w("ExploreAudio", "load=$soundId status=$status")
        }
        RunSound.entries.forEach { sound ->
            context.assets.openFd("audio/${sound.asset}.wav").use { descriptor ->
                soundIds[sound] = soundPool.load(descriptor, 1)
            }
        }
        LandingSurface.entries.forEach { surface ->
            val asset = surface.name.lowercase(java.util.Locale.ROOT)
            context.assets.openFd("audio/landing_surface_$asset.wav").use { descriptor ->
                impactIds[surface] = soundPool.load(descriptor, 1)
            }
        }
    }

    private class HazardVoice(val entity: Entity) {
        var kind: HazardKind? = null
        var player: AudioPlayerController? = null
        var hazardId: Int? = null
    }

    /** Diffuse bed cross-faded by the same depth envelope as the rock and light. */
    private class ThemeVoice(
        val player: AudioPlayerController,
        val theme: CaveTheme,
        val baseVolume: Float,
    ) {
        var gain: Float = 0f
    }
    private val themeVoices = mutableListOf<ThemeVoice>()

    fun attachAmbient(entity: Entity) {
        entity.components.set(AmbientAudioComponent(0.13f))
        val resource = load("abyss_ambience", "audio/abyss_ambience.wav")
        entity.playAudio(resource).also { controller ->
            controller.setLoop(true)
            players += controller
        }
    }

    fun attachSpatialLoop(
        entity: Entity,
        name: String,
        path: String,
        volume: Float,
        radius: Float,
    ) {
        entity.components.set(ObjectAudioComponent(volume = volume, soundRadiusLevel = radius))
        val resource = load(name, path)
        entity.playAudio(resource).also { controller ->
            controller.setLoop(true)
            players += controller
        }
    }

    /** Localized hazards and fixtures still use separate positional emitters. */
    fun attachThemeLoop(
        entity: Entity,
        name: String,
        path: String,
        theme: CaveTheme,
        baseVolume: Float,
    ) {
        entity.components.set(AmbientAudioComponent(1f))
        val player = entity.playAudio(load(name, path)).also { controller ->
            controller.setLoop(true)
            controller.setVolume(0f)
            players += controller
        }
        themeVoices += ThemeVoice(player, theme, baseVolume)
    }

    fun prepareRunFeedback(entity: Entity, hazardEntities: List<Entity>) {
        feedbackEntity = entity
        entity.components.set(AmbientAudioComponent(0.62f))
        HazardKind.entries.forEach { load("trap_${it.name}", hazardPath(it)) }
        fallWind = entity.playAudio(load("fall_wind", "audio/fall_wind.wav")).also {
            it.setLoop(true)
            it.setVolume(0f)
            players += it
        }
        hazardEntities.forEach {
            it.components.set(ObjectAudioComponent(volume = 0.24f, soundRadiusLevel = 0.22f))
            hazardSlots += HazardVoice(it)
        }
    }

    fun update(run: FallingRunState, hazards: List<RunHazard>, surveyDepth: Float? = null,
        landedPlatform: RunPlatform? = null) {
        if (feedbackEntity == null) return
        val cues = eventTracker.update(run)
        val now = System.nanoTime()
        if (surveyDepth == null && cues.any { it == RunSound.LAND || it == RunSound.CENTERED_LAND }) {
            impactTimeNanos = now
        }
        val impactWindow = impactTimeNanos != Long.MIN_VALUE && now - impactTimeNanos < 220_000_000L
        if (surveyDepth == null) cues.forEach { sound ->
            val impact = sound == RunSound.LAND || sound == RunSound.CENTERED_LAND
            val surface = if (impact) LandingSurface.at(landedPlatform?.theme) else null
            val dedicated = surface?.let { impactIds[it] }?.takeIf { it in readySounds }
            val soundId = dedicated ?: soundIds.getValue(sound)
            val force = (run.landingImpactSpeed / 8f).coerceIn(0f,1f)
            val gain = when {
                impact -> .46f + .32f * force
                sound == RunSound.HAZARD_WARNING -> if (impactWindow) .13f else .28f
                sound == RunSound.PICKUP || sound == RunSound.COMBO -> if (impactWindow) .24f else .46f
                sound == RunSound.MILESTONE -> if (impactWindow) .36f else .56f
                else -> .62f
            }
            val priority = when {
                impact -> 4
                sound == RunSound.HAZARD_WARNING || sound == RunSound.COMBO -> 1
                else -> 2
            }
            val rate = if (impact) 1.075f - .11f * force + (run.safeLandings % 3 - 1) * .034f else 1f
            val stream = if (soundId in readySounds) soundPool.play(soundId, gain, gain, priority, 0, rate) else 0
            Log.i("ExploreAudio", "event=$sound surface=$surface loaded=${soundId in readySounds} stream=$stream")
        }
        val targetWind = if (surveyDepth == null && run.phase == RunPhase.FALLING) {
            (abs(run.verticalVelocity) / 8f).coerceIn(0f, 1f) * 0.32f
        } else 0f
        val windTarget = if (impactWindow) targetWind * .4f else targetWind
        if (abs(windTarget - windGain) > .0006f) {
            windGain += (windTarget - windGain) * (if (impactWindow) .62f else .25f)
            fallWind?.setVolume(windGain)
        }
        val physicalDepth = surveyDepth ?: -run.position.y
        val passage = GeologicalPassage.at(physicalDepth)
        val floorFade = ((physicalDepth - 2f) / 8f).coerceIn(0f, 1f)
        themeVoices.forEach { voice ->
            val target = voice.baseVolume * sqrt(passage.weight(voice.theme)) * floorFade
            if (abs(target - voice.gain) > .0006f) {
                voice.gain += (target - voice.gain) * .22f
                voice.player.setVolume(voice.gain)
            }
        }
        val nearby = if (surveyDepth == null) nearbyAudioHazards(run, hazards) else emptyList()
        hazardSlots.forEachIndexed { index, slot ->
            val hazard = nearby.getOrNull(index)
            if (hazard == null) {
                slot.player?.pause()
                slot.hazardId = null
            } else {
                if (slot.kind != hazard.kind) {
                    slot.player?.let { it.stop(); it.close() }
                    slot.player = slot.entity.playAudio(cached.getValue(hazardPath(hazard.kind))).also { it.setLoop(true) }
                    slot.kind = hazard.kind
                }
                val player = slot.player ?: return@forEachIndexed
                if (hazard.phaseAt(run.elapsedSeconds) == HazardPhase.DORMANT) {
                    player.pause()
                } else {
                    if (slot.hazardId != hazard.id || !player.isPlaying()) {
                        player.seekTo(if (hazard.kind == HazardKind.FLAME) {
                            ((run.elapsedSeconds % hazard.cycleSeconds) * 1000).toLong()
                        } else 0L)
                    }
                    if (!player.isPlaying()) player.resume()
                }
                slot.hazardId = hazard.id
            }
        }
    }

    private enum class LandingSurface {
        ROCK, ICE, WOOD, METAL;
        companion object {
            fun at(theme: CaveTheme?) = when (theme) {
                CaveTheme.FROZEN_PERMAFROST -> ICE
                CaveTheme.ABANDONED_MINE -> WOOD
                CaveTheme.LAVA_RIFT, CaveTheme.CORE_ANOMALY, CaveTheme.INFINITE_ABYSS -> METAL
                else -> ROCK
            }
        }
    }

    private fun hazardPath(kind: HazardKind): String = "audio/" + when (kind) {
        HazardKind.SPIKES -> "trap_spike.wav"
        HazardKind.PENDULUM -> "trap_pendulum.wav"
        HazardKind.FLAME -> "trap_flame.wav"
        HazardKind.FROST_FIELD -> "trap_frost.wav"
        HazardKind.LAVA_POOL -> "trap_lava.wav"
    }

    private fun load(name: String, path: String): AudioResource =
        cached.getOrPut(path) {
            AudioResource.load(name, "asset://$path", LoadType.FROM_ASSETS).also(resources::add)
        }

    override fun close() {
        players.forEach { it.stop(); it.close() }
        soundPool.release()
        hazardSlots.forEach { it.player?.let { player -> player.stop(); player.close() } }
        resources.forEach(AudioResource::close)
        players.clear()
        resources.clear()
        cached.clear()
        readySounds.clear()
        soundIds.clear()
        hazardSlots.clear()
        themeVoices.clear()
        feedbackEntity = null
        fallWind = null
    }
}
