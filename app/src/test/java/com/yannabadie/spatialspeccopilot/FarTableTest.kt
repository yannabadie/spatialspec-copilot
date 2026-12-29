package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.audio.SpatialAudioController
import com.yannabadie.spatialspeccopilot.audio.SpatialAudioCue
import com.yannabadie.spatialspeccopilot.audio.SpatialSoundEngine
import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.content.snapButtonLabel
import com.yannabadie.spatialspeccopilot.content.tableLines
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiEvent
import com.yannabadie.spatialspeccopilot.copilot.ai.AiPhase
import com.yannabadie.spatialspeccopilot.copilot.ai.AiSession
import com.yannabadie.spatialspeccopilot.copilot.ai.reduceAiSession
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import com.yannabadie.spatialspeccopilot.model.ViewerPosePolicy
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.NativePlaneCandidate
import com.yannabadie.spatialspeccopilot.scene.SceneSurfaceCatalog
import com.yannabadie.spatialspeccopilot.scene.SurfaceDiscoveryState
import com.yannabadie.spatialspeccopilot.scene.SurfacePermissionState
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A real table that is only too far locks nothing. After « Allow » in the bedroom of the emulator, where the table is 3.4 m away, the
 * module was put on the reference table: the arrow went out, and walking to the real table did nothing.
 */
class FarTableTest {
    private fun SpatialSpecState.then(vararg actions: SpatialAction) = actions.fold(this) { state, action -> SpatialSpecReducer.reduce(state, action) }
    private fun head(x: Float, z: Float, known: Boolean = true) = SpatialAction.UpdateViewerPose(x, z, known)

    /** The bedroom: the table is 3.4 m away, to the left. */
    private val bedroom = AiTestFixtures.table(width = 0.341f, depth = 0.342f, cx = -3.32f, cz = -0.70f, id = "BEDROOM")
    private val living = G4Fixtures.realLiving()
    private val caps = G4Fixtures.livingSeated().surfaceCapabilities!!

    private fun found(far: Boolean) = SpatialAction.SyncSurfaceProbeOutcome(
        capabilities = caps,
        surface = if (far) SceneSurfaceCatalog.referenceFallbackTabletop else living,
        fallbackReason = if (far) "TABLE_TOO_FAR" else null,
        discoveryState = if (far) SurfaceDiscoveryState.TABLE_TOO_FAR else SurfaceDiscoveryState.TABLE_READY,
        tableCandidates = if (far) emptyList() else listOf(living),
        rejectedTableDistanceMeters = if (far) 3.395f else null,
        farTable = if (far) bedroom else null
    )
    private val nothingFound = SpatialAction.SyncSurfaceProbeOutcome(
        capabilities = caps,
        surface = SceneSurfaceCatalog.referenceFallbackTabletop,
        fallbackReason = "NO_ANCHORS_FROM_RUNTIME",
        discoveryState = SurfaceDiscoveryState.FLOOR_ONLY
    )

