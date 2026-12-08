package com.shieldstream.tv

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.shieldstream.tv.domain.ImdbRatingRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

@HiltWorker
class ImdbRatingsSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val ratings: ImdbRatingRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val synced = runCatching { ratings.sync() }.getOrDefault(false)
        return when {
            synced -> Result.success()
            runAttemptCount >= MAX_ATTEMPTS -> Result.failure()
            else -> Result.retry()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
    }
}

object ImdbRatingsScheduler {
    private const val INITIAL_WORK = "imdb_ratings_initial"
    private const val PERIODIC_WORK = "imdb_ratings_periodic"
    private const val INITIAL_DELAY_SECONDS = 5L
    private const val PERIODIC_INTERVAL_HOURS = 24L

    fun schedule(context: Context, ratings: ImdbRatingRepository) {
        val workManager = WorkManager.getInstance(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val periodic = PeriodicWorkRequestBuilder<ImdbRatingsSyncWorker>(
            PERIODIC_INTERVAL_HOURS,
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            periodic,
        )

        if (!ratings.isReady()) {
            val initial = OneTimeWorkRequestBuilder<ImdbRatingsSyncWorker>()
                .setInitialDelay(INITIAL_DELAY_SECONDS, TimeUnit.SECONDS)
                .setConstraints(constraints)
                .build()
            workManager.enqueueUniqueWork(
                INITIAL_WORK,
                ExistingWorkPolicy.KEEP,
                initial,
            )
        }
    }
}
