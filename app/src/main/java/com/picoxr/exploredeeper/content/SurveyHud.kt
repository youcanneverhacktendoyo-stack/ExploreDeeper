package com.picoxr.exploredeeper.content

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.picoxr.exploredeeper.game.DepthSurvey
import com.picoxr.exploredeeper.game.ExpeditionLandmark
import com.picoxr.exploredeeper.game.GeologicalPassage
import com.picoxr.exploredeeper.game.RunUiState
import kotlin.math.abs

@Composable
internal fun SurveyHud(survey: DepthSurvey, status: DepthSurvey.Status, practice: RunUiState) {
    val blend = GeologicalPassage.at(status.meters.toFloat())
    val label = if (blend.upper == blend.lower) GeologicalPassage.chapterName(blend.upper)
        else GeologicalPassage.chapterName(blend.upper) + " → " + GeologicalPassage.chapterName(blend.lower)
    Column(
        modifier = Modifier.width(660.dp).clip(RoundedCornerShape(24.dp)).backgroundMaterial()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val atCore = status.meters == 720 && !status.descending
        val atIce = abs(status.meters - ExpeditionLandmark.ICEFALL.depth) < 10
        Text(if (atCore) "地心观测站 · 720 m" else "${status.meters} m · $label", style = PicoTheme.typography.titleMedium,
            color = PicoTheme.colorScheme.labelPrimaryLight)
        if (atCore) {
            Text("勘察结算 · 不计入排行榜", style = PicoTheme.typography.labelMedium,
                color = PicoTheme.colorScheme.labelPrimaryLight)
            Text("练习得分 ${practice.score} 分  ·  确认落地 ${practice.safeLandings} 次",
                style = PicoTheme.typography.labelMedium, color = PicoTheme.colorScheme.labelPrimaryLight)
            Text("向前看，可见观测站深处的热岩芯", style = PicoTheme.typography.labelMedium,
                color = PicoTheme.colorScheme.labelPrimaryLight)
        } else if (atIce) {
            Text("蓝冰瀑 · 看向冷白灯照着的岩檐", style = PicoTheme.typography.labelMedium,
                color = PicoTheme.colorScheme.labelPrimaryLight)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.descending) Button(onClick = survey::pause) { Text("停留观察") }
            else if (status.meters < 720) Button(onClick = survey::descend) { Text("继续下潜") }
            Button(onClick = {
                val next = ExpeditionLandmark.entries.firstOrNull { it.depth > status.meters + 1 }
                survey.inspect(next?.depth ?: 720f)
            }) { Text("下一处") }
            if (!atIce && !status.descending) Button(onClick = { survey.inspect(ExpeditionLandmark.ICEFALL.depth) }) { Text("看冰瀑") }
            if (!atCore) Button(onClick = { survey.inspect(720f) }) { Text("去地心") }
            Button(onClick = survey::exit) { Text("回到练习") }
        }
    }
}
