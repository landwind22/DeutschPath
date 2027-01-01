package com.deutschpath.app.ui.practice

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.deutschpath.app.ui.common.CenteredSpinner
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.core.domain.call.CallTopicCatalog
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.LocalAiTutorEngine
import com.deutschpath.core.domain.repository.LocalAudioShadowRecorder
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechRecognizerEngine
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.SrsRepository
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.usecase.EvaluateSpeechAttemptUseCase
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.model.CefrLevel
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.RadioEpisode
import com.deutschpath.core.model.RoleplayScenario
import com.deutschpath.core.model.SrsCard
import com.deutschpath.core.model.StoryDialogue
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.ui.components.AudioControlsRow
import com.deutschpath.core.ui.components.LiveWaveformMeter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ShadowPhrase(
    val id: String,
    val level: CefrLevel,
    val german: String,
    val english: String,
    val ipa: String,
    val focus: String,
)

private val shadowDrills = listOf(
    ShadowPhrase("s1", CefrLevel.A1_INTRO, "Ich möchte einen Kaffee, bitte.", "I would like a coffee, please.", "[ɪç ˈmœçtə ˈaɪ̯nən ˈkafe ˈbɪtə]", "Soft 'ch' & rounded 'ö'"),
    ShadowPhrase("s2", CefrLevel.A1_INTRO, "Vielen Dank und tschüss!", "Many thanks and bye!", "[ˈfiːlən daŋk ʊnt tʃʏs]", "v='f' & rounded 'ü'"),
    ShadowPhrase("s3", CefrLevel.A1_INTRO, "Guten Morgen, wie heißen Sie?", "Good morning, what is your name?", "[ˈɡuːtn̩ ˈmɔʁɡn̩ viː ˈhaɪ̯sn̩ ziː]", "Formal Sie & sharp 'ß'"),
    ShadowPhrase("s4", CefrLevel.A1_INTRO, "Wir haben zwei Kinder und zwölf Bücher.", "We have two children and twelve books.", "[viːɐ̯ ˈhaːbn̩ tsvaɪ̯ ˈkɪndɐ ʊnt tsvœlf ˈbyːçɐ]", "z='ts', 'ei', 'ö', 'ü'"),

    ShadowPhrase("s5", CefrLevel.A1, "Entschuldigung, wo ist der Bahnhof?", "Excuse me, where is the station?", "[ɛntˈʃʊldɪɡʊŋ voː ɪst deːɐ̯ ˈbaːnhoːf]", "sch='sh' & w='v'"),
    ShadowPhrase("s6", CefrLevel.A1, "Heute scheint die Sonne sehr schön.", "Today the sun is shining very nicely.", "[ˈhɔɪ̯tə ʃaɪ̯nt diː ˈzɔnə zeːɐ̯ ʃøːn]", "V2 word order & 'eu'/'ö'"),
    ShadowPhrase("s7", CefrLevel.A1, "Ich brauche keine Kartoffeln, danke.", "I don't need potatoes, thanks.", "[ɪç ˈbʁaʊ̯xə ˈkaɪ̯nə kaʁˈtɔfl̩n ˈdaŋkə]", "Hard 'ch' & 'kein' negation"),
    ShadowPhrase("s8", CefrLevel.A1, "Können wir hier mit Karte bezahlen?", "Can we pay by card here?", "[ˈkœnən viːɐ̯ hiːɐ̯ mɪt ˈkaʁtə bəˈtsaːlən]", "Modal verb bracket"),

    ShadowPhrase("s9", CefrLevel.A1_A2_BRIDGE, "Ich stehe jeden Tag um halb sieben auf.", "I get up every day at six thirty.", "[ɪç ˈʃteːə ˈjeːdn̩ taːk ʊm halp ˈziːbn̩ aʊ̯f]", "Separable prefix at the end"),
    ShadowPhrase("s10", CefrLevel.A1_A2_BRIDGE, "Gestern bin ich mit dem Zug gefahren.", "Yesterday I traveled by train.", "[ˈɡɛstɐn bɪn ɪç mɪt deːm tsuːk ɡəˈfaːʁən]", "Perfekt with 'sein'"),
    ShadowPhrase("s11", CefrLevel.A1_A2_BRIDGE, "Hat der ICE nach München Verspätung?", "Is the ICE train to Munich delayed?", "[hat deːɐ̯ iːtseːˈeː naːx ˈmʏnçn̩ fɛɐ̯ˈʃpɛːtʊŋ]", "Station pronunciation & 'ä'"),
    ShadowPhrase("s12", CefrLevel.A1_A2_BRIDGE, "Ich habe mein Zimmer schon reserviert.", "I have already reserved my room.", "[ɪç ˈhaːbə maɪ̯n ˈtsɪmɐ ʃoːn ʁezɛʁˈviːɐ̯t]", "-ieren participle without ge-"),

    ShadowPhrase("s13", CefrLevel.A2, "Seit zwei Tagen habe ich starke Kopfschmerzen.", "I have had a bad headache for two days.", "[zaɪ̯t tsvaɪ̯ ˈtaːɡn̩ ˈhaːbə ɪç ˈʃtaʁkə ˈkɔpfʃmɛʁtsn̩]", "Compound noun stress & 'seit'"),
    ShadowPhrase("s14", CefrLevel.A2, "Wir stehen direkt vor dem großen Dom.", "We are standing right in front of the cathedral.", "[viːɐ̯ ˈʃteːən diˈʁɛkt foːɐ̯ deːm ˈɡʁoːsn̩ doːm]", "Dative location phrasing"),
    ShadowPhrase("s15", CefrLevel.A2, "Ich lerne Deutsch, weil ich in Wien arbeiten möchte.", "I'm learning German because I want to work in Vienna.", "[ɪç ˈlɛʁnə dɔɪ̯tʃ vaɪ̯l ɪç ɪn viːn ˈaʁbaɪ̯tn̩ ˈmœçtə]", "Verb-final 'weil' clause"),
    ShadowPhrase("s16", CefrLevel.A2, "Könnten wir den Termin auf Freitag verschieben?", "Could we move the appointment to Friday?", "[ˈkœntn̩ viːɐ̯ deːn tɛʁˈmiːn aʊ̯f ˈfʁaɪ̯taːk fɛɐ̯ˈʃiːbn̩]", "Polite request rhythm"),

    ShadowPhrase("s17", CefrLevel.B1, "Wenn ich mehr Zeit hätte, würde ich häufiger reisen.", "If I had more time, I would travel more often.", "[vɛn ɪç meːɐ̯ tsaɪ̯t ˈhɛtə ˈvʏʁdə ɪç ˈhɔɪ̯fɪɡɐ ˈʁaɪ̯zn̩]", "Konjunktiv II cadence"),
    ShadowPhrase("s18", CefrLevel.B1, "Obwohl das Wetter wechselhaft ist, fahren viele Rad.", "Although the weather is changeable, many cycle.", "[ɔpˈvoːl das ˈvɛtɐ ˈvɛksl̩haft ɪst ˈfaːʁən ˈfiːlə ʁaːt]", "Concessive 'obwohl' intonation"),
    ShadowPhrase("s19", CefrLevel.B1, "Der Vertrag wurde pünktlich von beiden Seiten unterschrieben.", "The contract was signed on time by both sides.", "[deːɐ̯ fɛɐ̯ˈtʁaːk ˈvʊʁdə ˈpʏŋktlɪç fɔn ˈbaɪ̯dn̩ ˈzaɪ̯tn̩ ʊntɐˈʃʁiːbn̩]", "Passive voice clarity"),
    ShadowPhrase("s20", CefrLevel.B1, "Viele pendeln mit der Bahn, um Zeit zu sparen.", "Many commute by train in order to save time.", "[ˈfiːlə ˈpɛndl̩n mɪt deːɐ̯ baːn ʊm tsaɪ̯t tsuː ˈʃpaːʁən]", "'um ... zu' infinitive clause"),

    ShadowPhrase("s21", CefrLevel.B2, "Je länger ich übe, desto sicherer spreche ich Deutsch.", "The longer I practice, the more confidently I speak German.", "[jeː ˈlɛŋɐ ɪç ˈyːbə ˈdɛsto ˈzɪçəʁɐ ˈʃpʁɛçə ɪç dɔɪ̯tʃ]", "je...desto cadence"),
    ShadowPhrase("s22", CefrLevel.B2, "Trotz des schlechten Wetters fahren wir ans Meer.", "Despite the bad weather we are driving to the sea.", "[tʁɔts dɛs ˈʃlɛçtn̩ ˈvɛtɐs ˈfaːʁən viːɐ̯ ans meːɐ̯]", "trotz + Genitive"),
    ShadowPhrase("s23", CefrLevel.B2, "Worüber sprecht ihr? Ich freue mich schon darauf.", "What are you talking about? I'm already looking forward to it.", "[voˈʁyːbɐ ʃpʁɛçt iːɐ̯ ˈdaːʁaʊ̯f]", "wo-/da-compounds"),
    ShadowPhrase("s24", CefrLevel.B2, "Mir ist kalt — machen Sie bitte das Fenster zu, es zieht!", "I feel cold — please close the window, there's a draft!", "[miːɐ̯ ɪst kalt ɛs tsiːt]", "Dative sensation & idiom"),

    ShadowPhrase("s25", CefrLevel.C1, "Das Problem ist bereits völlig geklärt worden.", "The problem has already been completely resolved.", "[das pʁoˈbleːm ɪst bəˈʁaɪ̯ts ˈfœlɪç ɡəˈklɛːɐ̯t ˈvɔʁdn̩]", "Perfekt passive worden"),
    ShadowPhrase("s26", CefrLevel.C1, "Der Bericht wird pünktlich bestätigt werden müssen.", "The report will have to be confirmed on time.", "[deːɐ̯ bəˈʁɪçt vɪʁt bəˈʃtɛːtɪçt ˈveːɐ̯dn̩ ˈmʏsn̩]", "1-4-3-2 modal passive"),
    ShadowPhrase("s27", CefrLevel.C1, "Ich hätte den Vertrag früher lesen sollen.", "I should have read the contract earlier.", "[ɪç ˈhɛtə deːn fɛɐ̯ˈtʁaːk ˈfʁyːɐ̯ ˈleːzn̩ ˈzɔlən]", "Past Konjunktiv II double inf."),
    ShadowPhrase("s28", CefrLevel.C1, "Sie betonte, die Lage sei stabil und man arbeite daran.", "She emphasized the situation was stable and they were working on it.", "[ziː bəˈtoːntə diː ˈlaːɡə zaɪ̯ ʃtaˈbiːl]", "Konjunktiv I press style"),
)

