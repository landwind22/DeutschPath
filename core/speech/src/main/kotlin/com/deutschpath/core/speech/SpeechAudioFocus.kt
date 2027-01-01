package com.deutschpath.core.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

internal interface SpeechAudioFocus {
    /** Returns false while something with priority, such as a phone call, holds the audio. */
    fun acquire(holder: Any? = null, onLost: () -> Unit): Boolean

    /** With a [holder], only the focus that it acquired is given back, and not one that somebody else has taken since. */
    fun release(holder: Any? = null)
}

/** @param focusGain one of the `AudioManager.AUDIOFOCUS_GAIN_*` constants */
internal class AndroidSpeechAudioFocus(
    context: Context,
    private val focusGain: Int,
) : SpeechAudioFocus {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private var active: AudioFocusRequest? = null
    private var activeHolder: Any? = null

    @Synchronized
    override fun acquire(holder: Any?, onLost: () -> Unit): Boolean {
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
        activeHolder = holder
        return true
    }

    @Synchronized
    override fun release(holder: Any?) {
        if (holder != null && holder != activeHolder) return
        active?.let { audioManager?.abandonAudioFocusRequest(it) }
        active = null
        activeHolder = null
    }

    companion object {
        val SPEECH_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}
