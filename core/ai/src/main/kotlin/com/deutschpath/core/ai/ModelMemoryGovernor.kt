package com.deutschpath.core.ai

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.DeviceAiCapabilities
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

interface DeviceMemoryProbe {
    fun snapshot(): MemorySnapshot
}

data class MemorySnapshot(
    val totalRamMb: Int,
    val availableRamMb: Int,
    val isLowRamDevice: Boolean,
    val previousOomDetected: Boolean = false,
)

class AndroidDeviceMemoryProbe(
    context: Context,
) : DeviceMemoryProbe {
    private val appContext = context.applicationContext
    private val activityManager =
        appContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    override fun snapshot(): MemorySnapshot {
        val info = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(info)
        val oomDetected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                activityManager
                    .getHistoricalProcessExitReasons(appContext.packageName, 0, 5)
                    .any { exit ->
                        exit.reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
                            exit.reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE
                    }
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        return MemorySnapshot(
            totalRamMb = (info.totalMem / (1024L * 1024L)).toInt(),
            availableRamMb = (info.availMem / (1024L * 1024L)).toInt(),
            isLowRamDevice = activityManager.isLowRamDevice,
            previousOomDetected = oomDetected,
        )
    }
}

sealed interface LoadDecision {
    data object Allowed : LoadDecision
    data class Rejected(val reason: String) : LoadDecision
}

