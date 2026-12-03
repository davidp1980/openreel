package com.shieldstream.tv.domain

import com.shieldstream.tv.model.ImdbRating

interface ImdbRatingRepository {
    fun isReady(): Boolean
    suspend fun lookup(imdbId: String?): ImdbRating?
    suspend fun sync(force: Boolean = false): Boolean
}

object NoOpImdbRatingRepository : ImdbRatingRepository {
    override fun isReady(): Boolean = false
    override suspend fun lookup(imdbId: String?): ImdbRating? = null
    override suspend fun sync(force: Boolean): Boolean = false
}
