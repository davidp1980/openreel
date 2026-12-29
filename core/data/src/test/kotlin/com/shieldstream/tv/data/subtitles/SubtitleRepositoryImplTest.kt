package com.shieldstream.tv.data.subtitles

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.model.ExternalSubtitle
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.PlaybackMedia
import com.shieldstream.tv.model.SubtitleQuery
import com.shieldstream.tv.strings.Texts
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SubtitleRepositoryImplTest {

    @Test
    fun `search throws IOException when a provider fails and no subtitles were returned`() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val http = SubtitleHttp(OkHttpClient())
        val failingProvider = mockk<OpenSubtitlesComProvider> {
            every { name } returns "OpenSubtitles.com"
            every { enabled } returns true
            coEvery { search(any()) } throws IOException("boom")
        }
        val emptyProvider = mockk<OpenSubtitlesProvider> {
            every { name } returns "OpenSubtitles"
            every { enabled } returns true
            coEvery { search(any()) } returns emptyList()
        }
        val disabledSubDl = mockk<SubDlProvider> {
            every { name } returns "SubDL"
            every { enabled } returns false
        }
        val texts = mockk<Texts>(relaxed = true) {
            every { get(any()) } returns "Not responding right now"
        }
        val repository = SubtitleRepositoryImpl(context, http, failingProvider, emptyProvider, disabledSubDl, texts)

        var threw: IOException? = null
        try {
            repository.search(query())
        } catch (e: IOException) {
            threw = e
        }

        assertTrue(threw != null && threw.message!!.contains("OpenSubtitles.com"))
    }

    @Test
    fun `download unpacks Latin-1 ZIP entry names containing tilde or accents`() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val server = MockWebServer()
        val zipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out, Charsets.ISO_8859_1).use { zip ->
                zip.putNextEntry(ZipEntry("Señor_Año_Español.srt"))
                zip.write("1\n00:00:01,000 --> 00:00:02,000\nHola\n".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            out.toByteArray()
        }
        server.enqueue(MockResponse().setBody(Buffer().write(zipBytes)))
        server.start()
        try {
            val http = SubtitleHttp(OkHttpClient())
            val openSubtitlesCom = mockk<OpenSubtitlesComProvider> {
                every { name } returns "OpenSubtitles.com"
                every { enabled } returns false
            }
            val openSubtitles = mockk<OpenSubtitlesProvider> {
                every { name } returns "OpenSubtitles"
                every { enabled } returns false
            }
            val subDl = mockk<SubDlProvider> {
                every { name } returns "SubDL"
                every { enabled } returns false
            }
            val texts = mockk<Texts>(relaxed = true)
            val repository = SubtitleRepositoryImpl(context, http, openSubtitlesCom, openSubtitles, subDl, texts)
            val sub = ExternalSubtitle(
                provider = "Other",
                id = "latin1-zip",
                language = "es",
                release = "Movie",
                downloadUrl = server.url("/sub.zip").toString(),
            )

            val downloaded = repository.download(sub, query())

            assertEquals("application/x-subrip", downloaded.mimeType)
            assertTrue(java.io.File(downloaded.path).readText().contains("Hola"))
        } finally {
            server.shutdown()
        }
    }

    private fun query() = SubtitleQuery(
        media = PlaybackMedia(type = MediaType.MOVIE, title = "Movie", imdbId = "tt1"),
        language = "es",
        fileName = "Movie.2024.1080p.mkv",
    )
}
