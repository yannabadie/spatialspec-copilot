package com.yannabadie.spatialspeccopilot.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.util.Log
import com.pico.spatial.core.ecs.AmbientAudioComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.Directivity
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import com.yannabadie.spatialspeccopilot.model.AiVerdict
import com.yannabadie.spatialspeccopilot.model.ConstraintStatus
import com.yannabadie.spatialspeccopilot.model.DesignVariant
import com.yannabadie.spatialspeccopilot.model.PartId
import com.yannabadie.spatialspeccopilot.model.SectionAxis
import com.yannabadie.spatialspeccopilot.model.SpatialAction
import com.yannabadie.spatialspeccopilot.model.SpatialSpecReducer
import com.yannabadie.spatialspeccopilot.model.SpatialSpecState
import com.yannabadie.spatialspeccopilot.model.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class SpatialAudioCue(
    val cueId: String,
    val fileName: String,
    val defaultGain: Float,
    val cooldownMs: Long = 0L,
    val gestureSummary: String
) {
    PART_TAP(
        cueId = "sfx_part_tap",
        fileName = "sfx_part_tap.wav",
        defaultGain = 0.92f,
        gestureSummary = "3D part selection / spatial tap on sub-assembly"
    ),
    EXPLODE_TOGGLE(
        cueId = "sfx_explode_toggle",
        fileName = "sfx_explode_toggle.wav",
        defaultGain = 0.90f,
        cooldownMs = 140L,
        gestureSummary = "Exploded view expansion / dock regrouping"
    ),
    SECTION_CUT(
        cueId = "sfx_section_cut",
        fileName = "sfx_section_cut.wav",
        defaultGain = 0.88f,
        cooldownMs = 140L,
        gestureSummary = "Cross-section laser plane activation / sweep"
    ),
    MEASURE_PIN(
        cueId = "sfx_measure_pin",
        fileName = "sfx_measure_pin.wav",
        defaultGain = 0.90f,
        gestureSummary = "3D caliper measurement pin placement / inspection"
    ),
    REV_ALERT(
        cueId = "sfx_rev_alert",
        fileName = "sfx_rev_alert.wav",
        defaultGain = 0.88f,
        gestureSummary = "Baseline Rev A view with amber clearance advisories"
    ),
    REV_PASS(
        cueId = "sfx_rev_pass",
        fileName = "sfx_rev_pass.wav",
        defaultGain = 0.92f,
        gestureSummary = "Mitigated Rev B switch — all 5/5 emerald PASS"
    ),
    COPILOT_PROMPT(
        cueId = "sfx_copilot_prompt",
        fileName = "sfx_copilot_prompt.wav",
        defaultGain = 0.88f,
        gestureSummary = "SpatialSpec Copilot prompt dispatch"
    ),
    COPILOT_APPLY(
        cueId = "sfx_copilot_apply",
        fileName = "sfx_copilot_apply.wav",
        defaultGain = 0.90f,
        gestureSummary = "SpatialSpec Copilot spatial plan applied to 3D scene"
    ),
    HAND_PINCH(
        cueId = "sfx_hand_pinch",
        fileName = "sfx_hand_pinch.wav",
        defaultGain = 0.85f,
        cooldownMs = 180L,
        gestureSummary = "Gaze hover / hand pinch / 3D drag or scale micro-tactile tick"
    ),
    SURFACE_SNAP(
        cueId = "sfx_surface_snap",
        fileName = "sfx_surface_snap.wav",
        defaultGain = 0.92f,
        cooldownMs = 160L,
        gestureSummary = "Magnetic surface placement / anchoring on horizontal plane"
    );

    val assetRelativePath: String
        get() = "audio/$fileName"

    val assetUri: String
        get() = "asset://$assetRelativePath"

    companion object {
        fun parseCue(raw: String?): SpatialAudioCue? {
            val cleaned = raw?.trim()?.lowercase(Locale.US)?.removeSuffix(".wav") ?: return null
            return entries.firstOrNull { cue ->
                cue.cueId.equals(cleaned, ignoreCase = true) ||
                    cue.name.equals(cleaned, ignoreCase = true) ||
                    cue.cueId.removePrefix("sfx_").equals(cleaned, ignoreCase = true)
            }
        }
    }
}

