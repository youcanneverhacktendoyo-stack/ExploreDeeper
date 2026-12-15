package com.picoxr.exploredeeper.input

import android.util.Log
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.eye.EyeTrackingData
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.picoxr.exploredeeper.motion.MotionQuaternion
import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.TrackedHandPose
import com.picoxr.exploredeeper.motion.FingerPose
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandJoint.Index

/**
 * Owns the PICO eye- and hand-tracking providers and reduces their latest
 * frames to a [HandsFreeMapping.Intent]. The pure mapping lives in
 * [HandsFreeMapping]; this class only touches the SDK and performs the
 * joint/curl extraction.
 *
 * Every provider is optional: if the device/emulator does not support eye or
 * hand tracking (or permission is missing), the corresponding source simply
 * stays stale and the controller/playtest path remains in control.
 */
class HandsFreeTracking {
    private val eyeProvider = EyeTrackingProvider()
    private val handProvider = HandTrackingProvider()

    @Volatile private var eye: EyeFrame? = null
    @Volatile private var hand: HandFrame? = null

    @Volatile private var eyeListenerRegistered = false
    @Volatile private var handListenerRegistered = false
    private var lastEyeRetryNanos = 0L

    var eyeSupport: String = "UNKNOWN"
        private set
    var handSupport: String = "UNKNOWN"
        private set
    var eyeState: String = "CREATED"
        private set
    var handState: String = "CREATED"
        private set

    private val eyeListener = DataProvider.DataListener<EyeTrackingData> { data ->
        eye = EyeFrame(data.eyePose.rotation.toMotion(), System.nanoTime())
    }
    private val handListener = DataProvider.DataListener<HandTrackingData> { data ->
        hand = HandFrame(data, System.nanoTime())
    }

    fun start() {
        runCatching {
            eyeSupport = eyeProvider.supportState.name
            eyeState = eyeProvider.start().name
            if (!eyeListenerRegistered) {
                eyeProvider.addListener(eyeListener)
                eyeListenerRegistered = true
            }
            Log.i(TAG, "eye tracking support=$eyeSupport start=$eyeState")
        }.onFailure { Log.w(TAG, "EyeTracking unavailable", it) }
        runCatching {
            handSupport = handProvider.supportState.name
            handState = handProvider.start().name
            if (!handListenerRegistered) {
                handProvider.addListener(handListener)
                handListenerRegistered = true
            }
            Log.i(TAG, "hand tracking support=$handSupport start=$handState")
        }.onFailure { Log.w(TAG, "HandTracking unavailable", it) }
    }

    /**
     * Re-attempt the eye provider after the runtime permission is granted.
     * Throttled; harmless when permission is still missing.
     */
    fun retryEyeIfNeeded() {
        if (eyeSupport != "WITHOUT_PERMISSION" && eyeSupport != "UNKNOWN") return
        val now = System.nanoTime()
        if (now - lastEyeRetryNanos < RETRY_INTERVAL_NANOS) return
        lastEyeRetryNanos = now
        runCatching {
            eyeSupport = eyeProvider.supportState.name
            eyeState = eyeProvider.start().name
            if (!eyeListenerRegistered) {
                eyeProvider.addListener(eyeListener)
                eyeListenerRegistered = true
            }
            Log.i(TAG, "eye retry support=$eyeSupport start=$eyeState")
        }.onFailure { Log.w(TAG, "EyeTracking retry failed", it) }
    }

    /** True when a fresh gaze or hand frame is available. */
    fun isAvailable(): Boolean {
        val now = System.nanoTime()
        val eyeFresh = eye?.let { now - it.receivedNanos < FRESH_NANOS } == true
        val handFresh = hand?.let { now - it.receivedNanos < FRESH_NANOS } == true
        return eyeFresh || handFresh
    }

    fun intent(head: MotionQuaternion): HandsFreeMapping.Intent {
        val now = System.nanoTime()
        val eyeFrame = eye?.takeIf { now - it.receivedNanos < FRESH_NANOS }
        val handFrame = hand?.takeIf { now - it.receivedNanos < FRESH_NANOS }

        val observation = HandsFreeObservation(
            head = head,
            gaze = eyeFrame?.rotation,
            gazeFresh = eyeFrame != null,
            leftAim = handFrame?.leftAim,
            rightAim = handFrame?.rightAim,
            leftAimFresh = handFrame?.leftAim != null,
            rightAimFresh = handFrame?.rightAim != null,
            leftPinch = handFrame?.leftPinch ?: 0f,
            rightPinch = handFrame?.rightPinch ?: 0f,
            leftFist = handFrame?.leftFist ?: false,
            rightFist = handFrame?.rightFist ?: false,
        )
        return HandsFreeMapping.map(observation)
    }

