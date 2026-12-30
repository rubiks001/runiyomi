package runiyomi.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.notificationManager
import eu.kanade.tachiyomi.util.system.notify
import eu.kanade.tachiyomi.util.system.updaterEnabled
import eu.kanade.tachiyomi.util.system.workManager
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.Constants
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.i18n.MR
import java.util.concurrent.TimeUnit

/**
 * Looks for a new version of the app about once a day, also while it's closed, and says so once for each one.
 * Opening the app looks too, see [MainActivity].
 */
class AppUpdateWorker(private val context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val preferences = context.appGraph.basePreferences
        if (!updaterEnabled || !preferences.appUpdateNotices.get()) return Result.success()
        try {
            val result = context.appGraph.updateChecker.checkForUpdate()
            if (result is GetApplicationRelease.Result.NewUpdate) tell(result.release)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Opening the app or tomorrow's look finds it instead
            logcat(LogPriority.ERROR, e)
        }
        return Result.success()
    }

    private fun tell(release: Release) {
        val preferences = context.appGraph.basePreferences
        val isKnown = release.version == preferences.appUpdateTold.get() ||
            release.version == preferences.skippedAppUpdate.get()
        if (isKnown || !context.notificationManager.areNotificationsEnabled()) return

        val intent = Intent(context, MainActivity::class.java)
            .setAction(Constants.SHORTCUT_APP_UPDATE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        context.notify(Notifications.ID_APP_UPDATE, Notifications.CHANNEL_APP_UPDATE) {
            setSmallIcon(R.drawable.ic_runiyomi)
            setContentTitle(context.stringResource(MR.strings.app_update_title, release.version))
            setContentText(release.news)
            setStyle(NotificationCompat.BigTextStyle().bigText(release.news))
            setContentIntent(PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            setAutoCancel(true)
        }
        preferences.appUpdateTold.set(release.version)
    }

    companion object {
        private const val WORK_NAME = "AppUpdate"

        /** Starts or stops the daily look, depending on the user's setting. */
        fun setup(context: Context) {
            if (!updaterEnabled || !context.appGraph.basePreferences.appUpdateNotices.get()) {
                context.workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<AppUpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            // Replacing it on every start would begin its day over
            context.workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
