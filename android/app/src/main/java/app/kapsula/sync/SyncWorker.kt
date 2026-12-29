package app.kapsula.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.kapsula.KapsulaApp
import java.util.concurrent.TimeUnit

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? KapsulaApp ?: return Result.failure()
        val batch = app.repository.syncNowForWorker()
        runCatching {
            SyncNotifications.checkAndNotify(applicationContext, app.crypto)
        }
        // Only ask WorkManager to backoff-retry when no configured source succeeded;
        // otherwise a broken cloud source would put KEEP-enqueued self-hosted syncs into backoff.
        return if (batch.anyFailure && !batch.anySuccess) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_ONE_TIME = "kapsula_sync_now"
        private const val UNIQUE_PERIODIC = "kapsula_sync_periodic"

        fun enqueue(context: Context) {
            enqueueInternal(context, ExistingWorkPolicy.REPLACE)
        }

        /**
         * Non-disruptive enqueue: keeps any already-queued or running sync work
         * instead of cancelling and restarting it on rapid editor exits/resumes.
         */
        fun enqueueKeep(context: Context) {
            enqueueInternal(context, ExistingWorkPolicy.KEEP)
        }

        private fun enqueueInternal(context: Context, policy: ExistingWorkPolicy) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE_ONE_TIME,
                    policy,
                    req
                )
            }
        }

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_PERIODIC,
                    ExistingPeriodicWorkPolicy.KEEP,
                    req
                )
            }
        }
    }
}
