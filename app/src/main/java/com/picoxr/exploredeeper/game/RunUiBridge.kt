package com.picoxr.exploredeeper.game

import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class RunFeedback { NONE, LANDING, CENTERED_LANDING, DAMAGE, SHIELD_BLOCKED, ROPE_RESCUE, HAZARD_WARNING, HEAL }

data class RunUiState(
    val phase: RunPhase = RunPhase.READY,
    val depthMeters: Int = 0,
    val lives: Int = 3,
    val maxLives: Int = 5,
    val combo: Int = 0,
    val bestDepthMeters: Int = 0,
    val bestScore: Int = 0,
    val score: Int = 0,
    val highestCombo: Int = 0,
    val safeLandings: Int = 0,
    val damageHits: Int = 0,
    val pickupsCollected: Int = 0,
    val shieldCharges: Int = 0,
    val airDashCharges: Int = 0,
    val timeSlowActive: Boolean = false,
    val safetyRopeCharges: Int = 0,
    val abyssShards: Int = 0,
    val diveEnergy: Int = 0,
    val diveActive: Boolean = false,
    val skillsUsed: Int = 0,
    val goldCoins: Int = 0,
    val guardianSeconds: Int = 0,
    val countdown: Int = 0,
    val lobbyCountdown: Boolean = false,
    val canRetry: Boolean = false,
    val awaitingDrop: Boolean = false,
    val landingPreview: LandingPreview? = null,
    val lastLandedPlatformId: Int? = null,
    val lastHazardId: Int? = null,
    val settings: GameSettings = GameSettings(),
    val localTopScores: List<ScoreRecord> = emptyList(),
    val competitionStandings: List<CompetitionStanding> = emptyList(),
    val currentRank: Int = 1,
    val pointsToNextRank: Int = 0,
    val playerIdentity: PlayerIdentity = PlayerIdentity("pending", "读取 PICO 账户…", source = IdentitySource.GUEST),
    val themeName: String = "地表遗迹",
    val milestoneMeters: Int? = null,
    val discovery: ExpeditionLandmark? = null,
    val feedback: RunFeedback = RunFeedback.NONE,
    val guidanceMessage: String = "",
    val avatarMotion: AvatarMotion = AvatarMotion.IDLE,
    val pickupHelp: PickupHelp? = null,
    val pickupNotice: String = "",
    val showTutorialOverlay: Boolean = false,
) {
    val competitionLabel: String
        get() = if (localTopScores.isEmpty()) "离线挑战者榜" else "本机纪录榜"

    val visibleCompetitionStandings: List<CompetitionStanding>
        get() {
            val currentIndex = competitionStandings.indexOfFirst { it.isCurrentRun }
            if (currentIndex < 5) return competitionStandings.take(5)
            return (competitionStandings.take(2) + competitionStandings.subList(currentIndex - 2, currentIndex + 1))
                .distinctBy { it.rank }
        }

    val feedbackMessage: String
        get() = when (feedback) {
            RunFeedback.NONE -> ""
            RunFeedback.LANDING -> "安全落地 · 深度与得分已结算"
            RunFeedback.CENTERED_LANDING -> "精准落地 · 获得中心奖励"
            RunFeedback.DAMAGE -> "受伤 −1 生命 · 注意避开危险区域"
            RunFeedback.SHIELD_BLOCKED -> "护盾已抵挡伤害"
            RunFeedback.ROPE_RESCUE -> "安全绳已消耗 · 返回上个安全落点"
            RunFeedback.HAZARD_WARNING -> "⚠ 危险即将激活 · 提前选择下一个落点"
            RunFeedback.HEAL -> "拾取生命之心 · 生命 +1"
        }
}

data class CompetitionStanding(
    val rank: Int,
    val nickname: String,
    val score: Int,
    val maximumDepth: Int,
    val avatarUrl: String = "",
    val isCurrentRun: Boolean = false,
)

