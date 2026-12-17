package com.yannabadie.spatialspeccopilot.content

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.ToggleButton
import com.pico.spatial.ui.design.ToggleButtonDefaults

private val DebugAmberText = Color(0xFFB45309)
private val DebugAmberBorder = Color(0xFFF59E0B)

@Composable
fun DebugGeminiCard(
    debugGeminiConsent: Boolean,
    debugRelayTokenPresent: Boolean,
    onToggleDebugGeminiConsent: (Boolean) -> Unit
) {
    val debugShape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(debugShape)
            .background(DebugAmberBorder.copy(alpha = 0.10f))
            .border(1.dp, DebugAmberBorder.copy(alpha = 0.60f), debugShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DEBUG · GEMINI LIVE (HOST RELAY)",
                color = DebugAmberText,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(6.dp))
            ToggleButton(
                checked = debugGeminiConsent,
                onCheckedChange = onToggleDebugGeminiConsent,
                size = ToggleButtonDefaults.Small
            ) {
                Text(
                    text = if (debugGeminiConsent) "Consent ON" else "Consent OFF",
                    maxLines = 1
                )
            }
        }
        Text(
            text = "Off by default. Enabling sends prompts to the loopback host relay " +
                "(127.0.0.1:18765) on debug builds only. Relay token: " +
                (if (debugRelayTokenPresent) "present" else "missing — offline only") + ".",
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.bodyTiny
        )
        Text(
            text = "LIVE · GEMINI (DEBUG RELAY) appears only after a consented relay call; " +
                "failures fall back to OFFLINE · COMPUTED (fallback: Gemini unavailable).",
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny
        )
    }
}
