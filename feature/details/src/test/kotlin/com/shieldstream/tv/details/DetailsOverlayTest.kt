package com.shieldstream.tv.details

import com.shieldstream.tv.model.CatalogDetails
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.Episode
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.model.WatchProgress
import com.shieldstream.tv.ui.component.formatImdbVotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class DetailsOverlayTest {

    @Test
    fun `back dismisses actions then sources then Details`() {
        assertEquals(DetailsBackAction.DISMISS_ACTIONS, detailsBackAction(actionsOpen = true, panelOpen = true))
        assertEquals(DetailsBackAction.DISMISS_SOURCES, detailsBackAction(actionsOpen = false, panelOpen = true))
        assertEquals(DetailsBackAction.EXIT_DETAILS, detailsBackAction(actionsOpen = false, panelOpen = false))
    }

    @Test
    fun `back priority dismisses rating, actions, episode menu, overview, sources, then exits`() {
        assertEquals(
            DetailsBackAction.DISMISS_RATING,
            detailsBackAction(
                actionsOpen = true,
                panelOpen = true,
                ratingOpen = true,
                episodeMenuOpen = true,
                overviewOpen = true,
            ),
        )
        assertEquals(
            DetailsBackAction.DISMISS_ACTIONS,
            detailsBackAction(
                actionsOpen = true,
                panelOpen = true,
                ratingOpen = false,
                episodeMenuOpen = true,
                overviewOpen = true,
            ),
        )
        assertEquals(
            DetailsBackAction.DISMISS_EPISODE_MENU,
            detailsBackAction(
                actionsOpen = false,
                panelOpen = true,
                ratingOpen = false,
                episodeMenuOpen = true,
                overviewOpen = true,
            ),
        )
        assertEquals(
            DetailsBackAction.DISMISS_OVERVIEW,
            detailsBackAction(
                actionsOpen = false,
                panelOpen = true,
                ratingOpen = false,
                episodeMenuOpen = false,
                overviewOpen = true,
            ),
        )
    }

    @Test
    fun `sources and actions stay mutually exclusive`() {
        assertTrue(detailsSourcesVisible(panelOpen = true, actionsOpen = false))
        assertFalse(detailsSourcesVisible(panelOpen = true, actionsOpen = true))
        assertFalse(detailsSourcesVisible(panelOpen = false, actionsOpen = true))
    }

    @Test
    fun `more is hidden while playback is pending`() {
        assertTrue(detailsMoreVisible(pendingPlay = false))
        assertFalse(detailsMoreVisible(pendingPlay = true))
    }

    @Test
    fun `cast and related titles are hidden for kids profiles`() {
        assertFalse(detailsDiscoveryVisible(kidsProfile = true))
        assertTrue(detailsDiscoveryVisible(kidsProfile = false))
    }

    @Test
    fun `source languages are capped at three codes`() {
        assertEquals("", compactLanguages(emptyList()))
        assertEquals("EN", compactLanguages(listOf("EN")))
        assertEquals("EN/ES/FR", compactLanguages(listOf("EN", "ES", "FR")))
        assertEquals("EN/RU/IT +4", compactLanguages(listOf("EN", "RU", "IT", "LAT", "FR", "DE", "HI")))
    }

    @Test
    fun `release dates are shown only for future episodes`() {
        assertEquals("2026-11-13", upcomingEpisodeDate("2026-11-13", today = "2026-11-06"))
        assertEquals(null, upcomingEpisodeDate("2026-11-06", today = "2026-11-06"))
        assertEquals(null, upcomingEpisodeDate("2026-11-05", today = "2026-11-06"))
        assertEquals(null, upcomingEpisodeDate(null, today = "2026-11-06"))
        assertEquals(null, upcomingEpisodeDate("", today = "2026-11-06"))
    }

    @Test
    fun `the selected episode can be marked watched without playing it`() {
        assertEquals(
            EpisodeWatchedAction(Episode(1, 2, "Second", "", null, 45), watched = false),
            episodeWatchedAction(seriesContent(selectedEpisode = Episode(1, 2, "Second", "", null, 45))),
        )
        assertEquals(
            EpisodeWatchedAction(Episode(1, 2, "Second", "", null, 45), watched = true),
            episodeWatchedAction(
                seriesContent(selectedEpisode = Episode(1, 2, "Second", "", null, 45), watchedEpisodes = setOf(1 to 2)),
            ),
        )
    }

    @Test
    fun `episode action is unavailable before an episode is selected`() {
        assertNull(episodeWatchedAction(seriesContent(selectedEpisode = null)))
        assertNull(episodeWatchedAction(movieContent()))
    }

    @Test
    fun `episode watched state is independent from the rest of the season`() {
        val content = seriesContent(
            selectedEpisode = Episode(1, 1, "First", "", null, 45),
            watchedEpisodes = setOf(1 to 1),
        )
        assertTrue(episodeWatchedAction(content)?.watched == true)
        assertFalse(seasonAllWatched(content))
    }

    @Test
    fun `the long press modal toggles the episode it was opened on`() {
        val first = Episode(1, 1, "First", "", null, 45)
        val second = Episode(1, 2, "Second", "", null, 45)
        val content = seriesContent(selectedEpisode = first, watchedEpisodes = setOf(1 to 2))

        // The modal acts on the card that was held, not on the episode selected for playback.
        assertTrue(episodeMenuTogglesToWatched(content, first))
        assertFalse(episodeMenuTogglesToWatched(content, second))
    }

    @Test
    fun `play focus is restored only when overlays, source reopen, and similar-row restore are inactive`() {
        assertTrue(
            shouldRestorePlayFocus(
                panelOpen = false,
                actionsOpen = false,
                episodeMenuOpen = false,
                reopenSources = false,
                skipPlayFocus = false,
            ),
        )
        assertFalse(
            shouldRestorePlayFocus(
                panelOpen = true,
                actionsOpen = false,
                episodeMenuOpen = false,
                reopenSources = false,
                skipPlayFocus = false,
            ),
        )
        assertFalse(
            shouldRestorePlayFocus(
                panelOpen = false,
                actionsOpen = true,
                episodeMenuOpen = false,
                reopenSources = false,
                skipPlayFocus = false,
            ),
        )
        assertFalse(
            shouldRestorePlayFocus(
                panelOpen = false,
                actionsOpen = false,
                episodeMenuOpen = true,
                reopenSources = false,
                skipPlayFocus = false,
            ),
        )
        assertFalse(
            shouldRestorePlayFocus(
                panelOpen = false,
                actionsOpen = false,
                episodeMenuOpen = false,
                reopenSources = true,
                skipPlayFocus = false,
            ),
        )
        assertFalse(
            shouldRestorePlayFocus(
                panelOpen = false,
                actionsOpen = false,
                episodeMenuOpen = false,
                reopenSources = false,
                skipPlayFocus = true,
            ),
        )
        assertFalse(
            shouldRestorePlayFocus(
                panelOpen = false,
                actionsOpen = false,
                episodeMenuOpen = false,
                reopenSources = false,
                skipPlayFocus = false,
                overviewOpen = true,
            ),
        )
    }

    private fun seriesContent(
        selectedEpisode: Episode?,
        watchedEpisodes: Set<Pair<Int, Int>> = emptySet(),
    ): DetailsUiState.Content {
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
        val episodes = listOf(
            Episode(1, 1, "First", "", null, 45),
            Episode(1, 2, "Second", "", null, 45),
        )
        val progress = episodes
            .filter { (it.season to it.number) in watchedEpisodes }
            .associate { episode ->
                val key = WatchProgress.episodeKey(item.id, episode.season, episode.number)
                key to WatchProgress(45_000, 45_000, 1)
            }
        return DetailsUiState.Content(
            details = CatalogDetails(item = item),
            selectedSeason = 1,
            episodes = EpisodesState.Ready(episodes),
            selectedEpisode = selectedEpisode,
            progress = progress,
        )
    }

    private fun movieContent(): DetailsUiState.Content {
        val item = CatalogItem(
            id = "7",
            imdbId = "tt7",
            type = MediaType.MOVIE,
            title = "Movie",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2021,
            rating = null,
        )
        return DetailsUiState.Content(details = CatalogDetails(item = item))
    }

    @Test
    fun `formatImdbVotes formats compact counts across ranges`() {
        assertEquals("420", formatImdbVotes(420, Locale.US))
        assertEquals("2.4K", formatImdbVotes(2_430, Locale.US))
        assertEquals("45K", formatImdbVotes(45_900, Locale.US))
        assertEquals("2.9M", formatImdbVotes(2_910_000, Locale.US))
    }

    @Test
    fun `filterForPanel filters by quality and language`() {
        val es1080 = panelSource(id = "es1080", title = "Pelicula.Castellano.1080p", quality = Quality.FHD_1080, languages = listOf("ES"))
        val dual4k = panelSource(id = "dual4k", title = "Pelicula.Castellano.Dual.2160p", quality = Quality.UHD_2160, languages = listOf("ES", "EN"))
        val en720 = panelSource(id = "en720", title = "Movie.720p", quality = Quality.HD_720, languages = listOf("EN"))
        val sources = listOf(es1080, dual4k, en720)

        assertEquals(listOf("dual4k"), sources.filterForPanel(SourceQualityFilter.UHD_2160, SourceLanguageFilter.ALL).map { it.id })
        assertEquals(listOf("es1080", "dual4k"), sources.filterForPanel(SourceQualityFilter.ALL, SourceLanguageFilter.SPANISH).map { it.id })
        assertEquals(listOf("dual4k"), sources.filterForPanel(SourceQualityFilter.ALL, SourceLanguageFilter.MULTI).map { it.id })
    }

    @Test
    fun `sortedForPanel sorts by quality, Spanish audio, size, and seeds`() {
        val smallSeeded = panelSource(id = "small", title = "Movie.720p", quality = Quality.HD_720, sizeBytes = 1_000L, seeders = 90)
        val cast1080 = panelSource(id = "cast", title = "Movie.Castellano.1080p", quality = Quality.FHD_1080, languages = listOf("ES"), sizeBytes = 4_000L, seeders = 10)
        val big4k = panelSource(id = "big4k", title = "Movie.2160p", quality = Quality.UHD_2160, hdrType = HdrType.DOLBY_VISION, sizeBytes = 9_000L, seeders = 5)
        val sources = listOf(smallSeeded, cast1080, big4k)

        assertEquals(listOf("small", "cast", "big4k"), sources.sortedForPanel(SourceSortOrder.RECOMMENDED).map { it.id })
        assertEquals(listOf("big4k", "cast", "small"), sources.sortedForPanel(SourceSortOrder.QUALITY_DESC).map { it.id })
        assertEquals(listOf("cast", "big4k", "small"), sources.sortedForPanel(SourceSortOrder.LANGUAGE_ES).map { it.id })
        assertEquals(listOf("big4k", "cast", "small"), sources.sortedForPanel(SourceSortOrder.SIZE_DESC).map { it.id })
        assertEquals(listOf("small", "cast", "big4k"), sources.sortedForPanel(SourceSortOrder.SIZE_ASC).map { it.id })
        assertEquals(listOf("small", "cast", "big4k"), sources.sortedForPanel(SourceSortOrder.SEEDS_DESC).map { it.id })
    }

    private fun panelSource(
        id: String,
        title: String,
        quality: Quality,
        hdrType: HdrType = HdrType.SDR,
        sizeBytes: Long = 1_000_000L,
        seeders: Int? = 10,
        languages: List<String> = emptyList(),
    ) = StreamSource(
        id = id,
        title = title,
        infoHash = id.padEnd(40, '0'),
        fileIdx = null,
        magnet = "magnet:?xt=urn:btih:$id",
        quality = quality,
        hdrType = hdrType,
        sizeBytes = sizeBytes,
        seeders = seeders,
        isCached = true,
        languages = languages,
    )
}
