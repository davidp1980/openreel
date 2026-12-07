package com.shieldstream.tv.data.repository

import com.shieldstream.tv.domain.AgeRatings
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.CastMember
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.PersonDetails
import com.shieldstream.tv.network.dto.TmdbCastDto
import com.shieldstream.tv.network.dto.TmdbContentRatingsDto
import com.shieldstream.tv.network.dto.TmdbCreatorDto
import com.shieldstream.tv.network.dto.TmdbCreditsDto
import com.shieldstream.tv.network.dto.TmdbImageDto
import com.shieldstream.tv.network.dto.TmdbImagesDto
import com.shieldstream.tv.network.dto.TmdbMovieDto
import com.shieldstream.tv.network.dto.TmdbPersonDto
import com.shieldstream.tv.network.dto.TmdbReleaseDatesDto
import com.shieldstream.tv.network.dto.TmdbSearchResultDto
import com.shieldstream.tv.network.dto.TmdbTranslationsDto
import com.shieldstream.tv.network.dto.TmdbTvDto
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln
import kotlin.math.max

internal object TmdbImages {
    private const val ROOT = "https://image.tmdb.org/t/p"

    fun poster(path: String) = "$ROOT/w342$path"
    fun backdrop(path: String) = "$ROOT/w1280$path"
    fun still(path: String) = "$ROOT/w300$path"
    fun profile(path: String) = "$ROOT/w185$path"

    fun logo(
        images: TmdbImagesDto?,
        languageCode: String,
        translations: TmdbTranslationsDto? = null,
        localizedTitle: String? = null,
        originalTitle: String? = null,
    ): String? {
        val valid = images?.logos.orEmpty()
            .filter { it.file_path.isNotBlank() && !it.file_path.endsWith(".svg", ignoreCase = true) }
        if (valid.isEmpty()) return null

        val best = if (languageCode == "es" && hasRegionalSpanishTitleConflict(translations, localizedTitle)) {
            val esNorm = normalizeTitleForComparison(spainSpanishTitle(translations) ?: localizedTitle.orEmpty())
            val refNorms = listOfNotNull(englishTranslationTitle(translations), originalTitle)
                .map(::normalizeTitleForComparison)
                .filter { it.isNotBlank() }
            if (esNorm.isNotBlank() && esNorm in refNorms) {
                valid.filter { it.iso_639_1 == "en" || it.iso_639_1 == null }
                    .sortedWith(
                        compareBy<TmdbImageDto> { if (it.iso_639_1 == "en") 0 else 1 }
                            .thenByDescending { it.vote_average },
                    )
                    .firstOrNull()
            } else {
                // TMDB tags both Spain and Latin America logos as "es" without country; fall back
                // to the Spain Spanish text title rather than risking the wrong regional logo.
                null
            }
        } else {
            valid.sortedWith(
                compareBy<TmdbImageDto> {
                    when (it.iso_639_1) {
                        languageCode -> 0
                        "en" -> 1
                        null -> 2
                        else -> 3
                    }
                }.thenByDescending { it.vote_average },
            ).firstOrNull()
        }
        return best?.let { "$ROOT/w500${it.file_path}" }
    }
}

internal fun spainSpanishTitle(translations: TmdbTranslationsDto?): String? =
    translations?.translations
        ?.firstOrNull {
            it.iso_639_1.equals("es", ignoreCase = true) && it.iso_3166_1.equals("ES", ignoreCase = true)
        }
        ?.data
        ?.let { it.title ?: it.name }
        ?.takeIf { it.isNotBlank() }

internal fun englishTranslationTitle(translations: TmdbTranslationsDto?): String? {
    val entries = translations?.translations.orEmpty()
        .filter { it.iso_639_1.equals("en", ignoreCase = true) }
    val preferred = entries.firstOrNull {
        it.iso_3166_1.equals("US", ignoreCase = true) &&
            !(it.data?.title ?: it.data?.name).isNullOrBlank()
    } ?: entries.firstOrNull { !(it.data?.title ?: it.data?.name).isNullOrBlank() }
    return preferred?.data?.let { it.title ?: it.name }?.takeIf { it.isNotBlank() }
}

internal fun hasRegionalSpanishTitleConflict(
    translations: TmdbTranslationsDto?,
    localizedTitle: String?,
): Boolean {
    val esTitle = spainSpanishTitle(translations) ?: localizedTitle?.takeIf { it.isNotBlank() } ?: return false
    val esNorm = normalizeTitleForComparison(esTitle)
    if (esNorm.isBlank()) return false
    return translations?.translations.orEmpty().any { t ->
        if (!t.iso_639_1.equals("es", ignoreCase = true) || t.iso_3166_1.equals("ES", ignoreCase = true)) {
            return@any false
        }
        val otherTitle = t.data?.let { it.title ?: it.name }?.takeIf { it.isNotBlank() } ?: return@any false
        val otherNorm = normalizeTitleForComparison(otherTitle)
        otherNorm.isNotBlank() && otherNorm != esNorm
    }
}

