package com.picoxr.exploredeeper.input

import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.controller.ControllerActionData
import com.pico.spatial.tracking.controller.ControllerTrackingProvider
import com.pico.spatial.tracking.controller.ControllerTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.picoxr.exploredeeper.motion.HeadPoseInput
import com.picoxr.exploredeeper.motion.MotionQuaternion
import com.picoxr.exploredeeper.motion.MotionVector2
import com.picoxr.exploredeeper.motion.MotionVector3
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import com.picoxr.exploredeeper.motion.PlayerInputSource
import com.picoxr.exploredeeper.motion.TrackedHandPose
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import com.picoxr.exploredeeper.game.ControlScheme
import com.picoxr.exploredeeper.game.JumpInputMode
import kotlin.math.abs
import kotlin.math.sqrt

/** Thin, thread-safe adapter around Spatial SDK 6.1.9 tracking providers.
 *  Combines HMD pose, controller, and eye/hand tracking into one frame. */
class SpatialPlayerInputSource(
    private val hmdProvider: HMDTrackingProvider = HMDTrackingProvider(),
    private val controllerProvider: ControllerTrackingProvider = ControllerTrackingProvider(),
    private val handsFree: HandsFreeTracking = HandsFreeTracking(),
) : PlayerInputSource, AutoCloseable {
    private val latestFrame = AtomicReference(PlayerInputFrame())
    private val playtestFrame = AtomicReference<Pair<Long, PlayerInputFrame>?>(null)
    private val started = AtomicBoolean(false)
    @Volatile private var jumpInputMode = JumpInputMode.BUTTON
    @Volatile private var controlScheme = ControlScheme.AUTO
    private var previousHeadY: Float? = null
    private var previousHeadNanos: Long = 0L
    @Volatile private var lightJumpUntilNanos: Long = 0L
    private var lastLightJumpNanos: Long = 0L

    val handsFreeStatus: String get() = handsFree.statusSummary()
    val eyeSupport: String get() = handsFree.eyeSupport
    val handSupport: String get() = handsFree.handSupport

    private val hmdListener = DataProvider.DataListener<HMDTrackingData> { data ->
        val pose = data.hmdPose
        val now = System.nanoTime()
        val oldY = previousHeadY
        val oldTime = previousHeadNanos
        if (jumpInputMode == JumpInputMode.LIGHT_JUMP && oldY != null && oldTime > 0L) {
            val dt = (now - oldTime) / 1_000_000_000f
            val upwardSpeed = if (dt in 0.008f..0.12f) (pose.position.y - oldY) / dt else 0f
            if (upwardSpeed > 0.42f && now - lastLightJumpNanos > 850_000_000L) {
                lightJumpUntilNanos = now + 140_000_000L
                lastLightJumpNanos = now
            }
        }
        previousHeadY = pose.position.y
        previousHeadNanos = now
        latestFrame.updateAndGet { current ->
            current.copy(
                headPose = HeadPoseInput(
                    position = MotionVector3(pose.position.x, pose.position.y, pose.position.z),
                    rotation = MotionQuaternion(
                        pose.rotation.x,
                        pose.rotation.y,
                        pose.rotation.z,
                        pose.rotation.w,
                    ),
                ),
            )
        }
    }

    private val actionListener = ControllerTrackingProvider.ControllerActionListener(::onControllerAction)
    @Volatile private var controllerPoses: Pair<Long, ControllerTrackingData>? = null
    private val controllerPoseListener = DataProvider.DataListener<ControllerTrackingData> { data ->
        controllerPoses = System.nanoTime() to data
    }

    fun start() {
        if (!started.compareAndSet(false, true)) return
        hmdProvider.addListener(hmdListener)
        controllerProvider.addControllerActionListener(actionListener)
        controllerProvider.addListener(controllerPoseListener)
        hmdProvider.start()
        controllerProvider.start()
        handsFree.start()
    }

    override fun snapshot(): PlayerInputFrame {
        val now = System.nanoTime()
        val current = latestFrame.get()
        val hands = handsFree.visualHands(now)
        val controller = controllerPoses?.takeIf { now - it.first in 0..145_000_000L }?.second
        val tracked = current.copy(
            jumpPressed = current.jumpPressed || now < lightJumpUntilNanos,
            leftHand = (if (controlScheme != ControlScheme.HANDS_FREE) controller?.left?.let {
                TrackedHandPose(it.position.toMotion(), it.rotation.toMotion())
            } else null) ?: hands?.first,
            rightHand = (if (controlScheme != ControlScheme.HANDS_FREE) controller?.right?.let {
                TrackedHandPose(it.position.toMotion(), it.rotation.toMotion())
            } else null) ?: hands?.second,
        )
        val override = playtestFrame.get()
        if (override != null) {
            if (System.nanoTime() >= override.first) {
                playtestFrame.compareAndSet(override, null)
                return mergeHandsFree(tracked)
            }
            return override.second.copy(headPose = tracked.headPose, leftHand = tracked.leftHand, rightHand = tracked.rightHand)
        }
        return mergeHandsFree(tracked)
    }

    /** Merge eye-gaze / hand-pinch intent into the controller/HMD frame. */
    private fun mergeHandsFree(base: PlayerInputFrame): PlayerInputFrame {
        if (controlScheme == ControlScheme.CONTROLLER || !handsFree.isAvailable()) return base
        val intent = handsFree.intent(base.headPose.rotation)
        if (!intent.steering && !intent.jumpPressed && !intent.abilityPressed && intent.turnStickX == 0f) {
            return base
        }
        val controllerStickMagnitude =
            sqrt(base.moveStick.x * base.moveStick.x + base.moveStick.y * base.moveStick.y)
        // AUTO lets a live controller stick take precedence; HANDS_FREE forces the
        // gaze/hand stick even if a controller happens to be paired.
        val useHfStick = controlScheme == ControlScheme.HANDS_FREE || controllerStickMagnitude < 0.12f
        val moveStick = if (useHfStick && intent.steering) intent.moveStick else base.moveStick
        val turnX = if (abs(intent.turnStickX) > abs(base.turnStickX)) intent.turnStickX else base.turnStickX
        return base.copy(
            moveStick = moveStick,
            turnStickX = turnX,
            jumpPressed = base.jumpPressed || intent.jumpPressed,
            abilityPressed = base.abilityPressed || intent.abilityPressed,
        )
    }

    fun setControlScheme(scheme: ControlScheme) {
        controlScheme = scheme
    }

    fun refreshTrackingPermission() = handsFree.retryEyeIfNeeded()

    fun setPlaytestInput(frame: PlayerInputFrame, durationMillis: Long) {
        playtestFrame.set(System.nanoTime() + durationMillis.coerceIn(0L, 1000L) * 1_000_000L to frame)
    }

    fun setJumpInputMode(mode: JumpInputMode) {
        jumpInputMode = mode
        if (mode == JumpInputMode.BUTTON) lightJumpUntilNanos = 0L
    }

    fun supportSummary(): String =
        "HMD=${hmdProvider.supportState}, controllers=${controllerProvider.supportState}; ${handsFree.statusSummary()}"

    override fun close() {
        if (!started.compareAndSet(true, false)) return
        hmdProvider.removeListener(hmdListener)
        controllerProvider.removeControllerActionListener(actionListener)
        controllerProvider.removeListener(controllerPoseListener)
        hmdProvider.stop()
        controllerProvider.stop()
        handsFree.stop()
        latestFrame.set(PlayerInputFrame())
        controllerPoses = null
        playtestFrame.set(null)
    }

    private fun onControllerAction(action: ControllerActionData) {
        latestFrame.updateAndGet { current ->
            current.copy(
                moveStick = MotionVector2(
                    action.left.thumbstickValue.x,
                    action.left.thumbstickValue.y,
                ),
                turnStickX = action.right.thumbstickValue.x,
                // A is the right-hand primary button; X mirrors it for left-handed accessibility.
                jumpPressed = action.right.aButtonPressed || action.left.xButtonPressed,
                abilityPressed = action.right.gripPressed || action.left.gripPressed,
            )
        }
    }
}
