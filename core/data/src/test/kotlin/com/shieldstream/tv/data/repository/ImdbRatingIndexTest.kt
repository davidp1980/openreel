package com.shieldstream.tv.data.repository

import com.shieldstream.tv.model.ImdbRating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

class ImdbRatingIndexTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `builds from TSV, sorts numerically across 7 and 8 digit ids, and normalizes leading zeros`() {
        // IMDb TSV is lexicographically sorted, so tt10000000 comes before tt2000000.
        val tsv = """
            tconst	averageRating	numVotes
            tt0111161	9.3	3012345
            tt10000000	6.4	1200
            tt2000000	7	450
            tt9999999	10.0	50000000
            badline
            ttabc	8.0	100
            tt0000000	8.0	100
            tt0000042	invalid	10
        """.trimIndent()

        val indexFile = File(tempFolder.root, "imdb/ratings.bin")
        val count = ImdbRatingIndex.buildFromTsv(ByteArrayInputStream(tsv.toByteArray(Charsets.US_ASCII)), indexFile)

        assertEquals(4, count)
        assertTrue(ImdbRatingIndex.isValid(indexFile))

        assertEquals(ImdbRating(9.3f, 3_012_345), ImdbRatingIndex.lookup(indexFile, "tt0111161"))
        assertEquals(ImdbRating(9.3f, 3_012_345), ImdbRatingIndex.lookup(indexFile, "TT111161"))
        assertEquals(ImdbRating(6.4f, 1200), ImdbRatingIndex.lookup(indexFile, "tt10000000"))
        assertEquals(ImdbRating(7.0f, 450), ImdbRatingIndex.lookup(indexFile, "tt2000000"))
        assertEquals(ImdbRating(10.0f, ImdbRatingIndex.MAX_VOTES), ImdbRatingIndex.lookup(indexFile, "tt9999999"))
        assertNull(ImdbRatingIndex.lookup(indexFile, "tt0000001"))
        assertNull(ImdbRatingIndex.lookup(indexFile, "invalid"))
        assertNull(ImdbRatingIndex.lookup(indexFile, null))
    }

    @Test
    fun `builds from gzip and replaces existing index`() {
        val indexFile = File(tempFolder.root, "ratings.bin")
        val first = gzipBytes("tconst\taverageRating\tnumVotes\ntt0000001\t5.5\t10\n")
        assertEquals(1, ImdbRatingIndex.buildFromGzip(ByteArrayInputStream(first), indexFile))
        assertEquals(ImdbRating(5.5f, 10), ImdbRatingIndex.lookup(indexFile, "tt0000001"))

        val second = gzipBytes("tconst\taverageRating\tnumVotes\ntt0000002\t8.8\t250\n")
        assertEquals(1, ImdbRatingIndex.buildFromGzip(ByteArrayInputStream(second), indexFile))
        assertNull(ImdbRatingIndex.lookup(indexFile, "tt0000001"))
        assertEquals(ImdbRating(8.8f, 250), ImdbRatingIndex.lookup(indexFile, "tt0000002"))
    }

    @Test
    fun `corrupt or truncated file returns null safely`() {
        val corrupt = File(tempFolder.root, "corrupt.bin").apply { writeBytes(ByteArray(32) { 1 }) }
        assertNull(ImdbRatingIndex.lookup(corrupt, "tt0111161"))

        val tiny = File(tempFolder.root, "tiny.bin").apply { writeBytes(ByteArray(4)) }
        assertFalse(ImdbRatingIndex.isValid(tiny))
        assertNull(ImdbRatingIndex.lookup(tiny, "tt0111161"))
    }

    private fun gzipBytes(text: String): ByteArray = ByteArrayOutputStream().use { out ->
        GZIPOutputStream(out).use { gz -> gz.write(text.toByteArray(Charsets.US_ASCII)) }
        out.toByteArray()
    }
}
