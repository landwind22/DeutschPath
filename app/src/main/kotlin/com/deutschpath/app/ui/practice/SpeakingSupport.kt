package com.deutschpath.app.ui.practice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.deutschpath.app.ui.common.ErrorMessage
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.common.openAppPermissionSettings
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.speech.GermanPronunciationScorer
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.ui.components.PronunciationFeedbackCard
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

internal fun Context.hasMicPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** One screen's use of the shared voice. [error] leaves out what went wrong on another screen. */
internal class ScreenVoice(private val engine: SpeechSynthesizerEngine) {
    private val usedHere = MutableStateFlow(false)

    val error: Flow<String?> = combine(engine.state, usedHere) { tts, used ->
        (tts as? TtsState.Error)?.message?.takeIf { used }
    }

    fun speak(text: String, speed: TtsSpeed) {
        // An error stays in the engine until its next state, and would show up here as the answer to this tap.
        if (engine.state.value is TtsState.Error) engine.stop()
        usedHere.value = true
        engine.speak(text, speed)
    }

    fun stop() {
        usedHere.value = false
        engine.stop()
    }
}

internal data class SpeechScore(val result: PronunciationResult, val saveError: String? = null)

/** The learner sees the score even when it cannot be saved. */
internal suspend fun EvaluateSpeechAttemptUseCase.scoreAndSave(targetGerman: String, heard: SttState.Result): SpeechScore =
    try {
        SpeechScore(invoke(targetGerman, heard.transcript, LocalDate.now().toEpochDay(), heard.wordTimestamps))
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        Log.e("DeutschPath", "Saving a speaking attempt failed", e)
        SpeechScore(
            result = GermanPronunciationScorer().score(targetGerman, heard.transcript, heard.wordTimestamps),
            saveError = "This attempt was not saved. $STORAGE_HINT",
        )
    }

/** What went wrong with a speaking attempt. Keep it on the page without an error too, for the reason in [ErrorMessage]. */
@Composable
internal fun SpeakingErrors(errors: List<String>, micDeniedMessage: String?) {
    val context = LocalContext.current
    Column {
        ErrorMessage((errors + listOfNotNull(micDeniedMessage)).joinToString("\n").ifEmpty { null }, margin = PaddingValues())
        if (micDeniedMessage != null) {
            OutlinedButton(
                onClick = { context.openAppPermissionSettings() },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Open settings")
            }
        }
    }
}

/** Keep it on the page without a score too, for the reason in [ErrorMessage]. */
@Composable
internal fun SpeakingScore(result: PronunciationResult?) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 1.dp)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                if (result != null) contentDescription = "Speaking score ${result.score} percent"
            },
    ) {
        if (result != null) PronunciationFeedbackCard(result = result)
    }
}