class ModelMemoryGovernor(
    private val memoryProbe: DeviceMemoryProbe,
    private val idleUnloadMs: Long = DEFAULT_IDLE_UNLOAD_MS,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    @Volatile private var onUnloadCallback: () -> Unit = {},
) {
    fun setUnloadCallback(callback: () -> Unit) {
        onUnloadCallback = callback
    }
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val stateLock = Any()
    private var idleJob: Job? = null
    private var aiCoreAvailable: Boolean = false
    private var activeId: String? = null
    private var unloadGeneration: Long = 0L
    private var idleScheduleToken: Long = 0L

    private var activeBackendState: AiBackendType = AiBackendType.OFFLINE_RULE_BASED
    private var lastTrimReason: String? = null
    private val _capabilities = MutableStateFlow(
        buildCapabilities(
            snap = memoryProbe.snapshot(),
            backend = AiBackendType.OFFLINE_RULE_BASED,
            modelId = null,
            trimReason = null,
            aiCore = false,
        ),
    )
    val capabilities: StateFlow<DeviceAiCapabilities> = _capabilities.asStateFlow()

    val activeModelId: String?
        get() = synchronized(stateLock) { activeId }

    val unloadEpoch: Long
        get() = synchronized(stateLock) { unloadGeneration }

    fun evaluateLoad(spec: AiModelSpec): LoadDecision {
        if (spec.isBuiltInSystemService) return LoadDecision.Allowed
        val snap = memoryProbe.snapshot()
        val safeBudgetMb = computeSafeBudgetMb(snap.totalRamMb, snap.isLowRamDevice, snap.previousOomDetected)
        if (spec.estimatedPeakRamMb > safeBudgetMb) {
            val suffix = if (snap.previousOomDetected) " (tightened after recent low-memory exit)" else ""
            return LoadDecision.Rejected(
                "${spec.name} needs ~${spec.estimatedPeakRamMb} MB peak RAM, exceeding this device's safe ${safeBudgetMb} MB budget$suffix.",
            )
        }
        val minRequiredFree = spec.estimatedPeakRamMb + MIN_HEADROOM_MB
        if (snap.availableRamMb < minRequiredFree) {
            return LoadDecision.Rejected(
                "Only ${snap.availableRamMb} MB RAM is free; need at least $minRequiredFree MB to load ${spec.name} safely.",
            )
        }
        return LoadDecision.Allowed
    }

    fun markModelLoaded(
        spec: AiModelSpec,
        backend: AiBackendType,
        notifyPreviousUnload: Boolean = true,
        expectedUnloadEpoch: Long? = null,
    ): Boolean {
        val snap = memoryProbe.snapshot()
        var shouldUnloadPrevious = false
        val applied = synchronized(stateLock) {
            if (expectedUnloadEpoch != null && unloadGeneration != expectedUnloadEpoch) {
                return@synchronized false
            }
            val prev = activeId
            shouldUnloadPrevious = prev != null && prev != spec.id
            idleScheduleToken++
            idleJob?.cancel()
            idleJob = null
            activeId = spec.id
            activeBackendState = backend
            lastTrimReason = null
            _capabilities.value = buildCapabilities(snap, backend, spec.id, null, aiCoreAvailable)
            true
        }
        if (!applied) return false
        if (notifyPreviousUnload && shouldUnloadPrevious) {
            onUnloadCallback()
        }
        scheduleIdleUnload()
        return true
    }

    fun touchActivity() = scheduleIdleUnload()

    fun onTrimMemory(level: Int) {
        if (level >= TRIM_MEMORY_UNLOAD_THRESHOLD) {
            unloadActive("System memory pressure (trim level $level)")
        }
    }

    fun unloadActive(
        reason: String,
        notifyCallback: Boolean = true,
        onlyIfActive: Boolean = false,
        expectedUnloadEpoch: Long? = null,
    ): Long? {
        val snap = memoryProbe.snapshot()
        var epoch: Long? = null
        val hadActive = synchronized(stateLock) {
            if (expectedUnloadEpoch != null && unloadGeneration != expectedUnloadEpoch) {
                return@synchronized false
            }
            if (onlyIfActive && activeId == null && activeBackendState == AiBackendType.OFFLINE_RULE_BASED) {
                epoch = unloadGeneration
                return@synchronized false
            }
            applyUnloadLocked(snap, reason).also { epoch = unloadGeneration }
        }
        if (notifyCallback && hadActive) {
            onUnloadCallback()
        }
        return epoch
    }

    private fun applyUnloadLocked(snap: MemorySnapshot, reason: String): Boolean {
        idleScheduleToken++
        idleJob?.cancel()
        idleJob = null
        unloadGeneration++
        val active = activeId != null || activeBackendState != AiBackendType.OFFLINE_RULE_BASED
        activeId = null
        activeBackendState = AiBackendType.OFFLINE_RULE_BASED
        lastTrimReason = reason
        _capabilities.value = buildCapabilities(snap, AiBackendType.OFFLINE_RULE_BASED, null, reason, aiCoreAvailable)
        return active
    }

    fun refresh(
        aiCoreAvailable: Boolean,
        activeBackend: AiBackendType,
        activeModelId: String? = null,
        expectedUnloadEpoch: Long? = null,
    ): Boolean {
        val snap = memoryProbe.snapshot()
        return synchronized(stateLock) {
            this.aiCoreAvailable = aiCoreAvailable
            if (expectedUnloadEpoch != null && unloadGeneration != expectedUnloadEpoch) {
                val preservedModelId = when (activeBackendState) {
                    AiBackendType.OFFLINE_RULE_BASED -> null
                    AiBackendType.LITERT_LOCAL -> activeId
                    AiBackendType.MLKIT_GEMINI_NANO -> _capabilities.value.activeModelId
                }
                _capabilities.value = buildCapabilities(
                    snap = snap,
                    backend = activeBackendState,
                    modelId = preservedModelId,
                    trimReason = lastTrimReason,
                    aiCore = aiCoreAvailable,
                )
                return@synchronized false
            }
            this.activeBackendState = activeBackend
            if (activeBackend != AiBackendType.OFFLINE_RULE_BASED) {
                lastTrimReason = null
            }
            when (activeBackend) {
                AiBackendType.OFFLINE_RULE_BASED, AiBackendType.MLKIT_GEMINI_NANO -> {
                    idleScheduleToken++
                    idleJob?.cancel()
                    idleJob = null
                    activeId = null
                }
                AiBackendType.LITERT_LOCAL -> if (activeModelId != null) {
                    activeId = activeModelId
                }
            }
            val resolvedModelId = when (activeBackend) {
                AiBackendType.OFFLINE_RULE_BASED -> null
                AiBackendType.LITERT_LOCAL -> activeId
                AiBackendType.MLKIT_GEMINI_NANO -> activeModelId
            }
            _capabilities.value = buildCapabilities(
                snap = snap,
                backend = activeBackend,
                modelId = resolvedModelId,
                trimReason = lastTrimReason,
                aiCore = aiCoreAvailable,
            )
            true
        }
    }

    private fun scheduleIdleUnload() {
        synchronized(stateLock) {
            if (activeId == null) return
            idleJob?.cancel()
            val token = ++idleScheduleToken
            idleJob = scope.launch {
                delay(idleUnloadMs)
                unloadIfIdleTokenMatches(token)
            }
        }
    }

    private fun unloadIfIdleTokenMatches(token: Long) {
        val snap = memoryProbe.snapshot()
        val hadActive = synchronized(stateLock) {
            if (idleScheduleToken != token || activeId == null) {
                return
            }
            applyUnloadLocked(snap, "Idle timeout auto-unload")
        }
        if (hadActive) {
            onUnloadCallback()
        }
    }

    private fun buildCapabilities(
        snap: MemorySnapshot,
        backend: AiBackendType,
        modelId: String?,
        trimReason: String?,
        aiCore: Boolean,
    ): DeviceAiCapabilities = DeviceAiCapabilities(
        totalRamMb = snap.totalRamMb,
        availableRamMb = snap.availableRamMb,
        safeModelBudgetMb = computeSafeBudgetMb(snap.totalRamMb, snap.isLowRamDevice, snap.previousOomDetected),
        isLowRamDevice = snap.isLowRamDevice,
        aiCoreAvailable = aiCore,
        activeBackend = backend,
        activeModelId = modelId,
        lastMemoryTrimReason = trimReason,
        previousOomDetected = snap.previousOomDetected,
    )

    private fun computeSafeBudgetMb(
        totalRamMb: Int,
        isLowRam: Boolean,
        previousOomDetected: Boolean,
    ): Int {
        val base = when {
            isLowRam || totalRamMb <= 4200 -> 1024
            totalRamMb <= 6656 -> MAX_BUDGET_6GB_MB
            totalRamMb <= 9000 -> 2800
            else -> 3600
        }
        return if (previousOomDetected) (base * 3) / 4 else base
    }

    companion object {
        const val MAX_BUDGET_6GB_MB = 2048
        const val MIN_HEADROOM_MB = 512
        const val DEFAULT_IDLE_UNLOAD_MS = 120_000L
        // Numeric literal avoids @Deprecated TRIM_MEMORY_RUNNING_LOW (10) in android.jar while catching 10/15 and UI_HIDDEN (20)+.
        const val TRIM_MEMORY_UNLOAD_THRESHOLD = 10
    }
}

