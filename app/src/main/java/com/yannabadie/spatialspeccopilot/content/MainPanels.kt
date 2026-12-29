package com.yannabadie.spatialspeccopilot.content

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Switch
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import com.yannabadie.spatialspeccopilot.copilot.ai.AssumedLengths
import com.yannabadie.spatialspeccopilot.model.GapLabel
import com.yannabadie.spatialspeccopilot.model.MainPanel
import com.yannabadie.spatialspeccopilot.model.SceneGapLine
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import kotlinx.coroutines.delay

private val RightColor = Color(0xFF047857)
private val WrongColor = Color(0xFFB91C1C)
private val AmberColor = Color(0xFFB45309)
private val MainButtonColor = Color(0xFF115E59)
private val InkColor = Color(0xFF1C1E22)

internal const val LABEL_NUMBER_SP = 26f
internal const val LABEL_TEXT_SP = 15f

/** The one card of the screen. Everything that it says and everything that can be pressed comes from [card]. */
@Composable
fun MainCardPanel(
    card: MainCard,
    path: MainPath,
    askedAtMs: Long,
    onPress: (MainPress) -> Unit,
    onDraft: (String) -> Unit,
    onTools: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .width(MainPanel.CARD.widthDp.dp)
            .clip(shape)
            .backgroundMaterial(true, Material.Thick)
            .border(1.2.dp, Color.White.copy(alpha = 0.75f), shape)
            .padding(MainCardSizes.PADDING.dp),
        verticalArrangement = Arrangement.spacedBy(MainCardSizes.GAP.dp)
    ) {
        if (card.title.isNotEmpty()) MainCardHead(card, askedAtMs, onPress)
        // The first card is a button with the line that answers the first question about it.
        val first = card.step == MainStep.PLACE
        if (first) card.buttons.forEach { MainCardButton(it, onPress) }
        if (card.step == MainStep.CONSENT && path.consentDetails) {
            // Whole, above the buttons: the card grows with them. A window that scrolls hid the last three, and nothing said so.
            Column(verticalArrangement = Arrangement.spacedBy(MainCardSizes.SMALL_GAP.dp)) {
                card.lines.forEach { CardText(it, small = true) }
            }
        } else {
            card.lines.forEach { CardText(it, centered = first) }
        }
        card.checks.forEach { CheckLine(it) }
        if (card.writes) RequestField(path.draft, onDraft)
        if (!first) {
            val pair = card.buttons.take(2).takeIf { card.step == MainStep.ANSWER && it.firstOrNull()?.kind == MainButtonKind.MAIN }
            if (pair != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MainCardSizes.GAP.dp)) {
                    MainCardButton(pair[0], onPress, Modifier.weight(1.3f), MainCardSizes.MAIN_BUTTON)
                    MainCardButton(pair[1], onPress, Modifier.weight(1f), MainCardSizes.MAIN_BUTTON)
                }
            }
            card.buttons.drop(pair?.size ?: 0).forEach { MainCardButton(it, onPress) }
        }
        if (card.tools) ToolsSwitch(on = false, onChange = onTools)
    }
}

