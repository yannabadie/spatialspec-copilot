package com.yannabadie.spatialspeccopilot

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.yannabadie.spatialspeccopilot.content.AiCardTone
import com.yannabadie.spatialspeccopilot.content.MainButtonKind
import com.yannabadie.spatialspeccopilot.content.MainInputs
import com.yannabadie.spatialspeccopilot.content.MainPage
import com.yannabadie.spatialspeccopilot.content.MainPath
import com.yannabadie.spatialspeccopilot.content.MainPress
import com.yannabadie.spatialspeccopilot.content.MainScreen
import com.yannabadie.spatialspeccopilot.content.MainStage
import com.yannabadie.spatialspeccopilot.content.MainStep
import com.yannabadie.spatialspeccopilot.content.after
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiProposalBuilder
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.copilot.ai.ReadyRequest
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.MainPanel
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SceneVerdictTone
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** One object, one sign, one card: what is written at each step of the way that everybody takes. */
class MainScreenTest {
    private fun SpatialSpecState.then(vararg actions: SpatialAction) = actions.fold(this) { state, action -> SpatialSpecReducer.reduce(state, action) }
    private fun SpatialSpecState.pulled(xMm: Float, yMm: Float, drag: Int = 1) = then(SpatialAction.ManuallyMoveAvionics(xMm / 1000f, yMm / 1000f, SpatialInputModality.GAZE_PINCH, drag))
    private fun SpatialSpecState.replays(id: String) = then((if (id.startsWith("REC")) AiTestFixtures.recorded(id) else AiTestFixtures.kept(id)).replay(this)!!)

    private val living = G4Fixtures.livingSeated()
    private val leftEdge = living.then(SpatialAction.TranslateOnSurface(-1f, 0f, drag = 1))
    private val small = G4Fixtures.bedroomSeated()
    private val on = AiSession(phase = AiPhase.READY)
    private fun live(state: SpatialSpecState, path: MainPath = MainPath(), session: AiSession = on) = MainInputs(state, session, path, liveAvailable = true)

    /** An answer that the AI could give, with these moves and rules. */
    private fun SpatialSpecState.answered(sentence: String, moves: List<AiMove>, rules: List<AiRule>, view: AiView = AiView.NONE): SpatialSpecState {
        val request = ChangeRequest(moves, rules, view, emptyList(), true, "")
        val exchange = AiTestFixtures.kept("ASK-1").exchange().copy(source = AiSource.LIVE, sentence = sentence)
        return then(AiProposalBuilder.build(this, exchange, request, ProposalVerifier.verify(sentence, DesignLevel.ALLOW_REDESIGN, request)))
    }

    private fun bay(x: Double, y: Double = 0.0) = AiMove(PartId.AVIONICS_BAY, x, y, 0.0)
    private fun cable(mm: Double) = AiRule(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, mm, "")
    private fun lidar(mm: Double) = AiRule(PartId.LIDAR_DOME, PartId.AVIONICS_BAY, SectionAxis.Y_AXIAL, mm, "")

    private val floating = SpatialSpecState()
    private val refusedRoom = floating.then(SpatialAction.SurfacePermissionLost)
    private val far = floating.then(
        SpatialAction.UpdateViewerPose(0f, 0f, true),
        SpatialAction.SyncSurfaceProbeOutcome(
            capabilities = living.surfaceCapabilities!!, surface = SceneSurfaceCatalog.referenceFallbackTabletop, fallbackReason = "TABLE_TOO_FAR",
            discoveryState = SurfaceDiscoveryState.TABLE_TOO_FAR, tableCandidates = emptyList(), rejectedTableDistanceMeters = 3.6f, farTable = AiTestFixtures.table(cx = 0.4f, cz = -3.6f)
        )
    )