data class WavHeaderInfo(
    val audioFormat: Int,
    val numChannels: Int,
    val sampleRateHz: Int,
    val bitsPerSample: Int,
    val dataBytes: Int
) {
    val isValidPcm48k16Bit: Boolean
        get() = audioFormat == 1 &&
            numChannels in 1..2 &&
            sampleRateHz == 48_000 &&
            bitsPerSample == 16 &&
            dataBytes > 0

    val durationSeconds: Double
        get() {
            val bytesPerSampleFrame = numChannels * (bitsPerSample / 8)
            if (bytesPerSampleFrame <= 0 || sampleRateHz <= 0) return 0.0
            return dataBytes.toDouble() / (bytesPerSampleFrame.toDouble() * sampleRateHz.toDouble())
        }
}

object SpatialAudioCatalog {
    const val AMBIENT_ID: String = "amb_orbital_lab_loop"
    const val AMBIENT_FILE_NAME: String = "amb_orbital_lab_loop.wav"
    const val AMBIENT_RELATIVE_PATH: String = "audio/$AMBIENT_FILE_NAME"
    const val AMBIENT_ASSET_URI: String = "asset://$AMBIENT_RELATIVE_PATH"
    const val MANIFEST_RELATIVE_PATH: String = "audio/AUDIO-LICENSE-MANIFEST.md"
    const val DEFAULT_AMBIENT_GAIN: Float = 0.52f

    val allWavRelativePaths: List<String>
        get() = listOf(AMBIENT_RELATIVE_PATH) + SpatialAudioCue.entries.map { it.assetRelativePath }

