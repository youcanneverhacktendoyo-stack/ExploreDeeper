package com.picoxr.exploredeeper.game

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.picoxr.exploredeeper.motion.PlayerInputSource
import com.picoxr.exploredeeper.audio.nearbyAudioHazards
import com.picoxr.exploredeeper.content.DepthEnvironmentVisuals
import com.picoxr.exploredeeper.content.EntranceCampVisuals
import com.picoxr.exploredeeper.content.RunEntryVisuals
import com.picoxr.exploredeeper.content.PickupFeedbackVisuals
import com.picoxr.exploredeeper.content.RocketEquipmentVisuals
import com.picoxr.exploredeeper.content.ExpeditionVisuals
import com.picoxr.exploredeeper.content.HazardGlowBundle
import com.picoxr.exploredeeper.content.FirstPersonHands
import com.picoxr.exploredeeper.content.WellOpening
import com.picoxr.exploredeeper.motion.MotionVector3
import kotlin.math.cos
import kotlin.math.sin

class FallingRunComponent() : Component() {
    var inputSource: PlayerInputSource? = null
    var controller: FallingRunController = FallingRunController()
    var config: FallingRunConfig = FallingRunConfig()
    var platformEntities: List<Entity> = emptyList()
    var platformEntityThemes: List<CaveTheme> = emptyList()
    var platformReadabilityMarks: List<List<Entity>> = emptyList()
    var hazardEntities: List<Entity> = emptyList()
    var hazardGlowBundles: List<HazardGlowBundle> = emptyList()
    var hazardFlameTongues: List<List<Entity>> = emptyList()
    var hazardAudioEntities: List<Entity> = emptyList()
    var hudEntity: Entity? = null
    var environmentVisuals: DepthEnvironmentVisuals? = null
    var expeditionVisuals: ExpeditionVisuals? = null
    var entranceCamp: EntranceCampVisuals? = null
    val renderedPlatforms = ArrayList<RunPlatform>(40)
    var entryVisuals: RunEntryVisuals? = null
    var pickupFeedback: PickupFeedbackVisuals? = null
    var uiBridge: RunUiBridge? = null
    var pickupEntities: List<Entity> = emptyList()
    var pickupEntityKinds: List<PickupKind> = emptyList()
    var landingEffectEntities: List<Entity> = emptyList()
    var rocketEquipment: RocketEquipmentVisuals? = null
    var guardianEffectEntities: List<Entity> = emptyList()
    var firstPersonHands: FirstPersonHands? = null
    var opening: WellOpening? = null
    var survey: DepthSurvey? = null
    var surveyTime = 0f
    var handTime = 0f
    val visibleHazards = mutableSetOf<Int>()
    var thirdPersonAvatar: Entity? = null
    var observedLandingId: Int? = null
    var observedLandings: Int = 0
    var observedDamageHits: Int = 0
    var landingEffectSeconds: Float = 10f
    var hitAnimationSeconds: Float = 10f

    constructor(
        inputSource: PlayerInputSource,
        controller: FallingRunController,
        config: FallingRunConfig,
        platformEntities: List<Entity>,
        platformEntityThemes: List<CaveTheme>,
        hazardEntities: List<Entity>,
        hazardGlowBundles: List<HazardGlowBundle>,
        hazardFlameTongues: List<List<Entity>>,
        uiBridge: RunUiBridge,
        pickupEntities: List<Entity>,
        landingEffectEntities: List<Entity>,
        thirdPersonAvatar: Entity,
    ) : this() {
        this.inputSource = inputSource
        this.controller = controller
        this.config = config
        this.platformEntities = platformEntities
        this.platformEntityThemes = platformEntityThemes
        this.hazardEntities = hazardEntities
        this.hazardGlowBundles = hazardGlowBundles
        this.hazardFlameTongues = hazardFlameTongues
        this.uiBridge = uiBridge
        this.pickupEntities = pickupEntities
        this.landingEffectEntities = landingEffectEntities
        this.thirdPersonAvatar = thirdPersonAvatar
    }
}

