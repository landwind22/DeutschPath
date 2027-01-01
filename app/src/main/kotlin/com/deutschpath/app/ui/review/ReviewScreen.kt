package com.deutschpath.app.ui.review

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.common.scrollIntoViewOn
import com.deutschpath.app.ui.practice.ScreenVoice
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.domain.search.searchVocab
import com.deutschpath.core.domain.srs.Sm2Scheduler
import com.deutschpath.core.domain.usecase.GetDueReviewCardsUseCase
import com.deutschpath.core.domain.usecase.GetReviewAdviceUseCase
import com.deutschpath.core.domain.usecase.SubmitSrsReviewUseCase
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.ReviewRating
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.VocabEntry
import com.deutschpath.core.ui.components.ExpressiveLoadingSpinner
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.components.GenderPill
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Below this page height, at normal text size, a pinned search field leaves no room for the words, so it scrolls with them. */
private val PinnedSearchHeight = 340.dp

data class ReviewUiState(
    val isLoading: Boolean = false,
    val dueCards: List<SrsCard> = emptyList(),
    val reviewedCardIds: Set<String> = emptySet(),
    /** Rated, but the database still lists them with their old schedule. */
    val savingCardIds: Set<String> = emptySet(),
    val advice: String = "",
    val dictionary: List<VocabEntry> = emptyList(),
    val srsVocabIds: Set<String> = emptySet(),
    val srsHeadwords: Set<String> = emptySet(),
    val genderFilter: GrammaticalGender? = null,
    val hapticsEnabled: Boolean = true,
    val saveError: String? = null,
    val audioError: String? = null,
) {
    val sessionCardCount: Int get() = (reviewedCardIds + savingCardIds + dueCards.map { it.id }).size

    /** The last card was rated Again and comes back in a moment. */
    val isWaitingForCard: Boolean get() = dueCards.isEmpty() && (savingCardIds - reviewedCardIds).isNotEmpty()
}

/** Today's ratings. "Again" keeps a card due, so it is not done yet and comes back after the cards not seen so far. */
private data class ReviewSession(
    val doneIds: Set<String> = emptySet(),
    val repeatIds: List<String> = emptyList(),
) {
    fun rated(cardId: String, rating: ReviewRating): ReviewSession =
        if (rating == ReviewRating.AGAIN) {
            ReviewSession(doneIds - cardId, repeatIds - cardId + cardId)
        } else {
            ReviewSession(doneIds + cardId, repeatIds - cardId)
        }

    fun inOrder(due: List<SrsCard>): List<SrsCard> = due.sortedBy { repeatIds.indexOf(it.id) }
}