    /** Every step that a person can meet without the engineer's tools. */
    private val steps: Map<String, MainInputs> = linkedMapOf(
        "start" to live(floating, session = AiSession()),
        "search" to live(floating).copy(searching = true),
        "too far" to live(far, session = AiSession()),
        "room refused" to live(refusedRoom, session = AiSession()),
        "no table" to live(floating.then(SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.GRANTED), SpatialAction.SnapToSurface()), session = AiSession()),
        "table lost" to live(living.then(SpatialAction.SurfaceLost)),
        "without a table" to live(refusedRoom, MainPath(withoutTable = true)),
        "on the table" to live(living, session = AiSession()),
        "on the table, no relay in this build" to MainInputs(living),
        "box pulled out" to live(living.pulled(-14f, 0f)),
        "box pulled down" to live(living.pulled(0f, -22f)),
        "box right" to live(living.pulled(-14f, -22f)),
        "module stopped at the edge" to live(leftEdge),
        "consent" to live(living, MainPath(page = MainPage.LIVE), AiSession(phase = AiPhase.ASKING_CONSENT)),
        "requests" to live(living, MainPath(page = MainPage.LIVE)),
        "recorded requests" to live(living, MainPath(page = MainPage.RECORDED), AiSession()),
        "no network" to live(living, MainPath(page = MainPage.LIVE), on.copy(failure = AiFailure.NoNetwork)),
        "writing" to live(living, MainPath().after(MainPress.Correct("A gloved hand needs 60 mm between the black box and the blue column."))),
        "writing one's own" to live(living, MainPath().after(MainPress.AskTheAi).after(MainPress.Write)),
        "thinking" to live(living, MainPath(page = MainPage.LIVE, draft = ReadyRequest.GLOVE.sentence), on.copy(phase = AiPhase.WAITING)),
        "not here" to live(leftEdge.replays("ASK-1"), session = AiSession()),
        "not here, the lid" to live(leftEdge.replays("ASK-2"), session = AiSession()),
        "not here, the launch" to live(leftEdge.replays("ASK-3"), session = AiSession()),
        "right" to live(living.replays("ASK-1"), session = AiSession()),
        "right, the lid" to live(living.replays("ASK-2"), session = AiSession()),
        "right, the launch" to live(living.replays("ASK-3"), session = AiSession()),
        "right, after a pull" to live(living.pulled(-6f, 0f).replays("ASK-1")),
        "too much" to live(living.replays("REC-3"), session = AiSession()),
        "too much, assumed" to live(living.answered(ReadyRequest.GLOVE.sentence, listOf(bay(-90.0, -20.0)), listOf(cable(110.0)))),
        "applied" to live(living.replays("ASK-1").then(SpatialAction.ConfirmCopilotProposal)),
        "saved" to live(living.replays("ASK-1").then(SpatialAction.ConfirmCopilotProposal, SpatialAction.RequestSignOffExport)),
        "small table" to live(small, session = AiSession()),
        "small table, thinking" to live(small, MainPath(page = MainPage.LIVE, draft = ReadyRequest.GLOVE.sentence), on.copy(phase = AiPhase.WAITING)),
        "small table, answer" to live(small.replays("ASK-1"), session = AiSession()),
        "small table, what fits" to live(small.then(*MainScreen.whatFits(small)!!.second.toTypedArray()), session = AiSession()),
        "small table, answer applied" to live(small.replays("ASK-1").then(SpatialAction.ConfirmCopilotProposal), session = AiSession())
    )

    /** The rule of the count made on the screens: a run of characters with a letter or a digit. */
    private fun count(texts: List<String>): Int = texts.sumOf { text -> text.split(Regex("\\s+")).count { word -> word.any { it.isLetterOrDigit() } } }

    /** Once a person looked down at the module, version 1.1 had five panels at least, and 188 to 345 words. The sign and the card are the only two panels here; the labels stand on the module. */
    @Test
    fun neverMoreThanSixtyWordsAtOnce() {
        val counts = steps.mapValues { (_, inputs) -> count(MainScreen.words(inputs)) }
        println(counts.entries.joinToString("\n") { "WORDS ${it.key}: ${it.value} · ${MainScreen.words(steps.getValue(it.key)).joinToString(" | ")}" })
        for ((name, words) in counts) assertTrue("$name: $words words: ${MainScreen.words(steps.getValue(name))}", words <= 60)
    }

    /** No name of a rule, of a file, of a model or of a level, and no word that only the engineers of the module know. */
    @Test
    fun everyWordIsAWordOfEveryday() {
        val strange = Regex("""\b(R[12]|G[12]|AVN|OPT|REC|ASK-\d|L[12]|Rev|JSON|prompt|hash|id|gemini|avionics|manifold|clearance|bay|core|radiator collar|turntable|explode|gesture)\b|[{}\[\]_]|[a-f0-9]{8}""", RegexOption.IGNORE_CASE)
        for ((name, inputs) in steps) for (text in MainScreen.words(inputs)) {
            if (MainScreen.step(inputs) == MainStep.CONSENT) continue            // who receives the sentence is said by name
            assertFalse("$name: « $text »", strange.containsMatchIn(text))
            assertFalse("$name: « $text »", text.contains("null") || text.contains("  ") || text.isBlank() && text.isNotEmpty())
        }
        val consent = MainScreen.words(steps.getValue("consent")).joinToString(" ")
        for (said in listOf("our server", "Google's Gemini", "No picture of your room", "30 days", "18 and over")) assertTrue(said, said in consent)
    }

    /** The table of the reference quotes these screens: what it writes in bold or as code is there, letter for letter. */
    @Test
    fun theReferenceQuotesTheScreen() {
        fun plain(text: String) = text.replace('’', '\'').replace(Regex("\\s+"), " ")
        val page = listOf(File("../docs/REFERENCE.md"), File("docs/REFERENCE.md")).first { it.isFile }.readText().substringAfter("\n## The first screen\n").substringBefore("\n## ")
        val screens = steps.values.joinToString(" | ") { plain(MainScreen.words(it).joinToString(" | ")) }
        val quotes = Regex("""\*\*(.+?)\*\*|`([^`]+)`""").findAll(page.lines().filter { it.startsWith("| ") }.joinToString("\n")).map { plain(it.groupValues.drop(1).joinToString("")) }.toSet()
        assertTrue("the table is there: ${quotes.size}", quotes.size > 30)
        for (quote in quotes) assertTrue("« $quote » is not on the screen", quote in screens)
    }

    @Test
    fun oneButtonStandsOutAtEachStep() {
        for ((name, inputs) in steps) {
            val card = MainScreen.card(inputs)
            assertTrue("$name: ${card.buttons.count { it.kind == MainButtonKind.MAIN }} main buttons", card.buttons.count { it.kind == MainButtonKind.MAIN } <= 1)
            assertEquals("$name: the same button twice", card.buttons.size, card.buttons.map { it.text }.toSet().size)
            assertTrue("$name: a way on", card.step in setOf(MainStep.SEARCHING) || card.buttons.any { it.enabled } || card.writes && inputs.path.draft.isEmpty())
        }
    }

    @Test
    fun theFirstCardHasOneButtonAndOneLine() {
        val card = MainScreen.card(steps.getValue("start"))
        assertEquals(listOf("Place it on my table"), card.buttons.map { it.text })
        assertEquals(listOf("Uses the shape of your room.", "No picture leaves your headset."), card.lines.flatMap { it.text.lines() })
        assertFalse("no switch yet", card.tools)
        assertFalse("no sign in the air", MainScreen.sign(steps.getValue("start")).visible)
        assertEquals("both gaps are read on the module already", 2, MainScreen.labels(steps.getValue("start")).size)
        assertFalse(MainScreen.invitesToPull(steps.getValue("start")))
    }

    @Test
    fun onTheTableTheSignSaysWhatIsWrongAndTheCardWhatToDo() {
        val table = steps.getValue("on the table")
        assertEquals("2 gaps are too small" to "The module fits your table", MainScreen.sign(table).let { it.primary to it.secondary })
        assertEquals("Pull the black box out,\nor ask the AI.", MainScreen.card(table).title)
        assertEquals(listOf("Ask the AI", "Replay a recorded answer"), MainScreen.card(table).buttons.map { it.text })
        assertTrue(MainScreen.card(table).tools)
        assertEquals("without a relay nothing promises a live answer", listOf("Replay a recorded answer"), MainScreen.card(steps.getValue("on the table, no relay in this build")).buttons.map { it.text })
    }

    /** « Pull » stands on the box until somebody has done it. */
    @Test
    fun theInvitationGoesOnceTheBoxWasPulled() {
        assertTrue(MainScreen.invitesToPull(live(living)))
        assertTrue("while the AI thinks, the hands are free", MainScreen.invitesToPull(steps.getValue("thinking")))
        val pulled = living.pulled(-2f, 0f)
        assertFalse(MainScreen.invitesToPull(live(pulled)))
        assertFalse("nor over an answer", MainScreen.invitesToPull(steps.getValue("right")))
        assertFalse("sliding the module is not pulling the box", living.then(SpatialAction.TranslateOnSurface(0.02f, 0f, drag = 4)).boxWasPulled)
    }

    /** In the emulator « Start again » put the box back, but « Pull » and its chevrons stayed away for good. This is the way that was taken there. */
    @Test
    fun startAgainShowsHowToPullAgain() {
        fun again(state: SpatialSpecState) = state.then(*MainScreen.fromTheStart(state).toTypedArray())
        fun invites(state: SpatialSpecState, path: MainPath = MainPath()): Boolean {
            val stage = MainStage.of(live(state, path))
            assertEquals("the word and the chevrons go together", stage.scene.invites, MainPanel.PULL in stage.shown)
            assertEquals("and the word is counted", stage.scene.invites, "Pull" in MainScreen.words(live(state, path)))
            return stage.scene.invites
        }
        val pulled = living.pulled(-12.3f, 0f)
        assertFalse(invites(pulled))
        val first = again(pulled)
        assertTrue("the box is back in its place", invites(first))
        val edge = first.then(SpatialAction.TranslateOnSurface(-1f, 0f, drag = 2))
        assertTrue("the module slid to the edge, the box is still to be pulled", invites(edge))

        var slid = edge.replays("ASK-1")
        while (slid.refusedHere) slid = slid.then(SpatialAction.TranslateOnSurface(0.004f, 0f, drag = 3))
        val second = again(slid.then(SpatialAction.ConfirmCopilotProposal))
        assertTrue("after an answer was applied", invites(second))
        val tooMuch = second.replays("REC-3")
        assertFalse("not over an answer", invites(tooMuch))
        val closed = tooMuch.then(SpatialAction.DismissCopilotProposal)
        assertTrue("once it is closed", invites(closed))
        assertTrue("and after a look at the engineer's tools", invites(closed.then(SpatialAction.SetEngineerTools(true), SpatialAction.SetEngineerTools(false))))
        assertFalse("one more pull is enough", invites(second.pulled(-2f, 0f, drag = 9)))
        assertTrue("without a table too", invites(again(floating.pulled(-12.3f, 0f)), MainPath(withoutTable = true)))
    }

    /** 13 readers of 20 pulled the box on a table too small for the module, because the word was there. The size comes first: the card has the button for it. */
    @Test
    fun aTableTooSmallDoesNotInviteToPull() {
        for (name in listOf("small table", "small table, thinking")) {
            val inputs = steps.getValue(name)
            val stage = MainStage.of(inputs)
            assertFalse(name, stage.scene.invites)
            assertFalse("$name: neither the word nor the chevrons", MainPanel.PULL in stage.shown || "Pull" in MainScreen.words(inputs))
            assertEquals("$name: the two gaps are still read", 2, stage.labels.size)
        }
        assertEquals("Show only the 2 parts in conflict" to MainButtonKind.MAIN, MainScreen.card(steps.getValue("small table")).buttons.first().let { it.text to it.kind })
        assertTrue("on a table that holds the module, it is there", MainScreen.invitesToPull(steps.getValue("on the table")))
        assertTrue("at its edge too", MainScreen.invitesToPull(steps.getValue("module stopped at the edge")))
    }

    @Test
    fun theCardTellsWhichWayIsLeftToPull() {
        assertEquals("Now pull it down, or ask the AI.", MainScreen.card(steps.getValue("box pulled out")).title)
        assertEquals("Now pull it out, or ask the AI.", MainScreen.card(steps.getValue("box pulled down")).title)
        assertEquals("1 gap is too small", MainScreen.sign(steps.getValue("box pulled out")).primary)
        val right = steps.getValue("box right")
        assertEquals("Both gaps are right" to SceneVerdictTone.GREEN, MainScreen.sign(right).let { it.primary to it.tone })
        assertEquals("Both gaps are wide enough.", MainScreen.card(right).title)
        assertEquals("Save a report", MainScreen.card(right).buttons.first().text)
    }

    /** The scene of the guide. The first line is what the AI assumed, then the moves; what fails is the place, and `Apply` waits. */
    @Test
    fun theAnswerIsRightAndThePlaceIsNot() {
        val refused = steps.getValue("not here")
        assertEquals("NOT HERE" to "The answer is right. The place is not.", MainScreen.sign(refused).let { it.primary to it.secondary })
        val card = MainScreen.card(refused)
        assertEquals("recorded 28 Dec 2026", card.note)
        assertEquals(listOf("The AI assumed 100 mm for a gloved hand.", "Black box: 80.5 mm out, 20 mm down."), card.lines.map { it.text })
        assertEquals(listOf("Cable gap" to true, "LiDAR gap" to true, "This place" to false), card.checks.map { it.text to it.ok })
        assertFalse(card.buttons.first { it.press == MainPress.Apply }.enabled)

        var slid = leftEdge.replays("ASK-1")
        while (slid.refusedHere) slid = slid.then(SpatialAction.TranslateOnSurface(0.004f, 0f, drag = 2))
        val right = MainScreen.card(live(slid))
        assertTrue("one thing to do at a time", card.buttons.map { it.text } == listOf("Apply", "Close") && right.buttons.any { it.text == "Too tight? Say how much." })
        assertTrue("the same answer, a few centimetres further", right.buttons.first { it.press == MainPress.Apply }.enabled)
        assertEquals("This answer works", MainScreen.sign(live(slid)).primary)
        assertEquals("nothing else is new on it", card.lines.map { it.text } + "Not moved yet.", right.lines.map { it.text })
        val applied = live(slid.then(SpatialAction.ConfirmCopilotProposal))
        assertEquals("Done. The box has moved.", MainScreen.card(applied).title)
        assertEquals("Both gaps are right", MainScreen.sign(applied).primary)
    }

    /**
     * Before `Apply`, 9 readers of 20 took the green frame for the part that moves, and 8 could not tell whether it had moved already: the gaps in green
     * are those of the answer. The card names the part by its colour, and says that it still stands where it was.
     */
    @Test
    fun anAnswerThatWorksHasNotMovedAnythingYet() {
        fun said(name: String) = MainScreen.card(steps.getValue(name)).lines.map { it.text to it.tone }
        for (name in listOf("right", "right, the lid", "right, the launch", "small table, answer")) {
            assertTrue("$name: ${said(name)}", said(name)[1].first.startsWith("Black box: "))
            assertEquals(name, listOf("Not moved yet." to AiCardTone.DEFAULT), said(name).drop(2))
        }
        assertEquals("a hand has moved it: what `Apply` does with that", listOf("Apply replaces your own move." to AiCardTone.AMBER), said("right, after a pull").drop(2))
        for (name in listOf("not here", "too much", "too much, assumed", "applied")) assertFalse(name, said(name).any { (text, _) -> "moved yet" in text || "your own move" in text })
        fun card(moves: List<AiMove>, vararg rules: AiRule) = MainScreen.card(live(living.answered("At least 83 mm under the LiDAR.", moves, rules.toList()))).lines.map { it.text }
        assertEquals("two parts", listOf("Black box: 70 mm down. LiDAR: 8 mm up.", "Not moved yet."), card(listOf(bay(0.0, -70.0), AiMove(PartId.LIDAR_DOME, 0.0, 8.0, 0.0)), lidar(83.0)))
        val already = MainScreen.card(live(living.answered("At least 10 mm for the cable.", emptyList(), listOf(cable(10.0)))))
        assertEquals("nothing to move, nothing to wait for", listOf("This is already so: nothing has to move."), already.lines.map { it.text })
    }

    /** A refusal is as clear as a success: what was wanted, the most that the design allows, and where this number comes from. */
    @Test
    fun aRefusalByThePartSaysHowFarTheDesignGoes() {
        val asked = MainScreen.card(steps.getValue("too much"))
        assertEquals(listOf("You asked for 110 mm.", "83.0 mm is the most this design allows: box 70 mm lower, LiDAR 8 mm higher."), asked.lines.map { it.text })
        assertTrue(asked.lines.all { it.tone == AiCardTone.RED })
        assertEquals("recorded 22 Dec 2026", asked.note)
        assertTrue("nothing to apply", asked.buttons.none { it.press == MainPress.Apply })
        assertEquals("This cannot be done" to "Nothing was changed.", MainScreen.sign(steps.getValue("too much")).let { it.primary to it.secondary })
        val assumed = MainScreen.card(steps.getValue("too much, assumed"))
        assertEquals(listOf("The AI assumed 110 mm for a gloved hand.", "109.5 mm is the most this design allows: box 90 mm further out."), assumed.lines.map { it.text })
        assertTrue("the person can say how much", assumed.buttons.any { it.text == "Too tight? Say how much." })
    }

    @Test
    fun theOtherRefusalsAreSentencesToo() {
        fun card(sentence: String, moves: List<AiMove>, vararg rules: AiRule) = MainScreen.card(live(living.answered(sentence, moves, rules.toList()))).lines.map { it.text }
        assertEquals(listOf("The AI moved a part further than this design allows."), card("More room.", listOf(bay(-120.0))))
        assertEquals(listOf("The AI proposed no change. Ask for some room between two parts."), card("Make it blue.", emptyList()))
        assertEquals("less than the design can do", listOf("You asked for 60 mm.", "These moves give 39.5 mm. The design allows 109.5: ask again."), card("At least 60 mm for the cable.", listOf(bay(-20.0)), cable(60.0)))
        assertEquals(listOf("This makes the LiDAR gap smaller: 0.0 mm."), card("At least 40 mm for the cable.", listOf(bay(-30.0, 5.0)), cable(40.0)))
        assertEquals(listOf("“45 mm” is in your sentence, but not in the answer. Ask again."), card("At least 45 mm.", listOf(bay(-20.0, -20.0))))
        val sensor = AiRule(PartId.LIDAR_DOME, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, 20.0, "")
        assertEquals("two parts that this design never separates", "This design cannot leave any gap there.", card("Room beside the LiDAR.", listOf(bay(-20.0, -20.0)), sensor).last())
        assertEquals("already so", "This is already so: nothing has to move.", card("At least 10 mm for the cable.", emptyList(), cable(10.0)).last())
    }

    private val asking = AiSession(phase = AiPhase.ASKING_CONSENT)
    private val details = MainPath().after(MainPress.AskTheAi).after(MainPress.ConsentDetails)

    /**
     * In the emulator the details stopped at « people at », in a window that nothing showed to scroll. The age, the way to turn the AI off and the
     * address of the privacy policy were under it. All six paragraphs stand above the buttons now.
     */
    @Test
    fun theDetailsOfTheConsentAreReadWhole() {
        val card = MainScreen.card(live(living, details, asking))
        val ends = listOf("sends something.", "never the address itself.", "people at Google may read them.", "For users aged 18 and over.", "one press, right here.", "(PRIVACY.md)")
        assertEquals(ends.size, card.lines.size)
        for ((line, end) in card.lines.zip(ends)) assertTrue("« ${line.text} »", line.text.endsWith(end))
        assertEquals(listOf("Turn on", "Not now", "Less"), card.buttons.map { it.text })
        // Twenty lines of 18 dp and five spaces of 6, then the title, the buttons and what is around them: 390 + 211.
        val height = MainStage.of(live(living, details, asking)).scene.cardHeightDp
        assertTrue("a place for $height dp, and the card takes 601 at most", height in 601f..640f)
        // No test of the words sees a window that cuts them: the drawing itself must not bound their height.
        val drawn = listOf("src/main/java", "app/src/main/java").map { File("$it/com/yannabadie/spatialspeccopilot/content/MainPanels.kt") }.first { it.isFile }.readText()
            .substringAfter("path.consentDetails) {").substringBefore("} else {")
        assertTrue(drawn, "card.lines.forEach { CardText(it, small = true) }" in drawn)
        assertFalse(drawn, Regex("""verticalScroll|height|size\(|maxLines""").containsMatchIn(drawn))
    }

    /** They take the place of the sign, and give it back with the next press. The cards that follow have their own height: the sentences hung too low. */
    @Test
    fun theDetailsLeaveNothingBehind() {
        val reads = live(living, details, asking)
        assertFalse(MainScreen.sign(reads).visible)
        assertFalse(MainPanel.SIGN in MainStage.of(reads).shown)
        val never = MainPath().after(MainPress.AskTheAi)
        for ((press, session) in listOf(MainPress.ConsentDetails to asking, MainPress.TurnOn to on, MainPress.NotNow to AiSession())) {
            val opened = MainStage.of(live(living, details.after(press), session))
            val closed = MainStage.of(live(living, if (press == MainPress.ConsentDetails) never else never.after(press), session))
            assertTrue("$press: the sign is back", opened.sign.visible)
            assertEquals("$press: as if they had never been opened", closed, opened)
        }
    }

    /** One press on a sentence sends exactly that sentence, with the table, and always lets the AI change the design. */
    @Test
    fun whatIsSentIsTheSentenceAndTheTable() {
        val sent = PureKotlinJson.parse(MainScreen.request(live(living), ReadyRequest.GLOVE.sentence)!!).asObjectOrThrow("request")
        assertEquals(ReadyRequest.GLOVE.sentence, sent.requireString("sentence"))
        assertEquals(2.0, (sent.fields.getValue("design_level") as PureKotlinJson.JsonNumber).value, 0.0)
        assertTrue(sent.requireObject("table_mm").fields.keys == setOf("width", "depth"))
        assertTrue("no table, no size", MainScreen.request(live(floating), "More room.")!!.contains("\"table_mm\":null"))
        for (refused in listOf("", "  ", "x".repeat(201), "between 20 and 30 mm")) assertNull(refused, MainScreen.request(live(living), refused))
        assertNull("not from another design", MainScreen.request(live(living.copy(designVariant = DesignVariant.REV_B_MITIGATED)), "More room."))
        val writing = MainScreen.card(live(living, MainPath(page = MainPage.WRITING, draft = "between 20 and 30 mm")))
        assertFalse(writing.buttons.single().enabled)
        assertEquals("Write each length as one number, like “at least 45 mm”.", writing.lines.single().text)
    }

    /** 18 readers of 20 did not think of changing the sentence that the app had written for them. */
    @Test
    fun aSentenceWrittenByTheAppSaysThatItCanBeChanged() {
        fun card(path: MainPath) = MainScreen.card(live(living, path))
        val given = MainPath().after(MainPress.Correct("A gloved hand needs 60 mm between the black box and the blue column."))
        assertEquals(listOf("Press the sentence to change it."), card(given).lines.map { it.text })
        assertEquals("it stays while one types: the field does not move under the hand", card(given).lines, card(given.copy(draft = "A gloved hand needs  mm")).lines)
        assertEquals("a length that cannot be read comes first", listOf("Write each length as one number, like “at least 45 mm”."), card(given.copy(draft = "between 20 and 30 mm")).lines.map { it.text })
        val own = MainPath().after(MainPress.AskTheAi).after(MainPress.Write)
        for (draft in listOf("", "A", "A hand must fit.")) assertEquals("one's own words need no such line: « $draft »", emptyList<String>(), card(own.copy(draft = draft)).lines.map { it.text })
        assertEquals("nor after a sentence was corrected and left", emptyList<String>(), card(given.after(MainPress.Back).after(MainPress.Write)).lines.map { it.text })
    }

    /** In the emulator the first press put the caret in the middle of a word, and 120 typed there gave « nee120ds 80 mm ». The number stays selected: typing replaces it. */
    @Test
    fun theFirstPressOnAWrittenSentenceKeepsItsNumberSelected() {
        val sentence = "A gloved hand needs 80 mm between the black box and the blue column."
        val written = TextFieldValue(sentence, TextRange(20, 22))
        assertEquals("80", sentence.substring(written.selection.start, written.selection.end))
        val pressed = TextFieldValue(sentence, TextRange(17))
        assertEquals("the finger was on « needs »", written, written.after(pressed, firstPress = true))
        assertEquals("the second press puts the caret where it is", pressed, written.after(pressed, firstPress = false))
        val typed = TextFieldValue(sentence.replace("80", "1"), TextRange(21))
        assertEquals("what is typed is always taken", typed, written.after(typed, firstPress = true))
        val withoutNumber = TextFieldValue("More room.", TextRange(10))
        assertEquals("no number, no selection to keep", TextRange(4), withoutNumber.after(TextFieldValue("More room.", TextRange(4)), firstPress = true).selection)
    }

    /** Without a network the same three sentences replay their kept answers, and the card says that they are recorded, and that they work. */
    @Test
    fun whenTheAiCannotAnswerTheListReplaysTheKeptAnswers() {
        val lasting = listOf(AiFailure.NoNetwork, AiFailure.ServiceUnreachable, AiFailure.ServiceUnreachableDate, AiFailure.QuotaDay, AiFailure.QuotaTotal, AiFailure.TimedOutServer, AiFailure.TimedOutClient, AiFailure.RateLimited(90), AiFailure.BadJudgeCode)
        for (failure in lasting) {
            val inputs = live(living, MainPath(page = MainPage.LIVE), on.copy(failure = failure))
            assertFalse("$failure", MainScreen.asksLive(inputs))
            val card = MainScreen.card(inputs)
            assertEquals("Recorded answers", card.title)
            assertEquals(ReadyRequest.entries.map { it.sentence }, card.buttons.take(3).map { it.text })
            assertEquals("$failure: what failed, then what still works", listOf(AiCardTone.RED, AiCardTone.DEFAULT), card.lines.map { it.tone })
            assertEquals("These answers work offline: press one.", card.lines.last().text)
            assertTrue("$failure: ${count(MainScreen.words(inputs))} words. Without a network 60, and seven more for the longest of the rare messages", count(MainScreen.words(inputs)) <= if (failure == AiFailure.NoNetwork) 60 else 67)
            assertTrue("a way back to live answers", card.buttons.any { it.press == MainPress.TryLive })
            val again = inputs.copy(path = inputs.path.after(MainPress.TryLive))
            assertTrue(MainScreen.asksLive(again))
            assertEquals("live again, nothing on the card is recorded", card.lines.take(1), MainScreen.card(again).lines)
        }
        for (failure in listOf(AiFailure.Cancelled, AiFailure.InvalidProposal)) assertEquals("$failure", 1, MainScreen.card(live(living, MainPath(page = MainPage.LIVE), on.copy(failure = failure))).lines.size)
        assertEquals("nothing failed, nothing to explain", emptyList<String>(), MainScreen.card(steps.getValue("recorded requests")).lines.map { it.text })
        for (failure in listOf(AiFailure.Cancelled, AiFailure.InvalidProposal, null)) assertTrue("$failure", MainScreen.asksLive(live(living, MainPath(page = MainPage.LIVE), on.copy(failure = failure))))
        assertFalse("turned off", MainScreen.asksLive(live(living, MainPath(page = MainPage.LIVE), AiSession())))
        assertFalse(MainScreen.asksLive(live(living, MainPath(page = MainPage.RECORDED))))
        assertEquals("the refusal by the part is one press away", MainPress.ChooseTooMuch, MainScreen.card(steps.getValue("recorded requests")).buttons.last().press)
    }

    @Test
    fun aTableTooSmallSaysByHowMuchAndOffersWhatFits() {
        val inputs = steps.getValue("small table")
        val sign = MainScreen.sign(inputs)
        assertEquals("This table is too small" to SceneVerdictTone.RED, sign.primary to sign.tone)
        assertTrue(sign.secondary!!, sign.secondary!!.matches(Regex("""The module goes \d+\.\d cm past the usable edge""")))
        val (label, actions) = MainScreen.whatFits(small)!!
        assertEquals(label, MainScreen.card(inputs).buttons.first().text)
        val shown = small.then(*actions.toTypedArray())
        assertTrue("$label: ${shown.isolatedPartIds}, ${shown.tableFitRefusalMessage}", shown.tableFit!!.fits)
        assertEquals("an answer that this table cannot show whole does not say that it fits", "This table only holds one part", MainScreen.sign(steps.getValue("small table, answer")).secondary)
        assertEquals("This table is too small" to "It holds 2 of 5 parts, at 65% of true size", MainScreen.sign(live(shown)).let { it.primary to it.secondary })
        assertEquals("This table is too small" to "It holds 1 of 5 parts", MainScreen.sign(steps.getValue("small table, answer applied")).let { it.primary to it.secondary })
        assertEquals("the switch and the way back", listOf("Show the whole module", "Ask the AI", "Start again"), MainScreen.card(live(shown)).buttons.map { it.text })
    }

    /** « Start again » is what the person saw first: the module comes back in front of them, not in the middle of the table. */
    @Test
    fun startAgainBringsTheModuleBackWhereItArrived() {
        fun again(state: SpatialSpecState) = state.then(*MainScreen.fromTheStart(state).toTypedArray())
        for (state in listOf(leftEdge, living.pulled(-30f, 0f), leftEdge.replays("ASK-1"), living.replays("ASK-1").then(SpatialAction.ConfirmCopilotProposal))) {
            val back = again(state)
            assertEquals(living.surfaceOffsetXMeters to living.surfaceOffsetZMeters, back.surfaceOffsetXMeters to back.surfaceOffsetZMeters)
            assertEquals("the first design, as it was", living.liveClearances, back.liveClearances)
            assertNull(back.pendingProposal)
            assertEquals(MainStep.MODULE, MainScreen.step(live(back)))
        }
        val away = leftEdge.then(SpatialAction.UpdateViewerPose(0f, 4f, true))
        assertTrue("too far to be brought closer, and still on its table", again(away).isSurfaceLocked && again(away).surfaceOffsetXMeters == 0f)
        assertEquals("in the air there is no table to go back to", listOf<SpatialAction>(SpatialAction.ResetWorkspace), MainScreen.fromTheStart(floating))
    }

    @Test
    fun aModuleThatIsNotWholeCanBePutBack() {
        for (action in listOf(SpatialAction.SetExplodeFactor(0.3f), SpatialAction.SetSectionCut(true), SpatialAction.SetIsolation(listOf(PartId.AVIONICS_BAY, PartId.LIDAR_DOME)))) {
            val state = living.then(action)
            val card = MainScreen.card(live(state))
            assertEquals(action.toDslString(), "Show the whole module", card.buttons.first().text)
            val back = state.then(*MainScreen.wholeAgain(state).toTypedArray())
            assertTrue(action.toDslString(), back.isWhole)
        }
        val other = living.then(SpatialAction.SetDesignVariant(DesignVariant.REV_B_MITIGATED))
        assertEquals("Back to the first design", MainScreen.card(live(other)).buttons.first().text)
    }

    @Test
    fun theWayToATableTooFar() {
        val inputs = live(far)
        assertEquals(MainStep.COME_CLOSER, MainScreen.step(inputs))
        assertEquals(listOf("It is straight ahead: 1.3 m to go."), MainScreen.card(inputs).lines.map { it.text })
        assertEquals(MainStep.MODULE, MainScreen.step(inputs.copy(path = MainPath(withoutTable = true))))
        assertEquals(SurfaceDiscoveryState.TABLE_TOO_FAR, far.surfaceDiscoveryState)
    }

    /**
     * From the start of the museum the module hides the arrow on the floor, and no reader of 40 could tell where the table is. The card says it, counted from
     * where one looks. The table of this scene is 6 degrees to the right of the front of the stage.
     */
    @Test
    fun theCardSaysOnWhichSideTheTableIs() {
        fun looking(degreesToTheRight: Float) = MainScreen.card(live(far.then(SpatialAction.UpdateViewerPose(0f, 0f, true, headingDegrees = degreesToTheRight)))).lines.single().text
        assertEquals("It is ahead, to the left: 1.3 m to go.", looking(41f))
        assertEquals("It is on your left: 1.3 m to go.", looking(84f))
        assertEquals("It is behind you, to the left: 1.3 m to go.", looking(150f))
        assertEquals("It is ahead, to the right: 1.3 m to go.", looking(-29f))
        assertEquals("It is on your right: 1.3 m to go.", looking(-80f))
        assertEquals("It is behind you, to the right: 1.3 m to go.", looking(-150f))
        for (degrees in -180..180) assertTrue("$degrees: ${looking(degrees.toFloat())}", looking(degrees.toFloat()).matches(Regex("""It is (straight ahead|ahead, to the (left|right)|on your (left|right)|behind you, to the (left|right)): 1\.3 m to go\.""")))
        val lost = far.then(SpatialAction.UpdateViewerPose(0f, 0f, false))
        assertNull("without a head position there is no arrow either", lost.surfaceGuidanceText)
        assertEquals("so the card does not send anybody after it", "Come closer to your table." to emptyList<String>(), MainScreen.card(live(lost)).let { card -> card.title to card.lines.map { it.text } })
    }

    /** What the person opens and closes on the card. */
    @Test
    fun theCardGoesThereAndBack() {
        val start = MainPath()
        assertEquals(MainPage.LIVE, start.after(MainPress.AskTheAi).page)
        assertEquals(MainPage.RECORDED, start.after(MainPress.Replay).page)
        assertEquals(MainPage.NONE, start.after(MainPress.Replay).after(MainPress.Back).page)
        val writes = start.after(MainPress.AskTheAi).after(MainPress.Write)
        assertEquals(MainPage.WRITING to "", writes.page to writes.draft)
        assertEquals(MainPage.LIVE, writes.after(MainPress.Back).page)
        val corrects = start.after(MainPress.Correct("At least 60 mm."))
        assertEquals(MainPage.WRITING to "At least 60 mm.", corrects.page to corrects.draft)
        assertTrue("the app wrote this one, not the other", corrects.given && !writes.given)
        val sent = corrects.after(MainPress.Send)
        assertEquals("a failure brings the person back to the list, the sentence is kept", MainPage.LIVE to "At least 60 mm.", sent.page to sent.draft)
        assertEquals(ReadyRequest.LID.sentence, start.after(MainPress.AskTheAi).after(MainPress.Choose(ReadyRequest.LID)).draft)
        for (press in listOf(MainPress.Apply, MainPress.Close, MainPress.NotNow, MainPress.TurnOff, MainPress.StartAgain)) assertEquals("$press", MainPage.NONE, sent.after(press).page)
        assertTrue(start.after(MainPress.StayWithoutTable).withoutTable)
        assertFalse(start.after(MainPress.StayWithoutTable).after(MainPress.Place).withoutTable)
        assertNotNull(MainScreen.card(live(living, start.after(MainPress.AskTheAi).after(MainPress.ConsentDetails), AiSession(phase = AiPhase.ASKING_CONSENT))).lines.firstOrNull { "Privacy policy" in it.text })
    }
}
