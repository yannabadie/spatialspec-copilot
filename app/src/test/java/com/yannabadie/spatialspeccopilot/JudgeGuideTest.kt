package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.content.MainInputs
import com.yannabadie.spatialspeccopilot.content.MainPath
import com.yannabadie.spatialspeccopilot.content.MainPress
import com.yannabadie.spatialspeccopilot.content.MainScreen
import com.yannabadie.spatialspeccopilot.content.after
import com.yannabadie.spatialspeccopilot.copilot.ai.AiFailure
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.ReadyRequest
import com.yannabadie.spatialspeccopilot.model.GapMarks
import com.yannabadie.spatialspeccopilot.model.LookDownGuidePolicy
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.TableFitPlanner
import com.yannabadie.spatialspeccopilot.scene.SpatialInputModality
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The guide of the judges, step by step on the code of the app: what it writes in bold can be pressed there, what it quotes is on the screen then. */
class JudgeGuideTest {
    private fun repositoryFile(path: String): String = listOf(File("../$path"), File(path)).first { it.isFile }.readText()
    private fun plain(text: String) = text.replace('’', '\'').replace(Regex("\\s+"), " ")
    private fun bold(text: String) = Regex("""\*\*(.+?)\*\*""").findAll(text).map { plain(it.groupValues[1]) }.toList()
    private fun quoted(text: String) = Regex("`([^`]+)`").findAll(text.split("```").filterIndexed { index, _ -> index % 2 == 0 }.joinToString(" ")).map { plain(it.groupValues[1]) }.toList()

    private fun SpatialSpecState.then(vararg actions: SpatialAction) = actions.fold(this) { state, action -> SpatialSpecReducer.reduce(state, action) }

    /** The screen of a person who follows the guide: only a button that is there, and not grey, can be pressed. */
    private inner class Screen(state: SpatialSpecState, val session: AiSession = AiSession()) {
        var path = MainPath()
        val pressed = mutableListOf<String>()

        /** Everything that was on the screen on the way. */
        val seen = mutableListOf<String>()
        var state: SpatialSpecState = state
            set(value) {
                field = value
                seen += words
            }
        val inputs get() = MainInputs(state, session, path, liveAvailable = true)
        val words get() = plain(MainScreen.words(inputs).joinToString(" | "))

        fun press(name: String) {
            val card = MainScreen.card(inputs)
            val button = card.buttons.firstOrNull { plain(it.text) == name } ?: error("« $name » is not on the card: ${card.title} ${card.buttons.map { it.text }}")
            assertTrue("« $name » is grey", button.enabled)
            pressed += name
            when (val press = button.press) {
                MainPress.Place, MainPress.Replay, MainPress.AskTheAi -> Unit
                is MainPress.Choose -> state = state.then(AiTestFixtures.kept(press.request.recordedId).replay(state)!!)
                MainPress.ChooseTooMuch -> state = state.then(AiTestFixtures.recorded(MainScreen.TOO_MUCH_ID).replay(state)!!)
                MainPress.Apply -> state = state.then(SpatialAction.ConfirmCopilotProposal)
                MainPress.StartAgain -> state = state.then(*MainScreen.fromTheStart(state).toTypedArray())
                MainPress.ShowWhatFits -> state = state.then(*MainScreen.whatFits(state)!!.second.toTypedArray())
                else -> error("the guide has no $press")
            }
            path = path.after(button.press)
            seen += words
        }

        fun slide(x: Float) { state = state.then(SpatialAction.TranslateOnSurface(x, 0f, drag = 2)) }
        fun followTheArrow() { while (state.refusedHere) slide(0.004f) }
        fun pull(x: Float) { state = state.then(SpatialAction.ManuallyMoveAvionics(x, 0f, SpatialInputModality.GAZE_PINCH, 1)) }
        fun overrun(): Float = state.pendingProposal!!.roomPlan!!.overrunMeters
    }

