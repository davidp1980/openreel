package com.shieldstream.tv.domain

import com.shieldstream.tv.model.AppLanguage
import com.shieldstream.tv.model.AppTheme
import com.shieldstream.tv.model.AudioEnhancementMode
import com.shieldstream.tv.model.DeviceOptimization
import com.shieldstream.tv.model.HdrPreference
import com.shieldstream.tv.model.SourceExclusions
import com.shieldstream.tv.model.SourceSortConfig
import com.shieldstream.tv.model.SubtitleAppearance
import com.shieldstream.tv.model.SubtitlePreference
import com.shieldstream.tv.model.VideoFit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface SettingsRepository {
    val token: Flow<String?>
    suspend fun setToken(token: String?)

    val catalogProvider: Flow<CatalogProvider>
    suspend fun setCatalogProvider(provider: CatalogProvider)

    val deviceOptimization: Flow<DeviceOptimization>
    suspend fun setDeviceOptimization(optimization: DeviceOptimization)

    val maxBufferSeconds: Flow<Int>
    suspend fun setMaxBufferSeconds(seconds: Int)

    val lightweightUi: Flow<Boolean>
    val lightweightUiEnabled: Boolean
    suspend fun setLightweightUi(enabled: Boolean)

    /** Blur the backdrop behind Home rows. App-wide; on by default. */
    val softBackdrops: Flow<Boolean>
    val softBackdropsEnabled: Boolean
    suspend fun setSoftBackdrops(enabled: Boolean)

    /** Load full-screen backdrops at TMDB's original size. App-wide; off by default. */
    val highResBackdrops: Flow<Boolean>
    val highResBackdropsEnabled: Boolean
    suspend fun setHighResBackdrops(enabled: Boolean)

    val seekThumbnails: Flow<Boolean>
    suspend fun setSeekThumbnails(enabled: Boolean)

    val language: AppLanguage
    suspend fun setLanguage(language: AppLanguage)

    val spanishFirst: Flow<Boolean>
    suspend fun setSpanishFirst(enabled: Boolean)

    val spanishOnlySources: Flow<Boolean>
    suspend fun setSpanishOnlySources(enabled: Boolean)

    val subtitlePreference: Flow<SubtitlePreference>
    suspend fun setSubtitlePreference(preference: SubtitlePreference)

    val subtitleAppearance: Flow<SubtitleAppearance>
    suspend fun setSubtitleAppearance(appearance: SubtitleAppearance)

    val experimentalSubtitleSync: Flow<Boolean>
    suspend fun setExperimentalSubtitleSync(enabled: Boolean)

    val matchContentFrameRate: Flow<Boolean>
    suspend fun setMatchContentFrameRate(enabled: Boolean)

    val audioEnhancement: Flow<AudioEnhancementMode>
    suspend fun setAudioEnhancement(mode: AudioEnhancementMode)

    val autoNextEpisode: Flow<Boolean>
    suspend fun setAutoNextEpisode(enabled: Boolean)

    val softwareAudioDecoding: Flow<Boolean> get() = flowOf(false)
    suspend fun setSoftwareAudioDecoding(enabled: Boolean) {}

    val autoSoftwareAudio: Flow<Boolean> get() = flowOf(true)
    suspend fun setAutoSoftwareAudio(enabled: Boolean) {}

    val brokenSourceIds: Flow<Set<String>> get() = flowOf(emptySet())
    suspend fun markSourceBroken(id: String) {}
    suspend fun clearBrokenSources() {}

    val switchFromPickedSource: Flow<Boolean> get() = flowOf(true)
    suspend fun setSwitchFromPickedSource(enabled: Boolean) {}

    val videoFit: Flow<VideoFit> get() = flowOf(VideoFit.FIT)
    suspend fun setVideoFit(fit: VideoFit) {}

    val searchQwerty: Flow<Boolean>
    suspend fun setSearchQwerty(enabled: Boolean)

    val hiddenCategories: Flow<Set<String>>
    suspend fun setHiddenCategories(names: Set<String>)

    val homeRowItemLimit: Flow<Int>
    suspend fun setHomeRowItemLimit(limit: Int)

    val sourceProviders: Flow<Set<SourceProvider>>
    suspend fun setSourceProviders(providers: Set<SourceProvider>)

    val sourceExclusions: Flow<SourceExclusions>
    suspend fun setSourceExclusions(exclusions: SourceExclusions)

    val hdrPreference: Flow<HdrPreference> get() = flowOf(HdrPreference.AUTOMATIC)
    suspend fun setHdrPreference(preference: HdrPreference) {}

    val sourceSortConfig: Flow<SourceSortConfig> get() = flowOf(SourceSortConfig.DEFAULT)
    suspend fun setSourceSortConfig(config: SourceSortConfig) {}

    /** Servicio debrid en uso (AllDebrid por defecto). */
    val debridService: Flow<DebridService>
    suspend fun setDebridService(service: DebridService)

    /** Optional user-imported M3U/M3U8 playlist URL for Live TV. App-wide; null by default. */
    val customM3uUrl: Flow<String?>
    suspend fun setCustomM3uUrl(url: String?)

    /** Visual theme for the active profile. */
    val appTheme: Flow<AppTheme> get() = flowOf(AppTheme.DEFAULT)
    val appThemeCurrent: AppTheme get() = AppTheme.DEFAULT
    suspend fun setAppTheme(theme: AppTheme) {}

    companion object {
        const val DEFAULT_HOME_ROW_ITEM_LIMIT = 30
        const val MIN_HOME_ROW_ITEM_LIMIT = 10
        const val MAX_HOME_ROW_ITEM_LIMIT = 100
        const val HOME_ROW_ITEM_LIMIT_STEP = 10
    }
}
