package com.shieldstream.tv.details

import com.shieldstream.tv.domain.CatalogRepository
import com.shieldstream.tv.domain.EpisodeTarget
import com.shieldstream.tv.domain.EpisodeTrackingRepository
import com.shieldstream.tv.domain.MyListRepository
import com.shieldstream.tv.domain.ITHIL_ALLDEBRID
import com.shieldstream.tv.domain.PrioritizeSourcesUseCase
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.domain.RealDebridRepository
import com.shieldstream.tv.domain.SelectedContentHolder
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.domain.StreamResults
import com.shieldstream.tv.domain.TraktRepository
import com.shieldstream.tv.domain.TraktRatingTarget
import com.shieldstream.tv.domain.WatchProgressRepository
import com.shieldstream.tv.media.DeviceCapabilityDetector
import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.CatalogDetails
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.DeviceCapabilities
import com.shieldstream.tv.model.DeviceOptimization
import com.shieldstream.tv.model.Episode
import com.shieldstream.tv.model.HdrPreference
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.Profile
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.Season
import com.shieldstream.tv.model.SourceExclusions
import com.shieldstream.tv.model.SourceSortConfig
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.model.WatchProgress
import com.shieldstream.tv.strings.Texts
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.rules.TestWatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModelTest {

    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `play after changing season resolves the episode from the new season`() = runTest {
        val item = CatalogItem(
            id = "42",
            imdbId = "tt42",
            type = MediaType.TV,
            title = "Show",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val seasonOne = Episode(1, 1, "Old episode", "", null, 45)
        val seasonTwo = Episode(2, 1, "New episode", "", null, 45)
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(
            item = item,
            seasons = listOf(Season(1, "Season 1", 1), Season(2, "Season 2", 1)),
        )
        coEvery { catalog.getEpisodes(item, 1) } returns listOf(seasonOne)
        coEvery { catalog.getEpisodes(item, 2) } returns listOf(seasonTwo)
        coEvery { catalog.getStreams(item, any()) } answers {
            val episode = secondArg<Episode>()
            flowOf(StreamResults(sources = listOf(source(episode))))
        }
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(catalog, holder)
        testScheduler.advanceUntilIdle()
        viewModel.playEpisode(seasonOne)
        testScheduler.advanceUntilIdle()
        assertEquals(1, holder.playback.value?.media?.season)

        viewModel.selectSeason(2)
        testScheduler.advanceUntilIdle()
        viewModel.play()
        testScheduler.advanceUntilIdle()

        assertEquals(2, holder.playback.value?.media?.season)
        assertEquals(1, holder.playback.value?.media?.episode)
    }

    @Test
    fun `continue autoplay prefetches sources in parallel without losing next episode`() = runTest {
        val item = CatalogItem(
            id = "42",
            imdbId = "tt42",
            type = MediaType.TV,
            title = "Show",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val target = EpisodeTarget(2, 3)
        val episode = Episode(2, 3, "Current", "", null, 45)
        val next = Episode(2, 4, "Next", "", null, 45)
        val detailsResult = CompletableDeferred<CatalogDetails>()
        val episodesResult = CompletableDeferred<List<Episode>>()
        val streamsStarted = CompletableDeferred<Unit>()
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } coAnswers { detailsResult.await() }
        coEvery { catalog.getEpisodes(item, 2) } coAnswers { episodesResult.await() }
        every { catalog.getStreams(item, any()) } answers {
            val requestedEpisode = secondArg<Episode>()
            assertEquals(target.season, requestedEpisode.season)
            assertEquals(target.number, requestedEpisode.number)
            streamsStarted.complete(Unit)
            flow {
                val sources = listOf("a", "b", "c").map { id ->
                    source(episode).copy(id = id, infoHash = "hash-$id")
                }
                emit(StreamResults(sources = sources))
                awaitCancellation()
            }
        }
        val holder = SelectedContentHolder().apply {
            selectItem(item, target, playImmediately = true)
        }

        val viewModel = viewModel(catalog, holder)
        testScheduler.advanceUntilIdle()

        assertTrue(streamsStarted.isCompleted)
        assertEquals(item.title, (viewModel.uiState.value as DetailsUiState.Content).details.item.title)
        assertNull(holder.playback.value)

        episodesResult.complete(listOf(episode, next))
        testScheduler.advanceUntilIdle()
        assertNull(holder.playback.value)

        detailsResult.complete(CatalogDetails(item = item))
        testScheduler.advanceUntilIdle()

        assertEquals(target.season, holder.playback.value?.media?.season)
        assertEquals(target.number, holder.playback.value?.media?.episode)
        assertEquals(next.number, holder.playback.value?.next?.episode)
        verify(exactly = 1) { catalog.getStreams(item, any()) }
    }

    @Test
    fun `continue autoplay reuses the saved movie source and keeps failover alternatives`() = runTest {
        val item = CatalogItem(
            id = "42",
            imdbId = "tt42",
            type = MediaType.MOVIE,
            title = "Movie",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val episode = Episode(1, 1, "", "", null, null)
        val sources = listOf("a", "b", "c").map { id ->
            source(episode).copy(id = "source-$id", infoHash = "hash-$id")
        }
        val key = WatchProgress.movieKey(item.id)
        val saved = WatchProgress(60_000, 3_600_000, 1, sourceId = "source-b")
        val progress = mockk<WatchProgressRepository>(relaxed = true) {
            every { this@mockk.progress } returns MutableStateFlow(mapOf(key to saved))
            every { this@mockk.get(key) } returns saved
        }
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = sources))
        val holder = SelectedContentHolder().apply { selectItem(item, playImmediately = true) }

        viewModel(catalog, holder, progress)
        testScheduler.advanceUntilIdle()

        assertEquals(
            listOf("source-b", "source-a", "source-c"),
            holder.playback.value?.sources?.map { it.id },
        )
    }

    @Test
    fun `continue autoplay reuses the source saved for the target episode`() = runTest {
        val item = CatalogItem(
            id = "42",
            imdbId = "tt42",
            type = MediaType.TV,
            title = "Show",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val episode = Episode(2, 3, "Current", "", null, 45)
        val sources = listOf("a", "b", "c").map { id ->
            source(episode).copy(id = "source-$id", infoHash = "hash-$id")
        }
        val key = WatchProgress.episodeKey(item.id, episode.season, episode.number)
        val saved = WatchProgress(60_000, 2_700_000, 1, sourceId = "source-c")
        val progress = mockk<WatchProgressRepository>(relaxed = true) {
            every { this@mockk.progress } returns MutableStateFlow(mapOf(key to saved))
            every { this@mockk.get(key) } returns saved
        }
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        coEvery { catalog.getEpisodes(item, 2) } returns listOf(episode)
        every { catalog.getStreams(item, any()) } returns flowOf(StreamResults(sources = sources))
        val holder = SelectedContentHolder().apply {
            selectItem(item, EpisodeTarget(2, 3), playImmediately = true)
        }

        viewModel(catalog, holder, progress)
        testScheduler.advanceUntilIdle()

        assertEquals(
            listOf("source-c", "source-a", "source-b"),
            holder.playback.value?.sources?.map { it.id },
        )
    }

    @Test
    fun `manual source selection overrides the previously saved source`() = runTest {
        val item = CatalogItem(
            id = "42",
            imdbId = "tt42",
            type = MediaType.MOVIE,
            title = "Movie",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val episode = Episode(1, 1, "", "", null, null)
        val sources = listOf("a", "b", "c").map { id ->
            source(episode).copy(id = "source-$id", infoHash = "hash-$id")
        }
        val key = WatchProgress.movieKey(item.id)
        val saved = WatchProgress(60_000, 3_600_000, 1, sourceId = "source-b")
        val progress = mockk<WatchProgressRepository>(relaxed = true) {
            every { this@mockk.progress } returns MutableStateFlow(mapOf(key to saved))
            every { this@mockk.get(key) } returns saved
        }
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = sources))
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(catalog, holder, progress)
        testScheduler.advanceUntilIdle()

        viewModel.playSource(sources.first())

        assertEquals("source-a", holder.playback.value?.sources?.first()?.id)
    }

    @Test
    fun `automatic playback excludes configured video audio and size but manual selection can show all`() = runTest {
        val item = CatalogItem(
            id = "42",
            imdbId = "tt42",
            type = MediaType.MOVIE,
            title = "Movie",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val episode = Episode(1, 1, "", "", null, null)
        val allowed = source(episode).copy(id = "allowed", infoHash = "allowed")
        val dolbyVision = source(episode).copy(id = "dolby", infoHash = "dolby", hdrType = HdrType.DOLBY_VISION)
        val uhd = source(episode).copy(id = "uhd", infoHash = "uhd", quality = Quality.UHD_2160)
        val trueHd = source(episode).copy(
            id = "truehd",
            infoHash = "truehd",
            audioCodecs = setOf(AudioCodec.DOLBY_TRUEHD),
        )
        val oversized = source(episode).copy(id = "oversized", infoHash = "oversized", sizeBytes = 1_001)
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        every { catalog.getStreams(item, null) } returns flowOf(
            StreamResults(sources = listOf(allowed, dolbyVision, uhd, trueHd, oversized)),
        )
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(
            catalog,
            holder,
            exclusions = SourceExclusions(
                qualities = setOf(Quality.UHD_2160),
                hdrTypes = setOf(HdrType.DOLBY_VISION),
                audioCodecs = setOf(AudioCodec.DOLBY_TRUEHD),
                maxSizeBytes = 1_000,
            ),
        )
        testScheduler.advanceUntilIdle()

        viewModel.play()
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("allowed"), holder.playback.value?.sources?.map { it.id })
        val ready = (viewModel.uiState.value as DetailsUiState.Content).sources as SourcesState.Ready
        assertEquals(5, ready.sources.size)

        viewModel.playSource(dolbyVision)

        assertEquals("dolby", holder.playback.value?.sources?.first()?.id)
    }

    @Test
    fun `default exclusions skip 3D sources on auto-play while allowing manual pick`() = runTest {
        val item = CatalogItem(
            id = "333",
            imdbId = null,
            type = MediaType.MOVIE,
            title = "Avatar",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2009,
            rating = null,
        )
        val episode = Episode(1, 1, "", "", null, null)
        val threeD = source(episode).copy(
            id = "3d",
            infoHash = "3d",
            title = "Avatar.2009.1080p.3D.HSBS.BluRay",
            sizeBytes = 20_000,
            is3d = true,
        )
        val twoD = source(episode).copy(
            id = "2d",
            infoHash = "2d",
            title = "Avatar.2009.1080p.BluRay",
            sizeBytes = 10_000,
            is3d = false,
        )
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = listOf(threeD, twoD)))
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(catalog, holder)
        testScheduler.advanceUntilIdle()

        viewModel.play()
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("2d"), holder.playback.value?.sources?.map { it.id })

        viewModel.playSource(threeD)
        assertEquals("3d", holder.playback.value?.sources?.first()?.id)
    }

    @Test
    fun `Ithil links stay queued for failover without allowing other uncached resolvers`() = runTest {
        val item = CatalogItem(
            id = "424242",
            imdbId = null,
            type = MediaType.MOVIE,
            title = "Movie",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2001,
            rating = null,
        )
        val sources = listOf("ithil-1", "other", "ithil-2").map { id ->
            source(Episode(1, 1, "", "", null, null)).copy(
                id = id,
                infoHash = id,
                directUrl = null,
                resolveUrl = "https://video.test/$id",
                isCached = false,
                debrid = if (id.startsWith("ithil")) ITHIL_ALLDEBRID else "TorBox",
            )
        }
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = sources))
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(catalog, holder)
        testScheduler.advanceUntilIdle()

        viewModel.play()
        testScheduler.advanceUntilIdle()

        val queuedIds = holder.playback.value?.sources?.map { it.id }.orEmpty()
        assertEquals(2, queuedIds.size)
        assertEquals(setOf("ithil-1", "ithil-2"), queuedIds.toSet())
    }

    @Test
    fun `Trakt ratings load and update show and episode independently`() = runTest {
        val item = CatalogItem(
            id = "42",
            imdbId = "tt42",
            type = MediaType.TV,
            title = "Show",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val episode = Episode(2, 3, "Episode", "", null, 45)
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(
            item = item,
            seasons = listOf(Season(2, "Season 2", 1)),
        )
        coEvery { catalog.getEpisodes(item, 2) } returns listOf(episode)
        every { catalog.getStreams(item, any()) } returns flowOf(StreamResults(sources = emptyList()))
        val showTarget = TraktRatingTarget.Show(item.id)
        val episodeTarget = TraktRatingTarget.Episode(item.id, episode.season, episode.number)
        val trakt = mockk<TraktRepository>()
        every { trakt.isConnected } returns true
        coEvery { trakt.getRating(any()) } coAnswers {
            when (firstArg<TraktRatingTarget>()) {
                showTarget -> 7
                episodeTarget -> 9
                else -> error("Unexpected rating target")
            }
        }
        coEvery { trakt.setRating(showTarget, 8) } returns Unit
        coEvery { trakt.setRating(episodeTarget, null) } throws IllegalStateException("offline")
        val viewModel = viewModel(catalog, SelectedContentHolder().apply { selectItem(item) }, trakt = trakt)
        testScheduler.advanceUntilIdle()

        viewModel.loadRatings()
        testScheduler.advanceUntilIdle()

        var ratings = ((viewModel.uiState.value as DetailsUiState.Content).ratings as TraktRatingsState.Ready)
        assertEquals(7, ratings.overallRating)
        assertEquals(9, ratings.episodeRating)

        viewModel.setRating(showTarget, 8)
        testScheduler.advanceUntilIdle()
        ratings = (viewModel.uiState.value as DetailsUiState.Content).ratings as TraktRatingsState.Ready
        assertEquals(8, ratings.overallRating)
        assertEquals(9, ratings.episodeRating)
        assertNull(ratings.error)

        viewModel.setRating(episodeTarget, null)
        testScheduler.advanceUntilIdle()
        ratings = (viewModel.uiState.value as DetailsUiState.Content).ratings as TraktRatingsState.Ready
        assertEquals(8, ratings.overallRating)
        assertEquals(9, ratings.episodeRating)
        assertTrue(!ratings.saving)
        assertTrue(ratings.error != null)
    }

    @Test
    fun `Trakt ratings report a disconnected profile`() = runTest {
        val item = CatalogItem(
            id = "42",
            imdbId = "tt42",
            type = MediaType.MOVIE,
            title = "Movie",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2020,
            rating = null,
        )
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item)
        every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = emptyList()))
        val trakt = mockk<TraktRepository> { every { isConnected } returns false }
        val viewModel = viewModel(catalog, SelectedContentHolder().apply { selectItem(item) }, trakt = trakt)
        testScheduler.advanceUntilIdle()

        viewModel.loadRatings()
        testScheduler.advanceUntilIdle()

        assertEquals(
            TraktRatingsState.NotConnected,
            (viewModel.uiState.value as DetailsUiState.Content).ratings,
        )
    }

    @Test
    fun `kids age limit blocks playback above the limit and for unrated titles`() = runTest {
        val kids = Profile(id = "kids", name = "Kids", avatar = 0, kids = true, maxAge = 7)
        for (minimumAge in listOf(16, null)) {
            val item = ageMovie()
            val catalog = mockk<CatalogRepository>()
            coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item, minimumAge = minimumAge)
            every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = listOf(source(Episode(1, 1, "", "", null, null)))))
            val holder = SelectedContentHolder().apply { selectItem(item, playImmediately = true) }

            val viewModel = viewModel(catalog, holder, profile = kids)
            testScheduler.advanceUntilIdle()

            val content = viewModel.uiState.value as DetailsUiState.Content
            assertTrue(content.ageBlocked)
            assertNull(holder.playback.value)
            assertEquals(false, content.pendingPlay)
        }
    }

    @Test
    fun `kids age limit allows titles rated within it and adult profiles ignore it`() = runTest {
        val cases = listOf(
            Profile(id = "kids", name = "Kids", avatar = 0, kids = true, maxAge = 7) to 7,
            Profile(id = "adult", name = "Adult", avatar = 0, maxAge = 7) to 18,
        )
        for ((profile, minimumAge) in cases) {
            val item = ageMovie()
            val catalog = mockk<CatalogRepository>()
            coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item, minimumAge = minimumAge)
            every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = listOf(source(Episode(1, 1, "", "", null, null)))))
            val holder = SelectedContentHolder().apply { selectItem(item, playImmediately = true) }

            val viewModel = viewModel(catalog, holder, profile = profile)
            testScheduler.advanceUntilIdle()

            assertEquals(false, (viewModel.uiState.value as DetailsUiState.Content).ageBlocked)
            assertEquals(1, holder.playback.value?.sources?.size)
        }
    }

    @Test
    fun `playSource orders failover queue by similarity when auto switch is enabled`() = runTest {
        val item = ageMovie()
        val picked = source(Episode(1, 1, "", "", null, null)).copy(
            id = "picked",
            infoHash = "picked",
            title = "Movie 2160p DV Castellano",
            quality = Quality.UHD_2160,
            hdrType = HdrType.DOLBY_VISION,
        )
        val similar = source(Episode(1, 1, "", "", null, null)).copy(
            id = "similar",
            infoHash = "similar",
            title = "Movie 2160p HDR10 Castellano",
            quality = Quality.UHD_2160,
            hdrType = HdrType.HDR10,
        )
        val english = source(Episode(1, 1, "", "", null, null)).copy(
            id = "english",
            infoHash = "english",
            title = "Movie 2160p DV English",
            quality = Quality.UHD_2160,
            hdrType = HdrType.DOLBY_VISION,
        )
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = listOf(english, picked, similar)))
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(catalog, holder, switchFromPickedSource = true)
        testScheduler.advanceUntilIdle()

        viewModel.playSource(picked)
        testScheduler.advanceUntilIdle()

        val request = holder.playback.value!!
        assertEquals(false, request.manualPick)
        assertEquals(listOf("picked", "similar", "english"), request.sources.map { it.id })
    }

    @Test
    fun `playSource with auto switch disabled uses manualPick and reopens sources on failure`() = runTest {
        val item = ageMovie()
        val picked = source(Episode(1, 1, "", "", null, null)).copy(id = "picked", infoHash = "picked")
        val other = source(Episode(1, 1, "", "", null, null)).copy(id = "other", infoHash = "other")
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = listOf(picked, other)))
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(catalog, holder, switchFromPickedSource = false)
        testScheduler.advanceUntilIdle()

        viewModel.playSource(picked)
        testScheduler.advanceUntilIdle()

        val request = holder.playback.value!!
        assertEquals(true, request.manualPick)
        assertEquals(listOf("picked"), request.sources.map { it.id })

        holder.reportPickedSourceFailed("404")
        viewModel.onScreenResumed()
        assertEquals(true, viewModel.reopenSources.value)
        viewModel.sourcesReopened()
        assertEquals(false, viewModel.reopenSources.value)
    }

    @Test
    fun `loadSources passes supported audio codecs so incompatible TrueHD ranks below DD+`() = runTest {
        val item = ageMovie()
        val trueHd = source(Episode(1, 1, "", "", null, null)).copy(
            id = "truehd",
            infoHash = "truehd",
            title = "Movie 2160p TrueHD Atmos",
            quality = Quality.UHD_2160,
            sizeBytes = 60_000_000_000L,
            audioCodecs = setOf(AudioCodec.DOLBY_TRUEHD, AudioCodec.DOLBY_ATMOS),
        )
        val ddPlus = source(Episode(1, 1, "", "", null, null)).copy(
            id = "ddp",
            infoHash = "ddp",
            title = "Movie 2160p DDP",
            quality = Quality.UHD_2160,
            sizeBytes = 12_000_000_000L,
            audioCodecs = setOf(AudioCodec.DOLBY_DIGITAL_PLUS),
        )
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(item = item)
        every { catalog.getStreams(item, null) } returns flowOf(StreamResults(sources = listOf(trueHd, ddPlus)))
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(
            catalog = catalog,
            holder = holder,
            supportedAudioCodecs = setOf(AudioCodec.DOLBY_DIGITAL_PLUS, AudioCodec.DOLBY_ATMOS, AudioCodec.AAC),
        )
        testScheduler.advanceUntilIdle()

        val ready = (viewModel.uiState.value as DetailsUiState.Content).sources as SourcesState.Ready
        assertEquals(listOf("ddp", "truehd"), ready.sources.map { it.id })
    }

    private fun ageMovie() = CatalogItem(
        id = "77",
        imdbId = "tt77",
        type = MediaType.MOVIE,
        title = "Movie",
        overview = "",
        posterUrl = null,
        backdropUrl = null,
        year = 2020,
        rating = null,
    )

    private fun viewModel(
        catalog: CatalogRepository,
        holder: SelectedContentHolder,
        watchProgress: WatchProgressRepository? = null,
        exclusions: SourceExclusions = SourceExclusions(),
        trakt: TraktRepository = mockk(relaxed = true),
        profile: Profile = Profile(id = "test", name = "Test", avatar = 0),
        switchFromPickedSource: Boolean = true,
        supportedAudioCodecs: Set<AudioCodec> = emptySet(),
    ): DetailsViewModel =
        DetailsViewModel(
            catalogRepository = catalog,
            realDebridRepository = mockk<RealDebridRepository>(relaxed = true),
            prioritizeSourcesUseCase = PrioritizeSourcesUseCase(),
            deviceCapabilities = mockk<DeviceCapabilityDetector> {
                every { capabilities } returns DeviceCapabilities(
                    model = "test",
                    heapLimitBytes = 512L * 1024 * 1024,
                    hardwareVideoCodecs = emptySet(),
                    supportedHdr = emptySet(),
                    supportedAudioCodecs = supportedAudioCodecs,
                )
            },
            holder = holder,
            watchProgress = watchProgress ?: mockk<WatchProgressRepository>(relaxed = true) {
                every { progress } returns MutableStateFlow(emptyMap())
            },
            settings = mockk<SettingsRepository>(relaxed = true) {
                every { spanishFirst } returns flowOf(false)
                every { spanishOnlySources } returns flowOf(false)
                every { sourceExclusions } returns flowOf(exclusions)
                every { hdrPreference } returns flowOf(HdrPreference.AUTOMATIC)
                every { sourceSortConfig } returns flowOf(SourceSortConfig.DEFAULT)
                every { deviceOptimization } returns flowOf(DeviceOptimization.AUTOMATIC)
                every { this@mockk.switchFromPickedSource } returns flowOf(switchFromPickedSource)
                every { brokenSourceIds } returns flowOf(emptySet())
            },
            trakt = trakt,
            myList = mockk<MyListRepository>(relaxed = true) {
                every { entries } returns MutableStateFlow(emptyList())
                every { contains(any(), any()) } returns false
            },
            tracking = mockk<EpisodeTrackingRepository>(relaxed = true) {
                every { followedShowIds } returns MutableStateFlow(emptySet())
            },
            profiles = mockk<ProfileRepository> { every { active } returns MutableStateFlow(profile) },
            texts = mockk<Texts>(relaxed = true),
            sourceProcessingDispatcher = SourceProcessingDispatcher(mainDispatcher.dispatcher),
            trackMemory = mockk(relaxed = true),
        )

    private fun source(episode: Episode) = StreamSource(
        id = "${episode.season}:${episode.number}",
        title = "Source",
        infoHash = "hash-${episode.season}-${episode.number}",
        fileIdx = null,
        magnet = "",
        quality = Quality.FHD_1080,
        hdrType = HdrType.SDR,
        sizeBytes = 1_000,
        seeders = 1,
        isCached = true,
        directUrl = "https://example.test/${episode.season}/${episode.number}",
    )

    @Test
    fun `shouldWaitForMoreSources waits for pending providers when Spanish is preferred and none arrived yet`() {
        val englishOnly = listOf(
            StreamSource(
                id = "en-1",
                title = "Movie.2023.1080p",
                infoHash = "1".repeat(40),
                fileIdx = null,
                magnet = "",
                quality = Quality.FHD_1080,
                hdrType = HdrType.SDR,
                sizeBytes = 1_000_000_000L,
                seeders = 20,
                isCached = true,
                languages = listOf("EN"),
            ),
            StreamSource(
                id = "en-2",
                title = "Movie.2023.2160p",
                infoHash = "2".repeat(40),
                fileIdx = null,
                magnet = "",
                quality = Quality.UHD_2160,
                hdrType = HdrType.SDR,
                sizeBytes = 2_000_000_000L,
                seeders = 20,
                isCached = true,
                languages = listOf("EN"),
            ),
            StreamSource(
                id = "en-3",
                title = "Movie.2023.720p",
                infoHash = "3".repeat(40),
                fileIdx = null,
                magnet = "",
                quality = Quality.HD_720,
                hdrType = HdrType.SDR,
                sizeBytes = 800_000_000L,
                seeders = 10,
                isCached = true,
                languages = listOf("EN"),
            ),
        )

        assertTrue(
            shouldWaitForMoreSources(
                eligible = englishOnly,
                pending = setOf("Peerflix"),
                preferSpanish = true,
                requireCachedQuota = false,
            ),
        )
        assertTrue(
            shouldWaitForMoreSources(
                eligible = englishOnly,
                pending = setOf("Peerflix"),
                preferSpanish = true,
                requireCachedQuota = true,
            ),
        )
        assertFalse(
            shouldWaitForMoreSources(
                eligible = englishOnly,
                pending = setOf("Peerflix"),
                preferSpanish = false,
                requireCachedQuota = true,
            ),
        )
        assertFalse(
            shouldWaitForMoreSources(
                eligible = englishOnly,
                pending = emptySet(),
                preferSpanish = true,
                requireCachedQuota = true,
            ),
        )
    }

    @Test
    fun `shouldWaitForMoreSources starts immediately on manual play once Spanish source is available`() {
        val spanishSource = StreamSource(
            id = "es-1",
            title = "Pelicula.2023.Castellano.1080p",
            infoHash = "4".repeat(40),
            fileIdx = null,
            magnet = "",
            quality = Quality.FHD_1080,
            hdrType = HdrType.SDR,
            sizeBytes = 2_000_000_000L,
            seeders = 15,
            isCached = true,
            languages = listOf("ES"),
        )

        assertFalse(
            shouldWaitForMoreSources(
                eligible = listOf(spanishSource),
                pending = setOf("Comet"),
                preferSpanish = true,
                requireCachedQuota = false,
            ),
        )
        assertTrue(
            shouldWaitForMoreSources(
                eligible = listOf(spanishSource),
                pending = setOf("Comet"),
                preferSpanish = true,
                requireCachedQuota = true,
            ),
        )
    }

    @Test
    fun `adult profile renders catalog item preview immediately while details load`() = runTest {
        val deferred = CompletableDeferred<CatalogDetails>()
        val item = CatalogItem(
            id = "99",
            imdbId = "tt99",
            type = MediaType.MOVIE,
            title = "Instant Movie",
            overview = "Overview",
            posterUrl = null,
            backdropUrl = null,
            year = 2025,
            rating = null,
        )
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } coAnswers { deferred.await() }
        coEvery { catalog.getStreams(item, null) } returns flowOf(StreamResults(emptyList()))
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(catalog, holder)

        val preview = viewModel.uiState.value as DetailsUiState.Content
        assertTrue(preview.preview)
        assertEquals("Instant Movie", preview.details.item.title)

        deferred.complete(CatalogDetails(item = item, runtimeMinutes = 110))
        testScheduler.advanceUntilIdle()

        val loaded = viewModel.uiState.value as DetailsUiState.Content
        assertFalse(loaded.preview)
        assertEquals(110, loaded.details.runtimeMinutes)
    }

    @Test
    fun `next episode skips unaired future episode and unaired next season`() = runTest {
        val item = CatalogItem(
            id = "50",
            imdbId = "tt50",
            type = MediaType.TV,
            title = "Future Show",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2026,
            rating = null,
        )
        val aired = Episode(1, 1, "Pilot", "", null, 45, airDate = "2020-01-01")
        val unaired = Episode(1, 2, "Unaired", "", null, 45, airDate = "2099-01-01")
        val catalog = mockk<CatalogRepository>()
        coEvery { catalog.getDetails(item) } returns CatalogDetails(
            item = item,
            seasons = listOf(
                Season(1, "Season 1", 2, airDate = "2020-01-01"),
                Season(2, "Season 2", 1, airDate = "2099-06-01"),
            ),
        )
        coEvery { catalog.getEpisodes(item, 1) } returns listOf(aired, unaired)
        coEvery { catalog.getStreams(item, any()) } returns flowOf(StreamResults(listOf(source(aired))))
        val progress = MutableStateFlow<Map<String, WatchProgress>>(emptyMap())
        val watchProgress = mockk<WatchProgressRepository>(relaxed = true) {
            every { this@mockk.progress } returns progress
            every { this@mockk.get(any()) } returns null
        }
        val holder = SelectedContentHolder().apply { selectItem(item) }
        val viewModel = viewModel(catalog, holder, watchProgress = watchProgress)
        testScheduler.advanceUntilIdle()

        viewModel.playEpisode(aired)
        testScheduler.advanceUntilIdle()
        assertNull(holder.playback.value?.next)

        // Marking the aired episode watched must not auto-select the unaired next episode.
        progress.value = mapOf(WatchProgress.episodeKey("50", 1, 1) to WatchProgress(1000L, 1000L, updatedAt = 1L))
        testScheduler.advanceUntilIdle()
        assertEquals(aired, (viewModel.uiState.value as DetailsUiState.Content).selectedEpisode)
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
