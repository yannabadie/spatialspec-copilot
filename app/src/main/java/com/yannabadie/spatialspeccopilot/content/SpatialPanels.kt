package com.yannabadie.spatialspeccopilot.content

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.ChipsDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.ToggleButton
import com.pico.spatial.ui.design.ToggleButtonDefaults
import com.pico.spatial.ui.design.ToggleableChip
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.yannabadie.spatialspeccopilot.copilot.CopilotScenarioPrompt
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCases
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.CopilotIntentLogEntry
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffBrief
import com.yannabadie.spatialspeccopilot.model.infeasibleSummaryLine
import com.yannabadie.spatialspeccopilot.model.MeasurementPinSpec
import com.yannabadie.spatialspeccopilot.model.PartConstraint
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.RoomPlanSummary
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.contourTone
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SectionPartState
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val EmeraldPassColor = Color(0xFF047857)
private val EmeraldBrightBorder = Color(0xFF10B981)
private val AmberWarnColor = Color(0xFFB45309)
private val AmberBrightBorder = Color(0xFFF59E0B)
private val CyanSectionColor = Color(0xFF0891B2)
private val GazeFocusAccentColor = Color(0xFF7C3AED)
private val OfflinePillColor = Color(0xFF334155)

private val FreePromptSuggestions: List<Pair<String, String>> = listOf(
    "Slice Y 60%" to "Slice along Y axis at 60% with 3D pins on LiDAR",
    "Explode 80%" to "Explode assembly to 80% and inspect berthing collar",
    "Verify Rev B" to "Simulate Rev B mitigated geometry at 40% explode with envelopes and 3D pins"
)

private fun shortTableFitRefusal(message: String): String {
    val contourOverrun = Regex("overrun \\+([0-9.]+) m").find(message)?.groupValues?.getOrNull(1)
    if (contourOverrun != null) {
        return "exceeds contour by $contourOverrun m — reduce scale/explode"
    }
    val rectangleOverflow = Regex("by \\+([0-9.]+) m X / \\+([0-9.]+) m Z").find(message)
    if (rectangleOverflow != null) {
        val worst = maxOf(
            rectangleOverflow.groupValues[1].toFloatOrNull() ?: 0f,
            rectangleOverflow.groupValues[2].toFloatOrNull() ?: 0f
        )
        return String.format(Locale.US, "exceeds table edge by %.2f m — reduce scale/explode", worst)
    }
    return "exceeds table edge — reduce scale/explode"
}

private fun shortTableFitAlert(message: String): String {
    val contourOverrun = Regex("overrun \\+([0-9.]+) m").find(message)?.groupValues?.getOrNull(1)
    if (contourOverrun != null) return "contour overrun +$contourOverrun m"
    val rectangleOverflow = Regex("by \\+([0-9.]+) m X / \\+([0-9.]+) m Z").find(message)
    if (rectangleOverflow != null) {
        val worst = maxOf(
            rectangleOverflow.groupValues[1].toFloatOrNull() ?: 0f,
            rectangleOverflow.groupValues[2].toFloatOrNull() ?: 0f
        )
        return String.format(Locale.US, "edge overflow +%.2f m", worst)
    }
    return "overrun"
}

