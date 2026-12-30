package com.deutschpath.core.speech

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Singleton
class LocalPcmAudioRecorder @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : LocalAudioShadowRecorder {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lifecycleLock = Any()
    private val recording = AtomicBoolean(false)
    private val sessionSeq = AtomicLong(0L)

    private val _isRecording = MutableStateFlow(false)
    override val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    override val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _hasRecording = MutableStateFlow(false)
    override val hasRecording: StateFlow<Boolean> = _hasRecording.asStateFlow()

    @Volatile
    private var activeRecorder: AudioRecord? = null
    @Volatile
    private var latestCompletedFile: File? = null
    private var mediaPlayer: MediaPlayer? = null
    private val playbackSeq = AtomicLong(0L)

    init {
        scope.launch {
            synchronized(lifecycleLock) {
                if (sessionSeq.get() != 0L) return@launch
                context.cacheDir
                    .listFiles { _, name -> name.startsWith(SHADOW_FILE_PREFIX) && name.endsWith(".wav") }
                    ?.forEach { file -> runCatching { file.delete() } }
            }
        }
    }

    override fun startRecording(): Boolean {
        stopPlayback()
        synchronized(lifecycleLock) {
            if (recording.get()) {
                stopRecordingLocked()
            }
            val (recorder, minBuf) = openPcm16kAudioRecord(context, minBufferFloorBytes = 3200)
                ?: return false

            val sessionId = sessionSeq.incrementAndGet()
            val sessionFile = File(context.cacheDir, "$SHADOW_FILE_PREFIX$sessionId.wav")
            activeRecorder = recorder
            recording.set(true)
            _isRecording.value = true
            _hasRecording.value = false

            scope.launch {
                val buffer = ShortArray(minBuf / 2)
                var totalPcmBytes = 0L
                try {
                    FileOutputStream(sessionFile).use { out ->
                        out.write(ByteArray(WAV_HEADER_BYTES))
                        if (!recording.get() || sessionSeq.get() != sessionId) {
                            runCatching { sessionFile.delete() }
                            return@launch
                        }
                        recorder.startRecording()
                        while (recording.get() && sessionSeq.get() == sessionId && totalPcmBytes < MAX_PCM_BYTES) {
                            val read = recorder.read(buffer, 0, buffer.size)
                            if (read > 0) {
                                val remainingCap = (MAX_PCM_BYTES - totalPcmBytes).toInt()
                                val samplesToWrite = minOf(read, remainingCap / 2)
                                if (samplesToWrite <= 0) break
                                val (byteBuf, rms) = packPcm16LeAndRms(buffer, samplesToWrite)
                                out.write(byteBuf)
                                totalPcmBytes += byteBuf.size
                                if (sessionSeq.get() == sessionId) {
                                    _rmsLevel.value = (rms * 4.5).toFloat().coerceIn(0f, 1f)
                                }
                            } else if (read < 0) {
                                break
                            }
                        }
                    }
                    if (totalPcmBytes > 0L && sessionSeq.get() == sessionId) {
                        writeWavHeader(sessionFile, totalPcmBytes, SAMPLE_RATE, 1, 16)
                        val committed = synchronized(lifecycleLock) {
                            if (sessionSeq.get() == sessionId) {
                                commitCompletedFileLocked(sessionFile)
                                true
                            } else {
                                false
                            }
                        }
                        if (!committed) {
                            runCatching { sessionFile.delete() }
                        }
                    } else {
                        runCatching { sessionFile.delete() }
                        if (sessionSeq.get() == sessionId) {
                            _hasRecording.value = false
                        }
                    }
                } catch (_: Exception) {
                    runCatching { sessionFile.delete() }
                    if (sessionSeq.get() == sessionId) {
                        _hasRecording.value = false
                    }
                } finally {
                    runCatching { recorder.stop() }
                    runCatching { recorder.release() }
                    synchronized(lifecycleLock) {
                        if (activeRecorder === recorder) {
                            activeRecorder = null
                        }
                    }
                    if (sessionSeq.get() == sessionId) {
                        recording.set(false)
                        _isRecording.value = false
                        _rmsLevel.value = 0f
                    }
                }
            }
            return true
        }
    }

    override fun stopRecording() {
        synchronized(lifecycleLock) {
            stopRecordingLocked()
        }
    }

    override fun ingestExternalPcm16k(pcmBytes: ByteArray): Boolean {
        if (pcmBytes.isEmpty() || pcmBytes.size > MAX_PCM_BYTES || pcmBytes.size % 2 != 0) {
            return false
        }
        stopPlayback()
        synchronized(lifecycleLock) {
            if (recording.get()) {
                stopRecordingLocked()
            }
            val sessionId = sessionSeq.incrementAndGet()
            val sessionFile = File(context.cacheDir, "$SHADOW_FILE_PREFIX$sessionId.wav")
            return try {
                FileOutputStream(sessionFile).use { out ->
                    out.write(buildWavHeader(pcmBytes.size.toLong(), SAMPLE_RATE, 1, 16))
                    out.write(pcmBytes)
                }
                commitCompletedFileLocked(sessionFile)
                true
            } catch (_: Exception) {
                runCatching { sessionFile.delete() }
                false
            }
        }
    }

    private fun commitCompletedFileLocked(sessionFile: File) {
        val oldFile = latestCompletedFile.also { latestCompletedFile = sessionFile }
        if (oldFile != null && oldFile != sessionFile) {
            runCatching { oldFile.delete() }
        }
        _hasRecording.value = true
    }

    private fun stopRecordingLocked() {
        recording.set(false)
        runCatching { activeRecorder?.stop() }
        _isRecording.value = false
        _rmsLevel.value = 0f
    }

