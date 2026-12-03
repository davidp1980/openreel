package com.shieldstream.tv.data.repository

import com.shieldstream.tv.model.ImdbRating
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.util.Arrays
import java.util.zip.GZIPInputStream

/**
 * Compact sorted binary index for IMDb's `title.ratings.tsv.gz` dataset.
 *
 * File layout (big-endian):
 * - Header (16 bytes): `magic` (`0x494D4452` / "IMDR"), `version` (`1`), `count`, `reserved` (`0`).
 * - Records (`count` * 8 bytes), sorted ascending by numeric IMDb ID:
 *   - High 32 bits: positive numeric ID (`tt0111161` -> `111161`). Because ID > 0, bit 63 is 0 and
 *     signed `Long` ordering matches unsigned numeric ID ordering.
 *   - Low 32 bits: `(ratingTenths shl 24) or votes`, with `ratingTenths` in `0..100` and `votes`
 *     clamped to `0..0x00FFFFFF`.
 */
internal object ImdbRatingIndex {

    private const val MAGIC = 0x494D4452 // "IMDR"
    private const val VERSION = 1
    private const val HEADER_BYTES = 16
    private const val RECORD_BYTES = 8
    private const val INITIAL_CAPACITY = 1024
    private const val IO_BUFFER_BYTES = 65_536
    internal const val MAX_VOTES = 0x00FF_FFFF

    fun isValid(indexFile: File): Boolean =
        indexFile.isFile && indexFile.length() >= HEADER_BYTES

    fun parseImdbNumericId(imdbId: String?): Int? {
        if (imdbId == null) return null
        var start = 0
        var end = imdbId.length
        while (start < end && imdbId[start].isWhitespace()) start++
        while (end > start && imdbId[end - 1].isWhitespace()) end--
        if (end - start < 3) return null
        val c0 = imdbId[start]
        val c1 = imdbId[start + 1]
        if ((c0 != 't' && c0 != 'T') || (c1 != 't' && c1 != 'T')) return null
        return parsePositiveInt(imdbId, start + 2, end)
    }

    fun buildFromGzip(input: InputStream, targetFile: File): Int =
        GZIPInputStream(input, IO_BUFFER_BYTES).use { gz -> buildFromTsv(gz, targetFile) }

    fun buildFromTsv(input: InputStream, targetFile: File): Int {
        var entries = LongArray(INITIAL_CAPACITY)
        var count = 0
        BufferedReader(InputStreamReader(input, Charsets.US_ASCII), IO_BUFFER_BYTES).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                val packed = parseTsvLine(line)
                if (packed != 0L) {
                    if (count == entries.size) {
                        entries = entries.copyOf(entries.size + (entries.size ushr 1))
                    }
                    entries[count++] = packed
                }
            }
        }
        if (count == 0) return 0

        // IMDb TSV is sorted lexicographically ("tt10000000" < "tt2000000"), so sort numerically.
        Arrays.sort(entries, 0, count)

        val parent = targetFile.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw IOException("Failed to create IMDb index directory: $parent")
        }
        val tmpFile = File(parent, "${targetFile.name}.tmp")
        try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmpFile), IO_BUFFER_BYTES)).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(VERSION)
                out.writeInt(count)
                out.writeInt(0)
                for (i in 0 until count) {
                    out.writeLong(entries[i])
                }
                out.flush()
            }
            if (!tmpFile.renameTo(targetFile)) {
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tmpFile.renameTo(targetFile)) {
                    throw IOException("Failed to replace IMDb index file: $targetFile")
                }
            }
        } finally {
            if (tmpFile.exists()) {
                tmpFile.delete()
            }
        }
        return count
    }

    fun lookup(indexFile: File, imdbId: String?): ImdbRating? {
        val targetId = parseImdbNumericId(imdbId) ?: return null
        if (!isValid(indexFile)) return null
        return try {
            RandomAccessFile(indexFile, "r").use { raf ->
                val length = raf.length()
                if (length < HEADER_BYTES) return null
                val magic = raf.readInt()
                val version = raf.readInt()
                val count = raf.readInt()
                raf.readInt() // reserved
                if (magic != MAGIC || version != VERSION || count <= 0) return null
                val expectedMinLength = HEADER_BYTES + count.toLong() * RECORD_BYTES
                if (length < expectedMinLength) return null

                var low = 0
                var high = count - 1
                while (low <= high) {
                    val mid = (low + high) ushr 1
                    raf.seek(HEADER_BYTES + mid.toLong() * RECORD_BYTES)
                    val packed = raf.readLong()
                    val midId = (packed ushr 32).toInt()
                    when {
                        midId < targetId -> low = mid + 1
                        midId > targetId -> high = mid - 1
                        else -> return unpack(packed)
                    }
                }
                null
            }
        } catch (_: IOException) {
            null
        }
    }

    private fun unpack(packed: Long): ImdbRating {
        val low = packed.toInt()
        val tenths = (low ushr 24) and 0xFF
        val votes = low and MAX_VOTES
        return ImdbRating(score = tenths / 10f, votes = votes)
    }

    private fun parseTsvLine(line: String): Long {
        var end = line.length
        while (end > 0 && (line[end - 1] == '\r' || line[end - 1] == ' ')) end--
        if (end < 7) return 0L

        val tab1 = line.indexOf('\t')
        if (tab1 < 3 || tab1 >= end) return 0L
        val tab2 = line.indexOf('\t', tab1 + 1)
        if (tab2 <= tab1 + 1 || tab2 >= end - 1) return 0L

        if ((line[0] != 't' && line[0] != 'T') || (line[1] != 't' && line[1] != 'T')) return 0L
        val id = parsePositiveInt(line, 2, tab1) ?: return 0L
        val tenths = parseRatingTenths(line, tab1 + 1, tab2) ?: return 0L
        val votes = parseClampedNonNegativeInt(line, tab2 + 1, end, MAX_VOTES) ?: return 0L

        val low = ((tenths shl 24) or votes).toLong() and 0xFFFF_FFFFL
        return (id.toLong() shl 32) or low
    }

    private fun parsePositiveInt(s: String, start: Int, end: Int): Int? {
        if (start >= end) return null
        var acc = 0
        for (i in start until end) {
            val d = s[i] - '0'
            if (d !in 0..9) return null
            if (acc > (Int.MAX_VALUE - d) / 10) return null
            acc = acc * 10 + d
        }
        return if (acc > 0) acc else null
    }

    private fun parseClampedNonNegativeInt(s: String, start: Int, end: Int, max: Int): Int? {
        if (start >= end) return null
        var acc = 0
        for (i in start until end) {
            val d = s[i] - '0'
            if (d !in 0..9) return null
            acc = if (acc >= max) max else minOf(max, acc * 10 + d)
        }
        return acc
    }

    private fun parseRatingTenths(s: String, start: Int, end: Int): Int? {
        if (start >= end) return null
        var i = start
        var whole = 0
        var hasDigit = false
        while (i < end && s[i] != '.') {
            val d = s[i] - '0'
            if (d !in 0..9) return null
            hasDigit = true
            whole = whole * 10 + d
            if (whole > 10) return null
            i++
        }
        if (!hasDigit) return null
        var frac = 0
        if (i < end && s[i] == '.') {
            i++
            if (i >= end) return null
            val firstFrac = s[i] - '0'
            if (firstFrac !in 0..9) return null
            frac = firstFrac
            i++
            while (i < end) {
                val d = s[i] - '0'
                if (d !in 0..9) return null
                i++
            }
        }
        val tenths = whole * 10 + frac
        return if (tenths in 0..100) tenths else null
    }
}
