package com.shieldstream.tv.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.lifecycle.viewModelScope
import com.shieldstream.tv.domain.CatalogCacheRefresher
import com.shieldstream.tv.domain.LiveDrmLicenseProvider
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.domain.ResolveState
import com.shieldstream.tv.domain.ResolveStreamUseCase
import com.shieldstream.tv.domain.SelectedContentHolder
import com.shieldstream.tv.domain.NextEpisode
import com.shieldstream.tv.domain.ScrobbleAction
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.domain.SkipSegmentsRepository
import com.shieldstream.tv.domain.SubtitleRepository
import com.shieldstream.tv.domain.TrackMemoryRepository
import com.shieldstream.tv.domain.TraktRepository
import com.shieldstream.tv.domain.WatchProgressRepository
import com.shieldstream.tv.media.AudioEnhancementProcessor
import com.shieldstream.tv.media.Media3Factory
import com.shieldstream.tv.media.PlaybackPolicyProvider
import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.AudioEnhancementMode
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.DeviceOptimization
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.PlaybackAudioInfo
import com.shieldstream.tv.model.PlaybackMedia
import com.shieldstream.tv.model.PlaybackPolicy
import com.shieldstream.tv.model.Profile
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.model.SubtitleAppearance
import com.shieldstream.tv.model.SubtitleColor
import com.shieldstream.tv.model.SubtitlePreference
import com.shieldstream.tv.model.VideoBitrateMeter
import com.shieldstream.tv.model.VideoFit
import com.shieldstream.tv.strings.Texts
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.rules.TestWatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `player creation does not finish after lifecycle stops`() = runBlocking {
        val allowSettingsRead = CompletableDeferred<Unit>()
        val players = FakePlayers(Tracks.EMPTY)
        val viewModel = fixture(
            players = players,
            bufferSecondsFlow = flow {
                allowSettingsRead.await()
                emit(40)
            },
            subtitlePreference = SubtitlePreference.OFF,
        ).viewModel
        viewModel.start()
        assertNull(viewModel.player.value)

        viewModel.onStop()
        allowSettingsRead.complete(Unit)
        yield()

        assertNull(viewModel.player.value)
        viewModel.onStop()
    }

    @Test
    fun `embedded subtitle preference is reapplied after player recreation`() = runBlocking {
        val players = FakePlayers(spanishTextTracks())
        val viewModel = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.SPANISH,
        ).viewModel
        viewModel.start()
        yield()
        players.listener(0).onPlaybackStateChanged(Player.STATE_READY)
        assertTrue(players.parameters[0].overrides.isNotEmpty())

        viewModel.onStop()
        viewModel.onStart()
        yield()
        players.listener(1).onPlaybackStateChanged(Player.STATE_READY)

        assertTrue(players.parameters[1].overrides.isNotEmpty())
        viewModel.onStop()
    }

    @Test
    fun `stopping playback saves the selected source with watch progress`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(players, flowOf(40), SubtitlePreference.OFF)
        fixture.viewModel.start()
        yield()
        every { players.player(0).duration } returns 120_000L
        every { players.player(0).currentPosition } returns 45_000L

        fixture.viewModel.onStop()

        verify(exactly = 1) {
            fixture.watchProgress.save("movie:1", 45_000L, 120_000L, "source")
        }
    }

    @Test
    fun `reaching the end marks the item watched even without a reported duration`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(players, flowOf(40), SubtitlePreference.OFF)
        fixture.viewModel.start()
        yield()

        players.listener(0).onPlaybackStateChanged(Player.STATE_ENDED)

        verify(exactly = 1) { fixture.watchProgress.save("movie:1", 1L, 1L, "source") }
    }

    @Test
    fun `reaching the end marks the item watched with the known duration`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(players, flowOf(40), SubtitlePreference.OFF)
        fixture.viewModel.start()
        yield()
        every { players.player(0).duration } returns 120_000L

        players.listener(0).onPlaybackStateChanged(Player.STATE_ENDED)

        verify(exactly = 1) { fixture.watchProgress.save("movie:1", 120_000L, 120_000L, "source") }
    }

    @Test
    fun `credits prompt appears without autoplay or automatic advancement`() = runTest {
        val next = NextEpisode("1", 1, 2, "S1:E2")
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
            nextEpisode = next,
            autoNext = false,
        )
        fixture.viewModel.start()
        yield()
        every { players.player(0).duration } returns 600_000L
        every { players.player(0).currentPosition } returns 590_000L

        advanceTimeBy(650)
        runCurrent()

        val prompt = fixture.viewModel.nextUp.value as? NextUpUiState.Showing
        assertNotNull(prompt)
        assertEquals(next.label, prompt?.label)
        assertNull(prompt?.secondsLeft)
        assertNull(fixture.holder.consumeNextRequest())
        fixture.viewModel.onStop()
        fixture.viewModel.viewModelScope.cancel()
    }

    @Test
    fun `manual next episode works when autoplay is disabled`() = runBlocking {
        val next = NextEpisode("1", 1, 2, "S1:E2")
        val fixture = fixture(
            players = FakePlayers(Tracks.EMPTY),
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
            nextEpisode = next,
            autoNext = false,
        )

        assertTrue(fixture.viewModel.hasNextEpisode)
        fixture.viewModel.playNextNow()

        assertEquals(next, fixture.holder.consumeNextRequest())
        verify(exactly = 1) { fixture.watchProgress.save("movie:1", 1L, 1L, null) }
    }

    @Test
    fun `subtitle appearance updates immediately and persists normalized values`() = runBlocking {
        val fixture = fixture(FakePlayers(Tracks.EMPTY), flowOf(40), SubtitlePreference.OFF)
        val requested = SubtitleAppearance(
            sizePercent = 999,
            verticalPositionPercent = -5,
            textColor = SubtitleColor.YELLOW,
        )
        val expected = requested.normalized()

        fixture.viewModel.setSubtitleAppearance(requested)

        assertEquals(expected, fixture.viewModel.subtitleAppearance.value)
        coVerify(exactly = 1) { fixture.settings.setSubtitleAppearance(expected) }
    }

    @Test
    fun `cycleVideoFit advances through fit zoom stretch and persists`() = runBlocking {
        val fitFlow = MutableStateFlow(VideoFit.FIT)
        val fixture = fixture(
            FakePlayers(Tracks.EMPTY),
            flowOf(40),
            SubtitlePreference.OFF,
            videoFitFlow = fitFlow,
        )

        assertEquals(VideoFit.FIT, fixture.viewModel.videoFit.value)
        fixture.viewModel.cycleVideoFit()
        yield()
        coVerify { fixture.settings.setVideoFit(VideoFit.ZOOM) }
    }

    @Test
    fun `manual pick failure reports error and emits backToSources instead of Error state`() = runBlocking {
        val fixture = fixture(
            FakePlayers(Tracks.EMPTY),
            flowOf(40),
            SubtitlePreference.OFF,
            manualPick = true,
            resolveState = ResolveState.Failed("Stream broken"),
        )

        fixture.viewModel.start()
        yield()

        assertEquals("Stream broken", fixture.holder.consumePickedSourceFailure())
        fixture.viewModel.backToSources.first()
        assertEquals(true, fixture.viewModel.uiState.value !is PlayerUiState.Error)
    }

    @Test
    fun `remembered audio language is saved and applied on ready`() = runBlocking {
        val trackMemory = mockk<TrackMemoryRepository>(relaxed = true)
        every { trackMemory.audio("tt1") } returns "en"
        val enFormat = Format.Builder().setId("a-en").setLanguage("en").setSampleMimeType(MimeTypes.AUDIO_AAC).build()
        val esFormat = Format.Builder().setId("a-es").setLanguage("es").setSampleMimeType(MimeTypes.AUDIO_AAC).build()
        val esGroup = Tracks.Group(
            TrackGroup("audio-es", esFormat),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(true),
        )
        val enGroup = Tracks.Group(
            TrackGroup("audio-en", enFormat),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(false),
        )
        val players = FakePlayers(Tracks(listOf(esGroup, enGroup)))
        val fixture = fixture(players, flowOf(40), SubtitlePreference.OFF, trackMemory = trackMemory)

        fixture.viewModel.rememberAudioLanguage("es")
        fixture.viewModel.rememberSubtitleLanguage("en")
        fixture.viewModel.rememberSubtitlesOff()
        verify { trackMemory.saveAudio("tt1", "es") }
        verify { trackMemory.saveSubtitle("tt1", "en") }
        verify { trackMemory.saveSubtitlesOff("tt1") }

        fixture.viewModel.start()
        yield()
        players.listener(0).onPlaybackStateChanged(Player.STATE_READY)

        val override = players.parameters[0].overrides[enGroup.mediaTrackGroup]
        assertEquals(listOf(0), override?.trackIndices)
        fixture.viewModel.onStop()
        fixture.viewModel.viewModelScope.cancel()
    }

    @Test
    fun `fileName is resolved from source fileName or fallback URL`() = runBlocking {
        val fromSource = fixture(
            players = FakePlayers(Tracks.EMPTY),
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
            sourceFileName = "Folder/Movie.2026.2160p.mkv",
            resolveState = ResolveState.Ready("https://cdn.example/stream.mp4"),
        )
        fromSource.viewModel.start()
        yield()
        assertEquals("Movie.2026.2160p.mkv", fromSource.viewModel.fileName.value)
        fromSource.viewModel.onStop()
        fromSource.viewModel.viewModelScope.cancel()

        val fromUrl = fixture(
            players = FakePlayers(Tracks.EMPTY),
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
            sourceFileName = null,
            resolveState = ResolveState.Ready("https://cdn.example/Movie.2026.HDR10%2B.mkv?token=1"),
        )
        fromUrl.viewModel.start()
        yield()
        assertEquals("Movie.2026.HDR10+.mkv", fromUrl.viewModel.fileName.value)
        fromUrl.viewModel.onStop()
        fromUrl.viewModel.viewModelScope.cancel()
    }

    @Test
    fun `currentBitrateBps falls back to format bitrate and prefers measured samples`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(players, flowOf(40), SubtitlePreference.OFF)
        fixture.viewModel.start()
        yield()

        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H265)
            .setAverageBitrate(8_500_000)
            .build()
        every { players.player(0).videoFormat } returns format

        // Before enough samples are recorded, falls back to Format.averageBitrate
        assertEquals(8_500_000L, fixture.viewModel.currentBitrateBps())

        // Once VideoBitrateMeter has >= 10 samples across >= 0.8s, measured bitrate wins
        val meter = fixture.bitrateMeters.single()!!
        for (i in 0 until 25) {
            meter.recordSample(i * 40_000L, 100_000) // 25 fps * 100 KB = 20 Mbps
        }
        val measured = fixture.viewModel.currentBitrateBps()!!
        assertTrue("Expected ~20 Mbps, got $measured", kotlin.math.abs(measured - 20_000_000L) < 500_000L)

        fixture.viewModel.onStop()
        fixture.viewModel.viewModelScope.cancel()
    }

    private fun fixture(
        players: FakePlayers,
        bufferSecondsFlow: Flow<Int>,
        subtitlePreference: SubtitlePreference,
        nextEpisode: NextEpisode? = null,
        autoNext: Boolean = true,
        manualPick: Boolean = false,
        resolveState: ResolveState = ResolveState.Ready("https://example.test/video"),
        videoFitFlow: Flow<VideoFit> = flowOf(VideoFit.FIT),
        trackMemory: TrackMemoryRepository = mockk(relaxed = true),
        sourceFileName: String? = null,
        initialAudioEnhancement: AudioEnhancementMode = AudioEnhancementMode.OFF,
    ): Fixture {
        val policy = PlaybackPolicy.automatic(512L * 1024 * 1024)
        val bitrateMeters = mutableListOf<VideoBitrateMeter?>()
        val audioProcessors = mutableListOf<AudioEnhancementProcessor?>()
        val media3Factory = mockk<Media3Factory>()
        every { media3Factory.createPlayer(any(), any(), any(), any()) } answers {
            bitrateMeters += secondArg<VideoBitrateMeter?>()
            audioProcessors += thirdArg<AudioEnhancementProcessor?>()
            players.create()
        }
        every { media3Factory.dataSourceFactory } returns mockk()
        every { media3Factory.context } returns mockk(relaxed = true)
        val playbackPolicies = mockk<PlaybackPolicyProvider> {
            every { automatic() } returns policy
            every { resolve(any(), any(), any()) } returns policy
        }
        val resolve = mockk<ResolveStreamUseCase>()
        every { resolve.invoke(any<StreamSource>()) } returns flowOf(resolveState)
        val settings = mockk<SettingsRepository>(relaxed = true) {
            every { deviceOptimization } returns flowOf(DeviceOptimization.CUSTOM)
            every { this@mockk.maxBufferSeconds } returns bufferSecondsFlow
            every { seekThumbnails } returns flowOf(false)
            every { autoNextEpisode } returns flowOf(autoNext)
            every { audioEnhancement } returns flowOf(initialAudioEnhancement)
            every { videoFit } returns videoFitFlow
        }
        val profile = Profile(
            id = "test",
            name = "Test",
            avatar = 0,
            spanishFirst = false,
            spanishOnlySources = false,
            subtitlePreference = subtitlePreference,
            matchContentFrameRate = false,
            audioEnhancement = initialAudioEnhancement,
        )
        val profiles = mockk<ProfileRepository> {
            every { active } returns MutableStateFlow(profile)
        }
        val item = CatalogItem(
            id = "1",
            imdbId = "tt1",
            type = MediaType.MOVIE,
            title = "Movie",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val holder = SelectedContentHolder().apply {
            selectItem(item)
            playQueue(
                sources = listOf(source(sourceFileName)),
                label = "Movie",
                progressKey = "movie:1",
                media = PlaybackMedia(MediaType.MOVIE, "tt1", "Movie", "Movie", 2020),
                next = nextEpisode,
                manualPick = manualPick,
            )
        }
        val watchProgress = mockk<WatchProgressRepository>(relaxed = true)
        val trakt = mockk<TraktRepository>(relaxed = true)
        return Fixture(
            settings = settings,
            watchProgress = watchProgress,
            trakt = trakt,
            holder = holder,
            bitrateMeters = bitrateMeters,
            audioProcessors = audioProcessors,
            viewModel = PlayerViewModel(
                media3Factory = media3Factory,
                playbackPolicies = playbackPolicies,
                resolveStreamUseCase = resolve,
                settings = settings,
                profiles = profiles,
                holder = holder,
                watchProgress = watchProgress,
                subtitles = mockk<SubtitleRepository>(relaxed = true),
                trakt = trakt,
                skipSegmentsRepository = mockk<SkipSegmentsRepository>(relaxed = true),
                liveDrmProvider = LiveDrmLicenseProvider { null },
                trackMemory = trackMemory,
                texts = mockk<Texts>(relaxed = true),
                catalogCache = mockk<CatalogCacheRefresher>(relaxed = true),
            ),
        )
    }

    private fun source(fileName: String? = null) = StreamSource(
        id = "source",
        title = "Source",
        infoHash = "hash",
        fileIdx = null,
        magnet = "",
        quality = Quality.FHD_1080,
        hdrType = HdrType.SDR,
        sizeBytes = 1_000,
        seeders = 1,
        isCached = true,
        directUrl = "https://example.test/video",
        fileName = fileName,
    )

    @Test
    fun `audioInfo updates on input format change and resets on stop`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val viewModel = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
        ).viewModel
        viewModel.start()
        yield()

        val format = Format.Builder()
            .setId("a1")
            .setSampleMimeType(MimeTypes.AUDIO_E_AC3_JOC)
            .setChannelCount(6)
            .build()
        players.analyticsListener(0).onAudioInputFormatChanged(mockk(relaxed = true), format, null)

        assertEquals(
            PlaybackAudioInfo(codec = AudioCodec.DOLBY_DIGITAL_PLUS, isAtmos = true, channelCount = 6),
            viewModel.audioInfo.value,
        )

        viewModel.onStop()
        assertNull(viewModel.audioInfo.value)
    }

    @Test
    fun `audioInfo updates on audio track switch and preserves richer active format on subtitle change`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val viewModel = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
        ).viewModel
        viewModel.start()
        yield()

        val activeDtsFormat = Format.Builder()
            .setId("a1")
            .setSampleMimeType(MimeTypes.AUDIO_DTS_HD)
            .setChannelCount(8)
            .build()
        players.analyticsListener(0).onAudioInputFormatChanged(mockk(relaxed = true), activeDtsFormat, null)

        // Subtitle-only track change where audio track keeps same id and mime type.
        val trackGroupSameAudio = Format.Builder()
            .setId("a1")
            .setSampleMimeType(MimeTypes.AUDIO_DTS_HD)
            .setChannelCount(6)
            .build()
        players.listener(0).onTracksChanged(audioTracks(trackGroupSameAudio, selected = true))
        assertEquals(
            PlaybackAudioInfo(codec = AudioCodec.DTS_HD, isAtmos = false, channelCount = 8),
            viewModel.audioInfo.value,
        )

        // Switching to a different audio track updates audioInfo immediately.
        val newAudioTrack = Format.Builder()
            .setId("a2")
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setChannelCount(2)
            .build()
        players.listener(0).onTracksChanged(audioTracks(newAudioTrack, selected = true))
        assertEquals(
            PlaybackAudioInfo(codec = AudioCodec.AAC, isAtmos = false, channelCount = 2),
            viewModel.audioInfo.value,
        )

        viewModel.onStop()
    }

    @Test
    fun `cycleAudioEnhancement cycles modes persists setting and updates processor live`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
        )
        val viewModel = fixture.viewModel
        viewModel.start()
        yield()
        assertEquals(1, players.count)

        viewModel.cycleAudioEnhancement()
        yield()
        assertEquals(AudioEnhancementMode.DIALOGUE, viewModel.audioEnhancement.value)
        coVerify { fixture.settings.setAudioEnhancement(AudioEnhancementMode.DIALOGUE) }
        assertEquals(AudioEnhancementMode.DIALOGUE, fixture.audioProcessors.single()?.mode)

        // Stereo live transition DIALOGUE -> NIGHT updates processor without recreating player.
        viewModel.cycleAudioEnhancement()
        yield()
        assertEquals(AudioEnhancementMode.NIGHT, viewModel.audioEnhancement.value)
        coVerify { fixture.settings.setAudioEnhancement(AudioEnhancementMode.NIGHT) }
        assertEquals(AudioEnhancementMode.NIGHT, fixture.audioProcessors.single()?.mode)
        assertEquals(1, players.count)

        viewModel.cycleAudioEnhancement()
        yield()
        assertEquals(AudioEnhancementMode.OFF, viewModel.audioEnhancement.value)
        coVerify { fixture.settings.setAudioEnhancement(AudioEnhancementMode.OFF) }
        assertEquals(1, players.count)

        viewModel.onStop()
    }

    @Test
    fun `passthrough-only audio track shows notice when enhancement is active`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
            initialAudioEnhancement = AudioEnhancementMode.DIALOGUE,
        )
        val viewModel = fixture.viewModel
        viewModel.start()
        yield()

        players.analyticsListener(0).onAudioTrackInitialized(
            mockk(relaxed = true),
            AudioSink.AudioTrackConfig(C.ENCODING_DTS, 48_000, 6, false, false, 0),
        )

        assertNotNull(viewModel.notice.value)
        viewModel.onStop()
    }

    @Test
    fun `onStop sends Trakt STOP when stopped during credits`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
        )
        val viewModel = fixture.viewModel
        viewModel.start()
        yield()
        every { players.player(0).duration } returns 1_000_000L
        every { players.player(0).currentPosition } returns 950_000L

        viewModel.onStop()

        verify { fixture.trakt.scrobble("movie:1", 0.95f, ScrobbleAction.STOP) }
    }

    @Test
    fun `onStop sends Trakt PAUSE before credits threshold`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val fixture = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
        )
        val viewModel = fixture.viewModel
        viewModel.start()
        yield()
        every { players.player(0).duration } returns 1_000_000L
        every { players.player(0).currentPosition } returns 500_000L

        viewModel.onStop()

        verify { fixture.trakt.scrobble("movie:1", 0.5f, ScrobbleAction.PAUSE) }
    }

    @Test
    fun `error slate on last source does not save progress or scrobble on STATE_ENDED`() = runBlocking {
        val players = FakePlayers(Tracks.EMPTY)
        val resolve = mockk<ResolveStreamUseCase>()
        val slateSource = StreamSource(
            id = "slate",
            title = "Movie.2020.2160p",
            infoHash = "1".repeat(40),
            fileIdx = null,
            magnet = "",
            quality = Quality.UHD_2160,
            hdrType = HdrType.SDR,
            sizeBytes = 4_000_000_000L,
            seeders = 10,
            resolveUrl = "https://resolve.test/slate",
        )
        every { resolve.invoke(any()) } returns flowOf(ResolveState.Ready("https://example.test/slate.mp4"))
        val fixture = fixture(
            players = players,
            bufferSecondsFlow = flowOf(40),
            subtitlePreference = SubtitlePreference.OFF,
        )
        fixture.holder.playQueue(
            sources = listOf(slateSource),
            label = "Movie",
            progressKey = "movie:1",
            media = PlaybackMedia(MediaType.MOVIE, "tt1", "Movie", "Movie", 2020),
        )
        val vm = PlayerViewModel(
            media3Factory = mockk<Media3Factory>(relaxed = true) {
                every { createPlayer(any(), any(), any(), any()) } answers { players.create() }
            },
            playbackPolicies = mockk<PlaybackPolicyProvider> {
                every { resolve(any(), any(), any()) } returns PlaybackPolicy(15, 40, 2_500, 3_000, 16 * 1024 * 1024, 0, false)
                every { automatic() } returns PlaybackPolicy(15, 40, 2_500, 3_000, 16 * 1024 * 1024, 0, false)
            },
            resolveStreamUseCase = resolve,
            settings = fixture.settings,
            profiles = mockk<ProfileRepository> {
                every { active } returns MutableStateFlow(Profile("test", "Test", 0, subtitlePreference = SubtitlePreference.OFF))
            },
            holder = fixture.holder,
            watchProgress = fixture.watchProgress,
            subtitles = mockk<SubtitleRepository>(relaxed = true),
            trakt = fixture.trakt,
            skipSegmentsRepository = mockk<SkipSegmentsRepository>(relaxed = true),
            liveDrmProvider = LiveDrmLicenseProvider { null },
            trackMemory = mockk<TrackMemoryRepository>(relaxed = true),
            texts = mockk<Texts>(relaxed = true),
            catalogCache = mockk<CatalogCacheRefresher>(relaxed = true),
        )
        vm.start()
        yield()
        every { players.player(0).duration } returns 10_000L
        every { players.player(0).currentPosition } returns 10_000L

        players.listener(0).onPlaybackStateChanged(Player.STATE_READY)
        players.listener(0).onPlaybackStateChanged(Player.STATE_ENDED)
        vm.onStop()

        assertTrue(vm.uiState.value is PlayerUiState.Error)
        verify(exactly = 0) { fixture.watchProgress.save(any(), any(), any(), any()) }
        verify(exactly = 0) { fixture.trakt.scrobble(any(), any(), any()) }
    }

    private fun audioTracks(format: Format, selected: Boolean): Tracks {
        val group = Tracks.Group(
            TrackGroup("audio", format),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(selected),
        )
        return Tracks(listOf(group))
    }

    private fun spanishTextTracks(): Tracks {
        val format = Format.Builder()
            .setId("spanish-subtitles")
            .setLanguage("es")
            .setSampleMimeType(MimeTypes.APPLICATION_SUBRIP)
            .build()
        val group = Tracks.Group(
            TrackGroup("subtitles", format),
            false,
            intArrayOf(C.FORMAT_HANDLED),
            booleanArrayOf(false),
        )
        return Tracks(listOf(group))
    }

    private data class Fixture(
        val viewModel: PlayerViewModel,
        val settings: SettingsRepository,
        val watchProgress: WatchProgressRepository,
        val trakt: TraktRepository,
        val holder: SelectedContentHolder,
        val bitrateMeters: List<VideoBitrateMeter?>,
        val audioProcessors: List<AudioEnhancementProcessor?>,
    )

    private class FakePlayers(private val tracks: Tracks) {
        val parameters = mutableListOf<TrackSelectionParameters>()
        private val listeners = mutableListOf<Player.Listener?>()
        private val analyticsListeners = mutableListOf<AnalyticsListener?>()
        private val instances = mutableListOf<ExoPlayer>()
        val count: Int get() = instances.size

        fun create(): ExoPlayer {
            val player = mockk<ExoPlayer>(relaxed = true)
            instances += player
            var selection = TrackSelectionParameters.DEFAULT
            parameters += selection
            listeners += null
            analyticsListeners += null
            val index = parameters.lastIndex
            val listener = slot<Player.Listener>()
            val analyticsListener = slot<AnalyticsListener>()
            every { player.trackSelectionParameters } answers { selection }
            every { player.trackSelectionParameters = any() } answers {
                selection = firstArg()
                parameters[index] = selection
            }
            every { player.currentTracks } returns tracks
            every { player.playbackState } returns Player.STATE_READY
            every { player.duration } returns C.TIME_UNSET
            every { player.currentPosition } returns 0L
            every { player.addListener(capture(listener)) } answers {
                listeners[index] = listener.captured
            }
            every { player.addAnalyticsListener(capture(analyticsListener)) } answers {
                analyticsListeners[index] = analyticsListener.captured
            }
            return player
        }

        fun listener(index: Int): Player.Listener {
            assertNotNull(listeners[index])
            return listeners[index]!!
        }

        fun analyticsListener(index: Int): AnalyticsListener {
            assertNotNull(analyticsListeners[index])
            return analyticsListeners[index]!!
        }

        fun player(index: Int): ExoPlayer = instances[index]
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule : TestWatcher() {
    val dispatcher = UnconfinedTestDispatcher()

    override fun apply(base: Statement, description: Description): Statement =
        object : Statement() {
            override fun evaluate() {
                Dispatchers.setMain(dispatcher)
                try {
                    base.evaluate()
                } finally {
                    Dispatchers.resetMain()
                }
            }
        }
}
