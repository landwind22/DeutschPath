package com.deutschpath.app.ui.review

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.domain.usecase.GetDueReviewCardsUseCase
import com.deutschpath.core.domain.usecase.GetReviewAdviceUseCase
import com.deutschpath.core.domain.usecase.SearchDictionaryUseCase
import com.deutschpath.core.domain.usecase.SubmitSrsReviewUseCase
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.components.GenderPill
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ReviewUiState(
    val dueCards: List<SrsCard> = emptyList(),
    val advice: String = "",
    val dictionary: List<VocabEntry> = emptyList(),
    val srsVocabIds: Set<String> = emptySet(),
    val query: String = "",
    val genderFilter: GrammaticalGender? = null,
    val hapticsEnabled: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(
    getDueReviewCards: GetDueReviewCardsUseCase,
    private val submitSrsReview: SubmitSrsReviewUseCase,
    private val searchDictionary: SearchDictionaryUseCase,
    private val srsRepository: SrsRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val getReviewAdvice: GetReviewAdviceUseCase,
    private val ttsEngine: SpeechSynthesizerEngine,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val genderFlow = MutableStateFlow<GrammaticalGender?>(null)
    private val todayFlow = MutableStateFlow(LocalDate.now().toEpochDay())
    private val scheduler = Sm2Scheduler()
    private var ratingInFlight = false

    private val dueCardsFlow = todayFlow.flatMapLatest { day -> getDueReviewCards(day) }
    private val filteredDict = combine(queryFlow, genderFlow) { q, g -> q to g }
        .flatMapLatest { (q, g) -> searchDictionary(q, g) }

    val uiState: StateFlow<ReviewUiState> = combine(
        dueCardsFlow,
        filteredDict,
        srsRepository.observeAllCards(),
        combine(queryFlow, genderFlow) { q, g -> q to g },
        preferencesRepository.observePreferences(),
    ) { due, dict, allCards, filter, prefs ->
        ReviewUiState(
            dueCards = due,
            advice = getReviewAdvice(due),
            dictionary = dict,
            srsVocabIds = allCards.map { it.vocabId }.toSet(),
            query = filter.first,
            genderFilter = filter.second,
            hapticsEnabled = prefs.hapticsEnabled,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState())

    fun refreshDate() {
        todayFlow.value = LocalDate.now().toEpochDay()
    }

    fun updateQuery(q: String) {
        queryFlow.value = q
    }

    fun updateGenderFilter(gender: GrammaticalGender?) {
        genderFlow.value = gender
    }

    fun previewIntervals(card: SrsCard): Map<ReviewRating, Int> =
        scheduler.previewIntervals(card, todayFlow.value).intervalByRating

    fun rateCard(card: SrsCard, rating: ReviewRating) {
        if (ratingInFlight) return
        ratingInFlight = true
        viewModelScope.launch {
            try {
                val day = LocalDate.now().toEpochDay()
                todayFlow.value = day
                submitSrsReview(card, rating, day)
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                ratingInFlight = false
            }
        }
    }

    fun addToSrs(entry: VocabEntry) {
        viewModelScope.launch {
            val day = LocalDate.now().toEpochDay()
            todayFlow.value = day
            srsRepository.upsertCardsForVocab(listOf(entry), day)
        }
    }

    fun speak(text: String) {
        viewModelScope.launch {
            ttsEngine.speak(text, preferencesRepository.currentOrDefault().defaultTtsSpeed)
        }
    }
}

@Composable
fun ReviewRoute(
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    LaunchedEffect(Unit) { viewModel.refreshDate() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var revealedCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var englishFirst by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Review & Dictionary",
            style = MaterialTheme.typography.headlineMedium,
        )

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                label = { Text("SRS (${state.dueCards.size})") },
            )
            SegmentedButton(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                label = { Text("Dictionary (${state.dictionary.size})") },
            )
        }

        if (activeTab == 0) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.TipsAndUpdates, contentDescription = null)
                    Text(state.advice, style = MaterialTheme.typography.bodySmall)
                }
            }

            val card = state.dueCards.firstOrNull()
            if (card == null) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("All caught up for today!", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Complete a lesson or add words from the Offline Dictionary to grow your SM-2 deck.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !englishFirst,
                        onClick = { englishFirst = false },
                        label = { Text("DE → EN (Read)") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                    FilterChip(
                        selected = englishFirst,
                        onClick = { englishFirst = true },
                        label = { Text("EN → DE (Speak!)") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
                val isRevealed = revealedCardId == card.id
                val intervals = viewModel.previewIntervals(card)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (isRevealed) "Hide answer" else "Reveal answer",
                        ) { revealedCardId = if (isRevealed) null else card.id },
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (englishFirst) {
                            Text(card.backEnglish, style = MaterialTheme.typography.headlineMedium)
                            if (isRevealed) {
                                GenderPill(card.article)
                                Text(card.frontGerman, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                                IconButton(
                                    onClick = { viewModel.speak(card.frontGerman) },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = "Listen to ${card.frontGerman}",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(card.ipa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (card.exampleGerman.isNotBlank()) {
                                    Text("\"${card.exampleGerman}\"", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                Text(
                                    "Say the German + article aloud, then tap Show answer",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            GenderPill(card.article)
                            Text(card.frontGerman, style = MaterialTheme.typography.headlineMedium)
                            IconButton(
                                onClick = { viewModel.speak(card.frontGerman) },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Listen to ${card.frontGerman}",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (isRevealed) {
                                Text(card.backEnglish, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                                Text(card.ipa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (card.exampleGerman.isNotBlank()) {
                                    Text("\"${card.exampleGerman}\"", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                Text(
                                    "Tap card to reveal English, IPA & example",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (!isRevealed) {
                    Button(
                        onClick = {
                            if (state.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            revealedCardId = card.id
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                    ) {
                        Text("Show answer")
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReviewRating.entries.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                pair.forEach { rating ->
                                    val days = intervals[rating] ?: 1
                                    OutlinedButton(
                                        onClick = {
                                            if (state.hapticsEnabled) {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            viewModel.rateCard(card, rating)
                                            revealedCardId = null
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 56.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(rating.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            Text("${days}d", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::updateQuery,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                label = { Text("Search German, English, or IPA") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val filters = listOf(
                    null to "All",
                    GrammaticalGender.DER to "der",
                    GrammaticalGender.DIE to "die",
                    GrammaticalGender.DAS to "das",
                    GrammaticalGender.NONE to "Verbs/Other",
                )
                filters.forEach { (gender, label) ->
                    FilterChip(
                        selected = state.genderFilter == gender,
                        onClick = { viewModel.updateGenderFilter(gender) },
                        label = { Text(label) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                items(state.dictionary, key = { it.id }) { word ->
                    val inDeck = word.id in state.srsVocabIds
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GenderPill(word.article)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(word.german, style = MaterialTheme.typography.titleSmall)
                                Text(word.english, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(word.ipa, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(
                                onClick = { viewModel.speak(word.displayGerman) },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Hear ${word.displayGerman}")
                            }
                            if (inDeck) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "In SRS deck",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                IconButton(
                                    onClick = { viewModel.addToSrs(word) },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Add ${word.german} to SRS deck")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
