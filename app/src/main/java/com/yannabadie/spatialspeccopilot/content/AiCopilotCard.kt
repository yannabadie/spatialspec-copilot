package com.yannabadie.spatialspeccopilot.content

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.ToggleButton
import com.pico.spatial.ui.design.ToggleButtonDefaults
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.geminiIsOn
import com.yannabadie.spatialspeccopilot.copilot.ai.message
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import kotlinx.coroutines.delay

private val AiGreenColor = Color(0xFF047857)
private val AiAmberColor = Color(0xFFB45309)
private val AiRedColor = Color(0xFFB91C1C)
private val AiCyanColor = Color(0xFF0891B2)
private val AiSlateColor = Color(0xFF334155)

private fun toneColor(tone: AiCardTone): Color = when (tone) {
    AiCardTone.DEFAULT -> Color(0xFF1E293B)
    AiCardTone.AMBER -> AiAmberColor
    AiCardTone.RED -> AiRedColor
    AiCardTone.GREEN -> AiGreenColor
}

@Composable
private fun AiGlassBox(
    title: String,
    lines: List<String>,
    modifier: Modifier = Modifier,
    accent: Color = PicoTheme.colorScheme.dividerLine
) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, accent, shape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (title.isNotEmpty()) {
            Text(
                text = title,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
        }
        lines.forEach { line ->
            Text(
                text = line,
                color = PicoTheme.colorScheme.labelPrimary,
                style = PicoTheme.typography.bodyTiny
            )
        }
    }
}

@Composable
private fun AiLineText(line: AiCardLine) {
    Text(
        text = line.text,
        color = toneColor(line.tone),
        style = PicoTheme.typography.bodyTiny
    )
}

@Composable
private fun AiComparisonTable(comparison: com.yannabadie.spatialspeccopilot.copilot.ai.OfflineComparison) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, shape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = AiCardText.OFFLINE_HEADER,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
            comparison.offlineLines.forEach { line ->
                Text(
                    text = line,
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.bodyTiny
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = AiCardText.GEMINI_HEADER,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
            comparison.geminiLines.forEach { line ->
                Text(
                    text = line,
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.bodyTiny
                )
            }
        }
    }
}

@Composable
private fun AiRecordedPicker(
    aiState: AiCardState,
    notice: String?,
    onChoose: (String) -> Unit
) {
    // The list opens under the button just pressed, which can be the last thing in view: the panel then scrolls to it.
    val place = remember { BringIntoViewRequester() }
    LaunchedEffect(place) {
        withFrameNanos { }
        place.bringIntoView()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(place),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        notice?.let { text ->
            Text(
                text = text,
                color = AiAmberColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
            )
        }
        aiState.recorded.forEach { entry ->
            val label = "${entry.id} · ${entry.label}"
            Button(
                onClick = { onChoose(entry.id) },
                enabled = notice == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = label },
                size = ButtonDefaults.Small
            ) {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** The button of the recorded answers and, once pressed, their list. */
@Composable
private fun AiRecordedAnswers(
    aiState: AiCardState,
    notice: String?,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    onAiEvent: (AiCardEvent) -> Unit
) {
    Button(
        onClick = { onOpen(!open) },
        modifier = Modifier.fillMaxWidth(),
        size = ButtonDefaults.Small
    ) {
        Text(text = AiCardText.REPLAY_RECORDED, maxLines = 1)
    }
    if (open) {
        AiRecordedPicker(aiState, notice) { id ->
            onOpen(false)
            onAiEvent(AiCardEvent.RecordedChosen(id))
        }
    }
}

@Composable
private fun AiLevelSelector(
    session: AiSession,
    onAiEvent: (AiCardEvent) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ToggleButton(
                checked = session.level == DesignLevel.BRACKET_ONLY,
                onCheckedChange = { onAiEvent(AiCardEvent.LevelChosen(DesignLevel.BRACKET_ONLY)) },
                modifier = Modifier.weight(1f),
                size = ToggleButtonDefaults.Small
            ) {
                Text(text = AiCardText.levelLabel(DesignLevel.BRACKET_ONLY), maxLines = 1)
            }
            ToggleButton(
                checked = session.level == DesignLevel.ALLOW_REDESIGN,
                onCheckedChange = { onAiEvent(AiCardEvent.LevelChosen(DesignLevel.ALLOW_REDESIGN)) },
                modifier = Modifier.weight(1f),
                size = ToggleButtonDefaults.Small
            ) {
                Text(text = AiCardText.levelLabel(DesignLevel.ALLOW_REDESIGN), maxLines = 1)
            }
        }
        Text(
            text = AiCardText.levelHint(session.level),
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny
        )
    }
}

/** What leaves the headset comes first, in larger letters; the details follow. */
@Composable
private fun AiConsentText() {
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, shape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = AiCardText.CONSENT_SUMMARY,
            color = PicoTheme.colorScheme.labelPrimary,
            style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
        )
        AiCardText.CONSENT_DETAILS.forEach { line ->
            Text(
                text = line,
                color = PicoTheme.colorScheme.labelPrimary,
                style = PicoTheme.typography.bodyTiny
            )
        }
    }
}

