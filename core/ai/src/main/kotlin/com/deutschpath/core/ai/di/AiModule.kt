package com.deutschpath.core.ai.di

import android.content.Context
import com.deutschpath.core.ai.AndroidDeviceMemoryProbe
import com.deutschpath.core.ai.DefaultLiteRtAdapter
import com.deutschpath.core.ai.DeviceMemoryProbe
import com.deutschpath.core.ai.LiteRtLocalModelAdapter
import com.deutschpath.core.ai.LocalAiTutorEngineImpl
import com.deutschpath.core.ai.MlKitGeminiNanoPromptAdapter
import com.deutschpath.core.ai.ModelMemoryGovernor
import com.deutschpath.core.ai.OnDevicePromptProvider
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
    fun provideModelMemoryGovernor(
        memoryProbe: DeviceMemoryProbe,
        promptProvider: OnDevicePromptProvider,
        liteRtAdapter: LiteRtLocalModelAdapter,
    ): ModelMemoryGovernor {
        val unloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        return ModelMemoryGovernor(
            memoryProbe = memoryProbe,
            onUnloadCallback = {
                unloadScope.launch {
                    promptProvider.close()
                    liteRtAdapter.unload()
                }
            },
        )
    }
}
