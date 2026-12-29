package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonArray
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonNumber
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonString
import com.yannabadie.spatialspeccopilot.copilot.ai.AiVerification
import com.yannabadie.spatialspeccopilot.copilot.ai.ProposalVerifier
import com.yannabadie.spatialspeccopilot.copilot.ai.RecordedProposal
import com.yannabadie.spatialspeccopilot.copilot.ai.RecordedProposals
import com.yannabadie.spatialspeccopilot.model.AiExchange
import com.yannabadie.spatialspeccopilot.model.AiMove
import com.yannabadie.spatialspeccopilot.model.AiRelayEnvelope
import com.yannabadie.spatialspeccopilot.model.AiRule
import com.yannabadie.spatialspeccopilot.model.AiSource
import com.yannabadie.spatialspeccopilot.model.AiView
import com.yannabadie.spatialspeccopilot.model.ChangeRequest
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.scene.DetectedHorizontalSurface
import com.yannabadie.spatialspeccopilot.scene.SurfaceContourPoint
import com.yannabadie.spatialspeccopilot.scene.SurfacePlacementMode
import com.yannabadie.spatialspeccopilot.scene.SurfaceSource
import java.io.File

object AiTestFixtures {

    data class CaseFixture(
        val id: String,
        val exchange: AiExchange,
        val request: ChangeRequest
    )

    fun contractsDir(): File {
        val candidates = listOf(
            File("../contracts/change-request-v1"),
            File("contracts/change-request-v1")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Missing contracts/change-request-v1 from ${File(".").absolutePath}")
    }

    fun testResource(name: String): File {
        val candidates = listOf(
            File("src/test/resources/ai/$name"),
            File("app/src/test/resources/ai/$name")
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing app/src/test/resources/ai/$name from ${File(".").absolutePath}")
    }

    private val recordedProposals: List<RecordedProposal> by lazy {
        val candidates = listOf(
            File("src/main/assets/${RecordedProposals.ASSET_PATH}"),
            File("app/src/main/assets/${RecordedProposals.ASSET_PATH}")
        )
        val asset = candidates.firstOrNull { it.isFile }
            ?: error("Missing ${RecordedProposals.ASSET_PATH} from ${File(".").absolutePath}")
        RecordedProposals.parse(asset.readText())
    }

    fun asset(path: String): File = listOf(File("src/main/assets/$path"), File("app/src/main/assets/$path")).firstOrNull { it.isFile }
        ?: error("Missing $path from ${File(".").absolutePath}")

    /** The answers kept for the three requests ready on the card. */
    val keptAnswers: List<RecordedProposal> by lazy { RecordedProposals.parse(asset(RecordedProposals.READY_ANSWERS_PATH).readText()) }

    fun kept(id: String): RecordedProposal = keptAnswers.first { it.id == id }

    /** One of the recorded Gemini answers shipped with the app, as the replay buttons load it. */
    fun recorded(id: String): RecordedProposal = recordedProposals.first { it.id == id }

    private val root: JsonObject by lazy {
        PureKotlinJson.parse(File(contractsDir(), "verifier_cases.json").readText())
            .asObjectOrThrow("verifier cases")
    }

    /** Every answer of the contract, accepted or refused. */
    val caseIds: List<String> by lazy { root.requireArray("cases").map { (it as JsonObject).requireString("id") } }

    private val sentences: JsonObject by lazy { root.requireObject("sentences") }

    private fun axis(code: String): SectionAxis = when (code) {
        "X" -> SectionAxis.X_LATERAL
        "Y" -> SectionAxis.Y_AXIAL
        "Z" -> SectionAxis.Z_FORE_AFT
        else -> error("Unknown axis $code")
    }

    fun case(
        id: String,
        source: AiSource = AiSource.LIVE,
        view: AiView = AiView.NONE,
        explanation: String = "Case $id explanation",
        assumptions: List<String> = listOf("Assumption for $id")
    ): CaseFixture {
        val json = root.requireArray("cases").map { it as JsonObject }
            .first { it.requireString("id") == id }
        val sentence = sentences.requireString(json.requireString("sentence"))
        val level = DesignLevel.entries.first {
            it.wire == (json.fields.getValue("level") as JsonNumber).value.toInt()
        }
        val moves = json.requireObject("moves").fields.map { (part, value) ->
            val vector = (value as JsonArray).items.map { (it as JsonNumber).value }
            AiMove(PartId.valueOf(part), vector[0], vector[1], vector[2])
        }
        val rules = json.requireArray("rules").map { item ->
            val values = (item as JsonArray).items
            val partA = PartId.valueOf((values[0] as JsonString).value)
            val partB = PartId.valueOf((values[1] as JsonString).value)
            AiRule(
                partA = partA,
                partB = partB,
                axis = axis((values[2] as JsonString).value),
                minGapMm = (values[3] as JsonNumber).value,
                description = "Rule ${values[0]} to ${values[1]}"
            )
        }
        val request = ChangeRequest(
            moves = moves,
            rules = rules,
            view = view,
            assumptions = assumptions,
            feasibleClaim = true,
            explanation = explanation
        )
        val envelope = AiRelayEnvelope(
            schema = "spatialspec.propose.response/1",
            requestId = "b1f7c9e2a4d84c0f9a3e5d6c7b8a9f01",
            promptId = "eafd01b1923c39c5",
            modelRequested = "gemini-4-neon",
            modelVersion = "gemini-4-neon",
            thinkingLevel = "LOW",
            location = "global",
            latencyMs = 16840,
            promptTokens = 1985,
            outputTokens = 171,
            thoughtsTokens = 1630,
            costMicroUsd = 32970L,
            finishReason = "STOP",
            modelInput = "BOXES (centre; full size)",
            modelOutput = "{\"case\":\"$id\"}"
        )
        val exchange = AiExchange(
            source = source,
            sentence = sentence,
            level = level,
            requestJson = "{\"probe\":\"$id\"}",
            envelope = envelope,
            capturedAtUtc = "2027-01-06T10:12:31Z"
        )
        return CaseFixture(id, exchange, request)
    }

    fun verified(fixture: CaseFixture): AiVerification =
        ProposalVerifier.verify(fixture.exchange.sentence, fixture.exchange.level, fixture.request)

    fun contourFor(cx: Float, cz: Float, rx: Float, rz: Float): List<SurfaceContourPoint> =
        (0 until 32).map { index ->
            val angle = (index.toDouble() / 32.0) * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * rx).toFloat(),
                cz + (kotlin.math.sin(angle) * rz).toFloat()
            )
        }

