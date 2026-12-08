package com.shieldstream.tv.data.repository

import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.Texts
import com.shieldstream.tv.model.Lang
import android.content.Context
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.CatalogRow
import com.shieldstream.tv.model.Category
import com.shieldstream.tv.model.FeaturedBadge
import com.shieldstream.tv.model.FeaturedItem
import com.shieldstream.tv.model.HomeFilter
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.network.api.TmdbApi
import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.domain.AgeRatings
import com.shieldstream.tv.domain.ImdbRatingRepository
import com.shieldstream.tv.domain.NoOpImdbRatingRepository
import com.shieldstream.tv.domain.mapConcurrent
import com.shieldstream.tv.network.dto.TmdbImagesDto
import com.shieldstream.tv.network.dto.TmdbSearchResultDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HomeExtrasSource @Inject constructor(
    private val tmdb: TmdbApi,
    @ApplicationContext context: Context,
    private val store: TokenStore,
    private val texts: Texts,
    private val imdbRatings: ImdbRatingRepository = NoOpImdbRatingRepository,
) {
    private val key: String get() = store.tmdbKey.orEmpty()
    private val prefs = context.getSharedPreferences("featured", Context.MODE_PRIVATE)
    private val keywordIds = ConcurrentHashMap<String, Int>()

    // =====================================================================================
    // Portada grande
    // =====================================================================================

    private data class Pick(val type: MediaType, val id: Int, val badge: FeaturedBadge)

    suspend fun featured(filter: HomeFilter): List<FeaturedItem> {
        val week = weekKey()
        val prefKey = "v2_week_${filter.name}"
        val picks = readPicks(prefs.getString(prefKey, null), week) ?: choosePicks(filter, week).also { picks ->
            if (picks.isNotEmpty()) prefs.edit().putString(prefKey, writePicks(week, picks)).apply()
        }
        return coroutineScope {
            picks.map { pick -> async { runCatching { loadFeatured(pick) }.getOrNull() } }.awaitAll().filterNotNull()
        }
    }

    suspend fun kidsFeatured(filter: HomeFilter, ageLimit: Int? = null): List<FeaturedItem> = coroutineScope {
        val isDocs = filter == HomeFilter.DOCUMENTARIES
        val certMax = AgeRatings.maxKidsUsMovieCertification(ageLimit)
        val movieParams = if (isDocs) {
            mapOf(
                "with_genres" to "99",
                "without_genres" to KIDS_DOC_EXCLUDED_MOVIE_GENRES,
                "certification_country" to "US",
                "certification.lte" to certMax,
                "include_adult" to "false",
            )
        } else {
            mapOf(
                "with_genres" to "16|10751",
                "certification_country" to "US",
                "certification.lte" to certMax,
                "include_adult" to "false",
            )
        }
        val tvParams = if (isDocs) {
            mapOf(
                "with_genres" to "99,10751",
                "without_genres" to KIDS_DOC_EXCLUDED_TV_GENRES,
                "include_adult" to "false",
            )
        } else {
            mapOf("with_genres" to "10762", "include_adult" to "false")
        }
        val popular = mapOf("sort_by" to "popularity.desc")
        val acclaimed = mapOf("sort_by" to "vote_average.desc", "vote_count.gte" to if (isDocs) "50" else "300")
        val wantMovies = filter != HomeFilter.TV
        val wantTv = filter != HomeFilter.MOVIES
        val movies = async { if (wantMovies) runCatching { tmdb.discoverMovieQuery(key, movieParams + popular).results }.getOrDefault(emptyList()) else emptyList() }
        val shows = async { if (wantTv) runCatching { tmdb.discoverTvQuery(key, tvParams + popular).results }.getOrDefault(emptyList()) else emptyList() }
        val bestMovies = async { if (wantMovies) runCatching { tmdb.discoverMovieQuery(key, movieParams + acclaimed).results }.getOrDefault(emptyList()) else emptyList() }
        val m = movies.await().filter { it.backdrop_path != null }.map { Pick(MediaType.MOVIE, it.id, FeaturedBadge.POPULAR) }
        val s = shows.await().filter { it.backdrop_path != null }.map { Pick(MediaType.TV, it.id, FeaturedBadge.POPULAR) }
        val best = bestMovies.await().filter { it.backdrop_path != null }.map { Pick(MediaType.MOVIE, it.id, FeaturedBadge.ACCLAIMED) }
        val mm = m.toMutableList(); val ss = s.toMutableList(); val bb = best.toMutableList()

        if (ageLimit == null) {
            val picks = ArrayList<Pick>()
            fun add(p: Pick?, badge: FeaturedBadge) {
                if (p != null && picks.none { it.type == p.type && it.id == p.id }) picks += p.copy(badge = badge)
            }
            fun MutableList<Pick>.next() = firstOrNull { p -> picks.none { it.type == p.type && it.id == p.id } }
            when (filter) {
                HomeFilter.ALL, HomeFilter.DOCUMENTARIES -> {
                    add(mm.next(), FeaturedBadge.POPULAR)
                    add(ss.next(), FeaturedBadge.SERIES_NOW)
                    add(mm.next(), FeaturedBadge.MOVIE_NOW)
                    add(bb.next(), FeaturedBadge.ACCLAIMED)
                    add(ss.next(), FeaturedBadge.RISING)
                }
                HomeFilter.MOVIES -> {
                    add(mm.next(), FeaturedBadge.POPULAR)
                    add(mm.next(), FeaturedBadge.MOVIE_NOW)
                    add(bb.next(), FeaturedBadge.ACCLAIMED)
                    add(mm.next(), FeaturedBadge.RISING)
                }
                HomeFilter.TV -> {
                    add(ss.next(), FeaturedBadge.POPULAR)
                    add(ss.next(), FeaturedBadge.SERIES_NOW)
                    add(ss.next(), FeaturedBadge.RISING)
                }
            }
            return@coroutineScope picks.map { pick -> async { runCatching { loadFeatured(pick) }.getOrNull() } }.awaitAll().filterNotNull()
        }

        val pool = ArrayList<Pick>()
        fun enqueue(list: MutableList<Pick>, badge: FeaturedBadge) {
            val next = list.firstOrNull { p -> pool.none { it.type == p.type && it.id == p.id } } ?: return
            list.remove(next)
            pool += next.copy(badge = badge)
        }
        val targetCount = when (filter) {
            HomeFilter.ALL, HomeFilter.DOCUMENTARIES -> {
                enqueue(mm, FeaturedBadge.POPULAR)
                enqueue(ss, FeaturedBadge.SERIES_NOW)
                enqueue(mm, FeaturedBadge.MOVIE_NOW)
                enqueue(bb, FeaturedBadge.ACCLAIMED)
                enqueue(ss, FeaturedBadge.RISING)
                repeat(4) {
                    enqueue(mm, FeaturedBadge.POPULAR)
                    enqueue(ss, FeaturedBadge.SERIES_NOW)
                    enqueue(bb, FeaturedBadge.ACCLAIMED)
                }
                5
            }
            HomeFilter.MOVIES -> {
                enqueue(mm, FeaturedBadge.POPULAR)
                enqueue(mm, FeaturedBadge.MOVIE_NOW)
                enqueue(bb, FeaturedBadge.ACCLAIMED)
                repeat(5) {
                    enqueue(mm, FeaturedBadge.RISING)
                    enqueue(bb, FeaturedBadge.ACCLAIMED)
                }
                4
            }
            HomeFilter.TV -> {
                enqueue(ss, FeaturedBadge.POPULAR)
                enqueue(ss, FeaturedBadge.SERIES_NOW)
                repeat(6) {
                    enqueue(ss, FeaturedBadge.RISING)
                }
                3
            }
        }
        pool.take(MAX_KIDS_FEATURED_CANDIDATES)
            .mapConcurrent(concurrency = 4) { pick ->
                runCatching { loadFeaturedWithAge(pick) }.getOrNull()
            }
            .filterNotNull()
            .filter { (_, minAge) -> AgeRatings.allows(ageLimit, minAge) }
            .map { it.first }
            .take(targetCount)
    }

    private fun allWeekPickKeys(week: String): Set<String> =
        readPicks(prefs.getString("v2_week_${HomeFilter.ALL.name}", null), week)
            .orEmpty()
            .mapTo(HashSet()) { "${it.type.name}:${it.id}" }

    private suspend fun choosePicks(filter: HomeFilter, week: String): List<Pick> = when (filter) {
        HomeFilter.ALL -> chooseAllPicks()
        HomeFilter.MOVIES -> chooseMoviePicks(excludedKeys = allWeekPickKeys(week))
        HomeFilter.TV -> chooseTvPicks(excludedKeys = allWeekPickKeys(week))
        HomeFilter.DOCUMENTARIES -> chooseDocumentaryPicks(excludedKeys = allWeekPickKeys(week))
    }

    private suspend fun chooseAllPicks(): List<Pick> = coroutineScope {
        val dailyDeferred = async { runCatching { tmdb.trendingAll(key, 1).results }.getOrDefault(emptyList()) }
        val weeklyDeferred = async { runCatching { tmdb.trendingAllWeek(key, 1).results }.getOrDefault(emptyList()) }
        val trending = (dailyDeferred.await() + weeklyDeferred.await())
            .filter { it.media_type == "movie" || it.media_type == "tv" }
            .filter { it.backdrop_path != null && it.poster_path != null }
            .distinctBy { it.media_type + it.id }
        if (trending.isEmpty()) return@coroutineScope emptyList()

        val today = isoDate(Date())
        val recentLimit = isoDate(Date(System.currentTimeMillis() - 60L * 24 * 3600 * 1000))
        val used = HashSet<String>()
        val picks = ArrayList<Pick>()
        fun add(dto: TmdbSearchResultDto?, badge: FeaturedBadge) {
            if (dto == null || !used.add(dto.media_type + dto.id)) return
            picks += Pick(if (dto.media_type == "tv") MediaType.TV else MediaType.MOVIE, dto.id, badge)
        }
        fun dateOf(d: TmdbSearchResultDto) = (d.release_date ?: d.first_air_date).orEmpty()
        fun unused(predicate: (TmdbSearchResultDto) -> Boolean) =
            trending.firstOrNull { it.media_type + it.id !in used && predicate(it) }

        add(unused { dateOf(it) in recentLimit..today }, FeaturedBadge.NEW)
        add(unused { true }, FeaturedBadge.POPULAR)
        add(unused { it.media_type == "tv" }, FeaturedBadge.SERIES_NOW)
        add(unused { it.media_type == "movie" }, FeaturedBadge.MOVIE_NOW)
        val tvCount = picks.count { it.type == MediaType.TV }
        val movieCount = picks.count { it.type == MediaType.MOVIE }
        val preferredType = if (tvCount < movieCount) "tv" else "movie"
        val acclaimed = trending
            .filter { it.media_type + it.id !in used && it.vote_count >= 300 && it.media_type == preferredType }
            .maxByOrNull { it.vote_average }
            ?: trending.filter { it.media_type + it.id !in used && it.vote_count >= 300 }.maxByOrNull { it.vote_average }
        add(acclaimed, FeaturedBadge.ACCLAIMED)
        picks.take(5)
    }

    private suspend fun chooseMoviePicks(excludedKeys: Set<String>): List<Pick> = coroutineScope {
        val nowPlayingDeferred = async { runCatching { tmdb.nowPlayingMovies(key).results }.getOrDefault(emptyList()) }
        val trendingDeferred = async { runCatching { tmdb.trendingMovies(key, 1).results }.getOrDefault(emptyList()) }
        val topRatedDeferred = async { runCatching { tmdb.topRatedMovies(key, 1).results }.getOrDefault(emptyList()) }
        val nowPlaying = nowPlayingDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }
        val trending = trendingDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }
        val topRated = topRatedDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }

        val today = isoDate(Date())
        val recentLimit = isoDate(Date(System.currentTimeMillis() - 60L * 24 * 3600 * 1000))
        val used = HashSet<Int>()
        val picks = ArrayList<Pick>()
        fun pick(
            candidates: List<com.shieldstream.tv.network.dto.TmdbMovieDto>,
            badge: FeaturedBadge,
            allowExcluded: Boolean = false,
            predicate: (com.shieldstream.tv.network.dto.TmdbMovieDto) -> Boolean = { true },
        ) {
            val chosen = candidates.firstOrNull {
                it.id !in used && (allowExcluded || "MOVIE:${it.id}" !in excludedKeys) && predicate(it)
            } ?: return
            used.add(chosen.id)
            picks += Pick(MediaType.MOVIE, chosen.id, badge)
        }

        pick(nowPlaying, FeaturedBadge.NEW) { (it.release_date.orEmpty()) in recentLimit..today }
        if (picks.isEmpty()) pick(nowPlaying, FeaturedBadge.NEW)
        pick(trending, FeaturedBadge.MOVIE_NOW)
        pick(nowPlaying + trending, FeaturedBadge.POPULAR)
        pick(trending, FeaturedBadge.RISING)
        pick(topRated.sortedByDescending { it.vote_average }, FeaturedBadge.ACCLAIMED) { it.vote_count >= 500 }
        if (picks.size < 5) pick(topRated, FeaturedBadge.ACCLAIMED)
        if (picks.isEmpty()) pick(nowPlaying + trending + topRated, FeaturedBadge.POPULAR, allowExcluded = true)
        picks.take(5)
    }

    private suspend fun chooseTvPicks(excludedKeys: Set<String>): List<Pick> = coroutineScope {
        val trendingDeferred = async { runCatching { tmdb.trendingTv(key, 1).results }.getOrDefault(emptyList()) }
        val popularDeferred = async { runCatching { tmdb.popularTv(key, 1).results }.getOrDefault(emptyList()) }
        val topRatedDeferred = async { runCatching { tmdb.topRatedTv(key, 1).results }.getOrDefault(emptyList()) }
        val trending = trendingDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }
        val popular = popularDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }
        val topRated = topRatedDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }

        val today = isoDate(Date())
        val recentLimit = isoDate(Date(System.currentTimeMillis() - 60L * 24 * 3600 * 1000))
        val used = HashSet<Int>()
        val picks = ArrayList<Pick>()
        fun pick(
            candidates: List<com.shieldstream.tv.network.dto.TmdbTvDto>,
            badge: FeaturedBadge,
            allowExcluded: Boolean = false,
            predicate: (com.shieldstream.tv.network.dto.TmdbTvDto) -> Boolean = { true },
        ) {
            val chosen = candidates.firstOrNull {
                it.id !in used && (allowExcluded || "TV:${it.id}" !in excludedKeys) && predicate(it)
            } ?: return
            used.add(chosen.id)
            picks += Pick(MediaType.TV, chosen.id, badge)
        }

        pick(trending + popular, FeaturedBadge.NEW) { (it.first_air_date.orEmpty()) in recentLimit..today }
        pick(trending, FeaturedBadge.SERIES_NOW)
        pick(popular, FeaturedBadge.POPULAR)
        pick(trending, FeaturedBadge.RISING)
        pick(topRated.sortedByDescending { it.vote_average }, FeaturedBadge.ACCLAIMED) { it.vote_count >= 150 }
        if (picks.size < 5) pick(topRated, FeaturedBadge.ACCLAIMED)
        if (picks.isEmpty()) pick(trending + popular + topRated, FeaturedBadge.POPULAR, allowExcluded = true)
        picks.take(5)
    }

    private suspend fun chooseDocumentaryPicks(excludedKeys: Set<String>): List<Pick> = coroutineScope {
        val popMovieDeferred = async {
            runCatching {
                tmdb.discoverMovieQuery(
                    key,
                    mapOf(
                        "with_genres" to "99",
                        "include_adult" to "false",
                        "sort_by" to "popularity.desc",
                        "vote_count.gte" to "50",
                    ),
                ).results
            }.getOrDefault(emptyList())
        }
        val popTvDeferred = async {
            runCatching {
                tmdb.discoverTvQuery(
                    key,
                    mapOf(
                        "with_genres" to "99",
                        "include_adult" to "false",
                        "sort_by" to "popularity.desc",
                        "vote_count.gte" to "20",
                    ),
                ).results
            }.getOrDefault(emptyList())
        }
        val topMovieDeferred = async {
            runCatching {
                tmdb.discoverMovieQuery(
                    key,
                    mapOf(
                        "with_genres" to "99",
                        "include_adult" to "false",
                        "sort_by" to "vote_average.desc",
                        "vote_count.gte" to "200",
                    ),
                ).results
            }.getOrDefault(emptyList())
        }
        val topTvDeferred = async {
            runCatching {
                tmdb.discoverTvQuery(
                    key,
                    mapOf(
                        "with_genres" to "99",
                        "include_adult" to "false",
                        "sort_by" to "vote_average.desc",
                        "vote_count.gte" to "50",
                    ),
                ).results
            }.getOrDefault(emptyList())
        }
        val popMovies = popMovieDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }
        val popTv = popTvDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }
        val topMovies = topMovieDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }
        val topTv = topTvDeferred.await().filter { it.backdrop_path != null && it.poster_path != null }

        val today = isoDate(Date())
        val recentLimit = isoDate(Date(System.currentTimeMillis() - 60L * 24 * 3600 * 1000))
        val used = HashSet<String>()
        val picks = ArrayList<Pick>()
        fun pickMovie(
            candidates: List<com.shieldstream.tv.network.dto.TmdbMovieDto>,
            badge: FeaturedBadge,
            allowExcluded: Boolean = false,
            predicate: (com.shieldstream.tv.network.dto.TmdbMovieDto) -> Boolean = { true },
        ): Boolean {
            val chosen = candidates.firstOrNull {
                val pickKey = "MOVIE:${it.id}"
                pickKey !in used && (allowExcluded || pickKey !in excludedKeys) && predicate(it)
            } ?: return false
            used.add("MOVIE:${chosen.id}")
            picks += Pick(MediaType.MOVIE, chosen.id, badge)
            return true
        }
        fun pickTv(
            candidates: List<com.shieldstream.tv.network.dto.TmdbTvDto>,
            badge: FeaturedBadge,
            allowExcluded: Boolean = false,
            predicate: (com.shieldstream.tv.network.dto.TmdbTvDto) -> Boolean = { true },
        ): Boolean {
            val chosen = candidates.firstOrNull {
                val pickKey = "TV:${it.id}"
                pickKey !in used && (allowExcluded || pickKey !in excludedKeys) && predicate(it)
            } ?: return false
            used.add("TV:${chosen.id}")
            picks += Pick(MediaType.TV, chosen.id, badge)
            return true
        }

        if (!pickMovie(popMovies, FeaturedBadge.NEW) { (it.release_date.orEmpty()) in recentLimit..today }) {
            pickTv(popTv, FeaturedBadge.NEW) { (it.first_air_date.orEmpty()) in recentLimit..today }
        }
        pickMovie(popMovies, FeaturedBadge.MOVIE_NOW)
        pickTv(popTv, FeaturedBadge.SERIES_NOW)
        if (!pickMovie(popMovies, FeaturedBadge.POPULAR)) {
            pickTv(popTv, FeaturedBadge.POPULAR)
        }
        if (!pickMovie(topMovies.sortedByDescending { it.vote_average }, FeaturedBadge.ACCLAIMED)) {
            if (!pickTv(topTv.sortedByDescending { it.vote_average }, FeaturedBadge.ACCLAIMED)) {
                if (!pickMovie(topMovies, FeaturedBadge.ACCLAIMED, allowExcluded = true)) {
                    pickTv(topTv, FeaturedBadge.ACCLAIMED, allowExcluded = true)
                }
            }
        }
        if (picks.isEmpty()) {
            if (!pickMovie(popMovies + topMovies, FeaturedBadge.POPULAR, allowExcluded = true)) {
                pickTv(popTv + topTv, FeaturedBadge.POPULAR, allowExcluded = true)
            }
        }
        picks.take(5)
    }

    private suspend fun loadFeatured(pick: Pick): FeaturedItem? = loadFeaturedWithAge(pick)?.first

    private suspend fun loadFeaturedWithAge(pick: Pick): Pair<FeaturedItem, Int?>? =
        if (pick.type == MediaType.MOVIE) loadFeaturedMovie(pick) else loadFeaturedSeries(pick)

    private suspend fun loadFeaturedMovie(pick: Pick): Pair<FeaturedItem, Int?>? {
        val d = tmdb.movieDetails(pick.id, key, append = "images,translations,release_dates")
        val minAge = d.release_dates.minimumAge()
        val resolvedTitle = if (!Lang.isEnglish) spainSpanishTitle(d.translations) ?: d.title else d.title
        val item = FeaturedItem(
            item = CatalogItem(
                id = pick.id.toString(),
                imdbId = d.imdb_id,
                type = MediaType.MOVIE,
                title = resolvedTitle,
                overview = d.overview,
                posterUrl = d.poster_path?.let(TmdbImages::poster),
                backdropUrl = d.backdrop_path?.let(TmdbImages::backdrop) ?: return null,
                year = d.release_date?.take(4)?.toIntOrNull(),
                rating = d.vote_average.toFloat(),
                genres = d.genres.map { it.name },
                releaseDate = d.release_date,
                imdbRating = imdbRatings.lookupCached(MediaType.MOVIE, pick.id.toString(), d.imdb_id),
            ),
            badge = pick.badge,
            logoUrl = pickLogo(d.images, d.translations, resolvedTitle, d.original_title),
            genre = d.genres.firstOrNull()?.name,
            durationText = d.runtime?.takeIf { it > 0 }?.let { formatRuntime(it) },
            certification = certificationLabel(minAge),
        )
        return item to minAge
    }

    private suspend fun loadFeaturedSeries(pick: Pick): Pair<FeaturedItem, Int?>? {
        val d = tmdb.tvDetails(pick.id, key, append = "images,translations,content_ratings,external_ids")
        val seasons = d.seasons.count { it.season_number > 0 }.takeIf { it > 0 } ?: d.number_of_seasons
        val minAge = d.content_ratings.minimumAge()
        val resolvedTitle = if (!Lang.isEnglish) spainSpanishTitle(d.translations) ?: d.name else d.name
        val item = FeaturedItem(
            item = CatalogItem(
                id = pick.id.toString(),
                imdbId = d.external_ids?.imdb_id,
                type = MediaType.TV,
                title = resolvedTitle,
                overview = d.overview,
                posterUrl = d.poster_path?.let(TmdbImages::poster),
                backdropUrl = d.backdrop_path?.let(TmdbImages::backdrop) ?: return null,
                year = d.first_air_date?.take(4)?.toIntOrNull(),
                rating = d.vote_average.toFloat(),
                genres = d.genres.map { it.name },
                releaseDate = d.first_air_date,
                imdbRating = imdbRatings.lookupCached(MediaType.TV, pick.id.toString(), d.external_ids?.imdb_id),
            ),
            badge = pick.badge,
            logoUrl = pickLogo(d.images, d.translations, resolvedTitle, d.original_name),
            genre = d.genres.firstOrNull()?.name,
            durationText = seasons.takeIf { it > 0 }?.let { if (it == 1) texts.get(StringsR.string.data_1_season) else texts.get(StringsR.string.data_season_count, it) },
            certification = certificationLabel(minAge),
        )
        return item to minAge
    }

    private fun readPicks(raw: String?, week: String): List<Pick>? {
        if (raw == null) return null
        val parts = raw.split('|')
        if (parts.size < 2 || parts[0] != week) return null
        return parts.drop(1).mapNotNull { token ->
            val (type, id, badge) = token.split(':').takeIf { it.size == 3 } ?: return@mapNotNull null
            Pick(
                type = runCatching { MediaType.valueOf(type) }.getOrNull() ?: return@mapNotNull null,
                id = id.toIntOrNull() ?: return@mapNotNull null,
                badge = runCatching { FeaturedBadge.valueOf(badge) }.getOrNull() ?: return@mapNotNull null,
            )
        }.takeIf { it.isNotEmpty() }
    }

    private fun writePicks(week: String, picks: List<Pick>) =
        week + "|" + picks.joinToString("|") { "${it.type.name}:${it.id}:${it.badge.name}" }

    private fun weekKey(): String {
        val c = Calendar.getInstance(Locale("es", "ES"))
        c.firstDayOfWeek = Calendar.MONDAY
        c.minimalDaysInFirstWeek = 4
        return "${c.get(Calendar.YEAR)}-W${c.get(Calendar.WEEK_OF_YEAR)}"
    }

    // =====================================================================================
    // =====================================================================================

    private data class Query(
        val genres: String? = null,
        val keyword: String? = null,
        val language: String? = null,
        val country: String? = null,
    )

    private data class Spec(val movie: Query?, val tv: Query?)

    private fun spec(category: Category): Spec = when (category) {
        Category.ACCLAIMED -> Spec(Query(), Query())
        Category.CLASSICS -> Spec(Query(), null)
        Category.DRAMAS -> Spec(Query("18"), Query("18"))
        Category.THRILLERS -> Spec(Query("53"), Query("9648"))
        Category.CRIME -> Spec(Query("80"), Query("80"))
        Category.ACTION -> Spec(Query("28"), Query("10759"))
        Category.BOOKS -> Spec(Query(keyword = "based on novel or book"), Query(keyword = "based on novel or book"))
        Category.COMEDY -> Spec(Query("35"), Query("35"))
        Category.HALLOWEEN -> Spec(Query(keyword = "halloween"), Query(keyword = "halloween"))
        Category.REALITY -> Spec(null, Query("10764"))
        Category.FANTASY -> Spec(Query("14"), Query("10765"))
        Category.SCIFI -> Spec(Query("878"), Query("10765"))
        Category.ANIMATION -> Spec(Query("16"), Query("16"))
        Category.ROMANCE -> Spec(Query("10749"), Query(keyword = "romance"))
        Category.FAMILY -> Spec(Query("10751"), Query("10751"))
        Category.ANIME -> Spec(Query("16", language = "ja"), Query("16", language = "ja"))
        Category.DOCUMENTARY -> Spec(Query("99"), Query("99"))
        Category.ASTROLOGY -> Spec(Query(keyword = "astrology"), Query(keyword = "astrology"))
        Category.STANDUP -> Spec(Query(keyword = "stand-up comedy"), Query(keyword = "stand-up comedy"))
        Category.MOODS -> Spec(null, null)
        Category.HORROR -> Spec(Query("27"), Query(keyword = "horror"))
        Category.SPANISH -> Spec(Query(country = "ES"), Query(country = "ES"))
        Category.ADVENTURE -> Spec(Query("12"), Query("10759"))
        Category.MYSTERY -> Spec(Query("9648"), Query("9648"))
        Category.KIDS -> Spec(Query("16,10751"), Query("10762"))
        Category.KOREAN -> Spec(Query(country = "KR"), Query(country = "KR"))
        Category.TRUE_CRIME -> Spec(Query("99,80"), Query("99,80"))
        Category.WAR_HISTORY -> Spec(Query("10752|36"), Query("10768"))
        Category.WESTERN -> Spec(Query("37"), Query("37"))
        Category.MUSIC -> Spec(Query("10402"), null)
    }

    suspend fun categoryRows(category: Category, filter: HomeFilter): List<CatalogRow> = coroutineScope {
        val loaders: List<Pair<String, suspend () -> List<CatalogItem>>> = when (category) {
            Category.MOODS -> moodRows(filter)
            Category.ACCLAIMED -> acclaimedRows(filter)
            Category.CLASSICS -> classicRows(filter)
            else -> standardRows(category, filter)
        }
        loaders.mapIndexed { index, (title, load) ->
            async {
                runCatching {
                    val items = load().filter { it.posterUrl != null }.distinctBy { it.key }
                    CatalogRow(id = "cat_${category.name}_$index", title = title, items = items)
                }.getOrNull()
            }
        }.awaitAll().filterNotNull().filter { it.items.isNotEmpty() }
    }

    private fun acclaimedRows(filter: HomeFilter): List<Pair<String, suspend () -> List<CatalogItem>>> = when (filter) {
        HomeFilter.ALL, HomeFilter.DOCUMENTARIES -> listOf(
            texts.get(StringsR.string.data_top_rated) to suspend {
                mix(movies(Query(), acclaimed(500)), series(Query(), acclaimed(150)))
            },
            texts.get(StringsR.string.data_acclaimed_movies) to suspend { movies(Query(), acclaimed(500), page = 2) },
            texts.get(StringsR.string.data_acclaimed_tv_shows) to suspend { series(Query(), acclaimed(150), page = 2) },
            texts.get(StringsR.string.data_more_gems_to_discover) to suspend {
                mix(movies(Query(), acclaimed(500), page = 3), series(Query(), acclaimed(150), page = 3))
            },
        )
        HomeFilter.MOVIES -> listOf(
            texts.get(StringsR.string.data_acclaimed_movies) to suspend { movies(Query(), acclaimed(500)) },
            texts.get(StringsR.string.data_more_acclaimed_movies) to suspend { movies(Query(), acclaimed(500), page = 2) },
            texts.get(StringsR.string.data_gems_to_discover) to suspend { movies(Query(), acclaimed(500), page = 3) },
        )
        HomeFilter.TV -> listOf(
            texts.get(StringsR.string.data_acclaimed_tv_shows) to suspend { series(Query(), acclaimed(150)) },
            texts.get(StringsR.string.data_more_acclaimed_tv_shows) to suspend { series(Query(), acclaimed(150), page = 2) },
            texts.get(StringsR.string.data_gems_to_discover) to suspend { series(Query(), acclaimed(150), page = 3) },
        )
    }

    private fun classicRows(filter: HomeFilter): List<Pair<String, suspend () -> List<CatalogItem>>> {
        if (filter == HomeFilter.TV || filter == HomeFilter.DOCUMENTARIES) return emptyList()
        return listOf(
            texts.get(StringsR.string.data_classic_movies) to suspend { movies(Query(), CLASSIC_MOVIES) },
            texts.get(StringsR.string.data_more_classic_movies) to suspend { movies(Query(), CLASSIC_MOVIES, page = 2) },
            texts.get(StringsR.string.data_classics_to_discover) to suspend { movies(Query(), CLASSIC_MOVIES, page = 3) },
        )
    }

    private fun standardRows(category: Category, filter: HomeFilter): List<Pair<String, suspend () -> List<CatalogItem>>> {
        val s = spec(category)
        val movie = s.movie.takeIf { filter != HomeFilter.TV }
        val tv = s.tv.takeIf { filter != HomeFilter.MOVIES }
        val rows = ArrayList<Pair<String, suspend () -> List<CatalogItem>>>()
        val today = isoDate(Date())
        if (movie != null && tv != null) {
            rows += texts.get(StringsR.string.data_most_popular) to suspend { mix(movies(movie, POPULAR), series(tv, POPULAR)) }
            rows += texts.get(StringsR.string.data_movies) to suspend { movies(movie, POPULAR, page = 2) }
            rows += texts.get(StringsR.string.data_tv_shows) to suspend { series(tv, POPULAR, page = 2) }
            rows += texts.get(StringsR.string.data_top_rated) to suspend { mix(movies(movie, topRated(500)), series(tv, topRated(150))) }
            rows += texts.get(StringsR.string.data_new_releases) to suspend { mix(movies(movie, newest(today, movie = true)), series(tv, newest(today, movie = false))) }
            rows += texts.get(StringsR.string.data_more_to_discover) to suspend { mix(movies(movie, POPULAR, page = 3), series(tv, POPULAR, page = 3)) }
        } else if (movie != null) {
            rows += texts.get(StringsR.string.data_most_popular) to suspend { movies(movie, POPULAR) }
            rows += texts.get(StringsR.string.data_top_rated) to suspend { movies(movie, topRated(500)) }
            rows += texts.get(StringsR.string.data_new_releases) to suspend { movies(movie, newest(today, movie = true)) }
            rows += texts.get(StringsR.string.data_most_popular_60061e) to suspend { movies(movie, POPULAR, page = 2) }
            rows += texts.get(StringsR.string.data_more_to_discover) to suspend { movies(movie, POPULAR, page = 3) }
        } else if (tv != null) {
            rows += texts.get(StringsR.string.data_most_popular) to suspend { series(tv, POPULAR) }
            rows += texts.get(StringsR.string.data_top_rated) to suspend { series(tv, topRated(150)) }
            rows += texts.get(StringsR.string.data_new_releases) to suspend { series(tv, newest(today, movie = false)) }
            rows += texts.get(StringsR.string.data_most_popular_60061e) to suspend { series(tv, POPULAR, page = 2) }
            rows += texts.get(StringsR.string.data_more_to_discover) to suspend { series(tv, POPULAR, page = 3) }
        }
        return rows
    }

    private fun moodRows(filter: HomeFilter): List<Pair<String, suspend () -> List<CatalogItem>>> {
        val moods = listOf(
            Triple(texts.get(StringsR.string.data_for_a_laugh), Query("35"), Query("35")),
            Triple(texts.get(StringsR.string.data_feel_the_emotion), Query("18,10749"), Query("18")),
            Triple(texts.get(StringsR.string.data_on_the_edge_of_your_seat), Query("53"), Query("9648|80")),
            Triple(texts.get(StringsR.string.data_for_a_scare), Query("27"), Query("9648,10765")),
            Triple(texts.get(StringsR.string.data_to_unwind), Query("16|10751"), Query("16|10751")),
            Triple(texts.get(StringsR.string.data_to_daydream), Query("14|12"), Query("10765")),
            Triple(texts.get(StringsR.string.data_food_for_thought), Query("99|36"), Query("99")),
        )
        return moods.map { (title, movie, tv) ->
            title to suspend {
                when (filter) {
                    HomeFilter.MOVIES -> movies(movie, POPULAR)
                    HomeFilter.TV -> series(tv, POPULAR)
                    HomeFilter.ALL, HomeFilter.DOCUMENTARIES -> mix(movies(movie, POPULAR), series(tv, POPULAR))
                }
            }
        }
    }

    private suspend fun movies(q: Query, extra: Map<String, String>, page: Int = 1): List<CatalogItem> {
        val p = params(q, extra, page) ?: return emptyList()
        return tmdb.discoverMovieQuery(key, p).results.map { it.toCatalogItem() }
    }

    private suspend fun series(q: Query, extra: Map<String, String>, page: Int = 1): List<CatalogItem> {
        val p = params(q, extra, page) ?: return emptyList()
        return tmdb.discoverTvQuery(key, p).results.map { it.toCatalogItem() }
    }

    private suspend fun params(q: Query, extra: Map<String, String>, page: Int): Map<String, String>? {
        val p = HashMap<String, String>()
        p["include_adult"] = "false"
        p["page"] = page.toString()
        q.genres?.let { p["with_genres"] = it }
        q.language?.let { p["with_original_language"] = it }
        q.country?.let { p["with_origin_country"] = it }
        q.keyword?.let { p["with_keywords"] = (keywordId(it) ?: return null).toString() }
        p.putAll(extra)
        return p
    }

    private suspend fun keywordId(name: String): Int? {
        keywordIds[name]?.let { return it }
        val results = tmdb.searchKeyword(key, name).results
        val id = (results.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: results.firstOrNull())?.id ?: return null
        keywordIds[name] = id
        return id
    }

    private fun mix(a: List<CatalogItem>, b: List<CatalogItem>): List<CatalogItem> {
        val out = ArrayList<CatalogItem>(a.size + b.size)
        for (i in 0 until maxOf(a.size, b.size)) {
            a.getOrNull(i)?.let { out += it }
            b.getOrNull(i)?.let { out += it }
        }
        return out
    }

    private fun topRated(minVotes: Int) = mapOf("sort_by" to "vote_average.desc", "vote_count.gte" to minVotes.toString())

    private fun acclaimed(minVotes: Int) = topRated(minVotes) + ("vote_average.gte" to "7.5")

    private fun newest(today: String, movie: Boolean) = if (movie) {
        mapOf("sort_by" to "primary_release_date.desc", "primary_release_date.lte" to today, "vote_count.gte" to "20")
    } else {
        mapOf("sort_by" to "first_air_date.desc", "first_air_date.lte" to today, "vote_count.gte" to "10")
    }

    // =====================================================================================
    // Utilidades
    // =====================================================================================

    private fun pickLogo(
        images: TmdbImagesDto?,
        translations: com.shieldstream.tv.network.dto.TmdbTranslationsDto? = null,
        localizedTitle: String? = null,
        originalTitle: String? = null,
    ): String? = TmdbImages.logo(images, Lang.current.code, translations, localizedTitle, originalTitle)

    /** Badge text for the featured carousel: "ALL"/"TP" or "13+". */
    private fun certificationLabel(minimumAge: Int?): String? = when (minimumAge) {
        null -> null
        0 -> texts.get(StringsR.string.data_all)
        else -> "$minimumAge+"
    }

    private fun formatRuntime(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> "$m min"
            m == 0 -> "$h h"
            else -> "$h h $m min"
        }
    }

    private fun isoDate(date: Date): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)

    private companion object {
        const val MAX_KIDS_FEATURED_CANDIDATES = 15
        const val KIDS_DOC_EXCLUDED_MOVIE_GENRES = "80,27,53,10752"
        const val KIDS_DOC_EXCLUDED_TV_GENRES = "80,27,53,10768"
        val POPULAR = mapOf("sort_by" to "popularity.desc", "vote_count.gte" to "30")
        val CLASSIC_MOVIES = mapOf(
            "sort_by" to "popularity.desc",
            "primary_release_date.lte" to "1999-12-31",
            "vote_average.gte" to "8.0",
            "vote_count.gte" to "500",
        )
    }
}
