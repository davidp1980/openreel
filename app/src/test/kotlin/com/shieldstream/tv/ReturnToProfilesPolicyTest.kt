package com.shieldstream.tv

import com.shieldstream.tv.domain.NextEpisode
import com.shieldstream.tv.domain.SelectedContentHolder
import com.shieldstream.tv.model.CatalogItem
import com.shieldstream.tv.model.MediaType
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReturnToProfilesPolicyTest {

    @Test
    fun `turning TV screen off returns to profiles from every active screen except exempt routes`() {
        assertTrue(shouldReturnToProfiles("main", screenOff = true))
        assertTrue(shouldReturnToProfiles("details", screenOff = true))
        assertTrue(shouldReturnToProfiles("person/{personId}", screenOff = true))
        assertTrue(shouldReturnToProfiles("player", screenOff = true))
        assertTrue(shouldReturnToProfiles("minigame/{gameId}", screenOff = true))
        assertTrue(shouldReturnToProfiles("settings", screenOff = true))
        assertTrue(shouldReturnToProfiles("addons", screenOff = true))

        assertFalse(shouldReturnToProfiles("profiles", screenOff = true))
        assertFalse(shouldReturnToProfiles("setup", screenOff = true))
        assertFalse(shouldReturnToProfiles("phone_setup", screenOff = true))
        assertFalse(shouldReturnToProfiles(null, screenOff = true))
    }

    @Test
    fun `leaving to background returns to profiles from content screens but not settings`() {
        assertTrue(shouldReturnToProfiles("main", screenOff = false))
        assertTrue(shouldReturnToProfiles("details", screenOff = false))
        assertTrue(shouldReturnToProfiles("person/{personId}", screenOff = false))
        assertTrue(shouldReturnToProfiles("player", screenOff = false))
        assertTrue(shouldReturnToProfiles("minigame/{gameId}", screenOff = false))

        assertFalse(shouldReturnToProfiles("settings", screenOff = false))
        assertFalse(shouldReturnToProfiles("addons", screenOff = false))
        assertFalse(shouldReturnToProfiles("profiles", screenOff = false))
        assertFalse(shouldReturnToProfiles("setup", screenOff = false))
    }

    @Test
    fun `SelectedContentHolder clear resets all active selection and playback state`() {
        val holder = SelectedContentHolder()
        val item = CatalogItem(
            id = "100",
            imdbId = "tt100",
            type = MediaType.MOVIE,
            title = "Test",
            overview = "",
            posterUrl = null,
            backdropUrl = null,
            year = 2024,
            rating = null,
        )
        val source = StreamSource(
            id = "s1",
            title = "Test 1080p",
            infoHash = "0".repeat(40),
            fileIdx = null,
            magnet = "",
            quality = Quality.FHD_1080,
            hdrType = HdrType.SDR,
            sizeBytes = 1_000L,
            seeders = 1,
            isCached = true,
        )

        holder.selectItem(item)
        holder.playQueue(listOf(source), "Test")
        holder.prefetchNext(NextEpisode("100", 1, 2, "Next"))
        holder.requestNext(NextEpisode("100", 1, 2, "Next"))
        holder.reportPickedSourceFailed("failed")
        holder.setLastLiveChannelKey("channel-1")

        holder.clear()

        assertNull(holder.details.value)
        assertNull(holder.playback.value)
        assertNull(holder.prefetch.value)
        assertNull(holder.consumeNextRequest())
        assertNull(holder.consumePickedSourceFailure())
        assertNull(holder.consumeLastLiveChannelKey())
        assertEquals(null, holder.details.value)
    }
}
