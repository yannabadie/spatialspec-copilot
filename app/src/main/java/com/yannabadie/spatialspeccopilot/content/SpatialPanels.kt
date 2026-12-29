package com.yannabadie.spatialspeccopilot.content

import android.os.SystemClock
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.ChipsDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.LocalDisableAlpha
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
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.takesSentences
import com.yannabadie.spatialspeccopilot.model.ActiveLayoutPolicy
import com.yannabadie.spatialspeccopilot.model.AvionicsGrabPolicy
import com.yannabadie.spatialspeccopilot.model.aiLogSource
import com.yannabadie.spatialspeccopilot.model.CopilotExecutionMode
import com.yannabadie.spatialspeccopilot.model.CopilotIntentLogEntry
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.DiagnosisStatus
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffBrief
import com.yannabadie.spatialspeccopilot.model.GapNames
import com.yannabadie.spatialspeccopilot.model.GeometryDiagnosisEngineConstants
import com.yannabadie.spatialspeccopilot.model.LookDownGuidePolicy
import com.yannabadie.spatialspeccopilot.model.infeasibleSummaryLine
import com.yannabadie.spatialspeccopilot.model.MeasurementPinSpec
import com.yannabadie.spatialspeccopilot.model.PartConstraint
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.RoomPlanSummary
import com.yannabadie.spatialspeccopilot.model.RoomPlanContourTone
import com.yannabadie.spatialspeccopilot.model.contourTone
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SectionPartState
import com.yannabadie.spatialspeccopilot.model.SceneGapLine
import com.yannabadie.spatialspeccopilot.model.SceneSignLayout
import com.yannabadie.spatialspeccopilot.model.SceneVerdict
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecCatalog
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.SpatialDragMode
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val EmeraldPassColor = Color(0xFF047857)
private val EmeraldBrightBorder = Color(0xFF10B981)
private val AmberWarnColor = Color(0xFFB45309)
private val GapShortColor = Color(0xFF5F1D08)
private val AmberBrightBorder = Color(0xFFF59E0B)
private val CyanSectionColor = Color(0xFF0891B2)
private val GazeFocusAccentColor = Color(0xFF7C3AED)
private val OfflinePillColor = Color(0xFF334155)

private val FreePromptSuggestions: List<Pair<String, String>> = listOf(
    "Slice Y 60%" to "Slice along Y axis at 60% with 3D pins on LiDAR",
    "Explode 80%" to "Explode assembly to 80% and inspect berthing collar",
    "Verify Rev B" to "Simulate Rev B mitigated geometry at 40% explode with envelopes and 3D pins"
)

/** Why the last change was refused, as short as the inspector needs it. */
internal fun shortTableFitRefusal(message: String): String =
    refusalWithoutAnOverrun(message) ?: "${overrunIn(message)} — reduce scale/explode"

/** The same for the bar under the module. */
internal fun shortTableFitAlert(message: String): String = refusalWithoutAnOverrun(message) ?: overrunIn(message)

private fun refusalWithoutAnOverrun(message: String): String? = message.take(140).takeIf {
    listOf("isolation", "locked", "computed plan", "proposition", "slide refused").any { it in message.lowercase() }
}

/** The largest overrun that a refusal gives, in metres, or only the edge when each one is under a centimetre. */
private fun overrunIn(message: String): String =
    listOf(Regex("overrun \\+([0-9.]+) m"), Regex("by \\+([0-9.]+) m X"), Regex("/ \\+([0-9.]+) m Z"))
        .mapNotNull { it.find(message)?.groupValues?.get(1)?.toFloatOrNull() }.maxOrNull()
        ?.let(TableFitPlanner::pastTheUsableEdge) ?: TableFitPlanner.PAST_THE_USABLE_EDGE

/**
 * What stands on the table sticks out of it although nobody asked for anything, as right after the module is placed: the table is too
 * small, and nothing was refused. Null when the view fits, and after a refused change, which gives its own reason.
 */
