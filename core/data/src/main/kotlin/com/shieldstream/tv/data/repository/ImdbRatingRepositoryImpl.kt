package com.shieldstream.tv.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.domain.ImdbRatingRepository
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.ImdbRating
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.network.api.TmdbApi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ImdbRatingRepositoryImpl internal constructor(
    private val indexFile: File,
    private val prefs: SharedPreferences,
    client: OkHttpClient,
    private val idStore: ImdbIdStore,
    private val fetchImdbId: suspend (MediaType, Int) -> String?,
    private val datasetUrl: String = DATASET_URL,
    private val clock: () -> Long = System::currentTimeMillis,
) : ImdbRatingRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        client: OkHttpClient,
        tmdb: TmdbApi,
        tokenStore: TokenStore,
        idStore: ImdbIdStore,
    ) : this(
        indexFile = File(File(context.filesDir, "imdb"), "ratings.bin"),
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        client = client,
        idStore = idStore,
        fetchImdbId = { type, tmdbId ->
            val key = tokenStore.tmdbKey.orEmpty()
            if (key.isBlank()) {
                throw IllegalStateException("TMDB key missing")
            }
            when (type) {
                MediaType.TV -> tmdb.tvExternalIds(tmdbId, key).imdb_id
                MediaType.MOVIE -> tmdb.movieExternalIds(tmdbId, key).imdb_id
            }
        },
    )

    private class CachedLookup(val rating: ImdbRating?)

    private val downloadClient = client.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _revision = MutableStateFlow(0)
    override val revision: StateFlow<Int> = _revision.asStateFlow()

    private val syncMutex = Mutex()
    private val cache = ConcurrentHashMap<Int, CachedLookup>()
    private val externalIdSemaphore = Semaphore(EXTERNAL_ID_CONCURRENCY)
    private val resolveLocks = ConcurrentHashMap<String, Mutex>()

    override fun isReady(): Boolean = ImdbRatingIndex.isValid(indexFile)

    override fun peek(type: MediaType, tmdbId: String, imdbId: String?): ImdbRating? {
        val effectiveId = imdbId?.takeIf { it.isNotBlank() } ?: idStore.peek(type, tmdbId)
        val numericId = ImdbRatingIndex.parseImdbNumericId(effectiveId) ?: return null
        return cache[numericId]?.rating
    }

    override fun recordImdbId(type: MediaType, tmdbId: String, imdbId: String?) {
        val clean = imdbId?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (ImdbRatingIndex.parseImdbNumericId(clean) != null) {
            idStore.put(type, tmdbId, clean)
        }
    }

    override suspend fun lookup(imdbId: String?): ImdbRating? {
        val numericId = ImdbRatingIndex.parseImdbNumericId(imdbId) ?: return null
        cache[numericId]?.let { return it.rating }
        if (!isReady()) return null
        val found = withContext(Dispatchers.IO) {
            ImdbRatingIndex.lookup(indexFile, imdbId)
        }
        if (cache.size >= MAX_CACHE_ENTRIES) {
            cache.clear()
        }
        cache[numericId] = CachedLookup(found)
        return found
    }

    override suspend fun lookupCached(type: MediaType, tmdbId: String, imdbId: String?): ImdbRating? {
        recordImdbId(type, tmdbId, imdbId)
        val effectiveId = imdbId?.takeIf { ImdbRatingIndex.parseImdbNumericId(it) != null }
            ?: idStore.get(type, tmdbId)
            ?: return null
        return lookup(effectiveId)
    }

    override suspend fun resolveForItem(item: CatalogItem): ImdbRating? {
        if (!isReady()) return null
        lookupCached(item.type, item.id, item.imdbId)?.let { return it }
        val explicitNumeric = ImdbRatingIndex.parseImdbNumericId(item.imdbId)
        if (explicitNumeric != null) return null
        if (idStore.get(item.type, item.id) != null || idStore.isKnownMissing(item.type, item.id)) {
            return null
        }
        val tmdbNumericId = item.id.toIntOrNull() ?: return null
        val lockKey = item.key
        val resolvedImdbId = resolveLocks.getOrPut(lockKey) { Mutex() }.withLock {
            idStore.get(item.type, item.id)?.let { return@withLock it }
            if (idStore.isKnownMissing(item.type, item.id)) return@withLock null
            externalIdSemaphore.withPermit {
                try {
                    val fetched = fetchImdbId(item.type, tmdbNumericId)?.trim()?.takeIf { it.isNotEmpty() }
                    if (fetched != null && ImdbRatingIndex.parseImdbNumericId(fetched) != null) {
                        idStore.put(item.type, item.id, fetched)
                        fetched
                    } else {
                        idStore.markMissing(item.type, item.id)
                        null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "External ID lookup failed for ${item.key}: ${e.message}")
                    null
                }
            }
        }
        return resolvedImdbId?.let { lookup(it) }
    }

    override suspend fun sync(force: Boolean): Boolean = syncMutex.withLock {
        val now = clock()
        if (!force && isReady() && now - prefs.getLong(KEY_LAST_CHECKED, 0L) < SYNC_INTERVAL_MS) {
            return@withLock true
        }
        withContext(Dispatchers.IO) {
            val startedAtNs = System.nanoTime()
            val request = Request.Builder()
                .url(datasetUrl)
                .apply {
                    if (!force && isReady()) {
                        prefs.getString(KEY_ETAG, null)?.let { header("If-None-Match", it) }
                        prefs.getString(KEY_LAST_MODIFIED, null)?.let { header("If-Modified-Since", it) }
                    }
                }
                .build()
            try {
                downloadClient.newCall(request).execute().use { response ->
                    val checkedAt = clock()
                    if (response.code == 304) {
                        prefs.edit().putLong(KEY_LAST_CHECKED, checkedAt).apply()
                        Log.i(TAG, "Dataset unchanged (304 Not Modified)")
                        return@withContext true
                    }
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Dataset download failed with HTTP ${response.code}")
                        return@withContext false
                    }
                    val body = response.body ?: run {
                        Log.w(TAG, "Dataset download returned empty body")
                        return@withContext false
                    }
                    val count = body.byteStream().use { stream ->
                        ImdbRatingIndex.buildFromGzip(stream, indexFile)
                    }
                    if (count <= 0) {
                        Log.w(TAG, "Dataset contained no valid ratings")
                        return@withContext false
                    }
                    val etag = response.header("ETag")
                    val lastModified = response.header("Last-Modified")
                    prefs.edit().apply {
                        if (etag != null) putString(KEY_ETAG, etag) else remove(KEY_ETAG)
                        if (lastModified != null) putString(KEY_LAST_MODIFIED, lastModified) else remove(KEY_LAST_MODIFIED)
                        putLong(KEY_LAST_CHECKED, checkedAt)
                        putLong(KEY_LAST_UPDATED, checkedAt)
                        putInt(KEY_RECORD_COUNT, count)
                    }.apply()
                    cache.clear()
                    _revision.value += 1
                    val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAtNs)
                    Log.i(TAG, "Synced $count ratings in ${elapsedMs}ms")
                    true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Dataset sync failed: ${e.message}")
                false
            }
        }
    }

    private companion object {
        const val TAG = "ImdbRatings"
        const val DATASET_URL = "https://datasets.imdbws.com/title.ratings.tsv.gz"
        const val PREFS_NAME = "imdb_ratings_meta"
        const val KEY_ETAG = "etag"
        const val KEY_LAST_MODIFIED = "last_modified"
        const val KEY_LAST_CHECKED = "last_checked_at"
        const val KEY_LAST_UPDATED = "last_updated_at"
        const val KEY_RECORD_COUNT = "record_count"
        const val MAX_CACHE_ENTRIES = 4_096
        const val EXTERNAL_ID_CONCURRENCY = 4
        val SYNC_INTERVAL_MS = TimeUnit.HOURS.toMillis(24)
    }
}
