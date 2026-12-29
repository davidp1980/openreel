package com.shieldstream.tv.data.skip

import com.shieldstream.tv.domain.TimeRange
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IntroDbRepositoryTest {

    @Test
    fun `parse ignores open-ended intro and recap while keeping closed ranges and open outro`() = runTest {
        val repository = IntroDbRepository(OkHttpClient(), Json { ignoreUnknownKeys = true })
        val parse = IntroDbRepository::class.java.getDeclaredMethod("parse", String::class.java).apply {
            isAccessible = true
        }
        val body = """
            {
              "imdb_id": "tt1234567",
              "intro": { "start_ms": 10000 },
              "recap": { "start_sec": 0 },
              "outro": { "start_ms": 1800000 },
              "post_credits": { "start_ms": 1900000, "end_ms": 1950000 }
            }
        """.trimIndent()

        val result = parse.invoke(repository, body) as com.shieldstream.tv.domain.SkipSegments

        assertNull(result.intro)
        assertNull(result.recap)
        assertEquals(TimeRange(1_800_000L, Long.MAX_VALUE), result.outro)
        assertEquals(TimeRange(1_900_000L, 1_950_000L), result.postCredits)
    }

    @Test
    fun `parse keeps closed intro and recap ranges`() {
        val repository = IntroDbRepository(OkHttpClient(), Json { ignoreUnknownKeys = true })
        val parse = IntroDbRepository::class.java.getDeclaredMethod("parse", String::class.java).apply {
            isAccessible = true
        }
        val body = """
            {
              "imdb_id": "tt1234567",
              "intro": { "start_ms": 10000, "end_ms": 90000 },
              "recap": { "start_sec": 0, "end_sec": 45 }
            }
        """.trimIndent()

        val result = parse.invoke(repository, body) as com.shieldstream.tv.domain.SkipSegments

        assertEquals(TimeRange(10_000L, 90_000L), result.intro)
        assertEquals(TimeRange(0L, 45_000L), result.recap)
    }
}
