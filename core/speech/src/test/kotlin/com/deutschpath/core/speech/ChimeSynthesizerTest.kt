package com.deutschpath.core.speech

import com.deutschpath.core.domain.repository.FeedbackSound
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test

class ChimeSynthesizerTest {

    @Test
    fun `every chime is audible, unclipped, short, and starts and ends without a click`() {
        FeedbackSound.entries.forEach { sound ->
            val pcm = ChimeSynthesizer.render(sound)
            val peak = pcm.maxOf { abs(it.toInt()) }
            assertTrue("$sound peak $peak", peak in 4_000..32_000)
            assertTrue("$sound length", pcm.size <= ChimeSynthesizer.SAMPLE_RATE)
            assertTrue("$sound start", abs(pcm.first().toInt()) < 100)
            assertTrue("$sound end", abs(pcm.last().toInt()) < 100)
        }
    }

    @Test
    fun `correct and incorrect chimes are distinguishable`() {
        fun zeroCrossingsPerSample(pcm: ShortArray) =
            pcm.toList().zipWithNext().count { (a, b) -> (a < 0) != (b < 0) }.toDouble() / pcm.size
        val correct = zeroCrossingsPerSample(ChimeSynthesizer.render(FeedbackSound.CORRECT))
        val incorrect = zeroCrossingsPerSample(ChimeSynthesizer.render(FeedbackSound.INCORRECT))
        assertTrue("correct=$correct incorrect=$incorrect", correct > incorrect * 2)
    }
}