    override fun playLastRecording(onComplete: () -> Unit) {
        val file = synchronized(lifecycleLock) { latestCompletedFile } ?: return
        if (!file.exists() || file.length() <= WAV_HEADER_BYTES.toLong()) return
        stopPlayback()
        val playId = playbackSeq.incrementAndGet()
        scope.launch {
            val player = MediaPlayer()
            val prepared = runCatching {
                player.setDataSource(file.absolutePath)
                player.setOnCompletionListener {
                    if (playbackSeq.get() == playId) {
                        stopPlayback()
                        onComplete()
                    }
                }
                player.prepare()
            }
            if (prepared.isFailure) {
                runCatching { player.release() }
                if (playbackSeq.get() == playId) {
                    onComplete()
                }
                return@launch
            }
            val started = synchronized(lifecycleLock) {
                if (playbackSeq.get() != playId) {
                    false
                } else {
                    val ok = runCatching { player.start() }.isSuccess
                    if (ok) {
                        mediaPlayer = player
                    }
                    ok
                }
            }
            if (!started) {
                runCatching { player.release() }
                if (playbackSeq.get() == playId) {
                    onComplete()
                }
            }
        }
    }

    override fun stopPlayback() {
        playbackSeq.incrementAndGet()
        val oldPlayer = synchronized(lifecycleLock) {
            mediaPlayer.also { mediaPlayer = null }
        }
        runCatching {
            oldPlayer?.stop()
            oldPlayer?.release()
        }
    }

    override fun release() {
        stopRecording()
        stopPlayback()
        val oldFile = synchronized(lifecycleLock) {
            latestCompletedFile.also { latestCompletedFile = null }
        }
        runCatching { oldFile?.delete() }
        _hasRecording.value = false
    }

    private fun writeWavHeader(
        file: File,
        totalAudioLen: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
    ) {
        val header = buildWavHeader(totalAudioLen, sampleRate, channels, bitsPerSample)
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header)
        }
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val WAV_HEADER_BYTES = 44
        const val SHADOW_FILE_PREFIX = "shadow_attempt_"
        const val MAX_RECORD_SECONDS = 60L
        const val MAX_PCM_BYTES = SAMPLE_RATE.toLong() * 2L * MAX_RECORD_SECONDS
    }
}

internal fun openPcm16kAudioRecord(
    context: Context,
    minBufferFloorBytes: Int,
): Pair<AudioRecord, Int>? {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED
    ) {
        return null
    }
    val minBuf = AudioRecord.getMinBufferSize(
        16_000,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
    ).coerceAtLeast(minBufferFloorBytes)
    val recorder = try {
        AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            16_000,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf,
        )
    } catch (_: SecurityException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
        recorder.release()
        return null
    }
    return recorder to minBuf
}

internal fun packPcm16LeAndRms(
    samples: ShortArray,
    count: Int,
    floatOut: FloatArray? = null,
): Pair<ByteArray, Double> {
    val byteBuf = ByteArray(count * 2)
    var sumSq = 0.0
    for (i in 0 until count) {
        val s = samples[i]
        sumSq += s.toDouble() * s.toDouble()
        if (floatOut != null) {
            floatOut[i] = s / 32768.0f
        }
        byteBuf[i * 2] = (s.toInt() and 0xff).toByte()
        byteBuf[i * 2 + 1] = ((s.toInt() shr 8) and 0xff).toByte()
    }
    return byteBuf to (sqrt(sumSq / count) / 32768.0)
}

internal fun buildWavHeader(
    totalAudioLen: Long,
    sampleRate: Int,
    channels: Int,
    bitsPerSample: Int,
): ByteArray {
    val totalDataLen = totalAudioLen + 36
    val byteRate = sampleRate * channels * bitsPerSample / 8
    val header = ByteArray(44)
    header[0] = 'R'.code.toByte()
    header[1] = 'I'.code.toByte()
    header[2] = 'F'.code.toByte()
    header[3] = 'F'.code.toByte()
    header[4] = (totalDataLen and 0xff).toByte()
    header[5] = ((totalDataLen shr 8) and 0xff).toByte()
    header[6] = ((totalDataLen shr 16) and 0xff).toByte()
    header[7] = ((totalDataLen shr 24) and 0xff).toByte()
    header[8] = 'W'.code.toByte()
    header[9] = 'A'.code.toByte()
    header[10] = 'V'.code.toByte()
    header[11] = 'E'.code.toByte()
    header[12] = 'f'.code.toByte()
    header[13] = 'm'.code.toByte()
    header[14] = 't'.code.toByte()
    header[15] = ' '.code.toByte()
    header[16] = 16
    header[20] = 1
    header[22] = channels.toByte()
    header[24] = (sampleRate and 0xff).toByte()
    header[25] = ((sampleRate shr 8) and 0xff).toByte()
    header[26] = ((sampleRate shr 16) and 0xff).toByte()
    header[27] = ((sampleRate shr 24) and 0xff).toByte()
    header[28] = (byteRate and 0xff).toByte()
    header[29] = ((byteRate shr 8) and 0xff).toByte()
    header[30] = ((byteRate shr 16) and 0xff).toByte()
    header[31] = ((byteRate shr 24) and 0xff).toByte()
    header[32] = (channels * bitsPerSample / 8).toByte()
    header[34] = bitsPerSample.toByte()
    header[36] = 'd'.code.toByte()
    header[37] = 'a'.code.toByte()
    header[38] = 't'.code.toByte()
    header[39] = 'a'.code.toByte()
    header[40] = (totalAudioLen and 0xff).toByte()
    header[41] = ((totalAudioLen shr 8) and 0xff).toByte()
    header[42] = ((totalAudioLen shr 16) and 0xff).toByte()
    header[43] = ((totalAudioLen shr 24) and 0xff).toByte()
    return header
}
