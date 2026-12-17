package com.yannabadie.spatialspeccopilot.content

import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material

/**
 * Eye-level escape card shown when the seated assembly is below a horizontal gaze. It stays
 * visible until "Got it" or the first gesture on the model, and hides automatically once the
 * user steps back enough for the model to enter the field of view.
 */
@Composable
fun SeatedHintCard(
    downAngleDegrees: Float,
    poseAvailable: Boolean = true,
    onDismiss: () -> Unit
) {
    val cardShape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .size(760.dp, 204.dp)
            .clip(cardShape)
            .backgroundMaterial(true, Material.Thick)
            .border(2.dp, Color(0xFFF59E0B), cardShape)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier.width(70.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(58.dp, 104.dp)) {
                    val arrowColor = Color(0xFFB45309)
                    val stemX = size.width * 0.5f
                    val stroke = 8.dp.toPx()
                    drawLine(
                        color = arrowColor,
                        start = Offset(stemX, size.height * 0.08f),
                        end = Offset(stemX, size.height * 0.56f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    val head = Path().apply {
                        moveTo(size.width * 0.16f, size.height * 0.50f)
                        lineTo(size.width * 0.84f, size.height * 0.50f)
                        lineTo(stemX, size.height * 0.94f)
                        close()
                    }
                    drawPath(path = head, color = arrowColor)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Seated on your table",
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = "Look down, or step back (S in the emulator)",
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.bodyMedium,
                    maxLines = 2
                )
                Text(
                    text = if (poseAvailable) {
                        String.format(
                            java.util.Locale.US,
                            "Table is %.0f° below your horizontal gaze",
                            downAngleDegrees
                        )
                    } else {
                        "Head pose unavailable · step back with S or tap Got it"
                    },
                    color = PicoTheme.colorScheme.labelTertiary,
                    style = PicoTheme.typography.bodySmall,
                    maxLines = 1
                )
            }
            Button(
                onClick = onDismiss,
                size = ButtonDefaults.Regular
            ) {
                Text(text = "Got it", maxLines = 1)
            }
        }
    }
}
