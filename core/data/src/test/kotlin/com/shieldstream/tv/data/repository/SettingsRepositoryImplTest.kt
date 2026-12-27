package com.shieldstream.tv.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.shieldstream.tv.data.security.TokenStore
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.domain.SettingsRepository
import com.shieldstream.tv.model.AppLanguage
import com.shieldstream.tv.model.AudioCodec
import com.shieldstream.tv.model.HdrPreference
import com.shieldstream.tv.model.HdrType
import com.shieldstream.tv.model.Profile
import com.shieldstream.tv.model.Quality
import com.shieldstream.tv.model.QualityPreference
import com.shieldstream.tv.model.SizePreference
import com.shieldstream.tv.model.SourceExclusions
import com.shieldstream.tv.model.SourceLanguagePreference
import com.shieldstream.tv.model.SourcePriorityCriterion
import com.shieldstream.tv.model.SourceSizeLimits
import com.shieldstream.tv.model.SourceSortConfig
import com.shieldstream.tv.model.VideoFit
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsRepositoryImplTest {

    private lateinit var context: Context

    @Before
    fun clearSettings() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AppLanguage.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `home row limit defaults to 30 and persists across reloads`() = runTest {
        assertEquals(
            SettingsRepository.DEFAULT_HOME_ROW_ITEM_LIMIT,
            repository().homeRowItemLimit.first(),
        )

        val settings = repository()
        settings.setHomeRowItemLimit(50)

        assertEquals(50, settings.homeRowItemLimit.first())
        assertEquals(50, repository().homeRowItemLimit.first())
    }

    @Test
    fun `home row limit is clamped to the supported range`() = runTest {
        val repository = repository()

        repository.setHomeRowItemLimit(0)
        assertEquals(SettingsRepository.MIN_HOME_ROW_ITEM_LIMIT, repository.homeRowItemLimit.first())

        repository.setHomeRowItemLimit(1_000)
        assertEquals(SettingsRepository.MAX_HOME_ROW_ITEM_LIMIT, repository.homeRowItemLimit.first())
    }

    @Test
    fun `source exclusions default exclude3d on and persist across reloads`() = runTest {
        assertEquals(SourceExclusions(), repository().sourceExclusions.first())
        assertEquals(true, repository().sourceExclusions.first().exclude3d)
        val exclusions = SourceExclusions(
            qualities = setOf(Quality.UHD_2160, Quality.SD),
            hdrTypes = setOf(HdrType.DOLBY_VISION),
            audioCodecs = setOf(AudioCodec.DOLBY_TRUEHD, AudioCodec.DTS),
            maxSizeBytes = SourceSizeLimits.gigabytes(8),
            exclude3d = false,
        )

        val settings = repository()
        settings.setSourceExclusions(exclusions)

        assertEquals(exclusions, settings.sourceExclusions.first())
        assertEquals(exclusions, repository().sourceExclusions.first())

        settings.setSourceExclusions(exclusions.copy(exclude3d = true))
        assertEquals(true, repository().sourceExclusions.first().exclude3d)
    }

    @Test
    fun `soft backdrops default on and persist across reloads`() = runTest {
        assertEquals(true, repository().softBackdrops.first())

        repository().setSoftBackdrops(false)

        assertEquals(false, repository().softBackdrops.first())
        assertEquals(false, repository().softBackdropsEnabled)
    }

    @Test
    fun `high resolution backdrops default off and persist across reloads`() = runTest {
        assertEquals(false, repository().highResBackdrops.first())

        repository().setHighResBackdrops(true)

        assertEquals(true, repository().highResBackdrops.first())
        assertEquals(true, repository().highResBackdropsEnabled)
    }

    @Test
    fun `video fit and switch from picked source persist across reloads`() = runTest {
        assertEquals(VideoFit.FIT, repository().videoFit.first())
        assertEquals(true, repository().switchFromPickedSource.first())

        val settings = repository()
        settings.setVideoFit(VideoFit.ZOOM)
        settings.setSwitchFromPickedSource(false)

        assertEquals(VideoFit.ZOOM, repository().videoFit.first())
        assertEquals(false, repository().switchFromPickedSource.first())
    }

    @Test
    fun `hdr preference defaults to AUTOMATIC and persists across reloads`() = runTest {
        assertEquals(HdrPreference.AUTOMATIC, repository().hdrPreference.first())

        repository().setHdrPreference(HdrPreference.PREFER_SDR)
        assertEquals(HdrPreference.PREFER_SDR, repository().hdrPreference.first())

        repository().setHdrPreference(HdrPreference.IGNORE)
        assertEquals(HdrPreference.IGNORE, repository().hdrPreference.first())
    }

    @Test
    fun `source sort config defaults and persists normalized across reloads`() = runTest {
        assertEquals(SourceSortConfig.DEFAULT, repository().sourceSortConfig.first())

        val custom = SourceSortConfig(
            priorityOrder = listOf(
                SourcePriorityCriterion.QUALITY,
                SourcePriorityCriterion.SIZE,
                SourcePriorityCriterion.CACHED,
                SourcePriorityCriterion.LANGUAGE,
                SourcePriorityCriterion.HDR,
                SourcePriorityCriterion.SEEDS,
            ),
            qualityPreference = QualityPreference.PREFER_1080P,
            sizePreference = SizePreference.SMALLEST,
            languagePreference = SourceLanguagePreference.ORIGINAL_FIRST,
        )
        repository().setSourceSortConfig(custom)

        assertEquals(custom, repository().sourceSortConfig.first())
    }

    private fun repository(): SettingsRepositoryImpl {
        val tokenStore = mockk<TokenStore> { every { token } returns null }
        val profiles = mockk<ProfileRepository> {
            every { active } returns MutableStateFlow(Profile("main", "Main", 0))
        }
        return SettingsRepositoryImpl(context, tokenStore, profiles)
    }
}
