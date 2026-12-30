package com.deutschpath.core.ai.di

import android.content.Context
import com.deutschpath.core.ai.AndroidDeviceMemoryProbe
import com.deutschpath.core.ai.DefaultLiteRtAdapter
import com.deutschpath.core.ai.DeviceMemoryProbe
import com.deutschpath.core.ai.LiteRtLocalModelAdapter
import com.deutschpath.core.ai.LoadDecision
import com.deutschpath.core.ai.LocalAiTutorEngineImpl
import com.deutschpath.core.ai.MlKitGeminiNanoPromptAdapter
import com.deutschpath.core.ai.ModelCatalog
import com.deutschpath.core.ai.ModelMemoryGovernor
import com.deutschpath.core.ai.OnDevicePromptProvider
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.LocalModelAdmissionGate
import com.deutschpath.core.model.AiModelSpec
import com.deutschpath.core.model.LocalSttModelPaths
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AiBindingsModule {
    @Binds
    abstract fun bindLocalAiTutorEngine(impl: LocalAiTutorEngineImpl): LocalAiTutorEngine
}

@Module
@InstallIn(SingletonComponent::class)
object AiProvidesModule {
    @Provides
    @Singleton
    fun provideMemoryProbe(@ApplicationContext context: Context): DeviceMemoryProbe =
        AndroidDeviceMemoryProbe(context)

    @Provides
    @Singleton
    fun provideOnDevicePromptProvider(): OnDevicePromptProvider = MlKitGeminiNanoPromptAdapter()

    @Provides
    @Singleton
    fun provideLiteRtAdapter(): LiteRtLocalModelAdapter = DefaultLiteRtAdapter()

    @Provides
    @Singleton
    fun provideModelMemoryGovernor(memoryProbe: DeviceMemoryProbe): ModelMemoryGovernor =
        ModelMemoryGovernor(memoryProbe = memoryProbe)

    @Provides
    @Singleton
    fun provideLocalModelAdmissionGate(governor: ModelMemoryGovernor): LocalModelAdmissionGate =
        LocalModelAdmissionGate { modelId ->
            val entry = ModelCatalog.findEntry(modelId) ?: return@LocalModelAdmissionGate false
            val pairedPeakRamMb = if (modelId == LocalSttModelPaths.TINY_ASR_MODEL_ID) {
                entry.estimatedPeakRamMb +
                    (ModelCatalog.findEntry(LocalSttModelPaths.SILERO_VAD_MODEL_ID)?.estimatedPeakRamMb ?: 0)
            } else {
                entry.estimatedPeakRamMb
            }
            val spec = AiModelSpec(
                id = entry.id,
                name = entry.name,
                kind = entry.kind,
                quantization = entry.quantization,
                estimatedSizeMb = entry.estimatedSizeMb,
                estimatedPeakRamMb = pairedPeakRamMb,
                minRecommendedDeviceRamMb = entry.minRecommendedDeviceRamMb,
                notes = entry.notes,
                isBuiltInSystemService = entry.isBuiltInSystemService,
                isDownloaded = true,
            )
            governor.evaluateLoad(spec) is LoadDecision.Allowed
        }
}
