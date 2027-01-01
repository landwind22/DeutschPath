package com.deutschpath.app.ui.video

import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.ui.compose.ContentFrame
import com.deutschpath.app.ui.common.CompletedView
import com.deutschpath.app.ui.common.ContentNotFound
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.app.ui.common.ErrorMessage
import com.deutschpath.app.ui.common.FinishBar
import com.deutschpath.app.ui.common.GoalLine
import com.deutschpath.app.ui.common.KEY_EARNED_XP
import com.deutschpath.app.ui.common.KeepPlayingButton
import com.deutschpath.app.ui.common.PinnedBar
import com.deutschpath.app.ui.common.QuizOptions
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.common.WatchedSeconds
import com.deutschpath.app.ui.common.WayThrough
import com.deutschpath.core.domain.repository.CurriculumRepository
import com.deutschpath.core.domain.repository.FeedbackSound
import com.deutschpath.core.domain.repository.FeedbackSoundPlayer
import com.deutschpath.core.domain.repository.ProgressRepository
import com.deutschpath.core.domain.repository.SpeechSynthesizerEngine
import com.deutschpath.core.domain.repository.UserPreferencesRepository
import com.deutschpath.core.domain.repository.currentOrDefault
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.model.TtsState
import com.deutschpath.core.model.VideoCheckpoint
import com.deutschpath.core.model.VideoLesson
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VideoLessonUiState(
    val video: VideoLesson? = null,
    val isMissing: Boolean = false,
    val isCompleted: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 12_000L,
    val isPlaying: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val narrationEnabled: Boolean = true,
    val showTranslations: Boolean = true,
    val activeCheckpointIndex: Int? = null,
    val playerError: String? = null,
    val audioError: String? = null,
    val saveError: String? = null,
    val earnedXp: Int? = null,
    val hapticsEnabled: Boolean = false,
    /** Null until a part of the clip was watched in this visit. */
    val secondsLeft: Int? = null,
    val isWatched: Boolean = false,
    /** From the first time in this visit that the phone could not play the clip. */
    val hasClipFailed: Boolean = false,
)

