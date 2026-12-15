package com.picoxr.exploredeeper.input

/** Replaceable boundary for future PICO motion-tracker/foot-sensor support. */
interface FootSensorAdapter : AutoCloseable {
    val available: Boolean
    fun start(onLightJump: () -> Unit)
    override fun close()
}

object UnavailableFootSensorAdapter : FootSensorAdapter {
    override val available = false
    override fun start(onLightJump: () -> Unit) = Unit
    override fun close() = Unit
}
