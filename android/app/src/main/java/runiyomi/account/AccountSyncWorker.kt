package runiyomi.account

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.util.system.workManager
import mihon.app.di.appGraph
import java.util.concurrent.TimeUnit

/** Saves what was done in the app after it was left. */
class AccountSyncWorker(private val context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val graph = context.appGraph
        if (graph.accountPreferences.token.get().isEmpty() || !graph.accountPreferences.syncsByItself.get()) return Result.success()
        val result = graph.accountSync.sync()
        // After this one, which would otherwise end itself
        if (result is SyncResult.Done && result.waitSeconds != null) start(context, result.waitSeconds * 1000, ExistingWorkPolicy.APPEND_OR_REPLACE)
        val isWorthTrying = result is SyncResult.Failed && result.reason in listOf("offline", "broken")
        return if (isWorthTrying && runAttemptCount < TRIES) Result.retry() else Result.success()
    }

    companion object {
        private const val WORK_NAME = "AccountSync"
        private const val TRIES = 4

        /** @param delay in milliseconds. */
        fun start(context: Context, delay: Long, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
            val request = OneTimeWorkRequestBuilder<AccountSyncWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
                .build()
            context.workManager.enqueueUniqueWork(WORK_NAME, policy, request)
        }

        fun stop(context: Context) {
            context.workManager.cancelUniqueWork(WORK_NAME)
        }
    }
}
