package com.deutschpath.app

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.deutschpath.core.speech.LocalPcmAudioRecorder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalPcmAudioRecorderTest {

    @Test
    fun `ingestExternalPcm16k writes valid WAV header rejects invalid input and cleans up on release`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val recorder = LocalPcmAudioRecorder(app)
        try {
            assertNull(recorder.ingestExternalPcm16k(ByteArray(0)))
            assertNull(recorder.ingestExternalPcm16k(ByteArray(3)))
            assertNull(recorder.ingestExternalPcm16k(ByteArray(16_000 * 2 * 60 + 2)))
            assertNull(recorder.takeId.value)

            val pcm = ByteArray(3200) { index -> (index % 127).toByte() }
            val takeId = recorder.ingestExternalPcm16k(pcm)
            assertNotNull(takeId)
            assertEquals(takeId, recorder.takeId.value)

            val wavFile = app.cacheDir
                .listFiles { _, name -> name.startsWith("shadow_attempt_") && name.endsWith(".wav") }
                ?.single()
            assertTrue(wavFile != null && wavFile.isFile)
            val bytes = wavFile!!.readBytes()
            assertEquals(44 + pcm.size, bytes.size)
            assertEquals("RIFF", String(bytes, 0, 4))
            assertEquals("WAVE", String(bytes, 8, 4))
            assertEquals(pcm.size, ByteBuffer.wrap(bytes, 40, 4).order(ByteOrder.LITTLE_ENDIAN).int)

            recorder.release()
            assertNull(recorder.takeId.value)
            assertFalse(wavFile.exists())
        } finally {
            recorder.release()
        }
    }

    @Test
    fun `a take from elsewhere does not replace the recording that the learner is making`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val recorder = LocalPcmAudioRecorder(app)
        try {
            assertNotNull(recorder.startRecording())
            assertNull(recorder.ingestExternalPcm16k(ByteArray(3200)))
            assertTrue(recorder.isRecording.value)
        } finally {
            recorder.release()
        }
    }
}