data class PracticeUiState(
    val isLoading: Boolean = false,
    val stories: List<StoryDialogue> = emptyList(),
    val completedStoryIds: Set<String> = emptySet(),
    val radioEpisodes: List<RadioEpisode> = emptyList(),
    val completedRadioIds: Set<String> = emptySet(),
    val videoLessons: List<VideoLesson> = emptyList(),
    val completedVideoIds: Set<String> = emptySet(),
    val weakCards: List<SrsCard> = emptyList(),
    val matchBlitzBestScore: Int = 0,
    val scenarios: List<RoleplayScenario> = emptyList(),
    val completedRoleplayIds: Set<String> = emptySet(),
    val ttsSpeaking: Boolean = false,
    val audioError: String? = null,
    val sttState: SttState = SttState.Idle,
    val activeAiBackend: String = "",
    val isShadowRecording: Boolean = false,
    val shadowRms: Float = 0f,
    val hasShadowRecording: Boolean = false,
    val recordingError: String? = null,
    val pronunciationResult: PronunciationResult? = null,
    val scoreSaveError: String? = null,
    val callStreakDays: Int = 0,
    val totalCallsCompleted: Int = 0,
    val defaultSpeed: TtsSpeed = TtsSpeed.NORMAL,
)

@HiltViewModel
class PracticeViewModel @Inject constructor(
    curriculumRepository: CurriculumRepository,
    progressRepository: ProgressRepository,
    srsRepository: SrsRepository,
    private val aiTutorEngine: LocalAiTutorEngine,
    ttsEngine: SpeechSynthesizerEngine,
    private val sttEngine: SpeechRecognizerEngine,
    private val shadowRecorder: LocalAudioShadowRecorder,
    private val evaluateSpeechAttempt: EvaluateSpeechAttemptUseCase,
    preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val voice = ScreenVoice(ttsEngine)
    private val scoreFlow = MutableStateFlow<SpeechScore?>(null)
    private val recordingErrorFlow = MutableStateFlow<String?>(null)

    /** The take of the phrase on the screen. The recorder may hold one of another phrase or screen. */
    private val phraseTakeIdFlow = MutableStateFlow<Long?>(null)
    private var currentPhrase: ShadowPhrase = shadowDrills.first()
    private var awaitingSttResult = false

    init {
        viewModelScope.launch {
            sttEngine.state.collect { stt ->
                when (stt) {
                    is SttState.Result -> {
                        if (!awaitingSttResult) return@collect
                        awaitingSttResult = false
                        stt.takeId?.let { phraseTakeIdFlow.value = it }
                        val phrase = currentPhrase
                        val score = evaluateSpeechAttempt.scoreAndSave(phrase.german, stt)
                        if (currentPhrase == phrase) scoreFlow.value = score
                    }
                    is SttState.Error -> awaitingSttResult = false
                    else -> Unit
                }
            }
        }
    }

    val uiState: StateFlow<PracticeUiState> = combine(
        combine(
            curriculumRepository.observeStories(),
            progressRepository.observeCompletedStoryIds(),
            curriculumRepository.observeRadioEpisodes(),
            progressRepository.observeCompletedRadioIds(),
            progressRepository.observeCompletedRoleplayIds(),
        ) { stories, storyIds, radios, radioIds, roleplayIds ->
            ContentPartA(stories, storyIds, radios, radioIds, roleplayIds)
        },
        combine(
            curriculumRepository.observeVideoLessons(),
            progressRepository.observeCompletedVideoIds(),
            srsRepository.observeAllCards(),
            progressRepository.observeUserProgress(),
        ) { videos, videoIds, cards, progress ->
            val weak = cards.filter { it.lapses > 0 || it.easeFactor < 2.2 }
                .sortedWith(compareByDescending<SrsCard> { it.lapses }.thenBy { it.easeFactor })
                .take(12)
            ContentPartB(videos, videoIds, weak, progress.matchBlitzBestScore, progress.callStreakDays, progress.totalCallsCompleted)
        },
        combine(
            ttsEngine.state,
            sttEngine.state,
            shadowRecorder.isRecording,
            shadowRecorder.rmsLevel,
            shadowRecorder.takeId,
        ) { tts, stt, rec, rms, takeId ->
            SpeechPart(tts, stt, rec, rms, takeId)
        },
        combine(
            scoreFlow,
            aiTutorEngine.capabilities,
            voice.error,
            recordingErrorFlow,
            phraseTakeIdFlow,
        ) { score, caps, audioError, recordingError, phraseTakeId ->
            PracticeMeta(
                score = score,
                activeAiBackend = caps.activeBackend.label,
                audioError = audioError,
                recordingError = recordingError,
                phraseTakeId = phraseTakeId,
            )
        },
    ) { partA, partB, speech, meta ->
        PracticeUiState(
            stories = partA.stories,
            completedStoryIds = partA.completedStoryIds,
            radioEpisodes = partA.radioEpisodes,
            completedRadioIds = partA.completedRadioIds,
            videoLessons = partB.videoLessons,
            completedVideoIds = partB.completedVideoIds,
            weakCards = partB.weakCards,
            matchBlitzBestScore = partB.matchBlitzBestScore,
            scenarios = aiTutorEngine.roleplayScenarios(),
            completedRoleplayIds = partA.completedRoleplayIds,
            ttsSpeaking = speech.tts is TtsState.Speaking,
            audioError = meta.audioError,
            sttState = speech.stt,
            isShadowRecording = speech.isRecording,
            shadowRms = speech.rms,
            hasShadowRecording = speech.takeId != null && speech.takeId == meta.phraseTakeId,
            recordingError = meta.recordingError,
            pronunciationResult = meta.score?.result,
            scoreSaveError = meta.score?.saveError,
            activeAiBackend = meta.activeAiBackend,
            callStreakDays = partB.callStreakDays,
            totalCallsCompleted = partB.totalCallsCompleted,
        )
    }.combine(preferencesRepository.observePreferences()) { state, prefs ->
        state.copy(defaultSpeed = prefs.defaultTtsSpeed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PracticeUiState(isLoading = true))

    private data class ContentPartA(
        val stories: List<StoryDialogue>,
        val completedStoryIds: Set<String>,
        val radioEpisodes: List<RadioEpisode>,
        val completedRadioIds: Set<String>,
        val completedRoleplayIds: Set<String>,
    )

    private data class ContentPartB(
        val videoLessons: List<VideoLesson>,
        val completedVideoIds: Set<String>,
        val weakCards: List<SrsCard>,
        val matchBlitzBestScore: Int,
        val callStreakDays: Int,
        val totalCallsCompleted: Int,
    )

    private data class SpeechPart(
        val tts: TtsState,
        val stt: SttState,
        val isRecording: Boolean,
        val rms: Float,
        val takeId: Long?,
    )

    private data class PracticeMeta(
        val score: SpeechScore?,
        val activeAiBackend: String,
        val audioError: String?,
        val recordingError: String?,
        val phraseTakeId: Long?,
    )

    fun selectPhrase(phrase: ShadowPhrase) {
        if (currentPhrase.id == phrase.id) return
        abandonListening()
        stopRecorder()
        phraseTakeIdFlow.value = null
        currentPhrase = phrase
        scoreFlow.value = null
    }

    private fun abandonListening() {
        if (awaitingSttResult || sttEngine.state.value is SttState.Listening) {
            awaitingSttResult = false
            sttEngine.reset()
        }
    }

    private fun stopRecorder() {
        shadowRecorder.stopRecording()
        shadowRecorder.stopPlayback()
        recordingErrorFlow.value = null
    }

    fun speak(text: String, speed: TtsSpeed) {
        abandonListening()
        stopRecorder()
        voice.speak(text, speed)
    }

    fun toggleStt() {
        if (sttEngine.state.value is SttState.Listening) {
            sttEngine.finishListening()
        } else {
            voice.stop()
            stopRecorder()
            awaitingSttResult = true
            sttEngine.startListening()
        }
    }

    fun toggleShadowRecord() {
        if (shadowRecorder.isRecording.value) {
            shadowRecorder.stopRecording()
        } else {
            abandonListening()
            voice.stop()
            stopRecorder()
            phraseTakeIdFlow.value = shadowRecorder.startRecording()
            if (phraseTakeIdFlow.value == null) {
                recordingErrorFlow.value = "The recording could not start. Another app may be using the microphone."
            }
        }
    }

    fun playShadowRecording() {
        abandonListening()
        voice.stop()
        stopRecorder()
        shadowRecorder.playLastRecording()
    }

    fun stopAll() {
        awaitingSttResult = false
        voice.stop()
        sttEngine.reset()
        stopRecorder()
    }
}

@Composable
fun PracticeRoute(
    onOpenStory: (storyId: String) -> Unit,
    onOpenRoleplay: (scenarioId: String) -> Unit,
    onOpenVideo: (videoId: String) -> Unit = {},
    onOpenRadio: (episodeId: String) -> Unit = {},
    onOpenMatchBlitz: (unitId: String?) -> Unit = {},
    onOpenAlphabetLab: () -> Unit = {},
    onOpenMasteryLab: () -> Unit = {},
    onStartCall: (personaName: String, topicId: String?) -> Unit = { _, _ -> },
    viewModel: PracticeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var micDeniedMessage by rememberSaveable { mutableStateOf<String?>(null) }

    // Not on dispose: that comes about 700 ms after the next screen, such as a call, has started to talk on the same engine.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.stopAll() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (context.hasMicPermission()) micDeniedMessage = null
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            micDeniedMessage = null
            viewModel.toggleStt()
        } else {
            micDeniedMessage = "Microphone permission denied. Enable it in App Settings to score your speech."
        }
    }

    val shadowMicLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            micDeniedMessage = null
            viewModel.toggleShadowRecord()
        } else {
            micDeniedMessage = "Microphone permission denied. Enable it in App Settings to record shadowing audio."
        }
    }

    PracticeScreen(
        state = state,
        micDeniedMessage = micDeniedMessage,
        onOpenStory = onOpenStory,
        onOpenRoleplay = onOpenRoleplay,
        onOpenVideo = onOpenVideo,
        onOpenRadio = onOpenRadio,
        onOpenMatchBlitz = onOpenMatchBlitz,
        onOpenAlphabetLab = onOpenAlphabetLab,
        onOpenMasteryLab = onOpenMasteryLab,
        onStartCall = onStartCall,
        onSelectPhrase = viewModel::selectPhrase,
        onSpeak = viewModel::speak,
        onRequestSttToggle = {
            if (context.hasMicPermission()) {
                micDeniedMessage = null
                viewModel.toggleStt()
            } else {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onRequestShadowToggle = {
            if (context.hasMicPermission()) {
                micDeniedMessage = null
                viewModel.toggleShadowRecord()
            } else {
                shadowMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onPlayShadowRecording = viewModel::playShadowRecording,
    )
}

@Composable
internal fun PracticeScreen(
    state: PracticeUiState,
    micDeniedMessage: String?,
    onOpenStory: (storyId: String) -> Unit,
    onOpenRoleplay: (scenarioId: String) -> Unit,
    onOpenVideo: (videoId: String) -> Unit,
    onOpenRadio: (episodeId: String) -> Unit,
    onOpenMatchBlitz: (unitId: String?) -> Unit,
    onOpenAlphabetLab: () -> Unit,
    onOpenMasteryLab: () -> Unit,
    onStartCall: (personaName: String, topicId: String?) -> Unit,
    onSelectPhrase: (ShadowPhrase) -> Unit,
    onSpeak: (String, TtsSpeed) -> Unit,
    onRequestSttToggle: () -> Unit,
    onRequestShadowToggle: () -> Unit,
    onPlayShadowRecording: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedDrillLevel by rememberSaveable { mutableStateOf<CefrLevel?>(null) }
    var selectedScenarioLevel by rememberSaveable { mutableStateOf<CefrLevel?>(null) }
    var selectedIdx by rememberSaveable { mutableIntStateOf(0) }

    val filteredDrills = if (selectedDrillLevel == null) {
        shadowDrills
    } else {
        shadowDrills.filter { it.level == selectedDrillLevel }
    }
    val safeIdx = selectedIdx.coerceIn(0, (filteredDrills.size - 1).coerceAtLeast(0))
    val selectedPhrase = filteredDrills.getOrNull(safeIdx) ?: shadowDrills.first()

    val filteredScenarios = if (selectedScenarioLevel == null) {
        state.scenarios
    } else {
        state.scenarios.filter { it.cefrLevel == selectedScenarioLevel }
    }

    LaunchedEffect(selectedPhrase.id) {
        onSelectPhrase(selectedPhrase)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        BoxWithConstraints(modifier = Modifier.weight(1f)) {
            val isWide = maxWidth >= 700.dp

            if (state.isLoading) {
                CenteredSpinner()
                return@BoxWithConstraints
            }

            if (isWide) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PracticeHeader(activeAiBackend = state.activeAiBackend)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            practiceInteractiveLabItems(
                                state = state,
                                selectedDrillLevel = selectedDrillLevel,
                                filteredDrills = filteredDrills,
                                safeIdx = safeIdx,
                                selectedPhrase = selectedPhrase,
                                micDeniedMessage = micDeniedMessage,
                                onSelectDrillLevel = { level ->
                                    selectedDrillLevel = level
                                    selectedIdx = 0
                                },
                                onSelectDrillIndex = { idx, drill ->
                                    selectedIdx = idx
                                    onSelectPhrase(drill)
                                },
                                onOpenMatchBlitz = onOpenMatchBlitz,
                                onStartCall = onStartCall,
                                onOpenAlphabetLab = onOpenAlphabetLab,
                                onOpenMasteryLab = onOpenMasteryLab,
                                onOpenRoleplay = onOpenRoleplay,
                                onSpeak = onSpeak,
                                onRequestSttToggle = onRequestSttToggle,
                                onRequestShadowToggle = onRequestShadowToggle,
                                onPlayShadowRecording = onPlayShadowRecording,
                            )
                        }
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            practiceMediaAndStoriesItems(
                                state = state,
                                selectedScenarioLevel = selectedScenarioLevel,
                                filteredScenarios = filteredScenarios,
                                onSelectScenarioLevel = { selectedScenarioLevel = it },
                                onOpenVideo = onOpenVideo,
                                onOpenRadio = onOpenRadio,
                                onOpenRoleplay = onOpenRoleplay,
                                onOpenStory = onOpenStory,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "practice_header") {
                        PracticeHeader(activeAiBackend = state.activeAiBackend)
                    }
                    practiceInteractiveLabItems(
                        state = state,
                        selectedDrillLevel = selectedDrillLevel,
                        filteredDrills = filteredDrills,
                        safeIdx = safeIdx,
                        selectedPhrase = selectedPhrase,
                        micDeniedMessage = micDeniedMessage,
                        onSelectDrillLevel = { level ->
                            selectedDrillLevel = level
                            selectedIdx = 0
                        },
                        onSelectDrillIndex = { idx, drill ->
                            selectedIdx = idx
                            onSelectPhrase(drill)
                        },
                        onOpenMatchBlitz = onOpenMatchBlitz,
                        onStartCall = onStartCall,
                        onOpenAlphabetLab = onOpenAlphabetLab,
                        onOpenMasteryLab = onOpenMasteryLab,
                        onOpenRoleplay = onOpenRoleplay,
                        onSpeak = onSpeak,
                        onRequestSttToggle = onRequestSttToggle,
                        onRequestShadowToggle = onRequestShadowToggle,
                        onPlayShadowRecording = onPlayShadowRecording,
                    )
                    practiceMediaAndStoriesItems(
                        state = state,
                        selectedScenarioLevel = selectedScenarioLevel,
                        filteredScenarios = filteredScenarios,
                        onSelectScenarioLevel = { selectedScenarioLevel = it },
                        onOpenVideo = onOpenVideo,
                        onOpenRadio = onOpenRadio,
                        onOpenRoleplay = onOpenRoleplay,
                        onOpenStory = onOpenStory,
                    )
                }
            }
        }
        ErrorBar(state.audioError)
    }
}

