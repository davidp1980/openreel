package com.shieldstream.tv.domain

import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln
import kotlin.math.max

data class SearchCandidate<T>(
    val value: T,
    val title: String,
    val originalTitle: String? = null,
    val popularity: Double = 0.0,
    val voteCount: Int = 0,
)

object SearchRanking {

    private val DIACRITICS = Regex("\\p{Mn}+")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{Nd}]+")
    private val LEADING_ARTICLES = listOf("el ", "la ", "los ", "las ", "un ", "una ", "the ", "a ", "an ")

    fun <T> rank(query: String, candidates: List<SearchCandidate<T>>): List<T> {
        val q = normalize(query)
        val qWords = q.split(' ').filter { it.isNotEmpty() }
        return candidates
            .map { candidate ->
                val titleScore = max(
                    titleMatchScore(q, qWords, candidate.title),
                    candidate.originalTitle?.let { titleMatchScore(q, qWords, it) } ?: 0.0,
                )
                val totalScore = titleScore + fameScore(candidate.voteCount, candidate.popularity)
                ScoredCandidate(candidate, totalScore)
            }
            .sortedWith(
                compareByDescending<ScoredCandidate<T>> { it.score }
                    .thenByDescending { it.candidate.voteCount }
                    .thenByDescending { it.candidate.popularity },
            )
            .map { it.candidate.value }
    }

    private fun titleMatchScore(q: String, qWords: List<String>, rawTitle: String): Double {
        if (q.isEmpty()) return 0.0
        val norm = normalize(rawTitle)
        if (norm.isEmpty()) return 0.0

        val withoutArticle = stripArticleIfQueryOmitsIt(norm, q)
        if (norm == q || withoutArticle == q) {
            return if (q.length >= 4) 32.0 else 26.0
        }
        if (norm.startsWith(q) || withoutArticle.startsWith(q)) {
            return 24.0
        }

        val normWords = norm.split(' ').filter { it.isNotEmpty() }
        val strippedWords = if (withoutArticle == norm) normWords else withoutArticle.split(' ').filter { it.isNotEmpty() }

        if (qWords.size >= 2) {
            if (matchesOrderedFromStart(qWords, normWords) || matchesOrderedFromStart(qWords, strippedWords)) {
                return 24.0
            }
            if (matchesAllWordsAnyOrder(qWords, normWords) || matchesAllWordsAnyOrder(qWords, strippedWords)) {
                return 18.0
            }
        }

        if (normWords.any { it.startsWith(q) }) {
            return 15.0
        }
        if (norm.contains(q)) {
            return 8.0
        }
        return 0.0
    }

    private fun stripArticleIfQueryOmitsIt(normTitle: String, q: String): String {
        for (article in LEADING_ARTICLES) {
            if (normTitle.startsWith(article) && !q.startsWith(article)) {
                return normTitle.removePrefix(article)
            }
        }
        return normTitle
    }

    private fun matchesOrderedFromStart(qWords: List<String>, titleWords: List<String>): Boolean {
        if (titleWords.isEmpty() || !titleWords[0].startsWith(qWords[0])) return false
        var tIdx = 1
        for (qIdx in 1 until qWords.size) {
            val qw = qWords[qIdx]
            while (tIdx < titleWords.size && !titleWords[tIdx].startsWith(qw)) {
                tIdx++
            }
            if (tIdx >= titleWords.size) return false
            tIdx++
        }
        return true
    }

    private fun matchesAllWordsAnyOrder(qWords: List<String>, titleWords: List<String>): Boolean {
        if (titleWords.size < qWords.size) return false
        val used = BooleanArray(titleWords.size)
        for (qw in qWords) {
            var matched = false
            for (i in titleWords.indices) {
                if (!used[i] && titleWords[i].startsWith(qw)) {
                    used[i] = true
                    matched = true
                    break
                }
            }
            if (!matched) return false
        }
        return true
    }

    private fun fameScore(voteCount: Int, popularity: Double): Double {
        val votes = voteCount.coerceAtLeast(0)
        val pop = popularity.coerceAtLeast(0.0)
        val base = ln(1.0 + votes) * 3.0 + ln(1.0 + pop) * 2.2
        val penalty = when {
            votes == 0 && pop < 5.0 -> -10.0
            votes < 5 && pop < 10.0 -> -5.0
            else -> 0.0
        }
        return base + penalty
    }

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        val withoutMarks = DIACRITICS.replace(decomposed, "")
        return NON_ALNUM.replace(withoutMarks.lowercase(Locale.ROOT), " ").trim()
    }

    private data class ScoredCandidate<T>(
        val candidate: SearchCandidate<T>,
        val score: Double,
    )
}
