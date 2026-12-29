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
            runCatching {
                activityManager
                    .getHistoricalProcessExitReasons(appContext.packageName, 0, 5)
                    .any { exit ->
                        exit.reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
                            exit.reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE
                    }
            }.getOrDefault(false)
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

/** Enforces synchronized single-model RAM budgets, OOM-exit tightening, idle eviction, and trim unloading. */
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

    private val _capabilities = MutableStateFlow(buildCapabilities(AiBackendType.OFFLINE_RULE_BASED, null, null, false))
    val capabilities: StateFlow<DeviceAiCapabilities> = _capabilities.asStateFlow()

    val activeModelId: String?
        get() = synchronized(stateLock) { activeId }

    fun evaluateLoad(spec: AiModelSpec): LoadDecision {
        val snap = memoryProbe.snapshot()
        val safeBudgetMb = computeSafeBudgetMb(snap.totalRamMb, snap.isLowRamDevice, snap.previousOomDetected)
        if (spec.isBuiltInSystemService) return LoadDecision.Allowed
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

    fun markModelLoaded(spec: AiModelSpec, backend: AiBackendType) {
        val shouldUnloadPrevious = synchronized(stateLock) {
            val prev = activeId
            if (prev != null && prev != spec.id) {
                idleJob?.cancel()
                idleJob = null
                activeId = spec.id
                true
            } else {
                activeId = spec.id
                false
            }
        }
        if (shouldUnloadPrevious) {
            onUnloadCallback()
        }
        val snapshot = synchronized(stateLock) {
            buildCapabilities(backend, spec.id, null, aiCoreAvailable)
        }
        _capabilities.value = snapshot
        scheduleIdleUnload()
    }

    fun touchActivity() {
        val hasActive = synchronized(stateLock) { activeId != null }
        if (hasActive) {
            scheduleIdleUnload()
        }
    }

    fun onTrimMemory(level: Int) {
        if (level >= TRIM_MEMORY_FOREGROUND_PRESSURE_LEVEL) {
            unloadActive("System memory pressure (trim level $level)")
        }
    }

    fun unloadActive(reason: String) {
        val hadActive: Boolean
        val nextCaps: DeviceAiCapabilities
        synchronized(stateLock) {
            idleJob?.cancel()
            idleJob = null
            hadActive = activeId != null
            activeId = null
            nextCaps = buildCapabilities(AiBackendType.OFFLINE_RULE_BASED, null, reason, aiCoreAvailable)
        }
        if (hadActive) {
            onUnloadCallback()
        }
        _capabilities.value = nextCaps
    }

    fun refresh(aiCoreAvailable: Boolean, activeBackend: AiBackendType) {
        val nextCaps = synchronized(stateLock) {
            this.aiCoreAvailable = aiCoreAvailable
            buildCapabilities(
                backend = activeBackend,
                modelId = activeId,
                trimReason = _capabilities.value.lastMemoryTrimReason,
                aiCore = aiCoreAvailable,
            )
        }
        _capabilities.value = nextCaps
    }

    private fun scheduleIdleUnload() {
        synchronized(stateLock) {
            idleJob?.cancel()
            idleJob = scope.launch {
                delay(idleUnloadMs)
                unloadActive("Idle timeout auto-unload")
            }
        }
    }

    private fun buildCapabilities(
        backend: AiBackendType,
        modelId: String?,
        trimReason: String?,
        aiCore: Boolean,
    ): DeviceAiCapabilities {
        val snap = memoryProbe.snapshot()
        return DeviceAiCapabilities(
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
    }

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
        // Covers legacy API 26-33 RUNNING_LOW (10) / RUNNING_CRITICAL (15) plus API 34+ UI_HIDDEN (20)+.
        const val TRIM_MEMORY_FOREGROUND_PRESSURE_LEVEL = 10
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
