package com.shieldstream.tv.domain

import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.HdrPreference
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.QualityPreference
import com.shieldstream.tv.model.SizePreference
import com.shieldstream.tv.model.SourceLanguagePreference
import com.shieldstream.tv.model.SourcePriorityCriterion
import com.shieldstream.tv.model.SourceSortConfig
import com.shieldstream.tv.model.SpanishAudio
import com.shieldstream.tv.model.StreamSource
import com.shieldstream.tv.model.VideoCodec

class PrioritizeSourcesUseCase {

    operator fun invoke(
        sources: List<StreamSource>,
        supportedHdr: Set<HdrType>,
        hardwareVideoCodecs: Set<VideoCodec> = emptySet(),
        supportedAudioCodecs: Set<AudioCodec> = emptySet(),
        preferCached: Boolean = true,
        preferSpanish: Boolean = false,
        originalLanguage: String? = null,
        hdrPreference: HdrPreference = HdrPreference.AUTOMATIC,
        sortConfig: SourceSortConfig = SourceSortConfig.DEFAULT,
    ): List<StreamSource> {
        val normalizedConfig = sortConfig.normalized()
        val comparator = if (normalizedConfig == SourceSortConfig.DEFAULT) {
            defaultComparator(
                supportedHdr = supportedHdr,
                supportedAudioCodecs = supportedAudioCodecs,
                preferCached = preferCached,
                preferSpanish = preferSpanish,
                originalLanguage = originalLanguage,
                hdrPreference = hdrPreference,
            )
        } else {
            customComparator(
                config = normalizedConfig,
                supportedHdr = supportedHdr,
                supportedAudioCodecs = supportedAudioCodecs,
                preferCached = preferCached,
                preferSpanish = preferSpanish,
                originalLanguage = originalLanguage,
                hdrPreference = hdrPreference,
            )
        }

        return sources
            .filterNot {
                it.videoCodec == VideoCodec.AV1 && AV1_4K.containsMatchIn(it.title) &&
                    !it.title.contains("1080p", ignoreCase = true) && VideoCodec.AV1 !in hardwareVideoCodecs
            }
            .map { source ->
                source.copy(
                    softwareDecode = source.softwareDecode &&
                        (source.videoCodec == null || source.videoCodec !in hardwareVideoCodecs),
                )
            }
            .sortedWith(comparator)
    }

    private fun defaultComparator(
        supportedHdr: Set<HdrType>,
        supportedAudioCodecs: Set<AudioCodec>,
        preferCached: Boolean,
        preferSpanish: Boolean,
        originalLanguage: String?,
        hdrPreference: HdrPreference,
    ): Comparator<StreamSource> =
        compareByDescending<StreamSource> { hasSupportedAudio(it, supportedAudioCodecs) }
            .thenByDescending { !SpanishAudio.isForeignDubOnly(it, originalLanguage) }
            .thenByDescending { if (preferSpanish) SpanishAudio.score(it, originalLanguage) else 0 }
            .thenByDescending { availabilityRank(it, preferCached) }
            .thenBy { it.softwareDecode }
            .thenByDescending { it.quality.rank }
            .thenByDescending { hdrRank(it.hdrType, supportedHdr, hdrPreference) }
            .thenByDescending { if (availabilityRank(it, preferCached) == 3) it.sizeBytes else (it.seeders ?: 0).toLong() }
            .thenByDescending { if (availabilityRank(it, preferCached) == 3) (it.seeders ?: 0).toLong() else it.sizeBytes }

