package com.shieldstream.tv.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.shieldstream.tv.domain.ImdbRatingRepository
import com.shieldstream.tv.model.ImdbRating
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val datasetUrl: String = DATASET_URL,
    private val clock: () -> Long = System::currentTimeMillis,
) : ImdbRatingRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        client: OkHttpClient,
    ) : this(
        indexFile = File(File(context.filesDir, "imdb"), "ratings.bin"),
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        client = client,
    )

    private class CachedLookup(val rating: ImdbRating?)

    private val downloadClient = client.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val syncMutex = Mutex()
    private val cache = ConcurrentHashMap<Int, CachedLookup>()

    override fun isReady(): Boolean = ImdbRatingIndex.isValid(indexFile)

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
        const val MAX_CACHE_ENTRIES = 512
        val SYNC_INTERVAL_MS = TimeUnit.HOURS.toMillis(24)
    }
}
