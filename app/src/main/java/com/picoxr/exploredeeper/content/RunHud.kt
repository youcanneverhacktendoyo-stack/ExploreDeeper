package com.picoxr.exploredeeper.content

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.picoxr.exploredeeper.game.RunPhase
import com.picoxr.exploredeeper.game.RunUiState
import com.picoxr.exploredeeper.game.GameSettings
import com.picoxr.exploredeeper.game.JumpInputMode
import com.picoxr.exploredeeper.game.PlayPosture
import com.picoxr.exploredeeper.game.ComfortTurn
import com.picoxr.exploredeeper.game.CameraMode
import com.picoxr.exploredeeper.game.ControlScheme
import com.picoxr.exploredeeper.game.RunFeedback
import com.picoxr.exploredeeper.game.LandingPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

@Composable
fun OpeningCaption(beat: WellOpening.Beat) {
    val (eyebrow, title) = when (beat) {
        WellOpening.Beat.LOADING -> "深渊探险" to "正在点亮洞穴…"
        WellOpening.Beat.DISCOVERY -> "深渊探险" to "遗迹在脚下苏醒"
        WellOpening.Beat.WELL -> "发现入口" to "循着光，向下看"
        WellOpening.Beat.READY -> return
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier.width(480.dp).clip(shape).backgroundMaterial()
            .padding(horizontal = 32.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(eyebrow, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.interaction)
        Text(title, style = PicoTheme.typography.titleLarge, color = PicoTheme.colorScheme.labelPrimaryLight)
    }
}

@Composable
fun RunHud(
    uiState: RunUiState,
    onStart: () -> Unit,
    onRetry: () -> Unit,
    onSettingsChanged: (GameSettings) -> Unit,
    onDismissTutorial: () -> Unit = {},
    onExit: () -> Unit = {},
    musicOn: Boolean = true,
    onToggleMusic: () -> Unit = {},
    onSurvey: (() -> Unit)? = null,
    onInspectCore: (() -> Unit)? = null,
    onInspectIce: (() -> Unit)? = null,
) {
    val panelShape = RoundedCornerShape(24.dp)
    val active = uiState.phase == RunPhase.FALLING || uiState.phase == RunPhase.LANDING_BUFFER
    if (uiState.phase == RunPhase.ENTERING || uiState.phase == RunPhase.COUNTDOWN) {
        Column(
            modifier = Modifier.width(280.dp).clip(panelShape).backgroundMaterial()
                .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val counting = uiState.phase == RunPhase.COUNTDOWN
            Text(if (counting) uiState.countdown.toString() else "走向井口",
                style = PicoTheme.typography.titleLarge,
                fontSize = if (counting) 56.sp else 24.sp,
                color = PicoTheme.colorScheme.labelPrimary)
            Text(if (uiState.lobbyCountdown) "已站上井口 · 后退离开可取消"
                else "向下看，跟着亮光找落点", style = PicoTheme.typography.labelMedium,
                color = PicoTheme.colorScheme.labelSecondary)
        }
        return
    }

    val themeAccent = themeAccentFor(uiState.themeName)

    Column(
        modifier = Modifier
            .width(if (active) 620.dp else 920.dp)
            .clip(panelShape)
            .backgroundMaterial()
            .padding(horizontal = if (active) 20.dp else 40.dp, vertical = if (active) 10.dp else 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!active) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayerAvatar(uiState.playerIdentity.avatarUrl, uiState.playerIdentity.displayName)
                Text(uiState.playerIdentity.displayName, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelPrimaryLight)
            }
            Spacer(Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            HudMetric("深度", "${uiState.depthMeters} m")
            if (onSurvey != null) HudMetric("生命", "∞") else HudMetricLives(uiState.lives, uiState.maxLives)
            HudMetricCombo(uiState.combo)
            if (active || uiState.phase == RunPhase.COMPLETE) HudMetric("得分", "${uiState.score}")
            else HudMetric("纪录", "${uiState.bestScore} 分")
        }

        Spacer(Modifier.height(12.dp))
        val itemText = buildString {
            append("金币护罩 ${uiState.goldCoins}/6  ")
            if (uiState.guardianSeconds > 0) append("护罩 ${uiState.guardianSeconds}s · 不保护失足  ")
            if (uiState.diveEnergy > 0) append("能量芯 ×${uiState.diveEnergy} · 消耗 3 枚发动（Grip）  ")
            if (uiState.diveActive) append("动力下钻中  ")
            if (uiState.shieldCharges > 0) append("护盾 ×${uiState.shieldCharges}  " )
            if (uiState.timeSlowActive) append("时间减速  " )
            if (uiState.airDashCharges > 0) append("冲刺 ×${uiState.airDashCharges}（Grip）")
            if (uiState.safetyRopeCharges > 0) append("  安全绳")
            if (uiState.abyssShards > 0) append("  碎片 ×${uiState.abyssShards}")
        }
        if (itemText.isNotEmpty()) {
            Text(
                text = itemText,
                style = PicoTheme.typography.labelMedium,
                color = PicoTheme.colorScheme.passable,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (uiState.pickupNotice.isNotEmpty()) {
            Text(uiState.pickupNotice, style = PicoTheme.typography.titleSmall, color = PicoTheme.colorScheme.passable)
        }
        uiState.pickupHelp?.let { help ->
            Text("首次获得 · ${help.title}", style = PicoTheme.typography.titleMedium, color = PicoTheme.colorScheme.interaction)
            Text(help.effect, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelPrimary)
            Text(help.controls, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelSecondary)
            Spacer(Modifier.height(8.dp))
        }
        if (active) {
            val feedbackColor = when (uiState.feedback) {
                RunFeedback.DAMAGE -> PicoTheme.colorScheme.error
                RunFeedback.HAZARD_WARNING -> PicoTheme.colorScheme.alert
                RunFeedback.ROPE_RESCUE -> PicoTheme.colorScheme.alert
                RunFeedback.SHIELD_BLOCKED -> PicoTheme.colorScheme.interaction
                RunFeedback.LANDING, RunFeedback.CENTERED_LANDING -> PicoTheme.colorScheme.passable
                RunFeedback.HEAL -> PicoTheme.colorScheme.passable
                RunFeedback.NONE -> PicoTheme.colorScheme.passable
            }
            Text(
                text = if (uiState.awaitingDrop) uiState.guidanceMessage
                    else uiState.feedbackMessage.ifEmpty { uiState.guidanceMessage },
                style = PicoTheme.typography.labelMedium,
                color = if (uiState.awaitingDrop) PicoTheme.colorScheme.labelPrimaryLight else feedbackColor,
            )
            if (uiState.awaitingDrop && uiState.feedbackMessage.isNotEmpty()) {
                Text(uiState.feedbackMessage, style = PicoTheme.typography.labelMedium, color = feedbackColor)
            }
            Spacer(Modifier.height(8.dp))
            Text(uiState.discovery?.label ?: uiState.themeName, style = PicoTheme.typography.labelMedium, color = themeAccent)
            uiState.discovery?.let { Text(it.detail, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelSecondary) }
            uiState.milestoneMeters?.let {
                Text("已抵达 $it 米深度", style = PicoTheme.typography.titleMedium, color = PicoTheme.colorScheme.passable)
            }
            Spacer(Modifier.height(6.dp))
        }
        when (uiState.phase) {
            RunPhase.READY -> {
                Text(
                    text = "EXPLORE DEEPER · 地心远征",
                    style = PicoTheme.typography.titleMedium,
                    color = PicoTheme.colorScheme.labelPrimaryLight,
                )
                Text(
                    text = "在洞口自由探索 · 走进井口站定 3 秒开始下潜",
                    style = PicoTheme.typography.labelMedium,
                    color = themeAccent,
                )
                Spacer(Modifier.height(12.dp))
                Spacer(Modifier.height(12.dp))
                if (onSurvey != null && onInspectCore != null) {
                    ExpeditionActionButton("自动下潜 · 勘察全程", onSurvey, Modifier.width(300.dp))
                    Text("勘察不会失足回档，也不计入纪录", style = PicoTheme.typography.labelMedium,
                        color = PicoTheme.colorScheme.labelPrimaryLight)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (onInspectIce != null) Button(onClick = onInspectIce) { Text("看冰瀑") }
                        Button(onClick = onInspectCore) { Text("去地心") }
                        Button(onClick = onStart) { Text("无限命练习") }
                    }
                    Spacer(Modifier.height(12.dp))
                } else {
                    ExpeditionActionButton("直接走到井口", onStart, Modifier.width(260.dp))
                }
                if (uiState.showTutorialOverlay) {
                    TutorialOverlay(onDismiss = onDismissTutorial)
                    Spacer(Modifier.height(12.dp))
                }
                Text(
                    text = if (uiState.settings.jumpInputMode == JumpInputMode.BUTTON)
                        "左摇杆 / 视线在洞里走动 · 走进井口自动倒数 · A / X 立即开始"
                    else "左摇杆 / 视线在洞里走动 · 走进井口自动倒数 · 轻起身或 A / X 立即开始",
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
                Text(uiState.guidanceMessage, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.passable)
                Text("3 枚能量芯用于下钻 · 6 枚金币开启护罩 · Grip 释放选定技能", style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelSecondary)
                Text("平台可停留修整 · 爱心 +1 生命（上限 5） · 点继续下落再出发", style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelSecondary)
                Button(onClick = {
                    val skills = com.picoxr.exploredeeper.game.DiveSkill.entries
                    onSettingsChanged(uiState.settings.copy(diveSkill = skills[(uiState.settings.diveSkill.ordinal + 1) % skills.size]))
                }) {
                    Text(when (uiState.settings.diveSkill) {
                        com.picoxr.exploredeeper.game.DiveSkill.ROCKET_DIVE -> "技能：火箭下钻 ≥24m"
                        com.picoxr.exploredeeper.game.DiveSkill.LAYER_SKIP -> "技能：跳过三层"
                        com.picoxr.exploredeeper.game.DiveSkill.GUARDIAN_SHIELD -> "技能：金币护罩 · 8 秒"
                    },
                        color = PicoTheme.colorScheme.labelPrimary)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        onSettingsChanged(uiState.settings.copy(jumpInputMode = if (uiState.settings.jumpInputMode == JumpInputMode.BUTTON) JumpInputMode.LIGHT_JUMP else JumpInputMode.BUTTON))
                    }) { Text(if (uiState.settings.jumpInputMode == JumpInputMode.BUTTON) "按键跳跃" else "轻跳模式") }
                    Button(onClick = {
                        onSettingsChanged(uiState.settings.copy(posture = if (uiState.settings.posture == PlayPosture.STANDING) PlayPosture.SEATED else PlayPosture.STANDING))
                    }) { Text(if (uiState.settings.posture == PlayPosture.STANDING) "站姿" else "坐姿") }
                    Button(onClick = {
                        val next = when (uiState.settings.comfortTurn) { ComfortTurn.SNAP_30 -> ComfortTurn.SNAP_45; ComfortTurn.SNAP_45 -> ComfortTurn.SMOOTH; ComfortTurn.SMOOTH -> ComfortTurn.SNAP_30 }
                        onSettingsChanged(uiState.settings.copy(comfortTurn = next))
                    }) { Text(when (uiState.settings.comfortTurn) { ComfortTurn.SNAP_30 -> "转向 30°"; ComfortTurn.SNAP_45 -> "转向 45°"; ComfortTurn.SMOOTH -> "平滑转向" }) }
                    Button(onClick = { onSettingsChanged(uiState.settings.copy(reducedFallSpeed = !uiState.settings.reducedFallSpeed)) }) {
                        Text(if (uiState.settings.reducedFallSpeed) "舒缓下落" else "标准下落")
                    }
                    Button(onClick = {
                        onSettingsChanged(uiState.settings.copy(cameraMode = if (uiState.settings.cameraMode == CameraMode.FIRST_PERSON) CameraMode.THIRD_PERSON else CameraMode.FIRST_PERSON))
                    }) { Text(if (uiState.settings.cameraMode == CameraMode.FIRST_PERSON) "第一人称" else "第三人称") }
                    Button(onClick = onToggleMusic) { Text(if (musicOn) "音乐 开" else "音乐 关") }
                    Button(onClick = {
                        val next = when (uiState.settings.controlScheme) {
                            ControlScheme.AUTO -> ControlScheme.HANDS_FREE
                            ControlScheme.HANDS_FREE -> ControlScheme.CONTROLLER
                            ControlScheme.CONTROLLER -> ControlScheme.AUTO
                        }
                        onSettingsChanged(uiState.settings.copy(controlScheme = next))
                    }) { Text(when (uiState.settings.controlScheme) {
                        ControlScheme.AUTO -> "控制 自动"
                        ControlScheme.HANDS_FREE -> "控制 手眼"
                        ControlScheme.CONTROLLER -> "控制 手柄"
                    }) }
                }
                Spacer(Modifier.height(8.dp))
                Text("开始前请确认安全边界、清理脚下空间并系好腕带", style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.alert)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${uiState.competitionLabel}  " + uiState.visibleCompetitionStandings.joinToString("   ") { "${it.rank}.${it.nickname.take(8)} ${it.score}" },
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onExit) {
                    Text("返回主菜单", color = PicoTheme.colorScheme.labelSecondary)
                }
            }
            RunPhase.ENTERING, RunPhase.COUNTDOWN -> Unit
            RunPhase.FAILED, RunPhase.COMPLETE -> {
                if (uiState.phase == RunPhase.COMPLETE) {
                    Text("岩芯已回收 · 720 m", style = PicoTheme.typography.titleLarge,
                        color = PicoTheme.colorScheme.passable)
                    Text("${uiState.score} 分", style = PicoTheme.typography.titleLarge,
                        fontSize = 46.sp, color = PicoTheme.colorScheme.labelPrimaryLight)
                    Text(if (onSurvey != null) "练习完成 · 不计入纪录" else "地心远征完成",
                        style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelPrimaryLight)
                }
                Text(
                    text = buildString {
                        if (uiState.phase == RunPhase.FAILED) append("本次 ${uiState.score} 分 · 最深 ${uiState.depthMeters} m\n")
                        append("最高连击 ×${uiState.highestCombo} · 安全落地 ${uiState.safeLandings} 次\n")
                        append("受伤 ${uiState.damageHits} 次 · 拾取 ${uiState.pickupsCollected} 件\n")
                        append("纪录 ${uiState.bestScore} 分 · ${uiState.bestDepthMeters} m")
                        if (uiState.localTopScores.isNotEmpty()) {
                            append("\n本地榜  ")
                            append(uiState.localTopScores.take(3).mapIndexed { index, record -> "${index + 1}. ${record.maximumDepth}m/${record.score}" }.joinToString("   "))
                        }
                    },
                    style = PicoTheme.typography.titleMedium,
                    color = PicoTheme.colorScheme.labelPrimaryLight,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onRetry, enabled = uiState.canRetry) {
                        Text(if (uiState.canRetry) "再次挑战" else "准备重试…")
                    }
                    Button(onClick = onExit) {
                        Text("返回主菜单", color = PicoTheme.colorScheme.labelSecondary)
                    }
                }
            }
            RunPhase.FALLING, RunPhase.LANDING_BUFFER -> {
                if (uiState.awaitingDrop) {
                    uiState.landingPreview?.let { next ->
                        val kind = if (next.moving) "移动台" else "固定台"
                        val depth = "${next.depthDecimeters / 10}.${next.depthDecimeters % 10}"
                        val gap = "${next.gapDecimeters / 10}.${next.gapDecimeters % 10}"
                        val status = when (next.alignment) {
                            LandingPreview.Alignment.ALIGNED -> "已对准"
                            LandingPreview.Alignment.STEER -> "下落时修正方向"
                            LandingPreview.Alignment.REPOSITION -> "先在台上调整位置"
                        }
                        Text("下一台 ${depth} m · 下方 ${gap} m · $kind", style = PicoTheme.typography.labelMedium,
                            color = PicoTheme.colorScheme.labelPrimaryLight)
                        Text(status, style = PicoTheme.typography.labelMedium,
                            color = if (next.alignment == LandingPreview.Alignment.ALIGNED) PicoTheme.colorScheme.passable
                            else PicoTheme.colorScheme.alert)
                    }
                    ExpeditionActionButton("继续下落", onStart, Modifier.width(240.dp))
                }
                if (onSurvey != null) {
                    Button(onClick = onSurvey) { Text("继续看场景 · 自动下潜") }
                }
                Button(onClick = {
                    val skills = com.picoxr.exploredeeper.game.DiveSkill.entries
                    onSettingsChanged(uiState.settings.copy(diveSkill = skills[(uiState.settings.diveSkill.ordinal + 1) % skills.size]))
                }) {
                    Text("切换技能 · " + when (uiState.settings.diveSkill) {
                        com.picoxr.exploredeeper.game.DiveSkill.ROCKET_DIVE -> "火箭下钻"
                        com.picoxr.exploredeeper.game.DiveSkill.LAYER_SKIP -> "层间穿梭"
                        com.picoxr.exploredeeper.game.DiveSkill.GUARDIAN_SHIELD -> "金币护罩"
                    }, color = PicoTheme.colorScheme.labelPrimary)
                }
            }
        }
    }
}

