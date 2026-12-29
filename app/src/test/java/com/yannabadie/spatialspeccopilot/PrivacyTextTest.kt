package com.yannabadie.spatialspeccopilot

import com.yannabadie.spatialspeccopilot.content.AiCardText
import com.yannabadie.spatialspeccopilot.copilot.OfflineGeometryCopilotClient
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonObject
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonArray
import com.yannabadie.spatialspeccopilot.copilot.PureKotlinJson.JsonValue
import com.yannabadie.spatialspeccopilot.copilot.SpatialCopilotRequest
import com.yannabadie.spatialspeccopilot.copilot.ai.AiRequestSerializer
import com.yannabadie.spatialspeccopilot.model.DesignLevel
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.EngineeringSignOffExporter
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What we tell people about their data follows the code: a new field in the request fails here until the texts name it. */
class PrivacyTextTest {

    private fun repositoryFile(path: String): String =
        listOf(File("../$path"), File(path)).firstOrNull { it.isFile }?.readText() ?: error("Missing $path from ${File(".").absolutePath}")

    private val policy: String by lazy { repositoryFile("PRIVACY.md") }

    private val request: String = AiRequestSerializer.serialize("Give the bay 45 mm.", DesignLevel.ALLOW_REDESIGN, 1.564f, 0.927f)

    /** Every field name of the request, at any depth, as in `parts.size_mm`. */
    private fun fields(value: JsonValue, path: String = ""): Set<String> = when (value) {
        is JsonObject -> value.fields.flatMap { (key, inner) -> (path + key).let { setOf(it) + fields(inner, "$it.") } }.toSet()
        is JsonArray -> value.items.flatMap { fields(it, path) }.toSet()
        else -> emptySet()
    }

    @Test
    fun theConsentCardNamesEverythingThatLeaves() {
        // The words of the card for each field. Identifiers and the version of the format say nothing about anybody.
        val words = mapOf(
            "sentence" to "Each sentence you send",
            "parts.size_mm" to "the sizes of the parts",
            "parts.center_mm" to "the positions of the parts",
            "rules" to "the two clearance rules",
            "design_level" to "the change level you chose",
            "table_mm" to "and your table"
        )
        val sent = fields(PureKotlinJson.parse(request))
        val unsaid = setOf("schema", "parts", "parts.id", "table_mm.width", "table_mm.depth") + sent.filter { it.startsWith("rules.") }
        assertEquals(sent, words.keys + unsaid)

        val card = AiCardText.CONSENT_SUMMARY + " " + AiCardText.CONSENT_DETAILS.joinToString(" ")
        for ((field, said) in words) assertTrue("$field is sent, but the card does not say « $said »", card.contains(said))
    }

    @Test
    fun theConsentCardNamesWhatGoesAroundTheRequest() {
        // The words of the card for each header that the app writes. The others say nothing about anybody.
        val words = mapOf("User-Agent" to "the app version", "X-Judge-Code" to "your judge code if you saved one")
        val transport = repositoryFile("app/src/main/java/com/yannabadie/spatialspeccopilot/copilot/ai/HttpsAiRelayTransport.kt")
        val sent = Regex("setRequestProperty\\(\"([^\"]+)\"").findAll(transport).map { it.groupValues[1] }.toSet()
        assertEquals(sent, words.keys + setOf("Accept", "Connection", "Content-Type"))
        val card = AiCardText.CONSENT_DETAILS.joinToString(" ")
        for ((header, said) in words) assertTrue("$header is sent, but the card does not say « $said »", card.contains(said))

        // « It uses your IP address only to limit abuse, and does not store it »: PRIVACY.md says what stays in memory.
        for ((name, text) in mapOf("PRIVACY.md" to policy, "the consent card" to card)) {
            assertTrue(name, text.contains("scrambled form of your IP address"))
            assertTrue(name, !text.contains("does not store it"))
        }
    }

    @Test
    fun theFirstSentenceSaysWhatWhenAndToWhom() {
        val first = AiCardText.CONSENT_SUMMARY
        for (said in listOf("Each sentence you send", "our server", "Google's Gemini", "No picture of your room")) {
            assertTrue(said, first.contains(said))
        }
        assertTrue("Two short lines on the card, not a page", first.length <= 160)
    }

