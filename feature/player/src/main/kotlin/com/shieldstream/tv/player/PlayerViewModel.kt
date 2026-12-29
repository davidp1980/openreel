package com.shieldstream.tv.player

import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.Texts
import android.media.MediaDrm
import android.util.Log
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import com.shieldstream.tv.domain.CatalogCacheRefresher
import com.shieldstream.tv.domain.LiveDrmLicenseProvider
import com.shieldstream.tv.domain.ResolveState
import com.shieldstream.tv.domain.ResolveStreamUseCase
import com.shieldstream.tv.domain.SelectedContentHolder
import com.shieldstream.tv.domain.SkipSegments
import com.shieldstream.tv.domain.SkipSegmentsRepository
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.domain.SubtitleRepository
import com.shieldstream.tv.domain.WatchProgressRepository
import com.shieldstream.tv.domain.ScrobbleAction
import com.shieldstream.tv.domain.TrackMemoryRepository
import com.shieldstream.tv.domain.TraktRepository
import com.shieldstream.tv.media.AudioEnhancementProcessor
import com.shieldstream.tv.media.AudioFormatInspector
import com.shieldstream.tv.media.AudioOutputSwitch
import com.shieldstream.tv.media.EncodedAudio
import com.shieldstream.tv.media.Media3Factory
import com.shieldstream.tv.media.PlaybackPolicyProvider
import com.shieldstream.tv.media.VideoFormatInspector
import androidx.media3.common.PlaybackException
import com.shieldstream.tv.model.AudioEnhancementMode
import com.shieldstream.tv.model.ExternalSubtitle
import com.shieldstream.tv.model.ExternalSubtitleMemory
import com.shieldstream.tv.model.LiveChannelEntry
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.PlaybackAudioInfo
import com.shieldstream.tv.model.PlaybackBitrate
import com.shieldstream.tv.model.PlaybackFileName
import com.shieldstream.tv.model.PlaybackVideoInfo
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.SourceMemory
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.model.SubtitleAppearance
import com.shieldstream.tv.model.SubtitlePreference
import com.shieldstream.tv.model.VideoBitrateMeter
import com.shieldstream.tv.model.VideoFit
import com.shieldstream.tv.model.WatchProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PlayerUiState {
    data class Resolving(val message: String, val attempt: Int, val total: Int) : PlayerUiState
    data object Playing : PlayerUiState
    data class Error(val message: String) : PlayerUiState
}

sealed interface SkipPromptUiState {
    data object Hidden : SkipPromptUiState
    data class Showing(val label: String, val targetMs: Long) : SkipPromptUiState
}

sealed interface NextUpUiState {
    data object Hidden : NextUpUiState
    data class Showing(val label: String, val secondsLeft: Int?) : NextUpUiState
}

