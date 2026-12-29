package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.content.AiCardTone
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.copilot.ai.RecordedProposals
import com.yannabadie.spatialspeccopilot.copilot.ai.message
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.CopilotScenarioId
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DiagnosisProposal
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCardTextTest {

    private fun proposalFor(id: String, source: AiSource = AiSource.LIVE): DiagnosisProposal {
        val fixture = AiTestFixtures.case(id, source = source)
        return AiProposalBuilder.build(
            SpatialSpecState(),
            fixture.exchange,
            fixture.request,
            AiTestFixtures.verified(fixture)
        ).proposal
    }

    private fun recordedProposal(id: String): DiagnosisProposal {
        val candidates = listOf(
            File("src/main/assets/ai/recorded-proposals-v1.json"),
            File("app/src/main/assets/ai/recorded-proposals-v1.json")
        )
        val file = candidates.first { it.isFile }
        val entry = RecordedProposals.parse(file.readText()).first { it.id == id }
        return entry.replay(SpatialSpecState())!!.proposal
    }

    @Test
    fun offConsentReadyAndLevelTextsMatchTheSpec() {
        assertEquals("OFFLINE · computed on device", AiCardText.OFFLINE_LABEL)
        assertEquals("FAKE RELAY · debug build", AiCardText.FAKE_RELAY_BADGE)
        assertEquals("Bracket only", AiCardText.levelLabel(DesignLevel.BRACKET_ONLY))
        assertEquals("Allow redesign", AiCardText.levelLabel(DesignLevel.ALLOW_REDESIGN))
        assertEquals(
            "Uses the travel the bracket already has.",
            AiCardText.levelHint(DesignLevel.BRACKET_ONLY)
        )
        assertEquals(
            "Lets Gemini propose a new bracket design.",
            AiCardText.levelHint(DesignLevel.ALLOW_REDESIGN)
        )
        assertEquals(
            listOf("Turn on the AI", "Replay a recorded proposal"),
            AiCardText.offButtons(liveAvailable = true)
        )
        assertEquals(
            listOf("Replay a recorded proposal"),
            AiCardText.offButtons(liveAvailable = false)
        )
        assertEquals(listOf("Turn on", "Keep offline"), AiCardText.CONSENT_BUTTONS)
        // Once Gemini is on, the button beside the field asks it: the card has no second one. An answer that is not live waits under More.
        assertEquals(listOf("Same sentence offline"), AiCardText.readyButtons())
        assertEquals(listOf("Same sentence offline"), AiCardText.failureButtons())
        val card = listOf("src/main/java", "app/src/main/java").map { java.io.File("$it/com/yannabadie/spatialspeccopilot/content/AiCopilotCard.kt") }
            .first { it.isFile }.readText()
        val ready = card.substringAfter("AiPhase.READY -> {").substringBefore("fun AiProposalCard(")
        assertTrue("one button under the choice of the level", "SAME_SENTENCE_OFFLINE" in ready.substringBefore("if (moreOpen) {") && "ASK_GEMINI" !in card)
        assertFalse("before More is pressed", "Recorded" in ready.substringBefore("if (moreOpen) {"))
        assertTrue("under More", "AiRecordedAnswers(" in ready.substringAfter("if (moreOpen) {"))
        assertEquals(listOf("Cancel"), AiCardText.waitingButtons())

        assertEquals(
            "Each sentence you send goes to our server, then to Google's Gemini, with the sizes of the parts and your table. No picture of your room.",
            AiCardText.CONSENT_SUMMARY
        )
        val details = """
            Also sent: the positions of the parts, the two clearance rules, the change level you chose, the app version, and your judge code if you saved one. No image, no sound, no device identifier. Turn on sends one check that the service is available, without content. After that, only a press on a sentence or on Ask the AI sends something.
            Our server is a relay on Google Cloud, in the United States. It does not keep your sentence. To limit abuse, it keeps a scrambled form of your IP address in memory, never the address itself.
            Google's gemini-4-neon model answers. Google may store the request and the answer for up to 30 days to check for abuse. If its filters flag them, people at Google may read them.
            Do not type personal or confidential information. For users aged 18 and over.
            Turn the AI off at any time: one press, right here.
            Privacy policy: github.com/yannabadie/spatialspec-copilot (PRIVACY.md)
        """.trimIndent()
        assertEquals(details, AiCardText.CONSENT_DETAILS.joinToString("\n"))
        assertEquals("Everything else still works offline.", AiCardText.EVERYTHING_OFFLINE)
        assertEquals("What will be sent", AiCardText.WHAT_WILL_BE_SENT)
        assertEquals("Same sentence offline", AiCardText.SAME_SENTENCE_OFFLINE)
        assertEquals("Replay a recorded proposal", AiCardText.REPLAY_RECORDED)
        assertEquals("Turn off the AI", AiCardText.TURN_OFF_GEMINI)
        assertEquals("More", AiCardText.MORE)
        assertEquals("Save", AiCardText.SAVE)
        assertEquals("Clear", AiCardText.CLEAR)
    }

    @Test
    fun waitingCounterAndStopReasonTexts() {
        val readiness = AiCardText.askReadiness(
            state = SpatialSpecState(),
            session = AiSession(phase = AiPhase.READY),
            draft = "Give the avionics bay at least 45 mm of lateral clearance from the core.",
            isPlanning = false,
            liveAvailable = true
        )
        assertEquals("72/200", readiness.counter)
        assertEquals(72, readiness.cleaned.codePointCount(0, readiness.cleaned.length))
        assertTrue(readiness.enabled)
        assertFalse(readiness.stopReason)
        assertNotNull(readiness.requestJson)
        assertTrue(readiness.requestJson!!.contains("\"design_level\":1"))
        assertTrue(readiness.requestJson!!.contains("\"table_mm\":null"))

        val tooLong = "x".repeat(201)
        val longReadiness = AiCardText.askReadiness(
            SpatialSpecState(),
            AiSession(phase = AiPhase.READY),
            tooLong,
            isPlanning = false,
            liveAvailable = true
        )
        assertEquals("201/200", longReadiness.counter)
        assertFalse(longReadiness.enabled)
        assertNull(longReadiness.requestJson)

        val stopped = AiCardText.askReadiness(
            SpatialSpecState(),
            AiSession(phase = AiPhase.READY),
            "Get at least 45 to 50 mm between the bay and the core.",
            isPlanning = false,
            liveAvailable = true
        )
        assertTrue(stopped.stopReason)
        assertFalse(stopped.enabled)
        assertNull(stopped.requestJson)
        assertEquals(
            "Write each clearance as one minimum, in digits: “at least 45 mm”. Nothing was sent.",
            AiCardText.STOP_REASON
        )

        val revB = AiCardText.askReadiness(
            SpatialSpecState(designVariant = com.yannabadie.spatialspeccopilot.model.DesignVariant.REV_B_MITIGATED),
            AiSession(phase = AiPhase.READY),
            "Give the avionics bay at least 45 mm of lateral clearance.",
            isPlanning = false,
            liveAvailable = true
        )
        assertFalse(revB.enabled)

        val planning = AiCardText.askReadiness(
            SpatialSpecState(),
            AiSession(phase = AiPhase.READY),
            "Give the avionics bay at least 45 mm of lateral clearance.",
            isPlanning = true,
            liveAvailable = true
        )
        assertFalse(planning.enabled)

        val noTransport = AiCardText.askReadiness(
            SpatialSpecState(),
            AiSession(phase = AiPhase.READY),
            "Give the avionics bay at least 45 mm of lateral clearance.",
            isPlanning = false,
            liveAvailable = false
        )
        assertFalse(noTransport.enabled)

        assertEquals("Gemini is thinking… 12 s", AiCardText.waitingLine(12))
        assertEquals("Usually about 20 s. Stops at 55 s.", AiCardText.WAITING_HINT)
        assertEquals("LIVE · gemini-4-neon", AiCardText.WAITING_BADGE)
        assertEquals(
            "Gemini unavailable — no network. Nothing was changed.",
            AiFailure.NoNetwork.message
        )
    }

    @Test
    fun theBadgeSaysThatGeminiIsOnUntilSomethingIsAskedOrComputed() {
        val start = SpatialSpecState()
        val preset = "OFFLINE · PRESET"
        fun badge(phase: AiPhase, state: SpatialSpecState, source: String? = null, planning: Boolean = false) =
            AiCardText.modeBadge(AiSession(phase = phase), source, planning, state)

        assertEquals("Gemini is off", preset, badge(AiPhase.OFF, start))
        assertEquals("the consent text is open", preset, badge(AiPhase.ASKING_CONSENT, start))
        assertEquals("turned on, nothing asked yet", "GEMINI ON", badge(AiPhase.READY, start))
        val moved = SpatialSpecReducer.reduce(start, SpatialAction.ManuallyMoveAvionics(-0.01f, 0f))
        assertNotEquals(start.liveClearances.avnCore.marginMm, moved.liveClearances.avnCore.marginMm)
        assertEquals("a part moved by hand", "GEMINI ON", badge(AiPhase.READY, moved))

        val plan = SpatialAction.ExecuteCopilotPlan(
            intentId = "INT-BADGE",
            scenarioId = CopilotScenarioId.FULL_CLEARANCE_AUDIT,
            providerId = "offline-deterministic-v2",
            userPrompt = "Run a full clearance audit",
            headline = "Preset",
            rationale = "Preset",
            steps = listOf(SpatialAction.SetClearanceZones(true))
        )
        val answered = SpatialSpecReducer.reduce(start, plan)
        assertEquals("an offline answer keeps its name", preset, badge(AiPhase.READY, answered))
        assertEquals("LIVE · gemini-4-neon", badge(AiPhase.WAITING, start))
        assertEquals("RECORDED · gemini-4-neon", badge(AiPhase.READY, start, source = "RECORDED · gemini-4-neon"))
        assertEquals("PLANNING…", badge(AiPhase.READY, start, planning = true))
    }

    @Test
    fun understoodRulesUseSimpleWordsAndShowAlreadyMetLine() {
        val rec1 = proposalFor("REC-1")
        assertEquals(
            listOf(
                "Avionics bay ↔ core manifold, side to side: at least 45 mm",
                "LiDAR turret ↔ avionics bay, up and down: at least 30 mm"
            ),
            AiCardText.understoodLines(rec1).map { it.text }
        )
        assertTrue(AiCardText.understoodLines(rec1).all { it.tone == AiCardTone.DEFAULT })

        val rec3 = proposalFor("REC-3")
        assertEquals(
            listOf("LiDAR turret ↔ avionics bay, up and down: at least 110 mm"),
            AiCardText.understoodLines(rec3).map { it.text }
        )

        val p09c = proposalFor("P09-c")
        val lines = AiCardText.understoodLines(p09c)
        assertEquals(
            listOf(
                "Berthing collar ↔ LiDAR turret, up and down: at least 110 mm",
                "Already met before any move. Check that this is the gap you meant."
            ),
            lines.map { it.text }
        )
        assertEquals(AiCardTone.AMBER, lines.last().tone)
    }

    @Test
    fun proposedMovesShowUnitsDirectionAndBracketOrDesignKind() {
        val rec1 = proposalFor("REC-1")
        val rec1Moves = AiCardText.proposedMoveLines(rec1)
        assertEquals(
            listOf(
                "Avionics bay: 26 mm away from the core, 18 mm down · design change",
                "LiDAR turret: 8 mm up · bracket travel"
            ),
            rec1Moves.map { it.text }
        )

        val rec2 = proposalFor("REC-2")
        assertEquals(
            listOf(
                "Avionics bay: 12 mm away from the core · bracket travel",
                "LiDAR turret: 8 mm up · bracket travel"
            ),
            AiCardText.proposedMoveLines(rec2).map { it.text }
        )

        val recordedRec1 = recordedProposal("REC-1")
        assertEquals(
            listOf("Avionics bay: 25.5 mm away from the core, 25 mm down · design change"),
            AiCardText.proposedMoveLines(recordedRec1).map { it.text }
        )
    }

    /** Four lines gave the same two measurements twice, and a refused distance was a "WARN". */
    @Test
    fun geometryCheckHasOneLinePerGapWithWhatWasAskedAndTheRule() {
        val rec1 = proposalFor("REC-1")
        assertEquals(
            listOf(
                "Cable gap 19.5 → 45.5 mm · asked 45 · rule 30 · PASS",
                "LiDAR gap 5.0 → 31.0 mm · asked 30 · rule 25 · PASS"
            ),
            AiCardText.geometryCheckLines(rec1).map { it.text }
        )
        assertTrue(AiCardText.geometryCheckLines(rec1).all { it.tone == AiCardTone.GREEN })
        // A refusal gives the distance it reached, and what it was asked for.
        assertEquals(
            listOf(
                "LiDAR gap 5.0 → 83.0 mm · asked 110 · rule 25 · NOT MET",
                "Cable gap 19.5 → 19.5 mm · rule 30 · NOT MET"
            ),
            AiCardText.geometryCheckLines(proposalFor("REC-3")).map { it.text }
        )
        // A gap that the plan has no rule for keeps the names of its two parts.
        assertEquals(
            "Berthing collar ↔ LiDAR turret 205.1 → 205.1 mm · asked 110 · PASS",
            AiCardText.geometryCheckLines(proposalFor("P09-c")).first().text
        )
        for (id in listOf("REC-1", "REC-2", "REC-3", "P08-b", "P08-c", "P09-a", "P09-c", "T1", "T2", "T3")) {
            val lines = AiCardText.geometryCheckLines(proposalFor(id)).map { it.text }
            assertEquals("$id: one line per gap", lines.size, lines.map { it.substringBefore(" mm").substringBefore(" →").substringBeforeLast(" ") }.toSet().size)
            for (line in lines) {
                val reached = line.substringAfter("→ ").substringBefore(" mm").toFloat()
                val wanted = Regex("(?:asked|rule) ([0-9.]+)").findAll(line).map { it.groupValues[1].toFloat() }.toList()
                assertEquals("$id: $line", if (wanted.all { reached >= it }) "PASS" else "NOT MET", line.substringAfterLast(" · "))
            }
        }
    }

    @Test
    fun refusalsUseExactMessagesInTableOrder() {
        val p08b = proposalFor("P08-b")
        assertEquals(
            listOf("Refused: the proposal moves a part beyond the bracket limits."),
            AiCardText.refusalLines(p08b).map { it.text }
        )
        val designLimits = AiCardText.refusalLines(
            p08b.copy(ai = p08b.ai!!.copy(designLevel = 2))
        ).map { it.text }
        assertEquals(
            listOf("Refused: the proposal moves a part beyond the design limits."),
            designLimits
        )

        assertEquals(
            listOf("No geometry change proposed. Ask for a gap, or use the controls below for a cut or another view."),
            AiCardText.refusalLines(proposalFor("T2")).map { it.text }
        )

        assertEquals(
            listOf(
                "Refused: this makes an existing clearance worse: " +
                    "avionics bay ↔ core manifold, 19.5 → 14.5 mm."
            ),
            AiCardText.refusalLines(proposalFor("T1")).map { it.text }
        )

        assertEquals(
            listOf(
                "Refused: best possible 83.0 mm, you asked for 110.0 mm (27.0 mm short)."
            ),
            AiCardText.refusalLines(proposalFor("P09-a")).map { it.text }
        )

        val p08c = proposalFor("P08-c")
        assertEquals(
            listOf(
                "Refused: best possible 31.5 mm, you asked for 40.0 mm (8.5 mm short).",
                "Allow redesign could reach 109.5 mm."
            ),
            AiCardText.refusalLines(p08c).map { it.text }
        )
        assertEquals(AiCardTone.RED, AiCardText.refusalLines(p08c).first().tone)
        assertEquals(AiCardTone.AMBER, AiCardText.refusalLines(p08c).last().tone)

        // TARGET_NOT_MET with a reachable best gap uses the "these moves give…" wording.
        val fixture = AiTestFixtures.case("P08-c")
        val exchange = fixture.exchange.copy(level = DesignLevel.ALLOW_REDESIGN)
        val verification = ProposalVerifier.verify(exchange.sentence, exchange.level, fixture.request)
        val reachable = AiProposalBuilder.build(
            SpatialSpecState(),
            exchange,
            fixture.request,
            verification
        ).proposal
        assertEquals(
            listOf(
                "Refused: these moves give 31.5 mm, you asked for 40.0 mm. " +
                    "This gap alone could reach 109.5 mm. Ask again."
            ),
            AiCardText.refusalLines(reachable).map { it.text }
        )

        // TARGET_NOT_MET without any requested rule.
        val noRulesRequest = ChangeRequest(
            moves = listOf(AiMove(PartId.AVIONICS_BAY, 0.0, 20.0, 0.0)),
            rules = emptyList(),
            view = com.yannabadie.spatialspeccopilot.model.AiView.NONE,
            assumptions = emptyList(),
            feasibleClaim = true,
            explanation = "Move the bay up."
        )
        val noRulesExchange = fixture.exchange.copy(
            level = DesignLevel.ALLOW_REDESIGN,
            sentence = "Move the avionics bay up."
        )
        val noRulesVerified = ProposalVerifier.verify(
            noRulesExchange.sentence,
            noRulesExchange.level,
            noRulesRequest
        )
        val noRulesProposal = AiProposalBuilder.build(
            SpatialSpecState(),
            noRulesExchange,
            noRulesRequest,
            noRulesVerified
        ).proposal
        assertTrue(
            AiCardText.refusalLines(noRulesProposal).map { it.text }
                .contains("Refused: these moves do not fix any failing clearance.")
        )

        assertEquals(
            listOf(
                "Refused: “22 mm” is in your sentence but not in the answer. " +
                    "Rephrase with clearances only."
            ),
            AiCardText.refusalLines(proposalFor("T3")).map { it.text }
        )

        val rec1 = proposalFor("REC-1")
        val overflow = rec1.copy(
            ai = rec1.ai!!.copy(
                verdict = AiVerdict.REJECTED,
                refusals = listOf(AiRefusal.ROOM_OVERFLOW, AiRefusal.TARGET_NOT_MET)
            )
        )
        val overflowLines = AiCardText.refusalLines(overflow).map { it.text }
        assertTrue(
            overflowLines.contains(
                "Refused: this does not fit on your table. The geometry itself was not refused."
            )
        )
        // TARGET_NOT_MET appears before ROOM_OVERFLOW (table order), regardless of input order.
        val targetIndex = overflowLines.indexOfFirst { it.contains("you asked for") }
        val roomIndex = overflowLines.indexOf(
            "Refused: this does not fit on your table. The geometry itself was not refused."
        )
        assertTrue(targetIndex in 0 until roomIndex)
    }

    @Test
    fun badgesRecordedMarkerAssumptionsVerdictAndApplyAbsence() {
        val live = proposalFor("REC-1", AiSource.LIVE)
        val liveAi = live.ai!!
        assertEquals("LIVE · gemini-4-neon", AiCardText.sourceBadge(liveAi))
        assertNull(AiCardText.recordedCaptureLine(liveAi))
        assertNull(AiCardText.recordedDisclaimer(liveAi))
        assertNull("a live answer was asked with the setting on screen", AiCardText.recordedLevelLine(liveAi))
        assertEquals(listOf("Apply", "Dismiss"), AiCardText.actionLabels(live))

        val recorded = recordedProposal("REC-1")
        val recordedAi = recorded.ai!!
        assertEquals("RECORDED · gemini-4-neon", AiCardText.sourceBadge(recordedAi))
        assertEquals(
            "RECORDED · gemini-4-neon · captured 22 Dec 2026",
            AiCardText.recordedCaptureLine(recordedAi)
        )
        assertEquals(
            "Not a live answer. The geometry check runs now, on this device.",
            AiCardText.recordedDisclaimer(recordedAi)
        )
        assertEquals("Recorded with: Allow redesign", AiCardText.recordedLevelLine(recordedAi))
        assertEquals("Recorded with: Bracket only", AiCardText.recordedLevelLine(recordedProposal("REC-2").ai!!))
        assertEquals("Recorded with: Allow redesign", AiCardText.recordedLevelLine(recordedProposal("REC-3").ai!!))
        assertEquals(listOf("Apply", "Dismiss"), AiCardText.actionLabels(recorded))

        val fixtureDate = liveAi.copy(capturedAtUtc = "2027-01-06T10:12:31Z")
        assertEquals("6 Jan 2027", AiCardText.capturedDate(fixtureDate.capturedAtUtc))

        val rejected = recordedProposal("REC-3")
        assertEquals(
            listOf("Close"),
            AiCardText.actionLabels(rejected)
        )
        assertFalse(AiCardText.actionLabels(rejected).contains("Apply"))
        assertFalse(AiCardText.hasApply(rejected.ai!!))
        assertFalse(
            AiCardText.proposalCardButtons(rejected).contains("Apply")
        )

        val partial = recordedProposal("REC-2")
        assertEquals(
            listOf(
                "Bend room refers to the X-axis gap between AVIONICS_BAY and CORE_MANIFOLD."
            ),
            AiCardText.assumptions(partial.ai!!)
        )
        assertEquals(
            "Gemini says: “" + partial.ai!!.explanation + "”",
            AiCardText.saysLine(partial.ai!!)
        )
        assertEquals(
            "Starts from the original Rev A layout.",
            AiCardText.startsFromLine()
        )

        val pinned = proposalFor("REC-3")
        val pinnedAi = pinned.ai!!.copy(feasibleClaim = true, viewClampedByRoom = true)
        val pinnedProposal = pinned.copy(ai = pinnedAi)
        assertEquals(
            "Gemini expected this to work. The geometry check disagrees.",
            AiCardText.disagreementLine(pinnedProposal)
        )
        assertEquals("CLAMPED BY ROOM", AiCardText.viewClampedLine(pinnedProposal))
        assertNull(AiCardText.disagreementLine(live))
        assertNull(AiCardText.viewClampedLine(live))

        val p09c = proposalFor("P09-c")
        assertEquals(
            "Gemini expected this to work. The geometry check disagrees.",
            AiCardText.disagreementLine(
                p09c.copy(ai = p09c.ai!!.copy(verdict = AiVerdict.REJECTED, feasibleClaim = true))
            )
        )

        val movedBay = SpatialSpecState(
            manualAvionicsOffsetXMeters = -0.01f,
            manualAvionicsOffsetYMeters = -0.005f
        )
        for (ai in AiVerdict.entries.map { liveAi.copy(verdict = it) }) {
            val said = if (ai.verdict == AiVerdict.REJECTED) emptyList() else listOf("Apply replaces your manual move.")
            assertEquals("${ai.verdict}", said, AiCardText.beforeApply(live.copy(ai = ai), movedBay))
            assertEquals("${ai.verdict}", emptyList<String>(), AiCardText.beforeApply(live.copy(ai = ai), SpatialSpecState()))
        }

        val meta = AiCardText.metaLine(liveAi)
        assertTrue(meta.contains("gemini-4-neon"))
        assertTrue(meta.contains("16.8 s"))
        assertTrue(meta.contains("prompt_id eafd01b1923c39c5"))
        assertTrue(meta.contains("request_id b1f7c9e2"))
        assertEquals("What Gemini received", AiCardText.WHAT_RECEIVED)
        assertEquals("What Gemini returned", AiCardText.WHAT_RETURNED)
    }

    /** A wall of code came right under `Apply`: viewers looked at it, not at the part. */
    @Test
    fun theRequestAndTheAnswerOpenWithOnePress() {
        assertEquals(listOf("Show request and answer", "Hide request and answer"), listOf(false, true).map(AiCardText::exchangeButton))
        val card = listOf("src/main/java", "app/src/main/java").map { java.io.File("$it/com/yannabadie/spatialspeccopilot/content/AiCopilotCard.kt") }
            .first { it.isFile }.readText().substringAfter("fun AiProposalCard(").substringBefore("@Composable")
        val (closed, open) = card.substringBefore("if (exchangeOpen) {") to card.substringAfter("if (exchangeOpen) {", "")
        assertFalse("closed at first", "AiGlassBox(" in closed)
        assertTrue("both, once open", "AiCardText.WHAT_RECEIVED" in open && "AiCardText.WHAT_RETURNED" in open)
        assertTrue("a new proposal comes closed", "remember(ai.requestId) { mutableStateOf(false) }" in closed)
    }

    @Test
    fun sameSentenceOfflineIsATwoColumnComparison() = runBlocking {
        val fixture = AiTestFixtures.case("REC-1", source = AiSource.RECORDED)
        val proposal = proposalFor("REC-1")
        val offline = OfflineGeometryCopilotClient().generatePlan(
            SpatialCopilotRequest.fromState(SpatialSpecState(), fixture.exchange.sentence)
        )
        val beforeAnswer = AiCardText.comparison(SpatialSpecState(), offline, null)
        assertEquals(
            listOf(
                "Clearance envelopes on",
                "Selects the avionics bay",
                "Geometry changed: no"
            ),
            beforeAnswer.offlineLines
        )
        assertTrue(beforeAnswer.geminiLines.isEmpty())

        val answered = AiCardText.comparison(SpatialSpecState(), offline, proposal)
        assertEquals(beforeAnswer.offlineLines, answered.offlineLines)
        assertEquals(
            listOf(
                "Avionics bay 26 mm away from the core, 18 mm down",
                "LiDAR turret 8 mm up",
                "Geometry changed: yes · VERIFIED"
            ),
            answered.geminiLines
        )
        assertEquals("Offline parser", AiCardText.OFFLINE_HEADER)
        assertEquals("Gemini, checked on device", AiCardText.GEMINI_HEADER)
    }

    /** « SET_YAW(-18) » and « SET_SURFACE_OFFSET(+0.00, +0.00) » stood in the column: a person reads it. */
    @Test
    fun theOfflineColumnIsWrittenInWords() {
        val seated = G4Fixtures.livingSeated()
        val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(seated, "Rotate 45"))
        val words = listOf(
            SpatialAction.SetTurntableYaw(-18f) to "Turns the module",
            SpatialAction.RotateTurntable(45f) to "Turns the module",
            SpatialAction.SetSurfaceOffset(0f, 0f) to "Moves the module to the middle of the table",
            SpatialAction.SetSurfaceOffset(0.1f, 0f) to "Moves the module on the table",
            SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD)) to "Shows only the avionics bay and the core manifold",
            SpatialAction.SetIsolation(emptyList()) to "Shows every part",
            SpatialAction.SnapToSurface() to "Puts the module on the table",
            SpatialAction.FloatInStage to "Takes the module off the table",
            SpatialAction.ResetWorkspace to "Resets the stage",
            SpatialAction.SetExplodeFactor(0.35f) to "Exploded view 35%"
        )
        for ((step, text) in words) {
            val lines = AiCardText.comparisonOfflineLines(seated, answer.copy(actions = listOf(step)))
            assertEquals(step.toDslString(), listOf(text, "Geometry changed: no"), lines)
        }
    }

    @Test
    fun preferencesNeverReadTheLegacyConsentKey() {
        val repo = listOf(File(".."), File(".")).first { File(it, "app/src/main").isDirectory }
        val aiDir = File(repo, "app/src/main/java/com/yannabadie/spatialspeccopilot/copilot/ai")
        val sources = aiDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() +
            File(repo, "app/src/main/java/com/yannabadie/spatialspeccopilot/content/AiCopilotCard.kt").let(::listOf)
        val text = sources.joinToString("\n") { it.readText() }
        assertFalse(text.contains("copilot_debug_consent"))
        assertTrue(text.contains("consent_v1"))
    }
}