    @Test
    fun theCardAndThePolicyNameTheOnlyTwoPressesThatSendSomething() {
        // The two ways out of the app, each behind the press that the texts name.
        val stage = repositoryFile("app/src/main/java/com/yannabadie/spatialspeccopilot/content/HomeStage.kt")
        val turnOn = stage.substringAfter("AiCardEvent.ConsentGiven -> {").substringBefore("AiCardEvent.ConsentDeclined -> {")
        val ask = stage.substringAfter("is AiCardEvent.AskPressed -> {")
        for ((call, press) in mapOf("runHealthCheck(" to turnOn, "transport.propose(" to ask)) {
            assertEquals("$call is called in one place", 1, stage.split(call).size - 1)
            assertTrue("$call waits for its press", press.contains(call))
        }

        val buttons = listOf("AiCopilotCard.kt", "SpatialPanels.kt").joinToString("\n") { repositoryFile("app/src/main/java/com/yannabadie/spatialspeccopilot/content/$it") }
        assertEquals("one button among the tools asks the AI", 1, buttons.split("AiCardEvent.AskPressed(").size - 1)
        // The card sends through one function, called by the press on a sentence and by « Ask the AI » under one's own words, and by nothing else.
        val presses = stage.substringAfter("val pressMain: (MainPress) -> Unit").substringBefore("mainPath = mainPath.after(press)")
        assertEquals(1, stage.split("handleAiEvent(AiCardEvent.AskPressed(").size - 1)
        assertTrue(stage.substringAfter("fun sendFromTheCard(").substringBefore("\n    }").contains("handleAiEvent(AiCardEvent.AskPressed("))
        assertEquals(listOf("is MainPress.Choose", "MainPress.Send"), presses.lines().fold("" to emptyList<String>()) { (press, sends), line ->
            val now = Regex("^ {12}((?:is )?MainPress\\.\\w+)").find(line)?.groupValues?.get(1) ?: press
            now to if ("sendFromTheCard(" in line) sends + now else sends
        }.second)

        val said = "sends one check that the service is available, without content. After that, only a press on a sentence or on ${AiCardText.ASK_GEMINI} sends something"
        val card = AiCardText.CONSENT_DETAILS.joinToString(" ")
        assertTrue("PRIVACY.md does not say « $said »", policy.replace("`", "").contains(said))
        assertTrue("the consent card does not say « $said »", card.contains("${AiCardText.TURN_ON} $said"))
    }

    @Test
    fun thePolicyNamesEveryFieldOfTheRequest() {
        for (field in (PureKotlinJson.parse(request) as JsonObject).fields.keys) assertTrue("`$field` is sent, but PRIVACY.md does not name it", policy.contains("`$field`"))
    }

    @Test
    fun thePolicyNamesEveryPermission() {
        val asked = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(repositoryFile("app/src/main/AndroidManifest.xml"))
            .map { it.groupValues[1].substringAfterLast('.') }.toList()
        assertEquals(listOf("SPATIAL_DATA", "INTERNET"), asked)
        assertTrue(policy.contains("It asks for two permissions"))
        for (permission in asked) assertTrue("PRIVACY.md does not name $permission", policy.contains("`$permission`"))
    }

    @Test
    fun thePolicyTellsEverythingTheRelayLogs() {
        // The words of the policy for each field of the relay's only log line (`relay/app/logs.py`).
        val words = mapOf(
            "ts" to "time", "request_id" to "a random number", "class" to "type of access (public, judge or team)",
            "outcome" to "result", "http_status" to "result", "latency_ms" to "duration", "cost_micro_usd" to "cost and size in tokens",
            "prompt_tokens" to "size in tokens", "output_tokens" to "size in tokens", "thoughts_tokens" to "size in tokens",
            "design_level" to "change level", "sentence_len" to "number of characters of your sentence", "finish_reason" to "result",
            "model_version" to "model and software versions", "prompt_id" to "model and software versions", "revision" to "model and software versions"
        )
        val logged = Regex("LOG_FIELDS = \\(([^)]*)\\)").find(repositoryFile("relay/app/logs.py"))!!.groupValues[1]
            .let { block -> Regex("\"([a-z_]+)\"").findAll(block).map { it.groupValues[1] }.toSet() }
        assertEquals(logged, words.keys)
        val row = policy.lines().single { it.startsWith("| Our relay, log ") }
        for ((field, said) in words) assertTrue("the relay logs $field, but PRIVACY.md does not say « $said »", row.contains(said))
        assertTrue(row.contains("Never your sentence, the answer, your IP address or your judge code"))
        assertTrue(row.trimEnd().endsWith("| 30 days |"))
    }