@Composable
private fun PracticeHeader(activeAiBackend: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Practice Hub", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        Text(
            "Speaking lab, Match Blitz, videos, DeutschRadio, stories & offline AI ($activeAiBackend)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun LazyListScope.practiceInteractiveLabItems(
    state: PracticeUiState,
    selectedDrillLevel: CefrLevel?,
    filteredDrills: List<ShadowPhrase>,
    safeIdx: Int,
    selectedPhrase: ShadowPhrase,
    micDeniedMessage: String?,
    onSelectDrillLevel: (CefrLevel?) -> Unit,
    onSelectDrillIndex: (Int, ShadowPhrase) -> Unit,
    onOpenMatchBlitz: (String?) -> Unit,
    onStartCall: (String, String?) -> Unit,
    onOpenAlphabetLab: () -> Unit,
    onOpenMasteryLab: () -> Unit,
    onOpenRoleplay: (String) -> Unit,
    onSpeak: (String, TtsSpeed) -> Unit,
    onRequestSttToggle: () -> Unit,
    onRequestShadowToggle: () -> Unit,
    onPlayShadowRecording: () -> Unit,
) {
    item(key = "match_blitz") {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(30.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Match Blitz (60s)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "Race the clock matching German ↔ English pairs · Best: ${state.matchBlitzBestScore}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Button(
                    onClick = { onOpenMatchBlitz(null) },
                    modifier = Modifier
                        .align(Alignment.End)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Play Match Blitz")
                }
            }
        }
    }

    item(key = "live_calls") {
        LiveCallsHubCard(
            callStreakDays = state.callStreakDays,
            totalCallsCompleted = state.totalCallsCompleted,
            onStartCall = onStartCall,
        )
    }

    item(key = "alphabet_lab") {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.Spellcheck, contentDescription = null, modifier = Modifier.size(30.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Alphabet & Phonics Lab (A1.1)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "A–Z, ä/ö/ü/ß, Ich-Laut vs. Ach-Laut, 18-syllable test & 21 words",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Button(
                    onClick = onOpenAlphabetLab,
                    modifier = Modifier
                        .align(Alignment.End)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Open Alphabet Lab")
                }
            }
        }
    }

    item(key = "mastery_lab") {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(30.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Mastery & Fluency Lab (B2–C1)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            "24 false friends, 24 idioms, 8 cheat sheets & 90-day speaking sprint",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Button(
                    onClick = onOpenMasteryLab,
                    modifier = Modifier
                        .align(Alignment.End)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Open Mastery Lab")
                }
            }
        }
    }

    if (state.weakCards.isNotEmpty()) {
        item(key = "weak_words") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text(
                            "Mistakes & Weak-Words Lab",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    Text(
                        "Tap any tricky word you keep missing to hear it again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        state.weakCards.forEach { card ->
                            AssistChip(
                                onClick = { onSpeak(card.frontGerman, TtsSpeed.SLOW) },
                                label = { Text("${card.frontGerman} (${card.lapses})") },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    item(key = "speaking_lab") {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Speaking & Shadowing Lab", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Text(
                    "${shadowDrills.size} CEFR drills",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "drill_all") {
                        FilterChip(
                            selected = selectedDrillLevel == null,
                            onClick = { onSelectDrillLevel(null) },
                            label = { Text("All (${shadowDrills.size})") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                    items(CefrLevel.entries, key = { it.name }) { level ->
                        FilterChip(
                            selected = selectedDrillLevel == level,
                            onClick = { onSelectDrillLevel(level) },
                            label = { Text(level.code) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filteredDrills.size, key = { idx -> filteredDrills[idx].id }) { idx ->
                        val drill = filteredDrills[idx]
                        FilterChip(
                            selected = safeIdx == idx,
                            onClick = { onSelectDrillIndex(idx, drill) },
                            label = { Text("Drill ${idx + 1} · ${drill.level.code}") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        )
                    }
                }

                Text(selectedPhrase.german, style = MaterialTheme.typography.titleLarge)
                Text(selectedPhrase.ipa, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Text("${selectedPhrase.english} · Focus: ${selectedPhrase.focus}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                AudioControlsRow(
                    onPlayNormal = { onSpeak(selectedPhrase.german, state.defaultSpeed) },
                    onPlaySlow = { onSpeak(selectedPhrase.german, TtsSpeed.SLOW) },
                    isPlaying = state.ttsSpeaking,
                )

                val isListening = state.sttState is SttState.Listening
                val activeRms = when {
                    state.isShadowRecording -> state.shadowRms
                    state.sttState is SttState.Listening -> ((state.sttState as SttState.Listening).rmsDb / 10f).coerceIn(0f, 1f)
                    else -> 0f
                }
                LiveWaveformMeter(
                    rmsLevel = activeRms,
                    isRecording = isListening || state.isShadowRecording,
                )

                SpeakingErrors(
                    errors = listOfNotNull((state.sttState as? SttState.Error)?.message, state.recordingError, state.scoreSaveError),
                    micDeniedMessage = micDeniedMessage,
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onRequestSttToggle,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isListening) "Stop" else "Score Speech")
                    }
                    OutlinedButton(
                        onClick = onRequestShadowToggle,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(if (state.isShadowRecording) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isShadowRecording) "Stop rec" else "Shadow Rec")
                    }
                }

                if (state.hasShadowRecording) {
                    OutlinedButton(
                        onClick = onPlayShadowRecording,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Replay your recording")
                    }
                }

                SpeakingScore(state.pronunciationResult)
            }
        }
    }

    item(key = "grammar_checker") {
        Surface(
            onClick = { onOpenRoleplay("free_tutor") },
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.Spellcheck, contentDescription = null, modifier = Modifier.size(28.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Sentence Grammar Checker", style = MaterialTheme.typography.titleMedium)
                    Text("Finds common mistakes with articles, cases, 'weil' clauses & word order, offline.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun LazyListScope.practiceMediaAndStoriesItems(
    state: PracticeUiState,
    selectedScenarioLevel: CefrLevel?,
    filteredScenarios: List<RoleplayScenario>,
    onSelectScenarioLevel: (CefrLevel?) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenRadio: (String) -> Unit,
    onOpenRoleplay: (String) -> Unit,
    onOpenStory: (String) -> Unit,
) {
    if (state.videoLessons.isNotEmpty()) {
        item(key = "video_header") {
            Text("Video Lessons (${state.videoLessons.size})", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        }
        item(key = "video_row") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.videoLessons, key = { it.id }) { video ->
                    val isDone = video.id in state.completedVideoIds
                    Surface(
                        onClick = { onOpenVideo(video.id) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.width(220.dp),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                if (isDone) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Video completed", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                            Text(video.titleGerman, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${video.city} · ${video.cefrLevel.code} · +${video.xpReward} XP",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.radioEpisodes.isNotEmpty()) {
        item(key = "radio_header") {
            Text("DeutschRadio (${state.radioEpisodes.size})", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        }
        item(key = "radio_row") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.radioEpisodes, key = { it.id }) { episode ->
                    val isDone = episode.id in state.completedRadioIds
                    Surface(
                        onClick = { onOpenRadio(episode.id) },
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.width(220.dp),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Radio, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                if (isDone) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Radio completed", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                            Text(episode.titleGerman, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Host: ${episode.hostName} · ${episode.cefrLevel.code} · +${episode.xpReward} XP",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    item(key = "roleplay_header") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Interactive Roleplay Dialogues", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "scenario_all") {
                    FilterChip(
                        selected = selectedScenarioLevel == null,
                        onClick = { onSelectScenarioLevel(null) },
                        label = { Text("All (${state.scenarios.size})") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
                items(CefrLevel.entries, key = { it.name }) { level ->
                    FilterChip(
                        selected = selectedScenarioLevel == level,
                        onClick = { onSelectScenarioLevel(level) },
                        label = { Text(level.code) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }
        }
    }
    items(filteredScenarios, key = { it.id }) { scenario ->
        Surface(
            onClick = { onOpenRoleplay(scenario.id) },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(scenario.titleGerman, style = MaterialTheme.typography.titleSmall)
                    Text("${scenario.title} · ${scenario.cefrLevel.code}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (scenario.id in state.completedRoleplayIds) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = "Roleplay completed",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    item(key = "stories_header") {
        Spacer(Modifier.height(4.dp))
        Text("Reading Stories", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
    }
    items(state.stories, key = { it.id }) { story ->
        val isCompleted = story.id in state.completedStoryIds
        Surface(
            onClick = { onOpenStory(story.id) },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.AutoStories, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(story.titleGerman, style = MaterialTheme.typography.titleSmall)
                    Text("${story.titleEnglish} · +${story.xpReward} XP", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isCompleted) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = "Story completed",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LiveCallsHubCard(
    callStreakDays: Int,
    totalCallsCompleted: Int,
    onStartCall: (personaName: String, topicId: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedCallPersona by rememberSaveable { mutableStateOf(CallPersona.KLARA.name) }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(30.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Live Voice & Video Calls",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        "$callStreakDays-day call streak · $totalCallsCompleted ${if (totalCallsCompleted == 1) "call" else "calls"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Text(
                "Klara lets you listen first and hides the text until you tap it. Bruno shows the German and gives hints. What they remember stays on this phone.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onStartCall(CallPersona.KLARA.name, null) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Call Klara")
                }
                OutlinedButton(
                    onClick = { onStartCall(CallPersona.BRUNO.name, null) },
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Call Bruno")
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = selectedCallPersona == CallPersona.KLARA.name,
                    onClick = { selectedCallPersona = CallPersona.KLARA.name },
                    label = { Text("Topics: Klara") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
                FilterChip(
                    selected = selectedCallPersona == CallPersona.BRUNO.name,
                    onClick = { selectedCallPersona = CallPersona.BRUNO.name },
                    label = { Text("Topics: Bruno") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CallTopicCatalog.topics, key = { it.id }) { topic ->
                    AssistChip(
                        onClick = { onStartCall(selectedCallPersona, topic.id) },
                        label = { Text("${topic.title} (${topic.cefrLevel.code})") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }
        }
    }
}