interface BestDepthStore {
    fun readDepth(): Int
    fun readScore(): Int
    fun saveIfHigher(depthMeters: Int, score: Int): Pair<Int, Int>
}

class PreferencesBestDepthStore(context: Context) : BestDepthStore {
    private val preferences = context.getSharedPreferences("explore_deeper_scores", Context.MODE_PRIVATE)

    override fun readDepth(): Int = preferences.getInt(KEY_BEST_DEPTH, 0)

    override fun readScore(): Int = preferences.getInt(KEY_BEST_SCORE, 0)

    override fun saveIfHigher(depthMeters: Int, score: Int): Pair<Int, Int> {
        val bestDepth = maxOf(readDepth(), depthMeters)
        val bestScore = maxOf(readScore(), score)
        preferences.edit().putInt(KEY_BEST_DEPTH, bestDepth).putInt(KEY_BEST_SCORE, bestScore).apply()
        return bestDepth to bestScore
    }

    private companion object {
        const val KEY_BEST_DEPTH = "best_depth_meters"
        const val KEY_BEST_SCORE = "best_score"
    }
}

/** Tracks whether the control tutorial overlay has been dismissed by the user. */
interface TutorialStore {
    fun hasSeenTutorial(): Boolean
    fun markTutorialSeen()
}

class PreferencesTutorialStore(context: Context) : TutorialStore {
    private val preferences = context.getSharedPreferences("explore_deeper_tutorials", Context.MODE_PRIVATE)
    override fun hasSeenTutorial(): Boolean = preferences.getBoolean(KEY_TUTORIAL_SEEN, false)
    override fun markTutorialSeen() { preferences.edit().putBoolean(KEY_TUTORIAL_SEEN, true).apply() }
    private companion object { const val KEY_TUTORIAL_SEEN = "tutorial_seen_v1" }
}