object ModelCatalog {
    fun defaultSpecs(modelsRoot: File, aiCoreAvailable: Boolean, activeModelId: String?): List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "gemini_nano_aicore",
            name = "Gemini Nano (AICore)",
            kind = AiModelKind.LLM,
            quantization = "System NPU",
            estimatedSizeMb = 0,
            estimatedPeakRamMb = 0,
            minRecommendedDeviceRamMb = 6144,
            notes = "Preferred zero-APK-bloat engine on AICore-enabled Android devices.",
            isBuiltInSystemService = true,
            isDownloaded = aiCoreAvailable,
            isActive = activeModelId == "gemini_nano_aicore",
        ),
        AiModelSpec(
            id = "gemma4_e2b_q4",
            name = "Gemma 4 E2B",
            kind = AiModelKind.LLM,
            quantization = "Q4_K_M / LiteRT",
            estimatedSizeMb = 1480,
            estimatedPeakRamMb = 1850,
            minRecommendedDeviceRamMb = 6144,
            notes = "Balanced multilingual quality; auto-unloads when idle on 6 GB RAM phones.",
            isDownloaded = File(modelsRoot, "llm/gemma4_e2b_q4.litertlm").exists(),
            isActive = activeModelId == "gemma4_e2b_q4",
        ),
        AiModelSpec(
            id = "llama32_1b_q4",
            name = "Llama 3.2 1B Instruct",
            kind = AiModelKind.LLM,
            quantization = "Q4_K_M",
            estimatedSizeMb = 760,
            estimatedPeakRamMb = 1150,
            minRecommendedDeviceRamMb = 4096,
            notes = "Fast low-memory fallback ideal for tight RAM headroom.",
            isDownloaded = File(modelsRoot, "llm/llama32_1b_q4.gguf").exists(),
            isActive = activeModelId == "llama32_1b_q4",
        ),
        AiModelSpec(
            id = "qwen25_15b_q4",
            name = "Qwen 2.5 1.5B",
            kind = AiModelKind.LLM,
            quantization = "Q4_K_M",
            estimatedSizeMb = 980,
            estimatedPeakRamMb = 1420,
            minRecommendedDeviceRamMb = 6144,
            notes = "Compact multilingual option for German sentence explanations.",
            isDownloaded = File(modelsRoot, "llm/qwen25_15b_q4.gguf").exists(),
            isActive = activeModelId == "qwen25_15b_q4",
        ),
        AiModelSpec(
            id = "piper_de_thorsten",
            name = "Piper German Voice",
            kind = AiModelKind.TTS,
            quantization = "ONNX int8",
            estimatedSizeMb = 64,
            estimatedPeakRamMb = 140,
            minRecommendedDeviceRamMb = 3072,
            notes = "Optional compact neural de-DE voice pack slot (falls back to Android Offline TTS).",
            isDownloaded = File(modelsRoot, "tts/de_DE-thorsten.onnx").exists(),
            isActive = false,
        ),
        AiModelSpec(
            id = "sherpa_de_streaming",
            name = "Sherpa-ONNX German STT",
            kind = AiModelKind.STT,
            quantization = "ONNX int8",
            estimatedSizeMb = 96,
            estimatedPeakRamMb = 190,
            minRecommendedDeviceRamMb = 3072,
            notes = "Optional streaming offline de-DE acoustic model slot (falls back to Android Offline STT).",
            isDownloaded = File(modelsRoot, "stt/sherpa_de").exists(),
            isActive = false,
        ),
    )
}