    @Test
    fun thePolicyTellsWhatTheBudgetFileKeeps() {
        // The words of the policy for each field of the relay's budget file (`relay/app/ledger.py`), and for the requests still open in it.
        val words = mapOf(
            "calls" to "How many requests", "micro_usd" to "what they cost", "day_calls" to "The count of the day",
            "open" to "its random number", "class" to "type of access", "at" to "time"
        )
        val unsaid = setOf("schema", "day_utc")
        val source = repositoryFile("relay/app/ledger.py")
        val document = Regex("def new_document[^{]*\\{(.*?)\\n {4}\\}", RegexOption.DOT_MATCHES_ALL).find(source)!!.groupValues[1]
        val hold = Regex("doc\\[\"open\"\\]\\[rid\\] = \\{([^}]*)\\}").find(source)!!.groupValues[1]
        val kept = Regex("\"([a-z_]+)\":").findAll(document + hold).map { it.groupValues[1] }.toSet()
        assertEquals(kept, words.keys + unsaid)

        val row = policy.lines().single { it.startsWith("| Our relay, budget file ") }
        for ((field, said) in words) assertTrue("the file keeps $field, but PRIVACY.md does not say « $said »", row.contains(said))
        assertTrue(row.contains("Never your sentence, the answer, your IP address or your judge code"))
        val minutes = Regex("OPEN_TTL_S = (\\d+)").find(repositoryFile("relay/app/config.py"))!!.groupValues[1].toInt() / 60
        assertTrue("an open request is closed after $minutes minutes", row.contains("more than $minutes minutes later"))
    }

    private fun SpatialSpecState.then(action: SpatialAction) = SpatialSpecReducer.reduce(this, action)

    /** Every call that writes in the log of the headset, from `Log.` to its last parenthesis. */
    private fun logCalls(source: String): List<String> = Regex("\\bLog\\.[a-z]+\\(").findAll(source).map { start ->
        var open = 0
        source.substring(start.range.first, (start.range.last until source.length).first { at ->
            open += when (source[at]) { '(' -> 1; ')' -> -1; else -> 0 }
            open == 0
        } + 1)
    }.toList()

    /** The code of a call without the words written as they are: only what it reads from the app. */
    private fun String.withoutItsWords(): String = Regex("\"([^\"\\\\]|\\\\.)*\"").replace(this) { text ->
        Regex("\\$\\{[^}]*\\}|\\$\\w+").findAll(text.value).joinToString(" ") { it.value }
    }

    /** What a press on `Ask` does without Gemini, as `runCopilotPrompt` in `HomeStage.kt`. */
    private fun SpatialSpecState.typed(words: String): SpatialSpecState {
        val answer = OfflineGeometryCopilotClient().evaluate(SpatialCopilotRequest.fromState(this, words))
        return then(
            answer.toProposalAction()
                ?: if (answer.unrecognized) SpatialAction.ReportUnrecognizedPrompt(words, answer.headline, answer.rationale) else answer.toExecutableAction()
        )
    }

    @Test
    fun theLogOfTheHeadsetNeverHoldsASentenceYouTyped() {
        assertTrue(policy.lines().single { it.startsWith("| Your headset, system log ") }.contains("your actions and their results. Never a sentence you typed"))

        // No line of the code writes the sentence, in the published app or in the one built for tests: at most its number of characters.
        val sources = listOf(File("../app/src"), File("src")).first { it.isDirectory }.walk().filter { it.extension == "kt" && "/test/" !in it.path }
        val writes = sources.flatMap { source -> logCalls(source.readText()).map { source.name to it } }.toList()
        assertTrue("the calls are found: ${writes.size}", writes.size > 40)
        for ((name, call) in writes) for (word in Regex("(?i)[\\w.]*(prompt|sentence)\\b[\\w.()]*").findAll(call.withoutItsWords()).map { it.value }) {
            assertTrue("$name writes « $word » in the log: $call", word.endsWith(".length"))
        }

        // A press on a control writes the headline and the advice of its answer: they never repeat the sentence typed before it.
        val word = "zzq"
        val sentences = listOf("explode 80%", "slice y 60% on lidar", "diagnose case ALPHA", "diagnose the weather", "do not apply rev b", "make it nicer").map { "$it $word" }
        val presses = listOf(
            SpatialAction.ManuallyMoveAvionics(-0.001f, 0f), SpatialAction.SetAssemblyScale(1.65f), SpatialAction.ScaleAssemblyBy(1.0f),
            SpatialAction.SetExplodeFactor(0.8f), SpatialAction.ToggleExplodedView, SpatialAction.SetDesignVariant(DesignVariant.REV_A_BASELINE),
            SpatialAction.ToggleDesignVariant
        )
        var onThePanel = 0
        for (start in listOf(SpatialSpecState(), G4Fixtures.livingSeated())) for (sentence in sentences) {
            val answered = start.typed(sentence)
            if (word in answered.copilotAdvisory) onThePanel++
            for (press in presses) {
                val next = answered.then(press)
                assertTrue("« $sentence », then ${press.toDslString()}", word !in next.copilotHeadline + next.copilotAdvisory + press.toDslString())
            }
        }
        assertTrue("the panel itself does repeat a sentence", onThePanel > 0)
    }

