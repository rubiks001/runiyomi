package runiyomi.notify

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notify
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.takeWhile
import mihon.app.di.appGraph
import kotlin.time.Duration.Companion.milliseconds

/** Keeps the app running and the notification up to date for as long as one of the [LongJobs] takes. */
class LongJobWorker(private val context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    private val jobs = context.appGraph.longJobs
    private val kind = LongJobs.Kind.valueOf(inputData.getString(KEY_KIND)!!)

    override suspend fun doWork(): Result {
        // Also when Android starts it again after the app was closed, as the work itself is gone then
        if (jobs.job(kind).value == null) return Result.success()
        setForegroundSafely()
        try {
            jobs.job(kind).takeWhile { it != null }.collect {
                context.notify(kind.notificationId, jobs.notification(kind))
                // Android skips updates that come faster
                delay(INTERVAL)
            }
        } finally {
            context.cancelNotification(kind.notificationId)
        }
        return Result.success()
    }

    override suspend fun getForegroundInfo() = ForegroundInfo(
        kind.notificationId,
        jobs.notification(kind),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
    )

    companion object {
        private const val KEY_KIND = "kind"
        private val INTERVAL = 300.milliseconds

        fun start(context: Context, kind: LongJobs.Kind) {
            val request = OneTimeWorkRequestBuilder<LongJobWorker>()
                .setInputData(workDataOf(KEY_KIND to kind.name))
                .build()
            context.workManager.enqueueUniqueWork("LongJob-${kind.name}", ExistingWorkPolicy.REPLACE, request)
        }
    }
}
