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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SubtitleRepositoryImplTest {

    @Test
    fun `search throws IOException when a provider fails and no subtitles were returned`() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val texts = mockk<Texts>(relaxed = true) {
            every { this@mockk.get(any(), *anyVararg()) } returns "Not responding right now"
        }
        val http = SubtitleHttp(OkHttpClient(), texts)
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
        val zipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out, Charsets.ISO_8859_1).use { zip ->
                zip.putNextEntry(ZipEntry("Señor_Año_Español.srt"))
                zip.write("1\n00:00:01,000 --> 00:00:02,000\nHola\n".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            out.toByteArray()
        }
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(zipBytes.toResponseBody("application/zip".toMediaType()))
                    .build()
            }
            .build()
        val texts = mockk<Texts>(relaxed = true)
        val http = SubtitleHttp(client, texts)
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
        val repository = SubtitleRepositoryImpl(context, http, openSubtitlesCom, openSubtitles, subDl, texts)
        val sub = ExternalSubtitle(
            provider = "Other",
            id = "latin1-zip",
            release = "Movie",
            language = "es",
            hearingImpaired = false,
            downloadUrl = "https://subs.test/sub.zip",
        )

        val downloaded = repository.download(sub, query())

        assertEquals("application/x-subrip", downloaded.mimeType)
        assertTrue(File(downloaded.path).readText().contains("Hola"))
    }

    private fun query() = SubtitleQuery(
        media = PlaybackMedia(
            type = MediaType.MOVIE,
            imdbId = "tt1",
            title = "Movie",
            originalTitle = "Movie",
            year = 2024,
        ),
        language = "es",
        fileName = "Movie.2024.1080p.mkv",
    )
}
