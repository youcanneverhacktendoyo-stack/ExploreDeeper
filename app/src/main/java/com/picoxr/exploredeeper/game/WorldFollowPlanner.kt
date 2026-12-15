package com.picoxr.exploredeeper.game

import com.picoxr.exploredeeper.motion.MotionQuaternion
import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.cos
import kotlin.math.sin

object WorldFollowPlanner {
    const val THIRD_PERSON_WORLD_Y = -1.15f
    const val THIRD_PERSON_WORLD_DISTANCE = 4.25f

    fun worldPosition(player: MotionVector3, yawDegrees: Float, thirdPerson: Boolean): MotionVector3 {
        val radians = Math.toRadians(-yawDegrees.toDouble())
        val cosine = cos(radians).toFloat()
        val sine = sin(radians).toFloat()
        return MotionVector3(
            -player.x * cosine - player.z * sine,
            -player.y + if (thirdPerson) THIRD_PERSON_WORLD_Y else 0f,
            player.x * sine - player.z * cosine - if (thirdPerson) THIRD_PERSON_WORLD_DISTANCE else 0f,
        )
    }

    /**
     * Director-camera transform for the debug photo hook. The eye stays at the
     * tracking origin and [player] is the camera anchor in game space. Returns
     * the world-root position T = -R * player and the root rotation R (a
     * quaternion) so the anchor maps to the origin. [pitchDegrees] > 0 looks up.
     * The yaw-only case is identical to [worldPosition] + Euler(0, -yaw, 0).
     */
    fun photoRoot(player: MotionVector3, yawDegrees: Float, pitchDegrees: Float): PhotoRoot {
        val yawRoot = Math.toRadians((-yawDegrees).toDouble())   // b
        val pitchRoot = Math.toRadians((-pitchDegrees).toDouble()) // a = -theta
        val cb = cos(yawRoot).toFloat(); val sb = sin(yawRoot).toFloat()
        val ca = cos(pitchRoot).toFloat(); val sa = sin(pitchRoot).toFloat()

        // R = Rx(a) * Ry(b), applied to the anchor to obtain R * player.
        val rx = cb * player.x + sb * player.z
        val ry = sa * sb * player.x + ca * player.y - sa * cb * player.z
        val rz = -ca * sb * player.x + sa * player.y + ca * cb * player.z
        val position = MotionVector3(-rx, -ry, -rz)

        // q = qx(a) ⊗ qy(b)
        val sx = sin(pitchRoot / 2.0).toFloat(); val cx = cos(pitchRoot / 2.0).toFloat()
        val sy = sin(yawRoot / 2.0).toFloat(); val cy = cos(yawRoot / 2.0).toFloat()
        val rotation = MotionQuaternion(
            x = sx * cy,
            y = cx * sy,
            z = sx * sy,
            w = cx * cy,
        )
        return PhotoRoot(position, rotation)
    }
}

data class PhotoRoot(val position: MotionVector3, val rotation: MotionQuaternion)