    private fun customComparator(
        config: SourceSortConfig,
        supportedHdr: Set<HdrType>,
        supportedAudioCodecs: Set<AudioCodec>,
        preferCached: Boolean,
        preferSpanish: Boolean,
        originalLanguage: String?,
        hdrPreference: HdrPreference,
    ): Comparator<StreamSource> {
        var comparator: Comparator<StreamSource> = compareByDescending { hasSupportedAudio(it, supportedAudioCodecs) }
        for (criterion in config.priorityOrder) {
            comparator = when (criterion) {
                SourcePriorityCriterion.LANGUAGE -> comparator.thenByDescending {
                    languageRank(it, config.languagePreference, preferSpanish, originalLanguage)
                }
                SourcePriorityCriterion.CACHED -> comparator.thenByDescending {
                    availabilityRank(it, preferCached)
                }
                SourcePriorityCriterion.QUALITY -> comparator
                    .thenBy { it.softwareDecode }
                    .thenByDescending { qualityRank(it.quality, config.qualityPreference) }
                SourcePriorityCriterion.HDR -> comparator.thenByDescending {
                    hdrRank(it.hdrType, supportedHdr, hdrPreference)
                }
                SourcePriorityCriterion.SIZE -> when (config.sizePreference) {
                    SizePreference.LARGEST -> comparator.thenByDescending { it.sizeBytes }
                    SizePreference.SMALLEST -> comparator
                        .thenBy { it.sizeBytes <= 0L }
                        .thenBy { it.sizeBytes }
                }
                SourcePriorityCriterion.SEEDS -> comparator.thenByDescending {
                    it.seeders ?: 0
                }
            }
        }
        return comparator
    }

    private fun languageRank(
        source: StreamSource,
        preference: SourceLanguagePreference,
        profilePreferSpanish: Boolean,
        originalLanguage: String? = null,
    ): Int = when (preference) {
        SourceLanguagePreference.FOLLOW_PROFILE -> if (profilePreferSpanish) {
            SpanishAudio.score(source, originalLanguage)
        } else if (SpanishAudio.isForeignDubOnly(source, originalLanguage)) {
            -2
        } else {
            0
        }
        SourceLanguagePreference.SPANISH_FIRST -> SpanishAudio.score(source, originalLanguage)
        SourceLanguagePreference.ORIGINAL_FIRST -> if (SpanishAudio.isForeignDubOnly(source, originalLanguage)) {
            -2
        } else {
            when (SpanishAudio.score(source, originalLanguage)) {
                0 -> 3
                4 -> 2
                1 -> 1
                else -> 0
            }
        }
    }

    private fun qualityRank(quality: Quality, preference: QualityPreference): Int = when (preference) {
        QualityPreference.HIGHEST -> quality.rank
        QualityPreference.PREFER_1080P -> when (quality) {
            Quality.FHD_1080 -> 5
            Quality.UHD_2160 -> 4
            Quality.QHD_1440 -> 3
            Quality.HD_720 -> 2
            Quality.SD -> 1
            Quality.UNKNOWN -> 0
        }
        QualityPreference.PREFER_720P -> when (quality) {
            Quality.HD_720 -> 5
            Quality.FHD_1080 -> 4
            Quality.SD -> 3
            Quality.QHD_1440 -> 2
            Quality.UHD_2160 -> 1
            Quality.UNKNOWN -> 0
        }
    }

    private fun hasSupportedAudio(source: StreamSource, supported: Set<AudioCodec>): Boolean {
        if (supported.isEmpty()) return true
        val effective = AudioCodec.effectiveCodecs(source.audioCodecs)
        return effective.isEmpty() || effective.any { it in supported }
    }

    private fun availabilityRank(source: StreamSource, preferCached: Boolean): Int = when {
        source.isCached || source.directUrl != null -> if (preferCached) 3 else 2
        source.resolveUrl != null || (source.seeders ?: 0) > 0 -> 2
        source.seeders == null -> 1
        else -> 0
    }

    private companion object {
        val AV1_4K = Regex("(?<![a-z0-9])(2160p?|4k|uhd)(?![a-z0-9])", RegexOption.IGNORE_CASE)
    }

    private fun hdrRank(
        sourceHdr: HdrType,
        supported: Set<HdrType>,
        preference: HdrPreference,
    ): Int = when (preference) {
        HdrPreference.IGNORE -> 0
        HdrPreference.PREFER_SDR -> HdrType.DOLBY_VISION.rank - sourceHdr.rank
        HdrPreference.AUTOMATIC -> if (supported.isEmpty()) {
            0
        } else {
            supported.filter { it.rank <= sourceHdr.rank }.maxOfOrNull { it.rank } ?: 0
        }
    }
}