/** Always the first thing of the card. Once Gemini is on, it takes one line: the questions and their buttons stay in view. */
@Composable
private fun GeminiSwitchRow(
    switch: GeminiSwitch,
    isOn: Boolean,
    unavailable: Boolean,
    onAiEvent: (AiCardEvent) -> Unit
) {
    val label = @Composable {
        Text(
            text = switch.label,
            color = when {
                unavailable -> AiRedColor
                isOn -> AiGreenColor
                else -> PicoTheme.colorScheme.labelPrimary
            },
            style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
        )
    }
    val button = @Composable { modifier: Modifier ->
        if (switch.button != null && switch.press != null) {
            Button(
                onClick = { onAiEvent(switch.press) },
                modifier = modifier,
                size = ButtonDefaults.Small
            ) {
                Text(text = switch.button, maxLines = 1)
            }
        }
    }
    if (isOn) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            label()
            button(Modifier)
        }
    } else {
        label()
        button(Modifier.fillMaxWidth())
    }
}

@Composable
fun AiCopilotCard(
    state: SpatialSpecState,
    draft: String,
    readiness: AskReadiness,
    aiState: AiCardState,
    onAiEvent: (AiCardEvent) -> Unit
) {
    val session = aiState.session
    val proposalOpen = state.pendingProposal?.ai != null
    if (!AiCardText.showsCard(session.phase, proposalOpen)) return
    var moreOpen by remember { mutableStateOf(false) }
    var recordedOpen by remember { mutableStateOf(false) }
    var judgeDraft by remember(session.judgeCode) { mutableStateOf(session.judgeCode.orEmpty()) }
    var elapsedSeconds by remember(session.attempt, session.startedAtMs) { mutableStateOf(0L) }

    LaunchedEffect(session.phase, session.attempt, session.startedAtMs) {
        if (session.phase == AiPhase.WAITING) {
            while (true) {
                elapsedSeconds = (SystemClock.elapsedRealtime() - session.startedAtMs)
                    .coerceAtLeast(0L) / 1000L
                delay(250L)
            }
        }
    }

    val cardShape = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.dp, PicoTheme.colorScheme.dividerLine, cardShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (aiState.fakeRelay) {
            Text(
                text = AiCardText.FAKE_RELAY_BADGE,
                color = AiAmberColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold)
            )
        }

        AiCardText.geminiSwitch(session, aiState.liveAvailable)?.let { switch ->
            GeminiSwitchRow(switch, session.geminiIsOn, AiCardText.unavailableBadge(session) != null, onAiEvent)
        }

        if (!proposalOpen) when (session.phase) {
            AiPhase.OFF -> AiRecordedAnswers(aiState, AiCardText.recordedNotice(state), recordedOpen, { recordedOpen = it }, onAiEvent)

            AiPhase.ASKING_CONSENT -> {
                AiConsentText()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = { onAiEvent(AiCardEvent.ConsentGiven) },
                        size = ButtonDefaults.Small
                    ) {
                        Text(text = AiCardText.TURN_ON, maxLines = 1)
                    }
                    Button(
                        onClick = { onAiEvent(AiCardEvent.ConsentDeclined) },
                        size = ButtonDefaults.Small
                    ) {
                        Text(text = AiCardText.KEEP_OFFLINE, maxLines = 1)
                    }
                }
            }

            AiPhase.WAITING -> {
                Text(
                    text = AiCardText.waitingLine(elapsedSeconds),
                    color = PicoTheme.colorScheme.labelPrimary,
                    style = PicoTheme.typography.bodySmall
                )
                Text(
                    text = AiCardText.WAITING_HINT,
                    color = PicoTheme.colorScheme.labelTertiary,
                    style = PicoTheme.typography.bodyTiny
                )
                aiState.sentRequestJson?.let { json ->
                    AiGlassBox(title = AiCardText.WHAT_WILL_BE_SENT, lines = listOf(json))
                }
                Button(
                    onClick = { onAiEvent(AiCardEvent.Cancel) },
                    size = ButtonDefaults.Small
                ) {
                    Text(text = AiCardText.CANCEL, maxLines = 1)
                }
            }

            AiPhase.READY -> {
                val ready = AiCardText.readyCardText(readiness, session.failure)
                ready.failureMessage?.let { message ->
                    Text(
                        text = message,
                        color = AiRedColor,
                        style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = AiCardText.EVERYTHING_OFFLINE,
                        color = PicoTheme.colorScheme.labelSecondary,
                        style = PicoTheme.typography.bodyTiny
                    )
                }
                ready.revBNotice?.let { notice ->
                    Text(
                        text = notice,
                        color = AiAmberColor,
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                Text(
                    text = ready.counter,
                    color = if (ready.stopReason != null) AiRedColor else PicoTheme.colorScheme.labelSecondary,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold)
                )
                ready.stopReason?.let { stopText ->
                    Text(
                        text = stopText,
                        color = AiRedColor,
                        style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                ready.requestJson?.let { json ->
                    AiGlassBox(title = AiCardText.WHAT_WILL_BE_SENT, lines = listOf(json))
                }
                AiLevelSelector(session = session, onAiEvent = onAiEvent)
                Button(
                    onClick = { onAiEvent(AiCardEvent.SameSentenceOffline(draft)) },
                    enabled = readiness.cleaned.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    size = ButtonDefaults.Small
                ) {
                    Text(text = AiCardText.SAME_SENTENCE_OFFLINE, maxLines = 1)
                }
                AiCardText.comparisonOnScreen(session, state, draft)?.let { AiComparisonTable(it) }
                Button(
                    onClick = { moreOpen = !moreOpen },
                    size = ButtonDefaults.Small
                ) {
                    Text(text = AiCardText.MORE, maxLines = 1)
                }
                if (moreOpen) {
                    AiRecordedAnswers(aiState, AiCardText.recordedNotice(state), recordedOpen, { recordedOpen = it }, onAiEvent)
                    val inputShape = RoundedCornerShape(8.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(inputShape)
                                .background(Color.White.copy(alpha = 0.78f))
                                .border(1.dp, AiCyanColor.copy(alpha = 0.45f), inputShape)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (judgeDraft.isEmpty()) {
                                Text(
                                    text = "Judge code (optional)",
                                    color = PicoTheme.colorScheme.labelTertiary,
                                    style = PicoTheme.typography.bodyTiny,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = judgeDraft,
                                onValueChange = { judgeDraft = it },
                                singleLine = true,
                                textStyle = PicoTheme.typography.bodyTiny.copy(color = Color(0xFF0F172A)),
                                cursorBrush = SolidColor(AiCyanColor),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Button(
                            onClick = { onAiEvent(AiCardEvent.JudgeCodeSaved(judgeDraft)) },
                            size = ButtonDefaults.Small
                        ) {
                            Text(text = AiCardText.SAVE, maxLines = 1)
                        }
                        Button(
                            onClick = {
                                judgeDraft = ""
                                onAiEvent(AiCardEvent.JudgeCodeSaved(null))
                            },
                            size = ButtonDefaults.Small
                        ) {
                            Text(text = AiCardText.CLEAR, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AiProposalCard(
    proposal: DiagnosisProposal,
    state: SpatialSpecState,
    aiState: AiCardState,
    onAiEvent: (AiCardEvent) -> Unit
) {
    val ai = proposal.ai ?: return
    val session = aiState.session
    val exchange = session.exchange
    val verdictColor = when (ai.verdict) {
        AiVerdict.VERIFIED -> AiGreenColor
        AiVerdict.PARTIAL -> AiAmberColor
        AiVerdict.REJECTED -> AiRedColor
    }
    val cardShape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(PicoTheme.colorScheme.fillSecondary)
            .border(1.2.dp, verdictColor.copy(alpha = 0.75f), cardShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (aiState.fakeRelay) {
            Text(
                text = AiCardText.FAKE_RELAY_BADGE,
                color = AiAmberColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = AiCardText.sourceBadge(ai),
                color = AiCyanColor,
                style = PicoTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(verdictColor)
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = ai.verdict.name,
                    color = Color.White,
                    style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }
        AiCardText.recordedCaptureLine(ai)?.let { line ->
            Text(
                text = line,
                color = AiCyanColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
            )
        }
        AiCardText.recordedLevelLine(ai)?.let { line ->
            Text(
                text = line,
                color = AiCyanColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
            )
        }
        AiCardText.recordedDisclaimer(ai)?.let { line ->
            Text(
                text = line,
                color = AiAmberColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
            )
        }

        Text(
            text = AiCardText.WHAT_UNDERSTOOD,
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
        )
        AiCardText.understoodLines(proposal).forEach { AiLineText(it) }

        val moves = AiCardText.proposedMoveLines(proposal)
        if (moves.isNotEmpty()) {
            Text(
                text = AiCardText.PROPOSED_MOVES,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
            moves.forEach { AiLineText(it) }
        }

        Text(
            text = AiCardText.GEOMETRY_CHECK,
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
        )
        AiCardText.geometryCheckLines(proposal).forEach { AiLineText(it) }

        AiCardText.refusalLines(proposal).forEach { AiLineText(it) }

        if (AiCardText.assumptions(ai).isNotEmpty()) {
            Text(
                text = AiCardText.GEMINI_ASSUMED,
                color = AiAmberColor,
                style = PicoTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
            )
            AiCardText.assumptions(ai).forEach { assumption ->
                Text(
                    text = assumption,
                    color = AiAmberColor,
                    style = PicoTheme.typography.bodyTiny
                )
            }
        }
        Text(
            text = AiCardText.saysLine(ai),
            color = PicoTheme.colorScheme.labelSecondary,
            style = PicoTheme.typography.bodyTiny
        )
        AiCardText.disagreementLine(proposal)?.let { line ->
            Text(
                text = line,
                color = AiAmberColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
            )
        }
        AiCardText.viewClampedLine(proposal)?.let { line ->
            Text(
                text = line,
                color = AiAmberColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.Bold)
            )
        }
        Text(
            text = AiCardText.startsFromLine(),
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny
        )
        AiCardText.beforeApply(proposal, state).forEach { line ->
            Text(
                text = line,
                color = AiAmberColor,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (AiCardText.hasApply(ai)) {
                Button(
                    onClick = { onAiEvent(AiCardEvent.ApplyProposal) },
                    size = ButtonDefaults.Small
                ) {
                    Text(text = AiCardText.APPLY, maxLines = 1)
                }
                Button(
                    onClick = { onAiEvent(AiCardEvent.DismissProposal) },
                    size = ButtonDefaults.Small
                ) {
                    Text(text = AiCardText.DISMISS, maxLines = 1)
                }
            } else {
                Button(
                    onClick = { onAiEvent(AiCardEvent.CloseProposal) },
                    size = ButtonDefaults.Small
                ) {
                    Text(text = AiCardText.CLOSE, maxLines = 1)
                }
            }
        }

        var exchangeOpen by remember(ai.requestId) { mutableStateOf(false) }
        Button(
            onClick = { exchangeOpen = !exchangeOpen },
            size = ButtonDefaults.Small
        ) {
            Text(text = AiCardText.exchangeButton(exchangeOpen), maxLines = 1)
        }
        if (exchangeOpen) {
            AiGlassBox(
                title = AiCardText.WHAT_RECEIVED,
                lines = AiCardText.receivedLines(exchange).ifEmpty { listOf("—") }
            )
            AiGlassBox(
                title = AiCardText.WHAT_RETURNED,
                lines = AiCardText.returnedLines(exchange).ifEmpty { listOf("—") }
            )
        }
        Text(
            text = AiCardText.metaLine(ai),
            color = PicoTheme.colorScheme.labelTertiary,
            style = PicoTheme.typography.bodyTiny
        )
        AiCardText.comparisonOnScreen(session, state)?.let { AiComparisonTable(it) }
    }
}
