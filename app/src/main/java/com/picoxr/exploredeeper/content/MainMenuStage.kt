package com.picoxr.exploredeeper.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.SpatialViewAttachments
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.picoxr.exploredeeper.game.LeaderboardRepository
import com.picoxr.exploredeeper.game.ScoreRecord
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

private enum class MenuPage { HOME, TUTORIAL, LEADERBOARD }

/** Pre-game hub — Play / Tutorial / Leaderboard, presented as a real spatial attachment
 *  panel at eye height. A plain Compose column outside [SpatialView] lands on the stage's
 *  origin window, which is not readable in Full Stage, so every menu surface lives on an
 *  AttachmentPanel exactly like the in-run HUD. */
@Composable
fun MainMenuStage(
    leaderboard: LeaderboardRepository,
    musicOn: Boolean = true,
    onToggleMusic: () -> Unit = {},
    onPlay: () -> Unit,
    onSurvey: (() -> Unit)? = null,
) {
    var page by remember { mutableStateOf(MenuPage.HOME) }
    var records by remember { mutableStateOf<List<ScoreRecord>>(emptyList()) }
    // HOME shows the best score, so load once on mount and refresh when the board opens.
    LaunchedEffect(Unit) { records = leaderboard.localTop(12) }
    LaunchedEffect(page) {
        if (page == MenuPage.LEADERBOARD) records = leaderboard.localTop(12)
    }
    // The AttachmentPanel transform is re-synced by the SDK during Compose layout, and a
    // one-shot set in `initial` can be lost or land on the default high anchor (the menu
    // then reads as a black Full Stage with only a clipped sliver at the top). Pin it every
    // frame exactly like the in-run HUD does from FallingRunSystem.
    val attachmentsRef = remember { arrayOfNulls<SpatialViewAttachments>(1) }
    val panelRef = remember { arrayOfNulls<Entity>(1) }
    LaunchedEffect(Unit) {
        while (true) {
            val panel = panelRef[0] ?: attachmentsRef[0]?.entity(MENU_ATTACHMENT_ID)?.also {
                panelRef[0] = it
            }
            panel?.components?.get(TransformComponent::class.java)?.apply {
                position = Vector3(0f, MENU_HEIGHT_METERS, MENU_DISTANCE_METERS)
                scaleVector = Vector3(MENU_SCALE)
            }
            delay(16)
        }
    }
    SpatialView(
        modifier = Modifier.fillMaxSize(),
        attachments = {
            AttachmentPanel(MENU_ATTACHMENT_ID) {
                MainMenuPanel(
                    page = page,
                    records = records,
                    musicOn = musicOn,
                    onToggleMusic = onToggleMusic,
                    onSelect = { page = it },
                    onPlay = onPlay,
                    onSurvey = onSurvey,
                )
            }
        },
        initial = { content, attachments ->
            attachmentsRef[0] = attachments
            attachments.entity(MENU_ATTACHMENT_ID)?.let { panel ->
                panelRef[0] = panel
                panel.components[TransformComponent::class.java]?.apply {
                    position = Vector3(0f, MENU_HEIGHT_METERS, MENU_DISTANCE_METERS)
                    scaleVector = Vector3(MENU_SCALE)
                }
                content.addEntity(panel)
            }
        },
    )
}

@Composable
private fun MainMenuPanel(
    page: MenuPage,
    records: List<ScoreRecord>,
    musicOn: Boolean,
    onToggleMusic: () -> Unit,
    onSelect: (MenuPage) -> Unit,
    onPlay: () -> Unit,
    onSurvey: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .width(780.dp)
            .clip(RoundedCornerShape(28.dp))
            .backgroundMaterial()
            .padding(horizontal = 56.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "地心远征",
            style = PicoTheme.typography.displayLarge,
            fontSize = 48.sp,
            fontWeight = FontWeight.Bold,
            color = PicoTheme.colorScheme.labelPrimaryLight,
        )
        Text(
            text = "EXPLORE DEEPER",
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.labelPrimaryLight,
        )
        Spacer(Modifier.height(20.dp))
        when (page) {
            MenuPage.HOME -> HomePage(records, musicOn, onToggleMusic, onSelect, onPlay, onSurvey)
            MenuPage.TUTORIAL -> TutorialPage(onBack = { onSelect(MenuPage.HOME) })
            MenuPage.LEADERBOARD -> LeaderboardPage(records, onBack = { onSelect(MenuPage.HOME) })
        }
    }
}