/** Low-frequency bridge between ECS simulation and SpatialUI. */
class RunUiBridge(
    private val bestDepthStore: BestDepthStore,
    private val leaderboard: LeaderboardRepository? = null,
    private val courseSeed: Long = ProceduralCourseGenerator.DEFAULT_SEED,
    accountIdentityProvider: AccountIdentityProvider? = null,
    pickupCatalog: List<RunPickup> = ProceduralCourseGenerator().generate(courseSeed).pickups,
    private val tutorialStore: TutorialStore? = null,
    private val onRecordSubmitted: (() -> Unit)? = null,
    private val practiceRun: Boolean = false,
) {
    private val pickupHelp = PickupHelpController(pickupCatalog)
    private val retryRequested = AtomicBoolean(false)
    private val startRequested = AtomicBoolean(false)
    private var tutorialAcknowledged = false
    private val mutableState = MutableStateFlow(
        RunUiState(
            bestDepthMeters = bestDepthStore.readDepth(),
            bestScore = bestDepthStore.readScore(),
            showTutorialOverlay = tutorialStore?.hasSeenTutorial() == false,
        )
    )
    private var recordedFailure = false
    private var bestDepth = bestDepthStore.readDepth()
    private var bestScore = bestDepthStore.readScore()
    private var localScores = leaderboard?.localTop(12).orEmpty()
    private var competitionKey: Triple<Int, Int, PlayerIdentity>? = null
    private var cachedCompetition = emptyList<CompetitionStanding>()
    private var previousRun: FallingRunState? = null
    private var discoveredIndex = -1
    private var discoveryUntil = 0f
    private var feedback = RunFeedback.NONE
    private var feedbackUntilSeconds = 0f
    @Volatile private var settings = GameSettings()
    /** Derived simulation config, rebuilt only when the player changes a setting. */
    @Volatile private var runConfig = settings.toRunConfig().copy(testingUnlimitedLives = practiceRun)
    @Volatile private var playerIdentity = PlayerIdentity("pending", "读取 PICO 账户…", source = IdentitySource.GUEST)

    init {
        accountIdentityProvider?.load { identity ->
            playerIdentity = identity
            mutableState.value = mutableState.value.copy(playerIdentity = identity)
        }
    }

    val state: StateFlow<RunUiState> = mutableState

    fun requestRetry() {
        retryRequested.set(true)
    }

    fun consumeRetryRequest(): Boolean = retryRequested.getAndSet(false)

    fun requestStart() { startRequested.set(true) }

    fun consumeStartRequest(): Boolean = startRequested.getAndSet(false)

    fun settings(): GameSettings = settings

    /** Pre-converted run config; the ECS system must not allocate one per frame. */
    fun runConfig(): FallingRunConfig = runConfig

    fun updateSettings(value: GameSettings) {
        settings = value
        runConfig = value.toRunConfig().copy(testingUnlimitedLives = practiceRun)
        mutableState.value = mutableState.value.copy(settings = value)
    }

    fun dismissTutorial() {
        if (tutorialAcknowledged) return
        tutorialAcknowledged = true
        tutorialStore?.markTutorialSeen()
        mutableState.value = mutableState.value.copy(showTutorialOverlay = false)
    }

    fun publish(run: FallingRunState, config: FallingRunConfig, avatarMotion: AvatarMotion = AvatarMotion.IDLE,
        presentationDeltaSeconds: Float = .1f, landingPreview: LandingPreview? = null) {
        val depth = run.maximumDepth.toInt()
        val ended = run.phase == RunPhase.FAILED || run.phase == RunPhase.COMPLETE
        if (ended && !recordedFailure && !practiceRun) {
            recordedFailure = true
            val best = bestDepthStore.saveIfHigher(depth, run.score)
            bestDepth = best.first
            bestScore = best.second
            leaderboard?.submit(
                ScoreRecord(
                    userId = playerIdentity.userId, nickname = playerIdentity.displayName, avatarUrl = playerIdentity.avatarUrl,
                    maximumDepth = depth, score = run.score,
                    inputMode = settings.jumpInputMode, timestampMillis = System.currentTimeMillis(),
                    courseSeed = courseSeed, verified = ScoreIntegrityValidator.validate(run, run.elapsedSeconds),
                    pendingUpload = true,
                )
            )
            localScores = leaderboard?.localTop(12).orEmpty()
            competitionKey = null
            onRecordSubmitted?.invoke()
        } else if (!ended) {
            recordedFailure = false
        }
        if (run.elapsedSeconds == 0f) {
            discoveredIndex = -1
            discoveryUntil = 0f
        }
        if (run.phase == RunPhase.FALLING || run.phase == RunPhase.LANDING_BUFFER) {
            val index = ExpeditionLandmark.entries.indexOfLast { -run.position.y >= it.depth - 2.6f }
            if (index > discoveredIndex) {
                discoveredIndex = index
                discoveryUntil = run.elapsedSeconds + 2.6f
            }
        }
        updateFeedback(run)
        pickupHelp.update(run, config, presentationDeltaSeconds)
        val identity = playerIdentity
        val key = Triple(run.score, depth, identity)
        if (key != competitionKey) {
            cachedCompetition = buildCompetition(run.score, depth, localScores, identity)
            competitionKey = key
        }
        val competition = cachedCompetition
        val currentIndex = competition.indexOfFirst { it.isCurrentRun }.coerceAtLeast(0)
        val next = RunUiState(
            phase = run.phase,
            pickupHelp = pickupHelp.active,
            pickupNotice = pickupHelp.notice,
            depthMeters = depth,
            lives = run.lives,
            maxLives = config.maximumLives,
            combo = run.combo,
            bestDepthMeters = bestDepth,
            bestScore = bestScore,
            score = run.score,
            highestCombo = run.highestCombo,
            safeLandings = run.safeLandings,
            damageHits = run.damageHits,
            pickupsCollected = run.collectedPickupIds.size,
            shieldCharges = run.shieldCharges,
            airDashCharges = run.airDashCharges,
            timeSlowActive = run.timeSlowSeconds > 0f,
            safetyRopeCharges = run.safetyRopeCharges,
            abyssShards = run.abyssShards,
            diveEnergy = run.diveEnergy,
            diveActive = run.diveTargetPlatformId != null,
            skillsUsed = run.skillsUsed,
            goldCoins = run.goldCoins,
            guardianSeconds = kotlin.math.ceil(run.guardianSeconds.toDouble()).toInt(),
            countdown = if (run.phase == RunPhase.COUNTDOWN)
                kotlin.math.ceil((config.entryCountdownSeconds - run.phaseSeconds - .0001f).toDouble()).toInt().coerceIn(1, 3) else 0,
            lobbyCountdown = run.lobbyCountdown,
            canRetry = run.canRetry(config),
            lastLandedPlatformId = run.lastLandedPlatformId,
            lastHazardId = run.lastHazardId,
            settings = settings,
            localTopScores = localScores.take(5),
            competitionStandings = competition,
            currentRank = competition.getOrNull(currentIndex)?.rank ?: 1,
            pointsToNextRank = competition.getOrNull(currentIndex - 1)?.let { (it.score - run.score + 1).coerceAtLeast(0) } ?: 0,
            playerIdentity = identity,
            awaitingDrop = run.awaitingDrop,
            landingPreview = landingPreview,
            themeName = themeDisplayName(ProceduralCourseGenerator.themeAtDepth(-run.position.y)),
            milestoneMeters = depth.takeIf { it > 0 && it % 100 in 0..2 },
            discovery = ExpeditionLandmark.entries.getOrNull(discoveredIndex)
                ?.takeIf { !ended && run.elapsedSeconds < discoveryUntil },
            feedback = feedback,
            avatarMotion = avatarMotion,
            showTutorialOverlay = mutableState.value.showTutorialOverlay && run.phase == RunPhase.READY,
            guidanceMessage = when (run.phase) {
                RunPhase.READY -> "在洞口自由走动 · 走进井口站定 3 秒开始 · 也可按 A / X 直接下潜"
                RunPhase.ENTERING -> "正在走向竖井盖 · 无需现实走动或跳跃"
                RunPhase.COUNTDOWN -> if (run.lobbyCountdown)
                    "离开井口可取消 · 井盖即将碎裂 · 左摇杆准备选择落点"
                    else "井盖即将破裂 · 请保持站姿 / 坐姿 · 左摇杆准备选择落点"
                RunPhase.LANDING_BUFFER -> if (run.awaitingDrop) "已站稳可修整 · 看暖色标灯 · 点继续下落或右手捏合"
                    else "短暂停留后继续下落 · 左摇杆或左手捏合修正落点"
                RunPhase.FALLING -> if (run.diveTargetPlatformId != null) {
                    "动力下钻中 · 自动对准目标平台 · 落地后结算深度"
                } else if (run.guardianSeconds > 0f) {
                    "护罩生效 · 陷阱免伤 · 仍需落在台阶上，失足仍扣生命"
                } else if (config.diveSkill == DiveSkill.GUARDIAN_SHIELD && run.goldCoins >= config.guardianCoinCost) {
                    "金币槽已满 · 按 Grip 开启 8 秒护罩 · 不保护失足"
                } else if (config.diveSkill != DiveSkill.GUARDIAN_SHIELD && run.diveEnergy >= config.diveEnergyCost) {
                    "能量已满 · Grip 发动${if (config.diveSkill == DiveSkill.ROCKET_DIVE) "火箭下钻" else "跳过三层"}"
                } else if (run.inputCommittedSinceLanding) {
                    "对准平台中心 · 避开尖刺、摆锤和伤害区"
                } else {
                    "左摇杆修正落点 · 连续不操作落地不会计分"
                }
                RunPhase.FAILED -> if (run.canRetry(config)) "A / X 或按钮再次挑战" else "正在准备重试…"
                RunPhase.COMPLETE -> "成功抵达地心"
            },
        )
        if (next != mutableState.value) mutableState.value = next
    }

    private fun updateFeedback(run: FallingRunState) {
        val previous = previousRun
        if (previous == null || run.phase == RunPhase.READY || run.elapsedSeconds < previous.elapsedSeconds ||
            (previous.phase == RunPhase.FAILED && run.phase != RunPhase.FAILED)
        ) {
            feedback = RunFeedback.NONE
            feedbackUntilSeconds = 0f
        } else {
            val event = when {
                run.damageHits > previous.damageHits -> RunFeedback.DAMAGE
                run.heartsHealed > previous.heartsHealed -> RunFeedback.HEAL
                run.safetyRopeCharges < previous.safetyRopeCharges -> RunFeedback.ROPE_RESCUE
                run.shieldCharges < previous.shieldCharges -> RunFeedback.SHIELD_BLOCKED
                run.safeLandings > previous.safeLandings -> if (run.lastLandingWasCentered) {
                    RunFeedback.CENTERED_LANDING
                } else {
                    RunFeedback.LANDING
                }
                run.warningActive -> RunFeedback.HAZARD_WARNING
                else -> RunFeedback.NONE
            }
            if (event != RunFeedback.NONE) {
                feedback = event
                feedbackUntilSeconds = run.elapsedSeconds + 1.8f
            } else if (run.elapsedSeconds >= feedbackUntilSeconds) {
                feedback = RunFeedback.NONE
            }
        }
        previousRun = run
    }

    internal fun buildCompetition(
        score: Int,
        depth: Int,
        local: List<ScoreRecord>,
        identity: PlayerIdentity = playerIdentity,
    ): List<CompetitionStanding> {
        val rivals = if (local.isEmpty()) DEFAULT_RIVALS else local.map {
            CompetitionStanding(0, if (it.nickname == "Explorer") "本机旧纪录" else it.nickname, it.score, it.maximumDepth, it.avatarUrl)
        }
        val ranked = (rivals + CompetitionStanding(0, identity.displayName, score, depth, identity.avatarUrl, true))
            .sortedWith(compareByDescending<CompetitionStanding> { it.score }.thenByDescending { it.maximumDepth })
            .mapIndexed { index, item -> item.copy(rank = index + 1) }
        val currentIndex = ranked.indexOfFirst { it.isCurrentRun }
        if (ranked.size <= 8 || currentIndex < 7) return ranked.take(8)
        // Keep the leaders visible while guaranteeing that the player and the rival
        // immediately ahead remain on the in-run competition board.
        return (ranked.take(4) + ranked.subList((currentIndex - 2).coerceAtLeast(4), (currentIndex + 1).coerceAtMost(ranked.size)))
            .distinctBy { it.rank }
    }

    private fun themeDisplayName(theme: CaveTheme): String = when (theme) {
        CaveTheme.SEDIMENTARY_CAVERNS -> "沉积岩洞"
        CaveTheme.FROZEN_PERMAFROST -> "永冻冰窟 · 冻伤区域"
        CaveTheme.ABANDONED_MINE -> "废弃矿井"
        CaveTheme.LAVA_RIFT -> "火山岩浆裂谷 · 灼烧区域"
        CaveTheme.GRANITE_MANTLE -> "花岗岩地幔"
        CaveTheme.ANCIENT_RUINS -> "远古地心遗迹"
        CaveTheme.CORE_ANOMALY -> "地核能量异常"
        CaveTheme.INFINITE_ABYSS -> "无限深渊"
    }

    private companion object {
        val DEFAULT_RIVALS = listOf(
            CompetitionStanding(0, "NOVA", 9800, 612),
            CompetitionStanding(0, "岩隼", 7200, 486),
            CompetitionStanding(0, "FROST", 5100, 351),
            CompetitionStanding(0, "深潜者07", 3200, 224),
            CompetitionStanding(0, "MICA", 1450, 108),
        )
    }
}
