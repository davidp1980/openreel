package com.shieldstream.tv.data.repository

import com.shieldstream.tv.domain.SourceProvider
import com.shieldstream.tv.model.AppLanguage
import com.shieldstream.tv.model.AppTheme
import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.model.DeviceOptimization
import android.content.Context
import android.os.Build
import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.domain.CatalogProvider
import com.shieldstream.tv.domain.DebridService
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.domain.enabledSourceProviders
import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.AudioEnhancementMode
import com.shieldstream.tv.model.DeviceProfile
import com.shieldstream.tv.model.HdrPreference
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.QualityPreference
import com.shieldstream.tv.model.SizePreference
import com.shieldstream.tv.model.SourceExclusions
import com.shieldstream.tv.model.SourceLanguagePreference
import com.shieldstream.tv.model.SourcePriorityCriterion
import com.shieldstream.tv.model.SourceSortConfig
import com.shieldstream.tv.model.SubtitleAppearance
import com.shieldstream.tv.model.SubtitlePreference
import com.shieldstream.tv.model.VideoFit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    @ApplicationContext context: Context,
    private val tokenStore: TokenStore,
    private val profiles: ProfileRepository,
) : SettingsRepository {

    private val prefs = context.getSharedPreferences(AppLanguage.PREFS, Context.MODE_PRIVATE)

    private val tokenFlow = MutableStateFlow(tokenStore.token)
    private val catalogProviderFlow = MutableStateFlow(
        runCatching { CatalogProvider.valueOf(prefs.getString(KEY_PROVIDER, null) ?: "") }
            .getOrDefault(CatalogProvider.COMBINED),
    )
    private val deviceOptimizationFlow = MutableStateFlow(
        runCatching { DeviceOptimization.valueOf(prefs.getString(KEY_DEVICE_OPTIMIZATION, null) ?: "") }
            .getOrDefault(DeviceOptimization.AUTOMATIC),
    )
    private val maxBufferFlow = MutableStateFlow(
        prefs.getInt(KEY_BUFFER, DeviceProfile.defaultBufferSeconds(Build.MODEL)),
    )
    private val seekThumbnailsFlow = MutableStateFlow(prefs.getBoolean(KEY_SEEK_THUMBNAILS, true))
    private val lightweightUiFlow = MutableStateFlow(
        prefs.getBoolean(KEY_LIGHTWEIGHT_UI, DeviceProfile.lightweightUiDefault(Build.MODEL)),
    )
    override val lightweightUi: Flow<Boolean> = lightweightUiFlow
    override val lightweightUiEnabled: Boolean get() = lightweightUiFlow.value

    override suspend fun setLightweightUi(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LIGHTWEIGHT_UI, enabled).apply()
        lightweightUiFlow.value = enabled
    }

    private val softBackdropsFlow = MutableStateFlow(prefs.getBoolean(KEY_SOFT_BACKDROPS, true))
    override val softBackdrops: Flow<Boolean> = softBackdropsFlow
    override val softBackdropsEnabled: Boolean get() = softBackdropsFlow.value

    override suspend fun setSoftBackdrops(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOFT_BACKDROPS, enabled).apply()
        softBackdropsFlow.value = enabled
    }

    // Off by default: original images are several times larger to download and, decoded at 1080p,
    // take a third of the Nokia's 24 MB image memory cache each.
    private val highResBackdropsFlow = MutableStateFlow(prefs.getBoolean(KEY_HIGH_RES_BACKDROPS, false))
    override val highResBackdrops: Flow<Boolean> = highResBackdropsFlow
    override val highResBackdropsEnabled: Boolean get() = highResBackdropsFlow.value

    override suspend fun setHighResBackdrops(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIGH_RES_BACKDROPS, enabled).apply()
        highResBackdropsFlow.value = enabled
    }
    override val spanishFirst: Flow<Boolean> = profiles.active
        .map { it.spanishFirst || it.spanishOnlySources }.distinctUntilChanged()

    override suspend fun setSpanishFirst(enabled: Boolean) {
        profiles.save(profiles.active.value.copy(spanishFirst = enabled))
    }

    override val spanishOnlySources: Flow<Boolean> = profiles.active
        .map { it.spanishOnlySources }.distinctUntilChanged()

    override suspend fun setSpanishOnlySources(enabled: Boolean) {
        profiles.save(profiles.active.value.copy(spanishOnlySources = enabled))
    }
    override val subtitlePreference: Flow<SubtitlePreference> = profiles.active
        .map { it.subtitlePreference }.distinctUntilChanged()

    override suspend fun setSubtitlePreference(preference: SubtitlePreference) {
        profiles.save(profiles.active.value.copy(subtitlePreference = preference))
    }

    override val subtitleAppearance: Flow<SubtitleAppearance> = profiles.active
        .map { it.subtitleAppearance }.distinctUntilChanged()

    override suspend fun setSubtitleAppearance(appearance: SubtitleAppearance) {
        profiles.save(profiles.active.value.copy(subtitleAppearance = appearance.normalized()))
    }

    override val experimentalSubtitleSync: Flow<Boolean> = profiles.active
        .map { it.experimentalSubtitleSync }.distinctUntilChanged()

    override suspend fun setExperimentalSubtitleSync(enabled: Boolean) {
        profiles.save(profiles.active.value.copy(experimentalSubtitleSync = enabled))
    }

    override val matchContentFrameRate: Flow<Boolean> = profiles.active
        .map { it.matchContentFrameRate }.distinctUntilChanged()

    override suspend fun setMatchContentFrameRate(enabled: Boolean) {
        profiles.save(profiles.active.value.copy(matchContentFrameRate = enabled))
    }

    override val audioEnhancement: Flow<AudioEnhancementMode> = profiles.active
        .map { it.audioEnhancement }.distinctUntilChanged()

    override suspend fun setAudioEnhancement(mode: AudioEnhancementMode) {
        profiles.save(profiles.active.value.copy(audioEnhancement = mode))
    }

    private val autoNextFlow = MutableStateFlow(prefs.getBoolean(KEY_AUTO_NEXT, true))
    override val autoNextEpisode: Flow<Boolean> = autoNextFlow

    override suspend fun setAutoNextEpisode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_NEXT, enabled).apply()
        autoNextFlow.value = enabled
    }

    private val softwareAudioDecodingFlow = MutableStateFlow(prefs.getBoolean(KEY_SOFTWARE_AUDIO_DECODING, false))
    override val softwareAudioDecoding: Flow<Boolean> = softwareAudioDecodingFlow

    override suspend fun setSoftwareAudioDecoding(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SOFTWARE_AUDIO_DECODING, enabled).apply()
        softwareAudioDecodingFlow.value = enabled
    }

    private val autoSoftwareAudioFlow = MutableStateFlow(prefs.getBoolean(KEY_AUTO_SOFTWARE_AUDIO, true))
    override val autoSoftwareAudio: Flow<Boolean> = autoSoftwareAudioFlow

    override suspend fun setAutoSoftwareAudio(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SOFTWARE_AUDIO, enabled).apply()
        autoSoftwareAudioFlow.value = enabled
    }

    // Stored as "key|timestampMs" so broken links automatically expire after 60 days.
    private val brokenStamps: MutableMap<String, Long> = loadBrokenStamps()
    private val brokenSourcesFlow = MutableStateFlow(brokenStamps.keys.toSet())
    override val brokenSourceIds: Flow<Set<String>> = brokenSourcesFlow

    private fun loadBrokenStamps(): MutableMap<String, Long> {
        val now = System.currentTimeMillis()
        val stored = prefs.getStringSet(KEY_BROKEN_SOURCES, null).orEmpty()
        val live = stored.associate { entry ->
            val cut = entry.lastIndexOf('|')
            val stamp = if (cut > 0) entry.substring(cut + 1).toLongOrNull() else null
            (if (stamp != null) entry.substring(0, cut) else entry) to (stamp ?: now)
        }.filterValues { now - it < BROKEN_SOURCE_TTL_MS }.toMutableMap()
        val encoded = live.map { (k, t) -> "$k|$t" }.toSet()
        if (encoded != stored) prefs.edit().putStringSet(KEY_BROKEN_SOURCES, encoded).apply()
        return live
    }

    override suspend fun markSourceBroken(id: String) {
        brokenStamps[id] = System.currentTimeMillis()
        prefs.edit().putStringSet(KEY_BROKEN_SOURCES, brokenStamps.map { (k, t) -> "$k|$t" }.toSet()).apply()
        brokenSourcesFlow.value = brokenStamps.keys.toSet()
    }

    override suspend fun clearBrokenSources() {
        brokenStamps.clear()
        prefs.edit().remove(KEY_BROKEN_SOURCES).apply()
        brokenSourcesFlow.value = emptySet()
    }

    private val videoFitFlow = MutableStateFlow(
        prefs.getString(KEY_VIDEO_FIT, null)?.let { name -> VideoFit.entries.firstOrNull { it.name == name } }
            ?: VideoFit.FIT,
    )
    override val videoFit: Flow<VideoFit> = videoFitFlow

    override suspend fun setVideoFit(fit: VideoFit) {
        prefs.edit().putString(KEY_VIDEO_FIT, fit.name).apply()
        videoFitFlow.value = fit
    }

    private val switchPickedFlow = MutableStateFlow(prefs.getBoolean(KEY_SWITCH_PICKED_SOURCE, true))
    override val switchFromPickedSource: Flow<Boolean> = switchPickedFlow

    override suspend fun setSwitchFromPickedSource(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SWITCH_PICKED_SOURCE, enabled).apply()
        switchPickedFlow.value = enabled
    }
    private val searchQwertyFlow = MutableStateFlow(prefs.getBoolean(KEY_SEARCH_QWERTY, false))
    override val searchQwerty: Flow<Boolean> = searchQwertyFlow

    override suspend fun setSearchQwerty(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SEARCH_QWERTY, enabled).apply()
        searchQwertyFlow.value = enabled
    }
    override val hiddenCategories: Flow<Set<String>> = profiles.active
        .map { it.hiddenCategories }.distinctUntilChanged()

    override suspend fun setHiddenCategories(names: Set<String>) {
        profiles.save(profiles.active.value.copy(hiddenCategories = names))
    }

    private val homeRowItemLimitFlow = MutableStateFlow(
        prefs.getInt(KEY_HOME_ROW_ITEM_LIMIT, SettingsRepository.DEFAULT_HOME_ROW_ITEM_LIMIT)
            .coerceIn(SettingsRepository.MIN_HOME_ROW_ITEM_LIMIT, SettingsRepository.MAX_HOME_ROW_ITEM_LIMIT),
    )
    override val homeRowItemLimit: Flow<Int> = homeRowItemLimitFlow

    override suspend fun setHomeRowItemLimit(limit: Int) {
        val normalized = limit.coerceIn(
            SettingsRepository.MIN_HOME_ROW_ITEM_LIMIT,
            SettingsRepository.MAX_HOME_ROW_ITEM_LIMIT,
        )
        prefs.edit().putInt(KEY_HOME_ROW_ITEM_LIMIT, normalized).apply()
        homeRowItemLimitFlow.value = normalized
    }

    private val debridFlow = MutableStateFlow(
        runCatching { DebridService.valueOf(prefs.getString(KEY_DEBRID, null) ?: "") }
            .getOrDefault(DebridService.ALLDEBRID),
    )
    override val debridService: Flow<DebridService> = debridFlow

    private val providersFlow = MutableStateFlow(
        enabledSourceProviders(
            prefs.getStringSet(KEY_PROVIDERS_OFF, null)
                ?.mapNotNull { n -> SourceProvider.entries.firstOrNull { it.name == n } }?.toSet(),
        ),
    )
    override val sourceProviders: Flow<Set<SourceProvider>> = providersFlow

    override suspend fun setSourceProviders(providers: Set<SourceProvider>) {
        prefs.edit().putStringSet(KEY_PROVIDERS_OFF, (SourceProvider.entries.toSet() - providers).map { it.name }.toSet()).apply()
        providersFlow.value = providers
    }

    private val sourceExclusionsFlow = MutableStateFlow(
        SourceExclusions(
            qualities = prefs.getStringSet(KEY_EXCLUDED_QUALITIES, null).orEmpty().mapNotNull { name ->
                Quality.entries.firstOrNull { it.name == name }
            }.toSet(),
            hdrTypes = prefs.getStringSet(KEY_EXCLUDED_HDR_TYPES, null).orEmpty().mapNotNull { name ->
                HdrType.entries.firstOrNull { it.name == name }
            }.toSet(),
            audioCodecs = prefs.getStringSet(KEY_EXCLUDED_AUDIO_CODECS, null).orEmpty().mapNotNull { name ->
                AudioCodec.entries.firstOrNull { it.name == name }
            }.toSet(),
            maxSizeBytes = prefs.getLong(KEY_MAX_SOURCE_SIZE_BYTES, 0L).takeIf { it > 0L },
            exclude3d = prefs.getBoolean(KEY_EXCLUDE_3D, true),
        ),
    )
    override val sourceExclusions: Flow<SourceExclusions> = sourceExclusionsFlow

    override suspend fun setSourceExclusions(exclusions: SourceExclusions) {
        val normalized = exclusions.copy(maxSizeBytes = exclusions.maxSizeBytes?.takeIf { it > 0L })
        prefs.edit()
            .putStringSet(KEY_EXCLUDED_QUALITIES, normalized.qualities.map { it.name }.toSet())
            .putStringSet(KEY_EXCLUDED_HDR_TYPES, normalized.hdrTypes.map { it.name }.toSet())
            .putStringSet(KEY_EXCLUDED_AUDIO_CODECS, normalized.audioCodecs.map { it.name }.toSet())
            .putLong(KEY_MAX_SOURCE_SIZE_BYTES, normalized.maxSizeBytes ?: 0L)
            .putBoolean(KEY_EXCLUDE_3D, normalized.exclude3d)
            .apply()
        sourceExclusionsFlow.value = normalized
    }

    private val hdrPreferenceFlow = MutableStateFlow(
        runCatching { HdrPreference.valueOf(prefs.getString(KEY_HDR_PREFERENCE, null) ?: "") }
            .getOrDefault(HdrPreference.AUTOMATIC),
    )
    override val hdrPreference: Flow<HdrPreference> = hdrPreferenceFlow

    override suspend fun setHdrPreference(preference: HdrPreference) {
        prefs.edit().putString(KEY_HDR_PREFERENCE, preference.name).apply()
        hdrPreferenceFlow.value = preference
    }

    private val sourceSortConfigFlow = MutableStateFlow(readSourceSortConfig())
    override val sourceSortConfig: Flow<SourceSortConfig> = sourceSortConfigFlow

    override suspend fun setSourceSortConfig(config: SourceSortConfig) {
        val normalized = config.normalized()
        prefs.edit()
            .putString(KEY_SOURCE_PRIORITY_ORDER, normalized.priorityOrder.joinToString(",") { it.name })
            .putString(KEY_SOURCE_QUALITY_PREFERENCE, normalized.qualityPreference.name)
            .putString(KEY_SOURCE_SIZE_PREFERENCE, normalized.sizePreference.name)
            .putString(KEY_SOURCE_LANGUAGE_PREFERENCE, normalized.languagePreference.name)
            .apply()
        sourceSortConfigFlow.value = normalized
    }

    private fun readSourceSortConfig(): SourceSortConfig {
        val order = prefs.getString(KEY_SOURCE_PRIORITY_ORDER, null)
            ?.split(',')
            ?.mapNotNull { name -> SourcePriorityCriterion.entries.firstOrNull { it.name == name.trim() } }
            ?: SourceSortConfig.DEFAULT_ORDER
        val quality = prefs.getString(KEY_SOURCE_QUALITY_PREFERENCE, null)
            ?.let { name -> QualityPreference.entries.firstOrNull { it.name == name } }
            ?: QualityPreference.HIGHEST
        val size = prefs.getString(KEY_SOURCE_SIZE_PREFERENCE, null)
            ?.let { name -> SizePreference.entries.firstOrNull { it.name == name } }
            ?: SizePreference.LARGEST
        val language = prefs.getString(KEY_SOURCE_LANGUAGE_PREFERENCE, null)
            ?.let { name -> SourceLanguagePreference.entries.firstOrNull { it.name == name } }
            ?: SourceLanguagePreference.FOLLOW_PROFILE
        return SourceSortConfig(
            priorityOrder = order,
            qualityPreference = quality,
            sizePreference = size,
            languagePreference = language,
        ).normalized()
    }

    override suspend fun setDebridService(service: DebridService) {
        prefs.edit().putString(KEY_DEBRID, service.name).apply()
        debridFlow.value = service
    }

    private val customM3uUrlFlow = MutableStateFlow(
        prefs.getString(KEY_CUSTOM_M3U_URL, null)?.trim()?.takeIf { it.isNotEmpty() },
    )
    override val customM3uUrl: Flow<String?> = customM3uUrlFlow

    override suspend fun setCustomM3uUrl(url: String?) {
        val normalized = url?.trim()?.takeIf { it.isNotEmpty() }
        prefs.edit().apply {
            if (normalized == null) remove(KEY_CUSTOM_M3U_URL) else putString(KEY_CUSTOM_M3U_URL, normalized)
        }.apply()
        customM3uUrlFlow.value = normalized
    }

    override val language: AppLanguage get() = Lang.current

    override suspend fun setLanguage(language: AppLanguage) {
        prefs.edit().putString(AppLanguage.PREF_KEY, language.name).commit()
    }

    override val appTheme: Flow<AppTheme> = profiles.active
        .map { it.theme }.distinctUntilChanged()
    override val appThemeCurrent: AppTheme get() = profiles.active.value.theme

    override suspend fun setAppTheme(theme: AppTheme) {
        profiles.save(profiles.active.value.copy(theme = theme))
    }

    override val token: Flow<String?> = tokenFlow
    override val catalogProvider: Flow<CatalogProvider> = catalogProviderFlow
    override val deviceOptimization: Flow<DeviceOptimization> = deviceOptimizationFlow
    override val maxBufferSeconds: Flow<Int> = maxBufferFlow
    override val seekThumbnails: Flow<Boolean> = seekThumbnailsFlow

    override suspend fun setDeviceOptimization(optimization: DeviceOptimization) {
        prefs.edit().putString(KEY_DEVICE_OPTIMIZATION, optimization.name).apply()
        deviceOptimizationFlow.value = optimization
    }

    override suspend fun setSeekThumbnails(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SEEK_THUMBNAILS, enabled).apply()
        seekThumbnailsFlow.value = enabled
    }

    override suspend fun setToken(token: String?) {
        tokenStore.token = token
        tokenFlow.value = token
    }

    override suspend fun setCatalogProvider(provider: CatalogProvider) {
        prefs.edit().putString(KEY_PROVIDER, provider.name).apply()
        catalogProviderFlow.value = provider
    }

    override suspend fun setMaxBufferSeconds(seconds: Int) {
        prefs.edit().putInt(KEY_BUFFER, seconds.coerceIn(MIN_BUFFER, MAX_BUFFER)).apply()
        maxBufferFlow.value = seconds.coerceIn(MIN_BUFFER, MAX_BUFFER)
    }

    private companion object {
        const val KEY_PROVIDER = "catalog_provider"
        const val KEY_DEVICE_OPTIMIZATION = "device_optimization"
        const val KEY_BUFFER = "max_buffer_seconds"
        const val KEY_SEEK_THUMBNAILS = "seek_thumbnails"
        const val KEY_LIGHTWEIGHT_UI = "lightweight_ui"
        const val KEY_SOFT_BACKDROPS = "soft_backdrops"
        const val KEY_HIGH_RES_BACKDROPS = "high_res_backdrops"
        const val KEY_SEARCH_QWERTY = "search_qwerty"
        const val KEY_AUTO_NEXT = "auto_next_episode"
        const val KEY_SOFTWARE_AUDIO_DECODING = "software_audio_decoding"
        const val KEY_AUTO_SOFTWARE_AUDIO = "auto_software_audio"
        const val KEY_BROKEN_SOURCES = "source_broken_ids"
        const val BROKEN_SOURCE_TTL_MS = 60L * 24 * 60 * 60 * 1000L
        const val KEY_VIDEO_FIT = "video_fit"
        const val KEY_SWITCH_PICKED_SOURCE = "switch_from_picked_source"
        const val KEY_HOME_ROW_ITEM_LIMIT = "home_row_item_limit"
        const val KEY_DEBRID = "debrid_service"
        const val KEY_PROVIDERS_OFF = "source_providers_off"
        const val KEY_EXCLUDED_QUALITIES = "source_excluded_qualities"
        const val KEY_EXCLUDED_HDR_TYPES = "source_excluded_hdr_types"
        const val KEY_EXCLUDED_AUDIO_CODECS = "source_excluded_audio_codecs"
        const val KEY_MAX_SOURCE_SIZE_BYTES = "source_max_size_bytes"
        const val KEY_EXCLUDE_3D = "source_exclude_3d"
        const val KEY_HDR_PREFERENCE = "hdr_preference"
        const val KEY_SOURCE_PRIORITY_ORDER = "source_priority_order"
        const val KEY_SOURCE_QUALITY_PREFERENCE = "source_quality_preference"
        const val KEY_SOURCE_SIZE_PREFERENCE = "source_size_preference"
        const val KEY_SOURCE_LANGUAGE_PREFERENCE = "source_language_preference"
        const val KEY_CUSTOM_M3U_URL = "custom_m3u_url"
        const val MIN_BUFFER = 20
        const val MAX_BUFFER = 100
    }
}