@Composable
private fun MainCardHead(card: MainCard, askedAtMs: Long, onPress: (MainPress) -> Unit) {
    var seconds by remember(askedAtMs) { mutableStateOf(0L) }
    if (card.step == MainStep.THINKING) {
        LaunchedEffect(askedAtMs) {
            while (true) {
                seconds = (SystemClock.elapsedRealtime() - askedAtMs).coerceAtLeast(0L) / 1000L
                delay(250L)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(MainCardSizes.GAP.dp)) {
        if (card.back) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(PicoTheme.colorScheme.fillSecondary)
                    .spatialHoverEffect()
                    .clickable(role = Role.Button) { onPress(MainPress.Back) }
                    .clearAndSetSemantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center
            ) {
                Text(text = "‹", color = PicoTheme.colorScheme.labelPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
            }
        }
        Text(
            text = if (card.step == MainStep.THINKING) MainScreen.thinking(seconds) else card.title,
            color = PicoTheme.colorScheme.labelPrimary,
            style = PicoTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = MainCardSizes.TITLE.sp, lineHeight = MainCardSizes.TITLE_LINE.sp),
            modifier = Modifier.weight(1f)
        )
        card.note?.let {
            Text(
                text = it,
                color = PicoTheme.colorScheme.labelSecondary,
                style = PicoTheme.typography.bodyTiny.copy(fontWeight = FontWeight.SemiBold, fontSize = MainCardSizes.SMALL.sp),
                modifier = Modifier.padding(top = 5.dp),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CardText(line: AiCardLine, centered: Boolean = false, small: Boolean = false) {
    Text(
        text = line.text,
        color = when (line.tone) {
            AiCardTone.DEFAULT -> PicoTheme.colorScheme.labelPrimary
            AiCardTone.AMBER -> AmberColor
            AiCardTone.RED -> WrongColor
            AiCardTone.GREEN -> RightColor
        },
        style = PicoTheme.typography.bodySmall.copy(
            fontWeight = FontWeight.Medium,
            fontSize = (if (small) MainCardSizes.SMALL else MainCardSizes.TEXT).sp,
            lineHeight = (if (small) MainCardSizes.SMALL_LINE else MainCardSizes.TEXT_LINE).sp
        ),
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        modifier = Modifier.fillMaxWidth()
    )
}

/** What was checked. The sign says it as well as the colour. */
@Composable
private fun CheckLine(check: SceneGapLine) {
    Row(Modifier.height(MainCardSizes.CHECK.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MainCardSizes.GAP.dp)) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(if (check.ok) RightColor else WrongColor), contentAlignment = Alignment.Center) {
            Text(text = if (check.ok) "✓" else "✕", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp)
        }
        Text(
            text = check.text,
            color = if (check.ok) PicoTheme.colorScheme.labelPrimary else WrongColor,
            style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, fontSize = MainCardSizes.TEXT.sp)
        )
    }
}

@Composable
private fun MainCardButton(button: MainButton, onPress: (MainPress) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), heightDp: Float? = null) {
    when (button.kind) {
        MainButtonKind.SENTENCE -> Box(
            modifier = modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.92f))
                .spatialHoverEffect()
                .clickable(role = Role.Button) { onPress(button.press) }
                .semantics { contentDescription = button.text }
                .padding(horizontal = MainCardSizes.PADDING.dp, vertical = MainCardSizes.SENTENCE_PADDING.dp)
        ) {
            Text(
                text = button.text,
                color = InkColor,
                style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, fontSize = MainCardSizes.TEXT.sp, lineHeight = MainCardSizes.TEXT_LINE.sp)
            )
        }

        MainButtonKind.MAIN, MainButtonKind.LIGHT, MainButtonKind.QUIET -> {
            val (container, content) = when (button.kind) {
                MainButtonKind.MAIN -> MainButtonColor to Color.White
                MainButtonKind.LIGHT -> Color.White to InkColor
                else -> PicoTheme.colorScheme.fillSecondary to PicoTheme.colorScheme.labelPrimary
            }
            val height = heightDp ?: when (button.kind) {
                MainButtonKind.MAIN -> MainCardSizes.MAIN_BUTTON
                MainButtonKind.LIGHT -> MainCardSizes.LIGHT_BUTTON
                else -> MainCardSizes.QUIET_BUTTON
            }
            Button(
                onClick = { onPress(button.press) },
                modifier = modifier.height(height.dp),
                enabled = button.enabled,
                size = ButtonDefaults.Regular,
                colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content)
            ) {
                Text(
                    text = button.text,
                    maxLines = 1,
                    fontSize = (if (button.kind == MainButtonKind.MAIN) 18f else if (button.kind == MainButtonKind.LIGHT) 16f else 15f).sp,
                    fontWeight = if (button.kind == MainButtonKind.MAIN) FontWeight.Bold else FontWeight.SemiBold
                )
            }
        }
    }
}