internal fun tooBigForThisTable(state: SpatialSpecState): String? {
    val fit = state.tableFit?.takeUnless { it.fits } ?: return null
    if (state.tableFitRefusalMessage != null && state.tableFitRefusalMessage != SpatialSpecReducer.SEATED_VIEW_OVERFLOW_MESSAGE) return null
    val shown = if (state.isolatedPartIds.isEmpty()) "The module" else "This view"
    return String.format(Locale.US, "%s is too big for this %.2f × %.2f m table", shown, fit.tableWidthMeters, fit.tableDepthMeters)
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
                stepDetail = "See the gaps inside",
                modifier = Modifier.weight(1f)
            )
            OnboardingStepTile(
                stepTitle = "4 · Ask Copilot or Rev B",
                stepDetail = "Fix the two gaps",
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
            val modeTag = when (roomPlan.viewMode) {
                com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode.SECTION -> " · SECTION CUT"
                com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode.ISOLATE -> " · ISOLATE"
                com.yannabadie.spatialspeccopilot.model.RoomPlanViewMode.NORMAL -> ""
            }
            val tableLabel = String.format(
                Locale.US,
                "ROOM-CONSTRAINED PLAN%s · TABLE %.2f × %.2f m%s",
                modeTag,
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
                            text = "PAST USABLE EDGE",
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
            Text(
                text = roomPlan.summaryLine,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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

internal fun sceneToneFill(tone: SceneVerdictTone): Color = when (tone) {
    SceneVerdictTone.GREEN -> EmeraldPassColor
    SceneVerdictTone.AMBER -> AmberWarnColor
    SceneVerdictTone.RED -> Color(0xFFB91C1C)
    SceneVerdictTone.NEUTRAL -> OfflinePillColor
}

/** Green once the clearance is met. A short one is darker than the amber sign it is written on. */
internal fun sceneGapFill(gap: SceneGapLine): Color = if (gap.ok) EmeraldPassColor else GapShortColor

@Composable
fun SceneVerdict3DPanel(verdict: SceneVerdict) {
    val fill = sceneToneFill(verdict.tone)
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier = Modifier.size(SceneSignLayout.WIDTH_DP.dp, SceneSignLayout.PANEL_HEIGHT_DP.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .size(SceneSignLayout.WIDTH_DP.dp, SceneSignLayout.heightDp(verdict).dp)
                .clip(shape)
                .background(fill)
                .border(2.dp, Color.White.copy(alpha = 0.88f), shape)
                .padding(horizontal = SceneSignLayout.SIDE_PADDING_DP.dp, vertical = SceneSignLayout.EDGE_PADDING_DP.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = verdict.primary,
                color = Color.White,
                style = PicoTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = SceneSignLayout.titleSp(verdict).sp,
                    lineHeight = SceneSignLayout.titleLineSp(verdict).sp
                ),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            verdict.secondary?.let { secondary ->
                Spacer(modifier = Modifier.height(SceneSignLayout.SOURCE_SPACE_DP.dp))
                Text(
                    text = secondary,
                    color = Color.White.copy(alpha = 0.94f),
                    style = PicoTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = SceneSignLayout.SOURCE_SP.sp,
                        lineHeight = 25.sp
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            verdict.gaps.forEach { gap ->
                Spacer(modifier = Modifier.height(SceneSignLayout.GAP_SPACE_DP.dp))
                Text(
                    text = gap.text,
                    color = Color.White,
                    style = PicoTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = SceneSignLayout.GAP_SP.sp,
                        lineHeight = 28.sp
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(sceneGapFill(gap))
                )
            }
        }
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

    Column(
        modifier = Modifier
            .size(660.dp, 196.dp)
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
                        .background(modeFill)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = brief.copilotModeOnScreen,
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

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(statusFill)
                .padding(bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = brief.partsOnScreen,
                color = Color.White,
                style = PicoTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    lineHeight = 37.sp
                ),
                maxLines = 1
            )
            Text(
                text = ActiveLayoutPolicy.CHECKED_GAPS,
                color = Color.White,
                style = PicoTheme.typography.labelMedium,
                maxLines = 1
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SignOffMetricTile(
                title = "Clearance Margin Delta",
                detail = brief.activeMarginSummary,
                detailColor = if (brief.signOffReady) EmeraldPassColor else AmberWarnColor,
                modifier = Modifier.weight(1.90f)
            )
            SignOffMetricTile(
                title = "Active · ${brief.spatialState.explodePercent}% · ${brief.spatialState.surfaceMode.shortLabel}",
                detail = brief.activeLayoutLabel,
                detailColor = PicoTheme.colorScheme.labelPrimary,
                modifier = Modifier.weight(1.00f)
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
            style = PicoTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 19.sp
            ),
            maxLines = 2,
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
                    text = ActiveLayoutPolicy.gapsRight(summary.passingParts, summary.totalParts),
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
                label = GapNames.title(GapNames.CABLE),
                gapMm = live.avnCore.measuredGapMm,
                marginMm = live.avnCore.marginMm,
                requiredMm = live.avnCore.requiredMm,
                status = live.avnCore.status
            )
            CompactClearanceLine(
                label = GapNames.title(GapNames.LIDAR),
                gapMm = live.optAvn.measuredGapMm,
                marginMm = live.optAvn.marginMm,
                requiredMm = live.optAvn.requiredMm,
                status = live.optAvn.status
            )
            val fit = state.tableFit
            val tooBig = tooBigForThisTable(state)
            val refusal = state.tableFitRefusalMessage.takeIf { tooBig == null }
            val surfaceLine = tooBig
                ?: refusal?.let { "REFUSED · ${shortTableFitRefusal(it)}" }
                ?: state.surfaceGuidanceText
                ?: if (state.isNativeSurfaceDetected && !state.isSurfaceLocked) {
                    "TABLE READY — tap Snap Surface to seat"
                } else null
                ?: when {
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
                else -> state.surfaceBadgeLabel
            }
            Text(
                text = surfaceLine,
                color = if (tooBig != null || refusal != null || state.surfaceGuidanceText != null ||
                    (state.isNativeSurfaceDetected && !state.isSurfaceLocked)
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
                    text = "HEAD POSITION UNKNOWN · 2.5 m limit off",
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
            SpecMetricRow("Head Position", "UNKNOWN · 2.5 m limit off")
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
                    Text(text = snapButtonLabel(state), maxLines = 1)
                }
                Button(
                    onClick = onRescanSurface,
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Rescan", maxLines = 1)
                }
            }
            if (state.tablesToPinch.size > 1) {
                Text(
                    text = "${state.tablesToPinch.size} TABLE candidates · pinch a ring",
                    color = CyanSectionColor,
                    style = PicoTheme.typography.bodyTiny,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val aboutTheTable = tableLines(state)
        SpecMetricRow("Scene Surface", aboutTheTable.found)
        state.surfaceCapabilities?.let { caps ->
            SpecMetricRow(
                "Scene Probe",
                "${caps.probeConfig} · perm=${if (caps.hasSpatialDataPermission) "GRANTED" else "DENIED"} · " +
                    "planes=${caps.detectedNativePlanes} meshes=${caps.detectedNativeMeshes} · " +
                    "tables=${caps.tableAnchorsDetected} floors=${caps.floorAnchorsDetected} " +
                    "other=${caps.otherAnchorsDetected} · runtime=${caps.runtimeSpatialVersion}"
            )
        }
        aboutTheTable.limit?.let { limitMessage ->
            Text(
                text = limitMessage,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodyTiny,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        state.surfaceLowTableHint?.let { hint ->
            Text(
                text = hint,
                color = CyanSectionColor,
                style = PicoTheme.typography.bodyTiny,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        aboutTheTable.reason?.let { reason ->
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
                    "TOO SMALL for this view"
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
        SpecMetricRow(GapNames.title(GapNames.CABLE), liveClearances.avnCore.formattedMarch())
        SpecMetricRow(GapNames.title(GapNames.LIDAR), liveClearances.optAvn.formattedMarch())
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
    }
}

/** The button beside `Rescan` in `Details`: it searches only when no table is known. */
internal fun snapButtonLabel(state: SpatialSpecState): String = if (state.knowsATable) "Snap Surface" else "Scan & Snap"

/** What `Details` says of the table: what was [found], why the module does not stand on it, and the [reason] the search gave. */
internal data class TableLines(val found: String, val limit: String?, val reason: String?)

internal fun tableLines(state: SpatialSpecState): TableLines {
    val table = state.detectedSurface
    val tooFar = state.surfaceFarTable?.let(state::isTooFar) ?: false
    val permissionGranted = state.surfacePermissionState == SurfacePermissionState.GRANTED ||
        state.surfaceCapabilities?.hasSpatialDataPermission == true
    val found = when {
        state.isNativeSurfaceDetected -> String.format(
            Locale.US,
            "%s · %s · %s · center=(%.2f,%.2f) · UUID %s",
            table.source.name, table.methodLabel, table.formatDimensions(), table.centerXMeters, table.centerZMeters, table.shortAnchorUuid
        )
        state.surfaceFarTable != null -> if (tooFar) "Table found · too far" else "Table found · not seated yet"
        else -> "Reference only · not detected"
    }
    val limit = when {
        state.isNativeSurfaceDetected -> null
        !permissionGranted -> "Scene permission not granted — no native surface access. Reference tabletop only."
        state.surfaceDiscoveryState == SurfaceDiscoveryState.TABLE_TOO_FAR -> when {
            !state.surfaceViewerPoseAvailable -> "The module still floats, and the headset does not know where you are: press Snap Surface to put it on this table."
            tooFar -> "TABLE detected too far (>2.5 m): the module keeps floating. Follow the arrow on the floor; it seats when you come near."
            else -> "The module still floats. Come a little closer and it seats by itself, or press Snap Surface."
        }
        state.surfaceDiscoveryState == SurfaceDiscoveryState.FLOOR_ONLY ->
            "Only FLOOR anchors found; FLOOR is not accepted as a table. Reference tabletop kept."
        state.surfaceDiscoveryState == SurfaceDiscoveryState.OTHER_LABELS ->
            "No TABLE semantic label found (other labels only). Reference tabletop kept."
        state.surfaceCapabilities != null ->
            "Reference tabletop only — runtime supplied no scene surface " +
                "(planes=${state.surfaceCapabilities.detectedNativePlanes}, meshes=${state.surfaceCapabilities.detectedNativeMeshes}, permission=granted)."
        else -> "Reference tabletop only — scene probe pending."
    }
    // The search wrote its reason once, with the distance of that moment: the lines above say it as it is now.
    return TableLines(found, limit, state.surfaceFallbackReason.takeIf { state.surfaceFarTable == null })
}

internal fun pinsButton(state: SpatialSpecState): String = "3D Pins (${state.pinsInThisView.size})"

/** What was measured, on the card of an offline diagnosis. A solved case names the places it moves the parts to: they are what is approved. */
internal fun computedCaseLine(proposal: DiagnosisProposal): String {
    val name = if (proposal.caseId == GeometryDiagnosisEngineConstants.LAYOUT_CASE_ID) "This layout" else "Case ${proposal.caseId}"
    val places = proposal.caseSpec?.let { plan ->
        String.format(
            Locale.US,
            " · %s AVN X=%.1f mm, OPT Y=%.1f mm",
            if (proposal.status == DiagnosisStatus.FEASIBLE) "plan" else "inputs",
            plan.part(PartId.AVIONICS_BAY).centerMeters.x * 1000f,
            plan.part(PartId.LIDAR_DOME).centerMeters.y * 1000f
        )
    }.orEmpty()
    return "$name$places · hash ${proposal.inputHash.take(16)}…"
}

/** The one-line field shows about [visible] characters. A longer request is written out under it, so that it can be read. */
internal fun wholeRequest(draft: String, visible: Int = 34): String? = draft.trim().takeIf { it.length > visible }?.let { "“$it”" }

@Composable
fun CopilotPanel(
    state: SpatialSpecState,
    scenarios: List<CopilotScenarioPrompt>,
    onAction: (SpatialAction) -> Unit,
    onRunScenario: (CopilotScenarioId) -> Unit,
    onRunPrompt: (String) -> Unit,
    isPlanning: Boolean = false,
    onExportSignOff: () -> Unit = { onAction(SpatialAction.RequestSignOffExport) },
    aiState: AiCardState = AiCardState(),
    onAiEvent: (AiCardEvent) -> Unit = {},
    promptDraft: String = "",
    onPromptDraft: (String) -> Unit = {}
) {
    val summary = state.auditSummary
    val panelShape = RoundedCornerShape(24.dp)
    val isRevB = state.designVariant == DesignVariant.REV_B_MITIGATED
    val resultAccent = if (summary.warningParts == 0) EmeraldBrightBorder else AmberBrightBorder
    val isAiWaiting = aiState.session.phase == AiPhase.WAITING
    val takesSentence = aiState.session.takesSentences(isPlanning)
    val field = AiCardText.promptField(aiState.session.phase)
    val readiness = AiCardText.askReadiness(state, aiState.session, promptDraft, isPlanning, aiState.liveAvailable)

    val submitFreePrompt: (String) -> Unit = { candidate ->
        val trimmed = candidate.trim()
        if (trimmed.isNotEmpty() && takesSentence) {
            onRunPrompt(trimmed)
        }
    }

    val aiSourceBadge = AiCardText.sourceBadge(state)
    val isLiveGemini = !isPlanning && (
        isAiWaiting ||
            aiSourceBadge?.startsWith("LIVE") == true ||
            state.lastExecutionMode == CopilotExecutionMode.LIVE_GEMINI
        )
    val badgeText = AiCardText.modeBadge(aiState.session, aiSourceBadge, isPlanning, state)
    val modeBadgeBg = when {
        badgeText == AiCardText.unavailableBadge(aiState.session) -> OfflinePillColor
        isAiWaiting || aiSourceBadge?.startsWith("LIVE") == true || isLiveGemini -> EmeraldPassColor
        aiSourceBadge != null -> CyanSectionColor
        badgeText == CopilotExecutionMode.OFFLINE_COMPUTED.badgeLabel -> CyanSectionColor
        else -> OfflinePillColor
    }

    Column(
        modifier = Modifier
            .size(416.dp, 720.dp)
            .clip(panelShape)
            .backgroundMaterial(true, Material.Regular)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, panelShape)
            .padding(horizontal = 24.dp, vertical = 18.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        ToolsSwitch(on = true) { onAction(SpatialAction.SetEngineerTools(it)) }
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
                    text = "Ask, compare, sign off",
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
                    text = badgeText,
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
                            text = field.hint,
                            color = Color(0xFF475569),
                            style = PicoTheme.typography.bodyTiny,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = promptDraft,
                        onValueChange = onPromptDraft,
                        singleLine = true,
                        textStyle = PicoTheme.typography.bodySmall.copy(
                            color = Color(0xFF0F172A)
                        ),
                        cursorBrush = SolidColor(CyanSectionColor),
                        keyboardOptions = KeyboardOptions(imeAction = if (field.keyboardSends) ImeAction.Send else ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onSend = { submitFreePrompt(promptDraft) }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = {
                        if (field.asksGemini) {
                            readiness.requestJson?.let { onAiEvent(AiCardEvent.AskPressed(it, SystemClock.elapsedRealtime())) }
                        } else {
                            submitFreePrompt(promptDraft)
                        }
                    },
                    enabled = AiCardText.fieldButtonIsActive(aiState.session, promptDraft, isPlanning, readiness),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = field.button, maxLines = 1)
                }
            }
            wholeRequest(promptDraft, field.visibleCharacters)?.let { request ->
                Text(
                    text = request,
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }

        AiCopilotCard(
            state = state,
            draft = promptDraft,
            readiness = readiness,
            aiState = aiState,
            onAiEvent = onAiEvent
        )

        // Computed offline diagnosis confirmation card (rule-based, no mutation before confirmation)
        state.pendingProposal?.let { proposal ->
            if (proposal.ai != null) {
                AiProposalCard(
                    proposal = proposal,
                    state = state,
                    aiState = aiState,
                    onAiEvent = onAiEvent
                )
                return@let
            }
            val statusColor = when (proposal.status) {
                DiagnosisStatus.FEASIBLE -> EmeraldPassColor
                DiagnosisStatus.INFEASIBLE -> Color(0xFFB91C1C)
                DiagnosisStatus.CANDIDATE -> AmberWarnColor
            }
            val ai = proposal.ai
            val provenanceBadge = ai?.source?.badge ?: "OFFLINE · COMPUTED"
            val provenanceSource = aiLogSource(ai).source
            val cardShape = RoundedCornerShape(14.dp)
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
                        text = if (ai != null) {
                            "Gemini proposal (checked on device)"
                        } else {
                            "Computed offline diagnosis (rule-based)"
                        },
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
                    text = "$provenanceBadge · source=$provenanceSource · provider=${proposal.providerId}",
                    color = CyanSectionColor,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    text = computedCaseLine(proposal),
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.bodyTiny
                )
                // Room-constrained plan first: scale/explode before -> after, max context, overrun in cm.
                state.proposedRoomPlan?.let { roomPlan ->
                    RoomPlanDiagnosisBanner(roomPlan)
                }
                AiCardText.beforeApply(proposal, state).forEach { line ->
                    Text(
                        text = line,
                        color = AmberWarnColor,
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
                    )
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
                            enabled = takesSentence,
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

        Button(
            onClick = { onAction(SpatialAction.ToggleAdvancedDrawer) },
            modifier = Modifier.fillMaxWidth().spatialHoverEffect(),
            size = ButtonDefaults.Small
        ) {
            Text(
                text = if (state.advancedDrawerOpen) "Hide Advanced" else "Advanced",
                maxLines = 1
            )
        }

        if (state.advancedDrawerOpen) {
            HorizontalDivider(modifier = Modifier.fillMaxWidth())

            Text(
                text = "PRESET PROMPTS",
                color = PicoTheme.colorScheme.labelTertiary,
                style = PicoTheme.typography.labelSmall
            )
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
                            if (takesSentence) {
                                onPromptDraft(fullPrompt)
                                submitFreePrompt(fullPrompt)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = takesSentence,
                        chipSize = ChipsDefaults.Small
                    )
                }
            }

            // Fine-tuning view controls (moved out of the judge path)
            Text(
                text = "VIEW & TURNTABLE",
                color = PicoTheme.colorScheme.labelTertiary,
                style = PicoTheme.typography.labelSmall
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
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
                    modifier = Modifier.weight(1f),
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
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Tilt +8°", maxLines = 1)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onAction(SpatialAction.RotateTurntable(-30f)) },
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Yaw -30°", maxLines = 1)
                }
                Text(
                    text = "${state.turntableYawDeg.roundToInt()}°",
                    color = PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.labelMedium,
                    maxLines = 1
                )
                Button(
                    onClick = { onAction(SpatialAction.RotateTurntable(30f)) },
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "Yaw +30°", maxLines = 1)
                }
            }

            // Rule-based computed diagnosis cases (offline, no key)
            Text(
                text = "COMPUTED DIAGNOSIS CASES (OFFLINE RULE-BASED)",
                color = PicoTheme.colorScheme.labelTertiary,
                style = PicoTheme.typography.labelSmall
            )
            Button(
                onClick = { submitFreePrompt(OfflineLayoutPrompts.THIS_LAYOUT) },
                enabled = takesSentence,
                modifier = Modifier.fillMaxWidth(),
                size = ButtonDefaults.Small
            ) {
                Text(text = "This layout", maxLines = 1)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = { submitFreePrompt("diagnose case ALPHA") },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "ALPHA", maxLines = 1)
                }
                Button(
                    onClick = { submitFreePrompt("diagnose case BETA") },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "BETA", maxLines = 1)
                }
                Button(
                    onClick = { submitFreePrompt("diagnose case ALPHA target +5 mm") },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = "+5 mm TEST", maxLines = 1)
                }
            }
            // 1 mm steps: the bay moves at once, the others prepare a CUSTOM case (novel geometry, adjustable threshold).
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = { onAction(AvionicsGrabPolicy.stepAvionicsX(-1)) },
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) { Text(text = "AVN −1 mm", maxLines = 1) }
                Button(
                    onClick = { onAction(AvionicsGrabPolicy.stepAvionicsX(1)) },
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) { Text(text = "AVN +1 mm", maxLines = 1) }
                Button(
                    onClick = { submitFreePrompt(OfflineLayoutPrompts.step(state, opticsMm = -1)) },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) { Text(text = "OPT −1", maxLines = 1) }
                Button(
                    onClick = { submitFreePrompt(OfflineLayoutPrompts.step(state, opticsMm = 1)) },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) { Text(text = "OPT +1", maxLines = 1) }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = { submitFreePrompt(OfflineLayoutPrompts.step(state, rule1Mm = -1)) },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) { Text(text = "R1 −1", maxLines = 1) }
                Button(
                    onClick = { submitFreePrompt(OfflineLayoutPrompts.step(state, rule1Mm = 1)) },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) { Text(text = "R1 +1", maxLines = 1) }
                Button(
                    onClick = { submitFreePrompt(OfflineLayoutPrompts.step(state, rule2Mm = -1)) },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) { Text(text = "R2 −1", maxLines = 1) }
                Button(
                    onClick = { submitFreePrompt(OfflineLayoutPrompts.step(state, rule2Mm = 1)) },
                    enabled = takesSentence,
                    modifier = Modifier.weight(1f),
                    size = ButtonDefaults.Small
                ) { Text(text = "R2 +1", maxLines = 1) }
            }
            Text(
                text = "AVN ±1 mm steps move the bay directly and update live margins; OPT / rule steps recompute a CUSTOM case (Apply still required).",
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
                val isLastExecuted = state.lastScenario == scenario.id
                ScenarioPromptRow(
                    scenario = scenario,
                    isHighlighted = isLastExecuted,
                    enabled = takesSentence,
                    onClick = { onRunScenario(scenario.id) }
                )
            }

            HorizontalDivider(modifier = Modifier.fillMaxWidth())

            // Journal: the last requests with their results, or the last actions
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "JOURNAL (${state.intentLog.size} · #${state.revision})",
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

        // Rev A vs Rev B Comparison Switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(PicoTheme.colorScheme.fillSecondary)
                .border(1.dp, resultAccent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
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
                    Text(text = ActiveLayoutPolicy.revisionButton(state, DesignVariant.REV_A_BASELINE), maxLines = 1)
                }
                ToggleButton(
                    checked = isRevB,
                    onCheckedChange = {
                        onAction(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))
                    },
                    modifier = Modifier.weight(1f),
                    size = ToggleButtonDefaults.Small
                ) {
                    Text(text = ActiveLayoutPolicy.revisionButton(state, DesignVariant.REV_B_MITIGATED), maxLines = 1)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ActiveLayoutPolicy.revisionLine(state),
                        color = resultAccent,
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = ActiveLayoutPolicy.CHECKED_GAPS,
                        color = PicoTheme.colorScheme.labelSecondary,
                        style = PicoTheme.typography.bodyTiny,
                        maxLines = 1
                    )
                }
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
                Text(text = pinsButton(state), maxLines = 1)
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

    }
}