    fun statusSummary(): String =
        "eye=$eyeSupport/$eyeState hand=$handSupport/$handState live=${isAvailable()}"

    fun visualHands(now: Long): Pair<TrackedHandPose?, TrackedHandPose?>? =
        hand?.takeIf { now - it.receivedNanos in 0..VISUAL_FRESH_NANOS }?.visuals

    fun stop() {
        runCatching { eyeProvider.removeListener(eyeListener); eyeProvider.stop() }
        runCatching { handProvider.removeListener(handListener); handProvider.stop() }
        eyeListenerRegistered = false
        handListenerRegistered = false
        eye = null
        hand = null
    }

    private data class EyeFrame(val rotation: MotionQuaternion, val receivedNanos: Long)

    private data class HandFrame(
        val data: HandTrackingData,
        val receivedNanos: Long,
        val leftAim: MotionQuaternion? = data.leftAim?.takeIf { it.isReady }?.aimPose?.rotation?.toMotion(),
        val rightAim: MotionQuaternion? = data.rightAim?.takeIf { it.isReady }?.aimPose?.rotation?.toMotion(),
        val leftPinch: Float = data.leftPinch?.pinchValue ?: 0f,
        val rightPinch: Float = data.rightPinch?.pinchValue ?: 0f,
        val leftFist: Boolean = computeFist(data.left),
        val rightFist: Boolean = computeFist(data.right),
        val visuals: Pair<TrackedHandPose?, TrackedHandPose?> = visualPose(data.left) to visualPose(data.right),
    )

    private companion object {
        const val TAG = "ExploreHandsFree"
        const val FRESH_NANOS = 300_000_000L // 0.3 s
        const val VISUAL_FRESH_NANOS = 145_000_000L
        const val RETRY_INTERVAL_NANOS = 2_000_000_000L // 2 s
    }
}

internal fun com.pico.spatial.core.math.Quat.toMotion(): MotionQuaternion =
    MotionQuaternion(x = x, y = y, z = z, w = w)

internal fun com.pico.spatial.core.math.Vector3.toMotion(): MotionVector3 =
    MotionVector3(x = x, y = y, z = z)

private fun visualPose(pose: HandPose?): TrackedHandPose? {
    val palm = pose?.joint(Index.PALM) ?: return null
    val wrist = pose.joint(Index.WRIST)?.position?.toMotion() ?: return null
    val position = palm.position.toMotion()
    val size = (position.x - wrist.x) * (position.x - wrist.x) +
        (position.y - wrist.y) * (position.y - wrist.y) + (position.z - wrist.z) * (position.z - wrist.z)
    if (size !in .0004f..0.0225f) return null
    val fingers = FINGER_JOINTS.map { (base, bend, tip) ->
        val a = pose.joint(base)?.position?.toMotion() ?: return@map null
        val b = pose.joint(bend)?.position?.toMotion() ?: return@map null
        val c = pose.joint(tip)?.position?.toMotion() ?: return@map null
        FingerPose(a, b, c)
    }
    return TrackedHandPose(position, palm.rotation.toMotion(), wrist, fingers)
}

private val FINGER_JOINTS = listOf(
    Triple(Index.THUMB_PROXIMAL, Index.THUMB_DISTAL, Index.THUMB_TIP),
    Triple(Index.INDEX_PROXIMAL, Index.INDEX_INTERMEDIATE, Index.INDEX_TIP),
    Triple(Index.MIDDLE_PROXIMAL, Index.MIDDLE_INTERMEDIATE, Index.MIDDLE_TIP),
    Triple(Index.RING_PROXIMAL, Index.RING_INTERMEDIATE, Index.RING_TIP),
    Triple(Index.LITTLE_PROXIMAL, Index.LITTLE_INTERMEDIATE, Index.LITTLE_TIP),
)

/** Closed-fist heuristic from finger-tip -> wrist distances. */
private fun computeFist(pose: com.pico.spatial.tracking.hand.HandPose?): Boolean {
    pose ?: return false
    return runCatching {
        val wrist = pose.joint(HandJoint.Index.WRIST)?.position?.toMotion() ?: return false
        val palm = pose.joint(HandJoint.Index.PALM)?.position?.toMotion() ?: wrist
        val tips = listOf(
            HandJoint.Index.INDEX_TIP,
            HandJoint.Index.MIDDLE_TIP,
            HandJoint.Index.RING_TIP,
            HandJoint.Index.LITTLE_TIP,
        ).mapNotNull { pose.joint(it)?.position?.toMotion() }
        if (tips.size < 3) return false
        val curl = HandsFreeMapping.fistCurl(wrist, palm, tips)
        HandsFreeMapping.isFist(curl)
    }.getOrDefault(false)
}
