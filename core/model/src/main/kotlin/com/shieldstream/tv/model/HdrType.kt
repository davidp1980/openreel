package com.shieldstream.tv.model

enum class HdrType(val rank: Int, val label: String) {
    SDR(0, "SDR"),
    HLG(1, "HLG"),
    HDR10(2, "HDR10"),
    HDR10_PLUS(3, "HDR10+"),
    DOLBY_VISION(4, "Dolby Vision");

    companion object {
        // Dolby Atmos, Dolby Digital and Dolby TrueHD are audio formats, not Dolby Vision.
        private val DV_REGEX = Regex("dolby[ ._-]*vision|(?<![a-z0-9])(?:dv|dovi|dvhe|dvh1|dvhdr|hdrdv)(?![a-z0-9])|profile [578]")
        private val HDR10_PLUS_REGEX = Regex("hdr10[ ._-]?(?:\\+|plus|p(?![a-z0-9]))")

        // HDRip is a low-quality rip and HDRezka is a dubbing studio, not HDR.
        private val HDR_REGEX = Regex("hdr(?!ip|ezka)")

        fun fromName(name: String?): HdrType {
            val n = name?.lowercase() ?: return SDR
            return when {
                DV_REGEX.containsMatchIn(n) -> DOLBY_VISION
                HDR10_PLUS_REGEX.containsMatchIn(n) -> HDR10_PLUS
                HDR_REGEX.containsMatchIn(n) -> HDR10
                n.contains("hlg") -> HLG
                else -> SDR
            }
        }
    }
}
