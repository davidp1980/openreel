package com.shieldstream.tv.home

import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.Texts
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.shieldstream.tv.domain.CatalogRepository
import com.shieldstream.tv.domain.EpisodeReleaseRepository
import com.shieldstream.tv.domain.EpisodeTrackingRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.domain.MyListRepository
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.domain.TraktRepository
import com.shieldstream.tv.domain.NewEpisodes
import com.shieldstream.tv.domain.UpNext
import com.shieldstream.tv.domain.UpNextCandidate
import com.shieldstream.tv.domain.ContinueEntry
import com.shieldstream.tv.domain.ContinueWatching
import com.shieldstream.tv.domain.WatchProgressRepository
import com.shieldstream.tv.domain.mapConcurrent
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.CatalogRow
import com.shieldstream.tv.model.ContinueInfo
import com.shieldstream.tv.model.Episode
import com.shieldstream.tv.model.FeaturedItem
import com.shieldstream.tv.model.HomeFilter
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.RowStyle
import com.shieldstream.tv.model.UpNextInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Error(val message: String) : HomeUiState
    data class Content(val rows: List<CatalogRow>, val featured: List<FeaturedItem> = emptyList()) : HomeUiState
}

private data class HomeRowQuery(
    val filter: HomeFilter,
    val maxItems: Int,
)

private data class NewEpisodeQuery(
    val showIds: List<String>,
    val watchedKeys: Set<String>,
    val dismissedKeys: Set<String>,
    val maxItems: Int,
)

private data class UpNextQuery(
    val candidates: List<UpNextCandidate>,
    val watchedKeys: Set<String>,
    val dismissedKeys: Set<String>,
    val maxItems: Int,
)

private data class RecommendationQuery(
    val filter: HomeFilter,
    val profileId: String,
    val traktUser: String?,
    val kids: Boolean,
    val maxItems: Int,
)

private data class RecommendationResult(
    val query: RecommendationQuery,
    val rows: List<CatalogRow>,
)