private fun normalizeTitleForComparison(raw: String): String {
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
    val withoutMarks = COMBINING_MARKS.replace(decomposed, "").lowercase(Locale.ROOT)
    return NON_ALNUM_RUN.replace(withoutMarks, " ").trim()
}

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val NON_ALNUM_RUN = Regex("[^a-z0-9]+")

internal fun TmdbCastDto.toCastMember() = CastMember(
    id = id,
    name = name,
    character = character,
    profileUrl = profile_path?.let(TmdbImages::profile),
)

private data class LeadingPerson(
    val id: Int,
    val name: String,
    val role: String,
    val profileUrl: String?,
)

internal fun buildCastAndDirectors(
    credits: TmdbCreditsDto?,
    creators: List<TmdbCreatorDto> = emptyList(),
    directorLabel: String,
    creatorLabel: String,
    maxActors: Int = 20,
): List<CastMember> {
    val leaders = if (creators.isNotEmpty()) {
        creators.map { creator ->
            LeadingPerson(
                id = creator.id,
                name = creator.name,
                role = creatorLabel,
                profileUrl = creator.profile_path?.let(TmdbImages::profile),
            )
        }
    } else {
        credits?.crew.orEmpty()
            .filter { it.job.equals("Director", ignoreCase = true) }
            .map { member ->
                LeadingPerson(
                    id = member.id,
                    name = member.name,
                    role = directorLabel,
                    profileUrl = member.profile_path?.let(TmdbImages::profile),
                )
            }
    }.filter { it.id > 0 && it.name.isNotBlank() }
        .distinctBy { it.id }
        .take(3)

    val actors = credits?.cast.orEmpty()
        .sortedBy { it.order }
        .take(maxActors)
        .map { it.toCastMember() }
    val actorsById = actors.associateBy { it.id }
    val seenIds = LinkedHashSet<Int>()
    val result = ArrayList<CastMember>(leaders.size + actors.size)

    for (leader in leaders) {
        if (!seenIds.add(leader.id)) continue
        val actor = actorsById[leader.id]
        val combinedRole = if (actor != null && actor.character.isNotBlank()) {
            "${leader.role} · ${actor.character}"
        } else {
            leader.role
        }
        result.add(
            CastMember(
                id = leader.id,
                name = leader.name,
                character = combinedRole,
                profileUrl = leader.profileUrl ?: actor?.profileUrl,
            ),
        )
    }

    for (actor in actors) {
        if (seenIds.add(actor.id)) {
            result.add(actor)
        }
    }
    return result
}

private data class ScoredFilmographyItem(
    val item: CatalogItem,
    val score: Double,
)

internal fun TmdbPersonDto.toPersonDetails(): PersonDetails {
    val rawCast = combined_credits?.cast.orEmpty()
    val rawCrew = combined_credits?.crew.orEmpty()

    val filteredCast = rawCast.filter { dto ->
        val character = dto.character
        !isExcludedFilmographyGenre(dto.genre_ids) &&
            !(GENRE_REALITY in dto.genre_ids && character.isNullOrBlank()) &&
            (character.isNullOrBlank() || !SELF_ROLE_REGEX.containsMatchIn(character))
    }

    val primaryCrew = rawCrew.filter { dto ->
        !isExcludedFilmographyGenre(dto.genre_ids) &&
            dto.job?.trim()?.lowercase(Locale.ROOT) in PRIMARY_CREW_JOBS
    }

    val includeSecondaryCrew = known_for_department.equals("Writing", ignoreCase = true) ||
        known_for_department.equals("Production", ignoreCase = true) ||
        known_for_department.equals("Creator", ignoreCase = true) ||
        (filteredCast.isEmpty() && primaryCrew.isEmpty())

    val filteredCrew = if (includeSecondaryCrew) {
        rawCrew.filter { dto ->
            val job = dto.job?.trim()?.lowercase(Locale.ROOT)
            !isExcludedFilmographyGenre(dto.genre_ids) &&
                (job in PRIMARY_CREW_JOBS || job in SECONDARY_CREW_JOBS)
        }
    } else {
        primaryCrew
    }

    val bestByKey = LinkedHashMap<String, ScoredFilmographyItem>()
    fun consider(dto: TmdbSearchResultDto, isCrew: Boolean) {
        val item = dto.toCatalogItemOrNull() ?: return
        val score = filmographyProminenceScore(dto, isCrew, known_for_department)
        val existing = bestByKey[item.key]
        if (existing == null || score > existing.score) {
            bestByKey[item.key] = ScoredFilmographyItem(item, score)
        }
    }

    filteredCast.forEach { consider(it, isCrew = false) }
    filteredCrew.forEach { consider(it, isCrew = true) }

    val filmography = bestByKey.values
        .sortedByDescending { it.score }
        .take(MAX_FILMOGRAPHY_ITEMS)
        .sortedWith(
            compareByDescending<ScoredFilmographyItem> { !it.item.releaseDate.isNullOrBlank() }
                .thenByDescending { it.item.releaseDate.orEmpty() }
                .thenByDescending { it.score }
                .thenBy { it.item.title },
        )
        .map { it.item }

    return PersonDetails(
        id = id,
        name = name,
        biography = biography,
        profileUrl = profile_path?.let(TmdbImages::profile),
        filmography = filmography,
    )
}

