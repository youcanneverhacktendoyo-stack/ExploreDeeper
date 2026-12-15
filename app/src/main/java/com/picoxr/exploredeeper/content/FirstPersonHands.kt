package com.picoxr.exploredeeper.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.motion.MotionQuaternion
import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import com.picoxr.exploredeeper.motion.TrackedHandPose
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A view model in tracking space; no torso or legs sit in front of the camera. */
class FirstPersonHands {
    val root = Entity().apply {
        setName("FirstPersonExplorerHands")
        components[TransformComponent::class.java]?.scaleVector = HIDDEN
    }
    private val left = Glove("Left").also { root.addChild(it.root) }
    private val right = Glove("Right").also { root.addChild(it.root) }
    private var visible = false
    @Volatile var trackedGloves: Int = 0
        private set
    @Volatile var shown: Boolean = false
        private set

    fun update(input: PlayerInputFrame, eyeHeight: Float, time: Float, show: Boolean) {
        if (show != visible) {
            visible = show
            root.components[TransformComponent::class.java]?.scaleVector = if (show) Vector3(1f) else HIDDEN
            shown = show
        }
        if (!show) {
            trackedGloves = 0
            return
        }
        val head = input.headPose
        val eye = head.position.takeIf { it.y in .45f..2.55f } ?: MotionVector3(y = eyeHeight)
        val q = head.rotation
        val x = -2f * (q.x * q.z + q.w * q.y)
        val z = -(1f - 2f * (q.x * q.x + q.y * q.y))
        val length = sqrt(x * x + z * z)
        val fx = if (length > .08f) x / length else 0f
        val fz = if (length > .08f) z / length else -1f
        val halfYaw = atan2(-fx, -fz) * .5f
        val restRotation = MotionQuaternion(y = sin(halfYaw), w = cos(halfYaw))
        var trackedCount = 0
        repeat(2) { index ->
            val glove = if (index == 0) left else right
            val side = if (index == 0) -1f else 1f
            val tracked = (if (index == 0) input.leftHand else input.rightHand)?.takeIf {
                distance(it.palm, eye) in .18f..1.30f
            }
            if (tracked != null) trackedCount++
            val bob = sin(time * 3.1f + index) * .012f
            fun rest(across: Float, down: Float, forward: Float) =
                MotionVector3(eye.x - fz * across + fx * forward, eye.y - down + bob,
                    eye.z + fx * across + fz * forward)
            val palm = tracked?.palm ?: rest(side * .24f, .29f, .54f)
            val wrist = tracked?.wrist ?: if (tracked == null) rest(side * .28f, .36f, .45f)
                else offset(palm, tracked.rotation, 0f, -.025f, .075f)
            val elbowAnchor = if (tracked == null) rest(side * .34f, .53f, .20f)
                else rest(side * .30f, .52f, .17f)
            val armLength = distance(elbowAnchor, wrist)
            val elbow = if (armLength > .34f) lerp(wrist, elbowAnchor, .34f / armLength) else elbowAnchor
            glove.update(palm, wrist, elbow, tracked, input.abilityPressed, restRotation)
        }
        trackedGloves = trackedCount
    }

    private class Glove(private val name: String) {
        val root = Entity.load("asset://models/presence/glove_${name.lowercase(java.util.Locale.ROOT)}.glb").apply {
            setName("${name}ExplorerGlove")
        }
        private fun part(id: String): Entity = requireNotNull(root.findEntity("${name}Glove$id")) {
            "Missing articulated mesh ${name}Glove$id"
        }
        private val sleeve = part("Sleeve")
        private val cuff = part("Cuff")
        private val palmBody = part("Palm")
        private val fingers = List(10) { part("Finger${it / 2}_${if (it % 2 == 0) "A" else "B"}") }
        private val thumbSign = if (name == "Left") 1f else -1f

        fun update(palm: MotionVector3, wrist: MotionVector3, elbow: MotionVector3,
                   track: TrackedHandPose?, grip: Boolean, restRotation: MotionQuaternion) {
            val q = track?.let { anatomyRotation(it, wrist) } ?: track?.rotation ?: restRotation
            val dorsal = offset(MotionVector3(), q, 0f, 1f, 0f)
            segment(sleeve, elbow, wrist, .088f, .086f, .015f, dorsal)
            segment(cuff, lerp(wrist, elbow, .15f), lerp(wrist, palm, .12f), .091f, .089f, .006f, dorsal)
            val indexBase = track?.fingers?.getOrNull(1)?.base
            val pinkyBase = track?.fingers?.getOrNull(4)?.base
            val palmWidth = if (indexBase != null && pinkyBase != null)
                (distance(indexBase, pinkyBase) * 1.58f).coerceIn(.071f, .096f) else .084f
            palmBody.components[TransformComponent::class.java]?.apply {
                position = palm.vector()
                quaternion = Quat(q.x, q.y, q.z, q.w)
                scaleVector = Vector3(palmWidth, .037f, .108f)
            }
            repeat(5) { index ->
                val measured = track?.fingers?.getOrNull(index)?.takeIf {
                    distance(it.base, palm) < .14f && distance(it.tip, palm) < .19f &&
                        distance(it.base, it.bend) < .09f && distance(it.bend, it.tip) < .09f
                }
                val width = if (index == 0) .023f else if (index == 4) .016f else .019f
                val across = if (index == 0) thumbSign * .039f else thumbSign * (.027f - (index - 1) * .017f)
                val reach = if (index == 0) .054f else .093f - kotlin.math.abs(index - 2) * .009f
                val base = measured?.base ?: offset(palm, q, across, 0f, if (index == 0) -.018f else -.047f)
                val outward = if (index == 0) thumbSign * .017f else (index - 2.5f) * -.002f * thumbSign
                val bend = measured?.bend ?: offset(palm, q, across + outward,
                    if (grip) -.027f else -.009f, -reach * .75f)
                val tip = measured?.tip ?: offset(palm, q, across + outward * 1.3f,
                    if (grip) -.046f else -.023f, -reach * 1.13f)
                segment(fingers[index * 2], base, bend, width, width, .002f, dorsal)
                segment(fingers[index * 2 + 1], bend, tip, width * .91f, width * .90f, .002f, dorsal)
            }
        }

