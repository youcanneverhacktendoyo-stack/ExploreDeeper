package com.picoxr.exploredeeper.content

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.registerSystem
import com.pico.spatial.ui.foundation.dsl.unregisterSystem
import com.picoxr.exploredeeper.input.SpatialPlayerInputSource
import com.picoxr.exploredeeper.input.RuntimePlaytest
import com.picoxr.exploredeeper.game.FallingRunComponent
import com.picoxr.exploredeeper.game.FallingRunConfig
import com.picoxr.exploredeeper.game.FallingRunController
import com.picoxr.exploredeeper.game.PickupKind
import com.picoxr.exploredeeper.game.PickupVisualPlanner
import com.picoxr.exploredeeper.game.FallingRunSystem
import com.picoxr.exploredeeper.game.DepthSurvey
import com.picoxr.exploredeeper.game.CaveTheme
import com.picoxr.exploredeeper.game.PlatformKind
import com.picoxr.exploredeeper.game.CameraMode
import com.picoxr.exploredeeper.game.ExplorerAvatarAnimator
import com.picoxr.exploredeeper.game.RunPlatform
import com.picoxr.exploredeeper.game.RunPickup
import com.picoxr.exploredeeper.game.PreferencesBestDepthStore
import com.picoxr.exploredeeper.game.PreferencesTutorialStore
import com.picoxr.exploredeeper.game.RunUiBridge
import com.picoxr.exploredeeper.game.PreferencesLeaderboardRepository
import com.picoxr.exploredeeper.game.LeaderboardSync
import com.picoxr.exploredeeper.game.RemoteLeaderboardAdapter
import com.picoxr.exploredeeper.game.PicoAccountIdentityProvider
import com.picoxr.exploredeeper.motion.TurnMode
import com.pico.spatial.ui.platform.HandController
import com.pico.spatial.ui.platform.HandControllerHapticType
import com.pico.spatial.ui.platform.LocalHandControllerHaptic
import com.pico.spatial.ui.platform.LocalStageUpperLimbRenderModelManager
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.picoxr.exploredeeper.audio.SpatialAudioRig
import com.picoxr.exploredeeper.motion.MotionVector3
import kotlinx.coroutines.delay

