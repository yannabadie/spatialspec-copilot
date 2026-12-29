package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.pinReadingText
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.model.AiGhostPolicy
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartGlidePolicy
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneVerdict
import com.yannabadie.spatialspeccopilot.model.SceneVerdictPolicy
import com.yannabadie.spatialspeccopilot.model.SignOnTheWay
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.sqrt

/** After `Apply` the part jumped to its new place: nobody saw it go where the ghost was. */
class PartGlidePolicyTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private fun SpatialSpecState.replayed(id: String) = then(AiTestFixtures.recorded(id).replay(this)!!)
    private fun SpatialSpecState.answered(id: String): SpatialSpecState {
        val answer = AiTestFixtures.case(id, source = AiSource.LIVE)
        return then(AiProposalBuilder.build(this, answer.exchange, answer.request, AiTestFixtures.verified(answer)))
    }
    private fun SpatialSpecState.offline(words: String): SpatialSpecState {
        val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(this, words))
        return then(SpatialAction.ProposeCopilotPlan(answer.computedProposal!!, answer.caseSpec!!, answer.caseOverrides))
    }

    private fun length(v: Vec3) = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
    private fun assertNear(message: String, expected: Vec3, actual: Vec3) = assertTrue("$message: $expected, $actual", length(expected - actual) < 0.00002f)

    private val seated = AiTestFixtures.seatedState()

    @Test
    fun theApprovedPartsGoFromWhereTheyStoodToTheirGhosts() {
        val views = mapOf(
            "assembled" to seated,
            "open" to seated.then(SpatialAction.SetExplodeFactor(0.4f)),
            "moved by hand" to seated.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f)),
            "cut" to seated.then(SpatialAction.ToggleSectionCut)
        )
        val seen = mutableSetOf<PartId>()
        // The recorded answer moves the bay only, the live one the bay and the turret.
        for ((view, state) in views) for ((id, asked) in listOf("recorded" to state.replayed("REC-1"), "live" to state.answered("REC-1"))) {
            val away = AiGhostPolicy.evaluate(asked).associate { it.partId to it.position }
                .filter { (part, place) -> length(place - asked.displayOffsetFor(part)) > 0.0005f }
            val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
            assertTrue("$view, $id: the measures change at once", applied.liveClearances != asked.liveClearances)

            val glides = PartGlidePolicy.starts(asked, applied)
            for ((part, glide) in glides) {
                assertNear("$view, $id, $part starts where it stood", asked.drawnOffsetFor(part), glide.place)
                assertNear("$view, $id, $part ends at its place", applied.drawnOffsetFor(part), glide.copy(seconds = PartGlidePolicy.SECONDS).place)
            }
            assertTrue("$view, $id: $away, ${glides.keys}", glides.keys.containsAll(away.keys) && away.isNotEmpty())
            if (view != "cut" && applied.explodeFactor == asked.explodeFactor) {
                assertEquals("$view, $id: nothing else moves", away.keys, glides.keys)
                for ((part, place) in away) assertNear("$view, $id, $part ends at its ghost", place, glides.getValue(part).to)
                seen += away.keys
            }
        }
        assertEquals(setOf(PartId.AVIONICS_BAY, PartId.LIDAR_DOME), seen)
    }

    @Test
    fun theWayTakesHalfASecondAndNeverGoesBack() {
        val asked = seated.replayed("REC-1")
        val glide = PartGlidePolicy.starts(asked, asked.then(SpatialAction.ConfirmCopilotProposal)).getValue(PartId.AVIONICS_BAY)
        assertEquals(length(glide.gap) / 2f, length(glide.copy(seconds = 0.25f).left), 0.00001f)
        var left = length(glide.left)
        for (frame in 1..45) {
            val now = glide.copy(seconds = frame / 90f)
            assertTrue("frame $frame", length(now.left) < left)
            assertTrue("frame $frame: no step larger than 5 % of the way", left - length(now.left) < 0.05f * length(glide.gap))
            assertEquals("frame $frame", frame >= 45, now.landed)
            left = length(now.left)
        }
        assertEquals(0f, left, 0f)
    }

    @Test
    fun onlyAnApprovedPlanMakesAPartGlide() {
        val asked = seated.replayed("REC-1")
        val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
        val others = mapOf(
            "dismissed" to (asked to asked.then(SpatialAction.DismissCopilotProposal)),
            "pulled by hand" to (seated to seated.then(SpatialAction.ManuallyMoveAvionics(-0.01f, 0f))),
            "opened" to (seated to seated.then(SpatialAction.SetExplodeFactor(0.5f))),
            "Rev B" to (seated to seated.then(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))),
            "back to Rev A" to (applied to applied.then(SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE))),
            "reset" to (applied to applied.then(SpatialAction.ResetWorkspace)),
            "a later pull" to (applied to applied.then(SpatialAction.ManuallyMoveAvionics(0.01f, 0f)))
        )
        for ((name, change) in others) assertEquals(name, emptySet<PartId>(), PartGlidePolicy.starts(change.first, change.second).keys)
    }

    /** On the small table, the two parts that stay come from the module. Those that go are not drawn on their way. */
    @Test
    fun aPartThatGoesAwayDoesNotGlide() {
        val asked = G4Fixtures.bedroomSeated().offline("diagnose case LAYOUT")
        val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
        val glides = PartGlidePolicy.starts(asked, applied)
        assertEquals(setOf(PartId.LIDAR_DOME, PartId.AVIONICS_BAY), glides.keys)
        for ((part, glide) in glides) assertNear("$part", applied.drawnOffsetFor(part), glide.to)
    }

    /** The sign of the open proposal, or null when it goes on saying what is on the table. */
    private fun ownSign(state: SpatialSpecState): SceneVerdict? =
        SceneVerdictPolicy.evaluate(state).takeIf { it != SceneVerdictPolicy.evaluate(state.copy(pendingProposal = null)) }

    /**
     * « 45.0 mm · OK » stood over a bay still on its way: the sign of the answer, which gives the same numbers, stays until the parts are there.
     * BETA has no sign of its own: « 19.5 mm » stayed there while the panel already gave 64.5. Then the new one comes at once.
     */
    @Test
    fun theSignOfTheAnswerStaysUntilThePartsArrive() {
        val ways = mapOf(
            "Gemini's answer" to seated.answered("REC-1"),
            "a recorded one, after a pull" to seated.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f)).replayed("REC-1"),
            "an offline case" to seated.offline("diagnose case BETA")
        )
        for ((name, asked) in ways) {
            val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
            val after = SceneVerdictPolicy.evaluate(applied)
            val before = ownSign(asked) ?: after
            assertEquals(name, "offline" !in name, before != after)
            assertTrue("$name: $before, $after", before.visible && after.visible && SceneVerdictPolicy.evaluate(asked) != after)
            assertEquals("$name: on the way", before, signAfter(asked))
            // Whatever else changes the sign meanwhile is shown at once.
            var changed = 0
            for (action in changes(applied)) {
                val now = SceneVerdictPolicy.evaluate(applied.then(action))
                assertEquals("$name, ${action.toDslString()}", if (now == after) before else now, signAfter(asked, action))
                if (now != after) changed++
            }
            assertTrue("$name: $changed actions change the sign", changed > 5)
        }
    }

    private fun changes(state: SpatialSpecState) = G4Fixtures.representativeActions(state).map { it.action } + SpatialAction.ManuallyMoveAvionics(0.01f, 0f)

    /** What the stage keeps of the sign after `Apply` on [asked], then [changes], all within the half second, and its state. */
    private fun stage(asked: SpatialSpecState, vararg changes: SpatialAction): Pair<SignOnTheWay?, SpatialSpecState> {
        var state = asked
        var kept: SignOnTheWay? = null
        for (action in listOf(SpatialAction.ConfirmCopilotProposal) + changes) {
            val next = state.then(action)
            val glides = if (action == SpatialAction.ConfirmCopilotProposal) PartGlidePolicy.starts(state, next) else emptyMap()
            kept = SignOnTheWay.next(kept, state, next, glides)
            state = next
        }
        return kept to state
    }

    private fun signAfter(asked: SpatialSpecState, vararg changes: SpatialAction): SceneVerdict =
        stage(asked, *changes).let { (kept, state) -> kept?.before ?: SceneVerdictPolicy.evaluate(state) }

    /** `Scale -` then `1.00x`, or the sheet opened and closed: « VERIFIED » came back for a moment, over a plan already approved. */
    @Test
    fun aSignThatHasChangedNeverComesBack() {
        val asked = seated.answered("REC-1")
        val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
        val before = SceneVerdictPolicy.evaluate(asked)
        val after = SceneVerdictPolicy.evaluate(applied)
        val sheet = SpatialAction.CompleteSignOffExport(EngineeringSignOffExporter { "2026-12-26T07:00:00Z" }.generateBrief(applied))
        val thereAndBack = listOf(
            listOf(SpatialAction.SetAssemblyScale(0.9f), SpatialAction.SetAssemblyScale(1f)),
            listOf(sheet, SpatialAction.DismissSignOffCard),
            listOf(SpatialAction.SetExplodeFactor(0.2f), SpatialAction.SetExplodeFactor(0f)),
            listOf(SpatialAction.ManuallyMoveAvionics(-0.01f, 0f), SpatialAction.ManuallyMoveAvionics(0.01f, 0f))
        )
        for ((there, back) in thereAndBack) {
            assertTrue(there.toDslString(), SceneVerdictPolicy.evaluate(applied.then(there)) != after)
            assertEquals(there.toDslString(), after, SceneVerdictPolicy.evaluate(applied.then(there).then(back)))
            assertEquals("${there.toDslString()}, then ${back.toDslString()}", after, signAfter(asked, there, back))
        }
        // Two changes, whatever they are: the old sign stays only if neither has touched it.
        for (first in changes(applied)) for (second in changes(applied.then(first))) {
            val one = applied.then(first)
            val two = SceneVerdictPolicy.evaluate(one.then(second))
            val expected = when {
                // Another plan approved meanwhile: its own sign waits for its own parts.
                second == SpatialAction.ConfirmCopilotProposal && one.pendingProposal != null -> ownSign(one) ?: two
                SceneVerdictPolicy.evaluate(one) == after && two == after -> before
                else -> two
            }
            assertEquals("${first.toDslString()}, then ${second.toDslString()}", expected, signAfter(asked, first, second))
        }
    }

    /**
     * On a table too small for the module, the other parts go at once and the outline follows: « Proposed » over the two that stay was false.
     * And the sheet hides the sign: a plan approved from there would leave an empty one.
     */
    @Test
    fun theSignDoesNotWaitWhenPartsGoAwayNorWhenItWasNotThere() {
        for (words in listOf("diagnose case LAYOUT", "diagnose case ALPHA")) {
            val small = G4Fixtures.bedroomSeated().offline(words)
            val applied = small.then(SpatialAction.ConfirmCopilotProposal)
            assertTrue(words, PartGlidePolicy.starts(small, applied).isNotEmpty() && small.isolatedPartIds != applied.isolatedPartIds)
            assertTrue(words, SceneVerdictPolicy.evaluate(small) != SceneVerdictPolicy.evaluate(applied))
            assertEquals(words, SceneVerdictPolicy.evaluate(applied), signAfter(small))
        }
        val asked = seated.answered("REC-1")
        val hidden = asked.then(SpatialAction.CompleteSignOffExport(EngineeringSignOffExporter { "2026-12-26T07:00:00Z" }.generateBrief(asked)))
        assertFalse(SceneVerdictPolicy.evaluate(hidden).visible)
        assertEquals(SceneVerdictPolicy.evaluate(hidden.then(SpatialAction.ConfirmCopilotProposal)), signAfter(hidden))
    }

    /** The pins and their cards jumped to the place where the bay arrives, and waited for it there. */
    @Test
    fun thePinsGoWithTheirParts() {
        for ((view, start) in mapOf("assembled" to seated, "moved by hand" to seated.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f)))) {
            val asked = start.answered("REC-1").then(SpatialAction.SetMeasurementPins(true))
            val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
            val glides = PartGlidePolicy.starts(asked, applied)
            for ((old, pin) in asked.measurementPins.zip(applied.measurementPins)) for (seconds in listOf(0f, 0.2f, PartGlidePolicy.SECONDS)) {
                val onTheWay = glides.mapValues { it.value.copy(seconds = seconds) }
                val drawn = PartGlidePolicy.drawn(pin, onTheWay)
                val part = onTheWay.getValue(pin.partId).place
                assertNear("$view, ${pin.id} after $seconds s", part + pin.anchorLocalOffset, drawn.worldAnchorOffset)
                assertNear("$view, card of ${pin.id} after $seconds s", part + pin.calloutLocalOffset, drawn.worldCalloutOffset)
                if (seconds == 0f) assertNear("$view, ${pin.id} starts where it stood", old.worldAnchorOffset, drawn.worldAnchorOffset)
                assertEquals("only its place", pin, drawn.copy(worldAnchorOffset = pin.worldAnchorOffset, worldCalloutOffset = pin.worldCalloutOffset))
            }
            for (pin in applied.measurementPins) assertEquals(pin, PartGlidePolicy.drawn(pin, emptyMap()))
        }
    }

    /**
     * The pins kept « 19.5/30 mm » for half a second while the panel gave 45.0. From the press on, every number is the approved plan's: the panel
     * and the pins read the state, so what is left to check is the sign that stays.
     */
    @Test
    fun everyNumberIsOfTheApprovedPlanOnTheWay() {
        val rooms = listOf(seated, G4Fixtures.livingSeated(), G4Fixtures.bedroomSeated()).flatMap {
            listOf(it, it.then(SpatialAction.SetMeasurementPins(true)), it.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f)))
        }
        var stayed = 0
        val atOnce = mutableSetOf<String>()
        for (start in rooms) {
            val asked = listOf("ALPHA", "BETA", "LAYOUT").map { it to start.offline("diagnose case $it") } +
                AiTestFixtures.caseIds.map { it to start.answered(it) } + listOf("REC-1", "REC-2").map { "recorded $it" to start.replayed(it) }
            for ((name, open) in asked) {
                if (open.pendingProposal!!.isInfeasible) continue
                val (kept, applied) = stage(open)
                val now = SceneVerdictPolicy.evaluate(applied)
                if (kept == null) {
                    assertEquals("$name: the sign of the approved plan", now, signAfter(open))
                    atOnce += name
                } else {
                    // Asked for a view only, the answer has no number under its sign.
                    if (kept.before.gaps.isNotEmpty()) assertEquals("$name: ${kept.before.primary}, ${now.primary}", now.gaps, kept.before.gaps)
                    stayed++
                }
            }
        }
        assertTrue("$stayed signs stay, $atOnce change at once", stayed > 20 && atOnce.containsAll(listOf("ALPHA", "BETA")))
    }

    /** What the stage does with all this, at each frame and at each `Apply`: read in its source, since it needs a headset to run. */
    @Test
    fun oneWayAtATimeAndEverythingThatStandsOnAPartGoesWithIt() {
        val stage = listOf("src/main/java", "app/src/main/java")
            .map { File("$it/com/yannabadie/spatialspeccopilot/content/HomeStage.kt") }.first { it.isFile }.readText()
        assertTrue("two quick `Apply` ran two loops", Regex("glideJob\\?\\.cancel\\(\\)\\s+glideJob = coroutineScope\\.launch \\{\\s+glideParts\\(").containsMatchIn(stage))
        assertEquals("only one place starts a way", 1, Regex("(?<!fun )glideParts\\(").findAll(stage).count())
        val step = stage.substringAfter("private suspend fun glideParts(").substringBefore("\n}")
        for (follower in listOf("placeRings(holder)", "placePins(holder)")) assertTrue("$follower at each frame", follower in step)
        assertTrue("signOnTheWay?.before ?: SceneVerdictPolicy.evaluate(specState)" in stage)
        assertFalse("the pins say what the state says", Regex("SignOnTheWay\\.pins|shownPins").containsMatchIn(stage))
    }

    /** Rev A chosen while the bay was on its way: the bay went past its place first. A part whose place changes goes there at once. */
    @Test
    fun aChangeMadeOnTheWayIsDrawnAtOnce() {
        val views = mapOf(
            "assembled" to seated,
            "open" to seated.then(SpatialAction.SetExplodeFactor(0.4f)),
            "cut" to seated.then(SpatialAction.ToggleSectionCut),
            "moved by hand" to seated.then(SpatialAction.ManuallyMoveAvionics(-0.012f, 0f))
        )
        val goOn = mutableSetOf<String>()
        val atOnce = mutableSetOf<String>()
        for ((view, start) in views) {
            val asked = start.answered("REC-1")
            val applied = asked.then(SpatialAction.ConfirmCopilotProposal)
            val glides = PartGlidePolicy.starts(asked, applied)
            assertEquals(view, setOf(PartId.AVIONICS_BAY, PartId.LIDAR_DOME), glides.keys)
            for (action in G4Fixtures.representativeActions(applied).map { it.action } + SpatialAction.ManuallyMoveAvionics(0.01f, 0f)) {
                val now = applied.then(action)
                for ((part, atFirst) in glides) for (seconds in listOf(0.05f, 0.25f, 0.45f)) {
                    val glide = atFirst.copy(seconds = seconds)
                    val what = "$view, ${action.toDslString()}, $part after $seconds s"
                    val place = now.drawnOffsetFor(part)
                    val left = PartGlidePolicy.onItsWay(glide, part, now)
                    val name = action::class.simpleName!!
                    if (place == glide.to && now.isPartVisible(part) && now.sectionSliceFor(part).visible) {
                        assertEquals("$what goes on", glide, left)
                        goOn += name
                    } else {
                        assertEquals("$what is at its place", null, left)
                        atOnce += name
                    }
                }
            }
        }
        assertTrue("$atOnce", atOnce.containsAll(listOf("SetDesignVariant", "SetExplodeFactor", "SetIsolation", "ManuallyMoveAvionics", "ResetWorkspace")))
        assertTrue("$goOn", goOn.containsAll(listOf("SetTurntableYaw", "SelectPart", "TranslateOnSurface", "UpdateHoverFocus")))
    }
}
