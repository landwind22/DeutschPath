package com.deutschpath.core.speech.di

import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.speech.FeedbackSoundPlayerImpl
import com.deutschpath.core.speech.LocalPcmAudioRecorder
import com.deutschpath.core.speech.SpeechRecognizerEngineImpl
import com.deutschpath.core.speech.SpeechSynthesizerEngineImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class SpeechModule {
    @Binds
    abstract fun bindTtsEngine(impl: SpeechSynthesizerEngineImpl): SpeechSynthesizerEngine

    @Binds
    abstract fun bindSttEngine(impl: SpeechRecognizerEngineImpl): SpeechRecognizerEngine

    @Binds
    abstract fun bindShadowRecorder(impl: LocalPcmAudioRecorder): LocalAudioShadowRecorder

    @Binds
    abstract fun bindFeedbackSoundPlayer(impl: FeedbackSoundPlayerImpl): FeedbackSoundPlayer
}
