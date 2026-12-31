package com.deutschpath.core.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

internal interface SpeechAudioFocus {
    /** Returns false while something with priority, such as a phone call, holds the audio. */
    fun acquire(onLost: () -> Unit): Boolean
    fun release()
}

/** @param focusGain one of the `AudioManager.AUDIOFOCUS_GAIN_*` constants */
internal class AndroidSpeechAudioFocus(
    context: Context,
    private val focusGain: Int,
) : SpeechAudioFocus {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private var active: AudioFocusRequest? = null

    @Synchronized
    override fun acquire(onLost: () -> Unit): Boolean {
        release()
        val manager = audioManager ?: return true
        val request = AudioFocusRequest.Builder(focusGain)
            .setAudioAttributes(SPEECH_ATTRIBUTES)
            .setOnAudioFocusChangeListener { change ->
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onLost()
            }
            .build()
        if (manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        active = request
        return true
    }

    @Synchronized
    override fun release() {
        active?.let { audioManager?.abandonAudioFocusRequest(it) }
        active = null
    }

    companion object {
        val SPEECH_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}
