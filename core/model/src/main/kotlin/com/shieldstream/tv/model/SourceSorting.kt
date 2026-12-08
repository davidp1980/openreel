package com.shieldstream.tv.model

enum class SourcePriorityCriterion {
    LANGUAGE,
    CACHED,
    QUALITY,
    HDR,
    SIZE,
    SEEDS,
}

enum class QualityPreference {
    HIGHEST,
    PREFER_1080P,
    PREFER_720P,
}

enum class SizePreference {
    LARGEST,
    SMALLEST,
}

enum class SourceLanguagePreference {
    FOLLOW_PROFILE,
    SPANISH_FIRST,
    ORIGINAL_FIRST,
}

data class SourceSortConfig(
    val priorityOrder: List<SourcePriorityCriterion> = DEFAULT_ORDER,
    val qualityPreference: QualityPreference = QualityPreference.HIGHEST,
    val sizePreference: SizePreference = SizePreference.LARGEST,
    val languagePreference: SourceLanguagePreference = SourceLanguagePreference.FOLLOW_PROFILE,
) {
    val isDefault: Boolean
        get() = normalized() == DEFAULT

    fun normalized(): SourceSortConfig {
        val seen = LinkedHashSet<SourcePriorityCriterion>(SourcePriorityCriterion.entries.size)
        for (criterion in priorityOrder) {
            seen.add(criterion)
        }
        for (criterion in DEFAULT_ORDER) {
            seen.add(criterion)
        }
        val order = seen.toList()
        return if (order == priorityOrder) this else copy(priorityOrder = order)
    }

    fun move(criterion: SourcePriorityCriterion, delta: Int, wrap: Boolean = false): SourceSortConfig {
        val order = normalized().priorityOrder.toMutableList()
        val index = order.indexOf(criterion)
        if (index < 0 || order.size <= 1) return this
        val target = if (wrap) {
            ((index + delta) % order.size + order.size) % order.size
        } else {
            (index + delta).coerceIn(0, order.lastIndex)
        }
        if (target == index) return this
        val item = order.removeAt(index)
        order.add(target, item)
        return copy(priorityOrder = order)
    }

    companion object {
        val DEFAULT_ORDER: List<SourcePriorityCriterion> = listOf(
            SourcePriorityCriterion.LANGUAGE,
            SourcePriorityCriterion.CACHED,
            SourcePriorityCriterion.QUALITY,
            SourcePriorityCriterion.HDR,
            SourcePriorityCriterion.SIZE,
            SourcePriorityCriterion.SEEDS,
        )

        val DEFAULT: SourceSortConfig = SourceSortConfig()
    }
}
