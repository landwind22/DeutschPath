package com.deutschpath.core.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import java.util.EnumMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Renders the answer chimes in code, so the app ships no audio assets for them. */
internal object ChimeSynthesizer {
    const val SAMPLE_RATE = 22_050

    private class Note(val frequencyHz: Double, val startMs: Int, val durationMs: Int, val gain: Double)

    private const val ATTACK_MS = 6
    private const val RELEASE_MS = 20

    private fun notesFor(sound: FeedbackSound): List<Note> = when (sound) {
        FeedbackSound.CORRECT -> listOf(
            Note(frequencyHz = 783.99, startMs = 0, durationMs = 160, gain = 0.34),
            Note(frequencyHz = 1_174.66, startMs = 90, durationMs = 300, gain = 0.34),
        )
        FeedbackSound.INCORRECT -> listOf(
            Note(frequencyHz = 311.13, startMs = 0, durationMs = 150, gain = 0.30),
            Note(frequencyHz = 233.08, startMs = 120, durationMs = 260, gain = 0.30),
        )
        FeedbackSound.LESSON_COMPLETE -> listOf(
            Note(frequencyHz = 523.25, startMs = 0, durationMs = 220, gain = 0.26),
            Note(frequencyHz = 659.25, startMs = 110, durationMs = 220, gain = 0.26),
            Note(frequencyHz = 783.99, startMs = 220, durationMs = 260, gain = 0.26),
            Note(frequencyHz = 1_046.50, startMs = 330, durationMs = 620, gain = 0.30),
        )
    }

    fun render(sound: FeedbackSound): ShortArray {
        val notes = notesFor(sound)
        val mix = DoubleArray(samples(notes.maxOf { it.startMs + it.durationMs }))
        for (note in notes) {
            val start = samples(note.startMs)
            val length = samples(note.durationMs)
            for (i in 0 until length) {
                val seconds = i.toDouble() / SAMPLE_RATE
                val attack = min(1.0, i.toDouble() / samples(ATTACK_MS))
                val release = min(1.0, (length - 1 - i).toDouble() / samples(RELEASE_MS))
                val decay = exp(-4.0 * i / length)
                val phase = 2.0 * PI * note.frequencyHz * seconds
                val tone = sin(phase) + 0.25 * sin(2.0 * phase)
                mix[start + i] += note.gain * attack * release * decay * tone
            }
        }
        return ShortArray(mix.size) { i -> (mix[i].coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort() }
    }

    private fun samples(ms: Int): Int = ms * SAMPLE_RATE / 1_000
}

/** Uses the sonification stream, so a phone set to silent or vibrate stays silent. */
@Singleton
class FeedbackSoundPlayerImpl @Inject constructor() : FeedbackSoundPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val tracks = EnumMap<FeedbackSound, AudioTrack>(FeedbackSound::class.java)

    override fun play(sound: FeedbackSound) {
        scope.launch {
            mutex.withLock {
                try {
                    val track = tracks[sound] ?: createTrack(sound)?.also { tracks[sound] = it } ?: return@withLock
                    if (track.playState != AudioTrack.PLAYSTATE_STOPPED) track.stop()
                    track.reloadStaticData()
                    track.play()
                } catch (e: IllegalStateException) {
                    Log.w("DeutschPath", "Feedback sound failed", e)
                    tracks.remove(sound)?.release()
                }
            }
        }
    }

    private fun createTrack(sound: FeedbackSound): AudioTrack? {
        val pcm = ChimeSynthesizer.render(sound)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(ChimeSynthesizer.SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * Short.SIZE_BYTES)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        } catch (e: UnsupportedOperationException) {
            Log.w("DeutschPath", "No audio output for feedback sound", e)
            return null
        }
        if (track.write(pcm, 0, pcm.size) != pcm.size) {
            track.release()
            return null
        }
        return track
    }
}
