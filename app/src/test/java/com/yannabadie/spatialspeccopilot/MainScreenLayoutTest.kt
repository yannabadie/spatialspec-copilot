package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.MainInputs
import com.yannabadie.spatialspeccopilot.content.MainPage
import com.yannabadie.spatialspeccopilot.content.MainPath
import com.yannabadie.spatialspeccopilot.content.MainStage
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.model.CardSpot
import com.yannabadie.spatialspeccopilot.model.EdgeMarks
import com.yannabadie.spatialspeccopilot.model.EffectiveGeometry
import com.yannabadie.spatialspeccopilot.model.HeadPose
import com.yannabadie.spatialspeccopilot.model.MainPanel
import com.yannabadie.spatialspeccopilot.model.MainScene
import com.yannabadie.spatialspeccopilot.model.MainScreenLayout
import com.yannabadie.spatialspeccopilot.model.ModuleFrame
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.Seen
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Seen from the eye, nothing on the screen hides anything else: the module, its labels, the sign, the arrow and the card. */
class MainScreenLayoutTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private val living = G4Fixtures.livingSeated()
    private fun kept(state: SpatialSpecState) = state.then(AiTestFixtures.kept("ASK-1").replay(state)!!)

    private fun scene(state: SpatialSpecState, height: Float = 240f): MainScene {
        val case = state.pendingProposal?.caseSpec ?: EffectiveGeometry.caseForState(state)
        val edge = EdgeMarks.of(state)
        return MainScene(
            frame = ModuleFrame.of(state), table = state.detectedSurface.takeIf { state.isSurfaceLocked && it.isDetected },
            box = EffectiveGeometry.boxFor(case, PartId.AVIONICS_BAY), parts = PartId.entries.map { EffectiveGeometry.boxFor(state, it) },
            cardHeightDp = height, signed = state.isSurfaceLocked, labels = edge == null, invites = edge == null && state.pendingProposal == null, edge = edge
        )
    }

    private fun eye(x: Float, y: Float, z: Float) = HeadPose(Vec3(x, y, z), Vec3(0f, 0f, -1f))

    /** Where the guide's captures are taken: standing right at the table of the living room. */
    private val guide = eye(0f, 1.65f, -0.256f)
    private val people = mapOf(
        "of the guide" to guide, "seated" to eye(0.1f, 1.18f, 0.05f), "at the left end" to eye(-0.95f, 1.6f, -0.6f), "at the right end" to eye(1.2f, 1.6f, -0.7f),
        "on the other side" to eye(0.1f, 1.65f, -1.5f), "one step back" to eye(0f, 1.65f, 0.35f), "far back" to eye(-0.3f, 1.65f, 1.4f)
    )

    /** The module everywhere on its table, with an answer that this table accepts or refuses at that place. */
    private fun everywhere(): List<Pair<String, SpatialSpecState>> = (-6..6 step 2).flatMap { x -> (-3..3 step 3).flatMap { z ->
        val state = living.then(SpatialAction.SetSurfaceOffset(0f, 0f)).then(SpatialAction.TranslateOnSurface(x * 0.1f, z * 0.1f, drag = 1))
        listOf("at ($x, $z)" to state, "at ($x, $z), answered" to kept(state))
    } }

    private fun Map<MainPanel, Seen>.touching(): List<String> = toList().let { all ->
        all.flatMap { (panel, seen) -> all.filter { (other, _) -> other > panel }.filter { (_, its) -> seen.touches(its) }.map { (other, _) -> "$panel on $other" } }
    }

    @Test
    fun nothingHidesAnythingWhereTheModuleArrives() {
        for ((person, head) in people) for (height in listOf(130f, 240f, 430f)) for (state in listOf(living, kept(living), living.then(SpatialAction.ManuallyMoveAvionics(-0.05f, -0.03f, drag = 1)))) {
            val scene = scene(state, height)
            val spot = MainScreenLayout.spot(scene, head, null)
            assertEquals("the person $person, card of $height dp: $spot", emptyList<String>(), MainScreenLayout.seen(scene, head, spot).touching())
            assertEquals("the person $person, card of $height dp at $spot: over the module", 0, MainScreenLayout.hides(scene, head, spot))
        }
    }

    /** Everywhere on the table, and refused at its edges: the card finds a place where it hides neither the module, nor the arrow, nor a label. */
    @Test
    fun theCardFindsAFreePlaceWhereverTheModuleStands() {
        var places = 0
        val hidden = mutableListOf<String>()
        for ((person, head) in people) for ((where, state) in everywhere()) {
            val scene = scene(state, 300f)
            val spot = MainScreenLayout.spot(scene, head, null)
            places++
            if (MainScreenLayout.hides(scene, head, spot) > 0) hidden += "$person $where: $spot"
        }
        assertEquals("of $places places", emptyList<String>(), hidden)
    }

    /** The sign stands over the module, and the labels beside the box: from no side do they cover each other. */
    @Test
    fun theSignAndTheLabelsStayClear() {
        for ((person, head) in people) for ((where, state) in everywhere()) {
            val scene = scene(state)
            val panels = MainScreenLayout.seen(scene, head, MainScreenLayout.spot(scene, head, null)) - MainPanel.CARD
            assertEquals("$person $where", emptyList<String>(), panels.touching())
            assertFalse("$person $where: the sign on the module", MainScreenLayout.module(scene, head).any { it.touches(panels.getValue(MainPanel.SIGN)) })
        }
    }

    /** Away from the column, on the side where the box is seen: on the left from the front, on the right from behind. */
    @Test
    fun theLabelsStandOnTheOuterSideOfTheBox() {
        fun aside(head: HeadPose, panel: MainPanel) = MainScreenLayout.seen(scene(living), head, CardSpot.BESIDE_RIGHT).getValue(panel).outline.map { it.first }.average()
        for (label in listOf(MainPanel.LIDAR_LABEL, MainPanel.CABLE_LABEL)) {
            assertTrue("$label from the front", aside(guide, label) < -0.2)
            assertTrue("$label from behind", aside(people.getValue("on the other side"), label) > 0.2)
        }
    }

    /** While the hand slides the module the card stays where it is, as long as nothing comes under it. */
    @Test
    fun theCardDoesNotFollowTheModule() {
        var spot = MainScreenLayout.spot(scene(living), guide, null)
        val first = MainScreenLayout.places(scene(living), guide, spot).getValue(MainPanel.CARD).position
        assertTrue("$spot: on the table", spot.name.startsWith("TABLE"))
        for (step in 1..9) {
            val state = living.then(SpatialAction.TranslateOnSurface(-0.04f * step, 0f, drag = step))
            val next = MainScreenLayout.spot(scene(state), guide, spot)
            assertEquals("${step * 4} cm to the left", spot, next)
            assertEquals(first, MainScreenLayout.places(scene(state), guide, next).getValue(MainPanel.CARD).position)
            spot = next
        }
    }

    /** All the panels are level with each other, turned to the person, and never lie flat or lean over. */
    @Test
    fun everythingIsLevelAndFacesThePerson() {
        for ((person, head) in people) for ((where, state) in everywhere()) {
            val places = MainScreenLayout.places(scene(state), head, CardSpot.TABLE_RIGHT)
            assertEquals("$person $where: one heading", 1, places.values.map { it.euler.second }.toSet().size)
            for ((panel, place) in places) {
                assertEquals("$person $where, $panel", 0f, place.euler.third, 0f)
                val normal = ModuleFrame(Vec3(0f, 0f, 0f), place.euler.second, place.euler.first, 1f).toRoom(Vec3(0f, 0f, 1f))
                val back = head.position - place.position
                val facing = (normal.x * back.x + normal.y * back.y + normal.z * back.z) / sqrt(back.x * back.x + back.y * back.y + back.z * back.z)
                assertTrue("$person $where, $panel is seen at ${facing}", facing > 0.55f)
            }
        }
    }

    /** A panel seen low, in front of the table, is not under it: its lower edge stays in the air. */
    @Test
    fun nothingDipsIntoTheTable() {
        for ((person, head) in people) for ((where, state) in everywhere()) for (height in listOf(130f, 430f, 620f)) {
            val scene = scene(state, height)
            for (spot in listOf(CardSpot.TABLE_RIGHT, CardSpot.TABLE_LEFT)) for ((panel, place) in MainScreenLayout.places(scene, head, spot)) {
                val high = if (panel == MainPanel.CARD) height else panel.heightDp
                val low = ModuleFrame(place.position, place.euler.second, place.euler.first, place.scale * 0.0008f).toRoom(Vec3(0f, -0.5f * high, 0f))
                assertTrue("$person $where, $panel: ${low.y - state.detectedSurface.elevationYMeters} m above the table", low.y > state.detectedSurface.elevationYMeters + 0.003f)
            }
        }
    }

    /**
     * The details of the consent make the tallest card. It rises from the foot of the short one, beside the module where the app first puts it: it hides
     * nothing, `Turn on` does not go down behind the table, whose surface would take the press, and a second pinch where `Details` was does not turn the AI on.
     */
    @Test
    fun theDetailsOfTheConsentRiseFromTheSameFoot() {
        fun Vec3.dot(other: Vec3) = x * other.x + y * other.y + z * other.z
        /** The two cards as they are drawn, in dp, and the middle of their buttons from the foot. */
        val (short, whole) = 339f to 584f
        val (lowest, turnOn) = 34f to 129f
        for ((person, head) in people) for ((where, state) in everywhere().filter { it.second.pendingProposal == null }) {
            fun scene(details: Boolean) = MainStage.of(MainInputs(state, AiSession(phase = AiPhase.ASKING_CONSENT), MainPath(MainPage.LIVE, consentDetails = details), liveAvailable = true)).scene
            fun card(scene: MainScene, spot: CardSpot) = MainScreenLayout.places(scene, head, spot).getValue(MainPanel.CARD).let { ModuleFrame(it.position, it.euler.second, it.euler.first, it.scale * 0.0008f) }
            val first = MainScreenLayout.spot(scene(false), head, CardSpot.BESIDE_RIGHT)
            val spot = MainScreenLayout.spot(scene(true), head, first)
            assertEquals("$person $where, $spot: over something", 0, MainScreenLayout.hides(scene(true), head, spot))
            val (before, after) = card(scene(false), first) to card(scene(true), spot)

            val table = state.detectedSurface
            val button = after.toRoom(Vec3(0f, turnOn - whole / 2f, 0f))
            if (button.y < table.elevationYMeters) {
                val on = head.position + (button - head.position) * ((head.position.y - table.elevationYMeters) / (head.position.y - button.y))
                assertFalse("$person $where, $spot: the table is in front of `Turn on`", abs(on.x - table.centerXMeters) <= table.widthMeters / 2f && abs(on.z - table.centerZMeters) <= table.depthMeters / 2f)
            }

            val ray = before.toRoom(Vec3(0f, lowest - short / 2f, 0f)) - head.position
            val middle = after.toRoom(Vec3(0f, 0f, 0f))
            val (right, up, front) = listOf(Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f)).map { after.toRoom(it) - middle }
            val hit = head.position + ray * ((middle - head.position).dot(front) / ray.dot(front)) - middle
            val fromTheFoot = hit.dot(up) / up.dot(up) + whole / 2f
            assertFalse("$person $where, $spot: the same pinch falls $fromTheFoot dp over the foot", abs(hit.dot(right) / right.dot(right)) < 178f && abs(fromTheFoot - turnOn) < 23f + 8f)
        }
    }

    /** On a small table, or far from the person, the card hangs beside the module. In the air too, for somebody who stands where the app opened. */
    @Test
    fun theCardHangsBesideWhenTheTableCannotCarryIt() {
        val small = G4Fixtures.bedroomSeated()
        for (z in listOf(-0.35f, -0.75f, -0.95f)) assertTrue("a table of 32 cm, seen from $z", MainScreenLayout.spot(scene(small), eye(0f, 1.65f, z), null).name.startsWith("BESIDE"))
        for (z in listOf(0.1f, 0.5f, 1.0f, 1.4f)) assertTrue("the large table, seen from $z", MainScreenLayout.spot(scene(living), eye(0f, 1.65f, z), null).name.startsWith("BESIDE"))
        val floating = SpatialSpecState()
        val air = MainScreenLayout.places(scene(floating).copy(invites = false), null, CardSpot.BESIDE_RIGHT)
        assertEquals(setOf(MainPanel.CARD, MainPanel.CABLE_LABEL, MainPanel.LIDAR_LABEL), air.keys)
        for (standing in listOf(eye(0f, 1.65f, -0.256f), eye(0f, 1.5f, 0f), eye(0.2f, 1.7f, 0.1f))) {
            assertEquals(emptyList<String>(), MainScreenLayout.seen(scene(floating).copy(invites = false), standing, CardSpot.BESIDE_RIGHT).touching())
            assertEquals(0, MainScreenLayout.hides(scene(floating).copy(invites = false), standing, CardSpot.BESIDE_RIGHT))
        }
        // The first card is in front of a person who has just opened the app: within 35 degrees of the module.
        val card = air.getValue(MainPanel.CARD).position
        assertTrue("$card", card.x in 0.35f..0.75f && card.y in 1.35f..1.65f && card.z in -1.6f..-1.1f)
    }

    /** The arrow leaves from the ring at the foot and points where the module fits again; its words stand at its tip, off the module. */
    @Test
    fun theArrowStartsAtTheFootAndPointsBackOntoTheTable() {
        val state = kept(living.then(SpatialAction.TranslateOnSurface(-1f, 0f, drag = 1)))
        val scene = scene(state)
        val (from, tip) = MainScreenLayout.arrow(scene)!!
        val pivot = scene.frame.pivot
        assertEquals("at the ring", MainScreenLayout.RING_RADIUS, hypot(from.x - pivot.x, from.z - pivot.z), 0.01f)
        assertEquals("on the table", state.detectedSurface.elevationYMeters, tip.y, 0f)
        assertTrue("towards the middle", hypot(tip.x - state.detectedSurface.centerXMeters, tip.z - state.detectedSurface.centerZMeters) < hypot(pivot.x - state.detectedSurface.centerXMeters, pivot.z - state.detectedSurface.centerZMeters))
        for (head in people.values) assertFalse(MainScreenLayout.module(scene, head).any { it.touches(MainScreenLayout.seen(scene, head, CardSpot.TABLE_RIGHT).getValue(MainPanel.SLIDE)) })
        assertNull(MainScreenLayout.arrow(scene(living)))
        // For a person on the other side the arrow goes away, behind the module: its words stand in front of the foot.
        val behind = people.getValue("on the other side")
        fun Seen.middle() = outline.map { it.second }.average()
        assertTrue("the arrow goes away", MainScreenLayout.arrowSeen(scene, behind)!!.middle() > MainScreenLayout.module(scene, behind).minOf { seen -> seen.outline.minOf { it.second } })
        assertTrue(MainScreenLayout.seen(scene, behind, CardSpot.TABLE_RIGHT).getValue(MainPanel.SLIDE).middle() < MainScreenLayout.module(scene, behind).minOf { seen -> seen.outline.minOf { it.second } })
    }

    @Test
    fun aLineBetweenTwoOutlinesKeepsThemApart() {
        fun square(x: Float, y: Float) = Seen(listOf(x to y, x + 1f to y, x + 1f to y + 1f, x to y + 1f, x + 0.5f to y + 0.5f))
        assertEquals("the point inside is not a corner", 4, square(0f, 0f).outline.size)
        assertTrue(square(0f, 0f).touches(square(0.9f, 0.9f)))
        assertFalse(square(0f, 0f).touches(square(1.1f, 0f)))
        assertTrue("closer than the margin", square(0f, 0f).touches(square(1.1f, 0f), 0.2f))
        val corner = Seen(listOf(2f to 0f, 0f to 2f, 2f to 2f))
        assertFalse("their boxes cross, they do not", Seen(listOf(0f to 0f, 1.5f to 0f, 0f to 1.5f)).touches(corner))
        assertEquals(3, corner.outline.size)
    }
}
