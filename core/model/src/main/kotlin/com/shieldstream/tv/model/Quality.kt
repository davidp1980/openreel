package com.shieldstream.tv.model

enum class Quality(val rank: Int, val label: String) {
    UNKNOWN(0, "?"),
    SD(1, "SD"),
    HD_720(2, "720p"),
    FHD_1080(3, "1080p"),
    QHD_1440(4, "1440p"),
    UHD_2160(5, "4K");

    companion object {
        // Match "4k" without matching the tail of bitrates like "224kbps".
        private val FOUR_K = Regex("(?<!\\d)4k(?!b)")
        private val SD_REGEX = Regex("(?<![a-z0-9])(sd|480p?|576p?|dvdrip|dvd5|dvd9|xvid)(?![a-z0-9])")

        fun fromName(name: String?): Quality {
            // Strip "wolfmax4k" site tag so its 1080p releases are not misclassified as 4K.
            val n = name?.lowercase()?.replace("wolfmax4k", "") ?: return UNKNOWN
            return when {
                n.contains("2160") -> UHD_2160
                n.contains("1440") -> QHD_1440
                // Check 1080 before 4K/UHD because "1080p.UHD.BluRay" is a 1080p encode.
                n.contains("1080") -> FHD_1080
                n.contains("720p") -> HD_720
                FOUR_K.containsMatchIn(n) || n.contains("uhd") -> UHD_2160
                n.contains("720") -> HD_720
                SD_REGEX.containsMatchIn(n) -> SD
                else -> UNKNOWN
            }
        }
    }
}