        private fun anatomyRotation(hand: TrackedHandPose, wrist: MotionVector3): MotionQuaternion? {
            val index = hand.fingers.getOrNull(1)?.base ?: return null
            val middle = hand.fingers.getOrNull(2)?.base ?: return null
            val pinky = hand.fingers.getOrNull(4)?.base ?: return null
            if (distance(index, pinky) !in .025f..0.09f || distance(wrist, middle) !in .045f..0.14f) return null
            val z = difference(wrist, middle).unit() ?: return null
            val across = if (thumbSign > 0f) difference(index, pinky) else difference(pinky, index)
            val y = z.cross(across).unit() ?: return null
            val x = y.cross(z)
            return rotation(x, y, z)
        }
    }

    private companion object {
        val HIDDEN = Vector3(.0001f)
        fun MotionVector3.vector() = Vector3(x, y, z)
        fun distance(a: MotionVector3, b: MotionVector3): Float =
            sqrt((a.x-b.x)*(a.x-b.x) + (a.y-b.y)*(a.y-b.y) + (a.z-b.z)*(a.z-b.z))
        fun lerp(a: MotionVector3, b: MotionVector3, t: Float) =
            MotionVector3(a.x+(b.x-a.x)*t, a.y+(b.y-a.y)*t, a.z+(b.z-a.z)*t)
        fun segment(entity: Entity, a: MotionVector3, b: MotionVector3, width: Float, thickness: Float,
                    overlap: Float, dorsal: MotionVector3) {
            val len = distance(a, b)
            entity.components[TransformComponent::class.java]?.apply {
                if (len !in .002f..1.15f) {
                    scaleVector = HIDDEN
                    return@apply
                }
                val y = MotionVector3((b.x-a.x)/len, (b.y-a.y)/len, (b.z-a.z)/len)
                val x = y.cross(dorsal).unit() ?: y.cross(MotionVector3(z = 1f)).unit()
                    ?: y.cross(MotionVector3(x = 1f)).unit() ?: return@apply
                val q = rotation(x, y, x.cross(y))
                quaternion = Quat(q.x, q.y, q.z, q.w)
                position = lerp(a, b, .5f).vector()
                scaleVector = Vector3(width, len + overlap, thickness)
            }
        }
        fun difference(a: MotionVector3, b: MotionVector3) = MotionVector3(a.x-b.x, a.y-b.y, a.z-b.z)
        fun MotionVector3.unit(): MotionVector3? {
            val length = sqrt(x*x+y*y+z*z)
            return if (length <= .0001f || !length.isFinite()) null else MotionVector3(x/length,y/length,z/length)
        }
        fun MotionVector3.cross(b: MotionVector3) =
            MotionVector3(y*b.z-z*b.y, z*b.x-x*b.z, x*b.y-y*b.x)
        fun rotation(x: MotionVector3, y: MotionVector3, z: MotionVector3): MotionQuaternion {
            val t = x.x + y.y + z.z
            return if (t > 0f) {
                val s = sqrt(1f+t)*2f
                MotionQuaternion((y.z-z.y)/s,(z.x-x.z)/s,(x.y-y.x)/s,s*.25f)
            } else if (x.x > y.y && x.x > z.z) {
                val s = sqrt(1f+x.x-y.y-z.z)*2f
                MotionQuaternion(s*.25f,(y.x+x.y)/s,(z.x+x.z)/s,(y.z-z.y)/s)
            } else if (y.y > z.z) {
                val s = sqrt(1f+y.y-x.x-z.z)*2f
                MotionQuaternion((y.x+x.y)/s,s*.25f,(z.y+y.z)/s,(z.x-x.z)/s)
            } else {
                val s = sqrt(1f+z.z-x.x-y.y)*2f
                MotionQuaternion((z.x+x.z)/s,(z.y+y.z)/s,s*.25f,(x.y-y.x)/s)
            }
        }
        fun offset(o: MotionVector3, q: MotionQuaternion, x: Float, y: Float, z: Float): MotionVector3 {
            val tx = 2f * (q.y*z - q.z*y)
            val ty = 2f * (q.z*x - q.x*z)
            val tz = 2f * (q.x*y - q.y*x)
            return MotionVector3(o.x+x+q.w*tx+q.y*tz-q.z*ty,
                o.y+y+q.w*ty+q.z*tx-q.x*tz, o.z+z+q.w*tz+q.x*ty-q.y*tx)
        }
    }
}