@HiltViewModel
class VideoLessonViewModel @Inject constructor(
    private val curriculumRepository: CurriculumRepository,
    private val progressRepository: ProgressRepository,
    private val ttsEngine: SpeechSynthesizerEngine,
    private val preferencesRepository: UserPreferencesRepository,
    private val feedbackSoundPlayer: FeedbackSoundPlayer,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val _video = MutableStateFlow<VideoLesson?>(null)
    val video: StateFlow<VideoLesson?> = _video.asStateFlow()

    private val _isCompleted = MutableStateFlow(false)
    val isCompleted: StateFlow<Boolean> = _isCompleted.asStateFlow()

    private val _isMissing = MutableStateFlow(false)
    val isMissing: StateFlow<Boolean> = _isMissing.asStateFlow()

    private val _saveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = _saveError.asStateFlow()

    val earnedXp: StateFlow<Int?> = savedState.getStateFlow(KEY_EARNED_XP, null)

    private val _hapticsEnabled = MutableStateFlow(false)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    val ttsState: StateFlow<TtsState> = ttsEngine.state

    private var loadJob: Job? = null
    private var isCompleting = false
    private var soundsEnabled = false

    fun load(videoId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val preferences = preferencesRepository.currentOrDefault()
            soundsEnabled = preferences.soundEffectsEnabled
            _hapticsEnabled.value = preferences.hapticsEnabled
            combine(
                curriculumRepository.observeVideoLesson(videoId),
                progressRepository.observeCompletedVideoIds(),
            ) { lesson, doneIds ->
                lesson to (videoId in doneIds)
            }.catch { e ->
                Log.w("DeutschPath", "Video $videoId failed to load", e)
                _isMissing.value = _video.value == null
            }.collect { (lesson, done) ->
                _video.value = lesson
                _isMissing.value = lesson == null
                _isCompleted.value = done
            }
        }
    }

    fun speak(text: String, speedMultiplier: Float) {
        val speed = when {
            speedMultiplier <= 0.8f -> TtsSpeed.SLOW
            speedMultiplier >= 1.15f -> TtsSpeed.FAST
            else -> TtsSpeed.NORMAL
        }
        ttsEngine.speak(text, speed)
    }

    fun stopAudio() {
        ttsEngine.stop()
    }

    fun playAnswerSound(isCorrect: Boolean) {
        if (soundsEnabled) feedbackSoundPlayer.play(if (isCorrect) FeedbackSound.CORRECT else FeedbackSound.INCORRECT)
    }

    fun completeVideo() {
        val current = _video.value ?: return
        if (isCompleting) return
        isCompleting = true
        _saveError.value = null
        viewModelScope.launch {
            try {
                // Leaving the screen must not throw away a video the learner has already finished.
                savedState[KEY_EARNED_XP] = withContext(NonCancellable) {
                    progressRepository.recordVideoCompletion(
                        videoId = current.id,
                        xpEarned = current.xpReward,
                        epochDay = LocalDate.now().toEpochDay(),
                    )
                }
                // Not on the next screen, when the learner has left meanwhile.
                if (isActive && soundsEnabled) feedbackSoundPlayer.play(FeedbackSound.LESSON_COMPLETE)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("DeutschPath", "Video completion was not saved", e)
                isCompleting = false
                _saveError.value = "Could not save this video. $STORAGE_HINT"
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoLessonRoute(
    videoId: String,
    onBack: () -> Unit,
    viewModel: VideoLessonViewModel = hiltViewModel(),
) {
    LaunchedEffect(videoId) { viewModel.load(videoId) }
    val video by viewModel.video.collectAsStateWithLifecycle()
    val isCompleted by viewModel.isCompleted.collectAsStateWithLifecycle()
    val isMissing by viewModel.isMissing.collectAsStateWithLifecycle()
    val saveError by viewModel.saveError.collectAsStateWithLifecycle()
    val earnedXp by viewModel.earnedXp.collectAsStateWithLifecycle()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var positionMs by rememberSaveable(videoId) { mutableLongStateOf(0L) }
    var durationMs by rememberSaveable(videoId) { mutableLongStateOf(12_000L) }
    var isPlaying by remember { mutableStateOf(false) }
    var playbackSpeed by rememberSaveable(videoId) { mutableFloatStateOf(1.0f) }
    var narrationEnabled by rememberSaveable(videoId) { mutableStateOf(true) }
    var showTranslations by rememberSaveable(videoId) { mutableStateOf(true) }
    var activeCheckpointIndex by rememberSaveable(videoId) { mutableStateOf<Int?>(null) }
    var answeredCheckpoints by rememberSaveable(
        videoId,
        stateSaver = listSaver<Set<Int>, Int>(
            save = { it.toList() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(emptySet()) }
    var lastNarratedCueIdx by remember { mutableIntStateOf(-1) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var watched by rememberSaveable(videoId, stateSaver = WatchedSeconds.Saver) { mutableStateOf(WatchedSeconds()) }
    var isWatched by rememberSaveable(videoId) { mutableStateOf(false) }
    var hasClipFailed by rememberSaveable(videoId) { mutableStateOf(false) }

    // Some phones fail on a clip in their hardware decoder. Android's own software decoder can still play it.
    var softwareDecoding by rememberSaveable { mutableStateOf(false) }
    // Saved, because a rotation also needs a new player.
    var playsAfterSwitch by rememberSaveable { mutableStateOf(false) }
    val exoPlayer = remember(context, softwareDecoding) {
        val renderers = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector(if (softwareDecoding) MediaCodecSelector.PREFER_SOFTWARE else MediaCodecSelector.DEFAULT)
        ExoPlayer.Builder(context, renderers)
            // Movie content ducks under the spoken narration. Speech content would pause for it.
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    fun playedTo(ms: Long) {
        positionMs = ms
        watched = watched.playedTo(ms)
        if (watched.secondsLeft(durationMs) == 0) isWatched = true
    }

    fun jumpTo(ms: Long) {
        // What ran since the last look at the clip still counts. What the jump leaves out does not.
        playedTo(exoPlayer.currentPosition.coerceAtLeast(0L))
        watched = watched.jumpedTo(ms)
        positionMs = ms
        exoPlayer.seekTo(ms)
    }

    fun startClip() {
        if (exoPlayer.playbackState == Player.STATE_IDLE) {
            playerError = null
            exoPlayer.prepare()
        }
        // The player takes the audio focus, which would cut a tapped line off with an error. Read it again in sync.
        viewModel.stopAudio()
        lastNarratedCueIdx = -1
        exoPlayer.play()
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) viewModel.stopAudio()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                    playedTo(durationMs)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isPlaying = false
                if (error.errorCode in DecoderErrors && !softwareDecoding) {
                    playsAfterSwitch = exoPlayer.playWhenReady
                    softwareDecoding = true
                } else {
                    Log.w("DeutschPath", "Video could not play: ${error.errorCodeName}", error)
                    playerError = "This clip could not play on your phone. Tap a line below to hear it."
                    hasClipFailed = true
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, activity, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                playsAfterSwitch = activity?.isChangingConfigurations == true &&
                    exoPlayer.playWhenReady && exoPlayer.playbackState != Player.STATE_ENDED
                exoPlayer.pause()
                viewModel.stopAudio()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(video?.assetVideoFile, exoPlayer) {
        val currentVideo = video ?: return@LaunchedEffect
        durationMs = (currentVideo.durationSeconds * 1000L).coerceAtLeast(1_000L)
        playerError = null
        lastNarratedCueIdx = -1
        val uri = "asset:///videos/${currentVideo.assetVideoFile}"
        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.playWhenReady = playsAfterSwitch
        playsAfterSwitch = false
        exoPlayer.prepare()
        if (positionMs > 0L) {
            exoPlayer.seekTo(positionMs)
        }
    }

    LaunchedEffect(playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(isPlaying, video?.id, activeCheckpointIndex) {
        val currentVideo = video ?: return@LaunchedEffect
        while (isActive && isPlaying && activeCheckpointIndex == null) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            playedTo(pos)
            val nextCheckpointIdx = currentVideo.checkpoints.indices.firstOrNull { idx ->
                idx !in answeredCheckpoints && pos >= currentVideo.checkpoints[idx].triggerMs
            } ?: -1
            if (nextCheckpointIdx >= 0) {
                exoPlayer.pause()
                activeCheckpointIndex = nextCheckpointIdx
                break
            }
            val cueIdx = activeCueIndexFor(currentVideo, pos)
            if (narrationEnabled && cueIdx >= 0 && cueIdx != lastNarratedCueIdx) {
                lastNarratedCueIdx = cueIdx
                viewModel.speak(currentVideo.cues[cueIdx].german, playbackSpeed)
            }
            delay(200L)
        }
    }

    // The clip can be started again while the video is being saved.
    LaunchedEffect(earnedXp, exoPlayer) {
        if (earnedXp == null) return@LaunchedEffect
        exoPlayer.pause()
        viewModel.stopAudio()
    }

    VideoLessonScreen(
        state = VideoLessonUiState(
            video = video,
            isMissing = isMissing,
            isCompleted = isCompleted,
            positionMs = positionMs,
            durationMs = durationMs,
            isPlaying = isPlaying,
            playbackSpeed = playbackSpeed,
            narrationEnabled = narrationEnabled,
            showTranslations = showTranslations,
            activeCheckpointIndex = activeCheckpointIndex,
            playerError = playerError,
            audioError = (ttsState as? TtsState.Error)?.message,
            saveError = saveError,
            earnedXp = earnedXp,
            hapticsEnabled = hapticsEnabled,
            secondsLeft = watched.secondsLeft(durationMs).takeIf { watched.seen.isNotEmpty() },
            isWatched = isWatched,
            hasClipFailed = hasClipFailed,
        ),
        videoSurface = {
            ContentFrame(
                player = exoPlayer,
                modifier = Modifier.fillMaxSize(),
            )
        },
        onBack = onBack,
        onTogglePlay = {
            if (activeCheckpointIndex != null) return@VideoLessonScreen
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
                viewModel.stopAudio()
            } else {
                if (exoPlayer.playbackState == Player.STATE_ENDED) jumpTo(0L)
                startClip()
            }
        },
        onRestart = {
            answeredCheckpoints = emptySet()
            activeCheckpointIndex = null
            jumpTo(0L)
            startClip()
        },
        onSelectSpeed = { playbackSpeed = it },
        onToggleNarration = {
            narrationEnabled = !narrationEnabled
            if (!narrationEnabled) viewModel.stopAudio()
        },
        onToggleTranslations = { showTranslations = !showTranslations },
        onTapCue = { cueIndex, german, startMs ->
            lastNarratedCueIdx = cueIndex
            jumpTo(startMs)
            viewModel.speak(german, playbackSpeed)
        },
        onAnswerCheckpoint = { idx ->
            answeredCheckpoints = answeredCheckpoints + idx
        },
        onResumeAfterCheckpoint = {
            activeCheckpointIndex = null
            viewModel.stopAudio()
            exoPlayer.play()
        },
        onComplete = {
            exoPlayer.pause()
            viewModel.stopAudio()
            viewModel.completeVideo()
        },
        onAnswer = viewModel::playAnswerSound,
        onKeepWatching = {
            playedTo(exoPlayer.currentPosition.coerceAtLeast(0L))
            val missing = watched.firstMissing()
            if (!isWatched && !(exoPlayer.isPlaying && watched.isRunningThrough(missing))) {
                jumpTo(missing * 1000L)
                startClip()
            }
        },
    )
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoLessonScreen(
    state: VideoLessonUiState,
    videoSurface: @Composable () -> Unit,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onRestart: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleNarration: () -> Unit,
    onToggleTranslations: () -> Unit,
    onTapCue: (cueIndex: Int, german: String, startMs: Long) -> Unit,
    onAnswerCheckpoint: (Int) -> Unit,
    onResumeAfterCheckpoint: () -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier,
    onAnswer: (isCorrect: Boolean) -> Unit = {},
    onKeepWatching: () -> Unit = {},
) {
    val video = state.video
    val activeCueIndex = video?.let { activeCueIndexFor(it, state.positionMs) } ?: -1
    var pickedCheckpointOption by rememberSaveable(state.activeCheckpointIndex) { mutableStateOf<Int?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.activeCheckpointIndex) {
        if (state.activeCheckpointIndex != null) listState.animateScrollToItem(ITEMS_ABOVE_CHECKPOINT)
    }

    val xp = if (state.isCompleted) ProgressRepository.REPLAY_MEDIA_XP else video?.xpReward ?: 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            video?.titleGerman ?: "Video Lesson",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() },
                        )
                        video?.let {
                            Text(
                                "${it.city} · ${it.cefrLevel.code}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onToggleNarration,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            if (state.narrationEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                            contentDescription = if (state.narrationEnabled) "Mute narration" else "Enable narration",
                        )
                    }
                    IconButton(
                        onClick = onToggleTranslations,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Translate,
                            contentDescription = if (state.showTranslations) "Hide translations" else "Show translations",
                        )
                    }
                },
            )
        },
        bottomBar = {
            val isOpen = video != null && state.earnedXp == null
            PinnedBar(hasAction = isOpen && state.isWatched) {
                if (isOpen) {
                    FinishBar(
                        isReady = state.isWatched,
                        announcement = "Watched. You can finish now.",
                        xp = xp,
                        saveError = state.saveError,
                        hapticsEnabled = state.hapticsEnabled,
                        onFinish = onComplete,
                    )
                }
                ErrorBar(state.audioError)
            }
        },
        modifier = modifier,
    ) { padding ->
        if (state.isMissing) {
            ContentNotFound("This video could not be opened.", onBack = onBack, modifier = Modifier.padding(padding))
            return@Scaffold
        }
        if (video == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text("Loading video lesson...", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }
        state.earnedXp?.let {
            CompletedView(it, state.hapticsEnabled, onDone = onBack, modifier = Modifier.padding(padding))
            return@Scaffold
        }

        val checkpointIdx = state.activeCheckpointIndex
        val activeCheckpoint: VideoCheckpoint? = checkpointIdx?.let { video.checkpoints.getOrNull(it) }
        fun scrollToCheckpoint() {
            scope.launch { listState.animateScrollToItem(ITEMS_ABOVE_CHECKPOINT) }
        }
        val progressFraction = (state.positionMs.toFloat() / state.durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                // On a phone held sideways the full width would push half the picture and the controls off the screen.
                val maxPictureHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * 0.4f }
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .heightIn(max = maxPictureHeight)
                            .aspectRatio(16f / 9f)
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    ) {
                        videoSurface()
                    }
                }
                ErrorMessage(state.playerError)
                if (state.hasClipFailed && !state.isWatched) {
                    WayThrough(
                        text = "Read the lines, then finish without the clip.",
                        label = "Finish without the clip",
                        saveError = state.saveError,
                        onFinish = onComplete,
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveProgressBar(
                        progress = progressFraction,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GoalLine(
                        text = when {
                            state.isWatched -> "Watched"
                            state.secondsLeft == null -> "Watch to the end to earn $xp XP"
                            else -> "${formatMs(state.secondsLeft * 1000L)} left to watch"
                        },
                        isReached = state.isWatched,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${formatMs(state.positionMs)} / ${formatMs(state.durationMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { if (activeCheckpoint != null) scrollToCheckpoint() else onTogglePlay() },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Icon(
                                    if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (state.isPlaying) "Pause" else "Play")
                            }
                            OutlinedButton(
                                onClick = onRestart,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Icon(Icons.Rounded.Replay, contentDescription = "Restart video")
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.75f to "0.75x", 1.0f to "1.0x", 1.25f to "1.25x").forEach { (speed, label) ->
                            FilterChip(
                                selected = state.playbackSpeed == speed,
                                onClick = { onSelectSpeed(speed) },
                                label = { Text(label) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            )
                        }
                    }
                }
            }

            if (checkpointIdx != null && activeCheckpoint != null) {
                item(key = "checkpoint_$checkpointIdx") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Checkpoint Quiz",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(activeCheckpoint.question, style = MaterialTheme.typography.bodyLarge)
                            QuizOptions(
                                options = activeCheckpoint.options,
                                correctIndex = activeCheckpoint.correctIndex,
                                explanation = activeCheckpoint.explanation,
                                pickedIndex = pickedCheckpointOption,
                                hapticsEnabled = state.hapticsEnabled,
                                onPick = {
                                    pickedCheckpointOption = it
                                    onAnswerCheckpoint(checkpointIdx)
                                },
                                onAnswer = onAnswer,
                            )
                            if (pickedCheckpointOption != null) {
                                Button(
                                    onClick = {
                                        scope.launch { listState.animateScrollToItem(0) }
                                        onResumeAfterCheckpoint()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("Resume video")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    "Interactive Subtitles (tap any line to hear & jump)",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
            }

            itemsIndexed(video.cues, key = { idx, cue -> "${idx}_${cue.startMs}" }) { idx, cue ->
                val isActive = idx == activeCueIndex
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        width = if (isActive) 2.dp else 1.dp,
                        color = if (isActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTapCue(idx, cue.german, cue.startMs) }
                        .semantics { if (isActive) stateDescription = "Current line" },
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ) {
                                Text(
                                    "${cue.speaker} · ${formatMs(cue.startMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Hear ${cue.speaker}",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(cue.german, style = MaterialTheme.typography.bodyLarge, fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal)
                        if (cue.ipa.isNotBlank()) {
                            Text(cue.ipa, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (state.showTranslations) {
                            Text(cue.english, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        cue.keyVocabNote?.let { note ->
                            Text("Key vocab: $note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }

            if (!state.isWatched) {
                item {
                    Spacer(Modifier.height(4.dp))
                    KeepPlayingButton("Keep watching") {
                        if (activeCheckpoint != null) {
                            scrollToCheckpoint()
                        } else {
                            scope.launch { listState.animateScrollToItem(0) }
                            onKeepWatching()
                        }
                    }
                }
            }
        }
    }
}

/** The picture and the controls. */
private const val ITEMS_ABOVE_CHECKPOINT = 2

private val DecoderErrors =
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED..PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}

private fun activeCueIndexFor(video: VideoLesson, positionMs: Long): Int =
    video.cues.indexOfFirst { cue ->
        val isLast = cue === video.cues.lastOrNull()
        if (isLast) positionMs in cue.startMs..cue.endMs else positionMs in cue.startMs until cue.endMs
    }