@Composable
fun GazeAndSurfaceControlBar(
    state: SpatialSpecState,
    onAction: (SpatialAction) -> Unit,
    onRequestScenePermission: () -> Unit = {},
    onScanSurface: () -> Unit = {},
    panelsShown: Boolean = true,
    onPanelsShownChange: (Boolean) -> Unit = {}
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
    val alertText = tooBigForThisTable(state)
        ?: state.tableFitRefusalMessage?.let { "TABLE FIT REFUSED · ${shortTableFitAlert(it)}" }
        ?: state.surfaceGuidanceText

    Column(
        modifier = Modifier
            .size(720.dp, if (alertText != null) 126.dp else 96.dp)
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
                ToggleableChip(
                    label = {
                        Text(
                            text = if (panelsShown) "Hide panels" else "Show panels",
                            style = PicoTheme.typography.bodyTiny,
                            maxLines = 1
                        )
                    },
                    isToggleOn = !panelsShown,
                    onClick = { onPanelsShownChange(!panelsShown) },
                    modifier = Modifier.spatialHoverEffect(),
                    chipSize = ChipsDefaults.Small
                )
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
                }
            }
        }
    }
}

/** Name of the gap and live reading of a 3D pin, rounded like the inspector. */
internal fun pinReadingText(pin: MeasurementPinSpec): String =
    String.format(Locale.US, "%s (%.1f/%.0f mm)", GapNames.of(pin.constraintId, pin.constraintLabel), pin.measuredMm, pin.requiredMm)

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
            // The numbers go under the name of the gap: on one line they run past the edge of the card.
            text = pinReadingText(pin).replace(" (", "\n("),
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.bodyTiny,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ScenarioPromptRow(
    scenario: CopilotScenarioPrompt,
    isHighlighted: Boolean,
    enabled: Boolean = true,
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
            .alpha(if (enabled) 1f else LocalDisableAlpha.current)
            .clip(rowShape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, borderColor, rowShape)
            .then(if (enabled) Modifier.spatialHoverEffect() else Modifier)
            .clickable(enabled = enabled) { onClick() }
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
                    // Not « ACTIVE »: the revision, the cut or a part can have changed since.
                    text = "LAST RUN",
                    color = PicoTheme.colorScheme.interaction,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
        Text(
            text = "\"${scenario.shownSentence}\"",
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
                text = "#${entry.sequence} ${entry.intentId} · " +
                    (entry.ai?.source?.badge ?: entry.executionMode.badgeLabel),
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
        if (entry.ai != null || entry.source == "RULE_BASED_OFFLINE" || entry.caseId != null) {
            Text(
                text = "source=${entry.ai?.source?.badge ?: entry.source} · case=${entry.caseId ?: "n/a"} · " +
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

internal fun constraintTitle(constraint: PartConstraint): String = "${constraint.id} · ${GapNames.of(constraint.id, constraint.label)}"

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
                text = constraintTitle(constraint),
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
            text = String.format(Locale.US, "Measured %.1f mm  |  Required >= %.1f mm", constraint.measuredMm, constraint.requiredMm),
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

/** It keeps its size while it is not [shown], to be there at once. An assistive tool finds nothing in it until then. */
@Composable
fun LookDownGuidePanel(shown: Boolean) {
    val shape = RoundedCornerShape(42.dp)
    Row(
        modifier = (if (shown) Modifier else Modifier.clearAndSetSemantics { })
            .size(LookDownGuidePolicy.PANEL_WIDTH_DP.dp, LookDownGuidePolicy.PANEL_HEIGHT_DP.dp)
            .clip(shape)
            .backgroundMaterial(true, Material.Regular)
            .border(1.5.dp, EmeraldBrightBorder, shape)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(EmeraldPassColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "↓",
                color = Color.White,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        Text(
            text = LookDownGuidePolicy.GUIDE_TEXT,
            color = PicoTheme.colorScheme.labelPrimary,
            style = PicoTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
