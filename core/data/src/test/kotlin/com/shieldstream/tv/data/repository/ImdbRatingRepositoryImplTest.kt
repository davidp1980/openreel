package com.shieldstream.tv.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.ImdbRating
import com.shieldstream.tv.model.MediaType
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImdbRatingRepositoryImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var indexFile: File
    private lateinit var idStore: ImdbIdStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("imdb_test", Context.MODE_PRIVATE).edit().clear().commit()
        indexFile = File(tempFolder.root, "imdb/ratings.bin")
        idStore = ImdbIdStore(File(tempFolder.root, "tmdb_imdb_ids.json"), writeDelayMs = 60_000L, maxEntries = 100)
    }

    @Test
    fun `lookup before sync returns null without caching miss, then syncs and caches`() = runTest {
        var now = 1_000_000L
        var requestCount = 0
        val payload = gzipBytes("tconst\taverageRating\tnumVotes\ntt0111161\t9.3\t2900000\n")
        val client = fakeClient { request ->
            requestCount++
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("ETag", "\"v1\"")
                .header("Last-Modified", "Thu, 03 Dec 2026 00:54:45 GMT")
                .body(payload.toResponseBody("application/octet-stream".toMediaType()))
                .build()
        }
        val repo = ImdbRatingRepositoryImpl(
            indexFile = indexFile,
            prefs = context.getSharedPreferences("imdb_test", Context.MODE_PRIVATE),
            client = client,
            idStore = idStore,
            fetchImdbId = { _, _ -> null },
            datasetUrl = "https://example.test/title.ratings.tsv.gz",
            clock = { now },
        )

        assertFalse(repo.isReady())
        assertEquals(0, repo.revision.value)
        assertNull(repo.lookup("tt0111161"))

        assertTrue(repo.sync())
        assertTrue(repo.isReady())
        assertEquals(1, repo.revision.value)
        assertEquals(1, requestCount)
        assertEquals(ImdbRating(9.3f, 2_900_000), repo.lookup("tt0111161"))
        assertEquals(ImdbRating(9.3f, 2_900_000), repo.peek(MediaType.MOVIE, "278", "tt0111161"))

        // Within 24 h window: skips network call.
        now += TimeUnit.HOURS.toMillis(6)
        assertTrue(repo.sync())
        assertEquals(1, requestCount)
    }

    @Test
    fun `sync sends conditional headers after interval and respects 304 and force`() = runTest {
        var now = 10_000_000L
        val seenEtags = mutableListOf<String?>()
        val seenModifiedSince = mutableListOf<String?>()
        var nextCode = 200
        var tsvBody = "tconst\taverageRating\tnumVotes\ntt0068646\t9.2\t2000000\n"

        val client = fakeClient { request ->
            seenEtags += request.header("If-None-Match")
            seenModifiedSince += request.header("If-Modified-Since")
            if (nextCode == 304) {
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(304)
                    .message("Not Modified")
                    .body(ByteArray(0).toResponseBody(null))
                    .build()
            } else {
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("ETag", "\"etag-1\"")
                    .header("Last-Modified", "Thu, 03 Dec 2026 01:00:00 GMT")
                    .body(gzipBytes(tsvBody).toResponseBody("application/octet-stream".toMediaType()))
                    .build()
            }
        }
        val repo = ImdbRatingRepositoryImpl(
            indexFile = indexFile,
            prefs = context.getSharedPreferences("imdb_test", Context.MODE_PRIVATE),
            client = client,
            idStore = idStore,
            fetchImdbId = { _, _ -> null },
            datasetUrl = "https://example.test/title.ratings.tsv.gz",
            clock = { now },
        )

        assertTrue(repo.sync())
        assertNull(seenEtags[0])
        assertNull(seenModifiedSince[0])

        // After 24 h: sends conditional headers and keeps data on 304.
        now += TimeUnit.HOURS.toMillis(25)
        nextCode = 304
        assertTrue(repo.sync())
        assertEquals("\"etag-1\"", seenEtags[1])
        assertEquals("Thu, 03 Dec 2026 01:00:00 GMT", seenModifiedSince[1])
        assertEquals(ImdbRating(9.2f, 2_000_000), repo.lookup("tt0068646"))

        // Force sync omits conditional headers and refreshes cached lookup.
        nextCode = 200
        tsvBody = "tconst\taverageRating\tnumVotes\ntt0068646\t9.4\t2100000\n"
        assertTrue(repo.sync(force = true))
        assertNull(seenEtags[2])
        assertNull(seenModifiedSince[2])
        assertEquals(2, repo.revision.value)
        assertEquals(ImdbRating(9.4f, 2_100_000), repo.lookup("tt0068646"))
    }

    @Test
    fun `resolveForItem fetches missing imdbId once, persists it, and skips before sync`() = runTest {
        val fetches = AtomicInteger(0)
        val payload = gzipBytes("tconst\taverageRating\tnumVotes\ntt0137523\t8.8\t2400000\n")
        val client = fakeClient { request ->
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(payload.toResponseBody("application/octet-stream".toMediaType()))
                .build()
        }
        val repo = ImdbRatingRepositoryImpl(
            indexFile = indexFile,
            prefs = context.getSharedPreferences("imdb_test", Context.MODE_PRIVATE),
            client = client,
            idStore = idStore,
            fetchImdbId = { type, id ->
                fetches.incrementAndGet()
                delay(20)
                if (type == MediaType.MOVIE && id == 550) "tt0137523" else null
            },
            datasetUrl = "https://example.test/title.ratings.tsv.gz",
        )
        val fightClub = CatalogItem("550", null, MediaType.MOVIE, "Fight Club", "", null, null, 1999, 8.4f)
        val noImdb = CatalogItem("999", null, MediaType.TV, "Unknown", "", null, null, 2026, null)

        // Before index is ready, do not call TMDB external_ids.
        assertNull(repo.resolveForItem(fightClub))
        assertEquals(0, fetches.get())

        assertTrue(repo.sync())

        // Concurrent calls for the same item deduplicate into one TMDB fetch.
        val results = (1..4).map { async { repo.resolveForItem(fightClub) } }.awaitAll()
        assertEquals(List(4) { ImdbRating(8.8f, 2_400_000) }, results)
        assertEquals(1, fetches.get())
        assertEquals("tt0137523", idStore.peek(MediaType.MOVIE, "550"))
        assertEquals(ImdbRating(8.8f, 2_400_000), repo.lookupCached(MediaType.MOVIE, "550", null))

        // Null external_id response is marked missing and not re-fetched.
        assertNull(repo.resolveForItem(noImdb))
        assertNull(repo.resolveForItem(noImdb))
        assertEquals(2, fetches.get())
    }

    private fun fakeClient(handler: (okhttp3.Request) -> Response): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()

    private fun gzipBytes(text: String): ByteArray = ByteArrayOutputStream().use { out ->
        GZIPOutputStream(out).use { gz -> gz.write(text.toByteArray(Charsets.US_ASCII)) }
        out.toByteArray()
    }
}
