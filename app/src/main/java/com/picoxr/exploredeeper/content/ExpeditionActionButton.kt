package com.picoxr.exploredeeper.content

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text

private val expeditionActionFill = Color(0xFF20343B) // design-style: fixed-figma-color expeditionActionFill
private val expeditionActionInk = Color(0xFFFFF5E0) // design-style: fixed-figma-color expeditionActionInk

/** Keep the foreground paired with the opaque fill over both the menu and the lit cave. */
@Composable
internal fun ExpeditionActionButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 64.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = expeditionActionFill,
            contentColor = expeditionActionInk,
        ),
    ) {
        Text(label, style = PicoTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}
