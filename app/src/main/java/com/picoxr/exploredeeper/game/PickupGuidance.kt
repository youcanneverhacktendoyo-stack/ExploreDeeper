package com.picoxr.exploredeeper.game

data class PickupHelp(val title: String, val effect: String, val controls: String)

object PickupGuidance {
    fun help(kind: PickupKind, config: FallingRunConfig): PickupHelp = when (kind) {
        PickupKind.ENERGY_CELL -> PickupHelp("能量芯", "收集 ${config.diveEnergyCost} 枚可发动下钻技能；最多储存 9 枚。",
            "HUD 可切换技能，按 Grip（握持键）释放；能量不足时不会发动下钻。")
        PickupKind.SHIELD -> PickupHelp("护盾", "抵挡下一次陷阱伤害，抵挡后消耗一层。", "自动生效，无需按键；护盾不能代替失足救援。")
        PickupKind.TIME_SLOW -> PickupHelp("时间沙漏", "减缓下落 ${config.timeSlowSeconds.toInt()} 秒，让你有更多时间修正落点。", "拾取后自动生效，无需按键。")
        PickupKind.AIR_DASH -> PickupHelp("推进器", "提供一次横向空中冲刺，帮助追上偏离的台阶。", "左摇杆指向目标后按 Grip；能量充足时 Grip 优先发动下钻技能。")
        PickupKind.SAFETY_ROPE -> PickupHelp("安全绳", "失足时自动拉回最近一次有效落地的平台，使用后消耗。", "自动生效，无需按键；先完成一次有效落地。")
        PickupKind.ABYSS_SHARD -> PickupHelp("深渊晶簇", "增加晶簇收藏与道具分数，不是可释放的技能。", "接触即可收集，无需按键。")
        PickupKind.GOLD_COIN -> PickupHelp("金币", "攒满 ${config.guardianCoinCost} 枚可释放 ${config.guardianDurationSeconds.toInt()} 秒无敌护罩；仅抵挡陷阱伤害。",
            "HUD 切换为金币护罩，满槽后按 Grip；失足仍扣生命，生命耗尽仍失败。")
        PickupKind.HEART -> PickupHelp("生命之心", "回复 1 条生命，最多 ${config.maximumLives} 条；每 ${
            config.heartSpawnIntervalSeconds.toInt()} 秒左右在下方平台上刷新。",
            "在平台停留修整时留意爱心，接触即可拾取，无需按键。")
    }
}

class PickupHelpController(catalog: List<RunPickup>) {
    private val byId = catalog.associateBy { it.id }
    private val seenKinds = mutableSetOf<PickupKind>()
    private val queue = ArrayDeque<PickupHelp>()
    private var observedIds = emptySet<Int>()
    private var skillExplained = false
    private var guardianExplained = false
    private var previousEnergy = 0
    private var remainingSeconds = 0f
    private var previousElapsed = 0f
    var active: PickupHelp? = null
        private set
    var notice: String = ""
        private set
    private var noticeSeconds = 0f

    fun update(run: FallingRunState, config: FallingRunConfig, deltaSeconds: Float) {
        if (run.phase == RunPhase.READY || run.elapsedSeconds < previousElapsed) {
            observedIds = emptySet()
            queue.clear()
            active = null
            remainingSeconds = 0f
            notice = ""
            previousEnergy = 0
        }
        previousElapsed = run.elapsedSeconds
        val kinds = (run.collectedPickupIds - observedIds).mapNotNull { byId[it]?.kind }
        observedIds = run.collectedPickupIds
        kinds.forEach { kind ->
            val help = PickupGuidance.help(kind, config)
            notice = "已拾取 ${help.title}"
            noticeSeconds = 2f
            if (seenKinds.add(kind)) queue.addLast(help)
        }
        if (!skillExplained && previousEnergy < config.diveEnergyCost && run.diveEnergy >= config.diveEnergyCost) {
            skillExplained = true
            queue.addLast(PickupHelp("技能已就绪", "火箭下钻引导到至少 ${config.rocketDiveMeters.toInt()} 米以下的台阶；层间穿梭跳过 ${config.layerSkipCount} 个主台阶。",
                "按 Grip（握持键）释放选定技能，消耗 ${config.diveEnergyCost} 枚能量；只在目标落地后结算深度。"))
        }
        previousEnergy = run.diveEnergy
        if (!guardianExplained && run.goldCoins >= config.guardianCoinCost) {
            guardianExplained = true
            queue.addLast(PickupHelp("金币护罩已就绪", "挡住尖刺、摆锤、火焰、冻伤与岩浆伤害；不能救失足。",
                "选中金币护罩后按 Grip，消耗 ${config.guardianCoinCost} 枚金币，持续 ${config.guardianDurationSeconds.toInt()} 秒。"))
        }
        remainingSeconds -= deltaSeconds.coerceIn(0f, 1f)
        noticeSeconds -= deltaSeconds.coerceIn(0f, 1f)
        if (noticeSeconds <= 0f) notice = ""
        if (remainingSeconds <= 0f) {
            active = queue.removeFirstOrNull()
            remainingSeconds = if (active != null) 6f else 0f
        }
    }
}
