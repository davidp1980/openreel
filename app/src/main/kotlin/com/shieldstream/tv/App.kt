package com.shieldstream.tv

import com.shieldstream.tv.model.Lang
import com.shieldstream.tv.model.AppLanguage
import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.shieldstream.tv.data.security.TokenStore
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.hilt.work.HiltWorkerFactory
import com.shieldstream.tv.domain.EpisodeTrackingRepository
import com.shieldstream.tv.domain.ProfileRepository
import com.shieldstream.tv.watchnext.WatchNextManager
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class App : Application(), ImageLoaderFactory, Configuration.Provider {

    @Inject
    lateinit var imageLoader: ImageLoader

    @Inject
    lateinit var tokenStore: TokenStore

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var episodeTracking: EpisodeTrackingRepository

    @Inject
    lateinit var watchNext: WatchNextManager

    @Inject
    lateinit var profiles: ProfileRepository

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        val appLanguage = AppLanguage.fromName(
            getSharedPreferences(AppLanguage.PREFS, MODE_PRIVATE).getString(AppLanguage.PREF_KEY, null),
        ) ?: AppLanguage.default()
        Lang.current = appLanguage
        super.onCreate()
        Lang.current = profiles.active.value.effectiveLanguage(appLanguage)
        tokenStore.seedOnce(TokenStore.RD_TOKEN, BuildConfig.RD_TOKEN)
        tokenStore.seedOnce(TokenStore.TMDB_KEY, BuildConfig.TMDB_API_KEY)
        tokenStore.seedOnce(TokenStore.SUBDL_KEY, BuildConfig.SUBDL_API_KEY)
        watchNext.start()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            WorkManager.getInstance(this@App).cancelUniqueWork("imdb_ratings_periodic")
            WorkManager.getInstance(this@App).cancelUniqueWork("imdb_ratings_initial")
            File(filesDir, "imdb").deleteRecursively()
            IthilLibraryScheduler.schedulePeriodic(this@App)
            episodeTracking.notificationsEnabled.collect { enabled ->
                EpisodeNotificationScheduler.sync(this@App, enabled)
            }
        }
    }

    override fun newImageLoader(): ImageLoader = imageLoader
}
