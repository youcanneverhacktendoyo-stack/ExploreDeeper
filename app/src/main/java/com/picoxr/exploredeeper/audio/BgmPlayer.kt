package com.picoxr.exploredeeper.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log

/**
 * Lightweight, non-positional looping background music.
 *
 * One [MediaPlayer] plays the expedition score across menu and run stages;
 * cave ambience and game cues continue to use the positional audio rig.
 *
 * All calls are main-thread only (Compose remember / LaunchedEffect).
 */
class BgmPlayer(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private var player: MediaPlayer? = null
    @Volatile private var enabled: Boolean = true
    @Volatile private var volume: Float = DEFAULT_VOLUME

    /** Lazily create/start the loop. Safe to call repeatedly. */
    fun start() {
        if (!enabled) return
        val existing = player
        if (existing != null) {
            runCatching {
                if (!existing.isPlaying) existing.start()
            }.onFailure { Log.w(TAG, "resume failed", it) }
            return
        }
        val mp = MediaPlayer()
        val started = runCatching {
            mp.apply {
                appContext.assets.openFd(MUSIC_ASSET).use { afd ->
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                isLooping = true
                setVolume(volume, volume)
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                prepare()
                setOnErrorListener { _, what, extra ->
                    Log.w(TAG, "MediaPlayer error what=$what extra=$extra")
                    true
                }
                start()
                Log.i(TAG, "playing $MUSIC_ASSET")
            }
        }.getOrElse {
            mp.release()
            Log.w(TAG, "Unable to start BGM $MUSIC_ASSET", it)
            null
        }
        player = started
    }

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        val mp = player ?: if (enabled) { start(); return } else null
        runCatching {
            if (enabled) {
                if (mp != null && !mp.isPlaying) mp.start()
            } else if (mp?.isPlaying == true) {
                mp.pause()
            }
        }.onFailure { Log.w(TAG, "setEnabled failed", it) }
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        runCatching { player?.setVolume(volume, volume) }
    }

    val isPlaying: Boolean
        get() = runCatching { player?.isPlaying == true }.getOrDefault(false)

    override fun close() {
        runCatching {
            player?.run {
                if (isPlaying) stop()
                release()
            }
        }
        player = null
    }

    private companion object {
        const val TAG = "ExploreBgm"
        const val MUSIC_ASSET = "audio/expedition_below.wav"
        const val DEFAULT_VOLUME = 0.24f
    }
}