    fun parseWavHeader(bytes: ByteArray): WavHeaderInfo? {
        if (bytes.size < 44) return null
        if (ascii(bytes, 0, 4) != "RIFF" || ascii(bytes, 8, 4) != "WAVE") return null

        var cursor = 12
        var audioFormat = -1
        var channels = -1
        var sampleRate = -1
        var bitsPerSample = -1
        var dataBytes = -1

        while (cursor + 8 <= bytes.size) {
            val chunkId = ascii(bytes, cursor, 4)
            val chunkSize = ByteBuffer.wrap(bytes, cursor + 4, 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .int
            val dataStart = cursor + 8
            if (chunkSize < 0) break

            when (chunkId) {
                "fmt " -> {
                    if (dataStart + 16 <= bytes.size) {
                        val fmtBuf = ByteBuffer.wrap(bytes, dataStart, 16)
                            .order(ByteOrder.LITTLE_ENDIAN)
                        audioFormat = fmtBuf.short.toInt() and 0xFFFF
                        channels = fmtBuf.short.toInt() and 0xFFFF
                        sampleRate = fmtBuf.int
                        fmtBuf.int // byteRate
                        fmtBuf.short // blockAlign
                        bitsPerSample = fmtBuf.short.toInt() and 0xFFFF
                    }
                }
                "data" -> {
                    dataBytes = chunkSize
                    break
                }
            }

            val paddedSize = chunkSize + (chunkSize and 1)
            val next = dataStart.toLong() + paddedSize.toLong()
            if (next <= cursor || next > Int.MAX_VALUE) break
            cursor = next.toInt()
        }

        if (audioFormat < 0 || dataBytes < 0) return null
        return WavHeaderInfo(
            audioFormat = audioFormat,
            numChannels = channels,
            sampleRateHz = sampleRate,
            bitsPerSample = bitsPerSample,
            dataBytes = dataBytes
        )
    }

    private fun ascii(bytes: ByteArray, offset: Int, length: Int): String =
        String(bytes, offset, length, Charsets.US_ASCII)
}

data class SpatialCuePlaybackEvent(
    val cue: SpatialAudioCue,
    val worldPosition: Vec3,
    val gain: Float
)

interface SpatialSoundEngine {
    val activeBackendName: String
    fun startAmbientLoop(gain: Float)
    fun pauseAmbientLoop()
    fun stopAmbientLoop()
    fun playSpatialSfx(cue: SpatialAudioCue, worldPosition: Vec3, gain: Float)
    fun stopAllSfx()
    fun release()
}

/**
 * Pure-Kotlin lifecycle & gesture-routing controller for SpatialSpec Copilot audio.
 * Testable in standard JVM unit tests via [SpatialSoundEngine] injection without Android stubs.
 */
class SpatialAudioController(
    private val engine: SpatialSoundEngine,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    initialMuted: Boolean = false,
    initialAmbientEnabled: Boolean = true
) {
    var isMuted: Boolean = initialMuted
        private set

    var isAmbientEnabled: Boolean = initialAmbientEnabled
        private set

    var isPausedByLifecycle: Boolean = false
        private set

    var isReleased: Boolean = false
        private set

    var isAmbientCurrentlyPlaying: Boolean = false
        private set

    private val lastPlayedTimestampMs: MutableMap<SpatialAudioCue, Long> = mutableMapOf()

    fun syncFromState(muted: Boolean, ambientEnabled: Boolean) {
        if (isReleased) return
        val changed = (isMuted != muted) || (isAmbientEnabled != ambientEnabled)
        isMuted = muted
        isAmbientEnabled = ambientEnabled
        if (changed) {
            if (isMuted) {
                engine.stopAllSfx()
            }
            refreshAmbientPlayback()
        } else if (!isPausedByLifecycle && shouldPlayAmbient() && !isAmbientCurrentlyPlaying) {
            refreshAmbientPlayback()
        }
    }

    fun startIfEligible() {
        if (isReleased) return
        refreshAmbientPlayback()
    }

    fun setMuted(muted: Boolean) {
        syncFromState(muted = muted, ambientEnabled = isAmbientEnabled)
    }

    fun setAmbientEnabled(enabled: Boolean) {
        syncFromState(muted = isMuted, ambientEnabled = enabled)
    }

    fun onPromptDispatched(copilotPanelPosition: Vec3 = DEFAULT_COPILOT_PANEL_POS) {
        triggerCue(SpatialAudioCue.COPILOT_PROMPT, copilotPanelPosition)
    }

    fun onActionApplied(
        previousState: SpatialSpecState,
        nextState: SpatialSpecState,
        action: SpatialAction
    ): SpatialCuePlaybackEvent? {
        if (isReleased) return null

        // Sync mute/ambient flags first if action modified audio settings
        syncFromState(
            muted = nextState.isAudioMuted,
            ambientEnabled = nextState.isAmbientAudioEnabled
        )

        val resolved: Pair<SpatialAudioCue, Vec3>? = when (action) {
            is SpatialAction.SelectPart ->
                SpatialAudioCue.PART_TAP to partWorldPosition(nextState, action.partId)

            SpatialAction.ToggleExplodedView ->
                SpatialAudioCue.EXPLODE_TOGGLE to nextState.effectivePivotMeters

            is SpatialAction.SetExplodeFactor -> {
                if (abs(nextState.explodeFactor - previousState.explodeFactor) >= 0.04f) {
                    SpatialAudioCue.EXPLODE_TOGGLE to nextState.effectivePivotMeters
                } else {
                    null
                }
            }

            SpatialAction.ToggleSectionCut ->
                SpatialAudioCue.SECTION_CUT to sectionWorldPosition(nextState)

            is SpatialAction.SetSectionCut,
            is SpatialAction.SetSectionAxis ->
                SpatialAudioCue.SECTION_CUT to sectionWorldPosition(nextState)

            is SpatialAction.SetSectionDepth -> {
                if (abs(nextState.sectionDepth - previousState.sectionDepth) >= 0.04f) {
                    SpatialAudioCue.SECTION_CUT to sectionWorldPosition(nextState)
                } else {
                    null
                }
            }

            SpatialAction.ToggleMeasurementPins ->
                SpatialAudioCue.MEASURE_PIN to pinWorldPosition(nextState)

            is SpatialAction.SetMeasurementPins ->
                if (action.visible) {
                    SpatialAudioCue.MEASURE_PIN to pinWorldPosition(nextState)
                } else {
                    null
                }

            SpatialAction.ToggleDesignVariant,
            is SpatialAction.SetDesignVariant -> {
                if (nextState.designVariant == DesignVariant.REV_B_MITIGATED) {
                    SpatialAudioCue.REV_PASS to nextState.effectivePivotMeters
                } else {
                    SpatialAudioCue.REV_ALERT to partWorldPosition(nextState, PartId.AVIONICS_BAY)
                }
            }

            SpatialAction.FocusTightestClearance ->
                SpatialAudioCue.REV_ALERT to partWorldPosition(nextState, nextState.auditSummary.tightestPartId)

            is SpatialAction.ExecuteCopilotPlan -> {
                val entry = nextState.intentLog.firstOrNull { it.intentId == action.intentId }
                if (entry?.decision == "APPLIED") {
                    SpatialAudioCue.COPILOT_APPLY to nextState.effectivePivotMeters
                } else {
                    null
                }
            }

            is SpatialAction.UpdateHoverFocus -> {
                val hovered = action.partId
                if (hovered != null && hovered != previousState.hoveredPartId) {
                    SpatialAudioCue.HAND_PINCH to partWorldPosition(nextState, hovered)
                } else {
                    null
                }
            }

            is SpatialAction.ManipulateOrbit,
            is SpatialAction.SetTurntablePitch,
            is SpatialAction.RotateTurntable,
            is SpatialAction.SetTurntableYaw,
            is SpatialAction.ScaleAssemblyBy,
            is SpatialAction.SetAssemblyScale ->
                SpatialAudioCue.HAND_PINCH to partWorldPosition(nextState, nextState.focusedPartId)

            is SpatialAction.SnapToSurface,
            SpatialAction.FloatInStage,
            SpatialAction.ToggleSurfacePlacement ->
                // In the air before and after, because the table is too far: nothing was placed.
                if (action == SpatialAction.FloatInStage || previousState.isSurfaceLocked || nextState.isSurfaceLocked) {
                    SpatialAudioCue.SURFACE_SNAP to surfaceAnchorWorldPosition(nextState)
                } else {
                    null
                }

            is SpatialAction.TranslateOnSurface,
            is SpatialAction.SetSurfaceOffset -> {
                if (nextState.surfaceSnappedToCenter && !previousState.surfaceSnappedToCenter) {
                    SpatialAudioCue.SURFACE_SNAP to surfaceAnchorWorldPosition(nextState)
                } else {
                    SpatialAudioCue.HAND_PINCH to surfaceAnchorWorldPosition(nextState)
                }
            }

            SpatialAction.ToggleClearanceZones,
            is SpatialAction.SetClearanceZones ->
                SpatialAudioCue.REV_ALERT to nextState.effectivePivotMeters

            SpatialAction.ResetWorkspace ->
                SpatialAudioCue.REV_ALERT to nextState.effectivePivotMeters

            is SpatialAction.TriggerAudioTestCue ->
                action.cue to nextState.effectivePivotMeters

            is SpatialAction.CompleteSignOffExport -> {
                val cue = if (nextState.auditSummary.warningParts == 0) {
                    SpatialAudioCue.REV_PASS
                } else {
                    SpatialAudioCue.COPILOT_APPLY
                }
                cue to DEFAULT_COPILOT_PANEL_POS
            }

            is SpatialAction.ManuallyMoveAvionics -> {
                val cue = if (passingGaps(nextState) > passingGaps(previousState)) {
                    SpatialAudioCue.REV_PASS
                } else {
                    SpatialAudioCue.HAND_PINCH
                }
                cue to partWorldPosition(nextState, PartId.AVIONICS_BAY)
            }

            // The alert goes with the red sign: a rejected proposal that is not shown stays silent.
            is SpatialAction.ProposeCopilotPlan -> {
                val shown = nextState.pendingProposal
                if (shown !== previousState.pendingProposal && shown?.ai?.verdict == AiVerdict.REJECTED) {
                    SpatialAudioCue.REV_ALERT to nextState.effectivePivotMeters
                } else {
                    null
                }
            }

            // A refused confirmation also clears the pending proposal, so read the decision itself.
            SpatialAction.ConfirmCopilotProposal ->
                if (SpatialSpecReducer.diagnosisDecision(previousState, nextState, action) == "APPLIED") {
                    val cue = if (passingGaps(nextState) > passingGaps(previousState)) {
                        SpatialAudioCue.REV_PASS
                    } else {
                        SpatialAudioCue.COPILOT_APPLY
                    }
                    cue to nextState.effectivePivotMeters
                } else {
                    null
                }

            else -> null
        }

        val (cue, worldPos) = resolved ?: return null
        return triggerCue(cue, worldPos)
    }

    fun triggerCue(
        cue: SpatialAudioCue,
        worldPosition: Vec3,
        gainOverride: Float? = null
    ): SpatialCuePlaybackEvent? {
        if (isReleased || isMuted || isPausedByLifecycle) return null
        val now = clockMillis()
        if (cue.cooldownMs > 0L) {
            val prev = lastPlayedTimestampMs[cue]
            if (prev != null && (now - prev) < cue.cooldownMs) {
                return null
            }
        }
        lastPlayedTimestampMs[cue] = now
        val effectiveGain = (gainOverride ?: cue.defaultGain).coerceIn(0.0f, 1.0f)
        engine.playSpatialSfx(cue, worldPosition, effectiveGain)
        return SpatialCuePlaybackEvent(cue = cue, worldPosition = worldPosition, gain = effectiveGain)
    }

    fun onLifecyclePause() {
        if (isReleased) return
        isPausedByLifecycle = true
        if (isAmbientCurrentlyPlaying) {
            engine.pauseAmbientLoop()
            isAmbientCurrentlyPlaying = false
        }
        engine.stopAllSfx()
    }

    fun onLifecycleResume() {
        if (isReleased) return
        isPausedByLifecycle = false
        refreshAmbientPlayback()
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        isAmbientCurrentlyPlaying = false
        engine.stopAmbientLoop()
        engine.stopAllSfx()
        engine.release()
        lastPlayedTimestampMs.clear()
    }

    private fun shouldPlayAmbient(): Boolean =
        !isReleased && !isPausedByLifecycle && !isMuted && isAmbientEnabled

    private fun refreshAmbientPlayback() {
        if (shouldPlayAmbient()) {
            engine.startAmbientLoop(SpatialAudioCatalog.DEFAULT_AMBIENT_GAIN)
            isAmbientCurrentlyPlaying = true
        } else if (isAmbientCurrentlyPlaying) {
            engine.pauseAmbientLoop()
            isAmbientCurrentlyPlaying = false
        }
    }

    private fun passingGaps(state: SpatialSpecState): Int {
        val live = state.liveClearances
        return listOf(live.avnCore, live.optAvn).count { it.status == ConstraintStatus.PASS }
    }

    private fun partWorldPosition(state: SpatialSpecState, partId: PartId): Vec3 =
        state.effectivePivotMeters + (state.worldOffsetFor(partId) * state.assemblyScale)

    private fun sectionWorldPosition(state: SpatialSpecState): Vec3 {
        val plane = state.sectionPlaneMeters * state.assemblyScale
        val delta = when (state.sectionAxis) {
            SectionAxis.X_LATERAL -> Vec3(plane, 0f, 0f)
            SectionAxis.Y_AXIAL -> Vec3(0f, plane, 0f)
            SectionAxis.Z_FORE_AFT -> Vec3(0f, 0f, plane)
        }
        return state.effectivePivotMeters + delta
    }

    private fun pinWorldPosition(state: SpatialSpecState): Vec3 {
        val firstPin = state.measurementPins.firstOrNull()
        return if (firstPin != null) {
            state.effectivePivotMeters + (firstPin.worldAnchorOffset * state.assemblyScale)
        } else {
            state.effectivePivotMeters
        }
    }

    private fun surfaceAnchorWorldPosition(state: SpatialSpecState): Vec3 =
        Vec3(
            state.detectedSurface.centerXMeters + state.surfaceOffsetXMeters,
            state.detectedSurface.elevationYMeters,
            state.detectedSurface.centerZMeters + state.surfaceOffsetZMeters
        )

    companion object {
        val DEFAULT_COPILOT_PANEL_POS: Vec3 = Vec3(0.56f, 1.43f, -1.48f)
    }
}

/**
 * Production PICO OS 6 Spatial Audio engine backed by PICO Spatial SDK `6.3.4` ECS
 * ([AudioResource] + [AmbientAudioComponent] + 3D [ObjectAudioComponent] emitters),
 * paired with a deterministic Android [MediaPlayer] + [SoundPool] stereo-panned fallback
 * so audio cues remain guaranteed during startup pre-warm or if an emulator audio HAL
 * bypasses ECS spatialization.
 */
class AndroidPicoSpatialSoundEngine(
    private val context: Context
) : SpatialSoundEngine {

    private val audioResources: MutableMap<String, AudioResource> = mutableMapOf()
    private val sfxEmitters: MutableMap<SpatialAudioCue, Entity> = mutableMapOf()
    private val sfxControllers: MutableMap<SpatialAudioCue, AudioPlayerController> = mutableMapOf()
    private var ambientEntity: Entity? = null
    private var ambientController: AudioPlayerController? = null
    private var audioRootEntity: Entity? = null

    private var fallbackMediaPlayer: MediaPlayer? = null
    private var fallbackSoundPool: SoundPool? = null
    private val soundPoolIds: MutableMap<SpatialAudioCue, Int> = mutableMapOf()
    private val loadedPoolIds: MutableSet<Int> = mutableSetOf()

    private var ecsReady: Boolean = false
    private var ambientDesiredPlaying: Boolean = false
    private var ambientDesiredGain: Float = SpatialAudioCatalog.DEFAULT_AMBIENT_GAIN
    private var released: Boolean = false

    override val activeBackendName: String
        get() = if (ecsReady) "PICO_ECS_SPATIAL_AUDIO_6_3_4" else "ANDROID_SOUNDPOOL_FALLBACK"

    init {
        initAndroidFallback()
    }

    private fun initAndroidFallback() {
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedPoolIds += sampleId
                }
            }
            SpatialAudioCue.entries.forEach { cue ->
                context.assets.openFd(cue.assetRelativePath).use { afd ->
                    soundPoolIds[cue] = pool.load(afd, 1)
                }
            }
            fallbackSoundPool = pool

