package com.shieldstream.tv.domain

import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.ImdbRating
import com.shieldstream.tv.model.MediaType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

interface ImdbRatingRepository {
    val revision: StateFlow<Int>

    fun isReady(): Boolean

    /** Strictly in-memory O(1) lookup, never touches disk or network. */
    fun peek(type: MediaType, tmdbId: String, imdbId: String? = null): ImdbRating?

    fun recordImdbId(type: MediaType, tmdbId: String, imdbId: String?)

    suspend fun lookup(imdbId: String?): ImdbRating?

    /** Resolves using [imdbId] or the persisted TMDB->IMDb map and local binary index; zero network. */
    suspend fun lookupCached(type: MediaType, tmdbId: String, imdbId: String? = null): ImdbRating?

    /** Uses cached mapping or fetches TMDB external_ids (bounded & deduplicated) and persists it. */
    suspend fun resolveForItem(item: CatalogItem): ImdbRating?

    suspend fun sync(force: Boolean = false): Boolean
}

object NoOpImdbRatingRepository : ImdbRatingRepository {
    override val revision: StateFlow<Int> = MutableStateFlow(0)
    override fun isReady(): Boolean = false
    override fun peek(type: MediaType, tmdbId: String, imdbId: String?): ImdbRating? = null
    override fun recordImdbId(type: MediaType, tmdbId: String, imdbId: String?) = Unit
    override suspend fun lookup(imdbId: String?): ImdbRating? = null
    override suspend fun lookupCached(type: MediaType, tmdbId: String, imdbId: String?): ImdbRating? = null
    override suspend fun resolveForItem(item: CatalogItem): ImdbRating? = null
    override suspend fun sync(force: Boolean): Boolean = false
}