    private val guide = repositoryFile("docs/JUDGE-TEST-GUIDE.md")
    private fun section(title: String) = guide.substringAfter("\n## $title\n").substringBefore("\n## ")

    /** However far the box was pulled before: a box already out would leave less to refuse, and past 8 cm nothing. That is why the guide starts again. */
    @Test
    fun theTableRefusesTheSameWhateverWasPulledBefore() {
        val overruns = listOf(0f, -0.0106f, -0.03f, -0.06f, -0.09f).map { x ->
            val screen = Screen(G4Fixtures.livingSeated())
            if (x != 0f) { screen.pull(x); screen.press("Start again") }
            screen.slide(-1f)
            screen.press(MainScreen.REPLAY)
            screen.press(ReadyRequest.GLOVE.sentence)
            assertTrue("$x", screen.state.refusedHere)
            screen.overrun()
        }
        assertEquals("the same place, the same refusal: $overruns", 1, overruns.toSet().size)
        val withoutIt = Screen(G4Fixtures.livingSeated()).apply { pull(-0.09f); slide(-1f); press(MainScreen.REPLAY); press(ReadyRequest.GLOVE.sentence) }
        assertFalse("and this is what would happen without it", withoutIt.state.refusedHere)
    }

    @Test
    fun theShortWayIsWhatTheAppDoes() {
        val rows = section("The short way").lines().filter { it.startsWith("| ") }.drop(1).map { row -> row.trim('|', ' ').split(" | ") }
        val screen = Screen(SpatialSpecState())
        val hands: List<() -> Unit> = listOf(
            { screen.state = G4Fixtures.livingSeated() },
            {},
            {
                screen.pull(-0.0104f)
                assertFalse("29.9 mm", GapMarks.of(screen.state).first().label.right)
                screen.pull(-0.0002f)
            },
            { screen.slide(-1f) },
            {},
            { screen.followTheArrow() },
            {},
            {}
        )
        assertEquals("one hand for each row", hands.size, rows.size)
        for ((row, hand) in rows.zip(hands)) {
            val (act, see) = row
            for (name in bold(act)) if (name != "Allow") screen.press(name)          // the headset itself asks « Allow »
            hand()
            for (text in quoted(see)) assertTrue("« $text » after « $act »: ${screen.words}", text in screen.words || text == "↓ ${LookDownGuidePolicy.GUIDE_TEXT}")
            println("GUIDE $act → ${screen.words}")
            val apply = MainScreen.card(screen.inputs).buttons.firstOrNull { it.press == MainPress.Apply }
            if ("**Apply** is grey" in see) assertFalse(act, apply!!.enabled)
            if ("past the edge of the table" in see) assertTrue("${screen.overrun()} m past the usable edge", screen.overrun() > TableFitPlanner.EDGE_PADDING_METERS)
            if ("no **Apply**" in see) assertEquals(act, null, apply)
            if ("It turns green at 30 mm" in see) assertTrue(act, MainScreen.labels(screen.inputs).first().right)
        }
    }

    /** The front page tells the same story in five steps. */
    @Test
    fun theFrontPageIsWhatTheAppDoes() {
        val steps = Regex("""(?m)^\d\. (.+)$""").findAll(repositoryFile("README.md").substringAfter("\n## Try it").substringBefore("\n## ")).map { it.groupValues[1] }.toList()
        val screen = Screen(SpatialSpecState())
        val hands: List<Screen.() -> Unit> = listOf(
            { press(MainScreen.PLACE); state = G4Fixtures.livingSeated() },
            { pull(-0.0106f); assertTrue(MainScreen.labels(inputs).first().right) },
            {
                press("Start again"); slide(-1f); press(MainScreen.REPLAY); press(ReadyRequest.entries.first().sentence); pressed.removeLast()
                assertTrue("past the table itself, not only past the usable edge", overrun() > TableFitPlanner.EDGE_PADDING_METERS)
            },
            { followTheArrow(); press("Apply") },
            { press("Start again"); press(MainScreen.REPLAY); press("Ask for too much: 110 mm"); assertTrue(words, "83.0 mm is the most" in words) }
        )
        assertEquals(hands.size, steps.size)
        for ((step, hand) in steps.zip(hands)) {
            screen.pressed.clear()
            screen.seen.clear()
            screen.hand()
            assertEquals(step, bold(step.replace("no **Apply**", "")).filter { it != "Allow" }, screen.pressed)
            for (text in quoted(step)) assertTrue("« $text » at « $step »: ${screen.seen}", screen.seen.any { text in it })
        }
    }

