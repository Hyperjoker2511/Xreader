package app.xreader.data.maintenance

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.xreader.XreaderApp
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * Dec7 update (§A4): the periodic door of the ONE maintenance
 * pass ([MaintenancePass]) — every 24 h, following
 * [app.xreader.data.sync.AutoBackupWorker]'s periodic
 * precedent. The pass itself decides what is safe to clean;
 * this worker only checks the owner's switch and tells (via
 * the pass's notification) when something worth mentioning
 * was reclaimed. Failure is quiet: the next period retries,
 * and the Storage screen's last-pass line stays honest.
 */
class MaintenanceWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? XreaderApp ?: return Result.failure()
        val container = app.container
        val settings = container.maintenancePrefs.settings.first()
        if (!settings.autoEnabled) return Result.success()
        return runCatching {
            container.maintenancePass.runPass(
                MaintenancePass.Trigger.PERIODIC, notify = true
            )
            Result.success()
        }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException) throw it
            Result.retry()
        }
    }

    companion object {
        const val UNIQUE_NAME = "xreader-maintenance-daily"

        fun schedule(context: Context) {
            runCatching {
                val request = PeriodicWorkRequestBuilder<MaintenanceWorker>(
                    24, TimeUnit.HOURS
                ).build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(
                        UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
                    )
            }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context.applicationContext)
                    .cancelUniqueWork(UNIQUE_NAME)
            }
        }
    }
}