/** What the field holds after a change. The first press only moves the caret, often to the middle of a word: a number that was selected stays selected. */
internal fun TextFieldValue.after(change: TextFieldValue, firstPress: Boolean): TextFieldValue =
    if (firstPress && change.text == text && !selection.collapsed) this else change

/** The request in the person's own words. A number already written is selected, also after the first press: typing replaces it. */
@Composable
private fun RequestField(draft: String, onDraft: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(draft, AssumedLengths.numberIn(draft)?.let { TextRange(it.first, it.last + 1) } ?: TextRange(draft.length))) }
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(MainCardSizes.FIELD.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.92f))
            .border(1.dp, MainButtonColor.copy(alpha = 0.55f), shape)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        if (value.text.isEmpty()) {
            Text(text = MainScreen.EXAMPLE, color = Color(0xFF64748B), style = PicoTheme.typography.bodySmall.copy(fontSize = MainCardSizes.TEXT.sp, lineHeight = MainCardSizes.TEXT_LINE.sp))
        }
        // The colour of the theme for what is selected is white, on a white field.
        CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(handleColor = MainButtonColor, backgroundColor = MainButtonColor.copy(alpha = 0.25f))) {
            BasicTextField(
                value = value,
                onValueChange = {
                    value = value.after(it, firstPress = !pressed)
                    pressed = true
                    if (it.text != draft) onDraft(it.text)
                },
                textStyle = PicoTheme.typography.bodySmall.copy(color = InkColor, fontSize = MainCardSizes.TEXT.sp, lineHeight = MainCardSizes.TEXT_LINE.sp),
                cursorBrush = SolidColor(MainButtonColor),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** The same switch stands on the card, off, and on the panel of the tools, on. The whole line is one control, for a hand as for a screen reader. */
@Composable
internal fun ToolsSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    Column {
        // At the foot of the card the line is above it, at the top of the tools under it.
        if (!on) HorizontalDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height((MainCardSizes.TOOLS - 1f).dp)
                .spatialHoverEffect()
                .toggleable(value = on, role = Role.Switch, onValueChange = onChange),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = MainScreen.TOOLS, color = PicoTheme.colorScheme.labelSecondary, style = PicoTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 15.sp))
            Switch(checked = on, onCheckedChange = onChange, modifier = Modifier.clearAndSetSemantics { })
        }
        if (on) HorizontalDivider()
    }
}

/** The number of a gap, beside the module: between which parts, and what it needs. */
@Composable
fun GapLabelPanel(label: GapLabel, panel: MainPanel) = LabelBox(panel, label.number, label.lines, if (label.right) RightColor else WrongColor)

/** How far an answer would go past the usable edge. */
@Composable
fun EdgeLabelPanel(distance: String) = LabelBox(MainPanel.EDGE_LABEL, distance, listOf(TableFitPlanner.PAST_THE_USABLE_EDGE), WrongColor)

@Composable
private fun LabelBox(panel: MainPanel, number: String, lines: List<String>, fill: Color) {
    val shape = RoundedCornerShape(13.dp)
    Box(Modifier.size(panel.widthDp.dp, panel.heightDp.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .clip(shape)
                .background(fill)
                .border(1.6.dp, Color.White.copy(alpha = 0.92f), shape)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = number, color = Color.White, fontSize = LABEL_NUMBER_SP.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            lines.forEach { Text(text = it, color = Color.White, fontSize = LABEL_TEXT_SP.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
    }
}

/** A few words that belong to a mark on the table: « Pull », « Slide the whole module this way ». */
@Composable
fun PillPanel(panel: MainPanel, text: String) {
    Box(
        modifier = Modifier.size(panel.widthDp.dp, panel.heightDp.dp).clip(RoundedCornerShape(999.dp)).background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = InkColor, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
