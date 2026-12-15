package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Test

class WorldFollowPlannerTest {
    @Test
    fun allHeadingsKeepThePlayerAtTheSameFollowAnchor() {
        listOf(false, true).forEach { thirdPerson ->
            listOf(0f, 30f, 90f, 180f, 270f, 359f, -90f, 720f).forEach { yaw ->
                listOf(MotionVector3(-1.65f, -120f, -2.15f), MotionVector3(3.4f, -690f, 2.8f)).forEach { player ->
                    val offset = WorldFollowPlanner.worldPosition(player, yaw, thirdPerson)
                    val radians = Math.toRadians(-yaw.toDouble())
                    val cosine = cos(radians).toFloat()
                    val sine = sin(radians).toFloat()
                    assertEquals(0f, player.x * cosine + player.z * sine + offset.x, .00001f)
                    assertEquals(if (thirdPerson) -4.25f else 0f,
                        -player.x * sine + player.z * cosine + offset.z, .00001f)
                    assertEquals(if (thirdPerson) -1.15f else 0f, player.y + offset.y, .0001f)
                }
            }
        }
    }

    @Test
    fun quarterTurnUsesTheSdkRightHandedRotationConvention() {
        val offset = WorldFollowPlanner.worldPosition(MotionVector3(-1.65f, -120f, -2.15f), 90f, true)
        assertEquals(-2.15f, offset.x, .00001f)
        assertEquals(-2.60f, offset.z, .00001f)
    }

    @Test
    fun zeroYawPreservesExistingViewOffsets() {
        val offset = WorldFollowPlanner.worldPosition(MotionVector3(-1.65f, -120f, -2.15f), 0f, true)
        assertEquals(1.65f, offset.x, 0f)
        assertEquals(118.85f, offset.y, .00001f)
        assertEquals(-2.1f, offset.z, .00001f)
    }

    @Test
    fun photoRootWithoutPitchMatchesFirstPersonFollow() {
        listOf(0f, 30f, 90f, 135f, 270f).forEach { yaw ->
            listOf(MotionVector3(-1.65f, -120f, -2.15f), MotionVector3(3.4f, -83f, -2.54f)).forEach { player ->
                val photo = WorldFollowPlanner.photoRoot(player, yaw, 0f)
                val expected = WorldFollowPlanner.worldPosition(player, yaw, false)
                assertEquals(expected.x, photo.position.x, .00001f)
                assertEquals(expected.y, photo.position.y, .00001f)
                assertEquals(expected.z, photo.position.z, .00001f)
                // q must be the yaw-only rotation (x/z zero).
                assertEquals(0f, photo.rotation.x, .00001f)
                assertEquals(0f, photo.rotation.z, .00001f)
            }
        }
    }

    @Test
    fun photoRootAlwaysMapsAnchorToOriginUnderQuaternion() {
        listOf(0f, 45f, 90f, 200f).forEach { yaw ->
            listOf(-60f, -15f, 0f, 25f, 80f).forEach { pitch ->
                val player = MotionVector3(3.4f, -172f, -1.65f)
                val root = WorldFollowPlanner.photoRoot(player, yaw, pitch)
                val rotated = rotate(root.rotation, player)
                assertEquals(-root.position.x, rotated.x, .0001f)
                assertEquals(-root.position.y, rotated.y, .0001f)
                assertEquals(-root.position.z, rotated.z, .0001f)
            }
        }
    }

    private fun rotate(q: com.picoxr.exploredeeper.motion.MotionQuaternion, v: MotionVector3): MotionVector3 {
        // Standard quaternion rotation: v' = v + 2w cross(qv,v) + 2 cross(qv, cross(qv,v)).
        val qv = MotionVector3(q.x, q.y, q.z)
        fun cross(a: MotionVector3, b: MotionVector3) = MotionVector3(
            a.y * b.z - a.z * b.y,
            a.z * b.x - a.x * b.z,
            a.x * b.y - a.y * b.x,
        )
        val t = cross(qv, v).let { MotionVector3(2f * it.x, 2f * it.y, 2f * it.z) }
        val crossQt = cross(qv, t)
        return MotionVector3(
            v.x + q.w * t.x + crossQt.x,
            v.y + q.w * t.y + crossQt.y,
            v.z + q.w * t.z + crossQt.z,
        )
    }
}
