package com.shieldstream.tv.data.repository

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.shieldstream.tv.model.MediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistent TMDB -> IMDb ID cache (`cacheDir/tmdb_imdb_ids.json`) so rows, search, recommendations,
 * and calendar cards can resolve IMDb ratings locally after an item's IMDb ID is seen once.
 */
@Singleton
class ImdbIdStore internal constructor(
    private val file: File,
    private val writeDelayMs: Long,
    private val maxEntries: Int,
) {

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        file = File(context.cacheDir, "tmdb_imdb_ids.json"),
        writeDelayMs = WRITE_DELAY_MS,
        maxEntries = MAX_ENTRIES,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val entries = ConcurrentHashMap<String, String>()
    private val accessOrder = ConcurrentHashMap<String, Long>()
    private val sequence = AtomicLong(0L)
    private val missing: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    private val writeLock = Any()
    private var pendingWrite: Job? = null
    private val fileMutex = Mutex()

    private val loaded: Deferred<Unit> = scope.async(start = CoroutineStart.DEFAULT) {
        readFromDisk()
    }

    fun peek(type: MediaType, tmdbId: String): String? {
        val k = keyOf(type, tmdbId)
        val value = entries[k] ?: return null
        accessOrder[k] = sequence.incrementAndGet()
        return value
    }

    suspend fun get(type: MediaType, tmdbId: String): String? {
        loaded.await()
        return peek(type, tmdbId)
    }

    fun put(type: MediaType, tmdbId: String, imdbId: String) {
        val clean = imdbId.trim()
        if (clean.isEmpty()) return
        val k = keyOf(type, tmdbId)
        missing.remove(k)
        val existing = entries.put(k, clean)
        accessOrder[k] = sequence.incrementAndGet()
        if (existing != clean) {
            scheduleWrite()
        }
    }

    fun isKnownMissing(type: MediaType, tmdbId: String): Boolean =
        keyOf(type, tmdbId) in missing

    fun markMissing(type: MediaType, tmdbId: String) {
        missing.add(keyOf(type, tmdbId))
    }

    internal suspend fun flush() {
        loaded.await()
        synchronized(writeLock) {
            pendingWrite?.cancel()
            pendingWrite = null
        }
        writeToDisk()
    }

    private fun scheduleWrite() = synchronized(writeLock) {
        if (pendingWrite?.isActive == true) return@synchronized
        pendingWrite = scope.launch {
            delay(writeDelayMs)
            writeToDisk()
        }
    }

    private fun readFromDisk() {
        if (!file.exists()) return
        runCatching {
            val text = String(AtomicFile(file).readFully(), Charsets.UTF_8)
            val stored = json.decodeFromString(StoredImdbIds.serializer(), text)
            if (stored.version == VERSION) {
                for ((k, v) in stored.entries) {
                    if (v.isNotBlank() && !entries.containsKey(k)) {
                        entries[k] = v
                        if (!accessOrder.containsKey(k)) {
                            accessOrder[k] = sequence.incrementAndGet()
                        }
                    }
                }
            }
        }.onFailure { Log.w(TAG, "Ignoring unreadable IMDb ID cache: ${it.message}") }
    }

    private suspend fun writeToDisk() = fileMutex.withLock {
        val snapshot = entries.entries.map { it.key to it.value }
        val kept = if (snapshot.size <= maxEntries) {
            snapshot.toMap()
        } else {
            val ordered = snapshot
                .sortedByDescending { (k, _) -> accessOrder[k] ?: 0L }
                .take(maxEntries)
            val keptKeys = ordered.mapTo(HashSet(ordered.size)) { it.first }
            entries.keys.retainAll(keptKeys)
            accessOrder.keys.retainAll(keptKeys)
            ordered.toMap()
        }
        val bytes = json.encodeToString(StoredImdbIds.serializer(), StoredImdbIds(VERSION, kept))
            .toByteArray(Charsets.UTF_8)
        val atomic = AtomicFile(file)
        runCatching {
            file.parentFile?.mkdirs()
            val out = atomic.startWrite()
            try {
                out.write(bytes)
                atomic.finishWrite(out)
            } catch (e: Exception) {
                atomic.failWrite(out)
                throw e
            }
        }.onFailure { Log.w(TAG, "Could not save IMDb ID cache: ${it.message}") }
    }

    private companion object {
        const val TAG = "ImdbIdStore"
        const val VERSION = 1
        const val WRITE_DELAY_MS = 1_500L
        const val MAX_ENTRIES = 8_000

        fun keyOf(type: MediaType, tmdbId: String): String = "${type.name}:$tmdbId"
    }
}

@Serializable
internal data class StoredImdbIds(
    val version: Int,
    val entries: Map<String, String>,
)
