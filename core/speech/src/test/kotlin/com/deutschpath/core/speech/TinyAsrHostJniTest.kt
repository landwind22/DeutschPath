package com.deutschpath.core.speech

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test

class TinyAsrHostJniTest {

    @Test
    fun `real libtinyasr_jni satisfies JNI bridge contract and bounds checks`() {
        Assume.assumeTrue(java.lang.Boolean.getBoolean("deutschpath.runHostJniTest"))
        assertTrue(TinyAsrJniBridge.ensureLoaded())
        assertEquals(10, TinyAsrJniBridge.nativeVersion())

        val junk = "corrupt-model-bytes".toByteArray()
        assertEquals(0L, TinyAsrJniBridge.nativeLoadModels(junk, junk))
        assertEquals(0L, TinyAsrJniBridge.nativeLoadModels(ByteArray(0), junk))

        val dir = Files.createTempDirectory("dp-tinyasr-host-jni").toFile()
        try {
            val badAsr = dir.resolve("bad.tzf").apply { writeBytes(junk) }
            val badVad = dir.resolve("bad.onnx").apply { writeBytes(junk) }
            assertEquals(
                0L,
                TinyAsrJniBridge.nativeLoadModelsFromFiles(
                    dir.resolve("missing.tzf").absolutePath,
                    badVad.absolutePath,
                ),
            )
            assertEquals(
                0L,
                TinyAsrJniBridge.nativeLoadModelsFromFiles(badAsr.absolutePath, badVad.absolutePath),
            )
            val unicodeMissing = dir.resolve("\uD83C\uDFA4_missing.tzf")
            val unicodeBad = dir.resolve("\uD83C\uDFA4_bad.tzf").apply { writeBytes(junk) }
            assertEquals(
                0L,
                TinyAsrJniBridge.nativeLoadModelsFromFiles(
                    unicodeMissing.absolutePath,
                    badVad.absolutePath,
                ),
            )
            assertEquals(
                0L,
                TinyAsrJniBridge.nativeLoadModelsFromFiles(
                    unicodeBad.absolutePath,
                    badVad.absolutePath,
                ),
            )
            assertEquals(
                0L,
                TinyAsrJniBridge.nativeLoadModelsFromFiles("bad\u0000path", badVad.absolutePath),
            )
            assertEquals(
                0L,
                TinyAsrJniBridge.nativeLoadModelsFromFiles("\uD800_bad.tzf", badVad.absolutePath),
            )
            assertEquals(
                0L,
                TinyAsrJniBridge.nativeLoadModelsFromFiles("\uDC00_bad.tzf", badVad.absolutePath),
            )
        } finally {
            dir.deleteRecursively()
        }

        assertEquals(0L, TinyAsrJniBridge.nativeCreateSession(0L, "de", 4, 1))
        assertNull(TinyAsrJniBridge.nativePushAudio(0L, FloatArray(4), 4))
        assertNull(TinyAsrJniBridge.nativePushAudio(0L, FloatArray(2), 99))
        assertNull(TinyAsrJniBridge.nativeFinishSession(0L))
        TinyAsrJniBridge.nativeFreeSession(0L)
        TinyAsrJniBridge.nativeFreeModels(0L)
    }
}
