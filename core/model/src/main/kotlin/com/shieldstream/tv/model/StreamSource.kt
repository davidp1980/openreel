package com.shieldstream.tv.model

data class StreamSource(
    val id: String,
    val title: String,
    val infoHash: String,
    val fileIdx: Int?,
    val magnet: String,
    val quality: Quality,
    val hdrType: HdrType,
    val sizeBytes: Long,
    val seeders: Int?,
    val isCached: Boolean,
    val directUrl: String? = null,
    val fileName: String? = null,
    val languages: List<String> = emptyList(),
    val videoCodec: VideoCodec? = null,
    val audioCodecs: Set<AudioCodec> = emptySet(),
    val softwareDecode: Boolean = false,
    val resolveUrl: String? = null,
    val debrid: String? = null,
    val provider: String = "",
    val season: Int? = null,
    val episode: Int? = null,
    val mimeType: String? = null,
    val drmTokenUrl: String? = null,
    val isLive: Boolean = false,
    val is3d: Boolean = Video3d.is3d(releaseText = "$title ${fileName.orEmpty()}"),
) {
    val displayLabel: String
        get() = buildString {
            append(quality.label)
            if (hdrType != HdrType.SDR) append(" · ").append(hdrType.label)
        }

    val isHdr: Boolean get() = hdrType != HdrType.SDR

    val spanishAudioScore: Int get() = SpanishAudio.score(this)

    val advertisesSpanishAudio: Boolean get() = spanishAudioScore >= 2
}

fun StreamSource.brokenKey(): String = infoHash.trim().lowercase().ifBlank { id }

fun StreamSource.isMarkedBroken(brokenIds: Set<String>): Boolean = brokenKey() in brokenIds

object SpanishAudio {
    private val explicitCastellano = Regex("""(?i)(\bcastellano\b|\bcast\b|\bes-es\b|\bespa[ñn]a\b)""")
    private val castellano = Regex("""(?i)(\bcastellano\b|espa[ñn]ol|\besp\b|\bspa\b|\bcast\b|\bes-es\b|\bespa[ñn]a\b)""")
    private val spanishWord = Regex("""(?i)\bspanish\b""")
    private val latino = Regex("""(?i)(\blatino\b|\blat\b|\blatam\b|\blatin\b|\bes-419\b|\bes-mx\b|\bes-la\b|\besla\b|\besp-lat\b|\blat-eng\b|\bspa-lat\b|\bmx\b)""")
    private val voOrDual = Regex("""(?i)(\bdual\b|\bmulti\b|\bvo\b|\bvose\b|\bingl[eé]s\b|\beng(lish)?\b)""")
    private val subsOnly = Regex("""(?i)(\bvose\b|\bvos\b|\bsubs?\.?\s*(esp|spa|spanish)\b)""")
    private val englishText = Regex("""(?i)(\bvo\b|\bvose\b|\bingl[eé]s\b|\beng(lish)?\b)""")
    private val cyrillic = Regex("""[\u0400-\u04FF]""")
    private val russianSignal = Regex("""(?i)(\brus\b|\brussian\b|\bmvo\b|\bavo\b|\bdvo\b|rutracker|rutor|kinozal|nnmclub|megapeer)""")

    fun isForeignDubOnly(source: StreamSource, originalLanguage: String? = null): Boolean {
        val text = source.title + " " + source.fileName.orEmpty()
        val orig = originalLanguage?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        val flagEs = "ES" in source.languages
        val flagEn = "EN" in source.languages
        val hasCastellanoText = castellano.containsMatchIn(text)
        val hasSpanishWord = spanishWord.containsMatchIn(text)
        val hasRussian = "RU" in source.languages || cyrillic.containsMatchIn(text) || russianSignal.containsMatchIn(text)
        val hasEnglish = flagEn || englishText.containsMatchIn(text)
        val hasOriginal = orig != null && (
            orig.uppercase() in source.languages ||
                Regex("""(?i)\b${Regex.escape(orig)}\b""").containsMatchIn(text)
            )

        if (hasRussian && orig != "ru" && !hasCastellanoText && !hasSpanishWord && !hasEnglish && !hasOriginal) {
            return true
        }
        if (orig != null && !hasCastellanoText && !hasSpanishWord && !flagEs && !hasEnglish && !hasOriginal) {
            val nonOriginForeignFlags = source.languages.filter {
                it != "MULTI" && it != "ES" && it != "LAT" && it != "EN" && !it.equals(orig, ignoreCase = true)
            }
            if (nonOriginForeignFlags.isNotEmpty() && nonOriginForeignFlags.size == source.languages.count { it != "MULTI" }) {
                return true
            }
        }
        return false
    }

    fun score(source: StreamSource, originalLanguage: String? = null): Int {
        val text = source.title + " " + source.fileName.orEmpty()
        val orig = originalLanguage?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        val flagEs = "ES" in source.languages
        val flagLat = "LAT" in source.languages
        val hasExplicitCastellano = explicitCastellano.containsMatchIn(text)
        val hasLatinoText = latino.containsMatchIn(text)
        val isLatinoOnly = (hasLatinoText && !hasExplicitCastellano) || (flagLat && !hasExplicitCastellano && !flagEs)
        val hasCastellanoText = castellano.containsMatchIn(text)
        val hasSpanishWord = spanishWord.containsMatchIn(text)
        val hasRussian = "RU" in source.languages || cyrillic.containsMatchIn(text) || russianSignal.containsMatchIn(text)
        val russianSuspect = hasRussian && orig != "ru" && !hasCastellanoText && !hasSpanishWord
        val hasVoOrDual = voOrDual.containsMatchIn(text) || source.languages.any { it != "ES" && it != "LAT" && it != "MULTI" }
        return when {
            isLatinoOnly -> -1
            isForeignDubOnly(source, originalLanguage) -> -2
            russianSuspect -> 0
            subsOnly.containsMatchIn(text) && !hasCastellanoText && !hasSpanishWord && !flagEs -> 0
            (hasCastellanoText || (flagEs && source.languages.size <= 3)) && hasVoOrDual -> 4
            hasCastellanoText || (flagEs && source.languages.size <= 3) -> 3
            hasSpanishWord -> 2
            flagEs -> 1
            else -> 0
        }
    }
}
