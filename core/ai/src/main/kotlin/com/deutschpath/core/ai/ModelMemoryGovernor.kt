package com.deutschpath.core.ai

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.DeviceAiCapabilities
import com.deutschpath.core.model.LocalSttModelPaths
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale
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
                val oldestRelevant = System.currentTimeMillis() - OOM_MEMORY_MS
                activityManager
                    .getHistoricalProcessExitReasons(appContext.packageName, 0, 5)
                    .any { exit -> exit.timestamp >= oldestRelevant && exit.isMemoryKillInUse() }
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

    /** Android reclaims idle background apps all the time, so only a kill while in use says the budget was too big. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun ApplicationExitInfo.isMemoryKillInUse(): Boolean {
        val overAppLimit = description?.contains("MemoryLimiter") == true
        val memoryKill = reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
            reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE
        return overAppLimit ||
            (memoryKill && importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE)
    }

    private companion object {
        const val OOM_MEMORY_MS = 7L * 24 * 60 * 60 * 1_000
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
        return evaluateAgainst(
            spec = spec,
            availableRamMb = snap.availableRamMb,
            safeBudgetMb = safeBudgetMb,
            previousOomDetected = snap.previousOomDetected,
        )
    }

    fun evaluateLoad(spec: AiModelSpec, capabilities: DeviceAiCapabilities): LoadDecision {
        if (spec.isBuiltInSystemService) return LoadDecision.Allowed
        return evaluateAgainst(
            spec = spec,
            availableRamMb = capabilities.availableRamMb,
            safeBudgetMb = capabilities.safeModelBudgetMb,
            previousOomDetected = capabilities.previousOomDetected,
        )
    }

    private fun evaluateAgainst(
        spec: AiModelSpec,
        availableRamMb: Int,
        safeBudgetMb: Int,
        previousOomDetected: Boolean,
    ): LoadDecision {
        if (spec.estimatedPeakRamMb > safeBudgetMb) {
            val suffix = if (previousOomDetected) " (tightened after recent low-memory exit)" else ""
            return LoadDecision.Rejected(
                "${spec.name} needs ~${spec.estimatedPeakRamMb} MB peak RAM, exceeding this device's safe ${safeBudgetMb} MB budget$suffix.",
            )
        }
        val minRequiredFree = spec.estimatedPeakRamMb + MIN_HEADROOM_MB
        if (availableRamMb < minRequiredFree) {
            return LoadDecision.Rejected(
                "Only $availableRamMb MB RAM is free; need at least $minRequiredFree MB to load ${spec.name} safely.",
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
    internal val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
    private const val MAX_SIDECAR_BYTES = 256L

    internal sealed interface SidecarReadResult {
        data object Missing : SidecarReadResult
        data class Valid(val sha256: String) : SidecarReadResult
        data object Corrupt : SidecarReadResult
    }

    internal data class CatalogEntry(
        val id: String,
        val name: String,
        val kind: AiModelKind,
        val quantization: String,
        val estimatedSizeMb: Int,
        val estimatedPeakRamMb: Int,
        val minRecommendedDeviceRamMb: Int,
        val notes: String,
        val isBuiltInSystemService: Boolean = false,
        val relativePath: String? = null,
        val legacyRelativePath: String? = null,
        val acceptedExtensions: List<String> = emptyList(),
    )

    private val entries: List<CatalogEntry> = listOf(
        CatalogEntry(
            id = "gemini_nano_aicore",
            name = "Gemini Nano (AICore)",
            kind = AiModelKind.LLM,
            quantization = "System NPU",
            estimatedSizeMb = 0,
            estimatedPeakRamMb = 0,
            minRecommendedDeviceRamMb = 6144,
            notes = "Preferred zero-APK-bloat engine on AICore-enabled Android devices.",
            isBuiltInSystemService = true,
        ),
        CatalogEntry(
            id = "gemma4_e2b_q4",
            name = "Gemma 4 E2B",
            kind = AiModelKind.LLM,
            quantization = "Q4_K_M / LiteRT",
            estimatedSizeMb = 1480,
            estimatedPeakRamMb = 1850,
            minRecommendedDeviceRamMb = 6144,
            notes = "Balanced multilingual quality; auto-unloads when idle on 6 GB RAM phones.",
            relativePath = "llm/gemma4_e2b_q4.litertlm",
            acceptedExtensions = listOf("litertlm", "task", "bin"),
        ),
        CatalogEntry(
            id = "llama32_1b_q4",
            name = "Llama 3.2 1B Instruct",
            kind = AiModelKind.LLM,
            quantization = "Q4_K_M",
            estimatedSizeMb = 760,
            estimatedPeakRamMb = 1150,
            minRecommendedDeviceRamMb = 4096,
            notes = "Fast low-memory fallback ideal for tight RAM headroom.",
            relativePath = "llm/llama32_1b_q4.gguf",
            acceptedExtensions = listOf("gguf", "bin"),
        ),
        CatalogEntry(
            id = "qwen25_15b_q4",
            name = "Qwen 2.5 1.5B",
            kind = AiModelKind.LLM,
            quantization = "Q4_K_M",
            estimatedSizeMb = 980,
            estimatedPeakRamMb = 1420,
            minRecommendedDeviceRamMb = 6144,
            notes = "Compact multilingual option for German sentence explanations.",
            relativePath = "llm/qwen25_15b_q4.gguf",
            acceptedExtensions = listOf("gguf", "bin"),
        ),
        CatalogEntry(
            id = "piper_de_thorsten",
            name = "Piper German Voice",
            kind = AiModelKind.TTS,
            quantization = "ONNX int8",
            estimatedSizeMb = 64,
            estimatedPeakRamMb = 140,
            minRecommendedDeviceRamMb = 3072,
            notes = "Optional compact neural de-DE voice pack slot (falls back to Android Offline TTS).",
            relativePath = "tts/de_DE-thorsten.onnx",
            acceptedExtensions = listOf("onnx"),
        ),
        CatalogEntry(
            id = LocalSttModelPaths.TINY_ASR_MODEL_ID,
            name = "TinyASR German (fr-de)",
            kind = AiModelKind.STT,
            quantization = "INT4 Zipformer",
            estimatedSizeMb = 36,
            estimatedPeakRamMb = 46,
            minRecommendedDeviceRamMb = 2048,
            notes = "Optional offline German STT (fr-de.tzf.gz, ~46 MB RAM) with word timestamps and unified shadowing capture. Pair with Silero VAD.",
            relativePath = LocalSttModelPaths.TINY_ASR_RELATIVE_PATH,
            legacyRelativePath = LocalSttModelPaths.TINY_ASR_RAW_RELATIVE_PATH,
            acceptedExtensions = listOf("tzf.gz", "tzf"),
        ),
        CatalogEntry(
            id = LocalSttModelPaths.SILERO_VAD_MODEL_ID,
            name = "Silero VAD (for TinyASR)",
            kind = AiModelKind.STT,
            quantization = "ONNX v5/v6",
            estimatedSizeMb = 2,
            estimatedPeakRamMb = 12,
            minRecommendedDeviceRamMb = 2048,
            notes = "Voice activity detector (silero_vad.onnx or .onnx.gz) paired with TinyASR for silence and end-of-turn detection.",
            relativePath = LocalSttModelPaths.SILERO_VAD_RELATIVE_PATH,
            acceptedExtensions = listOf("onnx", "onnx.gz"),
        ),
    )

    internal fun findEntry(modelId: String): CatalogEntry? = entries.firstOrNull { it.id == modelId }

    internal fun canonicalModelEntries(modelsRoot: File): List<Pair<String, File>> =
        entries.filterNot { it.isBuiltInSystemService }
            .mapNotNull { entry -> canonicalFile(modelsRoot, entry)?.let { entry.id to it } }

    internal fun canonicalFile(modelsRoot: File, entry: CatalogEntry): File? =
        entry.relativePath?.let { File(modelsRoot, it) }

    internal fun legacyFile(modelsRoot: File, entry: CatalogEntry): File? =
        entry.legacyRelativePath?.let { File(modelsRoot, it) }

    private val retiredRelativePaths = listOf(
        "stt/sherpa_de.onnx",
        "stt/sherpa_de",
    )

    internal fun cleanupRetiredModels(modelsRoot: File) {
        retiredRelativePaths.forEach { rel ->
            val target = File(modelsRoot, rel)
            val parent = target.parentFile
            runCatching { target.deleteRecursively() }
            if (parent != null) {
                runCatching { File(parent, "${target.name}.sha256").delete() }
                runCatching { File(parent, "${target.name}.bak").delete() }
            }
        }
    }

    internal fun resolveInstalledFile(modelsRoot: File, entry: CatalogEntry): File? {
        val canonical = canonicalFile(modelsRoot, entry)
        if (canonical != null && canonical.exists()) return canonical
        val legacy = legacyFile(modelsRoot, entry)
        if (legacy != null && legacy.exists()) return legacy
        return null
    }

    internal fun sha256SidecarFile(targetFile: File): File =
        File(targetFile.parentFile, "${targetFile.name}.sha256")

    internal fun inspectSha256Sidecar(targetFile: File): SidecarReadResult {
        val sidecar = sha256SidecarFile(targetFile)
        if (!sidecar.exists()) return SidecarReadResult.Missing
        if (!sidecar.isFile) return SidecarReadResult.Corrupt
        return try {
            val maxBytes = MAX_SIDECAR_BYTES.toInt()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(maxBytes + 1)
            FileInputStream(sidecar).use { input ->
                var total = 0
                while (total <= maxBytes) {
                    val read = input.read(buffer, 0, maxBytes + 1 - total)
                    if (read == -1) break
                    total += read
                    if (total > maxBytes) return SidecarReadResult.Corrupt
                    out.write(buffer, 0, read)
                }
                if (total == 0) return SidecarReadResult.Corrupt
            }
            val text = out.toString(Charsets.UTF_8.name())
                .trim()
                .lowercase(Locale.ROOT)
            if (SHA256_REGEX.matches(text)) {
                SidecarReadResult.Valid(text)
            } else {
                SidecarReadResult.Corrupt
            }
        } catch (_: Exception) {
            SidecarReadResult.Corrupt
        }
    }

    internal fun readSha256Sidecar(targetFile: File): String? =
        (inspectSha256Sidecar(targetFile) as? SidecarReadResult.Valid)?.sha256

    private fun installedSizeBytes(file: File): Long = when {
        file.isFile -> file.length()
        file.isDirectory -> file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        else -> 0L
    }

    fun defaultSpecs(modelsRoot: File, aiCoreAvailable: Boolean, activeModelId: String?): List<AiModelSpec> =
        entries.map { entry ->
            val installedFile = if (entry.isBuiltInSystemService) null else resolveInstalledFile(modelsRoot, entry)
            AiModelSpec(
                id = entry.id,
                name = entry.name,
                kind = entry.kind,
                quantization = entry.quantization,
                estimatedSizeMb = entry.estimatedSizeMb,
                estimatedPeakRamMb = entry.estimatedPeakRamMb,
                minRecommendedDeviceRamMb = entry.minRecommendedDeviceRamMb,
                notes = entry.notes,
                isBuiltInSystemService = entry.isBuiltInSystemService,
                isDownloaded = if (entry.isBuiltInSystemService) aiCoreAvailable else installedFile != null,
                isActive = activeModelId == entry.id,
                acceptedExtensions = entry.acceptedExtensions,
                installedSizeBytes = installedFile?.let(::installedSizeBytes) ?: 0L,
                installedSha256 = installedFile?.takeIf { it.isFile }?.let(::readSha256Sidecar),
            )
        }
}
