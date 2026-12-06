package com.shieldstream.tv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchRankingTest {

    @Test
    fun `short prefix ranks famous title above obscure exact-prefix short`() {
        val ranked = SearchRanking.rank(
            query = "mat",
            candidates = listOf(
                SearchCandidate("obscure-mat", title = "Mat", popularity = 0.8, voteCount = 2),
                SearchCandidate("matrix", title = "Matrix", originalTitle = "The Matrix", popularity = 95.0, voteCount = 26_000),
                SearchCandidate("matilda", title = "Matilda", popularity = 32.0, voteCount = 5_000),
            ),
        )

        assertEquals(listOf("matrix", "matilda", "obscure-mat"), ranked)
    }

    @Test
    fun `exact short famous title ranks above sequel`() {
        val ranked = SearchRanking.rank(
            query = "saw",
            candidates = listOf(
                SearchCandidate("saw2", title = "Saw II", popularity = 45.0, voteCount = 5_500),
                SearchCandidate("saw1", title = "Saw", popularity = 70.0, voteCount = 9_400),
            ),
        )

        assertEquals(listOf("saw1", "saw2"), ranked)
    }

    @Test
    fun `breaking ranks Breaking Bad above zero-vote obscure title`() {
        val ranked = SearchRanking.rank(
            query = "breaking",
            candidates = listOf(
                SearchCandidate("obscure", title = "Breaking", popularity = 0.4, voteCount = 0),
                SearchCandidate("breaking-bad", title = "Breaking Bad", popularity = 320.0, voteCount = 14_500),
            ),
        )

        assertEquals("breaking-bad", ranked.first())
    }

    @Test
    fun `matches English originalTitle when UI displays Spanish title`() {
        val ranked = SearchRanking.rank(
            query = "incep",
            candidates = listOf(
                SearchCandidate("other", title = "Incept", popularity = 1.2, voteCount = 3),
                SearchCandidate("origen", title = "Origen", originalTitle = "Inception", popularity = 110.0, voteCount = 36_000),
            ),
        )

        assertEquals("origen", ranked.first())
    }

    @Test
    fun `ignores leading articles and diacritics`() {
        val padrino = SearchRanking.rank(
            query = "padrino",
            candidates = listOf(
                SearchCandidate("other", title = "Padrino por accidente", popularity = 3.0, voteCount = 12),
                SearchCandidate("godfather", title = "El padrino", originalTitle = "The Godfather", popularity = 140.0, voteCount = 20_000),
            ),
        )
        assertEquals("godfather", padrino.first())

        val lotr = SearchRanking.rank(
            query = "senor anil",
            candidates = listOf(
                SearchCandidate("other", title = "Anillos perdidos", popularity = 1.0, voteCount = 2),
                SearchCandidate(
                    "lotr",
                    title = "El Señor de los Anillos: La comunidad del anillo",
                    originalTitle = "The Lord of the Rings: The Fellowship of the Ring",
                    popularity = 130.0,
                    voteCount = 25_000,
                ),
            ),
        )
        assertEquals("lotr", lotr.first())
    }

    @Test
    fun `multi-word prefix matches across leading article`() {
        val ranked = SearchRanking.rank(
            query = "dark kni",
            candidates = listOf(
                SearchCandidate("dark-shadow", title = "Dark Shadows", popularity = 25.0, voteCount = 7_000),
                SearchCandidate("tdk", title = "El caballero oscuro", originalTitle = "The Dark Knight", popularity = 120.0, voteCount = 32_000),
            ),
        )

        assertEquals("tdk", ranked.first())
    }
}