@Composable
fun HomeStage(
    sceneFactory: ExploreDeeperSceneFactory,
    practiceRun: Boolean = false,
    musicOn: Boolean = true,
    onToggleMusic: () -> Unit = {},
    onExit: () -> Unit = {},
) {
    val input = remember { SpatialPlayerInputSource() }
    val context = LocalContext.current
    // Debug-only visual-review depth, supplied through the launch intent by
    // the runtime screenshot harness. Release builds remain on the menu/READY flow.
    val debugPreview = remember(context) {
        val debuggable = context.applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
        val intent = (context as? android.app.Activity)?.intent
        if (debuggable && intent != null) {
            Triple(
                intent.getFloatExtra("previewDepth", -1f),
                intent.getFloatExtra("previewYaw", -1f),
                intent.getIntExtra("previewCountdown", 0),
            )
        } else Triple(-1f, -1f, 0)
    }
    val locomotionRoot = remember {
        Entity().apply { components[TransformComponent::class.java]?.scaleVector = Vector3(.0001f) }
    }
    val runController = remember { FallingRunController() }
    val platformEntities = remember { mutableListOf<Entity>() }
    val platformEntityThemes = remember { mutableListOf<CaveTheme>() }
    val platformReadabilityMarks = remember { mutableListOf<List<Entity>>() }
    val hazardEntities = remember { mutableListOf<Entity>() }
    val hazardGlowBundles = remember { mutableListOf<com.picoxr.exploredeeper.content.HazardGlowBundle>() }
    val hazardFlameTongues = remember { mutableListOf<List<Entity>>() }
    val pickupEntities = remember { mutableListOf<Entity>() }
    val pickupEntityKinds = remember { mutableListOf<PickupKind>() }
    val landingEffectEntities = remember { mutableListOf<Entity>() }
    val guardianEffectEntities = remember { mutableListOf<Entity>() }
    val firstPersonHands = remember { FirstPersonHands() }
    val thirdPersonAvatar = remember { sceneFactory.createThirdPersonAvatar() }
    val avatarAnimator = remember { ExplorerAvatarAnimator() }
    val ambienceAnchors = remember { mutableListOf<Entity>() }
    val hazardAudioEntities = remember { mutableListOf<Entity>() }
    val feedbackAnchor = remember { Entity() }
    val hudAnchor = remember { arrayOfNulls<Entity>(1) }
    val audioRig = remember { SpatialAudioRig(context.applicationContext) }
    val environmentVisuals = remember { DepthEnvironmentVisuals() }
    val survey = remember(practiceRun) { if (practiceRun) DepthSurvey() else null }
    val surveyStatus = survey?.state?.collectAsState()?.value
    val entryVisuals = remember { RunEntryVisuals() }
    val expeditionVisuals = remember { ExpeditionVisuals(sceneFactory) }
    val entranceCamp = remember { EntranceCampVisuals(sceneFactory) }
    val opening = remember { WellOpening() }
    val openingBeat = opening.beat.collectAsState().value
    val pickupFeedback = remember { PickupFeedbackVisuals(sceneFactory, runController.pickups) }
    val rocketEquipment = remember { RocketEquipmentVisuals(sceneFactory) }
    val sceneReady = remember { mutableStateOf(false) }
    val leaderboardRepository = remember { PreferencesLeaderboardRepository(context.applicationContext) }
    val leaderboardSync = remember { LeaderboardSync(leaderboardRepository, RemoteLeaderboardAdapter()) }
    val uiBridge = remember {
        RunUiBridge(
            PreferencesBestDepthStore(context.applicationContext),
            leaderboardRepository,
            runController.courseSeed,
            PicoAccountIdentityProvider(context.applicationContext),
            // Reuse the course already built by the controller instead of regenerating
            // the full 720 m course (platforms + hazards + pickups + validation) again.
            pickupCatalog = runController.pickups,
            tutorialStore = PreferencesTutorialStore(context.applicationContext),
            onRecordSubmitted = leaderboardSync::flush,
            practiceRun = practiceRun,
        )
    }
    // Replay anything left pending from earlier offline runs whenever the stage opens.
    LaunchedEffect(leaderboardSync) { leaderboardSync.flush() }
    val uiState = uiBridge.state.collectAsState().value
    val haptics = LocalHandControllerHaptic.current
    val upperLimb = LocalStageUpperLimbRenderModelManager.current
    DisposableEffect(upperLimb) {
        val result = upperLimb.setUpperLimbRenderMode(UpperLimbRenderMode.Hidden)
        android.util.Log.i("ExplorePresence", "realUpperLimb=Hidden result=$result")
        onDispose { upperLimb.setUpperLimbRenderMode(UpperLimbRenderMode.Default) }
    }

    LaunchedEffect(sceneReady.value) {
        if (sceneReady.value) {
            if (debugPreview.first >= 0f) {
                environmentVisuals.previewDepth = debugPreview.first.coerceIn(0f, 720f)
            }
            if (debugPreview.second >= 0f) environmentVisuals.previewYaw = debugPreview.second
            if (debugPreview.third in 1..3) environmentVisuals.previewCountdown = debugPreview.third
            environmentVisuals.populate(locomotionRoot)
            expeditionVisuals.populate(locomotionRoot)
            entranceCamp.populate(locomotionRoot)
            input.refreshTrackingPermission()
            opening.onSceneLoaded()
            android.util.Log.i("ExploreChristmas", "sceneReady preview=$debugPreview")
        }
    }

    LaunchedEffect(audioRig) {
        while (true) {
            val run = runController.state
            audioRig.update(run, runController.hazards, survey?.currentDepth, runController.platformById(run.lastLandedPlatformId))
            delay(32)
        }
    }

    LaunchedEffect(uiState.avatarMotion, uiState.safeLandings, uiState.damageHits, uiState.settings.cameraMode) {
        if (uiState.settings.cameraMode == CameraMode.THIRD_PERSON) {
            avatarAnimator.play(uiState.avatarMotion)
        }
    }

    LaunchedEffect(avatarAnimator) {
        while (true) {
            avatarAnimator.holdDeathPose()
            delay(33)
        }
    }

    LaunchedEffect(uiState.settings.jumpInputMode) { input.setJumpInputMode(uiState.settings.jumpInputMode) }
    LaunchedEffect(uiState.settings.controlScheme) { input.setControlScheme(uiState.settings.controlScheme) }
    LaunchedEffect(uiState.safeLandings) {
        if (uiState.safeLandings > 0) {
            val landing = HandControllerHapticType.custom(115, 92, 28)
            haptics.feedback(landing, HandController.Left)
            haptics.feedback(landing, HandController.Right)
        }
    }
    LaunchedEffect(uiState.damageHits) {
        if (uiState.damageHits > 0) {
            val damage = HandControllerHapticType.custom(230, 70, 90)
            haptics.feedback(damage, HandController.Left)
            haptics.feedback(damage, HandController.Right)
        }
    }
    LaunchedEffect(uiState.pickupsCollected) {
        if (uiState.pickupsCollected > 0) {
            val pickup = HandControllerHapticType.custom(72, 210, 20)
            haptics.feedback(pickup, HandController.Left)
            haptics.feedback(pickup, HandController.Right)
        }
    }

    // In Full Space the origin is on the floor below the HMD. The HUD is an actual
    // SpatialView attachment: a Compose z-index only reorders flat UI and cannot make a
    // dependable head-readable XR panel. Keep the attachment outside locomotionRoot so
    // course motion never drags the HUD down the shaft.
    SpatialView(
        modifier = Modifier.fillMaxSize(),
        attachments = {
            AttachmentPanel(HUD_ATTACHMENT_ID) {
                if (openingBeat == WellOpening.Beat.READY && survey != null && surveyStatus?.active == true) {
                    SurveyHud(survey, surveyStatus, uiState)
                } else if (openingBeat == WellOpening.Beat.READY) {
                    RunHud(
                        uiState = uiState,
                        onStart = uiBridge::requestStart,
                        onRetry = uiBridge::requestRetry,
                        onSettingsChanged = uiBridge::updateSettings,
                        onDismissTutorial = uiBridge::dismissTutorial,
                        onExit = onExit,
                        musicOn = musicOn,
                        onToggleMusic = onToggleMusic,
                        onSurvey = survey?.let { it::descend },
                        onInspectCore = survey?.let { { it.inspect(720f) } },
                        onInspectIce = survey?.let { { it.inspect(com.picoxr.exploredeeper.game.ExpeditionLandmark.ICEFALL.depth) } },
                    )
                } else {
                    OpeningCaption(openingBeat)
                }
            }
        },
        initial = { content, attachments ->
            content.addEntity(opening.curtain)
            content.addEntity(locomotionRoot)
            sceneFactory.resetStageCaches()
            // Surface the HUD before the (yielding) world build so the player sees the
            // READY panel and guidance instead of an empty stage during startup.
            attachments.entity(HUD_ATTACHMENT_ID)?.apply {
                hudAnchor[0] = this
                locomotionRoot.components[FallingRunComponent::class.java]?.hudEntity = this
                components[TransformComponent::class.java]?.apply {
                    position = Vector3(0f, HUD_HEIGHT_METERS, -.84f)
                    scaleVector = Vector3(.80f)
                }
                content.addEntity(this)
            }
            val environment = sceneFactory.createEnvironment()
            environmentVisuals.factory = sceneFactory
            locomotionRoot.addChild(environment)
            audioRig.attachAmbient(environment)
            listOf(
                Triple("EntranceWind", Vector3(2.8f, 1.4f, -4.4f), "audio/surface_wind.wav"),
                Triple("CaveDrips", Vector3(-4.25f, -7.5f, -1.2f), "audio/cave_drips.wav"),
                Triple("DeepRumble", Vector3(-1.65f, -42f, -2.15f), "audio/deep_rumble.wav"),
                Triple("MineCreaks", Vector3(2.1f, -116f, -2.1f), "audio/mine_creaks.wav"),
            ).forEachIndexed { index, (name, position, path) ->
                val anchor = sceneFactory.createAudioAnchor(name, position)
                locomotionRoot.addChild(anchor)
                audioRig.attachSpatialLoop(
                    entity = anchor,
                    name = name.lowercase(),
                    path = path,
                    volume = if (index < 2) 0.18f else 0.22f,
                    radius = if (index == 2) 0.34f else 0.24f,
                )
                ambienceAnchors += anchor
            }
            // The bed overlaps across the same seven boundary intervals as the geology.
            listOf(
                ThemeAudioLoop(CaveTheme.SEDIMENTARY_CAVERNS, "audio/cave_drips.wav", .10f),
                ThemeAudioLoop(CaveTheme.FROZEN_PERMAFROST, "audio/frost_wind.wav", .14f),
                ThemeAudioLoop(CaveTheme.ABANDONED_MINE, "audio/mine_creaks.wav", .15f),
                ThemeAudioLoop(CaveTheme.LAVA_RIFT, "audio/lava_bubble.wav", .14f),
                ThemeAudioLoop(CaveTheme.GRANITE_MANTLE, "audio/deep_rumble.wav", .09f),
                ThemeAudioLoop(CaveTheme.ANCIENT_RUINS, "audio/rune_hum.wav", .11f),
                ThemeAudioLoop(CaveTheme.CORE_ANOMALY, "audio/deep_rumble.wav", .17f),
                ThemeAudioLoop(CaveTheme.INFINITE_ABYSS, "audio/frost_wind.wav", .075f),
            ).forEach { loop ->
                val name = "GeologyBed_${loop.theme.name}"
                val anchor = sceneFactory.createAudioAnchor(name, Vector3(0f))
                locomotionRoot.addChild(anchor)
                audioRig.attachThemeLoop(
                    entity = anchor,
                    name = name.lowercase(),
                    path = loop.path,
                    theme = loop.theme,
                    baseVolume = loop.gain,
                )
                ambienceAnchors += anchor
            }
            // The controller keeps the complete validated 720 m course. Visuals use a bounded
            // near-field pool so startup never constructs thousands of Entity children.
            CaveTheme.entries.forEach { theme ->
                repeat(PLATFORM_SLOTS_PER_THEME) { index ->
                    val platform = RunPlatform(
                        id = -(index + 1),
                        baseCenter = MotionVector3(0f, 0f, 0f),
                        halfWidth = 1f,
                        halfDepth = 1f,
                        theme = theme,
                        kind = PlatformKind.entries[index % PlatformKind.entries.size],
                    )
                    val marks = mutableListOf<Entity>()
                    val entity = sceneFactory.createPlatform(platform, marks)
                    entity.components[TransformComponent::class.java]?.apply {
                        position = Vector3(0f, 0f, 0f)
                        scaleVector = Vector3(0.0001f)
                    }
                    locomotionRoot.addChild(entity)
                    platformEntities += entity
                    platformEntityThemes += theme
                    platformReadabilityMarks += marks
                    if (index % 4 == 3) delay(1)
                }
            }
            runController.hazards.forEachIndexed { index, hazard ->
                val bundle = sceneFactory.createHazard(hazard)
                val entity = bundle.hazard
                entity.components[TransformComponent::class.java]?.apply {
                    position = Vector3(hazard.baseCenter.x, hazard.baseCenter.y, hazard.baseCenter.z)
                    scaleVector = Vector3(.0001f)
                }
                bundle.glow.light.also { light ->
                    light.components[TransformComponent::class.java]?.position =
                        Vector3(hazard.baseCenter.x, hazard.baseCenter.y, hazard.baseCenter.z)
                    locomotionRoot.addChild(light)
                }
                locomotionRoot.addChild(entity)
                hazardEntities += entity
                hazardGlowBundles += bundle.glow
                hazardFlameTongues += bundle.flameTongues
                if (index % 8 == 7) delay(1)
            }
            repeat(3) { index ->
                val anchor = sceneFactory.createAudioAnchor("NearbyHazardAudio$index", Vector3(0f, -1000f, 0f))
                locomotionRoot.addChild(anchor)
                hazardAudioEntities += anchor
            }
            content.addEntity(feedbackAnchor)
            audioRig.prepareRunFeedback(feedbackAnchor, hazardAudioEntities)
            PickupKind.entries.forEach { kind ->
                val prototype = runController.pickups.firstOrNull { it.kind == kind }
                    ?: RunPickup(-1, kind, MotionVector3())
                repeat(PickupVisualPlanner.SLOTS_PER_KIND) { slot ->
                    val entity = sceneFactory.createPickup(prototype)
                    entity.setName("PickupPool_${kind}_$slot")
                    entity.components[TransformComponent::class.java]?.scaleVector = Vector3(.0001f)
                    locomotionRoot.addChild(entity)
                    pickupEntityKinds += kind
                    pickupEntities += entity
                    if (slot % 3 == 2) delay(16)
                }
            }
            repeat(12) { index ->
                val particle = sceneFactory.createLandingEffect(index)
                locomotionRoot.addChild(particle)
                landingEffectEntities += particle
            }
            rocketEquipment.load(thirdPersonAvatar)
            locomotionRoot.components[FallingRunComponent::class.java]?.rocketEquipment = rocketEquipment
            repeat(4) { index ->
                val effect = sceneFactory.createGuardianSegment(index)
                locomotionRoot.addChild(effect)
                guardianEffectEntities += effect
            }
            locomotionRoot.addChild(entryVisuals.root)
            locomotionRoot.addChild(pickupFeedback.root)
            content.addEntity(firstPersonHands.root)
            content.addEntity(thirdPersonAvatar)
            avatarAnimator.attach(thirdPersonAvatar)
            avatarAnimator.play(uiState.avatarMotion)
            thirdPersonAvatar.components[TransformComponent::class.java]?.scaleVector = Vector3(0.0001f)
            sceneReady.value = true
        },
    )

    DisposableEffect(input, locomotionRoot, runController) {
        locomotionRoot.components.set(
            FallingRunComponent(
                inputSource = input,
                controller = runController,
                config = FallingRunConfig(turnMode = TurnMode.Snap(degrees = 30f)),
                platformEntities = platformEntities,
                platformEntityThemes = platformEntityThemes,
                hazardEntities = hazardEntities,
                hazardGlowBundles = hazardGlowBundles,
                hazardFlameTongues = hazardFlameTongues,
                uiBridge = uiBridge,
                pickupEntities = pickupEntities,
                landingEffectEntities = landingEffectEntities,
                thirdPersonAvatar = thirdPersonAvatar,
            ).apply {
                this.firstPersonHands = firstPersonHands
                this.opening = opening
                this.survey = survey
                this.hazardAudioEntities = hazardAudioEntities
                this.hudEntity = hudAnchor[0]
                this.environmentVisuals = environmentVisuals
                this.expeditionVisuals = expeditionVisuals
                this.entranceCamp = entranceCamp
                this.pickupFeedback = pickupFeedback
                this.pickupEntityKinds = pickupEntityKinds
                this.platformReadabilityMarks = platformReadabilityMarks
                this.entryVisuals = entryVisuals
                this.rocketEquipment = rocketEquipment
                this.guardianEffectEntities = guardianEffectEntities
            }
        )
        registerSystem<FallingRunSystem>()
        input.start()
        val playtest = RuntimePlaytest(context, input, runController, uiBridge, environmentVisuals, avatarAnimator, opening,
            firstPersonHands, survey)
        onDispose {
            playtest.close()
            input.close()
            audioRig.close()
            leaderboardSync.close()
            avatarAnimator.close()
            environmentVisuals.clear()
            entranceCamp.clear()
            unregisterSystem<FallingRunSystem>()
            platformEntities.clear()
            platformEntityThemes.clear()
            platformReadabilityMarks.clear()
            hazardEntities.clear()
            hazardGlowBundles.clear()
            hazardFlameTongues.clear()
            pickupEntities.clear()
            pickupEntityKinds.clear()
            landingEffectEntities.clear()
            guardianEffectEntities.clear()
            ambienceAnchors.clear()
            locomotionRoot.destroy()
            opening.curtain.destroy()
            firstPersonHands.root.destroy()
            thirdPersonAvatar.destroy()
            feedbackAnchor.destroy()
        }
    }
}

private const val HUD_ATTACHMENT_ID = "ExploreDeeperRunHud"
private const val HUD_HEIGHT_METERS = 1.58f
private const val PLATFORM_SLOTS_PER_THEME = 18

/** Depth-anchored theme ambience descriptor consumed by SpatialAudioRig.attachThemeLoop. */
private data class ThemeAudioLoop(val theme: CaveTheme, val path: String, val gain: Float)
