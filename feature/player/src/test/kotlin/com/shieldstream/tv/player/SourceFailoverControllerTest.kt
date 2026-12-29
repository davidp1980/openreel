package com.shieldstream.tv.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import com.shieldstream.tv.domain.ResolveState
import com.shieldstream.tv.domain.ResolveStreamUseCase
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.strings.R as StringsR
import com.shieldstream.tv.strings.Texts
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceFailoverControllerTest {

    @Test
    fun `resolve tries all sources in queue before failing`() = runTest {
        val fixture = Fixture(List(12) { source(id = "$it") })
        fixture.behavior = { source -> flowOf(ResolveState.Failed(source.id)) }

        val events = fixture.controller.resolve(0).toList()

        assertEquals((0 until 12).map { "$it" }, fixture.requested)
        assertEquals("none worked\n11", events.filterIsInstance<SourceResolutionEvent.Error>().single().message)
    }

    @Test
    fun `blocked failures do not consume an attempt`() = runTest {
        val fixture = Fixture(listOf(source(id = "blocked"), source(id = "working")))
        fixture.behavior = { source ->
            if (source.id == "blocked") {
                flowOf(ResolveState.Failed("blocked", blocked = true))
            } else {
                flowOf(ResolveState.Progress("loading"), ResolveState.Ready("url"))
            }
        }

        val events = fixture.controller.resolve(0).toList()

        assertEquals(listOf("blocked", "working"), fixture.requested)
        val ready = events.filterIsInstance<SourceResolutionEvent.Ready>().single()
        assertEquals(1, ready.index)
        assertEquals("url", ready.url)
        assertEquals(1, fixture.controller.queueIndex)
        assertEquals("source 2/2 loading", events.filterIsInstance<SourceResolutionEvent.Resolving>().single().message)
    }

    @Test
    fun `only not-cached failures produce the service-specific terminal error`() = runTest {
        val fixture = Fixture(
            listOf(
                source(id = "first", debrid = "TorBox"),
                source(id = "second", debrid = "TorBox"),
            ),
        )
        fixture.behavior = { source -> flowOf(ResolveState.Failed(source.id, notCached = true)) }

        val events = fixture.controller.resolve(0).toList()

        assertEquals("none cached TorBox.\nsecond", events.filterIsInstance<SourceResolutionEvent.Error>().single().message)
    }

    @Test
    fun `Spanish-first trusts filename ranking and does not interrupt playback`() = runTest {
        val fixture = Fixture(
            listOf(source(id = "original", title = "Spanish original"), source(id = "candidate", title = "Spanish")),
            spanishFirst = true,
        )
        fixture.behavior = { flowOf(ResolveState.Ready("original-url")) }
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkSpanishAudio(Player.STATE_READY, audioTracks("en"))
        assertEquals(SourceFailoverAction.Ignored, action)
    }

    @Test
    fun `Spanish-only playback stops when no source can be verified`() {
        val fixture = Fixture(listOf(source(title = "English")), spanishOnly = true, spanishFirst = true)

        val action = fixture.controller.checkSpanishAudio(Player.STATE_READY, audioTracks("en"))

        assertEquals(SourceFailoverAction.FatalError("no verified Spanish"), action)
        fixture.controller.onPlayerCreated()
        assertEquals(SourceFailoverAction.AudioAccepted, fixture.controller.checkSpanishAudio(Player.STATE_READY, audioTracks("es-MX")))
    }

    @Test
    fun `Spanish-only accepts untagged audio when release explicitly advertises Castellano`() {
        val fixture = Fixture(listOf(source(title = "Pelicula 1080p Castellano")), spanishOnly = true, spanishFirst = true)

        assertEquals(SourceFailoverAction.AudioAccepted, fixture.controller.checkSpanishAudio(Player.STATE_READY, audioTracks("und")))
    }

    @Test
    fun `short addon error video switches once to the next source`() = runTest {
        val fixture = Fixture(
            listOf(
                source(id = "slate", resolveUrl = "https://resolve.test", sizeBytes = 150_000_000),
                source(id = "next", resolveUrl = "https://resolve.test", sizeBytes = 150_000_000),
            ),
        )
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkErrorSlate(60_000)

        assertEquals(SourceFailoverAction.SwitchSource(1, "missing episode"), action)
        assertNull(fixture.controller.checkErrorSlate(60_000))
    }

    @Test
    fun `last source error slate returns FatalError when claimed bitrate is impossible`() = runTest {
        val fixture = Fixture(
            listOf(source(id = "slate", resolveUrl = "https://resolve.test", sizeBytes = 4_000_000_000L)),
        )
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkErrorSlate(10_000L)

        assertEquals(SourceFailoverAction.FatalError("missing source"), action)
    }

    @Test
    fun `last source allows legitimate short video with plausible bitrate`() = runTest {
        val fixture = Fixture(
            listOf(source(id = "short", resolveUrl = "https://resolve.test", sizeBytes = 150_000_000L)),
        )
        fixture.controller.resolve(0).toList()

        assertNull(fixture.controller.checkErrorSlate(60_000L))
    }

    @Test
    fun `open errors fail over only before playback has started`() = runTest {
        val fixture = Fixture(listOf(source(id = "first"), source(id = "second")))
        fixture.controller.resolve(0).toList()

        assertEquals(SourceFailoverAction.SwitchSource(1), fixture.controller.onSourceOpenError("IO_ERROR"))
        fixture.controller.everPlayed = true
        assertNull(fixture.controller.onSourceOpenError("IO_ERROR"))
    }

    @Test
    fun `unsupported audio tracks switch automatically to the next source up to limit`() = runTest {
        val fixture = Fixture(
            listOf(
                source(id = "s1"),
                source(id = "s2"),
                source(id = "s3"),
                source(id = "s4"),
                source(id = "s5"),
            ),
        )
        val unsupported = audioTracks("en", support = C.FORMAT_UNSUPPORTED_SUBTYPE)

        repeat(3) { step ->
            fixture.controller.resolve(step).toList()
            val action = fixture.controller.checkPlayableAudio(Player.STATE_READY, unsupported)
            assertEquals(SourceFailoverAction.SwitchSource(step + 1, "switching audio"), action)
        }

        fixture.controller.resolve(3).toList()
        val atLimit = fixture.controller.checkPlayableAudio(Player.STATE_READY, unsupported)
        assertEquals(SourceFailoverAction.Notice("no supported audio"), atLimit)
    }

    @Test
    fun `unsupported audio on the only source shows a notice instead of failing`() = runTest {
        val fixture = Fixture(listOf(source(id = "only")))
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkPlayableAudio(
            Player.STATE_READY,
            audioTracks("en", support = C.FORMAT_UNSUPPORTED_SUBTYPE),
        )

        assertEquals(SourceFailoverAction.Notice("no supported audio"), action)
    }

    @Test
    fun `supported audio tracks do not trigger audio failover`() = runTest {
        val fixture = Fixture(listOf(source(id = "first"), source(id = "second")))
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkPlayableAudio(Player.STATE_READY, audioTracks("en"))

        assertEquals(SourceFailoverAction.Ignored, action)
    }

    @Test
    fun `Spanish-only does not accept empty supported audio even when title advertises Castellano`() = runTest {
        val fixture = Fixture(
            listOf(source(id = "remux", title = "Pelicula 2160p Castellano TrueHD")),
            spanishOnly = true,
            spanishFirst = true,
        )
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkSpanishAudio(
            Player.STATE_READY,
            audioTracks("es", support = C.FORMAT_UNSUPPORTED_SUBTYPE),
        )

        assertEquals(SourceFailoverAction.FatalError("no verified Spanish"), action)
    }

    @Test
    fun `Spanish-only skips unsupported audio to the next Spanish candidate`() = runTest {
        val fixture = Fixture(
            listOf(
                source(id = "remux", title = "Pelicula 2160p Castellano TrueHD"),
                source(id = "english", title = "Movie 1080p English"),
                source(id = "castellano-ddp", title = "Pelicula 1080p Castellano DDP"),
            ),
            spanishOnly = true,
            spanishFirst = true,
        )
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkPlayableAudio(
            Player.STATE_READY,
            audioTracks("es", support = C.FORMAT_UNSUPPORTED_SUBTYPE),
        )

        assertEquals(SourceFailoverAction.SwitchSource(2, "switching audio"), action)
    }

    @Test
    fun `non-spanish-only mode switches away from russian-only track on english movie`() = runTest {
        val fixture = Fixture(
            queue = listOf(
                source(id = "rus", title = "Movie 2023 RUS"),
                source(id = "eng", title = "Movie 2023 1080p"),
            ),
            spanishOnly = false,
            spanishFirst = true,
            originalLanguage = "en",
            avoidForeignOnlyAudio = true,
        )
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkSpanishAudio(Player.STATE_READY, audioTracks("ru"))

        assertEquals(SourceFailoverAction.SwitchSource(1, "switching foreign dub"), action)
    }

    @Test
    fun `non-spanish-only mode keeps source when multi-track has english alongside russian`() = runTest {
        val fixture = Fixture(
            queue = listOf(
                source(id = "rus-eng", title = "Movie 2023 RUS ENG"),
                source(id = "eng", title = "Movie 2023 1080p"),
            ),
            spanishOnly = false,
            spanishFirst = false,
            originalLanguage = "en",
            avoidForeignOnlyAudio = true,
        )
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkSpanishAudio(Player.STATE_READY, audioTracks("ru", "eng"))

        assertEquals(SourceFailoverAction.Ignored, action)
    }

    @Test
    fun `non-spanish-only mode accepts russian audio when original language is russian`() = runTest {
        val fixture = Fixture(
            queue = listOf(source(id = "rus", title = "Come and See 1985")),
            spanishOnly = false,
            spanishFirst = false,
            originalLanguage = "ru",
            avoidForeignOnlyAudio = true,
        )
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkSpanishAudio(Player.STATE_READY, audioTracks("ru"))

        assertEquals(SourceFailoverAction.Ignored, action)
    }

    @Test
    fun `non-spanish-only mode ignores untagged tracks`() = runTest {
        val fixture = Fixture(
            queue = listOf(
                source(id = "und", title = "Movie 2023"),
                source(id = "eng", title = "Movie 2023 1080p"),
            ),
            spanishOnly = false,
            spanishFirst = false,
            originalLanguage = "en",
            avoidForeignOnlyAudio = true,
        )
        fixture.controller.resolve(0).toList()

        val action = fixture.controller.checkSpanishAudio(Player.STATE_READY, audioTracks("und"))

        assertEquals(SourceFailoverAction.Ignored, action)
    }

    private class Fixture(
        queue: List<StreamSource>,
        spanishOnly: Boolean = false,
        spanishFirst: Boolean = false,
        originalLanguage: String? = null,
        avoidForeignOnlyAudio: Boolean = false,
    ) {
        val requested = mutableListOf<String>()
        var behavior: (StreamSource) -> Flow<ResolveState> = { flowOf(ResolveState.Ready("url:${it.id}")) }
        private val resolver = mockk<ResolveStreamUseCase>()
        val controller = SourceFailoverController(
            queue = queue,
            resolveStreamUseCase = resolver,
            texts = TestTexts,
            spanishOnly = spanishOnly,
            spanishFirst = spanishFirst,
            originalLanguage = originalLanguage,
            avoidForeignOnlyAudio = avoidForeignOnlyAudio,
        )

        init {
            every { resolver.invoke(any()) } answers {
                val source = firstArg<StreamSource>()
                requested += source.id
                behavior(source)
            }
        }
    }

    private object TestTexts : Texts {
        override fun get(id: Int, vararg formatArgs: Any): String = when (id) {
            StringsR.string.player_queue_source -> "source ${formatArgs[0]}/${formatArgs[1]} "
            StringsR.string.player_none_of_the_sources_tried_worked -> "none worked"
            StringsR.string.player_none_of_the_sources_tried_is_cached -> "none cached "
            StringsR.string.player_no_other_working_spanish_source_back_to -> "fallback"
            StringsR.string.player_no_spanish_audio_trying_another_source -> "switching Spanish"
            StringsR.string.player_foreign_audio_trying_another_source -> "switching foreign dub"
            StringsR.string.player_no_sources_with_verified_spanish_audio_available -> "no verified Spanish"
            StringsR.string.player_this_source_has_no_spanish_audio -> "not Spanish"
            StringsR.string.player_no_supported_audio_trying_another_source -> "switching audio"
            StringsR.string.player_this_source_has_no_supported_audio -> "no supported audio"
            StringsR.string.player_that_source_doesn_t_have_the_episode -> "missing episode"
            StringsR.string.player_the_addon_couldn_t_find_this_source -> "missing source"
            StringsR.string.player_source_open_error -> "open ${formatArgs[0]}"
            else -> "text $id"
        }

        override fun quantity(id: Int, count: Int, vararg formatArgs: Any): String = "text $id"
    }

    private fun source(
        id: String = "source",
        title: String = "Source",
        debrid: String? = null,
        resolveUrl: String? = null,
        sizeBytes: Long = 1_000,
    ) = StreamSource(
        id = id,
        title = title,
        infoHash = id,
        fileIdx = null,
        magnet = "",
        quality = Quality.FHD_1080,
        hdrType = HdrType.SDR,
        sizeBytes = sizeBytes,
        seeders = 1,
        isCached = true,
        debrid = debrid,
        resolveUrl = resolveUrl,
    )

    private fun audioTracks(vararg languages: String, support: Int = C.FORMAT_HANDLED): Tracks {
        val groups = languages.mapIndexed { idx, language ->
            val format = Format.Builder()
                .setId("audio-$idx-$language")
                .setLanguage(language)
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .build()
            Tracks.Group(
                TrackGroup("audio-$idx", format),
                false,
                intArrayOf(support),
                booleanArrayOf(false),
            )
        }
        return Tracks(groups)
    }
}