            context.assets.openFd(SpatialAudioCatalog.AMBIENT_RELATIVE_PATH).use { afd ->
                val mp = MediaPlayer()
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                mp.isLooping = true
                mp.prepare()
                mp.setVolume(SpatialAudioCatalog.DEFAULT_AMBIENT_GAIN, SpatialAudioCatalog.DEFAULT_AMBIENT_GAIN)
                fallbackMediaPlayer = mp
            }
            Log.i(TAG_AUDIO, "Android SoundPool/MediaPlayer fallback initialized (11 WAV assets ready)")
        }.onFailure { err ->
            Log.w(TAG_AUDIO, "Android fallback audio init warning: ${err.message}")
        }
    }

    /**
     * Attaches ECS [AmbientAudioComponent] and 10 3D [ObjectAudioComponent] emitters to [stageRoot]
     * and preloads all 11 uncompressed 48 kHz WAV [AudioResource] handles via `LoadType.FROM_ASSETS`.
     */
    suspend fun attachToStageScene(stageRoot: Entity) {
        if (released || ecsReady) return
        try {
            val loadedMap = withContext(Dispatchers.IO) {
                val map = linkedMapOf<String, AudioResource>()
                map[SpatialAudioCatalog.AMBIENT_ID] = AudioResource.load(
                    name = SpatialAudioCatalog.AMBIENT_ID,
                    path = SpatialAudioCatalog.AMBIENT_ASSET_URI,
                    loadType = LoadType.FROM_ASSETS
                )
                SpatialAudioCue.entries.forEach { cue ->
                    map[cue.cueId] = AudioResource.load(
                        name = cue.cueId,
                        path = cue.assetUri,
                        loadType = LoadType.FROM_ASSETS
                    )
                }
                map
            }
            if (released) {
                loadedMap.values.forEach { runCatching { it.close() } }
                return
            }

            audioResources.putAll(loadedMap)

            val root = Entity().apply {
                setName("spatial_audio_root")
            }
            val ambNode = Entity().apply {
                setName("orbital_lab_ambient_node")
                components.set(AmbientAudioComponent(1.0f))
            }
            root.addChild(ambNode)
            ambientEntity = ambNode
            audioResources[SpatialAudioCatalog.AMBIENT_ID]?.let { res ->
                ambientController = ambNode.prepareAudio(res)
            }

            SpatialAudioCue.entries.forEach { cue ->
                val emitter = Entity().apply {
                    setName("emitter_3d_${cue.cueId}")
                    components.set(
                        ObjectAudioComponent(
                            volume = 1.0f,
                            directivity = Directivity(0.45f, 1.6f),
                            distanceAttenuationMode = DistanceAttenuationMode.INVERSE_SQUARED,
                            reverbVolume = 0.55f
                        )
                    )
                }
                root.addChild(emitter)
                sfxEmitters[cue] = emitter
                audioResources[cue.cueId]?.let { res ->
                    sfxControllers[cue] = emitter.prepareAudio(res)
                }
            }

            stageRoot.addChild(root)
            audioRootEntity = root
            ecsReady = true
            Log.i(
                TAG_AUDIO,
                "PICO Spatial SDK 6.3.4 ECS audio graph attached: 1 AmbientAudioComponent + ${sfxControllers.size} ObjectAudioComponent 3D emitters"
            )

            // Hand over active ambient playback smoothly from fallback MediaPlayer to ECS AmbientAudioComponent
            if (ambientDesiredPlaying) {
                val startedEcs = startEcsAmbient(ambientDesiredGain)
                if (startedEcs) {
                    runCatching {
                        if (fallbackMediaPlayer?.isPlaying == true) {
                            fallbackMediaPlayer?.pause()
                        }
                    }
                }
            }
        } catch (err: Throwable) {
            Log.w(
                TAG_AUDIO,
                "ECS SpatialAudio setup fell back to Android SoundPool/MediaPlayer (${err.javaClass.simpleName}: ${err.message})"
            )
            ecsReady = false
        }
    }

    override fun startAmbientLoop(gain: Float) {
        if (released) return
        ambientDesiredPlaying = true
        ambientDesiredGain = gain.coerceIn(0.0f, 1.0f)

        val playedEcs = if (ecsReady) startEcsAmbient(ambientDesiredGain) else false
        if (!playedEcs) {
            runCatching {
                fallbackMediaPlayer?.let { mp ->
                    mp.setVolume(ambientDesiredGain, ambientDesiredGain)
                    if (!mp.isPlaying) {
                        mp.start()
                    }
                    Log.i(TAG_AUDIO, "Ambient loop active via Android MediaPlayer (gain=$ambientDesiredGain)")
                }
            }
        }
    }

    private fun startEcsAmbient(gain: Float): Boolean =
        runCatching {
            val ctrl = ambientController ?: return false
            ctrl.setLoop(true)
            ctrl.setVolume(gain)
            val ok = ctrl.play()
            if (ok) {
                Log.i(TAG_AUDIO, "Ambient loop active via ECS AmbientAudioComponent (gain=$gain)")
            }
            ok
        }.getOrDefault(false)

    override fun pauseAmbientLoop() {
        ambientDesiredPlaying = false
        runCatching { ambientController?.pause() }
        runCatching {
            if (fallbackMediaPlayer?.isPlaying == true) {
                fallbackMediaPlayer?.pause()
            }
        }
        Log.i(TAG_AUDIO, "Ambient loop paused")
    }

    override fun stopAmbientLoop() {
        ambientDesiredPlaying = false
        runCatching { ambientController?.stop() }
        runCatching {
            fallbackMediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.pause()
                mp.seekTo(0)
            }
        }
    }

    override fun playSpatialSfx(cue: SpatialAudioCue, worldPosition: Vec3, gain: Float) {
        if (released) return
        val clampedGain = gain.coerceIn(0.0f, 1.0f)

        val playedEcs = if (ecsReady) {
            runCatching {
                sfxEmitters[cue]?.components?.get(TransformComponent::class.java)
                    ?.setPosition(Vector3(worldPosition.x, worldPosition.y, worldPosition.z))
                val ctrl = sfxControllers[cue] ?: return@runCatching false
                ctrl.setLoop(false)
                ctrl.setVolume(clampedGain)
                ctrl.stop()
                val ok = ctrl.play()
                if (ok) {
                    Log.i(
                        TAG_AUDIO,
                        "Played 3D ECS SFX ${cue.cueId} at ${worldPosition.formatMeters()} (gain=$clampedGain)"
                    )
                }
                ok
            }.getOrDefault(false)
        } else {
            false
        }

        if (!playedEcs) {
            playFallbackSoundPool(cue, worldPosition, clampedGain)
        }
    }

    private fun playFallbackSoundPool(cue: SpatialAudioCue, worldPosition: Vec3, gain: Float) {
        runCatching {
            val pool = fallbackSoundPool ?: return
            val sampleId = soundPoolIds[cue] ?: return
            if (sampleId !in loadedPoolIds) return

            // Spatial stereo pan + inverse-distance attenuation relative to viewer origin (0, 1.45, 0)
            val dx = (worldPosition.x - (-0.02f)).coerceIn(-0.80f, 0.80f)
            val pan = (dx / 0.80f).coerceIn(-0.65f, 0.65f)
            val dist = hypot(
                dx.toDouble(),
                (worldPosition.z).toDouble()
            ).toFloat().coerceAtLeast(0.8f)
            val distAtten = (1.40f / dist).coerceIn(0.45f, 1.0f)
            val baseVol = (gain * distAtten).coerceIn(0.0f, 1.0f)
            val leftVol = (baseVol * (if (pan > 0f) 1.0f - pan * 0.55f else 1.0f)).coerceIn(0.0f, 1.0f)
            val rightVol = (baseVol * (if (pan < 0f) 1.0f + pan * 0.55f else 1.0f)).coerceIn(0.0f, 1.0f)

            pool.play(sampleId, leftVol, rightVol, 1, 0, 1.0f)
            Log.i(
                TAG_AUDIO,
                "Played stereo-spatialized SoundPool SFX ${cue.cueId} at ${worldPosition.formatMeters()} (L=$leftVol, R=$rightVol)"
            )
        }
    }

    override fun stopAllSfx() {
        sfxControllers.values.forEach { ctrl ->
            runCatching { ctrl.stop() }
        }
        runCatching { fallbackSoundPool?.autoPause() }
    }

    override fun release() {
        if (released) return
        released = true
        ecsReady = false
        ambientDesiredPlaying = false

        runCatching {
            ambientController?.stop()
            ambientController?.close()
        }
        ambientController = null

        sfxControllers.values.forEach { ctrl ->
            runCatching {
                ctrl.stop()
                ctrl.close()
            }
        }
        sfxControllers.clear()
        sfxEmitters.clear()

        audioResources.values.forEach { res ->
            runCatching { res.close() }
        }
        audioResources.clear()

        runCatching {
            audioRootEntity?.removeFromParent()
            audioRootEntity?.takeIf { it.valid }?.destroy()
        }
        audioRootEntity = null
        ambientEntity = null

        runCatching {
            fallbackMediaPlayer?.stop()
            fallbackMediaPlayer?.release()
        }
        fallbackMediaPlayer = null

        runCatching {
            fallbackSoundPool?.release()
        }
        fallbackSoundPool = null
        soundPoolIds.clear()
        loadedPoolIds.clear()
        Log.i(TAG_AUDIO, "SpatialAudio resources released cleanly")
    }

    companion object {
        const val TAG_AUDIO: String = "SpatialSpecAudio"
    }
}