    @Test
    fun thePolicyTellsWhatTheExportedFileKeeps() {
        val row = policy.lines().single { it.startsWith("| Your headset | The last sign-off file") }
        assertEquals("up to six sentences of the session", 6, (1..20).fold(SpatialSpecState()) { state, n -> state.typed("explode $n%") }.intentLog.size)
        // The words of the policy for each field about the table. The others say how the app uses it, with the words of its panels.
        val words = mapOf(
            "surfaceId" to "the identifier that PICO OS gives it", "anchorUuid" to "the identifier that PICO OS gives it",
            "widthMeters" to "its size", "depthMeters" to "its size", "elevationYMeters" to "its height",
            "tableCandidatesCount" to "how many tables were found", "rejectedTableDistanceMeters" to "how far it was from you if it was too far",
            "offsetXMeters" to "the place of the model on it", "offsetZMeters" to "the place of the model on it", "snappedToCenter" to "the place of the model on it"
        )
        val file = EngineeringSignOffExporter { "2026-12-26T12:00:00Z" }.run { formatPrettyJson(generateBrief(G4Fixtures.livingSeated())) }
        val table = ((PureKotlinJson.parse(file) as JsonObject).fields["spatialState"] as JsonObject).fields["surfacePlacement"] as JsonObject
        assertEquals(table.fields.keys, words.keys + setOf("locked", "mode", "badgeLabel", "source", "method", "detected", "discoveryState"))
        for ((field, said) in words) assertTrue("the file keeps $field, but PRIVACY.md does not say « $said »", row.contains(said))
        assertTrue(row.contains("up to six sentences of the session"))
        assertTrue(row.contains("Until you restart the app and export again, or uninstall the app"))
        assertTrue(policy.contains("| Your headset | Whether the AI is on, and your judge code | Until you turn the AI off, clear the code or uninstall the app |"))
    }

    @Test
    fun everyTextGivesTheSameDurationsForGoogle() {
        // For this model Google keeps the checks for 30 days; the 90 days of its page are for its other models.
        val card = AiCardText.CONSENT_DETAILS.joinToString(" ")
        for ((name, text) in mapOf("PRIVACY.md" to policy, "the consent card" to card, "the demo guide" to repositoryFile("docs/LIVE-COPILOT-DEMO.md"))) {
            assertTrue("$name does not say 30 days", text.contains("up to 30 days"))
            assertTrue("$name still says 90 days", !text.contains("90 days"))
            assertTrue("$name does not say that people may read", text.contains("people at Google may read"))
        }
    }

    @Test
    fun thePolicySaysOnWhatBasisAndWhatACutRequestBecomes() {
        // A request already on its way cannot be called back: the page promises what the app does, not that nothing leaves any more.
        val cut = "The app cancels a request on its way and starts no other one"
        for (said in listOf("Your agreement", "Our legitimate interest", "standard contractual clauses", cut, "it may still reach Google")) {
            assertTrue("PRIVACY.md does not say « $said »", policy.contains(said))
        }
    }

    @Test
    fun thePolicyIsEasyToFind() {
        assertTrue("linked from the top of the README", repositoryFile("README.md").lines().take(12).any { it.contains("](PRIVACY.md)") })
        val repository = AiCardText.PRIVACY_ADDRESS.substringBefore(' ')
        assertTrue("the card gives the address where the page is", policy.contains("https://$repository/"))
        assertTrue(AiCardText.CONSENT_DETAILS.last() == "Privacy policy: ${AiCardText.PRIVACY_ADDRESS}")
        assertTrue("same developer as the app", policy.contains("Developer: Yann Abadie, France"))
    }
}