    fun roundTable(width: Float, id: String, cx: Float = 0.12f, cz: Float = -0.416f): DetectedHorizontalSurface {
        val contour = (0 until 32).map { index ->
            val angle = (index.toDouble() / 32.0) * Math.PI * 2.0
            SurfaceContourPoint(
                cx + (kotlin.math.cos(angle) * width * 0.5f).toFloat(),
                cz + (kotlin.math.sin(angle) * width * 0.5f).toFloat()
            )
        }
        return DetectedHorizontalSurface(
            surfaceId = id,
            mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
            semanticLabel = "TABLE",
            elevationYMeters = 0.742f,
            centerXMeters = cx,
            centerZMeters = cz,
            widthMeters = width,
            depthMeters = width,
            anchorUuid = "$id-anchor",
            source = SurfaceSource.MESH_ANCHOR,
            contourXZ = contour
        )
    }

    fun table(
        width: Float = 1.564f,
        depth: Float = 0.927f,
        cx: Float = 0.12f,
        cz: Float = -0.416f,
        contour: Boolean = true,
        id: String = "PICO-MESH-AI"
    ): DetectedHorizontalSurface = DetectedHorizontalSurface(
        surfaceId = id,
        mode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        semanticLabel = "TABLE",
        elevationYMeters = 0.542f,
        centerXMeters = cx,
        centerZMeters = cz,
        widthMeters = width,
        depthMeters = depth,
        anchorUuid = "$id-anchor",
        source = SurfaceSource.MESH_ANCHOR,
        contourXZ = if (contour) contourFor(cx, cz, width * 0.5f, depth * 0.5f) else emptyList()
    )

    fun seatedState(
        table: DetectedHorizontalSurface = table(),
        scale: Float = 1f,
        explode: Float = 0f
    ): SpatialSpecState = SpatialSpecState(
        detectedSurface = table,
        surfacePlacementMode = SurfacePlacementMode.DEVICE_SPATIAL_SURFACE,
        surfaceCandidates = listOf(table),
        selectedSurfaceCandidateId = table.surfaceId,
        assemblyScale = scale,
        explodeFactor = explode
    )
}
