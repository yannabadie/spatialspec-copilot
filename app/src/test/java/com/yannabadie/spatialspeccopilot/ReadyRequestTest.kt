package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRequestSerializer
import com.yannabadie.spatialspeccopilot.copilot.ai.AssumedLengths
import com.yannabadie.spatialspeccopilot.copilot.ai.LengthParse
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.copilot.ai.ReadyRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.SentenceLengths
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiProvenance
import com.yannabadie.spatialspeccopilot.model.AiRefusal
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Three sentences without a number, and the real answers kept for them: replayed without a network, checked by the app each time. */
class ReadyRequestTest {
    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)
    private val living = G4Fixtures.livingSeated()
    private val leftEdge = living.then(SpatialAction.TranslateOnSurface(-1f, 0f, drag = 1))
    private fun kept(ready: ReadyRequest) = AiTestFixtures.kept(ready.recordedId)
    private fun answer(ready: ReadyRequest, at: SpatialSpecState = living): AiProvenance = kept(ready).replay(at)!!.proposal.ai!!

    private val cable = { mm: Double -> AiRule(PartId.AVIONICS_BAY, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, mm, "") }
    private val lidar = { mm: Double -> AiRule(PartId.LIDAR_DOME, PartId.AVIONICS_BAY, SectionAxis.Y_AXIAL, mm, "") }
    private fun with(vararg rules: AiRule) = answer(ReadyRequest.GLOVE).copy(rules = rules.toList())

    /** The answers as they came on 28 December 2026, not one sign changed since. */
    @Test
    fun theKeptAnswersAreTheRealOnes() {
        assertEquals(ReadyRequest.entries.map { it.recordedId }, AiTestFixtures.keptAnswers.map { it.id })
        for (ready in ReadyRequest.entries) {
            val kept = kept(ready)
            assertEquals(ready.sentence, kept.sentence)
            assertEquals("gemini-4-neon", kept.envelope.modelVersion)
            assertEquals(DesignLevel.ALLOW_REDESIGN, kept.level)
            assertTrue(kept.capturedAtUtc, kept.capturedAtUtc.matches(Regex("2026-12-28T12:(49|51|53):[0-9]{2}Z")))
            assertTrue("the model was asked this very sentence", kept.envelope.modelInput.endsWith("USER SENTENCE\n\"${ready.sentence}\"\n"))
            val raw = PureKotlinJson.parse(AiTestFixtures.asset("ai/recorded-answers-v12.json").readText()).asObjectOrThrow("answers")
            val request = raw.requireArray("entries").map { it as JsonObject }.first { it.requireString("id") == ready.recordedId }.requireObject("request")
            assertEquals("and the request is the one that the app sends", request, PureKotlinJson.parse(kept.requestJson))
        }
        assertEquals(listOf("fb525dadf9c545e2f44feb1e1ff9289f", "00bc45387b558d11f987949457e8148d", "904d406e8dda46d06d1ffd67066013e7"), ReadyRequest.entries.map { kept(it).envelope.requestId })
    }

    /** The scene of the guide: right where the module arrives, refused at the edge of the same table. */
    @Test
    fun eachOneIsRightInTheRoomAndRefusedAtItsEdge() {
        for (ready in ReadyRequest.entries) {
            assertEquals(ready.name, AiVerdict.VERIFIED, answer(ready).verdict)
            assertEquals(ready.name, listOf(AiRefusal.NOT_HERE), answer(ready, leftEdge).refusals)
        }
        assertEquals("6.5 cm past the usable edge", kept(ReadyRequest.GLOVE).replay(leftEdge)!!.proposal.roomPlan!!.summaryLine)
    }

    @Test
    fun theFirstLineSaysWhatTheAiAssumed() {
        assertEquals("The AI assumed 100 mm for a gloved hand.", AssumedLengths.line(ReadyRequest.GLOVE.sentence, answer(ReadyRequest.GLOVE)))
        assertEquals("The AI assumed 50 mm to lift the lid.", AssumedLengths.line(ReadyRequest.LID.sentence, answer(ReadyRequest.LID)))
        assertEquals("The AI assumed 10 mm more for each gap.", AssumedLengths.line(ReadyRequest.LAUNCH.sentence, answer(ReadyRequest.LAUNCH)))
        // Asked six times, it answered 100, 50, 60, 75, 50 and 50 mm: the line gives the number of this answer.
        assertEquals("The AI assumed 50 mm for a gloved hand.", AssumedLengths.line(ReadyRequest.GLOVE.sentence, with(cable(50.0))))
        assertEquals("not the same room for both", "The AI assumed 40 and 30 mm.", AssumedLengths.line(ReadyRequest.LAUNCH.sentence, with(cable(40.0), lidar(30.0))))
        assertEquals("The AI assumed 12.5 mm more for each gap.", AssumedLengths.line(ReadyRequest.LAUNCH.sentence, with(cable(42.5), lidar(37.5))))
        assertEquals("nothing more than the rules", "The AI assumed 30 and 25 mm.", AssumedLengths.line(ReadyRequest.LAUNCH.sentence, with(cable(30.0), lidar(25.0))))
        val radiator = AiRule(PartId.THERMAL_RADIATOR, PartId.CORE_MANIFOLD, SectionAxis.X_LATERAL, 5.0, "")
        assertEquals("a third gap", "The AI assumed 40 and 35 and 5 mm.", AssumedLengths.line(ReadyRequest.LAUNCH.sentence, with(cable(40.0), lidar(35.0), radiator)))
    }

    @Test
    fun aLengthOfTheSentenceIsNotAssumed() {
        assertNull(AssumedLengths.line("Leave at least 45 mm between the box and the column.", with(cable(45.0))))
        assertNull(AssumedLengths.corrected("Leave at least 45 mm between the box and the column.", with(cable(45.0))))
        assertEquals("The AI assumed 60 mm between the box and the column.", AssumedLengths.line("My arm must fit in there.", with(cable(60.0))))
        assertEquals("only the other one", "The AI assumed 30 mm between the LiDAR and the box.", AssumedLengths.line("At least 45 mm for the cable, and some room above the box.", with(cable(45.0), lidar(30.0))))
        assertNull("no rule of its own", AssumedLengths.line(ReadyRequest.LAUNCH.sentence, with()))
        val refused = AiTestFixtures.recorded("REC-3")
        assertNull("« at least 110 mm » was asked for", AssumedLengths.line(refused.sentence, refused.replay(living)!!.proposal.ai!!))
    }

    /** « Too tight? Say how much. » : the sentence is written out, the number is the only thing to change, and the check accepts it. */
    @Test
    fun theCorrectedSentenceCarriesTheNumberToChange() {
        val written = ReadyRequest.entries.associateWith { AssumedLengths.corrected(it.sentence, answer(it))!! }
        assertEquals("A gloved hand needs 100 mm between the black box and the blue column.", written[ReadyRequest.GLOVE])
        assertEquals("The lid of the box needs 50 mm above it to open.", written[ReadyRequest.LID])
        assertEquals("Everything shakes at launch. Leave 40 mm between the box and the column, and 35 mm between the box and the LiDAR.", written[ReadyRequest.LAUNCH])
        for ((ready, sentence) in written) {
            val lengths = (SentenceLengths.parse(sentence) as LengthParse.Ok).lengths
            assertEquals(ready.name, answer(ready).rules.map { it.minGapMm }.sorted(), lengths.map { it.mm }.sorted())
            assertTrue(sentence.length <= AiRequestSerializer.MAX_SENTENCE_CODE_POINTS)
            val range = AssumedLengths.numberIn(sentence)!!
            assertEquals(AssumedLengths.millimetres(answer(ready).rules.first().minGapMm), sentence.substring(range))
            // An answer that takes the number of the sentence passes the check, and has assumed nothing.
            val asked = ChangeRequest(answer(ready).moves, answer(ready).rules, AiView.NONE, emptyList(), true, "")
            assertEquals("${ready.name}: every length of the sentence is answered", AiVerdict.VERIFIED, ProposalVerifier.verify(sentence, DesignLevel.ALLOW_REDESIGN, asked).verdict)
            assertNull(ready.name, AssumedLengths.line(sentence, answer(ready)))
            // An answer with another number does not.
            val other = asked.copy(rules = asked.rules.map { it.copy(minGapMm = it.minGapMm - 5.0) })
            assertTrue(AiRefusal.UNCOVERED_REQUIREMENT in ProposalVerifier.verify(sentence, DesignLevel.ALLOW_REDESIGN, other).refusals)
        }
        assertEquals("My arm must fit in there. At least 60 mm.", AssumedLengths.corrected("My arm must fit in there.", with(cable(60.0))))
        assertTrue(SentenceLengths.parse("My arm must fit in there. At least 60 mm.") is LengthParse.Ok)
        // With two lengths at once, the person writes: a number alone would not say which gap it is for.
        assertEquals("Room for my arm and my tool.", AssumedLengths.corrected("Room for my arm and my tool.", with(cable(60.0), lidar(40.0))))
        for (one in listOf(cable(40.0), lidar(35.0))) assertEquals(ReadyRequest.LAUNCH.sentence, AssumedLengths.corrected(ReadyRequest.LAUNCH.sentence, with(one)))
    }

    /** « The AI assumed 110 mm. » is as clear as an answer that passes: 90 mm further out is all that the design allows. */
    @Test
    fun anAssumptionTooLargeForThisDesignIsRefusedByThePart() {
        val request = ChangeRequest(listOf(AiMove(PartId.AVIONICS_BAY, -90.0, -20.0, 0.0)), listOf(cable(110.0)), AiView.NONE, emptyList(), true, "")
        val verification = ProposalVerifier.verify(ReadyRequest.GLOVE.sentence, DesignLevel.ALLOW_REDESIGN, request)
        assertEquals(listOf(AiRefusal.TARGET_NOT_MET), verification.refusals)
        assertEquals(109.5f, verification.best.getValue("G1").inL2Mm, 0.01f)
    }

    @Test
    fun noneOfTheReadySentencesHasANumberOrAJargonWord() {
        for (ready in ReadyRequest.entries) {
            assertFalse(ready.sentence, ready.sentence.any { it.isDigit() })
            assertTrue((SentenceLengths.parse(ready.sentence) as LengthParse.Ok).lengths.isEmpty())
            for (word in listOf("avionics", "manifold", "clearance", "lateral")) assertFalse(ready.sentence, word in ready.sentence.lowercase())
            assertEquals(ready, ReadyRequest.of(ready.sentence))
        }
        assertNull(ReadyRequest.of("Something else."))
    }
}