    @Test
    fun theTwoOtherRoomsAnswerAsTheGuideSays() {
        val rooms = section("Two more rooms")
        val (bedroom, museum) = listOf(rooms.substringBefore("2. **Museum"), rooms.substringAfter("2. **Museum"))
        val small = Screen(G4Fixtures.bedroomSeated())
        val said = quoted(bedroom)
        assertEquals(listOf("Come closer to your table.", "This table is too small", "It holds 2 of 5 parts, at 65% of true size"), said)
        assertTrue(small.words, said[1] in small.words && "past the usable edge" in small.words)
        small.press("Show only the 2 parts in conflict")
        assertTrue("**Show only the 2 parts in conflict**" in bedroom)
        assertTrue(small.words, said[2] in small.words)

        val round = G3Fixtures.table(0.9965252f, 0.9965229f, cx = -0.04312381f, cz = -2.6343086f, contour = true, id = "PICO-MESH-MUSEUM")
        val large = Screen(G3Fixtures.seated(round).copy(surfaceViewerX = 0f, surfaceViewerZ = -0.256f).then(SpatialAction.SnapToSurface(round)))
        bold(museum).filter { it == MainScreen.REPLAY }.also { assertEquals(1, it.size) }.forEach { large.press(it) }
        large.press("A gloved hand must fit between the black box and the blue column.")
        assertTrue(large.words, "`This answer works`" in museum && "This answer works" in large.words)
    }

    /** The rest of the guide quotes and names only what the card can say or do. */
    @Test
    fun everyOtherNameOfTheGuideIsOnTheCard() {
        val living = G4Fixtures.livingSeated()
        val on = AiSession(phase = AiPhase.READY)
        val answer = living.then(AiTestFixtures.kept("ASK-1").replay(living)!!)
        val screens = listOf(
            Screen(SpatialSpecState()), Screen(living), Screen(living, AiSession(phase = AiPhase.ASKING_CONSENT)), Screen(answer), Screen(SpatialSpecState().then(SpatialAction.SurfacePermissionLost)),
            Screen(living.then(SpatialAction.SurfaceLost)), Screen(living, on).apply { path = path.after(MainPress.AskTheAi) },
            Screen(living, on.copy(failure = AiFailure.NoNetwork)).apply { path = path.after(MainPress.AskTheAi) }
        )
        val texts = screens.joinToString(" | ") { it.words }
        val ask = section("Ask the AI yourself")
        for (name in listOf("Close", "Ask the AI", "Turn on", "Too tight? Say how much.", AiCardText.TURN_OFF_GEMINI, "Engineer's tools")) {
            assertTrue("the guide names « $name »", "**$name**" in ask)
            assertTrue("« $name » is on the card", name in texts)
        }
        assertTrue("**${AiCardText.MORE}**" in ask)
        assertTrue("`No network. Nothing was changed.`" in ask && "No network. Nothing was changed." in texts)
        assertTrue("The AI assumed 50 mm for a gloved hand." in ask && "The AI assumed 100 mm for a gloved hand." in texts)
        val different = section("If something is different")
        for (text in listOf("The app cannot find your table.", "The headset no longer sees your table.")) assertTrue(text, "`$text`" in different && text in texts)
    }
}