/** Owns all per-frame scene mutation for the playable falling slice. */
class FallingRunSystem : System() {
    private var previousUpdateNanos = 0L
    override fun update(context: SceneUpdateContext) {
        val now = java.lang.System.nanoTime()
        val transitionDt = if (previousUpdateNanos == 0L) context.deltaTime
            else ((now - previousUpdateNanos) / 1_000_000_000f).coerceIn(0f, 1f)
        previousUpdateNanos = now
        val condition = EntityQueryCondition.hasComponent(FallingRunComponent::class.java)
        context.scene.queryEntity(condition).forEach { worldRoot ->
            val run = worldRoot.components[FallingRunComponent::class.java] ?: return@forEach
            val input = run.inputSource ?: return@forEach
            if (run.opening?.loaded == false) return@forEach
            run.config = run.uiBridge?.runConfig() ?: run.config
            if (run.uiBridge?.consumeRetryRequest() == true) run.controller.retry(run.config)
            val inputFrame = input.snapshot()
            val previewDepth = run.environmentVisuals?.previewDepth
            val previewCountdown = run.environmentVisuals?.previewCountdown
            val photo = run.environmentVisuals?.photoCamera
            val preview = previewDepth != null || previewCountdown != null || photo != null
            val allowInput = run.opening?.advance(transitionDt, inputFrame.jumpPressed, preview) != false
            val startFromHud = run.uiBridge?.consumeStartRequest() == true
            val surveyDepth = if (allowInput && !preview) run.survey?.frame(transitionDt, -run.controller.state.position.y) else null
            if (surveyDepth != null) run.surveyTime += context.deltaTime
            val simulatedState = if (photo != null) FallingRunState(
                phase = RunPhase.FALLING,
                position = MotionVector3(photo.x, photo.y, photo.z),
                elapsedSeconds = 0f,
            ) else if (surveyDepth != null) FallingRunState(
                phase = if (surveyDepth > 0f) RunPhase.FALLING else RunPhase.READY,
                position = run.survey!!.positionAt(surveyDepth),
                elapsedSeconds = run.surveyTime,
            ) else if (previewCountdown != null) run.controller.state.copy(
                phase = RunPhase.COUNTDOWN, position = FallingRunController.RUN_ENTRY_POSITION,
                phaseSeconds = 3f - previewCountdown, elapsedSeconds = 0f,
            ) else if (previewDepth != null) run.controller.state.copy(
                phase = RunPhase.FALLING,
                position = MotionVector3(FallingRunController.RUN_ENTRY_POSITION.x, -previewDepth, FallingRunController.RUN_ENTRY_POSITION.z),
            ) else if (!allowInput || run.environmentVisuals?.freezeRunForReview == true) run.controller.state else run.controller.update(
                input = inputFrame,
                deltaSeconds = context.deltaTime,
                config = run.config,
                transitionDeltaSeconds = transitionDt,
                startRequested = startFromHud,
            )
            val state = when {
                photo != null -> simulatedState.copy(yawDegrees = photo.yawDegrees)
                (previewDepth != null || previewCountdown != null) && run.environmentVisuals?.previewYaw != null ->
                    simulatedState.copy(yawDegrees = run.environmentVisuals!!.previewYaw!!)
                else -> simulatedState
            }
            run.environmentVisuals?.update(state.position,
                entranceLight = run.opening?.entranceLight ?: 1f, throatLight = run.opening?.throatLight ?: 1f)
            val playing = surveyDepth == null && !preview
            val target = if (playing && (state.phase == RunPhase.FALLING || state.phase == RunPhase.LANDING_BUFFER ||
                    state.phase == RunPhase.COUNTDOWN)) run.controller.nextLanding(state) else null
            run.expeditionVisuals?.update(state, target)
            run.entranceCamp?.update(state, context.deltaTime)
            run.entryVisuals?.update(state, previewDepth != null || surveyDepth != null && surveyDepth > .15f)
            if (playing && state.safeLandings > run.observedLandings) {
                run.observedLandingId = state.lastLandedPlatformId
                run.landingEffectSeconds = 0f
            } else {
                run.landingEffectSeconds += context.deltaTime
            }
            if (playing) run.observedLandings = state.safeLandings
            if (playing && state.damageHits > run.observedDamageHits) {
                run.hitAnimationSeconds = 0f
                run.environmentVisuals?.triggerDamagePulse()
            } else {
                run.hitAnimationSeconds += context.deltaTime
            }
            if (playing) run.observedDamageHits = state.damageHits

            val inverseYaw = -state.yawDegrees
            val thirdPerson = surveyDepth == null && run.uiBridge?.settings()?.cameraMode == CameraMode.THIRD_PERSON
            worldRoot.components[TransformComponent::class.java]?.apply {
                if (photo != null) {
                    val photoRoot = WorldFollowPlanner.photoRoot(
                        state.position, state.yawDegrees, photo.pitchDegrees)
                    position = Vector3(photoRoot.position.x, photoRoot.position.y, photoRoot.position.z)
                    quaternion = Quat(
                        photoRoot.rotation.x, photoRoot.rotation.y,
                        photoRoot.rotation.z, photoRoot.rotation.w)
                } else {
                    val worldPosition = WorldFollowPlanner.worldPosition(state.position, state.yawDegrees, thirdPerson)
                    position = Vector3(worldPosition.x, worldPosition.y, worldPosition.z)
                    eulerAngles = EulerAngles(0f, inverseYaw, 0f)
                }
            }
            run.handTime += transitionDt
            run.firstPersonHands?.update(inputFrame, run.config.eyeHeightMeters, run.handTime,
                show = run.opening?.revealed != false && !thirdPerson && !preview && state.phase != RunPhase.FAILED)
            val pose = ExplorerAnimationGraph.evaluate(state, inputFrame.moveStick, run.hitAnimationSeconds)
            if (previewDepth == null && surveyDepth == null && photo == null) {
                val landingPreview = if (state.awaitingDrop && target != null) LandingPreview.from(state, target, run.config) else null
                run.uiBridge?.publish(state, run.config, pose.motion, transitionDt, landingPreview)
            }
            if (previewDepth == null && previewCountdown == null && surveyDepth == null && photo == null) run.pickupFeedback?.update(state, transitionDt)
            run.hudEntity?.components?.get(TransformComponent::class.java)?.apply {
                val inRun = state.phase != RunPhase.READY && state.phase != RunPhase.FAILED && state.phase != RunPhase.COMPLETE
                val atCore = state.phase == RunPhase.COMPLETE || (surveyDepth ?: 0f) >= FallingRunController.CORE_DEPTH_METERS
                position = when {
                    run.opening?.revealed == false -> Vector3(0f, 1.58f, -.84f)
                    atCore -> Vector3(0f, 1.16f, -1.55f)
                    thirdPerson -> Vector3(-.32f, 1.96f, -1.35f)
                    state.awaitingDrop -> Vector3(0f, run.config.eyeHeightMeters - .12f, -1.48f)
                    inRun -> Vector3(0f, run.config.eyeHeightMeters + .38f, -1.35f)
                    else -> Vector3(0f, 1.58f, -1.35f)
                }
                scaleVector = when {
                    previewDepth != null || photo != null -> CULLED_SCALE
                    run.opening?.revealed == false -> Vector3(.80f)
                    atCore -> Vector3(.96f)
                    inRun || thirdPerson -> Vector3(.92f)
                    else -> Vector3(1.05f)
                }
            }
            val audioHazards = nearbyAudioHazards(state, run.controller.hazards)
            run.hazardAudioEntities.forEachIndexed { index, entity ->
                val center = audioHazards.getOrNull(index)?.centerAt(state.elapsedSeconds)
                entity.components[TransformComponent::class.java]?.position = if (center == null) {
                    Vector3(0f, -1000f, 0f)
                } else Vector3(center.x, center.y, center.z)
            }
            run.thirdPersonAvatar?.components?.get(TransformComponent::class.java)?.apply {
                position = Vector3(0f, THIRD_PERSON_WORLD_Y + pose.verticalOffset +
                    if (state.phase == RunPhase.COUNTDOWN) .085f else 0f, -THIRD_PERSON_WORLD_DISTANCE)
                val avatarVisible = run.opening?.revealed != false && when {
                    photo != null -> photo.showAvatar
                    else -> thirdPerson && previewDepth == null
                }
                scaleVector = if (avatarVisible) Vector3(
                    THIRD_PERSON_SCALE * pose.horizontalScale,
                    THIRD_PERSON_SCALE * pose.verticalScale,
                    THIRD_PERSON_SCALE * pose.horizontalScale,
                ) else CULLED_SCALE
                eulerAngles = EulerAngles(pose.bodyPitch, state.yawDegrees + PLAYER_MODEL_YAW_OFFSET, pose.bodyRoll)
            }

            val coreProximity = ((-state.position.y - 711f) / 9f).coerceIn(0f, 1f)
            val deckSightDistance = PLATFORM_CULL_DISTANCE - 7f * coreProximity
            CaveTheme.entries.forEach { theme ->
                val themedPlatforms = run.controller.platformsOf(theme)
                    .asSequence()
                    .filter { kotlin.math.abs(it.baseCenter.y - state.position.y) < deckSightDistance }
                    .filter { it.id !in state.brokenPlatformIds }
                    .sortedBy { kotlin.math.abs(it.baseCenter.y - state.position.y) }
                    .toList()
                var themedIndex = 0
                run.platformEntities.forEachIndexed { index, entity ->
                    if (run.platformEntityThemes.getOrNull(index) != theme) return@forEachIndexed
                    val platform = themedPlatforms.getOrNull(themedIndex++)
                    if (platform == null) {
                        entity.components[TransformComponent::class.java]?.scaleVector = CULLED_SCALE
                    } else {
                        val center = platform.centerAt(state.elapsedSeconds)
                        val marks = PlatformReadability.marks(platform.readabilityKind)
                        run.platformReadabilityMarks.getOrNull(index)?.forEachIndexed { markIndex, entity ->
                            val mark = marks.getOrNull(markIndex)
                            entity.components[TransformComponent::class.java]?.apply {
                                if (mark == null) scaleVector = CULLED_SCALE
                                else {
                                    position = Vector3(mark.position.x, mark.position.y, mark.position.z)
                                    scaleVector = Vector3(mark.size.x, mark.size.y, mark.size.z)
                                    eulerAngles = EulerAngles(0f, mark.yaw, 0f)
                                }
                            }
                        }
                        entity.components[TransformComponent::class.java]?.apply {
                            position = Vector3(center.x, center.y - 0.12f, center.z)
                            scaleVector = Vector3(platform.halfWidth * 2f, 0.24f, platform.halfDepth * 2f)
                        }
                    }
                }
            }
            run.hazardEntities.forEachIndexed { index, entity ->
                val hazard = run.controller.hazards[index]
                val nearPlayer = state.phase != RunPhase.FAILED &&
                    kotlin.math.abs(hazard.baseCenter.y - state.position.y) < HAZARD_CULL_DISTANCE
                val glow = run.hazardGlowBundles.getOrNull(index)
                if (!nearPlayer) {
                    if (run.visibleHazards.remove(index)) {
                        entity.components[TransformComponent::class.java]?.scaleVector = CULLED_SCALE
                        glow?.light?.components?.get(PointLightComponent::class.java)?.intensity = 0f
                    }
                    return@forEachIndexed
                }
                run.visibleHazards.add(index)
                val center = hazard.centerAt(state.elapsedSeconds)
                val phase = hazard.phaseAt(state.elapsedSeconds)
                entity.components[TransformComponent::class.java]?.apply {
                    position = Vector3(center.x, center.y, center.z)
                    scaleVector = Vector3(
                        hazard.halfExtents.x * 2f,
                        hazard.halfExtents.y * 2f,
                        hazard.halfExtents.z * 2f,
                    )
                    eulerAngles = if (hazard.kind == HazardKind.PENDULUM) {
                        EulerAngles(0f, 0f, sin(state.elapsedSeconds * hazard.movementSpeed) * 35f)
                    } else {
                        EulerAngles(0f, 0f, 0f)
                    }
                }
                // The metal/rock body stays at its real size. Only its light changes.
                if (glow != null) {
                    val pulse = 1f + sin(state.elapsedSeconds * 7f + hazard.id.toFloat()) * .14f
                    val glowLight = glow.light.components[PointLightComponent::class.java]
                    glow.light.components[TransformComponent::class.java]?.position = Vector3(center.x, center.y, center.z)
                    glowLight?.intensity = when (phase) {
                        HazardPhase.DORMANT -> 0f
                        HazardPhase.WARNING -> 380f * pulse
                        HazardPhase.ACTIVE -> 790f * pulse
                    }
                }
                // --- FLAME vent: organic flicker + sway on the three flame tongues ---
                if (hazard.kind == HazardKind.FLAME) {
                    run.hazardFlameTongues.getOrNull(index)?.forEachIndexed { tongueIndex, tongue ->
                        val baseHeight = .32f + tongueIndex * .025f
                        val flicker = 1f + sin(state.elapsedSeconds * (9f + tongueIndex * 2.3f) + tongueIndex * 1.7f) * 0.12f
                        val sway = sin(state.elapsedSeconds * (6f + tongueIndex * 1.7f) + tongueIndex) * 7f
                        tongue.components[TransformComponent::class.java]?.apply {
                            val height = baseHeight * flicker
                            scaleVector = if (phase == HazardPhase.ACTIVE) Vector3(.105f, height, .105f) else CULLED_SCALE
                            position = Vector3((tongueIndex - 1) * .10f, -.17f + height * .5f, 0f)
                            eulerAngles = EulerAngles(
                                0f,
                                tongueIndex * 37f + state.elapsedSeconds * (2f + tongueIndex),
                                (tongueIndex - 1) * 8f + sway,
                            )
                        }
                    }
                }
            }
            val visiblePickups = if (surveyDepth == null && (state.phase == RunPhase.FALLING || state.phase == RunPhase.LANDING_BUFFER))
                PickupVisualPlanner.visible(run.controller, state).groupBy { it.pickup.kind } else emptyMap()
            val pickupSlots = IntArray(PickupKind.entries.size)
            run.pickupEntities.forEachIndexed { index, entity ->
                val kind = run.pickupEntityKinds.getOrNull(index) ?: return@forEachIndexed
                val placement = visiblePickups[kind]?.getOrNull(pickupSlots[kind.ordinal]++)
                entity.components[TransformComponent::class.java]?.apply {
                    if (placement == null) scaleVector = CULLED_SCALE
                    else {
                        val center = placement.center
                        position = Vector3(center.x, center.y + sin(state.elapsedSeconds * 2f + placement.pickup.id) * .035f, center.z)
                        scaleVector = Vector3(.36f)
                        eulerAngles = EulerAngles(0f, state.elapsedSeconds * 32f, 0f)
                    }
                }
            }
            val landing = run.controller.platformById(run.observedLandingId)
            run.rocketEquipment?.update(state.diveTargetPlatformId != null && state.phase != RunPhase.FAILED &&
                previewDepth == null, state.elapsedSeconds)
            run.guardianEffectEntities.forEachIndexed { index, entity ->
                val pulse = 1f + sin(state.elapsedSeconds * 3f) * .012f
                entity.components[TransformComponent::class.java]?.apply {
                    position = Vector3(state.position.x, state.position.y + .90f, state.position.z)
                    scaleVector = if (state.guardianSeconds <= 0f || previewDepth != null) CULLED_SCALE else when (index) {
                        0 -> Vector3(1.48f * pulse, 2.15f * pulse, 1.48f * pulse)
                        1 -> Vector3(1.12f * pulse, 1f, 1.12f * pulse)
                        else -> Vector3(1.12f * pulse, 1f, 1.63f * pulse)
                    }
                    eulerAngles = when (index) {
                        0, 1 -> EulerAngles(0f, 0f, 0f)
                        2 -> EulerAngles(90f, 0f, 0f)
                        else -> EulerAngles(90f, 90f, 0f)
                    }
                }
            }
            run.landingEffectEntities.forEachIndexed { index, entity ->
                val age = run.landingEffectSeconds
                val active = playing && landing != null && age < 0.62f
                val angle = index * (Math.PI * 2.0 / run.landingEffectEntities.size.coerceAtLeast(1))
                val distance = 0.15f + age * (0.75f + (index % 3) * 0.08f)
                entity.components[TransformComponent::class.java]?.apply {
                    position = if (active) Vector3(
                        landing!!.centerAt(state.elapsedSeconds).x + cos(angle).toFloat() * distance,
                        landing.baseCenter.y + 0.16f + age * (0.7f + (index % 2) * 0.16f),
                        landing.baseCenter.z + sin(angle).toFloat() * distance,
                    ) else Vector3(0f, 0f, 0f)
                    val fadeScale = if (active) (0.12f * (1f - age / 0.62f)).coerceAtLeast(0.025f) else 0.0001f
                    scaleVector = Vector3(fadeScale)
                }
            }
            run.environmentVisuals?.markFrameComplete(state.position, state.yawDegrees)
            run.opening?.finishFrame(worldRoot)
        }
    }

    private companion object {
        /** Avoid Entity.enabled from the ECS worker: SDK visibility mutations are main-thread only. */
        val CULLED_SCALE = Vector3(0.0001f)
        /** Vertical windows around the player within which scene pools stay visible. */
        const val PLATFORM_CULL_DISTANCE = 14f
        const val HAZARD_CULL_DISTANCE = 30f
        // Put the course below and behind the viewer for a comfortable elevated
        // overview. The HMD horizon remains stable; the world is never forcibly tilted.
        const val THIRD_PERSON_WORLD_Y = WorldFollowPlanner.THIRD_PERSON_WORLD_Y
        const val THIRD_PERSON_WORLD_DISTANCE = WorldFollowPlanner.THIRD_PERSON_WORLD_DISTANCE
        const val THIRD_PERSON_SCALE = 1.5f
        const val PLAYER_MODEL_YAW_OFFSET = 180f
    }

}