@Composable
private fun PlayerAvatar(avatarUrl: String, displayName: String) {
    var bitmap by remember(avatarUrl) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(avatarUrl) {
        bitmap = if (avatarUrl.startsWith("https://")) withContext(Dispatchers.IO) {
            runCatching { URL(avatarUrl).openStream().use(BitmapFactory::decodeStream) }.getOrNull()
        } else null
    }
    val modifier = Modifier.size(34.dp).clip(CircleShape)
    if (bitmap != null) {
        Image(bitmap!!.asImageBitmap(), contentDescription = "$displayName 的 PICO 头像", modifier = modifier)
    } else {
        Text(
            text = displayName.trim().take(1).ifBlank { "游" },
            modifier = Modifier.size(34.dp).clip(CircleShape).backgroundMaterial().padding(8.dp),
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.interaction,
        )
    }
}

@Composable
private fun HudMetric(label: String, value: String, accent: Color? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelSecondary)
        Text(value, style = PicoTheme.typography.titleMedium, color = accent ?: PicoTheme.colorScheme.labelPrimary)
    }
}

@Composable
private fun HudMetricCombo(combo: Int) {
    val accent: Color = when {
        combo >= 10 -> PicoTheme.colorScheme.interaction
        combo >= 6 -> PicoTheme.colorScheme.passable
        combo >= 3 -> PicoTheme.colorScheme.passable.copy(alpha = 0.85f)
        else -> PicoTheme.colorScheme.labelPrimary
    }
    val scale = when { combo >= 10 -> 1.25f; combo >= 6 -> 1.15f; combo >= 3 -> 1.08f; else -> 1f }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("连击", style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelSecondary)
        Text(
            text = "×$combo",
            style = PicoTheme.typography.titleMedium,
            color = accent,
            modifier = Modifier.graphicsLayer { scaleX = scale; scaleY = scale },
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun HudMetricLives(lives: Int, maxLives: Int) {
    val color = when { lives <= 1 -> PicoTheme.colorScheme.error; lives <= 2 -> PicoTheme.colorScheme.alert; else -> PicoTheme.colorScheme.labelPrimary }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("生命", style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelSecondary)
        Text("$lives / $maxLives", style = PicoTheme.typography.titleMedium, color = color, fontWeight = if (lives <= 1) FontWeight.Bold else FontWeight.Normal)
    }
}

/** Reuse system accent roles for the cave label. */
@Composable
private fun themeAccentFor(themeName: String): Color = when {
    themeName.contains("熔岩") -> PicoTheme.colorScheme.error
    themeName.contains("圣诞") || themeName.contains("矿井") || themeName.contains("遗迹") ->
        PicoTheme.colorScheme.alert
    else -> PicoTheme.colorScheme.interaction
}

/** First-run control tutorial — only shown when TutorialStore says never acknowledged. */
@Composable
private fun TutorialOverlay(onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .backgroundMaterial()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "👋 欢迎来到深渊 · 控制说明",
            style = PicoTheme.typography.titleLarge,
            color = PicoTheme.colorScheme.labelPrimaryLight,
        )
        Spacer(Modifier.height(8.dp))
        Column(horizontalAlignment = Alignment.Start, modifier = Modifier.fillMaxWidth()) {
            ControlLine("左摇杆", "洞口自由探索 · 下潜时空中水平移动")
            ControlLine("A / X 按键", "立即走向井口 · 选择跳跃模式时可轻微起跳")
            ControlLine("Grip 按键", "激活已选技能（下钻/护罩/冲刺）")
            ControlLine("右摇杆", "30° / 45° 或平滑转向（可在设置切换）")
            ControlLine("手势", "右手捏合立即开始 · 左手捏住并看向落点来移动 · 握拳放技能")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "⚠ 请先确认安全边界 · 清理脚下空间 · 系好腕带",
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.alert,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onDismiss) {
            Text("我准备好了 · 开始游戏", color = PicoTheme.colorScheme.labelPrimary)
        }
    }
}

@Composable
private fun ControlLine(key: String, desc: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = key,
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.interaction,
            modifier = Modifier.width(110.dp),
        )
        Text(
            text = desc,
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.labelPrimary,
        )
    }
}
