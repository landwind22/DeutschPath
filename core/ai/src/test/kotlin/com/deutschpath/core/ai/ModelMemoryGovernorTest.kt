package com.deutschpath.core.ai

import android.content.ComponentCallbacks2
import com.deutschpath.core.model.AiBackendType
import com.deutschpath.core.model.AiModelKind
import com.deutschpath.core.model.AiModelSpec
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelMemoryGovernorTest {
    private fun spec(id: String, peakRamMb: Int) = AiModelSpec(
        id = id,
        name = id,
        kind = AiModelKind.LLM,
        quantization = "Q4_K_M",
        estimatedSizeMb = peakRamMb - 200,
        estimatedPeakRamMb = peakRamMb,
        minRecommendedDeviceRamMb = 6144,
        notes = "",
    )

    @Test
    fun `6GB device allows Gemma 4 E2B when free headroom suffices`() {
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 2900, isLowRamDevice = false)
        }
        val governor = ModelMemoryGovernor(probe)
        assertEquals(LoadDecision.Allowed, governor.evaluateLoad(spec("gemma4_e2b", 1850)))
    }

    @Test
    fun `6GB device rejects oversized 3_2GB model`() {
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 4500, isLowRamDevice = false)
        }
        val governor = ModelMemoryGovernor(probe)
        val decision = governor.evaluateLoad(spec("huge_llm", 3200))
        assertTrue(decision is LoadDecision.Rejected)
    }

    @Test
    fun `rejects load when available RAM headroom is too low`() {
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 1400, isLowRamDevice = false)
        }
        val governor = ModelMemoryGovernor(probe)
        val decision = governor.evaluateLoad(spec("llama_1b", 1150))
        assertTrue(decision is LoadDecision.Rejected)
    }

    @Test
    fun `previous OOM exit tightens 6GB budget by 25 percent`() {
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(
                totalRamMb = 6144,
                availableRamMb = 4500,
                isLowRamDevice = false,
                previousOomDetected = true,
            )
        }
        val governor = ModelMemoryGovernor(probe)
        assertEquals(1536, governor.capabilities.value.safeModelBudgetMb)
        assertTrue(governor.capabilities.value.previousOomDetected)
        val decision = governor.evaluateLoad(spec("gemma4_e2b", 1850))
        assertTrue(decision is LoadDecision.Rejected)
        assertEquals(LoadDecision.Allowed, governor.evaluateLoad(spec("qwen_15b", 1420)))
    }

    @Test
    fun `trim memory immediately unloads active model`() {
        var unloaded = 0
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 3000, isLowRamDevice = false)
        }
        val governor = ModelMemoryGovernor(probe, onUnloadCallback = { unloaded++ })
        governor.markModelLoaded(spec("llama_1b", 1150), AiBackendType.LITERT_LOCAL)
        assertEquals("llama_1b", governor.activeModelId)

        governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertNull(governor.activeModelId)
        assertEquals(1, unloaded)
        assertEquals(AiBackendType.OFFLINE_RULE_BASED, governor.capabilities.value.activeBackend)
    }

    @Test
    fun `running low trim threshold level 10 unloads active model`() {
        var unloaded = 0
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 3000, isLowRamDevice = false)
        }
        val governor = ModelMemoryGovernor(probe, onUnloadCallback = { unloaded++ })
        governor.markModelLoaded(spec("qwen_15b", 1420), AiBackendType.LITERT_LOCAL)
        assertEquals("qwen_15b", governor.activeModelId)

        governor.onTrimMemory(ModelMemoryGovernor.TRIM_MEMORY_UNLOAD_THRESHOLD)
        assertNull(governor.activeModelId)
        assertEquals(1, unloaded)
        assertEquals(AiBackendType.OFFLINE_RULE_BASED, governor.capabilities.value.activeBackend)
        assertEquals("System memory pressure (trim level 10)", governor.capabilities.value.lastMemoryTrimReason)
    }

    @Test
    fun `trim level below threshold does not unload active model`() {
        var unloaded = 0
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 3000, isLowRamDevice = false)
        }
        val governor = ModelMemoryGovernor(probe, onUnloadCallback = { unloaded++ })
        governor.markModelLoaded(spec("qwen_15b", 1420), AiBackendType.LITERT_LOCAL)

        governor.onTrimMemory(ModelMemoryGovernor.TRIM_MEMORY_UNLOAD_THRESHOLD - 1)
        assertEquals("qwen_15b", governor.activeModelId)
        assertEquals(0, unloaded)
        assertEquals(0L, governor.unloadEpoch)
        assertEquals(AiBackendType.LITERT_LOCAL, governor.capabilities.value.activeBackend)
        assertNull(governor.capabilities.value.lastMemoryTrimReason)
    }

    @Test
    fun `auto unloads active model after idle timeout`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var unloaded = 0
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 3000, isLowRamDevice = false)
        }
        val governor = ModelMemoryGovernor(
            memoryProbe = probe,
            idleUnloadMs = 60_000L,
            dispatcher = dispatcher,
            onUnloadCallback = { unloaded++ },
        )
        governor.markModelLoaded(spec("qwen_15b", 1420), AiBackendType.LITERT_LOCAL)
        advanceTimeBy(61_000L)
        assertNull(governor.activeModelId)
        assertEquals(1, unloaded)
    }

    @Test
    fun `racing idle timeout does not overwrite trim reason or double-unload`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var snapshotCalls = 0
        var unloaded = 0
        lateinit var governor: ModelMemoryGovernor
        val probe = object : DeviceMemoryProbe {
            override fun snapshot(): MemorySnapshot {
                snapshotCalls++
                if (snapshotCalls == 3) {
                    governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                }
                return MemorySnapshot(totalRamMb = 6144, availableRamMb = 3000, isLowRamDevice = false)
            }
        }
        governor = ModelMemoryGovernor(
            memoryProbe = probe,
            idleUnloadMs = 60_000L,
            dispatcher = dispatcher,
            onUnloadCallback = { unloaded++ },
        )
        governor.markModelLoaded(spec("qwen_15b", 1420), AiBackendType.LITERT_LOCAL)
        advanceTimeBy(61_000L)
        assertNull(governor.activeModelId)
        assertEquals(1, unloaded)
        assertEquals(1L, governor.unloadEpoch)
        assertEquals("System memory pressure (trim level 20)", governor.capabilities.value.lastMemoryTrimReason)
    }

    @Test
    fun `racing idle timeout does not unload model after touchActivity refreshes token`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var snapshotCalls = 0
        var unloaded = 0
        lateinit var governor: ModelMemoryGovernor
        val probe = object : DeviceMemoryProbe {
            override fun snapshot(): MemorySnapshot {
                snapshotCalls++
                if (snapshotCalls == 3) {
                    governor.touchActivity()
                }
                return MemorySnapshot(totalRamMb = 6144, availableRamMb = 3000, isLowRamDevice = false)
            }
        }
        governor = ModelMemoryGovernor(
            memoryProbe = probe,
            idleUnloadMs = 60_000L,
            dispatcher = dispatcher,
            onUnloadCallback = { unloaded++ },
        )
        governor.markModelLoaded(spec("qwen_15b", 1420), AiBackendType.LITERT_LOCAL)
        advanceTimeBy(61_000L)
        assertEquals("qwen_15b", governor.activeModelId)
        assertEquals(0, unloaded)
        assertEquals(0L, governor.unloadEpoch)

        advanceTimeBy(61_000L)
        assertNull(governor.activeModelId)
        assertEquals(1, unloaded)
        assertEquals(1L, governor.unloadEpoch)
        assertEquals("Idle timeout auto-unload", governor.capabilities.value.lastMemoryTrimReason)
    }

    @Test
    fun `concurrent load and trim calls remain thread safe`() {
        val probe = object : DeviceMemoryProbe {
            override fun snapshot() = MemorySnapshot(totalRamMb = 6144, availableRamMb = 4000, isLowRamDevice = false)
        }
        val governor = ModelMemoryGovernor(probe)
        val pool = Executors.newFixedThreadPool(4)
        val latch = CountDownLatch(4)
        try {
            repeat(4) { threadIdx ->
                pool.submit {
                    try {
                        repeat(50) { i ->
                            governor.markModelLoaded(spec("m_${threadIdx}_$i", 1024), AiBackendType.LITERT_LOCAL)
                            if (i % 2 == 0) {
                                governor.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
                            }
                        }
                    } finally {
                        latch.countDown()
                    }
                }
            }
            assertTrue(latch.await(10, TimeUnit.SECONDS))
            governor.unloadActive("Test cleanup")
            assertNull(governor.activeModelId)
        } finally {
            pool.shutdownNow()
        }
    }
}