    /** What the stage asks for after a search that follows `Allow`, a permission given later or `Rescan`. */
    private val placeAfterTheSearch = SpatialAction.SnapToSurface(SceneSurfaceCatalog.referenceFallbackTabletop)
    private fun typed(state: SpatialSpecState) =
        OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(state, "Snap to surface")).toExecutableAction()

    /** Every way to a table that is too far, with the action that asks for the seat. */
    private val ways: Map<String, Pair<SpatialSpecState, SpatialAction>> = SpatialSpecState().then(head(0f, 0f)).let { start ->
        val searched = start.then(found(far = true))
        val seated = G4Fixtures.livingSeated()
        val left = seated.then(SpatialAction.FloatInStage, head(0.1f, 2.6f))
        val other = AiTestFixtures.table(cx = 3.2f, cz = -0.6f, id = "OTHER")
        mapOf(
            "Allow" to (searched to placeAfterTheSearch),
            "the permission given later" to (start.then(SpatialAction.SurfacePermissionLost, SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.GRANTED), found(far = true)) to placeAfterTheSearch),
            "Rescan, still too far" to (searched.then(SpatialAction.RequestSurfaceScan, found(far = true)) to placeAfterTheSearch),
            "Rescan, after the reference table" to (start.then(nothingFound, placeAfterTheSearch, found(far = true)) to placeAfterTheSearch),
            "Rescan, seated on a table left behind" to (seated.then(SpatialAction.SetSpatialDragMode(com.yannabadie.spatialspeccopilot.scene.SpatialDragMode.SURFACE_SLIDE), found(far = true)) to placeAfterTheSearch),
            "a search that places nothing after it, seated" to (seated to found(far = true)),
            "a search that places nothing after it, at the second launch" to (start to found(far = true)),
            "Snap Surface, too far" to (searched to SpatialAction.SnapToSurface()),
            "Snap Surface, the table was left behind" to (left to SpatialAction.SnapToSurface()),
            "the pinch on the table deck" to (left to SpatialAction.ToggleSurfacePlacement),
            "a command from the computer" to (searched to SpatialSpecReducer.parseExternalCommand("SNAP_SURFACE")!!),
            "words typed in the field" to (searched to typed(searched)),
            "words typed, the table was left behind" to (left to typed(left)),
            "another table, pinched from too far" to (seated.copy(surfaceCandidates = seated.surfaceCandidates + other) to SpatialAction.SelectSurfaceCandidate("OTHER"))
        )
    }

    @Test
    fun aTableTooFarLeavesTheModuleInTheAirAndTheArrowOnTheFloor() {
        for ((name, way) in ways) {
            val (before, ask) = way
            val after = before.then(ask)
            assertEquals("$name: it floats", SurfacePlacementMode.FLOATING_STAGE, after.surfacePlacementMode)
            assertEquals("$name: not on a table that is not there", SceneSurfaceCatalog.FLOATING_PIVOT_Y, after.effectivePivotMeters.y, 0f)
            assertEquals(name, SurfaceDiscoveryState.TABLE_TOO_FAR, after.surfaceDiscoveryState)
            assertTrue("$name: ${after.surfaceGuidanceText}", Regex("Table \\d\\.\\d m away · .* · move \\d\\.\\d m closer").matches(after.surfaceGuidanceText.orEmpty()))
            assertTrue("$name: the arrow follows the head", ViewerPosePolicy.turnedEnough(after.surfaceViewerHeadingDeg, after.surfaceViewerHeadingDeg + 60f, after))
            assertFalse("$name: the first card does not hide the way", after.showOnboarding)
            assertFalse("$name: nothing says it is placed, ${after.copilotHeadline}", listOf("Locked", "Anchored", "Reference Tabletop").any { it in after.copilotHeadline })
            assertTrue("$name: the card says why, ${after.copilotHeadline}", after.copilotHeadline.lowercase().run { "still floating" in this && endsWith("come closer to your table") })
            assertFalse("$name: nor does the log", after.intentLog.any { entry -> entry.dslStatements.any { "SNAP" in it } })
            // Walking there is enough.
            val table = after.surfaceFarTable!!
            val near = after.then(head(table.centerXMeters + 1.5f, table.centerZMeters))
            assertEquals("$name: it seats when one comes near", SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, near.surfacePlacementMode)
            assertEquals(name, table.surfaceId, near.detectedSurface.surfaceId)
            assertNull("$name: the arrow goes out", near.surfaceFarTable)
            assertTrue("$name: Snap Surface does not search again", after.knowsATable && near.knowsATable)
        }
    }

    /** What a person reads about the table, wherever it is written. */
    private fun texts(state: SpatialSpecState): List<String?> = tableLines(state).let {
        listOf(state.surfaceBadgeLabel, state.surfaceGuidanceText, state.copilotHeadline, state.copilotAdvisory, it.found, it.limit, it.reason)
    }

    /** « Table 3.4 m away · left (78°) · move 1.0 m closer », when the headset did not know where the head was: counted from the last place known. */
    @Test
    fun withoutAHeadPositionNothingTellsTheWay() {
        for ((name, way) in ways) {
            val asked = way.first.then(way.second)
            val lost = asked.then(head(asked.surfaceViewerX, asked.surfaceViewerZ, known = false))
            for (state in listOf(lost, lost.then(found(far = true)), lost.then(found(far = true), placeAfterTheSearch))) {
                assertEquals(name, "SURFACE · TABLE FOUND · FLOATING", state.surfaceBadgeLabel)
                // The arrow is drawn only with this text.
                assertNull("$name: ${state.surfaceGuidanceText}", state.surfaceGuidanceText)
                assertNull(name, state.surfaceGuidanceDistanceMeters ?: state.surfaceGuidanceAzimuthDeg ?: state.surfaceGuidanceStepCloserMeters ?: state.surfaceGuidanceDirectionLabel)
                for (text in texts(state).filterNotNull()) {
                    assertFalse("$name: $text", Regex("""arrow|closer|near|too far|\d m\b""").containsMatchIn(text.lowercase()))
                }
                assertTrue("$name: what the card says to press", state.then(SpatialAction.SnapToSurface()).isSurfaceLocked)
                assertTheDetailsAgree("$name, the head is lost", state)
            }
            val back = lost.then(head(asked.surfaceViewerX, asked.surfaceViewerZ))
            assertEquals("$name: the head is back", texts(asked).take(2) + texts(asked).drop(4), texts(back).take(2) + texts(back).drop(4))
            assertEquals(name, "Still floating · come closer to your table", back.copilotHeadline)
            assertTrue("$name: the first card, opened again, stays", lost.copy(showOnboarding = true).then(head(0f, 3f)).run { showOnboarding || isSurfaceLocked })
            // What the card says since then is not about the way.
            val other = asked.then(SpatialAction.SelectPart(PartId.LIDAR_DOME))
            assertEquals(name, other.copilotHeadline, other.then(head(asked.surfaceViewerX, asked.surfaceViewerZ, known = false)).copilotHeadline)
        }
    }

    /** At the second launch, nothing asks for the seat when the only table is too far: the first card stayed open over the way to it. */
    @Test
    fun theSecondLaunchSaysWhatTheFirstOneSaysAfterAllow() {
        for (known in listOf(true, false)) {
            val searched = SpatialSpecState().then(head(0f, 0f, known), found(far = true))
            assertEquals("head known: $known", texts(searched.then(placeAfterTheSearch)), texts(searched))
            assertFalse("head known: $known", searched.showOnboarding)
        }
        // The journal keeps the distance that the search measured, not one from the last place known.
        val elsewhere = SpatialSpecState().then(head(5f, 5f, known = false), found(far = true), placeAfterTheSearch)
        assertEquals("Surface: table too far (3.4 m), still floating", elsewhere.recentActions.first())
        assertTrue("no table at all: the first card still tells what to do", SpatialSpecState().then(head(0f, 0f), nothingFound).showOnboarding)
    }

    /** The exported sheet said « REFERENCE ONLY (NOT DETECTED) » of a table that the screen said too far. */
    @Test
    fun theExportedSheetGivesTheBadgeOfTheScreen() {
        val exporter = EngineeringSignOffExporter { "2026-12-26T10:00:00Z" }
        val states = ways.values.flatMap { (before, ask) -> listOf(before, before.then(ask), before.then(ask, head(0f, 0f, known = false))) } +
            SurfaceDiscoveryState.entries.map { SpatialSpecState(surfaceDiscoveryState = it) } + G4Fixtures.livingSeated()
        for (state in states) assertEquals(state.surfaceBadgeLabel, exporter.generateBrief(state).spatialState.surfaceBadgeLabel)
        assertTrue(states.map { it.surfaceBadgeLabel }.toSet().size > 10)
    }

    /** The card under the buttons kept « The table is 3.4 m away », the distance of the search, while the line on the bar counted down. */
    @Test
    fun theCardStaysTrueOnTheWayToTheTable() {
        for ((name, way) in ways) {
            val asked = way.first.then(way.second)
            val table = asked.surfaceFarTable!!
            for (meters in listOf(3.2f, 2.6f, 2.45f)) {
                val here = asked.then(head(table.centerXMeters + meters, table.centerZMeters))
                assertFalse("$name, $meters m: it still floats", here.isSurfaceLocked)
                val card = "${here.copilotHeadline} · ${here.copilotAdvisory}"
                assertFalse("$name, $meters m: $card", meters < 2.5f && "too far" in card.lowercase())
                // Not even the distance at which it seats: at 2.44 m the bar writes « Table 2.4 m away · move 0.1 m closer ».
                assertFalse("$name, $meters m: $card", Regex("""\d m\b""").containsMatchIn(card))
            }
            for ((meters, seats) in listOf(2.41f to false, 2.39f to true)) {
                assertEquals("$name, at $meters m", seats, asked.then(head(table.centerXMeters + meters, table.centerZMeters)).isSurfaceLocked)
            }
        }
    }

    /**
     * The pill kept « 3.4 m > 2.5 m · REFERENCE ONLY », above the real distance, while one walked to the table with the model in the air.
     * `Details` kept « too far » and the first distance to the end, and at 2.52 m the pill no longer said « too far » when the button did.
     */
    @Test
    fun oneQuestionOnlySaysWhetherTheTableIsTooFar() {
        val pills = mutableSetOf<String>()
        for (step in 0..200) {
            val x = -0.005f * step
            val after = SpatialSpecState().then(head(0f, 0f), found(far = true), placeAfterTheSearch, head(x, -0.70f))
            if (after.isSurfaceLocked) break
            val pill = after.surfaceBadgeLabel
            val said = Regex("""SURFACE · TABLE (?:TOO FAR \((\d\.\d) m > 2\.5 m\)|(\d\.\d) m AWAY) · FLOATING""").matchEntire(pill)
            assertTrue("$x m: $pill", said != null)
            val (tooFar, away) = said!!.destructured
            assertTrue("$pill, ${after.surfaceGuidanceText}", after.surfaceGuidanceText!!.startsWith("Table ${tooFar + away} m away"))
            assertTrue(pill, tooFar.isEmpty() || tooFar.toFloat() > 2.5f)
            pills += pill
            val pressed = after.then(SpatialAction.SnapToSurface())
            assertEquals("$x m, Snap Surface seats: ${pressed.isSurfaceLocked}, $pill", !pressed.isSurfaceLocked, tooFar.isNotEmpty())
            if (!pressed.isSurfaceLocked) assertEquals("Still floating · come closer to your table", pressed.copilotHeadline)
            assertTheDetailsAgree("$x m", after)
        }
        assertTrue("$pills", pills.size > 5 && "SURFACE · TABLE 2.4 m AWAY · FLOATING" in pills && "SURFACE · TABLE TOO FAR (3.3 m > 2.5 m) · FLOATING" in pills)
    }

    /** `Details` says « too far » when `Snap Surface` refuses the table, and never the distance of an earlier moment. */
    private fun assertTheDetailsAgree(name: String, state: SpatialSpecState) {
        val refused = !state.then(SpatialAction.SnapToSurface()).isSurfaceLocked
        val lines = tableLines(state)
        for (line in listOf(lines.found, lines.limit!!)) assertEquals("$name, refused: $refused, $line", refused, "too far" in line)
        assertEquals("$name: ${lines.limit}", !refused, "press Snap Surface" in lines.limit!!)
        assertNull("$name: ${lines.reason}", lines.reason)
        assertEquals(name, "Snap Surface", snapButtonLabel(state))
    }

    @Test
    fun snapSurfaceSearchesOnlyWhenNoTableIsKnown() {
        val start = SpatialSpecState().then(head(0f, 0f))
        for (state in listOf(start.copy(detectedSurface = living), start.copy(surfaceCandidates = listOf(living)), start.copy(surfaceFarTable = bedroom))) {
            assertTrue(state.knowsATable)
            assertEquals("Snap Surface", snapButtonLabel(state))
        }
        for (state in listOf(start, start.then(nothingFound), start.then(nothingFound, placeAfterTheSearch), start.then(found(far = true), SpatialAction.SurfacePermissionLost))) {
            assertFalse(state.surfaceBadgeLabel, state.knowsATable)
            assertEquals("Scan & Snap", snapButtonLabel(state))
        }
        // The reason of the search stays when it is not about a table that one comes near.
        assertEquals("NO_ANCHORS_FROM_RUNTIME", tableLines(start.then(nothingFound)).reason)
    }

    /** Details gave the place of the table in the scene, « 0.67 m ahead », also from two metres away or from the side. */
    @Test
    fun theLowTableHintMeasuresFromTheHead() {
        val low = G4Fixtures.livingSeated()
        for ((x, z) in listOf(0f to 0f, 0f to 1.5f, 1.4f to -0.6f, 0.2f to -2f)) {
            val away = Math.hypot((x - low.detectedSurface.centerXMeters).toDouble(), (z - low.detectedSurface.centerZMeters).toDouble())
            val hint = low.then(head(x, z)).surfaceLowTableHint.orEmpty()
            assertTrue("$x, $z: $hint", hint.startsWith(String.format(java.util.Locale.US, "Table is close/below gaze (%.2f m away, y=0.54 m)", away)))
        }
        // A high one is only close when the person is.
        val high = low.copy(detectedSurface = low.detectedSurface.copy(elevationYMeters = 1.05f))
        assertEquals("Table is close/below gaze (0.58 m away, y=1.05 m)", high.then(head(0.2f, -0.1f)).surfaceLowTableHint.orEmpty().substringBefore(" —"))
        assertNull(high.then(head(1.4f, -0.6f)).surfaceLowTableHint)
        val reference = SceneSurfaceCatalog.referenceFallbackTabletop
        // Asleep, or in the air: no distance, and nothing to look down at.
        assertNull("the head is lost", low.then(head(0f, 0f), head(0f, 0f, known = false)).surfaceLowTableHint)
        assertNull("the module floats", low.then(head(0f, 0f), SpatialAction.FloatInStage).surfaceLowTableHint)
        assertNull("no table was found", SpatialSpecState().then(head(reference.centerXMeters, reference.centerZMeters)).surfaceLowTableHint)
    }

    /** « Snap Surface » pressed on arrival, a moment before the module seats by itself. */
    @Test
    fun aTableThatWasTooFarIsTheOneToSeatOnOnceItIsNear() {
        val searched = SpatialSpecState().then(found(far = true), placeAfterTheSearch, head(-0.88f, -0.70f))
        assertFalse("2.44 m away: not by itself", searched.isSurfaceLocked)
        assertTrue("Snap Surface does not search again for a table that is known", searched.knowsATable)
        for (ask in listOf(SpatialAction.SnapToSurface(), placeAfterTheSearch)) {
            val seated = searched.then(ask)
            assertEquals("BEDROOM", seated.detectedSurface.surfaceId)
            assertEquals(SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, seated.surfacePlacementMode)
            assertNull(seated.surfaceFarTable)
            assertNull(seated.surfaceGuidanceText)
        }
    }

    @Test
    fun withoutAnyTableTheReferenceOneIsUsedAsBefore() {
        val placed = SpatialSpecState().then(nothingFound, placeAfterTheSearch)
        assertEquals(SurfacePlacementMode.REFERENCE_FALLBACK, placed.surfacePlacementMode)
        assertEquals(SceneSurfaceCatalog.REFERENCE_TABLETOP_SURFACE_ID, placed.detectedSurface.surfaceId)
        assertEquals("No table found · on a reference tabletop", placed.copilotHeadline)
    }

    /** « HEAD POSITION UNKNOWN · 2.5 m limit off »: the panel says so, and every way to a table does so. */
    @Test
    fun theLimitHoldsOnlyWhenTheHeadIsSomewhere() {
        val table = AiTestFixtures.table(cx = 0f, cz = -3f)
        val unknown = SpatialSpecState(surfaceViewerPoseAvailable = false)
        val offered = unknown.copy(detectedSurface = table, surfaceCandidates = listOf(table))
        val farBefore = SpatialSpecState().then(found(far = true), head(0f, 0f, known = false))
        for ((name, seated) in mapOf(
            "after a search" to unknown.then(SpatialAction.SnapToSurface(table)),
            "Snap Surface" to offered.then(SpatialAction.SnapToSurface()),
            "the pinch on the table deck" to offered.then(SpatialAction.ToggleSurfacePlacement),
            "words typed in the field" to offered.then(typed(offered)),
            "too far, then the head is lost" to farBefore.then(SpatialAction.SnapToSurface())
        )) {
            assertEquals(name, SurfacePlacementMode.DEVICE_SPATIAL_SURFACE, seated.surfacePlacementMode)
            assertTrue(name, seated.isNativeSurfaceDetected)
        }
        assertFalse("three metres away, seen from the head", unknown.then(head(0f, 0f), SpatialAction.SnapToSurface(table)).isSurfaceLocked)
    }

    @Test
    fun aNearTableIsStillThereAfterAFarOneWasPinched() {
        val near = AiTestFixtures.table(cx = 0f, cz = -1f, id = "NEAR")
        val far = AiTestFixtures.table(cx = 4f, cz = -1f, id = "FAR")
        val both = SpatialSpecState().then(head(0f, 0f)).copy(surfaceCandidates = listOf(near, far)).then(SpatialAction.SelectSurfaceCandidate("NEAR"))
        assertEquals("NEAR", both.detectedSurface.surfaceId)
        val waiting = both.then(SpatialAction.SelectSurfaceCandidate("FAR"))
        assertEquals("FAR", waiting.surfaceFarTable?.surfaceId)
        // Its ring went out with the far one, and no hand could choose it any more.
        fun rings(state: SpatialSpecState) = state.tablesToPinch.map { it.surfaceId }
        assertEquals(listOf("NEAR", "FAR"), rings(both))
        assertEquals(listOf("NEAR"), rings(waiting))
        for (none in SurfaceDiscoveryState.entries - SurfaceDiscoveryState.TABLE_READY - SurfaceDiscoveryState.TABLE_TOO_FAR) {
            assertEquals("$none", emptyList<String>(), rings(both.copy(surfaceDiscoveryState = none)))
        }
        assertEquals("NEAR", waiting.then(SpatialAction.SelectSurfaceCandidate("NEAR")).detectedSurface.surfaceId)
        val back = waiting.then(SpatialAction.SnapToSurface())
        assertEquals("NEAR", back.detectedSurface.surfaceId)
        assertNull("the arrow goes out", back.surfaceGuidanceText)
    }

    /**
     * The arrow led to the table one had pinched, and `Snap Surface` put the module on the other one; between the two, both too far, it turned
     * the arrow round.
     */
    @Test
    fun snapSurfaceFollowsTheTableOfTheArrow() {
        val near = AiTestFixtures.table(cx = 0f, cz = -1f, id = "NEAR")
        val far = AiTestFixtures.table(cx = 6f, cz = -1f, id = "FAR")
        val chosen = SpatialSpecState().then(head(0f, 0f)).copy(surfaceCandidates = listOf(near, far))
            .then(SpatialAction.SelectSurfaceCandidate("NEAR"), SpatialAction.SelectSurfaceCandidate("FAR"))
        val taken = mutableSetOf<String>()
        for (step in 0..120) {
            val x = 0.05f * step
            val here = chosen.then(head(x, 0f))
            fun reached(table: DetectedHorizontalSurface) = Math.hypot((table.centerXMeters - x).toDouble(), 1.0) <= 2.5
            val pressed = here.then(SpatialAction.SnapToSurface())
            if (reached(far) || reached(near)) {
                val expected = if (reached(far)) "FAR" else "NEAR"
                assertEquals("$x m", expected to true, pressed.detectedSurface.surfaceId to pressed.isSurfaceLocked)
                assertTrue("$x m: the table it stands on keeps its ring", pressed.tablesToPinch.any { it.surfaceId == expected })
                taken += "$expected, by itself: ${here.isSurfaceLocked}"
            } else {
                assertFalse("$x m: too far from both", pressed.isSurfaceLocked)
                assertEquals("$x m: the arrow still leads there", "FAR", pressed.surfaceFarTable?.surfaceId)
                taken += "none"
            }
        }
        assertEquals(setOf("NEAR, by itself: false", "none", "FAR, by itself: false", "FAR, by itself: true"), taken)
        assertEquals("no limit without a head position", "FAR", chosen.then(head(0f, 0f, known = false), SpatialAction.SnapToSurface()).detectedSurface.surfaceId)
    }

    @Test
    fun withTwoTablesTheOneInFrontIsTaken() {
        val first = AiTestFixtures.table(cx = 0f, cz = -1f, id = "FIRST")
        val second = AiTestFixtures.table(cx = 4f, cz = -1f, id = "SECOND")
        val start = SpatialSpecState(detectedSurface = first, surfaceCandidates = listOf(first, second), selectedSurfaceCandidateId = "FIRST")
        assertEquals("FIRST", start.then(head(0f, 0f), SpatialAction.SnapToSurface()).detectedSurface.surfaceId)
        assertEquals("SECOND", start.then(head(4f, 0f), SpatialAction.SnapToSurface()).detectedSurface.surfaceId)
    }

    /** The floor of the emulator's living room is 15 cm above that of the headset: an arrow drawn at zero is under it. */
    @Test
    fun theArrowToATableLeftBehindLiesOnTheFloorOfTheRoom() {
        fun plane(id: String, label: String, x: Float, y: Float, z: Float, side: Float) = NativePlaneCandidate(
            anchorUuid = id, semanticLabel = label, isHorizontalUpward = true, positionX = x, positionY = y, positionZ = z, widthMeters = side, depthMeters = side
        )
        val table = SceneSurfaceCatalog.classifyTables(listOf(plane("table", "TABLE", 0f, 0.6f, -1f, 0.8f), plane("floor", "FLOOR", 0f, 0.152f, 0f, 5f))).accepted.single()
        val left = SpatialSpecState(detectedSurface = table, surfaceCandidates = listOf(table)).then(head(0f, 3f), SpatialAction.SnapToSurface())
        assertEquals(0.152f, left.surfaceFarTable!!.floorYMeters, 0.001f)
    }

    @Test
    fun aModuleThatStaysInTheAirMakesNoSoundOfPlacing() {
        val played = mutableListOf<SpatialAudioCue>()
        val engine = object : SpatialSoundEngine {
            override val activeBackendName = "TEST"
            override fun startAmbientLoop(gain: Float) = Unit
            override fun pauseAmbientLoop() = Unit
            override fun stopAmbientLoop() = Unit
            override fun playSpatialSfx(cue: SpatialAudioCue, worldPosition: Vec3, gain: Float) { played += cue }
            override fun stopAllSfx() = Unit
            override fun release() = Unit
        }
        var now = 0L
        val sounds = SpatialAudioController(engine = engine, clockMillis = { now }).apply { startIfEligible() }
        fun soundOf(before: SpatialSpecState, action: SpatialAction): List<SpatialAudioCue> {
            now += 5_000L
            played.clear()
            sounds.onActionApplied(before, before.then(action), action)
            return played.toList()
        }
        val searched = SpatialSpecState().then(head(0f, 0f), found(far = true))
        assertEquals("nothing was placed", emptyList<SpatialAudioCue>(), soundOf(searched, placeAfterTheSearch))
        assertEquals("nothing was placed", emptyList<SpatialAudioCue>(), soundOf(searched, SpatialAction.ToggleSurfacePlacement))
        assertEquals("placed", listOf(SpatialAudioCue.SURFACE_SNAP), soundOf(SpatialSpecState().then(found(far = false)), SpatialAction.SnapToSurface()))
    }

    @Test
    fun comparingASnapDoesNotPromiseAnUnreachableTable() {
        val far = SpatialSpecState().then(head(0f, 0f), found(far = true))
        val answer = OfflineGeometryCopilotClient().evaluate(
            SpatialCopilotRequest.fromState(far, "Snap to surface")
        )
        assertFalse(far.then(answer.toExecutableAction()).isSurfaceLocked)

        val lines = AiCardText.comparisonOfflineLines(far, answer)
        assertFalse("Puts the module on the table" in lines)
        assertTrue(lines.any { "floating" in it.lowercase() })

        val comparison = AiCardText.comparison(far, answer, proposal = null, sentence = "Snap to surface")
        val session = reduceAiSession(AiSession(phase = AiPhase.READY), AiEvent.Compared(comparison))
        assertEquals(comparison, AiCardText.comparisonOnScreen(session, far, "Snap to surface"))
        val near = far.then(head(-0.88f, -0.70f))
        assertFalse("2.44 m away: not auto-seated yet", near.isSurfaceLocked)
        assertNull(AiCardText.comparisonOnScreen(session, near, "Snap to surface"))
        assertTrue("Puts the module on the table" in AiCardText.comparisonOfflineLines(near, answer))

        val refLines = AiCardText.comparisonOfflineLines(SpatialSpecState(), answer)
        assertFalse("Puts the module on the table" in refLines)
        assertTrue(refLines.any { "reference tabletop" in it.lowercase() })
    }

    @Test
    fun aFinishedSearchUsesTheTableThatIsReachableNow() {
        val a = AiTestFixtures.table(cx = 0f, cz = -1f, id = "A")
        val b = AiTestFixtures.table(cx = 4f, cz = -1f, id = "B")
        val result = found(false).copy(
            surface = a, tableCandidates = listOf(a, b)
        )
        val after = SpatialSpecState().then(
            head(1.9f, -1f),
            SpatialAction.RequestSurfaceScan,
            head(3f, -1f),
            result,
            SpatialAction.SnapToSurface(result.surface)
        )
        assertTrue(after.isSurfaceLocked)
        assertEquals("B", after.detectedSurface.surfaceId)
    }

    @Test
    fun finishingASearchRereadsHeadPositionAndDropsRemovedAnchors() {
        val a = NativePlaneCandidate(
            anchorUuid = "table-a",
            semanticLabel = "TABLE",
            isHorizontalUpward = true,
            positionX = 0f,
            positionY = 0.6f,
            positionZ = -1f,
            widthMeters = 0.9f,
            depthMeters = 0.7f,
            source = SurfaceSource.MESH_ANCHOR,
            viewerDistanceMeters = 1f,
            viewerDistanceKnown = true
        )
        val b = a.copy(anchorUuid = "table-b", positionX = 4f, viewerDistanceMeters = 3f)
        val removed = a.copy(anchorUuid = "table-c", positionX = 3.5f, viewerDistanceMeters = 2.5f)

        val refreshed = SceneSurfaceCatalog.refreshObservedCandidates(
            candidates = listOf(a, b, removed),
            livePlaneIds = emptySet(),
            liveMeshIds = setOf("table-a", "table-b"),
            viewerX = 3f,
            viewerZ = -1f,
            viewerPoseAvailable = true
        )
        val classification = SceneSurfaceCatalog.classifyTables(refreshed)
        assertEquals(SurfaceDiscoveryState.TABLE_READY, classification.discoveryState)
        assertEquals(listOf("table-b"), classification.accepted.map { it.anchorUuid })
    }

    @Test
    fun anOldSearchCannotRestoreRevokedAccess() {
        val s = SpatialSpecState().then(
            head(0f, 0f),
            found(true),
            SpatialAction.RequestSurfaceScan,
            SpatialAction.SurfacePermissionLost
        )
        assertNull(s.surfaceRejectedTableDistanceMeters)
        assertTrue(s.surfaceScanNonce > 1)
        assertNull(
            EngineeringSignOffExporter { "2026-12-26T12:00:00Z" }
                .generateBrief(s).spatialState.surfaceRejectedTableDistanceMeters
        )

        val late = s.then(found(false))
        assertEquals(SurfacePermissionState.DENIED, late.surfacePermissionState)
        assertFalse(late.isNativeSurfaceDetected)

        val lateSurface = s.then(SpatialAction.SyncDetectedSurface(living))
        assertFalse(lateSurface.isNativeSurfaceDetected)

        val regranted = late.then(
            SpatialAction.UpdateSurfacePermissionState(SurfacePermissionState.GRANTED),
            found(false)
        )
        assertEquals(SurfacePermissionState.GRANTED, regranted.surfacePermissionState)
        assertTrue(regranted.isNativeSurfaceDetected)

        val selected = SpatialSpecState().then(head(0f, 0f), found(true))
            .copy(surfaceCandidates = listOf(living))
            .then(SpatialAction.SelectSurfaceCandidate(living.surfaceId))
        assertNull(selected.surfaceRejectedTableDistanceMeters)

        val lost = G4Fixtures.livingSeated()
            .copy(surfaceRejectedTableDistanceMeters = 3.395f)
            .then(SpatialAction.SurfaceLost)
        assertNull(lost.surfaceRejectedTableDistanceMeters)
    }
}