@Composable
fun SpatialOnboardingBanner(
    onRequestPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    val cardShape = RoundedCornerShape(22.dp)

    Column(
        modifier = Modifier
            .size(740.dp, 200.dp)
            .clip(cardShape)
            .backgroundMaterial(true, Material.Thick)
            .border(1.dp, CyanSectionColor.copy(alpha = 0.72f), cardShape)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "QUICK START · SPATIAL INSPECTION GUIDE",
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Start by placing the assembly on your real table (scene access required).",
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Button(
                onClick = onDismiss,
                size = ButtonDefaults.Small
            ) {
                Text(text = "Dismiss", maxLines = 1)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onRequestPermission,
                size = ButtonDefaults.Regular
            ) {
                Text(text = "Place it on my table", maxLines = 1)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "1 · Authorize scene data",
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = "Tap Allow in the PICO dialog; the app seats on the detected table automatically.",
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.bodyTiny,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OnboardingStepTile(
                stepTitle = "2 · Tap & Explode",
                stepDetail = "Tap any 3D part or explode 0–100%",
                modifier = Modifier.weight(1f)
            )
            OnboardingStepTile(
                stepTitle = "3 · Laser Cut & 3D Pins",
                stepDetail = "Cyan slice & -10.5 / -20.0 mm gauges",
                modifier = Modifier.weight(1f)
            )
            OnboardingStepTile(
                stepTitle = "4 · Ask Copilot or Rev B",
                stepDetail = "Free prompt or Rev B (+31.5 mm)",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun RoomPlanDiagnosisBanner(roomPlan: RoomPlanSummary) {
    val tone = roomPlan.contourTone()
    val accent = when (tone) {
        RoomPlanContourTone.RED -> Color(0xFFB91C1C)
        RoomPlanContourTone.AMBER -> Color(0xFFD97706)
        RoomPlanContourTone.DEFAULT -> if (roomPlan.available) EmeraldPassColor else PicoTheme.colorScheme.labelSecondary
    }
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.6.dp, accent, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (!roomPlan.available) {
            Text(
                text = "ROOM CONSTRAINT · no seated native TABLE",
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 2
            )
            Text(
                text = roomPlan.summaryLine,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            val tableLabel = String.format(
                Locale.US,
                "ROOM-CONSTRAINED PLAN · TABLE %.2f × %.2f m%s",
                roomPlan.tableWidthMeters ?: 0f,
                roomPlan.tableDepthMeters ?: 0f,
                if (roomPlan.contourAvailable) " (contour)" else ""
            )
            Text(
                text = tableLabel,
                color = accent,
                style = PicoTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SCALE",
                        color = PicoTheme.colorScheme.labelTertiary,
                        style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.2fx → %.2fx",
                            roomPlan.requestedScale,
                            roomPlan.plannedScale
                        ),
                        color = if (roomPlan.changedScale) accent else PicoTheme.colorScheme.labelPrimary,
                        style = PicoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "EXPLODE",
                        color = PicoTheme.colorScheme.labelTertiary,
                        style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.0f%% → %.0f%%",
                            roomPlan.requestedExplodeFraction * 100f,
                            roomPlan.plannedExplodeFraction * 100f
                        ),
                        color = if (roomPlan.changedExplode) accent else PicoTheme.colorScheme.labelPrimary,
                        style = PicoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                if (roomPlan.overrunMeters > 0.0005f) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (roomPlan.refused) "REFUSED · OVERRUN" else "OVERRUN",
                            color = Color(0xFFB91C1C),
                            style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                        Text(
                            text = String.format(Locale.US, "+%.1f cm", roomPlan.overrunMeters * 100f),
                            color = Color(0xFFB91C1C),
                            style = PicoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
            }
            Text(
                text = String.format(
                    Locale.US,
                    "Max fitting: scale %s · explode %s",
                    roomPlan.maxFittingScale?.let { String.format(Locale.US, "%.2fx", it) } ?: "n/a",
                    roomPlan.maxFittingExplodeFraction?.let { String.format(Locale.US, "%.0f%%", it * 100f) } ?: "n/a"
                ),
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun OnboardingStepTile(
    stepTitle: String,
    stepDetail: String,
    modifier: Modifier = Modifier
) {
    val tileShape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(tileShape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, tileShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = stepTitle,
            color = PicoTheme.colorScheme.labelPrimary,
            style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = stepDetail,
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.bodyTiny,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SignOffBriefConfirmationCard(
    brief: EngineeringSignOffBrief,
    onDismiss: () -> Unit
) {
    val cardShape = RoundedCornerShape(22.dp)
    val accentBorder = if (brief.signOffReady) EmeraldBrightBorder else AmberBrightBorder
    val statusFill = if (brief.signOffReady) EmeraldPassColor else AmberWarnColor
    val modeFill = if (brief.copilotMode == "LIVE") EmeraldPassColor else OfflinePillColor
    val marginDisplay = brief.revisionComparison.evolutionSummary.replace("->", "→")

    Column(
        modifier = Modifier
            .size(636.dp, 150.dp)
            .clip(cardShape)
            .backgroundMaterial(true, Material.Thick)
            .border(1.5.dp, accentBorder, cardShape)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "ENGINEERING SIGN-OFF BRIEF · ${brief.assemblyId}",
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "UTC ${brief.exportedAtUtc} · ${brief.relativeOutputPath}",
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.bodyTiny,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(statusFill)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = brief.complianceStatus,
                        color = Color.White,
                        style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(modeFill)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = brief.copilotMode,
                        color = Color.White,
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.spatialHoverEffect(),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Dismiss", maxLines = 1)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SignOffMetricTile(
                title = "Clearance Margin Delta",
                detail = marginDisplay,
                detailColor = if (brief.signOffReady) EmeraldPassColor else AmberWarnColor,
                modifier = Modifier.weight(1.80f)
            )
            SignOffMetricTile(
                title = "Active · ${brief.activeRevisionShortCode}",
                detail = "${brief.spatialState.explodePercent}% · ${brief.spatialState.surfaceMode.shortLabel}",
                detailColor = PicoTheme.colorScheme.labelPrimary,
                modifier = Modifier.weight(0.85f)
            )
            SignOffMetricTile(
                title = "DSL Audit Trail",
                detail = "${brief.dslEntryCount} DSL entries",
                detailColor = PicoTheme.colorScheme.labelPrimary,
                modifier = Modifier.weight(0.75f)
            )
        }
    }
}

@Composable
private fun SignOffMetricTile(
    title: String,
    detail: String,
    detailColor: Color,
    modifier: Modifier = Modifier
) {
    val tileShape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(tileShape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, tileShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = detail,
            color = detailColor,
            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun StageHeaderBanner(
    state: SpatialSpecState,
    onAction: (SpatialAction) -> Unit
) {
    val summary = state.auditSummary
    val panelShape = RoundedCornerShape(22.dp)
    val activeLabel = state.activeGeometryCaseId?.let { "${state.designVariant.shortCode} · $it" }
        ?: state.designVariant.shortCode

    Column(
        modifier = Modifier
            .size(636.dp, 120.dp)
            .clip(panelShape)
            .backgroundMaterial(true, Material.Thick)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, panelShape)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${SpatialSpecCatalog.ASSEMBLY_ID} · $activeLabel WORKBENCH",
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${SpatialSpecCatalog.ASSEMBLY_TITLE} · ${summary.totalMassKg} kg",
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (state.usdzLoadedParts.isNotEmpty()) EmeraldPassColor else OfflinePillColor
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = state.meshStatusBadge,
                        color = Color.White,
                        style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                if (state.sectionCutEnabled) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(CyanSectionColor)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "CUT ${state.sectionAxis.shortLabel.take(1)} ${state.sectionPercent}%",
                            color = Color.White,
                            style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
                StatusPill(
                    text = "${state.activeGeometryCaseId ?: state.designVariant.shortCode} · ${summary.warningParts} WARN / ${summary.passingParts} PASS",
                    status = if (summary.warningParts > 0) {
                        ConstraintStatus.WARNING
                    } else {
                        ConstraintStatus.PASS
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.activeParts.forEach { part ->
                    val isSelected = part.id == state.selectedPartId
                    ToggleableChip(
                        label = {
                            Text(
                                text = part.shortLabel,
                                style = PicoTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        },
                        isToggleOn = isSelected,
                        onClick = { onAction(SpatialAction.SelectPart(part.id)) },
                        modifier = Modifier.spatialHoverEffect(),
                        chipSize = ChipsDefaults.Small
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToggleableChip(
                    label = {
                        Text(
                            text = if (!state.isAudioMuted && state.isAmbientAudioEnabled) {
                                "Amb ON"
                            } else {
                                "Amb OFF"
                            },
                            style = PicoTheme.typography.bodyTiny,
                            maxLines = 1
                        )
                    },
                    isToggleOn = !state.isAudioMuted && state.isAmbientAudioEnabled,
                    onClick = {
                        if (state.isAudioMuted) {
                            onAction(SpatialAction.SetAudioMuted(false))
                            onAction(SpatialAction.SetAmbientAudio(true))
                        } else {
                            onAction(SpatialAction.ToggleAmbientAudio)
                        }
                    },
                    modifier = Modifier.spatialHoverEffect(),
                    chipSize = ChipsDefaults.Small
                )
                ToggleableChip(
                    label = {
                        Text(
                            text = if (state.isAudioMuted) "MUTED" else "SFX ON",
                            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    },
                    isToggleOn = !state.isAudioMuted,
                    onClick = { onAction(SpatialAction.ToggleAudioMute) },
                    modifier = Modifier.spatialHoverEffect(),
                    chipSize = ChipsDefaults.Small
                )
            }
        }
    }
}

@Composable
private fun CompactClearanceLine(
    label: String,
    gapMm: Float,
    marginMm: Float,
    requiredMm: Float,
    status: ConstraintStatus
) {
    val color = if (status == ConstraintStatus.PASS) EmeraldPassColor else AmberWarnColor
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1
        )
        Text(
            text = String.format(
                Locale.US,
                "%.1f mm · margin %+.1f mm (req %.0f) → %s",
                gapMm,
                marginMm,
                requiredMm,
                if (status == ConstraintStatus.PASS) "PASS" else "WARN"
            ),
            color = color,
            style = PicoTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun InspectorPanel(
    state: SpatialSpecState,
    onAction: (SpatialAction) -> Unit,
    onRequestScenePermission: () -> Unit = {},
    onScanSurface: () -> Unit = {},
    onRescanSurface: () -> Unit = onScanSurface
) {
    val part = state.selectedPart
    val pose = state.worldOffsetFor(part.id)
    val sectionSlice = state.sectionSliceFor(part.id)
    val panelShape = RoundedCornerShape(24.dp)
    val meshSourceLabel = if (part.id in state.usdzLoadedParts) {
        "Native USDZ PBR (${state.meshStatusBadge})"
    } else {
        "Procedural PBR (${state.meshStatusBadge})"
    }

    val panelWidth = 520.dp
    val panelHeight = if (state.inspectorDetailsExpanded) 760.dp else 340.dp

    Column(
        modifier = Modifier
            .size(panelWidth, panelHeight)
            .clip(panelShape)
            .backgroundMaterial(true, Material.Regular)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, panelShape)
            .padding(horizontal = 22.dp, vertical = 18.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!state.inspectorDetailsExpanded) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PART INSPECTOR · ${state.designVariant.shortCode}",
                        color = PicoTheme.colorScheme.labelTertiary,
                        style = PicoTheme.typography.labelMedium,
                        maxLines = 1
                    )
                    Text(
                        text = "${part.code} · ${part.shortLabel}",
                        color = PicoTheme.colorScheme.labelPrimary,
                        style = PicoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusPill(
                    text = if (part.worstStatus == ConstraintStatus.WARNING) "ADVISORY" else "NOMINAL",
                    status = part.worstStatus
                )
            }
            Text(
                text = part.name,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val live = state.liveClearances
            CompactClearanceLine(
                label = "R1 AVN↔CORE",
                gapMm = live.avnCore.measuredGapMm,
                marginMm = live.avnCore.marginMm,
                requiredMm = live.avnCore.requiredMm,
                status = live.avnCore.status
            )
            CompactClearanceLine(
                label = "R2 OPT↔AVN",
                gapMm = live.optAvn.measuredGapMm,
                marginMm = live.optAvn.marginMm,
                requiredMm = live.optAvn.requiredMm,
                status = live.optAvn.status
            )
            val fit = state.tableFit
            val refusal = state.tableFitRefusalMessage
            val surfaceLine = refusal?.let { "REFUSED · ${shortTableFitRefusal(it)}" }
                ?: state.surfaceGuidanceText
                ?: if (state.isNativeSurfaceDetected && !state.isSurfaceLocked) {
                    "TABLE READY — tap Snap Surface to seat"
                } else null
                ?: when {
                fit != null && !fit.fits ->
                    String.format(
                        Locale.US,
                        "TABLE %.2fx%.2f m · OVERFLOW +%.2f m · REFUSED",
                        fit.tableWidthMeters,
                        fit.tableDepthMeters,
                        maxOf(fit.overflowXMeters, fit.overflowZMeters, fit.contourOverflowMeters)
                    )
                fit != null ->
                    String.format(
                        Locale.US,
                        "TABLE %.2fx%.2f m @ y=%+.2f · FITS %.2fx / %d%%",
                        fit.tableWidthMeters,
                        fit.tableDepthMeters,
                        state.detectedSurface.elevationYMeters,
                        state.assemblyScale,
                        state.explodePercent
                    )
                state.isNativeSurfaceDetected ->
                    "TABLE ${state.detectedSurface.formatDimensions()} · ${state.detectedSurface.source.name}"
                state.surfaceDiscoveryState == com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.TABLE_TOO_FAR ->
                    String.format(
                        Locale.US,
                        "TABLE TOO FAR %.1f m > %.1f m · move closer",
                        state.surfaceRejectedTableDistanceMeters ?: 0f,
                        com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog.MAX_TABLE_DISTANCE_M
                    )
                else -> state.surfaceBadgeLabel
            }
            Text(
                text = surfaceLine,
                color = if (refusal != null || state.surfaceGuidanceText != null ||
                    (state.isNativeSurfaceDetected && !state.isSurfaceLocked) || (fit != null && !fit.fits)
                ) {
                    AmberWarnColor
                } else {
                    PicoTheme.colorScheme.labelSecondary
                },
                style = PicoTheme.typography.bodySmall,
                maxLines = if (refusal != null) 3 else 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!state.surfaceViewerPoseAvailable) {
                Text(
                    text = "HEAD POSE UNAVAILABLE · 2.5 m range rule off; step back with S",
                    color = AmberWarnColor,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onAction(SpatialAction.ToggleInspectorDetails) },
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Details", maxLines = 1)
                }
                val permissionGrantedCompact = state.surfacePermissionState == SurfacePermissionState.GRANTED ||
                    state.surfaceCapabilities?.hasSpatialDataPermission == true
                if (!permissionGrantedCompact) {
                    Button(
                        onClick = onRequestScenePermission,
                        size = ButtonDefaults.Small
                    ) {
                        Text(text = "Grant Scene Data", maxLines = 1)
                    }
                } else {
                    Button(
                        onClick = onRescanSurface,
                        size = ButtonDefaults.Small
                    ) {
                        Text(text = "Rescan", maxLines = 1)
                    }
                }
            }
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PART INSPECTOR · ${state.designVariant.shortCode}",
                    color = PicoTheme.colorScheme.labelTertiary,
                    style = PicoTheme.typography.labelSmall,
                    maxLines = 1
                )
                Text(
                    text = "${part.code} · ${part.shortLabel}",
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            StatusPill(
                text = if (part.worstStatus == ConstraintStatus.WARNING) "ADVISORY" else "NOMINAL",
                status = part.worstStatus
            )
        }

        Text(
            text = part.name,
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.bodySmall
        )

        HorizontalDivider(modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { onAction(SpatialAction.ToggleInspectorDetails) },
            size = ButtonDefaults.Small
        ) {
            Text(text = "Hide Details", maxLines = 1)
        }

        SpecMetricRow("Design Baseline", state.designVariant.badgeLabel)
        SpecMetricRow("3D Mesh Source", meshSourceLabel)
        SpecMetricRow(
            "Spatial Audio",
            when {
                state.isAudioMuted -> "Muted (Ambient & 3D SFX OFF)"
                state.isAmbientAudioEnabled -> "3D ECS Active · Ambient Loop ON"
                else -> "3D ECS Active · SFX Only"
            }
        )
        SpecMetricRow("Surface Anchor", state.surfaceBadgeLabel)
        SpecMetricRow("Surface Origin", state.surfaceProvenance)
        if (!state.surfaceViewerPoseAvailable) {
            SpecMetricRow("Head Pose", "UNAVAILABLE · 2.5 m rule/auto-hide disabled")
        }
        state.surfaceSimulatedNotice?.let { notice ->
            Text(
                text = notice,
                color = AmberWarnColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        state.surfaceGuidanceText?.let { guidance ->
            Text(
                text = guidance,
                color = AmberWarnColor,
                style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        val permissionGrantedForSurface = state.surfacePermissionState == SurfacePermissionState.GRANTED ||
            state.surfaceCapabilities?.hasSpatialDataPermission == true
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!permissionGrantedForSurface) {
                Button(
                    onClick = onRequestScenePermission,
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Grant Scene Data", maxLines = 1)
                }
            } else {
                Button(
                    onClick = onScanSurface,
                    size = ButtonDefaults.Small
                ) {
                    Text(
                        text = if (state.isNativeSurfaceDetected || state.surfaceCandidates.isNotEmpty()) {
                            "Snap Surface"
                        } else {
                            "Scan & Snap"
                        },
                        maxLines = 1
                    )
                }
                Button(
                    onClick = onRescanSurface,
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Rescan", maxLines = 1)
                }
            }
            if (state.surfaceCandidates.size > 1) {
                Text(
                    text = "${state.surfaceCandidates.size} TABLE candidates · pinch a ring",
                    color = CyanSectionColor,
                    style = PicoTheme.typography.bodyTiny,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        SpecMetricRow(
            "Scene Surface",
            if (state.isNativeSurfaceDetected) {
                "${state.detectedSurface.source.name} · ${state.detectedSurface.methodLabel} · " +
                    "${state.detectedSurface.formatDimensions()} · " +
                    "center=(${String.format(java.util.Locale.US, "%.2f", state.detectedSurface.centerXMeters)}," +
                    "${String.format(java.util.Locale.US, "%.2f", state.detectedSurface.centerZMeters)}) · " +
                    "UUID ${state.detectedSurface.shortAnchorUuid}"
            } else {
                "Reference only · not detected"
            }
        )
        state.surfaceCapabilities?.let { caps ->
            SpecMetricRow(
                "Scene Probe",
                "${caps.probeConfig} · perm=${if (caps.hasSpatialDataPermission) "GRANTED" else "DENIED"} · " +
                    "planes=${caps.detectedNativePlanes} meshes=${caps.detectedNativeMeshes} · " +
                    "tables=${caps.tableAnchorsDetected} floors=${caps.floorAnchorsDetected} " +
                    "other=${caps.otherAnchorsDetected} · runtime=${caps.runtimeSpatialVersion}"
            )
        }
        if (!state.isNativeSurfaceDetected) {
            val limitMessage = when {
                !permissionGrantedForSurface ->
                    "Scene permission not granted — no native surface access. Reference tabletop only."
                state.surfaceDiscoveryState == com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.TABLE_TOO_FAR ->
                    "TABLE detected too far (>2.5 m) — rejected, object not moved. Reference tabletop kept; move closer / look toward a nearby table."
                state.surfaceDiscoveryState == com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.FLOOR_ONLY ->
                    "Only FLOOR anchors found; FLOOR is not accepted as a table. Reference tabletop kept."
                state.surfaceDiscoveryState == com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.OTHER_LABELS ->
                    "No TABLE semantic label found (other labels only). Reference tabletop kept."
                state.surfaceCapabilities != null ->
                    "Reference tabletop only — runtime supplied no scene surface " +
                        "(planes=${state.surfaceCapabilities.detectedNativePlanes}, " +
                        "meshes=${state.surfaceCapabilities.detectedNativeMeshes}, permission=granted)."
                else -> "Reference tabletop only — scene probe pending."
            }
            Text(
                text = limitMessage,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodyTiny,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        } else {
            val table = state.detectedSurface
            if (table.centerZMeters > -0.75f || table.elevationYMeters < 0.95f) {
                Text(
                    text = String.format(
                        java.util.Locale.US,
                        "Table is close/below gaze (%.2f m ahead, y=%.2f m) — look down or step back; panels follow the assembly.",
                        kotlin.math.abs(table.centerZMeters),
                        table.elevationYMeters
                    ),
                    color = CyanSectionColor,
                    style = PicoTheme.typography.bodyTiny,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        state.surfaceFallbackReason?.let { reason ->
            SpecMetricRow("Fallback Reason", reason)
        }
        state.tableFit?.let { fit ->
            SpecMetricRow(
                "Table Fit",
                if (fit.fits) {
                    String.format(
                        java.util.Locale.US,
                        "FITS · %.2f x %.2f m @ %.2fx / %d%%",
                        fit.footprintWidthMeters,
                        fit.footprintDepthMeters,
                        state.assemblyScale,
                        state.explodePercent
                    )
                } else {
                    String.format(
                        java.util.Locale.US,
                        "OVERFLOW +%.2f X / +%.2f Z m · change refused",
                        fit.overflowXMeters,
                        fit.overflowZMeters
                    )
                }
            )
            Text(
                text = if (fit.fits) fit.recommendation else shortTableFitRefusal(fit.recommendation),
                color = if (fit.fits) EmeraldPassColor else AmberWarnColor,
                style = PicoTheme.typography.bodyTiny,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        val liveClearances = state.liveClearances
        SpecMetricRow("Live AVN↔CORE", liveClearances.avnCore.formattedMarch())
        SpecMetricRow("Live OPT↔AVN", liveClearances.optAvn.formattedMarch())
        if (abs(state.manualAvionicsOffsetXMeters) > 0.0001f ||
            abs(state.manualAvionicsOffsetYMeters) > 0.0001f
        ) {
            SpecMetricRow(
                "Manual AVN",
                String.format(
                    java.util.Locale.US,
                    "(%+.1f, %+.1f) mm · drag AVN in 3D",
                    state.manualAvionicsOffsetXMeters * 1000f,
                    state.manualAvionicsOffsetYMeters * 1000f
                )
            )
        }
        SpecMetricRow(
            "Scale & Tilt",
            "${state.formattedScale} · Yaw ${state.turntableYawDeg.roundToInt()}° / Pitch ${state.turntablePitchDeg.roundToInt()}°"
        )
        if (state.isSurfaceLocked) {
            SpecMetricRow("Tabletop Pose", state.formatSurfaceOffsetSummary())
        }
        SpecMetricRow("Subsystem", part.subsystem)
        SpecMetricRow("Material Alloy", part.alloy)
        SpecMetricRow("Dry Mass", "${part.massKg} kg")
        SpecMetricRow(part.keyRatingLabel, part.keyRatingValue)
        SpecMetricRow("Stage Offset", pose.formatMeters())
        if (state.sectionCutEnabled) {
            SpecMetricRow(
                "Section State",
                when (sectionSlice.state) {
                    SectionPartState.FULL -> "Full (Kept)"
                    SectionPartState.SLICED -> "Sliced (${(sectionSlice.scaleFraction * 100f).roundToInt()}%)"
                    SectionPartState.MASKED -> "Masked (Culled)"
                }
            )
        }

        HorizontalDivider(modifier = Modifier.fillMaxWidth())

        Text(
            text = "CLEARANCE & GEOMETRIC CONSTRAINTS (${part.constraints.size})",
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.labelSmall
        )

        part.constraints.forEach { constraint ->
            ConstraintCard(constraint = constraint)
        }

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { onAction(SpatialAction.RotateTurntable(-30f)) },
                size = ButtonDefaults.Small
            ) {
                Text(text = "Yaw -30°")
            }
            Text(
                text = "Turntable ${state.turntableYawDeg.roundToInt()}°",
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.labelMedium
            )
            Button(
                onClick = { onAction(SpatialAction.RotateTurntable(30f)) },
                size = ButtonDefaults.Small
            ) {
                Text(text = "Yaw +30°")
            }
        }
    }
}

@Composable
fun CopilotPanel(
    state: SpatialSpecState,
    scenarios: List<CopilotScenarioPrompt>,
    onAction: (SpatialAction) -> Unit,
    onRunScenario: (CopilotScenarioId) -> Unit,
    onRunPrompt: (String) -> Unit,
    isPlanning: Boolean = false,
    onExportSignOff: () -> Unit = { onAction(SpatialAction.RequestSignOffExport) },
    showDebugGeminiControls: Boolean = false,
    debugGeminiConsent: Boolean = false,
    debugRelayTokenPresent: Boolean = false,
    onToggleDebugGeminiConsent: (Boolean) -> Unit = {}
) {
    val summary = state.auditSummary
    val panelShape = RoundedCornerShape(24.dp)
    val isRevB = state.designVariant == DesignVariant.REV_B_MITIGATED
    val variantAccent = if (isRevB) EmeraldBrightBorder else AmberBrightBorder
    var promptDraft by remember { mutableStateOf("") }

    val submitFreePrompt: (String) -> Unit = { candidate ->
        val trimmed = candidate.trim()
        if (trimmed.isNotEmpty()) {
            onRunPrompt(trimmed)
        }
    }

    val isLiveGemini = !isPlanning && state.lastExecutionMode == CopilotExecutionMode.LIVE_GEMINI
    val modeBadgeBg = when {
        isLiveGemini -> EmeraldPassColor
        state.lastExecutionMode == CopilotExecutionMode.OFFLINE_COMPUTED -> CyanSectionColor
        else -> OfflinePillColor
    }

    Column(
        modifier = Modifier
            .size(416.dp, 596.dp)
            .clip(panelShape)
            .backgroundMaterial(true, Material.Regular)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, panelShape)
            .padding(horizontal = 24.dp, vertical = 18.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Header with shrink-proof weight(1f) title + unclipped execution mode badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "SPATIALSPEC COPILOT",
                    color = PicoTheme.colorScheme.labelTertiary,
                    style = PicoTheme.typography.labelSmall,
                    maxLines = 1
                )
                Text(
                    text = "Spatial DSL & A/B Audit",
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(modeBadgeBg)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (isPlanning) "PLANNING…" else state.lastExecutionMode.badgeLabel,
                    color = Color.White,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }

        // Natural-Language Free-Form Prompt Bar (zero Material/Material3, pure BasicTextField + PicoTheme)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PicoTheme.colorScheme.fillSecondary)
                .border(1.dp, PicoTheme.colorScheme.dividerLine, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val inputShape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(inputShape)
                        .background(Color.White.copy(alpha = 0.78f))
                        .border(1.dp, CyanSectionColor.copy(alpha = 0.55f), inputShape)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (promptDraft.isEmpty()) {
                        Text(
                            text = "Ask Copilot (e.g. Slice Y 60% on LiDAR)...",
                            color = Color(0xFF475569),
                            style = PicoTheme.typography.bodyTiny,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = promptDraft,
                        onValueChange = { promptDraft = it },
                        singleLine = true,
                        textStyle = PicoTheme.typography.bodySmall.copy(
                            color = Color(0xFF0F172A)
                        ),
                        cursorBrush = SolidColor(CyanSectionColor),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = { submitFreePrompt(promptDraft) }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = { submitFreePrompt(promptDraft) },
                    enabled = promptDraft.isNotBlank() && !isPlanning,
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Ask", maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FreePromptSuggestions.forEach { (chipTitle, fullPrompt) ->
                    ToggleableChip(
                        label = {
                            Text(
                                text = chipTitle,
                                style = PicoTheme.typography.bodyTiny,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        isToggleOn = promptDraft == fullPrompt,
                        onClick = {
                            promptDraft = fullPrompt
                            submitFreePrompt(fullPrompt)
                        },
                        modifier = Modifier.weight(1f),
                        chipSize = ChipsDefaults.Small
                    )
                }
            }
        }

        // DEBUG-only, explicit, revocable Gemini relay consent (absent from release UI)
        if (showDebugGeminiControls) {
            DebugGeminiCard(
                debugGeminiConsent = debugGeminiConsent,
                debugRelayTokenPresent = debugRelayTokenPresent,
                onToggleDebugGeminiConsent = onToggleDebugGeminiConsent
            )
        }

        // Computed offline diagnosis confirmation card (rule-based, no mutation before confirmation)
        state.pendingProposal?.let { proposal ->
            val statusColor = when (proposal.status) {
                DiagnosisStatus.FEASIBLE -> EmeraldPassColor
                DiagnosisStatus.INFEASIBLE -> Color(0xFFB91C1C)
                DiagnosisStatus.CANDIDATE -> AmberWarnColor
            }
            val cardShape = RoundedCornerShape(14.dp)
            val avnPart = proposal.caseSpec?.parts?.firstOrNull { it.partId == PartId.AVIONICS_BAY }
            val optPart = proposal.caseSpec?.parts?.firstOrNull { it.partId == PartId.LIDAR_DOME }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(PicoTheme.colorScheme.fillSecondary)
                    .border(1.2.dp, statusColor.copy(alpha = 0.75f), cardShape)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Computed offline diagnosis (rule-based)",
                        color = PicoTheme.colorScheme.labelPrimary,
                        style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(statusColor)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = proposal.status.name,
                            color = Color.White,
                            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = "OFFLINE · COMPUTED · source=RULE_BASED_OFFLINE · provider=${proposal.providerId}",
                    color = CyanSectionColor,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = buildString {
                        append("Case ${proposal.caseId}")
                        if (avnPart != null && optPart != null) {
                            append(String.format(
                                Locale.US,
                                " · inputs AVN X=%.1f mm, OPT Y=%.1f mm",
                                avnPart.centerMeters.x * 1000f,
                                optPart.centerMeters.y * 1000f
                            ))
                        }
                        append(" · hash ${proposal.inputHash.take(16)}…")
                    },
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.bodyTiny
                )
                // Room-constrained plan first: scale/explode before -> after, max context, overrun in cm.
                proposal.roomPlan?.let { roomPlan ->
                    RoomPlanDiagnosisBanner(roomPlan)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (proposal.status == DiagnosisStatus.INFEASIBLE) {
                        Button(
                            onClick = { onAction(SpatialAction.DismissCopilotProposal) },
                            size = ButtonDefaults.Small
                        ) {
                            Text(text = "Close", maxLines = 1)
                        }
                    } else {
                        Button(
                            onClick = { onAction(SpatialAction.ConfirmCopilotProposal) },
                            size = ButtonDefaults.Small
                        ) {
                            Text(text = "Apply plan", maxLines = 1)
                        }
                        Button(
                            onClick = { onAction(SpatialAction.DismissCopilotProposal) },
                            size = ButtonDefaults.Small
                        ) {
                            Text(text = "Dismiss", maxLines = 1)
                        }
                    }
                    Text(
                        text = if (proposal.actions.isEmpty()) "No mutation proposed" else "Awaiting explicit confirmation",
                        color = PicoTheme.colorScheme.labelTertiary,
                        style = PicoTheme.typography.bodyTiny,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Findings table: rule | measured | required | margin | status
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("Rule", "Measured", "Required", "Margin", "Status").forEachIndexed { index, header ->
                        Text(
                            text = header,
                            color = PicoTheme.colorScheme.labelTertiary,
                            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.weight(if (index == 0) 0.9f else if (index == 3) 1.1f else 1.0f),
                            maxLines = 1
                        )
                    }
                }
                proposal.findings.forEach { finding ->
                    val rowColor = if (finding.status == ConstraintStatus.PASS) EmeraldBrightBorder else AmberBrightBorder
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = finding.ruleId,
                            color = rowColor,
                            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.weight(0.9f),
                            maxLines = 1
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f mm", finding.measuredGapMm),
                            color = PicoTheme.colorScheme.labelPrimary,
                            style = PicoTheme.typography.bodyTiny,
                            modifier = Modifier.weight(1.0f),
                            maxLines = 1
                        )
                        Text(
                            text = String.format(Locale.US, "%.2f mm", finding.requiredMm),
                            color = PicoTheme.colorScheme.labelPrimary,
                            style = PicoTheme.typography.bodyTiny,
                            modifier = Modifier.weight(1.0f),
                            maxLines = 1
                        )
                        Text(
                            text = finding.formattedMargin(),
                            color = rowColor,
                            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1.1f),
                            maxLines = 1
                        )
                        Text(
                            text = if (finding.status == ConstraintStatus.PASS) "PASS" else "WARN",
                            color = rowColor,
                            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.weight(1.0f),
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = "Formula: margin = signed AABB gap along axis × 1000 − requiredMm.",
                    color = PicoTheme.colorScheme.labelTertiary,
                    style = PicoTheme.typography.bodyTiny
                )
                if (proposal.status == DiagnosisStatus.INFEASIBLE) {
                    Text(
                        text = proposal.infeasibleReason ?: proposal.rationale,
                        color = Color(0xFFB91C1C),
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
                    )
                    val metricLine = proposal.infeasibleSummaryLine()
                    if (metricLine != null) {
                        Text(
                            text = metricLine,
                            color = PicoTheme.colorScheme.labelSecondary,
                            style = PicoTheme.typography.bodyTiny
                        )
                    } else if (proposal.roomPlan?.refused == true) {
                        Text(
                            text = "Room plan refused — no geometry change; adjust the plan or choose a larger table.",
                            color = PicoTheme.colorScheme.labelSecondary,
                            style = PicoTheme.typography.bodyTiny
                        )
                    }
                } else {
                    Text(
                        text = "Plan: " + proposal.actions.joinToString(" → ") { it.toDslString() },
                        color = PicoTheme.colorScheme.labelSecondary,
                        style = PicoTheme.typography.bodyTiny,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Rev A vs Rev B Comparison Switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PicoTheme.colorScheme.fillSecondary)
                .border(1.dp, variantAccent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToggleButton(
                    checked = !isRevB,
                    onCheckedChange = {
                        onAction(SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE))
                    },
                    modifier = Modifier.weight(1f),
                    size = ToggleButtonDefaults.Small
                ) {
                    Text(text = "Rev A · 2 Adv", maxLines = 1)
                }
                ToggleButton(
                    checked = isRevB,
                    onCheckedChange = {
                        onAction(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))
                    },
                    modifier = Modifier.weight(1f),
                    size = ToggleButtonDefaults.Small
                ) {
                    Text(text = "Rev B · 0 Adv", maxLines = 1)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${state.designVariant.shortCode} · ${summary.passingParts}/${summary.totalParts} PASS (${summary.warningParts} Adv)",
                    color = if (isRevB) EmeraldBrightBorder else AmberBrightBorder,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Button(
                    onClick = onExportSignOff,
                    modifier = Modifier.spatialHoverEffect(),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Export Sign-Off", maxLines = 1)
                }
            }
        }

        // Spatial DSL Overlay Toggles: Envelopes, 3D Pins, Section Cut
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ToggleButton(
                checked = state.showClearanceZones,
                onCheckedChange = { onAction(SpatialAction.ToggleClearanceZones) },
                modifier = Modifier.weight(1f),
                size = ToggleButtonDefaults.Small
            ) {
                Text(text = "Envelopes", maxLines = 1)
            }
            ToggleButton(
                checked = state.showMeasurementPins,
                onCheckedChange = { onAction(SpatialAction.ToggleMeasurementPins) },
                modifier = Modifier.weight(1f),
                size = ToggleButtonDefaults.Small
            ) {
                Text(text = "3D Pins (2)", maxLines = 1)
            }
            ToggleButton(
                checked = state.sectionCutEnabled,
                onCheckedChange = { onAction(SpatialAction.ToggleSectionCut) },
                modifier = Modifier.weight(1f),
                size = ToggleButtonDefaults.Small
            ) {
                Text(text = "Section Cut", maxLines = 1)
            }
        }

        // Cross-Section Axis & Depth Controls
        if (state.sectionCutEnabled) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(PicoTheme.colorScheme.fillSecondary)
                    .border(1.dp, CyanSectionColor.copy(alpha = 0.60f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionAxis.entries.forEach { axis ->
                        ToggleableChip(
                            label = {
                                Text(
                                    text = axis.shortLabel,
                                    style = PicoTheme.typography.labelSmall
                                )
                            },
                            isToggleOn = state.sectionAxis == axis,
                            onClick = { onAction(SpatialAction.SetSectionAxis(axis)) },
                            chipSize = ChipsDefaults.Small
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.formatSectionSummary(),
                        color = PicoTheme.colorScheme.labelSecondary,
                        style = PicoTheme.typography.bodyTiny,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${state.sectionPercent}%",
                        color = PicoTheme.colorScheme.labelPrimary,
                        style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
                Slider(
                    value = state.sectionDepth,
                    onValueChange = { onAction(SpatialAction.SetSectionDepth(it)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    valueRange = 0f..1f
                )
            }
        }

        // Continuous Separation Stroke Slider
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Separation Stroke",
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.labelSmall
                )
                Text(
                    text = "${state.explodePercent}%",
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
            Slider(
                value = state.explodeFactor,
                onValueChange = { onAction(SpatialAction.SetExplodeFactor(it)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                valueRange = 0f..1f
            )
        }

        HorizontalDivider(modifier = Modifier.fillMaxWidth())

        // Rule-based computed diagnosis cases (offline, no key)
        Text(
            text = "COMPUTED DIAGNOSIS CASES (OFFLINE RULE-BASED)",
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.labelSmall
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(
                onClick = { submitFreePrompt("diagnose case ALPHA") },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) {
                Text(text = "ALPHA", maxLines = 1)
            }
            Button(
                onClick = { submitFreePrompt("diagnose case BETA") },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) {
                Text(text = "BETA", maxLines = 1)
            }
            Button(
                onClick = { submitFreePrompt("diagnose case ALPHA target +5 mm") },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) {
                Text(text = "+5 mm TEST", maxLines = 1)
            }
        }
        // 1 mm manual case adjustment (novel geometry + adjustable threshold)
        val stepBaseSpec = state.pendingProposal?.caseSpec
            ?: state.activeGeometryCase
            ?: OfflineGeometryCases.ALPHA
        val avnXMm = stepBaseSpec.parts.firstOrNull { it.partId == PartId.AVIONICS_BAY }
            ?.centerMeters?.x?.times(1000f) ?: -140f
        val optYMm = stepBaseSpec.parts.firstOrNull { it.partId == PartId.LIDAR_DOME }
            ?.centerMeters?.y?.times(1000f) ?: 155f
        val r1ReqMm = stepBaseSpec.rules.firstOrNull { it.id == "R1" }?.requiredMm ?: 30f
        val r2ReqMm = stepBaseSpec.rules.firstOrNull { it.id == "R2" }?.requiredMm ?: 25f
        val buildCasePrompt: (Float, Float, Float, Float) -> String = { avn, opt, r1, r2 ->
            String.format(
                Locale.US,
                "diagnose case CUSTOM avn_dx_mm=%.1f opt_y_mm=%.1f required_r1_mm=%.1f required_r2_mm=%.1f",
                avn,
                opt,
                r1,
                r2
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Button(
                onClick = { submitFreePrompt(buildCasePrompt(avnXMm - 1f, optYMm, r1ReqMm, r2ReqMm)) },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) { Text(text = "AVN −1", maxLines = 1) }
            Button(
                onClick = { submitFreePrompt(buildCasePrompt(avnXMm + 1f, optYMm, r1ReqMm, r2ReqMm)) },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) { Text(text = "AVN +1", maxLines = 1) }
            Button(
                onClick = { submitFreePrompt(buildCasePrompt(avnXMm, optYMm - 1f, r1ReqMm, r2ReqMm)) },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) { Text(text = "OPT −1", maxLines = 1) }
            Button(
                onClick = { submitFreePrompt(buildCasePrompt(avnXMm, optYMm + 1f, r1ReqMm, r2ReqMm)) },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) { Text(text = "OPT +1", maxLines = 1) }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Button(
                onClick = { submitFreePrompt(buildCasePrompt(avnXMm, optYMm, r1ReqMm - 1f, r2ReqMm)) },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) { Text(text = "R1 −1", maxLines = 1) }
            Button(
                onClick = { submitFreePrompt(buildCasePrompt(avnXMm, optYMm, r1ReqMm + 1f, r2ReqMm)) },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) { Text(text = "R1 +1", maxLines = 1) }
            Button(
                onClick = { submitFreePrompt(buildCasePrompt(avnXMm, optYMm, r1ReqMm, r2ReqMm - 1f)) },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) { Text(text = "R2 −1", maxLines = 1) }
            Button(
                onClick = { submitFreePrompt(buildCasePrompt(avnXMm, optYMm, r1ReqMm, r2ReqMm + 1f)) },
                enabled = !isPlanning,
                modifier = Modifier.weight(1f),
                size = ButtonDefaults.Small
            ) { Text(text = "R2 +1", maxLines = 1) }
        }
        Text(
            text = "1 mm case steps (avionics/optics position or rule threshold) recompute findings; Apply still required.",
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny
        )

        HorizontalDivider(modifier = Modifier.fillMaxWidth())

        // 5 Offline Deterministic Natural-Language Copilot Scenarios
        Text(
            text = "QUICK COPILOT SCENARIOS (${scenarios.size})",
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.labelSmall
        )

        scenarios.forEach { scenario ->
            val isLastExecuted = state.intentLog.firstOrNull()?.scenarioId == scenario.id
            ScenarioPromptRow(
                scenario = scenario,
                isHighlighted = isLastExecuted,
                onClick = { onRunScenario(scenario.id) }
            )
        }

        HorizontalDivider(modifier = Modifier.fillMaxWidth())

        // Active Copilot Diagnostic Summary
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PicoTheme.colorScheme.fillSecondary)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = state.copilotHeadline,
                color = PicoTheme.colorScheme.labelPrimary,
                style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            )
            Text(
                text = state.copilotAdvisory,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodyTiny
            )
        }

        // Structured Intent & DSL Execution Journal
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "STRUCTURED INTENT & DSL LOG (${state.intentLog.size} · #${state.revision})",
                color = PicoTheme.colorScheme.labelTertiary,
                style = PicoTheme.typography.labelSmall
            )
            if (state.intentLog.isEmpty()) {
                state.recentActions.take(2).forEach { entry ->
                    TelemetryBulletRow(entry)
                }
            } else {
                state.intentLog.take(3).forEach { entry ->
                    IntentLogCard(entry = entry)
                }
            }
        }
    }
}

@Composable
fun GazeAndSurfaceControlBar(
    state: SpatialSpecState,
    onAction: (SpatialAction) -> Unit,
    onRequestScenePermission: () -> Unit = {},
    onScanSurface: () -> Unit = {}
) {
    val focused = state.focusedPart
    val isHoverActive = state.hoveredPartId != null
    val barShape = RoundedCornerShape(22.dp)
    val surfacePillColor = when {
        state.isNativeSurfaceDetected && state.isSurfaceLocked -> EmeraldPassColor
        state.isNativeSurfaceDetected -> AmberWarnColor
        state.surfaceDiscoveryState == com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState.TABLE_LOST ->
            AmberWarnColor
        state.surfacePlacementMode == SurfacePlacementMode.REFERENCE_FALLBACK -> CyanSectionColor
        else -> OfflinePillColor
    }
    val borderAccent = when {
        isHoverActive -> GazeFocusAccentColor.copy(alpha = 0.80f)
        state.isSurfaceLocked -> CyanSectionColor.copy(alpha = 0.78f)
        else -> PicoTheme.colorScheme.dividerLine
    }
    val alertText = state.tableFitRefusalMessage
        ?.let { "TABLE FIT REFUSED · ${shortTableFitAlert(it)}" }
        ?: state.surfaceGuidanceText

    Column(
        modifier = Modifier
            .size(636.dp, if (alertText != null) 126.dp else 96.dp)
            .clip(barShape)
            .backgroundMaterial(true, Material.Thick)
            .border(1.2.dp, borderAccent, barShape)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(if (isHoverActive) GazeFocusAccentColor else CyanSectionColor)
                )
                Text(
                    text = if (isHoverActive) {
                        "GAZE / FOCUS · ${focused.code} (${focused.shortLabel})"
                    } else {
                        "FOCUS · ${focused.code} (${focused.shortLabel})"
                    },
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isHoverActive) GazeFocusAccentColor else OfflinePillColor)
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = state.lastInputModality.badgeLabel,
                        color = Color.White,
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(PicoTheme.colorScheme.fillSecondary)
                        .border(1.dp, PicoTheme.colorScheme.dividerLine, RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "SCALE ${state.formattedScale} · ${state.turntableYawDeg.roundToInt()}°/${state.turntablePitchDeg.roundToInt()}°",
                        color = PicoTheme.colorScheme.labelPrimary,
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(surfacePillColor)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = state.surfaceBadgeLabel,
                        color = Color.White,
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.surfaceSimulatedNotice != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(AmberWarnColor)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "SIMULATED",
                            color = Color.White,
                            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
                if (!state.surfaceViewerPoseAvailable) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFFB91C1C))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "POSE MISSING",
                            color = Color.White,
                            style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        alertText?.let { guidance ->
            Text(
                text = guidance,
                color = AmberBrightBorder,
                style = PicoTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    onAction(
                        SpatialAction.ScaleAssemblyBy(
                            multiplier = 0.88f,
                            modality = SpatialInputModality.PANEL_UI
                        )
                    )
                },
                modifier = Modifier.spatialHoverEffect(),
                size = ButtonDefaults.Small
            ) {
                Text(text = "Scale -", maxLines = 1)
            }
            Button(
                onClick = { onAction(SpatialAction.SetAssemblyScale(1.00f)) },
                modifier = Modifier.spatialHoverEffect(),
                size = ButtonDefaults.Small
            ) {
                Text(text = "1.00x", maxLines = 1)
            }
            Button(
                onClick = {
                    onAction(
                        SpatialAction.ScaleAssemblyBy(
                            multiplier = 1.14f,
                            modality = SpatialInputModality.PANEL_UI
                        )
                    )
                },
                modifier = Modifier.spatialHoverEffect(),
                size = ButtonDefaults.Small
            ) {
                Text(text = "Scale +", maxLines = 1)
            }

            ToggleButton(
                checked = state.isSurfaceLocked,
                onCheckedChange = {
                    if (state.isSurfaceLocked) {
                        onAction(SpatialAction.FloatInStage)
                    } else {
                        onScanSurface()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .spatialHoverEffect(),
                size = ToggleButtonDefaults.Small
            ) {
                Text(
                    text = if (state.isSurfaceLocked) "Float Stage" else "Snap Surface",
                    maxLines = 1
                )
            }

            if (state.isSurfaceLocked) {
                ToggleableChip(
                    label = {
                        Text(
                            text = if (state.spatialDragMode == SpatialDragMode.SURFACE_SLIDE) {
                                "Drag: Slide XZ"
                            } else {
                                "Drag: Orbit 3D"
                            },
                            style = PicoTheme.typography.bodyTiny,
                            maxLines = 1
                        )
                    },
                    isToggleOn = state.spatialDragMode == SpatialDragMode.SURFACE_SLIDE,
                    onClick = {
                        val nextMode = if (state.spatialDragMode == SpatialDragMode.SURFACE_SLIDE) {
                            SpatialDragMode.ORBIT_3D
                        } else {
                            SpatialDragMode.SURFACE_SLIDE
                        }
                        onAction(SpatialAction.SetSpatialDragMode(nextMode))
                    },
                    modifier = Modifier.spatialHoverEffect(),
                    chipSize = ChipsDefaults.Small
                )
                Button(
                    onClick = { onAction(SpatialAction.SetSurfaceOffset(0f, 0f)) },
                    modifier = Modifier.spatialHoverEffect(),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Snap (0,0)", maxLines = 1)
                }
            } else {
                val permissionGranted = state.surfacePermissionState == SurfacePermissionState.GRANTED ||
                    state.surfaceCapabilities?.hasSpatialDataPermission == true
                if (!permissionGranted) {
                    Button(
                        onClick = onRequestScenePermission,
                        modifier = Modifier.spatialHoverEffect(),
                        size = ButtonDefaults.Small
                    ) {
                        Text(text = "Grant Scene Data", maxLines = 1)
                    }
                } else {
                    Button(
                        onClick = {
                            onAction(
                                SpatialAction.ManipulateOrbit(
                                    deltaYawDeg = 0f,
                                    deltaPitchDeg = -8f,
                                    modality = SpatialInputModality.PANEL_UI
                                )
                            )
                        },
                        modifier = Modifier.spatialHoverEffect(),
                        size = ButtonDefaults.Small
                    ) {
                        Text(text = "Tilt -8°", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            onAction(
                                SpatialAction.ManipulateOrbit(
                                    deltaYawDeg = 0f,
                                    deltaPitchDeg = 8f,
                                    modality = SpatialInputModality.PANEL_UI
                                )
                            )
                        },
                        modifier = Modifier.spatialHoverEffect(),
                        size = ButtonDefaults.Small
                    ) {
                        Text(text = "Tilt +8°", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun MeasurementPinCalloutCard(
    pin: MeasurementPinSpec,
    onSelectPart: () -> Unit
) {
    val isWarning = pin.status == ConstraintStatus.WARNING
    val accent = if (isWarning) AmberBrightBorder else EmeraldBrightBorder
    val pillFill = if (isWarning) AmberWarnColor else EmeraldPassColor
    val cardShape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .size(224.dp, 68.dp)
            .clip(cardShape)
            .backgroundMaterial(true, Material.Thick)
            .border(1.5.dp, accent, cardShape)
            .spatialHoverEffect()
            .clickable { onSelectPart() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${pin.partCode} · ${pin.partShortLabel}",
                color = PicoTheme.colorScheme.labelPrimary,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(pillFill)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = pin.formattedMargin,
                    color = Color.White,
                    style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }
        Text(
            text = "${pin.constraintLabel} (${pin.measuredMm}/${pin.requiredMm} mm)",
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.bodyTiny,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ScenarioPromptRow(
    scenario: CopilotScenarioPrompt,
    isHighlighted: Boolean,
    onClick: () -> Unit
) {
    val rowShape = RoundedCornerShape(12.dp)
    val borderColor = if (isHighlighted) {
        PicoTheme.colorScheme.interaction
    } else {
        PicoTheme.colorScheme.dividerLine
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, borderColor, rowShape)
            .spatialHoverEffect()
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = scenario.shortTitle,
                color = PicoTheme.colorScheme.labelPrimary,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isHighlighted) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "ACTIVE",
                    color = PicoTheme.colorScheme.interaction,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
        Text(
            text = "\"${scenario.naturalLanguagePrompt}\"",
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun IntentLogCard(entry: CopilotIntentLogEntry) {
    val isClean = entry.resultingAdvisories == 0
    val accent = if (isClean) EmeraldBrightBorder else AmberBrightBorder
    val shape = RoundedCornerShape(10.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, accent.copy(alpha = 0.50f), shape)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "#${entry.sequence} ${entry.intentId} · ${entry.executionMode.badgeLabel}",
                color = PicoTheme.colorScheme.labelPrimary,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "${entry.resultingAdvisories} ADV",
                color = accent,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold)
            )
        }
        Text(
            text = entry.dslSummary,
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (entry.source == "RULE_BASED_OFFLINE" || entry.caseId != null) {
            Text(
                text = "source=${entry.source} · case=${entry.caseId ?: "n/a"} · " +
                    "decision=${entry.decision} · hash=${entry.inputHash?.take(8) ?: "n/a"}",
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        entry.findingsSummary?.let { summary ->
            Text(
                text = summary,
                color = PicoTheme.colorScheme.labelTertiary,
                style = PicoTheme.typography.bodyTiny,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TelemetryBulletRow(entry: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(PicoTheme.colorScheme.interaction)
        )
        Text(
            text = entry,
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.bodyTiny,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpecMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodySmall
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            color = PicoTheme.colorScheme.labelPrimary,
            style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ConstraintCard(constraint: PartConstraint) {
    val isWarning = constraint.status == ConstraintStatus.WARNING
    val accent = if (isWarning) AmberWarnColor else EmeraldPassColor

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${constraint.id} · ${constraint.label}",
                color = PicoTheme.colorScheme.labelPrimary,
                style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = constraint.formattedMargin(),
                color = accent,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
        }
        Text(
            text = "Measured ${constraint.measuredMm} mm  |  Required >= ${constraint.requiredMm} mm",
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.bodyTiny
        )
        Text(
            text = constraint.note,
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny
        )
    }
}

@Composable
private fun StatusPill(text: String, status: ConstraintStatus) {
    val fill: Color = when (status) {
        ConstraintStatus.PASS -> EmeraldPassColor
        ConstraintStatus.WARNING -> AmberWarnColor
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(fill)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            color = Color.White,
            style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1
        )
    }
}
