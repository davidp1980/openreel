package com.shieldstream.tv.model

/**
 * Remembers which source was used for a series (release group, quality, and provider)
 * so subsequent episodes start with a matching release for consistent audio and subtitles.
 */
object SourceMemory {
    private val GROUP = Regex(
        "-([A-Za-z0-9]{2,16})(?:\\.(?:mkv|mp4|avi|m2ts|ts|webm|srt|ass|ssa|sub|vtt|zip))?$",
        RegexOption.IGNORE_CASE,
    )

    private val NOT_GROUPS = setOf(
        "dl", "rip", "hd", "sd", "x264", "x265", "h264", "h265", "hevc", "avc", "av1",
        "480p", "720p", "1080p", "2160p", "4k", "hdr", "dv", "atmos", "ac3", "aac", "dts",
        "dd", "ddp", "esp", "spa", "cast", "lat", "multi",
    )

    fun releaseGroup(name: String): String? {
        val firstLine = name.lineSequence().firstOrNull()?.trim().orEmpty()
        val group = GROUP.find(firstLine)?.groupValues?.get(1)?.lowercase() ?: return null
        return group.takeUnless { it in NOT_GROUPS }
    }

    fun signature(source: StreamSource): String = listOf(
        releaseGroup(source.fileName ?: source.title).orEmpty(),
        source.quality.name,
        source.provider,
    ).joinToString(SEPARATOR)

    fun score(source: StreamSource, signature: String): Int {
        val parts = signature.split(SEPARATOR)
        if (parts.size != 3) return 0
        val (group, quality, provider) = parts
        val mine = signature(source).split(SEPARATOR)
        var score = 0
        if (group.isNotBlank() && mine[0] == group) score += 2
        if (mine[1] == quality) score += 1
        if (provider.isNotBlank() && mine[2] == provider) score += 1
        return score
    }

    /**
     * Moves the best matching usable source to the front when it shares the release group
     * and reaches [MIN_SCORE]. Otherwise keeps the original ordering unchanged.
     */
    fun prefer(
        sorted: List<StreamSource>,
        signature: String?,
        usable: (StreamSource) -> Boolean,
    ): List<StreamSource> {
        if (signature.isNullOrBlank() || sorted.size < 2) return sorted
        val best = sorted.withIndex()
            .filter { usable(it.value) }
            .maxByOrNull { score(it.value, signature) * 1000 - it.index }
            ?: return sorted
        if (best.index == 0 || score(best.value, signature) < MIN_SCORE) return sorted
        return listOf(best.value) + sorted.filterIndexed { index, _ -> index != best.index }
    }

    private const val SEPARATOR = "|"
    private const val MIN_SCORE = 3
}

/**
 * External subtitle manually selected for a series (language, provider, and release group).
 * Used to prefer matching subtitles on the next episode.
 */
object ExternalSubtitleMemory {
    private const val SEPARATOR = "|"

    fun signature(item: ExternalSubtitle): String = listOf(
        item.language,
        item.provider,
        SourceMemory.releaseGroup(item.release.removePrefix("(Latino) ")).orEmpty(),
    ).joinToString(SEPARATOR)

    fun language(signature: String): String? = signature.split(SEPARATOR).firstOrNull()?.ifBlank { null }

    fun score(item: ExternalSubtitle, signature: String): Int {
        val parts = signature.split(SEPARATOR)
        if (parts.size != 3) return 0
        val (_, provider, group) = parts
        val itemGroup = SourceMemory.releaseGroup(item.release.removePrefix("(Latino) ")).orEmpty()
        var score = 0
        if (group.isNotBlank() && itemGroup == group) score += 2
        if (item.provider == provider) score += 1
        return score
    }
}