@OptIn(UnstableApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val media3Factory: Media3Factory,
    private val playbackPolicies: PlaybackPolicyProvider,
    private val resolveStreamUseCase: ResolveStreamUseCase,
    private val settings: SettingsRepository,
    profiles: ProfileRepository,
    private val holder: SelectedContentHolder,
    private val watchProgress: WatchProgressRepository,
    private val subtitles: SubtitleRepository,
    private val trakt: TraktRepository,
    private val skipSegmentsRepository: SkipSegmentsRepository,
    private val liveDrmProvider: LiveDrmLicenseProvider,
    private val trackMemory: TrackMemoryRepository,
    private val texts: Texts,
    private val catalogCache: CatalogCacheRefresher,
) : ViewModel() {

    private var catalogRefreshScheduled = false

    // Refresh persisted catalog metadata while the user watches, so browsing never waits on it.
    // The delay keeps the requests clear of the stream's initial buffering.
    private fun scheduleCatalogRefresh() {
        if (catalogRefreshScheduled) return
        catalogRefreshScheduled = true
        viewModelScope.launch {
            delay(CATALOG_REFRESH_DELAY_MS)
            runCatching { catalogCache.refreshStaleItems() }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val _videoInfo = MutableStateFlow<PlaybackVideoInfo?>(null)
    val videoInfo: StateFlow<PlaybackVideoInfo?> = _videoInfo.asStateFlow()

    private val _audioInfo = MutableStateFlow<PlaybackAudioInfo?>(null)
    val audioInfo: StateFlow<PlaybackAudioInfo?> = _audioInfo.asStateFlow()

    private val _uiState = MutableStateFlow<PlayerUiState>(PlayerUiState.Resolving(texts.get(StringsR.string.player_preparing), 1, 1))
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _audioEnhancement = MutableStateFlow(profiles.active.value.audioEnhancement)
    val audioEnhancement: StateFlow<AudioEnhancementMode> = _audioEnhancement.asStateFlow()
    private var activeAudioEnhancement: AudioEnhancementProcessor? = null
    private var activeAudioIsPassthrough: Boolean = false
    private var passthroughNoticeShown: Boolean = false

    private val playbackSnapshot = holder.playback.value
    private var queueSnapshot = playbackSnapshot?.sources.orEmpty()
    private val mediaSnapshot = playbackSnapshot?.media
    val liveChannels: List<LiveChannelEntry> = playbackSnapshot?.liveChannels.orEmpty()
    val isLive: Boolean = playbackSnapshot?.isLive == true || queueSnapshot.any { it.isLive } || liveChannels.isNotEmpty()
    val canZapLiveChannels: Boolean = isLive && liveChannels.size > 1
    private val _liveChannelIndex = MutableStateFlow(
        playbackSnapshot?.liveChannelIndex?.coerceIn(0, (liveChannels.size - 1).coerceAtLeast(0)) ?: 0,
    )
    val liveChannelIndex: StateFlow<Int> = _liveChannelIndex.asStateFlow()
    internal var isWidevineSupported: () -> Boolean = {
        runCatching { MediaDrm.isCryptoSchemeSupported(C.WIDEVINE_UUID) }.getOrDefault(false)
    }
    internal var zapDebounceMs: Long = ZAP_DEBOUNCE_MS
    private val _title = MutableStateFlow(playbackSnapshot?.label.orEmpty())
    val title: StateFlow<String> = _title.asStateFlow()

    private val _fileName = MutableStateFlow<String?>(null)
    val fileName: StateFlow<String?> = _fileName.asStateFlow()

    private var activeBitrateMeter: VideoBitrateMeter? = null

    fun currentBitrateBps(): Long? {
        val videoFormat = _player.value?.videoFormat
        return PlaybackBitrate.resolve(
            measuredBps = activeBitrateMeter?.currentBitrateBps(),
            formatAverageBitrate = videoFormat?.averageBitrate ?: Format.NO_VALUE,
            formatBitrate = videoFormat?.bitrate ?: Format.NO_VALUE,
        )
    }

    val seekThumbnails: StateFlow<Boolean> = combine(
        settings.deviceOptimization,
        settings.maxBufferSeconds,
        settings.seekThumbnails,
    ) { optimization, buffer, thumbnails ->
        playbackPolicies.resolve(optimization, buffer, thumbnails).seekThumbnails
    }.stateIn(viewModelScope, SharingStarted.Eagerly, playbackPolicies.automatic().seekThumbnails)

    private val progressKey: String? = playbackSnapshot?.progressKey

    private var segments: SkipSegments = SkipSegments.NONE
    private var segmentsJob: Job? = null
    private var prefetched = false
    private var nextUpShownAt = -1L
    private val _skipPrompt = MutableStateFlow<SkipPromptUiState>(SkipPromptUiState.Hidden)
    val skipPrompt: StateFlow<SkipPromptUiState> = _skipPrompt.asStateFlow()
    private val nextSnapshot = playbackSnapshot?.next
    val hasNextEpisode: Boolean = nextSnapshot != null
    val nextEpisodeLabel: String? = nextSnapshot?.label
    private val _nextUp = MutableStateFlow<NextUpUiState>(NextUpUiState.Hidden)
    val nextUp: StateFlow<NextUpUiState> = _nextUp.asStateFlow()
    private val _goNext = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val goNext: SharedFlow<Unit> = _goNext.asSharedFlow()
    private val _backToSources = MutableSharedFlow<Unit>(replay = 1)
    val backToSources: SharedFlow<Unit> = _backToSources.asSharedFlow()

    private fun sourceFailed(message: String) {
        if (!isLive && playbackSnapshot?.manualPick == true) {
            Log.i("PlayerVM", "Manual source failed, returning to source list: $message")
            holder.reportPickedSourceFailed(message.lineSequence().lastOrNull { it.isNotBlank() } ?: message)
            _backToSources.tryEmit(Unit)
        } else {
            _uiState.value = PlayerUiState.Error(message)
        }
    }

    val videoFit: StateFlow<VideoFit> = settings.videoFit
        .stateIn(viewModelScope, SharingStarted.Eagerly, VideoFit.FIT)

    fun cycleVideoFit() {
        val next = videoFit.value.next()
        viewModelScope.launch { settings.setVideoFit(next) }
    }

    fun cycleAudioEnhancement() {
        applyAudioEnhancement(_audioEnhancement.value.next(), persist = true)
    }

    private var nextUpDismissed = false
    private var wentNext = false
    private val autoNext: StateFlow<Boolean> = settings.autoNextEpisode.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    private val softwareAudioDecoding: StateFlow<Boolean> =
        settings.softwareAudioDecoding.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val autoSoftwareAudio: StateFlow<Boolean> =
        settings.autoSoftwareAudio.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    private var softwareAudioFallback = false
    private var audioOutput = AudioOutputSwitch()
    private var forcePcmAudio = false
    private var audioSwitchJob: Job? = null

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    fun cyclePlaybackSpeed() {
        val next = PLAYBACK_SPEEDS[(PLAYBACK_SPEEDS.indexOf(_playbackSpeed.value) + 1) % PLAYBACK_SPEEDS.size]
        _playbackSpeed.value = next
        val player = _player.value ?: return
        player.setPlaybackSpeed(next)
        maybeSwitchAudioModeForSpeed(player)
    }

    private fun maybeSwitchAudioModeForSpeed(player: ExoPlayer) {
        val wantsPcm = _playbackSpeed.value != 1f
        if (wantsPcm == forcePcmAudio) return
        val audioMime = player.audioFormat?.sampleMimeType ?: player.currentTracks.groups
            .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
            ?.let { group ->
                (0 until group.length).firstOrNull(group::isTrackSelected)?.let { group.getTrackFormat(it).sampleMimeType }
            }
        if (!EncodedAudio.isPassthroughCapable(audioMime)) return
        if (wantsPcm) _notice.value = texts.get(StringsR.string.player_speed_stereo_notice)
        switchAudioOutput(player, wantsPcm)
    }

    private fun switchAudioOutput(player: ExoPlayer, pcm: Boolean) {
        forcePcmAudio = pcm
        audioOutput.pcmOnly = pcm
        audioSwitchJob?.cancel()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
        audioSwitchJob = viewModelScope.launch {
            delay(AUDIO_SWITCH_GAP_MS)
            if (_player.value !== player) return@launch
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .build()
        }
    }

    private val _sleepTimerFinished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sleepTimerFinished: SharedFlow<Unit> = _sleepTimerFinished.asSharedFlow()

    private val sleepTimerControl = SleepTimerController(viewModelScope) {
        _player.value?.pause()
        _notice.value = texts.get(StringsR.string.player_sleep_timer_paused)
        _sleepTimerFinished.tryEmit(Unit)
    }
    val sleepTimer: StateFlow<SleepTimer> = sleepTimerControl.timer
    val sleepTimerRemainingMinutes: StateFlow<Int?> = sleepTimerControl.remainingMinutes

    fun cycleSleepTimer() = sleepTimerControl.cycle()

    private fun isAudioFailure(error: PlaybackException): Boolean {
        val audioCode = error.errorCode in setOf(
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        )
        val decoderCode = error.errorCode in setOf(
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        )
        val audioRenderer = (error as? ExoPlaybackException)?.let {
            it.type == ExoPlaybackException.TYPE_RENDERER && it.rendererFormat?.sampleMimeType?.startsWith("audio/") == true
        } == true
        return audioCode || (decoderCode && audioRenderer)
    }

    // --- Castellano de verdad ---------------------------------------------------------------------------
    private val spanishOnly = !isLive && profiles.active.value.spanishOnlySources
    private val spanishFirst = !isLive && (profiles.active.value.spanishFirst || spanishOnly)
    private val subtitlePreference = profiles.active.value.subtitlePreference
    private val trackMemoryKey = if (isLive) {
        null
    } else {
        mediaSnapshot?.let { it.imdbId ?: "${it.type.name}:${it.title}" } ?: playbackSnapshot?.label
    }
    private val _subtitleAppearance = MutableStateFlow(profiles.active.value.subtitleAppearance)
    val subtitleAppearance: StateFlow<SubtitleAppearance> = _subtitleAppearance.asStateFlow()
    private val experimentalSubtitleSync = profiles.active.value.experimentalSubtitleSync
    val matchContentFrameRate = profiles.active.value.matchContentFrameRate
    private val frameRateProbe = EarlyFrameRateProbe(media3Factory.dataSourceFactory)
    var earlyFrameRate: Float? = null
        private set

    private var started = false
    private var playbackVisible = true
    private var playerGeneration = 0L
    private var playerCreationJob: Job? = null
    private var resolveJob: Job? = null
    private var switchJob: Job? = null
    private var zapJob: Job? = null
    private var activeLiveChannelKey: String? = liveChannels.getOrNull(_liveChannelIndex.value)?.key
    private var earlyPreparationPending: ExoPlayer? = null
    private var trackSelectionToRestore: TrackSelectionParameters? = null
    private var resolvedUrl: String? = null
    private var playingFileName: String? = null
    private var currentSource: StreamSource? = null
    private var currentSourceId: String? = null
    private var resumePositionMs = 0L

    private var playbackRetries = 0
    private var castellanoAudioChecked = false
    private var rememberedTracksApplied = false
    private var errorSlate = false
    private var lastLinkRenewalMs = 0L
    private var renewedLinkPositionMs: Long? = null

    private var saverJob: Job? = null

    private var sourceFailover = createSourceFailover(queueSnapshot)

    private fun createSourceFailover(queue: List<StreamSource>) = SourceFailoverController(
        queue = queue,
        resolveStreamUseCase = resolveStreamUseCase,
        texts = texts,
        spanishOnly = spanishOnly,
        spanishFirst = spanishFirst,
        originalLanguage = mediaSnapshot?.originalLanguage,
        avoidForeignOnlyAudio = !isLive && playbackSnapshot?.manualPick != true,
    )

    private val subtitleCoordinator = SubtitleCoordinator(
        scope = viewModelScope,
        subtitles = subtitles,
        subtitlePreference = subtitlePreference,
        texts = texts,
        media = { mediaSnapshot },
        playingFileName = { playingFileName },
        sourceUrl = { resolvedUrl },
        player = { _player.value },
        notify = { _notice.value = it },
        referenceReader = Media3EmbeddedReferenceReader(media3Factory.dataSourceFactory),
        experimentalSyncEnabled = experimentalSubtitleSync,
        preferredSubtitle = {
            trackMemoryKey?.let(trackMemory::subtitle)?.takeUnless { it == TrackMemoryRepository.SUBTITLES_OFF }
        },
        subtitlesOff = {
            trackMemoryKey?.let(trackMemory::subtitle) == TrackMemoryRepository.SUBTITLES_OFF
        },
        rememberedExternal = { seriesMemoryKey()?.let(trackMemory::externalSubtitle) },
        speechReader = PlayerSpeechReader(media3Factory.context, media3Factory.dataSourceFactory),
        videoHash = { url -> OpenSubtitlesHash.read(media3Factory.dataSourceFactory, url) },
    )

    private fun seriesMemoryKey(): String? =
        trackMemoryKey?.takeIf { !isLive && mediaSnapshot?.type == MediaType.TV }
    val externalSubs: StateFlow<ExternalSubsState> = subtitleCoordinator.externalSubs
    val activeExternal: StateFlow<ActiveExternalSubtitle?> = subtitleCoordinator.activeExternal
    val subtitleTiming: StateFlow<SubtitleTiming> = subtitleCoordinator.subtitleTiming
    val syncStatus: StateFlow<SyncStatus> = subtitleCoordinator.syncStatus

    init {
        viewModelScope.launch {
            settings.audioEnhancement.collect { mode ->
                applyAudioEnhancement(mode, persist = false)
            }
        }
    }

    private fun applyAudioEnhancement(next: AudioEnhancementMode, persist: Boolean) {
        val previous = _audioEnhancement.value
        if (next == previous) return
        _audioEnhancement.value = next
        passthroughNoticeShown = false
        if (persist) {
            viewModelScope.launch { settings.setAudioEnhancement(next) }
        }
        activeAudioEnhancement?.mode = next

        val current = _player.value
        val url = resolvedUrl
        val toggledOffBoundary = (previous == AudioEnhancementMode.OFF) != (next == AudioEnhancementMode.OFF)
        val activeChannels = _audioInfo.value?.channelCount ?: 2
        if (toggledOffBoundary && (activeAudioIsPassthrough || activeChannels > 2) &&
            current != null && url != null && playbackVisible
        ) {
            resumePositionMs = if (isLive) C.TIME_UNSET else current.currentPosition
            trackSelectionToRestore = current.trackSelectionParameters
            launchPlayer(url, resumePositionMs)
        }
    }

    private fun releasePlayer(player: ExoPlayer) {
        player.playWhenReady = false
        player.release()
    }

    private fun releaseActivePlayer() {
        val current = _player.value
        _player.value = null
        _videoInfo.value = null
        _audioInfo.value = null
        activeBitrateMeter = null
        activeAudioEnhancement = null
        activeAudioIsPassthrough = false
        current?.let(::releasePlayer)
    }

    private fun replaceActivePlayer(next: ExoPlayer) {
        val previous = _player.value
        _player.value = next
        if (previous != null && previous !== next) releasePlayer(previous)
    }

    fun start() {
        if (started) return
        started = true
        trace("player_opened")

        if (isLive) {
            activeLiveChannelKey?.let(holder::setLastLiveChannelKey)
        }
        val queue = queueSnapshot
        if (queue.isEmpty()) {
            _uiState.value = PlayerUiState.Error(texts.get(StringsR.string.player_no_source_selected))
            return
        }
        if (!isLive) loadSegments()
        playFrom(0)
    }

    fun zapLiveChannel(delta: Int) {
        if (!canZapLiveChannels || delta == 0) return
        val size = liveChannels.size
        val next = ((_liveChannelIndex.value + delta) % size + size) % size
        selectLiveChannel(next, immediate = false)
    }

    fun selectLiveChannel(index: Int, immediate: Boolean = true) {
        if (!canZapLiveChannels) return
        val targetIndex = index.coerceIn(0, liveChannels.lastIndex)
        val target = liveChannels[targetIndex]
        _liveChannelIndex.value = targetIndex
        _title.value = target.displayTitle
        holder.setLastLiveChannelKey(target.key)
        zapJob?.cancel()
        if (immediate || zapDebounceMs <= 0L) {
            tuneLiveChannel(target)
        } else {
            zapJob = viewModelScope.launch {
                delay(zapDebounceMs)
                tuneLiveChannel(target)
            }
        }
    }

    private fun tuneLiveChannel(channel: LiveChannelEntry) {
        val currentBusy = _player.value != null || playerCreationJob?.isActive == true || resolveJob?.isActive == true
        if (activeLiveChannelKey == channel.key && currentBusy) return
        switchJob?.cancel()
        switchJob = null
        resolveJob?.cancel()
        resolveJob = null
        playerCreationJob?.cancel()
        playerCreationJob = null
        playerGeneration++
        earlyPreparationPending = null
        releaseActivePlayer()
        activeLiveChannelKey = channel.key
        queueSnapshot = channel.sources
        sourceFailover = createSourceFailover(queueSnapshot)
        currentSource = null
        currentSourceId = null
        resolvedUrl = null
        playingFileName = null
        _fileName.value = null
        errorSlate = false
        trackSelectionToRestore = null
        playbackRetries = 0
        if (queueSnapshot.isEmpty()) {
            _uiState.value = PlayerUiState.Error(texts.get(StringsR.string.player_no_source_selected))
            return
        }
        _uiState.value = PlayerUiState.Resolving(texts.get(StringsR.string.player_live_tuning), 1, 1)
        playFrom(0)
    }

    private fun loadSegments() {
        val m = mediaSnapshot ?: return
        val imdb = m.imdbId ?: return
        val season = m.season ?: return
        val episode = m.episode ?: return
        viewModelScope.launch { segments = skipSegmentsRepository.episode(imdb, season, episode) }
    }

    private fun playFrom(from: Int) {
        resolveJob?.cancel()
        val generation = playerGeneration
        resolveJob = viewModelScope.launch {
            sourceFailover.resolve(from).collect { event ->
                if (generation != playerGeneration) return@collect
                when (event) {
                    is SourceResolutionEvent.Resolving -> {
                        _uiState.value = PlayerUiState.Resolving(event.message, event.attempt, event.total)
                    }
                    is SourceResolutionEvent.Ready -> onSourceReady(event)
                    is SourceResolutionEvent.Fallback -> {
                        _notice.value = event.notice
                        playFrom(event.index)
                    }
                    is SourceResolutionEvent.Error -> sourceFailed(event.message)
                }
            }
        }
    }

    private fun onSourceReady(event: SourceResolutionEvent.Ready) {
        trace("source_resolved", "attempt=${event.index + 1}")
        resolvedUrl = event.url
        errorSlate = false
        subtitleCoordinator.onNewSource()
        val source = event.source
        Log.i("PlayerVM", "Fuente ${event.index + 1}/${queueSnapshot.size}: ${(source.fileName ?: source.title).take(120)}")
        val resolvedFileName = PlaybackFileName.resolve(
            sourceFileName = source.fileName,
            resolvedUrl = event.url,
            sourceTitle = source.title,
            displayTitle = _title.value,
            isLive = isLive,
        )
        playingFileName = resolvedFileName ?: source.fileName ?: source.title
        _fileName.value = resolvedFileName
        currentSource = source
        currentSourceId = source.id
        softwareAudioFallback = false
        if (!isLive && mediaSnapshot?.type == MediaType.TV && !source.id.startsWith("LOCAL:")) {
            trackMemoryKey?.let { trackMemory.saveSource(it, SourceMemory.signature(source)) }
        }
        val renewedPos = renewedLinkPositionMs.also { renewedLinkPositionMs = null }
        if (renewedPos == null) {
            trackSelectionToRestore = null // New source: previous track overrides no longer apply.
        }
        castellanoAudioChecked = false
        if (isLive) {
            launchPlayer(event.url, startPositionMs = C.TIME_UNSET)
            _uiState.value = PlayerUiState.Playing
            return
        }
        val resumeAt = renewedPos ?: savedResumePosition()
        launchPlayer(event.url, startPositionMs = resumeAt)
        if (renewedPos == null && resumeAt > 0) _notice.value = texts.get(StringsR.string.player_resume_from, formatTime(resumeAt))
        if (renewedPos == null && event.index > 0) _notice.value = texts.get(StringsR.string.player_switched_source, describeSource(source))
        _uiState.value = PlayerUiState.Playing
        startProgressSaver()
        startSegmentsWatcher()
    }

    private fun describeSource(source: StreamSource): String = listOfNotNull(
        source.quality.label.takeIf { source.quality != Quality.UNKNOWN },
        source.hdrType.label.takeIf { source.isHdr },
        texts.get(StringsR.string.player_castellano).takeIf { source.advertisesSpanishAudio },
    ).joinToString(" · ").ifBlank { source.title.take(40) }

    fun rememberAudioLanguage(language: String?) {
        val key = trackMemoryKey ?: return
        if (!language.isNullOrBlank()) trackMemory.saveAudio(key, language)
    }

    fun rememberSubtitleLanguage(language: String?) {
        val key = trackMemoryKey ?: return
        if (!language.isNullOrBlank()) {
            trackMemory.saveSubtitle(key, language)
            trackMemory.saveExternalSubtitle(key, null)
        }
    }

    fun rememberSubtitlesOff() {
        trackMemoryKey?.let {
            trackMemory.saveSubtitlesOff(it)
            trackMemory.saveExternalSubtitle(it, null)
        }
    }

    fun clearNotice() {
        _notice.value = null
    }

    // -----------------------------------------------------------------------
    // -----------------------------------------------------------------------

    fun searchExternalSubtitles(language: String) = subtitleCoordinator.search(language)

    fun downloadExternalSubtitle(item: ExternalSubtitle) {
        seriesMemoryKey()?.let { trackMemory.saveExternalSubtitle(it, ExternalSubtitleMemory.signature(item)) }
        subtitleCoordinator.download(item)
    }

    fun resetExternalSubtitles() = subtitleCoordinator.reset()

    fun onManualSubtitleSelection() = subtitleCoordinator.onManualSubtitleSelection()

    fun disableExternalSubtitle() = subtitleCoordinator.disable()

    fun adjustSubtitleOffset(deltaMs: Long) = subtitleCoordinator.adjustOffset(deltaMs)

    fun setSubtitleAppearance(appearance: SubtitleAppearance) {
        val normalized = appearance.normalized()
        _subtitleAppearance.value = normalized
        viewModelScope.launch { settings.setSubtitleAppearance(normalized) }
    }

    fun autoSyncNow() = subtitleCoordinator.autoSyncNow()

    private fun buildMediaItem(
        url: String,
        mimeType: String? = null,
        licenseUrl: String? = null,
    ): MediaItem = MediaItem.Builder()
        .setUri(url)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(_title.value.ifBlank { null }).build())
        .apply {
            if (!mimeType.isNullOrBlank()) setMimeType(mimeType)
            if (!licenseUrl.isNullOrBlank()) {
                setDrmConfiguration(
                    MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                        .setLicenseUri(licenseUrl)
                        .build(),
                )
            }
        }
        .build()

    // -----------------------------------------------------------------------
    // Progreso y ciclo de vida
    // -----------------------------------------------------------------------

    private fun savedResumePosition(): Long {
        if (playbackSnapshot?.fromStart == true) return 0L
        val key = progressKey ?: return 0L
        return watchProgress.get(key)?.takeIf { it.isResumable }?.positionMs ?: 0L
    }

    private fun startSegmentsWatcher() {
        if (segmentsJob?.isActive == true) return
        segmentsJob = viewModelScope.launch {
            while (isActive) {
                delay(500)
                val p = _player.value ?: continue
                val duration = p.duration
                val position = p.currentPosition
                if (duration <= 0) continue
                updateSkipPrompt(position)
                updateNextUp(position, duration)
            }
        }
    }

    private fun updateSkipPrompt(position: Long) {
        val recap = segments.recap
        val intro = segments.intro
        val prompt = when {
            recap != null && position in recap && recap.endMs - position > 2_000 ->
                SkipPromptUiState.Showing(texts.get(StringsR.string.player_skip_recap), recap.endMs)
            intro != null && position in intro && intro.endMs - position > 2_000 ->
                SkipPromptUiState.Showing(texts.get(StringsR.string.player_skip_intro), intro.endMs)
            else -> SkipPromptUiState.Hidden
        }
        if (prompt != _skipPrompt.value) _skipPrompt.value = prompt
    }

    private fun updateNextUp(position: Long, duration: Long) {
        val next = nextSnapshot
        if (next == null || duration <= MIN_EPISODE_MS || wentNext) {
            _nextUp.value = NextUpUiState.Hidden
            return
        }
        val s = segments
        val outro = s.outro?.takeIf { it.startMs < duration && it.startMs >= duration / 2 }
        val post = s.postCredits?.takeIf { it.startMs < duration && it.startMs >= duration / 2 }
        val outroEnd = outro?.endMs?.coerceAtMost(duration)
        val (cardFrom, autoAt) = when {
            post != null -> maxOf(post.endMs.coerceAtMost(duration), outro?.startMs ?: 0L) to duration
            outro != null && duration - outroEnd!! <= AFTER_CREDITS_SLACK_MS ->
                outro.startMs to minOf(outro.startMs + NEXT_UP_COUNTDOWN_MS, duration)
            outro != null -> outro.startMs to duration
            else -> duration - maxOf(duration / 100, NEXT_UP_FALLBACK_MIN_MS) to duration
        }
        if (position < cardFrom) {
            nextUpDismissed = false
            nextUpShownAt = -1L
            _nextUp.value = NextUpUiState.Hidden
            return
        }
        if (nextUpDismissed) {
            _nextUp.value = NextUpUiState.Hidden
            return
        }
        if (nextUpShownAt < 0) nextUpShownAt = position
        val goAt = if (autoAt < duration) minOf(maxOf(autoAt, nextUpShownAt + NEXT_UP_COUNTDOWN_MS), duration) else duration
        if (autoNext.value && goAt < duration && position >= goAt) {
            playNextNow()
            return
        }
        val secondsLeft = if (autoNext.value) ((goAt - position + 999) / 1000).toInt().coerceAtLeast(0) else null
        _nextUp.value = NextUpUiState.Showing(next.label, secondsLeft)
        if (!prefetched) {
            prefetched = true
            holder.prefetchNext(next)
        }
    }

    fun skipSegment() {
        val prompt = _skipPrompt.value as? SkipPromptUiState.Showing ?: return
        _player.value?.seekTo(prompt.targetMs)
        _skipPrompt.value = SkipPromptUiState.Hidden
    }

    private fun preferCastellanoTrack(player: ExoPlayer, tracks: Tracks) {
        if (castellanoAudioChecked || !spanishFirst || isLive) return
        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (audioGroups.isEmpty()) return
        castellanoAudioChecked = true
        if (player.trackSelectionParameters.overrides.keys.any { it.type == C.TRACK_TYPE_AUDIO }) return

        data class Candidate(val group: Tracks.Group, val index: Int, val score: Int, val selected: Boolean)

        val candidates = audioGroups.flatMap { group ->
            (0 until group.length)
                .filter { group.isTrackSupported(it) }
                .mapNotNull { index ->
                    val format = group.getTrackFormat(index)
                    val lang = format.language?.lowercase().orEmpty()
                    val label = format.label?.lowercase().orEmpty()
                    val isSpanish = lang == "es" || lang.startsWith("es-") || lang == "spa" ||
                        CASTELLANO_TRACK_REGEX.containsMatchIn(label) || LATINO_TRACK_REGEX.containsMatchIn(label)
                    if (!isSpanish) return@mapNotNull null
                    val score = when {
                        lang == "es-es" || CASTELLANO_TRACK_REGEX.containsMatchIn(label) -> 3
                        lang in LATINO_LANG_CODES || LATINO_TRACK_REGEX.containsMatchIn(label) -> -3
                        else -> 0
                    }
                    Candidate(group, index, score, group.isTrackSelected(index))
                }
        }
        if (candidates.size < 2) return
        val best = candidates.maxByOrNull { it.score } ?: return
        val current = candidates.firstOrNull { it.selected }
        if (current != null && best.score <= current.score) return
        if (best.score < 0) return

        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(best.group.mediaTrackGroup, best.index))
            .build()
    }

    private fun checkPlayableAudio(player: ExoPlayer, tracks: Tracks): Boolean =
        when (val action = sourceFailover.checkPlayableAudio(player.playbackState, tracks)) {
            SourceFailoverAction.Ignored, SourceFailoverAction.AudioAccepted -> false
            is SourceFailoverAction.Notice -> {
                _notice.value = action.message
                false
            }
            is SourceFailoverAction.FatalError -> {
                player.stop()
                resolvedUrl = null
                sourceFailed(action.message)
                true
            }
            is SourceFailoverAction.SwitchSource -> {
                switchSource(player, action)
                true
            }
        }

    private fun checkSpanishAudio(player: ExoPlayer, tracks: Tracks) {
        when (val action = sourceFailover.checkSpanishAudio(player.playbackState, tracks)) {
            SourceFailoverAction.Ignored -> Unit
            SourceFailoverAction.AudioAccepted -> if (spanishOnly) player.play()
            is SourceFailoverAction.Notice -> _notice.value = action.message
            is SourceFailoverAction.FatalError -> {
                player.stop()
                resolvedUrl = null
                sourceFailed(action.message)
            }
            is SourceFailoverAction.SwitchSource -> switchSource(player, action, savePosition = true)
        }
    }

    private fun checkErrorSlate(player: ExoPlayer): Boolean {
        when (val action = sourceFailover.checkErrorSlate(player.duration) ?: return false) {
            is SourceFailoverAction.SwitchSource -> switchSource(player, action)
            is SourceFailoverAction.FatalError -> {
                errorSlate = true
                player.pause()
                sourceFailed(action.message)
            }
            else -> return false
        }
        return true
    }

    private fun renewLink(player: ExoPlayer) {
        Log.i("PlayerVM", "Debrid link expired; re-resolving current source")
        lastLinkRenewalMs = android.os.SystemClock.elapsedRealtime()
        renewedLinkPositionMs = player.currentPosition
        trackSelectionToRestore = player.trackSelectionParameters
        _notice.value = texts.get(StringsR.string.player_reconnecting)
        switchJob?.cancel()
        switchJob = null
        releaseActivePlayer()
        resolvedUrl = null
        playFrom(sourceFailover.queueIndex)
    }

    private fun switchSource(
        player: ExoPlayer,
        action: SourceFailoverAction.SwitchSource,
        savePosition: Boolean = false,
    ) {
        if (_player.value !== player) return
        val generation = playerGeneration
        action.notice?.let { _notice.value = it }
        player.playWhenReady = false
        switchJob?.cancel()
        switchJob = viewModelScope.launch {
            if (generation != playerGeneration || _player.value !== player) return@launch
            if (savePosition) {
                saveProgress()
                resumePositionMs = player.currentPosition
            }
            if (_player.value === player) {
                _player.value = null
                _videoInfo.value = null
                _audioInfo.value = null
                activeBitrateMeter = null
                activeAudioEnhancement = null
                activeAudioIsPassthrough = false
            }
            releasePlayer(player)
            resolvedUrl = null
            _fileName.value = null
            playFrom(action.index)
        }
    }

    fun playNextNow() {
        val next = nextSnapshot ?: return
        if (wentNext) return
        wentNext = true
        markCurrentFinished()
        scrobble(ScrobbleAction.STOP, fraction = 1f)
        holder.requestNext(next)
        _nextUp.value = NextUpUiState.Hidden
        _goNext.tryEmit(Unit)
    }

    fun dismissNextUp() {
        nextUpDismissed = true
        _nextUp.value = NextUpUiState.Hidden
    }

    private fun startProgressSaver() {
        saverJob?.cancel()
        saverJob = viewModelScope.launch {
            while (isActive) {
                delay(10_000)
                saveProgress()
            }
        }
    }

    private var lastScrobble: ScrobbleAction? = null

    private fun scrobble(action: ScrobbleAction, fraction: Float? = null) {
        if (isLive || errorSlate) return
        val key = progressKey ?: return
        if (action == lastScrobble) return
        val value = fraction ?: _player.value?.let { p ->
            if (p.duration > 0) p.currentPosition.toFloat() / p.duration else null
        } ?: watchProgress.get(key)?.fraction ?: return
        lastScrobble = action
        trakt.scrobble(key, value, action)
    }

    private fun saveProgress() {
        if (isLive || errorSlate) return
        val key = progressKey ?: return
        val p = _player.value ?: return
        val duration = p.duration
        val position = p.currentPosition
        if (duration > 0 && position > 0) watchProgress.save(key, position, duration, currentSourceId)
    }

    /**
     * Playback reached the end (or moved on to the next episode), so the item is watched even when the
     * container reported no usable duration. Falling back to the previous duration (or 1 ms) keeps the saved
     * `fraction` at 1f, which is what [com.shieldstream.tv.model.WatchProgress.isWatched] reads.
     */
    private fun markCurrentFinished() {
        if (isLive) return
        val key = progressKey ?: return
        val known = _player.value?.duration?.takeIf { it > 0 }
            ?: watchProgress.get(key)?.durationMs?.takeIf { it > 1 }
        val duration = known ?: 1L
        watchProgress.save(key, duration, duration, currentSourceId)
    }

    fun onStop() {
        playbackVisible = false
        subtitleCoordinator.onPlaybackStopped()
        zapJob?.cancel()
        zapJob = null
        resolveJob?.cancel()
        resolveJob = null
        switchJob?.cancel()
        switchJob = null
        playerGeneration++
        playerCreationJob?.cancel()
        playerCreationJob = null
        earlyPreparationPending = null
        saveProgress()
        // Pressing Home during credits counts as watched; Trakt rejects PAUSE that close to the end.
        val finished = !isLive && _player.value?.let {
            it.duration > 0 && it.currentPosition.toFloat() / it.duration >= WatchProgress.WATCHED_FRACTION
        } == true
        scrobble(if (finished) ScrobbleAction.STOP else ScrobbleAction.PAUSE)
        _player.value?.let { p ->
            resumePositionMs = p.currentPosition
            trackSelectionToRestore = p.trackSelectionParameters
        }
        releaseActivePlayer()
    }

    fun onStart() {
        playbackVisible = true
        if (!started) return
        if (_player.value != null || playerCreationJob?.isActive == true || resolveJob?.isActive == true) return
        val selectedLive = if (isLive) liveChannels.getOrNull(_liveChannelIndex.value) else null
        if (selectedLive != null && (resolvedUrl == null || activeLiveChannelKey != selectedLive.key)) {
            tuneLiveChannel(selectedLive)
            return
        }
        val url = resolvedUrl ?: return
        launchPlayer(url, if (isLive) C.TIME_UNSET else resumePositionMs)
    }

    fun onEarlyDisplayModeReady(player: ExoPlayer) {
        if (_player.value !== player) return
        if (earlyPreparationPending === player) {
            earlyPreparationPending = null
            player.prepare()
            trace("player_prepared")
        }
        player.playWhenReady = !spanishOnly || sourceFailover.spanishChecked
    }

    private fun launchPlayer(url: String, startPositionMs: Long) {
        if (!playbackVisible) return
        switchJob?.cancel()
        switchJob = null
        playerCreationJob?.cancel()
        val generation = ++playerGeneration
        releaseActivePlayer()
        playerCreationJob = viewModelScope.launch { createAndPlay(url, startPositionMs, generation) }
    }

    private suspend fun createAndPlay(url: String, startPositionMs: Long, generation: Long) {
        val policy = playbackPolicies.resolve(
            settings.deviceOptimization.first(),
            settings.maxBufferSeconds.first(),
            settings.seekThumbnails.first(),
        )
        if (!playbackVisible || generation != playerGeneration) return
        earlyPreparationPending = null
        val drmTokenUrl = currentSource?.drmTokenUrl
        var licenseUrl: String? = null
        if (drmTokenUrl != null) {
            if (!isWidevineSupported()) {
                val fallback = sourceFailover.onSourceOpenError("DRM_UNSUPPORTED", allowAfterPlayed = true)
                if (fallback != null) {
                    resolvedUrl = null
                    playFrom(fallback.index)
                    return
                }
            } else {
                licenseUrl = try {
                    liveDrmProvider.widevineLicenseUrl(drmTokenUrl)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (!playbackVisible || generation != playerGeneration) return
                if (licenseUrl == null) {
                    val fallback = sourceFailover.onSourceOpenError("DRM_TOKEN_UNAVAILABLE", allowAfterPlayed = true)
                    if (fallback != null) {
                        resolvedUrl = null
                        playFrom(fallback.index)
                        return
                    }
                }
            }
        }
        earlyFrameRate = if (matchContentFrameRate && !isLive) frameRateProbe.probe(url) else null
        if (matchContentFrameRate && !isLive) trace("frame_rate_probe_finished", "rate=$earlyFrameRate")
        if (!playbackVisible || generation != playerGeneration) return
        val bitrateMeter = VideoBitrateMeter()
        val audioEnhancement = AudioEnhancementProcessor(_audioEnhancement.value)
        forcePcmAudio = !isLive && _playbackSpeed.value != 1f
        audioSwitchJob?.cancel()
        audioOutput = AudioOutputSwitch(
            pcmOnly = forcePcmAudio,
            preferSoftwareDecoder = softwareAudioDecoding.value || softwareAudioFallback,
        )
        val player = media3Factory.createPlayer(policy, bitrateMeter, audioEnhancement, audioOutput)
        trace("player_created")
        if (matchContentFrameRate) {
            // PlayerScreen coordinates non-seamless Activity and surface display-mode changes.
            player.setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
        }
        if (!playbackVisible || generation != playerGeneration) {
            player.release()
            return
        }
        activeAudioEnhancement = audioEnhancement
        activeAudioIsPassthrough = false
        passthroughNoticeShown = false
        _videoInfo.value = null
        _audioInfo.value = null
        var activeDecoderName: String? = null
        var activeAudioFormat: Format? = null
        val diagnostics = PlaybackDiagnostics()
        fun isActivePlayer(): Boolean = _player.value === player && generation == playerGeneration
        fun updateVideoInfo(format: Format? = player.videoFormat) {
            if (isActivePlayer() && format != null) _videoInfo.value = VideoFormatInspector.inspect(format, activeDecoderName)
        }
        player.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onVideoDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    if (!isActivePlayer()) return
                    activeDecoderName = decoderName
                    updateVideoInfo()
                }

                override fun onVideoInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?,
                ) {
                    if (!isActivePlayer()) return
                    _videoInfo.value = VideoFormatInspector.inspect(format, activeDecoderName)
                }

                override fun onAudioInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?,
                ) {
                    if (!isActivePlayer()) return
                    activeAudioFormat = format
                    _audioInfo.value = AudioFormatInspector.inspect(format)
                }

                override fun onAudioTrackInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    audioTrackConfig: AudioSink.AudioTrackConfig,
                ) {
                    if (!isActivePlayer()) return
                    activeAudioIsPassthrough = !Util.isEncodingLinearPcm(audioTrackConfig.encoding)
                    if (activeAudioIsPassthrough &&
                        _audioEnhancement.value != AudioEnhancementMode.OFF &&
                        !passthroughNoticeShown
                    ) {
                        passthroughNoticeShown = true
                        _notice.value = texts.get(StringsR.string.player_audio_enhancement_passthrough_unavailable)
                    }
                }

                override fun onDroppedVideoFrames(
                    eventTime: AnalyticsListener.EventTime,
                    droppedFrames: Int,
                    elapsedMs: Long,
                ) {
                    if (!isActivePlayer()) return
                    diagnostics.onDroppedFrames(player.currentPosition, droppedFrames, elapsedMs)
                }
            },
        )
        if (!isLive) {
            val preferredAudio = preferredAudioLanguages(
                spanishFirst = spanishFirst,
                originalLanguage = mediaSnapshot?.originalLanguage,
            )
            if (preferredAudio.isNotEmpty()) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setPreferredAudioLanguages(*preferredAudio.toTypedArray())
                    .build()
            }
        }
        // Home/ON_STOP recrea el mismo recurso: conserva selección automática y manual de pistas.
        trackSelectionToRestore?.let { player.trackSelectionParameters = it }
        player.addListener(
            object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    if (isActivePlayer()) trace("first_frame")
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (!isActivePlayer()) return
                    if (playbackState == Player.STATE_BUFFERING) {
                        diagnostics.onBuffering(player.currentPosition)
                    }
                    if (playbackState == Player.STATE_READY) {
                        diagnostics.onReady(player.currentPosition)
                        updateVideoInfo()
                        if (activeAudioFormat == null) {
                            _audioInfo.value = (player.audioFormat ?: selectedAudioFormat(player.currentTracks))
                                ?.let(AudioFormatInspector::inspect)
                        }
                        applyRememberedAudio(player, player.currentTracks)
                        preferCastellanoTrack(player, player.currentTracks)
                        subtitleCoordinator.onPlayerReady(player, player.currentTracks)
                        if (!isLive && checkPlayableAudio(player, player.currentTracks)) return
                        checkSpanishAudio(player, player.currentTracks)
                        if (!isLive && checkErrorSlate(player)) return
                    }
                    if (playbackState == Player.STATE_ENDED && !isLive) {
                        if (errorSlate) return
                        markCurrentFinished()
                        scrobble(ScrobbleAction.STOP, fraction = 1f)
                        if (sleepTimerControl.endsWithEpisode) {
                            sleepTimerControl.finish()
                        } else if (!nextUpDismissed && autoNext.value) {
                            playNextNow()
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (!isActivePlayer()) return
                    Log.w("PlayerVM", "Error de reproducción (${error.errorCodeName})", error)
                    saveProgress()
                    if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                        player.seekToDefaultPosition()
                        player.prepare()
                        player.playWhenReady = true
                        return
                    }
                    val activeUrl = resolvedUrl ?: player.currentMediaItem?.localConfiguration?.uri?.toString()
                    if (autoSoftwareAudio.value && !softwareAudioFallback && !softwareAudioDecoding.value &&
                        activeUrl != null && isAudioFailure(error)
                    ) {
                        softwareAudioFallback = true
                        _notice.value = texts.get(StringsR.string.player_audio_software_fallback)
                        resumePositionMs = if (isLive) C.TIME_UNSET else player.currentPosition
                        trackSelectionToRestore = player.trackSelectionParameters
                        launchPlayer(activeUrl, resumePositionMs)
                        return
                    }
                    val isDrmError = error.errorCode in
                        PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED
                    val sourceError = error.errorCode in
                        PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
                    if (sourceError || isDrmError) {
                        val action = sourceFailover.onSourceOpenError(error.errorCodeName, allowAfterPlayed = isDrmError)
                        if (action != null) {
                            switchSource(player, action)
                            return
                        }
                    }
                    // Debrid links expire after long pauses or backgrounding; re-resolve the same source in place.
                    if (!isLive &&
                        error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
                        sourceFailover.everPlayed &&
                        android.os.SystemClock.elapsedRealtime() - lastLinkRenewalMs > LINK_RENEWAL_GAP_MS
                    ) {
                        renewLink(player)
                        return
                    }
                    if (isLive && isHttp403(error)) {
                        _uiState.value = PlayerUiState.Error(texts.get(StringsR.string.player_live_geo_blocked))
                        return
                    }
                    if (playbackRetries < MAX_PLAYBACK_RETRIES) {
                        playbackRetries++
                        player.prepare()
                        player.playWhenReady = !spanishOnly || sourceFailover.spanishChecked
                    } else {
                        sourceFailed(texts.get(StringsR.string.player_playback_stopped, error.errorCodeName))
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (!isActivePlayer()) return
                    if (isPlaying) {
                        playbackRetries = 0
                        sourceFailover.everPlayed = true
                        scheduleCatalogRefresh()
                    }
                    if (!isPlaying) saveProgress()
                    if (isPlaying) scrobble(ScrobbleAction.START)
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    if (!isActivePlayer()) return
                    if (!playWhenReady) scrobble(ScrobbleAction.PAUSE)
                }

                override fun onTracksChanged(tracks: Tracks) {
                    if (!isActivePlayer()) return
                    val selectedAudio = selectedAudioFormat(tracks)
                    if (selectedAudio == null) {
                        activeAudioFormat = null
                        _audioInfo.value = null
                    } else if (
                        activeAudioFormat == null ||
                        selectedAudio.id != activeAudioFormat?.id ||
                        selectedAudio.sampleMimeType != activeAudioFormat?.sampleMimeType
                    ) {
                        activeAudioFormat = null
                        _audioInfo.value = AudioFormatInspector.inspect(selectedAudio)
                    }
                    subtitleCoordinator.onTracksChanged(player, tracks)
                    applyRememberedAudio(player, tracks)
                    if (!isLive && checkPlayableAudio(player, tracks)) return
                    checkSpanishAudio(player, tracks)
                    if (!isLive && _playbackSpeed.value != 1f) {
                        viewModelScope.launch {
                            if (_player.value === player) maybeSwitchAudioModeForSpeed(player)
                        }
                    }
                }

            },
        )
        rememberedTracksApplied = false
        val mediaItem = buildMediaItem(url, currentSource?.mimeType, licenseUrl)
        if (isLive || startPositionMs == C.TIME_UNSET) {
            player.setMediaItem(mediaItem)
        } else {
            player.setMediaItem(mediaItem, startPositionMs)
        }
        if (!isLive && _playbackSpeed.value != 1f) player.setPlaybackSpeed(_playbackSpeed.value)
        sourceFailover.onPlayerCreated()
        activeBitrateMeter = bitrateMeter
        replaceActivePlayer(player)
        if (earlyFrameRate != null) {
            earlyPreparationPending = player
            player.playWhenReady = false
        } else {
            player.playWhenReady = !spanishOnly
            player.prepare()
            trace("player_prepared")
        }
    }

    private fun selectedAudioFormat(tracks: Tracks): Format? {
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                if (group.isTrackSelected(i)) return group.getTrackFormat(i)
            }
        }
        return null
    }

    private fun applyRememberedAudio(player: ExoPlayer, tracks: Tracks) {
        if (rememberedTracksApplied || isLive) return
        val key = trackMemoryKey ?: return
        val language = trackMemory.audio(key) ?: return
        val match = tracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO }
            .firstNotNullOfOrNull { group ->
                (0 until group.length)
                    .firstOrNull { index ->
                        group.isTrackSupported(index) &&
                            group.getTrackFormat(index).language?.let {
                                it.equals(language, ignoreCase = true) ||
                                    it.startsWith("$language-", ignoreCase = true)
                            } == true
                    }
                    ?.let { group to it }
            } ?: return
        rememberedTracksApplied = true
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(match.first.mediaTrackGroup, match.second))
            .build()
    }

    private fun trace(stage: String, details: String = "") {
        val startedAtNs = playbackSnapshot?.requestedAtNs ?: return
        if (startedAtNs == 0L) return
        val totalMs = (System.nanoTime() - startedAtNs) / 1_000_000
        Log.i(STARTUP_TRACE_TAG, "stage=$stage totalMs=$totalMs" + if (details.isEmpty()) "" else " $details")
    }

    override fun onCleared() {
        playbackVisible = false
        sleepTimerControl.cancel()
        audioSwitchJob?.cancel()
        zapJob?.cancel()
        zapJob = null
        resolveJob?.cancel()
        resolveJob = null
        switchJob?.cancel()
        switchJob = null
        playerGeneration++
        playerCreationJob?.cancel()
        earlyPreparationPending = null
        saveProgress()
        scrobble(ScrobbleAction.STOP)
        releaseActivePlayer()
        super.onCleared()
    }

    private companion object {
        const val STARTUP_TRACE_TAG = "StartupTrace"
        const val NEXT_UP_COUNTDOWN_MS = 10_000L
        const val NEXT_UP_FALLBACK_MIN_MS = 20_000L
        const val AFTER_CREDITS_SLACK_MS = 30_000L
        const val MIN_EPISODE_MS = 5 * 60_000L
        const val CATALOG_REFRESH_DELAY_MS = 30_000L
        const val ZAP_DEBOUNCE_MS = 300L
        const val MAX_PLAYBACK_RETRIES = 2
        const val AUDIO_SWITCH_GAP_MS = 120L
        const val LINK_RENEWAL_GAP_MS = 30_000L
        val PLAYBACK_SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)
        val CASTELLANO_TRACK_REGEX = Regex("""(?i)(\bcastellano\b|\beuropean\b|\bspain\b|\bespa[ñn]a\b|\biberia\b|\bes-es\b)""")
        val LATINO_TRACK_REGEX = Regex("""(?i)(\blatino\b|\blatin\b|\blatam\b|\bm[eé]xico\b|\bes-419\b|\bes-mx\b)""")
        val LATINO_LANG_CODES = setOf("es-419", "es-mx", "es-ar", "es-co", "es-cl", "es-pe", "es-ve", "es-us")
    }

    private fun isHttp403(error: Throwable): Boolean =
        generateSequence<Throwable>(error) { it.cause }.any {
            it is HttpDataSource.InvalidResponseCodeException && it.responseCode == 403
        }

    private fun formatTime(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}

internal fun preferredAudioLanguages(
    spanishFirst: Boolean,
    originalLanguage: String?,
): List<String> {
    val spanish = listOf("es-ES", "es", "spa")
    val orig = originalLanguage?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    val origAliases = orig?.let(::languageAliases).orEmpty()
    val english = listOf("en", "eng")
    return buildList {
        if (spanishFirst) addAll(spanish)
        addAll(origAliases)
        if (orig != "en") addAll(english)
        if (!spanishFirst) addAll(spanish)
    }.distinct()
}