private data class BecauseYouWatchedQuery(
    val seeds: List<Pair<MediaType, String>>,
    val watchedKeys: Set<String>,
    val maxItems: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val catalogRepository: CatalogRepository,
    private val watchProgress: WatchProgressRepository,
    private val episodeReleases: EpisodeReleaseRepository,
    private val tracking: EpisodeTrackingRepository,
    private val settings: SettingsRepository,
    private val myList: MyListRepository,
    profiles: ProfileRepository,
    private val trakt: TraktRepository,
    private val texts: Texts,
) : ViewModel() {

    val kidsProfile: Boolean = profiles.active.value.kids

    val hiddenCategories: StateFlow<Set<String>> = settings.hiddenCategories
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _uiState = MutableStateFlow<HomeUiState>(HomeUiState.Loading)

    private val continueRows = MutableStateFlow<List<CatalogRow>?>(null)
    private val filterFlow = MutableStateFlow<HomeFilter?>(null)
    private val homeRowQuery = combine(filterFlow.filterNotNull(), settings.homeRowItemLimit) { filter, maxItems ->
        HomeRowQuery(filter, maxItems)
    }

    private val newEpisodeRows = MutableStateFlow<List<CatalogRow>?>(null)

    private val myListRows = MutableStateFlow<List<CatalogRow>?>(null)

    private val upNextRows = MutableStateFlow<List<CatalogRow>>(emptyList())

    private val recommendationRows = MutableStateFlow<List<CatalogRow>>(emptyList())

    private val becauseYouWatchedRows = MutableStateFlow<List<CatalogRow>>(emptyList())

    private val trailingRows = combine(myListRows, recommendationRows, becauseYouWatchedRows) { listRow, recommendationRow, becauseRow ->
        listRow?.let { it + recommendationRow + becauseRow }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        _uiState,
        continueRows,
        newEpisodeRows,
        upNextRows,
        trailingRows,
    ) { catalog, continueRow, newRow, upNextRow, trailingRow ->
        when {
            catalog !is HomeUiState.Content -> catalog
            continueRow == null || newRow == null || trailingRow == null -> HomeUiState.Loading
            else -> {
                val releases = newRow.flatMap { it.newEpisodes.entries }.associate { it.key to it.value }
                val counts = newRow.flatMap { it.newEpisodeCounts.entries }.associate { it.key to it.value }
                val rows = continueRow + upNextRow + newRow + trailingRow + catalog.rows
                catalog.copy(
                    rows = rows.map { row ->
                        if (row.style == RowStyle.NEW_EPISODES || row.style == RowStyle.UP_NEXT || releases.isEmpty()) return@map row
                        row.copy(
                            newEpisodes = row.items.mapNotNull { item ->
                                releases[item.key]?.let { episode -> item.key to episode }
                            }.toMap(),
                            newEpisodeCounts = row.items.mapNotNull { item ->
                                counts[item.key]?.let { count -> item.key to count }
                            }.toMap(),
                        )
                    },
                )
            }
        }
    }.combine(settings.homeRowItemLimit) { state, maxItems ->
        if (state !is HomeUiState.Content) return@combine state
        state.copy(
            rows = state.rows.map { row ->
                if (row.style == RowStyle.CONTINUE) row else row.withItemLimit(maxItems)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState.Loading)

    private var loadedFilter: HomeFilter? = null
    private var prefetchJob: Job? = null

    init {
        viewModelScope.launch {
            combine(filterFlow.filterNotNull(), watchProgress.progress) { filter, all ->
                ContinueWatching.entries(all, filter)
            }
                .distinctUntilChanged()
                .mapLatest { entries -> listOfNotNull(buildContinueRow(entries)) }
                .collect { continueRows.value = it }
        }
        viewModelScope.launch {
            combine(
                homeRowQuery,
                watchProgress.progress,
                myList.entries,
                tracking.followedShowIds,
                tracking.dismissedEpisodeKeys,
            ) { rowQuery, progress, list, followed, dismissed ->
                NewEpisodeQuery(
                    showIds = if (rowQuery.filter == HomeFilter.TV) {
                        NewEpisodes.candidateIds(
                            progress,
                            list,
                            rowQuery.filter,
                            followed,
                            maxItems = rowQuery.maxItems,
                        )
                    } else {
                        emptyList()
                    },
                    watchedKeys = progress.filterValues { it.isWatched }.keys,
                    dismissedKeys = dismissed,
                    maxItems = rowQuery.maxItems,
                )
            }
                .distinctUntilChanged()
                .mapLatest { query -> listOfNotNull(buildNewEpisodesRow(query)) }
                .collect { newEpisodeRows.value = it }
        }
        viewModelScope.launch {
            combine(homeRowQuery, myList.entries) { rowQuery, entries ->
                entries.filter {
                    when (rowQuery.filter) {
                        HomeFilter.ALL -> true
                        HomeFilter.MOVIES -> it.type == MediaType.MOVIE
                        HomeFilter.TV -> it.type == MediaType.TV
                        HomeFilter.DOCUMENTARIES -> false
                    }
                }.take(rowQuery.maxItems)
            }
                .distinctUntilChanged()
                .transformLatest { entries ->
                    // Show the first screenful of the row before the rest of the list is fetched.
                    // Loading 50 entries kept the row, and the recommendations after it, off screen
                    // for ~3.4 s at startup; the first 12 now arrive in ~1.3 s. The full build
                    // reuses the cached first items.
                    if (entries.size > MY_LIST_ROW_FIRST_BATCH) {
                        emit(listOfNotNull(buildMyListRow(entries.take(MY_LIST_ROW_FIRST_BATCH))))
                    }
                    emit(listOfNotNull(buildMyListRow(entries)))
                }
                .collect { myListRows.value = it }
        }
        viewModelScope.launch {
            combine(
                homeRowQuery,
                watchProgress.progress,
                tracking.dismissedEpisodeKeys,
            ) { rowQuery, progress, dismissed ->
                UpNextQuery(
                    candidates = UpNext.candidates(progress, rowQuery.filter, maxItems = rowQuery.maxItems),
                    watchedKeys = progress.filterValues { it.isWatched }.keys,
                    dismissedKeys = dismissed,
                    maxItems = rowQuery.maxItems,
                )
            }
                .distinctUntilChangedBy { query ->
                    // Position saves change updatedAt without changing the target inputs.
                    query.copy(candidates = query.candidates.map { it.copy(updatedAt = 0L) })
                }
                .mapLatest { query -> listOfNotNull(buildUpNextRow(query)) }
                .collect { upNextRows.value = it }
        }
        viewModelScope.launch {
            combine(homeRowQuery, profiles.active) { rowQuery, profile ->
                RecommendationQuery(
                    rowQuery.filter,
                    profile.id,
                    profile.traktUser,
                    profile.kids,
                    rowQuery.maxItems,
                )
            }
                .distinctUntilChanged()
                .onEach { recommendationRows.value = emptyList() }
                .mapLatest { query -> RecommendationResult(query, listOfNotNull(buildRecommendationsRow(query))) }
                .collect { result ->
                    val profile = profiles.active.value
                    val query = result.query
                    if (
                        filterFlow.value == query.filter &&
                        profile.id == query.profileId &&
                        profile.traktUser == query.traktUser &&
                        profile.kids == query.kids
                    ) {
                        recommendationRows.value = result.rows
                    } else {
                        Log.d(TAG, "Ignoring stale recommendations for ${query.filter}")
                    }
                }
        }
        viewModelScope.launch {
            combine(homeRowQuery, watchProgress.progress, myList.entries) { rowQuery, progress, listEntries ->
                buildBecauseYouWatchedQuery(rowQuery, progress, listEntries)
            }
                .distinctUntilChanged()
                .onEach { becauseYouWatchedRows.value = emptyList() }
                .mapLatest { query -> buildBecauseYouWatchedRows(query) }
                .collect { becauseYouWatchedRows.value = it }
        }
        viewModelScope.launch {
            settings.homeRowItemLimit
                .distinctUntilChanged()
                .drop(1)
                .collect { loadedFilter?.let { load(it, force = true) } }
        }
    }

    fun removeFromContinue(item: CatalogItem) {
        ContinueWatching.keysToRemove(watchProgress.progress.value, item.type, item.id)
            .forEach(watchProgress::clear)
    }

    fun removeFromMyList(item: CatalogItem) = myList.remove(item.type, item.id)

    fun markUpNextWatched(item: CatalogItem, episode: Episode) {
        val key = com.shieldstream.tv.model.WatchProgress.episodeKey(item.id, episode.season, episode.number)
        trakt.setWatched(listOf(key), watched = true)
        val duration = watchProgress.get(key)?.durationMs?.takeIf { it > 1 }
            ?: episode.runtimeMinutes?.toLong()?.times(60_000L)
            ?: 1L
        watchProgress.save(key, duration, duration)
    }

    fun removeUpNext(item: CatalogItem, episode: Episode) {
        tracking.dismissEpisodes(
            listOf(com.shieldstream.tv.model.WatchProgress.episodeKey(item.id, episode.season, episode.number)),
        )
    }

    private suspend fun buildContinueRow(entries: List<ContinueEntry>): CatalogRow? {
        if (entries.isEmpty()) return null
        val loaded = entries.mapConcurrent(concurrency = 4) { entry ->
            val item = withTimeoutOrNull(5_000) {
                runCatching { catalogRepository.getItem(entry.type, entry.id) }.getOrNull()
            }
            item?.let { entry to it }
        }.filterNotNull()
        if (loaded.isEmpty()) return null
        return CatalogRow(
            id = CONTINUE_ROW_ID,
            title = texts.get(StringsR.string.home_continue_watching),
            items = loaded.map { it.second },
            style = RowStyle.CONTINUE,
            progress = loaded.associate { (entry, item) ->
                item.key to ContinueInfo(
                    fraction = entry.progress.fraction,
                    label = labelFor(entry),
                    season = entry.season,
                    episode = entry.episode,
                )
            },
        )
    }

    private suspend fun buildUpNextRow(query: UpNextQuery): CatalogRow? {
        if (query.candidates.isEmpty()) return null
        val today = NewEpisodes.dateWindow(System.currentTimeMillis()).second
        val loaded = query.candidates.mapConcurrent(concurrency = 4) { candidate ->
            withTimeoutOrNull(8_000) {
                runCatching {
                    val airing = catalogRepository.getShowAiring(candidate.showId) ?: return@runCatching null
                    val seasons = UpNext.seasonsToLoad(candidate, airing.seasons)
                    if (seasons.isEmpty()) return@runCatching null
                    val currentSeason = seasons.first()
                    val currentSeasonEpisodes = catalogRepository.getEpisodes(airing.item, currentSeason.number)
                    if (!UpNext.hasCompleteEpisodeList(currentSeason, currentSeasonEpisodes)) {
                        return@runCatching null
                    }
                    val currentEpisodes = mapOf(currentSeason.number to currentSeasonEpisodes)
                    var episode = UpNext.nextEpisode(
                        candidate,
                        currentEpisodes,
                        query.watchedKeys,
                        query.dismissedKeys,
                        today,
                    )
                    if (
                        episode == null &&
                        !UpNext.hasNextUnwatched(candidate, currentEpisodes, query.watchedKeys) &&
                        seasons.size > 1
                    ) {
                        val nextSeason = seasons[1]
                        val nextSeasonEpisodes = catalogRepository.getEpisodes(airing.item, nextSeason.number)
                        if (!UpNext.hasCompleteEpisodeList(nextSeason, nextSeasonEpisodes)) {
                            return@runCatching null
                        }
                        episode = UpNext.nextEpisode(
                            candidate,
                            mapOf(nextSeason.number to nextSeasonEpisodes),
                            query.watchedKeys,
                            query.dismissedKeys,
                            today,
                        )
                    }
                    if (episode == null) return@runCatching null
                    val lastWatchedDate = NewEpisodes.dateWindow(candidate.updatedAt).second
                    val info = UpNextInfo(
                        episode = episode,
                        lastWatched = candidate.updatedAt,
                        isNewEpisode = episode.airDate?.let { it > lastWatchedDate } == true,
                        isNewSeason = episode.season != candidate.season,
                    )
                    Triple(airing.item, info, candidate.updatedAt)
                }.getOrNull()
            }
        }.filterNotNull()
        if (loaded.isEmpty()) return null
        val entries = loaded.sortedByDescending { it.third }.take(query.maxItems)
        return CatalogRow(
            id = UP_NEXT_ROW_ID,
            title = texts.get(StringsR.string.home_up_next),
            items = entries.map { it.first },
            style = RowStyle.UP_NEXT,
            upNext = entries.associate { (item, info, _) -> item.key to info },
        )
    }

    private suspend fun buildNewEpisodesRow(query: NewEpisodeQuery): CatalogRow? {
        if (query.showIds.isEmpty()) return null
        val loaded = query.showIds.mapConcurrent(concurrency = 4) { showId ->
            withTimeoutOrNull(8_000) {
                runCatching { episodeReleases.status(showId) }.getOrNull()
            }?.let { status ->
                val episode = status.availableEpisodes.firstOrNull() ?: return@let null
                if (status.item.posterUrl == null) null else Triple(status.item, episode, status.availableEpisodes.size)
            }
        }.filterNotNull()
        if (loaded.isEmpty()) return null
        val entries = loaded.sortedByDescending { it.second.airDate }.take(query.maxItems)
        return CatalogRow(
            id = NEW_EPISODES_ROW_ID,
            title = texts.get(StringsR.string.home_new_episodes),
            items = entries.map { it.first },
            style = RowStyle.NEW_EPISODES,
            newEpisodes = entries.associate { (item, episode, _) -> item.key to episode },
            newEpisodeCounts = entries.associate { (item, _, count) -> item.key to count },
        )
    }

    private suspend fun buildMyListRow(entries: List<com.shieldstream.tv.domain.MyListEntry>): CatalogRow? {
        if (entries.isEmpty()) return null
        val items = entries.mapConcurrent(concurrency = 4) { e ->
            withTimeoutOrNull(5_000) { runCatching { catalogRepository.getItem(e.type, e.id) }.getOrNull() }
        }.filterNotNull()
        if (items.isEmpty()) return null
        return CatalogRow(
            id = MY_LIST_ROW_ID,
            title = texts.get(StringsR.string.home_my_list_f0348a),
            items = items,
            style = RowStyle.MY_LIST,
        )
    }

    private suspend fun buildRecommendationsRow(query: RecommendationQuery): CatalogRow? {
        Log.d(
            TAG,
            "Recommendations requested: filter=${query.filter}, connected=${query.traktUser != null}, kids=${query.kids}",
        )
        if (query.kids || query.traktUser == null) {
            Log.d(TAG, "Recommendations hidden: profile is not eligible")
            return null
        }
        val startedAt = System.currentTimeMillis()
        val entries = recommendationEntries(query).take(query.maxItems)
        if (entries.isEmpty()) {
            Log.w(TAG, "Recommendations hidden: Trakt returned no usable ids for ${query.filter}")
            return null
        }
        val items = entries.mapConcurrent(concurrency = 4) { (type, id) ->
            withTimeoutOrNull(5_000) {
                runCatching { catalogRepository.getItem(type, id) }
                    .onFailure { error ->
                        Log.d(TAG, "Recommendation hydration failed for $type/$id: ${error.logSummary()}")
                    }
                    .getOrNull()
            }
        }.filterNotNull()
        if (items.isEmpty()) {
            Log.w(TAG, "Recommendations hidden: none of ${entries.size} TMDB items hydrated")
            return null
        }
        Log.d(
            TAG,
            "Recommendations ready: ${items.size}/${entries.size} items in ${System.currentTimeMillis() - startedAt} ms",
        )
        return CatalogRow(
            id = RECOMMENDATIONS_ROW_ID,
            title = texts.get(StringsR.string.home_recommended_for_you),
            items = items,
        )
    }

    private fun buildBecauseYouWatchedQuery(
        rowQuery: HomeRowQuery,
        progress: Map<String, com.shieldstream.tv.model.WatchProgress>,
        myListEntries: List<com.shieldstream.tv.domain.MyListEntry>,
    ): BecauseYouWatchedQuery {
        fun matchesFilter(type: MediaType): Boolean = when (rowQuery.filter) {
            HomeFilter.ALL -> true
            HomeFilter.MOVIES -> type == MediaType.MOVIE
            HomeFilter.TV -> type == MediaType.TV
            HomeFilter.DOCUMENTARIES -> false
        }
        val progressEntries = progress.entries
            .mapNotNull { (key, value) ->
                if (!value.isWatched && !value.isResumable) return@mapNotNull null
                val parts = key.split(':')
                val pair = when {
                    parts.size == 2 && parts[0] == "movie" && parts[1].isNotBlank() -> MediaType.MOVIE to parts[1]
                    parts.size == 4 && parts[0] == "tv" && parts[1].isNotBlank() -> MediaType.TV to parts[1]
                    else -> null
                } ?: return@mapNotNull null
                Triple(pair, value.updatedAt, value.isWatched)
            }
            .sortedByDescending { it.second }
        val watchedKeys = progressEntries
            .filter { it.third }
            .mapTo(HashSet()) { "${it.first.first.name}_${it.first.second}" }
        val candidatePairs = (progressEntries.map { it.first } + myListEntries.map { it.type to it.id })
            .filter { matchesFilter(it.first) }
            .distinct()
        val limit = if (rowQuery.filter == HomeFilter.ALL) 2 else 1
        val seeds = if (rowQuery.filter == HomeFilter.ALL && candidatePairs.size > 1) {
            val firstMovie = candidatePairs.firstOrNull { it.first == MediaType.MOVIE }
            val firstTv = candidatePairs.firstOrNull { it.first == MediaType.TV }
            (listOfNotNull(firstMovie, firstTv) + candidatePairs).distinct().take(limit)
        } else {
            candidatePairs.take(limit)
        }
        return BecauseYouWatchedQuery(seeds = seeds, watchedKeys = watchedKeys, maxItems = rowQuery.maxItems)
    }

    private suspend fun buildBecauseYouWatchedRows(query: BecauseYouWatchedQuery): List<CatalogRow> {
        if (query.seeds.isEmpty()) return emptyList()
        return query.seeds.mapConcurrent(concurrency = 2) { (type, id) ->
            withTimeoutOrNull(5_000) {
                runCatching {
                    val seedItem = catalogRepository.getItem(type, id) ?: return@runCatching null
                    val recs = catalogRepository.getRecommendations(seedItem)
                        .filter { it.key !in query.watchedKeys && it.key != seedItem.key && it.posterUrl != null }
                        .take(query.maxItems)
                    if (recs.isEmpty()) return@runCatching null
                    CatalogRow(
                        id = "${BECAUSE_WATCHED_ROW_PREFIX}${seedItem.key}",
                        title = texts.get(StringsR.string.home_because_you_watched, seedItem.title),
                        items = recs,
                    )
                }.getOrNull()
            }
        }.filterNotNull()
    }

    private suspend fun recommendationEntries(query: RecommendationQuery): List<Pair<MediaType, String>> = coroutineScope {
        suspend fun load(type: MediaType): List<String> {
            val result = withTimeoutOrNull(5_000) {
                runCatching { trakt.recommendations(query.profileId, type, query.maxItems) }
            }
            return result?.fold(
                onSuccess = { ids ->
                    Log.d(TAG, "Trakt recommendations for $type: ${ids.size} ids")
                    ids
                },
                onFailure = { error ->
                    Log.w(TAG, "Trakt recommendations for $type failed: ${error.logSummary()}")
                    emptyList()
                },
            ) ?: run {
                Log.w(TAG, "Trakt recommendations for $type timed out")
                emptyList()
            }
        }

        when (query.filter) {
            HomeFilter.MOVIES -> load(MediaType.MOVIE).map { MediaType.MOVIE to it }
            HomeFilter.TV -> load(MediaType.TV).map { MediaType.TV to it }
            HomeFilter.DOCUMENTARIES -> emptyList()
            HomeFilter.ALL -> {
                val movies = async { load(MediaType.MOVIE).map { MediaType.MOVIE to it } }
                val shows = async { load(MediaType.TV).map { MediaType.TV to it } }
                val movieEntries = movies.await()
                val showEntries = shows.await()
                buildList {
                    for (index in 0 until maxOf(movieEntries.size, showEntries.size)) {
                        movieEntries.getOrNull(index)?.let { add(it) }
                        showEntries.getOrNull(index)?.let { add(it) }
                    }
                }
            }
        }
    }

    private fun labelFor(entry: ContinueEntry): String {
        val remaining = formatRemaining(entry.progress.remainingMs)
        return if (entry.type == MediaType.TV) {
            texts.get(StringsR.string.home_continue_episode_remaining, entry.season.toString(), entry.episode.toString(), remaining)
        } else {
            texts.get(StringsR.string.home_remaining, remaining)
        }
    }

    private fun formatRemaining(ms: Long): String {
        val totalMin = ((ms + 59_999) / 60_000).toInt()
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m min"
        }
    }

    private fun Throwable.logSummary() = "${javaClass.simpleName}: ${message ?: "no message"}"

    private companion object {
        const val TAG = "HomeRows"
        const val CONTINUE_ROW_ID = "continue_watching"
        const val NEW_EPISODES_ROW_ID = "new_episodes"
        const val UP_NEXT_ROW_ID = "up_next"
        const val MY_LIST_ROW_ID = "my_list"
        const val MY_LIST_ROW_FIRST_BATCH = 12
        const val RECOMMENDATIONS_ROW_ID = "recommended_for_you"
        const val BECAUSE_WATCHED_ROW_PREFIX = "because_watched_"
    }

    fun cancelBackgroundPrefetch() {
        prefetchJob?.cancel()
        prefetchJob = null
    }

    private fun prefetchOtherTabs() {
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            delay(1_500)
            val limit = settings.homeRowItemLimit.first()
            for (other in listOf(HomeFilter.TV, HomeFilter.MOVIES, HomeFilter.DOCUMENTARIES)) {
                coroutineScope {
                    launch { runCatching { catalogRepository.getFeatured(other) } }
                    runCatching { catalogRepository.getHome(other, limit) }
                }
            }
        }
    }

    fun load(filter: HomeFilter, force: Boolean = false) {
        filterFlow.value = filter
        if (!force && loadedFilter == filter && _uiState.value is HomeUiState.Content) return
        prefetchJob?.cancel()
        loadedFilter = filter
        viewModelScope.launch {
            _uiState.value = HomeUiState.Loading
            val limit = settings.homeRowItemLimit.first()
            val featured = async { runCatching { catalogRepository.getFeatured(filter) }.getOrDefault(emptyList()) }
            runCatching { catalogRepository.getHome(filter, limit) }
                .onSuccess { rows ->
                    _uiState.value = if (rows.isEmpty()) {
                        HomeUiState.Error(texts.get(StringsR.string.home_couldn_t_load_the_catalog_check_your))
                    } else {
                        HomeUiState.Content(rows, featured.await())
                    }
                    if (filter == HomeFilter.ALL) prefetchOtherTabs()
                }
                .onFailure { e ->
                    _uiState.value = HomeUiState.Error(e.message ?: texts.get(StringsR.string.home_error_loading_the_catalog))
                }
        }
    }
}
