package com.deutschpath.app.ui.practice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material3.MaterialTheme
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
import com.deutschpath.app.ui.common.openAppPermissionSettings
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.ui.components.PronunciationFeedbackCard

internal fun Context.hasMicPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

@Composable
internal fun MicDeniedNotice(message: String) {
    val context = LocalContext.current
    Column {
        SpeakingErrorText(message)
        OutlinedButton(
            onClick = { context.openAppPermissionSettings() },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Text("Open settings")
        }
    }
}

@Composable
internal fun SpeakingErrorText(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
internal fun SpeakingScoreCard(result: PronunciationResult) {
    PronunciationFeedbackCard(
        result = result,
        modifier = Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = "Speaking score ${result.score} percent"
        },
    )
}
