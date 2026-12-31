package com.deutschpath.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.deutschpath.core.ui.components.AnswerOptionCard
import com.deutschpath.core.ui.components.answerOptionState

internal const val STORAGE_HINT = "Check that the phone has free storage, then try again."

/** The options of one story, radio or video question. The first pick is final and reveals the right option. */
@Composable
internal fun QuizOptions(
    options: List<String>,
    correctIndex: Int,
    explanation: String,
    pickedIndex: Int?,
    onPick: (Int) -> Unit,
    order: List<Int> = options.indices.toList(),
) {
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        order.forEach { index ->
            AnswerOptionCard(
                text = options[index],
                state = answerOptionState(
                    index = index,
                    selectedIndex = pickedIndex ?: -1,
                    correctIndex = correctIndex,
                    revealed = pickedIndex != null,
                ),
                onClick = { onPick(index) },
            )
        }
    }
    // Present and not empty before the pick: a screen reader announces only changes in a region it already knows,
    // and Compose leaves nodes without a size out of the accessibility tree.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 1.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (pickedIndex != null) {
            Text(
                if (pickedIndex == correctIndex) "Correct!" else "Not quite. Correct answer: ${options[correctIndex]}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(explanation, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Something failed. Pinned below the content, so it shows wherever the learner has scrolled to. */
@Composable
internal fun ErrorBar(message: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
    }
}

@Composable
internal fun ContentNotFound(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                "It may belong to a content pack that is not installed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onBack,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Go back")
            }
        }
    }
}