private fun isExcludedFilmographyGenre(genreIds: List<Int>): Boolean =
    GENRE_TALK in genreIds || GENRE_NEWS in genreIds

private fun filmographyProminenceScore(
    dto: TmdbSearchResultDto,
    isCrew: Boolean,
    knownForDepartment: String?,
): Double {
    var score = ln(1.0 + max(0, dto.vote_count)) * 3.0 +
        ln(1.0 + max(0.0, dto.popularity)) * 2.0
    if (isCrew) {
        val normalizedJob = dto.job?.trim()?.lowercase(Locale.ROOT)
        if (normalizedJob in PRIMARY_CREW_JOBS) {
            val isDirectingKnownFor = knownForDepartment.equals("Directing", ignoreCase = true) ||
                knownForDepartment.equals("Creator", ignoreCase = true)
            score += if (isDirectingKnownFor) 8.0 else 4.0
        }
    } else {
        val order = dto.order
        if (order != null && order in 0..4) {
            score += 3.0
        }
        if (dto.media_type == "tv") {
            when (dto.episode_count) {
                1 -> score -= 8.0
                2 -> score -= 5.0
            }
        }
    }
    if (dto.vote_count == 0 && dto.popularity < 5.0) {
        score -= 12.0
    }
    val rawDate = dto.release_date ?: dto.first_air_date
    if (rawDate.isNullOrBlank()) {
        score -= 6.0
    }
    return score
}

private const val GENRE_NEWS = 10763
private const val GENRE_REALITY = 10764
private const val GENRE_TALK = 10767
private val PRIMARY_CREW_JOBS = setOf("director", "co-director", "series director", "creator")
private val SECONDARY_CREW_JOBS = setOf(
    "writer",
    "screenplay",
    "story",
    "teleplay",
    "executive producer",
    "producer",
)
private val SELF_ROLE_REGEX = Regex(
    "\\b(self|himself|herself|themselves|host|co-host|guest|presenter|contestant|panelist|interviewee|archive footage|material de archivo|él mismo|el mismo|ella misma|sí mismo|si mismo|sí misma|si misma|ellos mismos|presentador|presentadora|invitado|invitada|concursante)\\b",
    RegexOption.IGNORE_CASE,
)

private const val MAX_FILMOGRAPHY_ITEMS = 200

internal fun TmdbMovieDto.toCatalogItem() = CatalogItem(
    id = id.toString(),
    imdbId = null,
    type = MediaType.MOVIE,
    title = title,
    overview = overview,
    posterUrl = poster_path?.let(TmdbImages::poster),
    backdropUrl = backdrop_path?.let(TmdbImages::backdrop),
    year = release_date?.take(4)?.toIntOrNull(),
    rating = vote_average.toFloat(),
    releaseDate = release_date,
)

internal fun TmdbTvDto.toCatalogItem() = CatalogItem(
    id = id.toString(),
    imdbId = null,
    type = MediaType.TV,
    title = name,
    overview = overview,
    posterUrl = poster_path?.let(TmdbImages::poster),
    backdropUrl = backdrop_path?.let(TmdbImages::backdrop),
    year = first_air_date?.take(4)?.toIntOrNull(),
    rating = vote_average.toFloat(),
    releaseDate = first_air_date,
)

internal fun TmdbSearchResultDto.toCatalogItemOrNull(): CatalogItem? {
    val type = when (media_type) {
        "movie" -> MediaType.MOVIE
        "tv" -> MediaType.TV
        else -> return null
    }
    return CatalogItem(
        id = id.toString(),
        imdbId = null,
        type = type,
        title = title ?: name ?: "",
        overview = overview,
        posterUrl = poster_path?.let(TmdbImages::poster),
        backdropUrl = backdrop_path?.let(TmdbImages::backdrop),
        year = (release_date ?: first_air_date)?.take(4)?.toIntOrNull(),
        rating = vote_average.toFloat(),
        releaseDate = release_date ?: first_air_date,
    )
}

/** Minimum age from a movie's `release_dates`: the first non-empty certification per country. */
internal fun TmdbReleaseDatesDto?.minimumAge(): Int? = AgeRatings.pick(AgeRatings.countries(Lang.isEnglish)) { country ->
    this?.results?.firstOrNull { it.iso_3166_1 == country }
        ?.release_dates?.map { it.certification.trim() }?.firstOrNull { it.isNotEmpty() }
}

/** Minimum age from a show's `content_ratings`. */
internal fun TmdbContentRatingsDto?.minimumAge(): Int? = AgeRatings.pick(AgeRatings.countries(Lang.isEnglish)) { country ->
    this?.results?.firstOrNull { it.iso_3166_1 == country }?.rating
}
