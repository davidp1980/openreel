package com.shieldstream.tv.data.repository

import com.shieldstream.tv.model.MediaType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImdbIdStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `stores peeks and persists mappings across reloads`() = runTest {
        val file = File(tempFolder.root, "tmdb_imdb_ids.json")
        val first = ImdbIdStore(file = file, writeDelayMs = 60_000L, maxEntries = 100)

        first.put(MediaType.MOVIE, "550", "tt0137523")
        first.put(MediaType.TV, "1399", "tt0944947")

        assertEquals("tt0137523", first.peek(MediaType.MOVIE, "550"))
        assertEquals("tt0944947", first.get(MediaType.TV, "1399"))

        first.flush()

        val reloaded = ImdbIdStore(file = file, writeDelayMs = 60_000L, maxEntries = 100)
        assertEquals("tt0137523", reloaded.get(MediaType.MOVIE, "550"))
        assertEquals("tt0944947", reloaded.get(MediaType.TV, "1399"))
        assertNull(reloaded.get(MediaType.MOVIE, "999"))
    }

    @Test
    fun `evicts oldest entries beyond maxEntries on flush`() = runTest {
        val file = File(tempFolder.root, "tmdb_imdb_ids.json")
        val store = ImdbIdStore(file = file, writeDelayMs = 60_000L, maxEntries = 2)

        store.put(MediaType.MOVIE, "1", "tt0000001")
        store.put(MediaType.MOVIE, "2", "tt0000002")
        // Touch 1 so 2 becomes the least recently used entry.
        assertEquals("tt0000001", store.peek(MediaType.MOVIE, "1"))
        store.put(MediaType.MOVIE, "3", "tt0000003")

        store.flush()

        val reloaded = ImdbIdStore(file = file, writeDelayMs = 60_000L, maxEntries = 2)
        assertEquals("tt0000001", reloaded.get(MediaType.MOVIE, "1"))
        assertEquals("tt0000003", reloaded.get(MediaType.MOVIE, "3"))
        assertNull(reloaded.get(MediaType.MOVIE, "2"))
    }

    @Test
    fun `tracks missing ids and clears flag once put`() = runTest {
        val file = File(tempFolder.root, "tmdb_imdb_ids.json")
        val store = ImdbIdStore(file = file, writeDelayMs = 60_000L, maxEntries = 10)

        assertFalse(store.isKnownMissing(MediaType.TV, "10"))
        store.markMissing(MediaType.TV, "10")
        assertTrue(store.isKnownMissing(MediaType.TV, "10"))

        store.put(MediaType.TV, "10", "tt0000010")
        assertFalse(store.isKnownMissing(MediaType.TV, "10"))
        assertEquals("tt0000010", store.get(MediaType.TV, "10"))
    }
}