@Composable
private fun HomePage(
    records: List<ScoreRecord>,
    musicOn: Boolean,
    onToggleMusic: () -> Unit,
    onSelect: (MenuPage) -> Unit,
    onPlay: () -> Unit,
    onSurvey: (() -> Unit)?,
) {
    Text(
        text = "从遗迹井口出发，向下探索 720 米。",
        style = PicoTheme.typography.bodyMedium,
        color = PicoTheme.colorScheme.labelPrimaryLight,
    )
    Spacer(Modifier.height(16.dp))
    ExpeditionActionButton("开始探险", onPlay, Modifier.fillMaxWidth())
    if (onSurvey != null) {
        Spacer(Modifier.height(8.dp))
        Button(onClick = onSurvey) { Text("场景勘察 · 无限命") }
    }
    Spacer(Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    ) {
        Button(onClick = { onSelect(MenuPage.TUTORIAL) }) { Text("新手指南") }
        Button(onClick = { onSelect(MenuPage.LEADERBOARD) }) { Text("本机排行") }
        Button(onClick = onToggleMusic) {
            Text(if (musicOn) "音乐：开" else "音乐：关")
        }
    }
    Spacer(Modifier.height(16.dp))
    Text(
        text = if (records.isEmpty()) "本机还没有纪录 —— 开始第一局吧" else
            "本机最佳  ${records.first().score} 分 · ${records.first().maximumDepth} m",
        style = PicoTheme.typography.titleMedium,
        color = PicoTheme.colorScheme.passable,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        text = "佩戴好头显、系好腕带、清理脚下空间后再开始",
        style = PicoTheme.typography.labelMedium,
        color = PicoTheme.colorScheme.alert,
    )
}

@Composable
private fun TutorialPage(onBack: () -> Unit) {
    Column(horizontalAlignment = Alignment.Start, modifier = Modifier.fillMaxWidth()) {
        ControlLine("左摇杆", "空中水平移动 · 提前对准下一个平台")
        ControlLine("A / X 按键", "走上井盖开始 · 轻跳模式可轻微起身")
        ControlLine("Grip 按键", "释放已选技能（火箭下钻 / 跳过三层 / 金币护罩）")
        ControlLine("右摇杆", "30°、45° 或平滑转向，可在开始界面切换")
        ControlLine("手势", "右手捏合开始 · 左手捏住后看向落点来移动 · 握拳放技能")
        ControlLine("计分规则", "只有落在平台上的深度才计分 · 连续不操作落地不计分")
        ControlLine("生命", "失足或受伤扣 1 条命 · 3 条命耗尽本局结束")
    }
    Spacer(Modifier.height(14.dp))
    Text(
        text = "⚠ 请先确认安全边界 · 清理脚下空间 · 系好腕带",
        style = PicoTheme.typography.labelMedium,
        color = PicoTheme.colorScheme.alert,
    )
    Spacer(Modifier.height(10.dp))
    Button(onClick = onBack) {
        Text("返回")
    }
}

@Composable
private fun LeaderboardPage(records: List<ScoreRecord>, onBack: () -> Unit) {
    if (records.isEmpty()) {
        Text(
            text = "本机还没有成绩记录",
            style = PicoTheme.typography.titleMedium,
            color = PicoTheme.colorScheme.labelSecondary,
        )
    } else {
        records.take(8).forEachIndexed { index, record ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${index + 1}",
                    style = PicoTheme.typography.titleMedium,
                    color = if (index == 0) PicoTheme.colorScheme.alert else PicoTheme.colorScheme.labelSecondary,
                    modifier = Modifier.width(36.dp),
                )
                Text(
                    text = record.nickname.take(10).ifBlank { "探险者" },
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelPrimary,
                    modifier = Modifier.width(180.dp),
                )
                Text(
                    text = "${record.score} 分",
                    style = PicoTheme.typography.titleMedium,
                    color = PicoTheme.colorScheme.labelPrimaryLight,
                    modifier = Modifier.width(150.dp),
                )
                Text(
                    text = "${record.maximumDepth} m",
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.interaction,
                    modifier = Modifier.width(110.dp),
                )
                Text(
                    text = recordDate(record),
                    style = PicoTheme.typography.labelMedium,
                    color = PicoTheme.colorScheme.labelTertiary,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "记录保存在本机",
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.labelSecondary,
        )
    }
    Spacer(Modifier.height(12.dp))
    Button(onClick = onBack) {
        Text("返回")
    }
}

private fun recordDate(record: ScoreRecord): String =
    if (record.timestampMillis <= 0L) "—" else
        Instant.ofEpochMilli(record.timestampMillis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

@Composable
private fun ControlLine(key: String, desc: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = key,
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.interaction,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = desc,
            style = PicoTheme.typography.labelMedium,
            color = PicoTheme.colorScheme.labelPrimary,
        )
    }
}

private const val MENU_ATTACHMENT_ID = "ExploreDeeperMainMenu"
private const val MENU_HEIGHT_METERS = 1.58f
private const val MENU_DISTANCE_METERS = -1.35f
private const val MENU_SCALE = 1.05f
