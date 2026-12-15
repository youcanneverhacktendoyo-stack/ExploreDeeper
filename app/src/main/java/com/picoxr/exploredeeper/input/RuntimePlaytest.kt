package com.picoxr.exploredeeper.input

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.util.Log
import com.picoxr.exploredeeper.game.CameraMode
import com.picoxr.exploredeeper.game.FallingRunController
import com.picoxr.exploredeeper.game.RunUiBridge
import com.picoxr.exploredeeper.content.DepthEnvironmentVisuals
import com.picoxr.exploredeeper.content.FirstPersonHands
import com.picoxr.exploredeeper.content.PhotoCamera
import com.picoxr.exploredeeper.content.WellOpening
import com.picoxr.exploredeeper.game.DiveSkill
import com.picoxr.exploredeeper.game.DepthSurvey
import com.picoxr.exploredeeper.game.GeologicalPassage
import com.picoxr.exploredeeper.game.ExplorerAvatarAnimator
import com.picoxr.exploredeeper.motion.MotionVector2
import com.picoxr.exploredeeper.motion.PlayerInputFrame
import org.json.JSONObject
import java.io.Closeable
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.sin

class RuntimePlaytest(
    private val context: Context,
    private val input: SpatialPlayerInputSource,
    private val controller: FallingRunController,
    private val bridge: RunUiBridge,
    private val environmentVisuals: DepthEnvironmentVisuals,
    private val avatarAnimator: ExplorerAvatarAnimator,
    private val opening: WellOpening,
    private val viewHands: FirstPersonHands,
    private val survey: DepthSurvey? = null,
) : Closeable {
    private val enabled = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getBooleanExtra("hudStart", false)) bridge.requestStart()
            if (intent.getBooleanExtra("surveyDescend", false)) survey?.descend()
            if (intent.getBooleanExtra("surveyPause", false)) survey?.pause()
            if (intent.getBooleanExtra("surveyExit", false)) survey?.exit()
            if (intent.hasExtra("surveyDepth")) survey?.inspect(intent.getFloatExtra("surveyDepth", Float.NaN))
            if (intent.hasExtra("sceneYaw")) {
                val yaw = intent.getFloatExtra("sceneYaw", Float.NaN)
                environmentVisuals.previewYaw = yaw.takeIf { it.isFinite() && it >= 0f }?.rem(360f)
            }
            if (intent.hasExtra("reducedFallSpeed")) {
                bridge.updateSettings(bridge.settings().copy(reducedFallSpeed = intent.getBooleanExtra("reducedFallSpeed", false)))
            }
            if (intent.hasExtra("sceneCountdown")) {
                val digit = intent.getIntExtra("sceneCountdown", 0)
                environmentVisuals.previewCountdown = digit.takeIf { it in 1..3 }
            }
            intent.getStringExtra("skill")?.let { name ->
                DiveSkill.entries.firstOrNull { it.name == name }?.let { skill ->
                    bridge.updateSettings(bridge.settings().copy(diveSkill = skill))
                }
            }
            if (intent.hasExtra("sceneDepth")) {
                val depth = intent.getFloatExtra("sceneDepth", -1f)
                environmentVisuals.previewDepth = if (depth < 0f) null else depth.coerceIn(0f, 720f)
            }
            if (intent.hasExtra("photo")) {
                if (!intent.getBooleanExtra("photo", false)) {
                    environmentVisuals.photoCamera = null
                } else {
                    val depth = intent.getFloatExtra("photoDepth", 0f).coerceIn(0f, 720f)
                    var px = intent.getFloatExtra("photoX", Float.NaN)
                    var py = intent.getFloatExtra("photoY", Float.NaN)
                    var pz = intent.getFloatExtra("photoZ", Float.NaN)
                    if (intent.getBooleanExtra("photoLane", false)) {
                        val lane = DepthSurvey().positionAt(depth)
                        if (px.isNaN()) px = lane.x
                        if (pz.isNaN()) pz = lane.z
                    }
                    if (px.isNaN()) px = FallingRunController.RUN_ENTRY_POSITION.x
                    if (pz.isNaN()) pz = FallingRunController.RUN_ENTRY_POSITION.z
                    if (py.isNaN()) py = -depth
                    val yaw = intent.getFloatExtra("photoYaw", 0f).takeIf { it.isFinite() }?.rem(360f) ?: 0f
                    val pitch = intent.getFloatExtra("photoPitch", 0f).takeIf { it.isFinite() }?.coerceIn(-89f, 89f) ?: 0f
                    val showAvatar = intent.getBooleanExtra("photoAvatar", false)
                    environmentVisuals.photoCamera = PhotoCamera(px, py, pz, yaw, pitch, showAvatar)
                }
            }
            if (intent.hasExtra("freezeRun")) environmentVisuals.freezeRunForReview = intent.getBooleanExtra("freezeRun", false)
            intent.getStringExtra("camera")?.let { name ->
                CameraMode.entries.firstOrNull { it.name == name }?.let { mode ->
                    bridge.updateSettings(bridge.settings().copy(cameraMode = mode))
                }
            }
            if (intent.hasExtra("moveX") || intent.hasExtra("moveY") || intent.hasExtra("jump") ||
                intent.hasExtra("ability") || intent.hasExtra("turn")
            ) {
                input.setPlaytestInput(
                    PlayerInputFrame(
                        moveStick = MotionVector2(
                            intent.getFloatExtra("moveX", 0f).coerceIn(-1f, 1f),
                            intent.getFloatExtra("moveY", 0f).coerceIn(-1f, 1f),
                        ),
                        turnStickX = intent.getFloatExtra("turn", 0f).coerceIn(-1f, 1f),
                        jumpPressed = intent.getBooleanExtra("jump", false),
                        abilityPressed = intent.getBooleanExtra("ability", false),
                    ),
                    intent.getIntExtra("holdMillis", 250).toLong(),
                )
            }
            val run = controller.state
            val completedFrame = environmentVisuals.completedFrame
            val target = controller.nextLanding(run)
            val landingPreview = bridge.state.value.landingPreview
            val center = target?.centerAt(run.elapsedSeconds)
            val rotation = input.snapshot().headPose.rotation
            val forwardX = -(2f * (rotation.x * rotation.z + rotation.w * rotation.y))
            val forwardZ = -(1f - 2f * (rotation.x * rotation.x + rotation.y * rotation.y))
            val length = sqrt(forwardX * forwardX + forwardZ * forwardZ).coerceAtLeast(0.001f)
            val radians = Math.toRadians(run.yawDegrees.toDouble())
            Log.i("ExplorePlaytest", JSONObject().apply {
                put("requestId", intent.getStringExtra("requestId"))
                put("phase", run.phase.name)
                put("avatarPlayback", avatarAnimator.playbackStatus())
                put("deathPoseHeld", avatarAnimator.isDeathPoseHeld())
                put("elapsed", run.elapsedSeconds)
                put("x", run.position.x)
                put("y", run.position.y)
                put("z", run.position.z)
                put("velocity", run.verticalVelocity)
                put("yaw", run.yawDegrees)
                put("score", run.score)
                put("depth", run.maximumDepth)
                put("lives", run.lives)
                put("unlimitedLives", bridge.runConfig().testingUnlimitedLives)
                put("surveyActive", survey?.state?.value?.active == true)
                put("surveyDescending", survey?.state?.value?.descending == true)
                val strata = GeologicalPassage.at(completedFrame.depth)
                put("rockFrom", strata.upper.name)
                put("rockTo", strata.lower.name)
                put("rockBlend", strata.fraction)
                put("landings", run.safeLandings)
                put("awaitingDrop", run.awaitingDrop)
                put("landingImpactSpeed", run.landingImpactSpeed)
                put("damage", run.damageHits)
                put("pickups", run.collectedPickupIds.size)
                put("activeHearts", controller.activeHearts().size)
                put("heartsHealed", run.heartsHealed)
                put("committed", run.inputCommittedSinceLanding)
                put("canRetry", run.canRetry(bridge.settings().toRunConfig()))
                put("camera", bridge.settings().cameraMode.name)
                put("openingBeat", opening.beat.value.name)
                put("vaultLoaded", opening.loaded)
                put("vaultRevealed", opening.revealed)
                put("viewHandsShown", viewHands.shown)
                put("trackedGloves", viewHands.trackedGloves)
                put("reducedFallSpeed", bridge.settings().reducedFallSpeed)
                put("gravity", bridge.settings().toRunConfig().gravity)
                put("pickupHelp", bridge.state.value.pickupHelp?.title)
                put("pickupHelpControls", bridge.state.value.pickupHelp?.controls)
                put("pickupNotice", bridge.state.value.pickupNotice)
                put("scenePreviewYaw", environmentVisuals.previewYaw)
                put("forwardX", (forwardX * cos(radians) - forwardZ * sin(radians)) / length)
                put("forwardZ", (forwardX * sin(radians) + forwardZ * cos(radians)) / length)
                put("lastLanding", run.lastLandedPlatformId)
                put("targetId", target?.id)
                put("dropAlignment", landingPreview?.alignment?.name)
                put("targetX", center?.x)
                put("targetY", center?.y)
                put("targetZ", center?.z)
                put("targetWidth", target?.halfWidth)
                put("targetSpeed", target?.horizontalVelocityAt(run.elapsedSeconds))
                put("input", input.supportSummary())
                put("scenePreviewDepth", environmentVisuals.previewDepth)
                put("photoCamera", environmentVisuals.photoCamera?.let {
                    JSONObject().put("x", it.x.toDouble()).put("y", it.y.toDouble())
                        .put("z", it.z.toDouble()).put("yaw", it.yawDegrees.toDouble())
                        .put("pitch", it.pitchDegrees.toDouble())
                        .put("avatar", it.showAvatar)
                })
                put("renderedDepth", environmentVisuals.renderedDepth)
                put("completedVisualFrame", completedFrame.sequence)
                put("completedVisualDepth", completedFrame.depth)
                put("completedVisualYaw", completedFrame.yawDegrees)
                put("visualFrameAgeMillis", if (completedFrame.completedNanos == 0L) -1L else
                    (System.nanoTime() - completedFrame.completedNanos) / 1_000_000L)
                put("scenePreviewCountdown", environmentVisuals.previewCountdown)
                put("phaseSeconds", run.phaseSeconds)
                put("diveEnergy", run.diveEnergy)
                put("skillsUsed", run.skillsUsed)
                put("goldCoins", run.goldCoins)
                put("coinsCollected", run.coinsCollected)
                put("guardianSeconds", run.guardianSeconds)
                put("guardianActivations", run.guardianActivations)
                put("skill", bridge.settings().diveSkill.name)
                put("frozenForReview", environmentVisuals.freezeRunForReview)
                put("diveTarget", run.diveTargetPlatformId)
            }.toString())
        }
    }

    init {
        if (enabled) context.registerReceiver(
            receiver,
            IntentFilter("com.picoxr.exploredeeper.DEBUG_INPUT"),
            "android.permission.DUMP",
            null,
            Context.RECEIVER_EXPORTED,
        )
    }

    override fun close() {
        if (enabled) context.unregisterReceiver(receiver)
        input.setPlaytestInput(PlayerInputFrame(), 0L)
        environmentVisuals.previewDepth = null
        environmentVisuals.previewCountdown = null
        environmentVisuals.photoCamera = null
    }
}
