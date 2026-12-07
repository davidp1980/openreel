package com.shieldstream.tv.data.repository

import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.network.dto.TmdbCastDto
import com.shieldstream.tv.network.dto.TmdbCombinedCreditsDto
import com.shieldstream.tv.network.dto.TmdbCreatorDto
import com.shieldstream.tv.network.dto.TmdbCreditsDto
import com.shieldstream.tv.network.dto.TmdbCrewDto
import com.shieldstream.tv.network.dto.TmdbImageDto
import com.shieldstream.tv.network.dto.TmdbImagesDto
import com.shieldstream.tv.network.dto.TmdbMovieDto
import com.shieldstream.tv.network.dto.TmdbPersonDto
import com.shieldstream.tv.network.dto.TmdbSearchResultDto
import com.shieldstream.tv.network.dto.TmdbTranslationDataDto
import com.shieldstream.tv.network.dto.TmdbTranslationDto
import com.shieldstream.tv.network.dto.TmdbTranslationsDto
import com.shieldstream.tv.network.dto.TmdbTvDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbMappersTest {

    @Test
    fun `movie and TV mappings share image URL and date rules`() {
        val movie = TmdbMovieDto(
            id = 1,
            title = "Movie",
            overview = "Overview",
            poster_path = "/poster.jpg",
            backdrop_path = "/backdrop.jpg",
            release_date = "2026-02-03",
            vote_average = 8.5,
        ).toCatalogItem()
        val tv = TmdbTvDto(
            id = 2,
            name = "Show",
            first_air_date = "2025-01-01",
        ).toCatalogItem()

        assertEquals(MediaType.MOVIE, movie.type)
        assertEquals("https://image.tmdb.org/t/p/w342/poster.jpg", movie.posterUrl)
        assertEquals("https://image.tmdb.org/t/p/w1280/backdrop.jpg", movie.backdropUrl)
        assertEquals(2026, movie.year)
        assertEquals("2026-02-03", movie.releaseDate)
        assertEquals(8.5f, movie.rating)
        assertEquals(MediaType.TV, tv.type)
        assertEquals(2025, tv.year)
        assertNull(tv.posterUrl)
    }

    @Test
    fun `search mapping rejects people and falls back to TV metadata`() {
        val show = TmdbSearchResultDto(
            id = 3,
            media_type = "tv",
            name = "Show",
            first_air_date = "2024-01-01",
        ).toCatalogItemOrNull()

        assertEquals(MediaType.TV, show?.type)
        assertEquals("Show", show?.title)
        assertEquals(2024, show?.year)
        assertNull(TmdbSearchResultDto(media_type = "person").toCatalogItemOrNull())
    }

    @Test
    fun `person mapping keeps movies and TV sorted by year and rejects other people`() {
        val person = TmdbPersonDto(
            id = 31,
            name = "Actor",
            biography = "Biography",
            profile_path = "/actor.jpg",
            combined_credits = TmdbCombinedCreditsDto(
                cast = listOf(
                    TmdbSearchResultDto(id = 1, media_type = "movie", title = "Old", release_date = "1999-01-01"),
                    TmdbSearchResultDto(id = 2, media_type = "tv", name = "New", first_air_date = "2026-01-01"),
                    TmdbSearchResultDto(id = 2, media_type = "tv", name = "New", first_air_date = "2026-01-01"),
                    TmdbSearchResultDto(id = 3, media_type = "person", name = "Other"),
                ),
            ),
        ).toPersonDetails()

        assertEquals("https://image.tmdb.org/t/p/w185/actor.jpg", person.profileUrl)
        assertEquals(listOf("New", "Old"), person.filmography.map { it.title })
        assertEquals(listOf(MediaType.TV, MediaType.MOVIE), person.filmography.map { it.type })
    }

    @Test
    fun `logo selection prefers the UI language and ignores SVG files`() {
        val images = TmdbImagesDto(
            logos = listOf(
                TmdbImageDto("/english.svg", "en", 100.0),
                TmdbImageDto("/english.png", "en", 10.0),
                TmdbImageDto("/spanish-low.png", "es", 2.0),
                TmdbImageDto("/spanish-high.png", "es", 8.0),
                TmdbImageDto("/none.png", null, 100.0),
            ),
        )

        assertEquals(
            "https://image.tmdb.org/t/p/w500/spanish-high.png",
            TmdbImages.logo(images, "es"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w500/english.png",
            TmdbImages.logo(images, "fr"),
        )
    }

    @Test
    fun `logo returns null when Spain and Latin America Spanish titles differ so text title is used`() {
        val images = TmdbImagesDto(
            logos = listOf(
                TmdbImageDto("/mi-pobre-angelito.png", "es", 10.0),
                TmdbImageDto("/home-alone.png", "en", 9.0),
            ),
        )
        val translations = TmdbTranslationsDto(
            listOf(
                TmdbTranslationDto("es", TmdbTranslationDataDto(title = "Solo en casa"), "ES"),
                TmdbTranslationDto("es", TmdbTranslationDataDto(title = "Mi pobre angelito"), "MX"),
                TmdbTranslationDto("en", TmdbTranslationDataDto(title = "Home Alone"), "US"),
            ),
        )

        assertNull(
            TmdbImages.logo(
                images = images,
                languageCode = "es",
                translations = translations,
                localizedTitle = "Solo en casa",
                originalTitle = "Home Alone",
            ),
        )
    }

    @Test
    fun `logo uses English logo when Spain title matches English title despite Latin America difference`() {
        val images = TmdbImagesDto(
            logos = listOf(
                TmdbImageDto("/la-isla-siniestra.png", "es", 10.0),
                TmdbImageDto("/shutter-island.png", "en", 8.0),
            ),
        )
        val translations = TmdbTranslationsDto(
            listOf(
                TmdbTranslationDto("es", TmdbTranslationDataDto(title = "Shutter Island"), "ES"),
                TmdbTranslationDto("es", TmdbTranslationDataDto(title = "La isla siniestra"), "MX"),
                TmdbTranslationDto("en", TmdbTranslationDataDto(title = "Shutter Island"), "US"),
            ),
        )

        assertEquals(
            "https://image.tmdb.org/t/p/w500/shutter-island.png",
            TmdbImages.logo(
                images = images,
                languageCode = "es",
                translations = translations,
                localizedTitle = "Shutter Island",
                originalTitle = "Shutter Island",
            ),
        )
    }

    @Test
    fun `logo keeps Spanish logo when Spain and Latin America titles match or LatAm title is blank`() {
        val images = TmdbImagesDto(
            logos = listOf(
                TmdbImageDto("/matrix-es.png", "es", 9.0),
                TmdbImageDto("/matrix-en.png", "en", 8.0),
            ),
        )
        val matchingTranslations = TmdbTranslationsDto(
            listOf(
                TmdbTranslationDto("es", TmdbTranslationDataDto(title = "Matrix"), "ES"),
                TmdbTranslationDto("es", TmdbTranslationDataDto(title = "Matrix"), "MX"),
            ),
        )
        val blankLatAmTranslations = TmdbTranslationsDto(
            listOf(
                TmdbTranslationDto("es", TmdbTranslationDataDto(title = "Matrix"), "ES"),
                TmdbTranslationDto("es", TmdbTranslationDataDto(title = ""), "MX"),
            ),
        )

        assertEquals(
            "https://image.tmdb.org/t/p/w500/matrix-es.png",
            TmdbImages.logo(images, "es", matchingTranslations, "Matrix", "The Matrix"),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w500/matrix-es.png",
            TmdbImages.logo(images, "es", blankLatAmTranslations, "Matrix", "The Matrix"),
        )
    }

    @Test
    fun `buildCastAndDirectors puts movie director first and merges role without duplicate ids`() {
        val credits = TmdbCreditsDto(
            cast = listOf(
                TmdbCastDto(id = 1, name = "John Travolta", character = "Vincent", order = 0),
                TmdbCastDto(id = 99, name = "Quentin Tarantino", character = "Jimmie", order = 5),
                TmdbCastDto(id = 2, name = "Samuel L. Jackson", character = "Jules", order = 1),
            ),
            crew = listOf(
                TmdbCrewDto(id = 50, name = "Lawrence Bender", job = "Producer", department = "Production"),
                TmdbCrewDto(id = 99, name = "Quentin Tarantino", job = "Director", department = "Directing", profile_path = "/qt.jpg"),
            ),
        )

        val result = buildCastAndDirectors(
            credits = credits,
            directorLabel = "Director",
            creatorLabel = "Creador",
        )

        assertEquals(listOf(99, 1, 2), result.map { it.id })
        assertEquals("Director · Jimmie", result.first().character)
        assertEquals("https://image.tmdb.org/t/p/w185/qt.jpg", result.first().profileUrl)
        assertEquals(3, result.map { it.id }.toSet().size)
    }

    @Test
    fun `buildCastAndDirectors puts TV creators first and falls back to director when creators empty`() {
        val creditsWithCrewDirector = TmdbCreditsDto(
            cast = listOf(
                TmdbCastDto(id = 10, name = "Actor", character = "Lead", order = 0),
            ),
            crew = listOf(
                TmdbCrewDto(id = 20, name = "Pilot Director", job = "Director", department = "Directing"),
            ),
        )
        val creators = listOf(
            TmdbCreatorDto(id = 30, name = "Vince Gilligan", profile_path = "/vg.jpg"),
        )

        val withCreators = buildCastAndDirectors(
            credits = creditsWithCrewDirector,
            creators = creators,
            directorLabel = "Director",
            creatorLabel = "Creador",
        )
        assertEquals(listOf(30, 10), withCreators.map { it.id })
        assertEquals("Creador", withCreators.first().character)

        val withoutCreators = buildCastAndDirectors(
            credits = creditsWithCrewDirector,
            creators = emptyList(),
            directorLabel = "Director",
            creatorLabel = "Creador",
        )
        assertEquals(listOf(20, 10), withoutCreators.map { it.id })
        assertEquals("Director", withoutCreators.first().character)
    }

    @Test
    fun `person filmography includes directing crew, filters talk news self noise, sorts by date desc, and keeps up to 200`() {
        val manyMovies = (1..120).map { i ->
            TmdbSearchResultDto(
                id = 1000 + i,
                media_type = "movie",
                title = "Movie $i",
                release_date = "2020-01-01",
                vote_count = 100 + i,
                popularity = 10.0,
                order = 2,
            )
        }
        val person = TmdbPersonDto(
            id = 500,
            name = "Multi Talent",
            known_for_department = "Directing",
            combined_credits = TmdbCombinedCreditsDto(
                cast = listOf(
                    // Should be excluded: Talk show, News, and Self/Himself cameos
                    TmdbSearchResultDto(id = 1, media_type = "tv", name = "Late Night", first_air_date = "2025-01-01", genre_ids = listOf(10767), character = "Self", vote_count = 500, popularity = 50.0),
                    TmdbSearchResultDto(id = 2, media_type = "tv", name = "Evening News", first_air_date = "2025-01-01", genre_ids = listOf(10763), character = "Guest", vote_count = 500, popularity = 50.0),
                    TmdbSearchResultDto(id = 3, media_type = "movie", title = "Making Of", release_date = "2024-01-01", character = "Himself (Archive Footage)", vote_count = 200, popularity = 20.0),
                    TmdbSearchResultDto(id = 4, media_type = "movie", title = "Entrevista", release_date = "2024-01-01", character = "Él mismo", vote_count = 200, popularity = 20.0),
                    // Newest valid entry (2025-02-01)
                    TmdbSearchResultDto(id = 5, media_type = "tv", name = "Cameo Series", first_air_date = "2025-02-01", vote_count = 150, popularity = 12.0, episode_count = 1, order = 12),
                    // Same title as directing crew entry to test deduplication (1994-05-21)
                    TmdbSearchResultDto(id = 6, media_type = "movie", title = "Signature Film", release_date = "1994-05-21", vote_count = 25000, popularity = 80.0, order = 5),
                    // Unreleased blank-date entry should be placed at the very end
                    TmdbSearchResultDto(id = 7, media_type = "movie", title = "Future TBA", release_date = "", vote_count = 0, popularity = 0.5),
                ) + manyMovies,
                crew = listOf(
                    TmdbSearchResultDto(id = 6, media_type = "movie", title = "Signature Film", release_date = "1994-05-21", vote_count = 25000, popularity = 80.0, job = "Director", department = "Directing"),
                    TmdbSearchResultDto(id = 8, media_type = "movie", title = "Directed Classic", release_date = "1992-01-21", vote_count = 12000, popularity = 40.0, job = "Director", department = "Directing"),
                    TmdbSearchResultDto(id = 9, media_type = "tv", name = "Talk Crew", first_air_date = "2024-01-01", genre_ids = listOf(10767), job = "Director", department = "Directing", vote_count = 999),
                ),
            ),
        ).toPersonDetails()

        val titles = person.filmography.map { it.title }
        assertTrue(person.filmography.size > 80)
        assertEquals(124, person.filmography.size)
        assertEquals(1, titles.count { it == "Signature Film" })
        assertTrue("Directed Classic" in titles)
        assertTrue("Late Night" !in titles)
        assertTrue("Evening News" !in titles)
        assertTrue("Making Of" !in titles)
        assertTrue("Entrevista" !in titles)
        assertTrue("Talk Crew" !in titles)
        assertEquals("Cameo Series", titles.first())
        assertEquals("Movie 120", titles[1])
        assertEquals("Signature Film", titles[121])
        assertEquals("Directed Classic", titles[122])
        assertEquals("Future TBA", titles.last())
    }
}
