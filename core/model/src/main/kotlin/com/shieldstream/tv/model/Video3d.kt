package com.shieldstream.tv.model

/** Detects stereoscopic 3D releases (SBS, OU, TAB, BD3D, etc.) that render split images on 2D TVs. */
object Video3d {
    private val EXPLICIT_3D_FORMAT = Regex(
        pattern = """(?<![a-z0-9])(h[\s._-]?sbs|half[\s._-]?sbs|f[\s._-]?sbs|full[\s._-]?sbs|3d[\s._-]?sbs|side[\s._-]?by[\s._-]?side|h[\s._-]?ou|half[\s._-]?ou|f[\s._-]?ou|full[\s._-]?ou|3d[\s._-]?ou|over[\s._-]?under|h[\s._-]?tab|half[\s._-]?tab|f[\s._-]?tab|full[\s._-]?tab|3d[\s._-]?tab|top[\s._-]?(?:and|&)[\s._-]?bottom|3d[\s._-]?half|half[\s._-]?3d|o/u|bd3d|3dbd|3d[\s._-]?bd|blu[\s._-]?ray[\s._-]?3d|3d[\s._-]?blu[\s._-]?ray|3d[\s._-]?bdrip|bdrip[\s._-]?3d|3d[\s._-]?brrip|brrip[\s._-]?3d|3d[\s._-]?remux|remux[\s._-]?3d|3d[\s._-]?iso|3d[\s._-]?mvc|mvc[\s._-]?3d|h\.?264[\s._-]?mvc|avc[\s._-]?mvc|anaglyph|3d[\s._-]?(?:2160p?|1080p?|720p?|4k|uhd)|(?:2160p?|1080p?|720p?|4k|uhd)[\s._-]?3d)(?![a-z0-9])""",
        options = setOf(RegexOption.IGNORE_CASE),
    )
    private val STANDALONE_SBS = Regex("""(?<![a-z0-9])sbs(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val SBS_NETWORK = Regex(
        """(?<![a-z0-9])sbs[\s._-]?(?:web[\s._-]?dl|webrip|hdtv|on[\s._-]?demand|au)(?![a-z0-9])""",
        RegexOption.IGNORE_CASE,
    )
    private val BRACKETED_3D = Regex("""[\[(]\s*3d\s*[\])]""", RegexOption.IGNORE_CASE)
    private val TOKEN_3D = Regex("""(?<![a-z0-9])3d(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val TITLE_SPLIT = Regex("""[\s._-]+""")

    fun is3d(
        header: String? = null,
        releaseText: String? = null,
        itemTitles: List<String> = emptyList(),
    ): Boolean {
        val hdr = header.orEmpty()
        val rel = releaseText.orEmpty()
        val combined = "$hdr $rel"
        if (combined.isBlank()) return false

        if (EXPLICIT_3D_FORMAT.containsMatchIn(combined)) return true
        if (BRACKETED_3D.containsMatchIn(combined)) return true

        if (STANDALONE_SBS.containsMatchIn(combined)) {
            val withoutNetwork = SBS_NETWORK.replace(combined, " ")
            if (STANDALONE_SBS.containsMatchIn(withoutNetwork)) return true
        }

        if (!TOKEN_3D.containsMatchIn(combined)) return false

        val titlesWith3d = itemTitles
            .map { it.trim() }
            .filter { it.isNotEmpty() && TOKEN_3D.containsMatchIn(it) }
        if (titlesWith3d.isEmpty()) return true

        var strippedHdr = hdr
        var strippedRel = rel
        for (title in titlesWith3d) {
            val pattern = titleRegex(title) ?: continue
            strippedHdr = pattern.replace(strippedHdr, " ")
            strippedRel = pattern.replace(strippedRel, " ")
        }
        return TOKEN_3D.containsMatchIn("$strippedHdr $strippedRel")
    }

    private fun titleRegex(title: String): Regex? {
        val parts = title.split(TITLE_SPLIT).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        val joined = parts.joinToString(separator = """[\s._-]+""") { Regex.escape(it) }
        return Regex("""(?<![a-z0-9])$joined(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    }
}
