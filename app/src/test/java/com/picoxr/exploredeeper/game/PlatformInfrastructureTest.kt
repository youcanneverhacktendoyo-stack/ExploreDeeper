package com.picoxr.exploredeeper.game

import java.io.File
import kotlin.math.abs
import kotlin.math.sign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformInfrastructureTest {
    @Test
    fun fullCoursesHaveBuriedAnchorsAndClearCarriageEndStops() {
        val file = File("src/main/assets/models/expedition/wall_profile.bin")
        val profile = ShaftWallProfile.read(file.inputStream())
        repeat(8) { seed ->
            val course = ProceduralCourseGenerator(maxDepthMeters = 720).generate(seed.toLong())
            course.platforms.forEach { platform ->
                val mount = PlatformInfrastructurePlanner.mount(platform, profile)
                listOf(mount.left, mount.right).forEach { span ->
                    val side = sign(span.embed.z - ShaftBoundary.CENTER_Z)
                    val wall = profile.wallZ(span.embed.x, -span.embed.y, side)
                    assertTrue("unseated support on ${platform.id}", (wall - span.seat.z) * side > .2f)
                    assertTrue("exposed anchor on ${platform.id}", (span.embed.z - wall) * side > .4f)
                }
                val rails = mount.railsCenter
                if (rails != null) {
                    val endStopInside = mount.railsLength * .4455f
                    val carriageHalf = (platform.halfWidth * 1.2f).coerceAtMost(1f) * .245f
                    assertTrue("carriage clips stop on ${platform.id}", platform.movementAmplitude + carriageHalf < endStopInside)
                    assertEquals(platform.baseCenter.x, rails.x, 0f)
                    assertEquals(platform.baseCenter.z, rails.z, 0f)
                } else {
                    assertTrue(abs(mount.left.seat.x - platform.baseCenter.x) < platform.halfWidth)
                    assertTrue(abs(mount.right.seat.x - platform.baseCenter.x) < platform.halfWidth)
                }
            }
        }
    }

    @Test
    fun movingDeckCoastsThroughCenterAndStopsBeforeChangingDirection() {
        val platform = ProceduralCourseGenerator(maxDepthMeters = 720).generate(7)
            .platforms.first { it.movementAmplitude > 0f }
        val fromCenterToEnd = platform.movementAmplitude / platform.movementSpeed
        val dt = .015f
        for (time in listOf(fromCenterToEnd, 3f * fromCenterToEnd)) {
            val before = platform.horizontalVelocityAt(time - dt)
            val after = platform.horizontalVelocityAt(time + dt)
            assertTrue(before * after < 0f)
            assertTrue(abs(before) < .03f && abs(after) < .03f)
            assertEquals(0f, platform.horizontalVelocityAt(time), .0001f)
        }
        val centeredSlope = (platform.centerAt(dt).x - platform.centerAt(-dt).x) / (2f * dt)
        assertTrue(centeredSlope > .2f)
        assertEquals(centeredSlope, platform.horizontalVelocityAt(0f), .001f)
    }
}