private data class ReviewExtras(
    val gender: GrammaticalGender?,
    val session: ReviewSession,
    val saveError: String?,
    val audioError: String?,
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(
    getDueReviewCards: GetDueReviewCardsUseCase,
    private val submitSrsReview: SubmitSrsReviewUseCase,
    curriculumRepository: CurriculumRepository,
    private val srsRepository: SrsRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val getReviewAdvice: GetReviewAdviceUseCase,
    ttsEngine: SpeechSynthesizerEngine,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val genderFlow = MutableStateFlow(
        savedState.get<String>(KEY_GENDER)?.let(GrammaticalGender::valueOf),
    )
    private val todayFlow = MutableStateFlow(LocalDate.now().toEpochDay())
    private val sessionFlow = MutableStateFlow(restoredSession())
    private val saveErrorFlow = MutableStateFlow<String?>(null)
    private val unsavedCardIds = mutableSetOf<String>()
    private val scheduler = Sm2Scheduler()
    private val ratingMutex = Mutex()
    private val ratedFlow = MutableStateFlow<Map<String, SrsCard>>(emptyMap())
    private val voice = ScreenVoice(ttsEngine)

    private val deckFlow = combine(todayFlow.flatMapLatest { day -> getDueReviewCards(day) }, ratedFlow) { due, rated ->
        ratedFlow.update { it.filterValues { card -> card in due } }
        due.partition { it != rated[it.id] }
    }
    private val dictionaryFlow = combine(
        curriculumRepository.observeAllVocab(),
        queryFlow.debounce { if (it.isBlank()) 0L else SEARCH_DEBOUNCE_MILLIS },
        genderFlow,
    ) { entries, query, gender -> searchVocab(entries, query, gender) }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<ReviewUiState> = combine(
        deckFlow,
        dictionaryFlow,
        srsRepository.observeAllCards(),
        combine(
            genderFlow,
            sessionFlow,
            saveErrorFlow,
            voice.error,
            ::ReviewExtras,
        ),
        preferencesRepository.observePreferences(),
    ) { (due, saving), dict, allCards, (gender, session, saveError, audioError), prefs ->
        ReviewUiState(
            dueCards = session.inOrder(due),
            reviewedCardIds = session.doneIds,
            savingCardIds = saving.map { it.id }.toSet(),
            advice = getReviewAdvice(due),
            dictionary = dict,
            srsVocabIds = allCards.map { it.vocabId }.toSet(),
            srsHeadwords = allCards.map { it.frontGerman }.toSet(),
            genderFilter = gender,
            hapticsEnabled = prefs.hapticsEnabled,
            saveError = saveError,
            audioError = audioError,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReviewUiState(isLoading = true))

    fun refreshDate() {
        val today = LocalDate.now().toEpochDay()
        val isNewDay = today != todayFlow.value
        todayFlow.value = today
        if (isNewDay) {
            sessionFlow.value = ReviewSession()
            keepSession()
        }
    }

    /** Across process death, for the same day only. */
    private fun keepSession() {
        val session = sessionFlow.value
        savedState[KEY_DAY] = todayFlow.value
        savedState[KEY_DONE] = ArrayList(session.doneIds)
        savedState[KEY_REPEAT] = ArrayList(session.repeatIds)
    }

    private fun restoredSession(): ReviewSession {
        if (savedState.get<Long>(KEY_DAY) != todayFlow.value) return ReviewSession()
        return ReviewSession(
            doneIds = savedState.get<ArrayList<String>>(KEY_DONE).orEmpty().toSet(),
            repeatIds = savedState.get<ArrayList<String>>(KEY_REPEAT).orEmpty(),
        )
    }

    fun updateQuery(q: String) {
        queryFlow.value = q
    }

    fun updateGenderFilter(gender: GrammaticalGender?) {
        genderFlow.value = gender
        savedState[KEY_GENDER] = gender?.name
    }

    fun previewIntervals(card: SrsCard): Map<ReviewRating, Int> =
        scheduler.previewIntervals(card, todayFlow.value).intervalByRating

    /** The next card can be rated while this one is being saved. A card is rated once per schedule. */
    fun rateCard(card: SrsCard, rating: ReviewRating) {
        if (card.id in ratedFlow.value || card !in uiState.value.dueCards) return
        ratedFlow.update { it + (card.id to card) }
        viewModelScope.launch {
            ratingMutex.withLock { saveRating(card, rating) }
        }
    }

    private suspend fun saveRating(card: SrsCard, rating: ReviewRating) {
        refreshDate()
        val before = sessionFlow.value
        try {
            sessionFlow.value = before.rated(card.id, rating)
            submitSrsReview(card, rating, todayFlow.value)
            keepSession()
            unsavedCardIds -= card.id
            clearSaveError()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e("DeutschPath", "Saving a review failed", e)
            sessionFlow.value = before
            unsavedCardIds += card.id
            ratedFlow.update { it - card.id }
            saveErrorFlow.value = RATING_NOT_SAVED
        }
    }

    /** After a save that worked. It says nothing about a card whose rating was lost before. */
    private fun clearSaveError() {
        saveErrorFlow.value = RATING_NOT_SAVED.takeIf { unsavedCardIds.isNotEmpty() }
    }

    fun addToSrs(entry: VocabEntry) {
        viewModelScope.launch {
            refreshDate()
            try {
                srsRepository.upsertCardsForVocab(listOf(entry), todayFlow.value)
                clearSaveError()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("DeutschPath", "Adding a word to the review deck failed", e)
                saveErrorFlow.value = "This word was not added. $STORAGE_HINT"
            }
        }
    }

    fun speak(text: String) {
        viewModelScope.launch {
            voice.speak(text, preferencesRepository.currentOrDefault().defaultTtsSpeed)
        }
    }

    fun stopAudio() {
        voice.stop()
    }

    private companion object {
        const val RATING_NOT_SAVED = "This rating was not saved. $STORAGE_HINT"
        const val SEARCH_DEBOUNCE_MILLIS = 150L
        const val KEY_DAY = "review_day"
        const val KEY_DONE = "review_done"
        const val KEY_REPEAT = "review_repeat"
        const val KEY_GENDER = "review_gender"
    }
}

@Composable
fun ReviewRoute(
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshDate() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.stopAudio() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    ReviewScreen(
        state = state,
        previewIntervals = viewModel::previewIntervals,
        onUpdateQuery = viewModel::updateQuery,
        onUpdateGenderFilter = viewModel::updateGenderFilter,
        onRateCard = viewModel::rateCard,
        onAddToSrs = viewModel::addToSrs,
        onSpeak = viewModel::speak,
    )
}

@Composable
internal fun ReviewScreen(
    state: ReviewUiState,
    previewIntervals: (SrsCard) -> Map<ReviewRating, Int>,
    onUpdateQuery: (String) -> Unit,
    onUpdateGenderFilter: (GrammaticalGender?) -> Unit,
    onRateCard: (SrsCard, ReviewRating) -> Unit,
    onAddToSrs: (VocabEntry) -> Unit,
    onSpeak: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var revealedCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var englishFirst by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(query) { onUpdateQuery(query) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val isWide = maxWidth >= 700.dp
        val pinsSearch = maxHeight >= PinnedSearchHeight * LocalDensity.current.fontScale

        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = if (isWide) 24.dp else 16.dp)
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Review & Dictionary",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )

                if (isWide) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        SrsDeckPane(
                            state = state,
                            revealedCardId = revealedCardId,
                            englishFirst = englishFirst,
                            showPaneHeader = true,
                            previewIntervals = previewIntervals,
                            onSetEnglishFirst = { englishFirst = it },
                            onToggleReveal = { id -> revealedCardId = if (revealedCardId == id) null else id },
                            onRateCard = { card, rating ->
                                onRateCard(card, rating)
                                revealedCardId = null
                            },
                            onSpeak = onSpeak,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        DictionaryPane(
                            state = state,
                            showPaneHeader = true,
                            pinsSearch = pinsSearch,
                            query = query,
                            onQueryChange = { query = it },
                            onUpdateGenderFilter = onUpdateGenderFilter,
                            onAddToSrs = onAddToSrs,
                            onSpeak = onSpeak,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                } else {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                    ) {
                        SegmentedButton(
                            selected = activeTab == 0,
                            onClick = { activeTab = 0 },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            modifier = Modifier.fillMaxHeight(),
                            label = { Text("Review (${state.dueCards.size})") },
                        )
                        SegmentedButton(
                            selected = activeTab == 1,
                            onClick = { activeTab = 1 },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            modifier = Modifier.fillMaxHeight(),
                            label = { Text("Dictionary (${state.dictionary.size})") },
                        )
                    }

                    if (activeTab == 0) {
                        SrsDeckPane(
                            state = state,
                            revealedCardId = revealedCardId,
                            englishFirst = englishFirst,
                            showPaneHeader = false,
                            previewIntervals = previewIntervals,
                            onSetEnglishFirst = { englishFirst = it },
                            onToggleReveal = { id -> revealedCardId = if (revealedCardId == id) null else id },
                            onRateCard = { card, rating ->
                                onRateCard(card, rating)
                                revealedCardId = null
                            },
                            onSpeak = onSpeak,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    } else {
                        DictionaryPane(
                            state = state,
                            showPaneHeader = false,
                            pinsSearch = pinsSearch,
                            query = query,
                            onQueryChange = { query = it },
                            onUpdateGenderFilter = onUpdateGenderFilter,
                            onAddToSrs = onAddToSrs,
                            onSpeak = onSpeak,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
            ErrorBar(state.saveError ?: state.audioError)
        }
    }
}

@Composable
private fun SrsDeckPane(
    state: ReviewUiState,
    revealedCardId: String?,
    englishFirst: Boolean,
    showPaneHeader: Boolean,
    previewIntervals: (SrsCard) -> Map<ReviewRating, Int>,
    onSetEnglishFirst: (Boolean) -> Unit,
    onToggleReveal: (String) -> Unit,
    onRateCard: (SrsCard, ReviewRating) -> Unit,
    onSpeak: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val scrollState = rememberScrollState()
    val card = state.dueCards.firstOrNull()
    val hasCards = card != null || state.srsVocabIds.isNotEmpty()

    LaunchedEffect(card?.id) {
        scrollState.scrollTo(0)
    }

    Column(
        modifier = modifier
            .clipToBounds()
            .verticalScroll(scrollState)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showPaneHeader) {
            Text(
                text = "Review Cards (${state.dueCards.size})",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        }

        if (hasCards) {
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
        }

        if (state.sessionCardCount > 0) {
            SessionProgress(reviewed = state.reviewedCardIds.size, total = state.sessionCardCount)
        }

        if (card == null) {
            if (!state.isWaitingForCard) NoCardDue(state = state, hasCards = hasCards)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !englishFirst,
                    onClick = { onSetEnglishFirst(false) },
                    label = { Text("DE → EN (Read)") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
                FilterChip(
                    selected = englishFirst,
                    onClick = { onSetEnglishFirst(true) },
                    label = { Text("EN → DE (Speak!)") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
            }
            val isRevealed = revealedCardId == card.id
            val intervals = previewIntervals(card)
            val question = remember { BringIntoViewRequester() }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (isRevealed) "Hide answer" else "Reveal answer",
                    ) { onToggleReveal(card.id) },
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
                        Text(
                            card.backEnglish,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.bringIntoViewRequester(question),
                        )
                        if (isRevealed) {
                            GenderPill(card.article)
                            SpokenWord(card.frontGerman, MaterialTheme.typography.titleLarge, MaterialTheme.colorScheme.primary, onSpeak)
                            Text(card.ipa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            if (card.exampleGerman.isNotBlank()) {
                                Text("\"${card.exampleGerman}\"", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            }
                        } else {
                            Text(
                                "Say the German + article aloud, then tap Show answer",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        GenderPill(card.article)
                        SpokenWord(
                            card.frontGerman,
                            MaterialTheme.typography.headlineMedium,
                            Color.Unspecified,
                            onSpeak,
                            Modifier.bringIntoViewRequester(question),
                        )
                        if (isRevealed) {
                            Text(card.backEnglish, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                            Text(card.ipa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            if (card.exampleGerman.isNotBlank()) {
                                Text("\"${card.exampleGerman}\"", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            }
                        } else {
                            Text(
                                "Tap card to reveal English, IPA & example",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // The whole card and its buttons do not fit on a phone held sideways.
            Box(Modifier.scrollIntoViewOn(card.id to isRevealed, butKeep = question.takeUnless { isRevealed })) {
                if (!isRevealed) {
                    Button(
                        onClick = {
                            if (state.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onToggleReveal(card.id)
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
                                                haptics.performHapticFeedback(
                                                    if (rating == ReviewRating.AGAIN) HapticFeedbackType.Reject else HapticFeedbackType.Confirm,
                                                )
                                            }
                                            onRateCard(card, rating)
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 56.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(rating.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                            Text(if (days == 0) "today" else "${days}d", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The voice button sits beside the word, so that both and "Show answer" fit on a phone held sideways. */
@Composable
private fun SpokenWord(german: String, style: TextStyle, color: Color, onSpeak: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(german, style = style, color = color, textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
        IconButton(
            onClick = { onSpeak(german) },
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = "Listen to $german",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun SessionProgress(reviewed: Int, total: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExpressiveProgressBar(progress = reviewed.toFloat() / total, modifier = Modifier.weight(1f))
        Text(
            "$reviewed / $total reviewed",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun NoCardDue(state: ReviewUiState, hasCards: Boolean) {
    val reviewed = state.reviewedCardIds.size
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .padding(28.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.isLoading) {
                ExpressiveLoadingSpinner()
                Text("Loading your cards...", style = MaterialTheme.typography.titleMedium)
            } else {
                Icon(
                    if (hasCards) Icons.Rounded.CheckCircle else Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    if (hasCards) "All caught up for today!" else "No review cards yet",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    when {
                        !hasCards -> "Finish a lesson to add your first cards. You can also add words from the dictionary."
                        reviewed > 0 -> "You reviewed $reviewed ${if (reviewed == 1) "card" else "cards"}. The next ones appear here when they are due."
                        else -> "Complete a lesson or add words from the Offline Dictionary to get more review cards."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun DictionaryPane(
    state: ReviewUiState,
    showPaneHeader: Boolean,
    pinsSearch: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onUpdateGenderFilter: (GrammaticalGender?) -> Unit,
    onAddToSrs: (VocabEntry) -> Unit,
    onSpeak: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = if (showPaneHeader) "Offline Dictionary (${state.dictionary.size})" else null
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (pinsSearch) DictionarySearch(title, query, onQueryChange)
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (!pinsSearch) {
                item(key = "dict_search") { DictionarySearch(title, query, onQueryChange) }
            }
            item(key = "dict_gender_filters") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            onClick = { onUpdateGenderFilter(gender) },
                            label = { Text(label) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }
            }
            if (state.dictionary.isEmpty() && !state.isLoading && (query.isNotBlank() || state.genderFilter != null)) {
                item(key = "dict_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            if (query.isBlank()) "No word found" else "No word found for '${query.trim()}'",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                        if (state.genderFilter != null) {
                            OutlinedButton(
                                onClick = { onUpdateGenderFilter(null) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("Show all")
                            }
                        }
                    }
                }
            }
            items(state.dictionary, key = { it.id }) { word ->
                val inDeck = word.id in state.srsVocabIds || word.displayGerman in state.srsHeadwords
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
                            onClick = { onSpeak(word.displayGerman) },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Hear ${word.displayGerman}")
                        }
                        if (inDeck) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = "In review deck",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            IconButton(
                                onClick = { onAddToSrs(word) },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add ${word.german} to review deck")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DictionarySearch(title: String?, query: String, onQueryChange: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            label = { Text("Search German, English, or IPA") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
