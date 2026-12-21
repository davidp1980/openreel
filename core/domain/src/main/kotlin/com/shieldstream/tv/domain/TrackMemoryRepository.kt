package com.shieldstream.tv.domain

interface TrackMemoryRepository {
    fun audio(mediaKey: String): String?

    fun subtitle(mediaKey: String): String?

    fun saveAudio(mediaKey: String, language: String)

    fun saveSubtitle(mediaKey: String, language: String)

    fun saveSubtitlesOff(mediaKey: String)

    fun source(mediaKey: String): String? = null

    fun saveSource(mediaKey: String, signature: String) {}

    fun externalSubtitle(mediaKey: String): String? = null

    fun saveExternalSubtitle(mediaKey: String, signature: String?) {}

    companion object {
        const val SUBTITLES_OFF = "off"
    }
}
