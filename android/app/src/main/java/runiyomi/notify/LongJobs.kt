package runiyomi.notify

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.notificationBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import java.text.NumberFormat
import kotlin.time.Duration.Companion.seconds
import mihon.icons.materialsymbols.R as MaterialSymbolsR

/**
 * Work that can take a while, mostly on the user's own files. It shows in the notifications how far it is, and goes on while
 * the app is minimized. The work itself runs elsewhere and only tells this how it's going.
 */
@Inject
@SingleIn(AppScope::class)
class LongJobs(
    private val context: Context,
    private val securityPreferences: SecurityPreferences,
    @AppCoroutineScope private val scope: CoroutineScope,
) {

    enum class Kind(val notificationId: Int, val titleRes: StringResource) {
        /** Looking into the local folders. */
        READING(Notifications.ID_LOCAL_READING, MR.strings.notification_reading_local),

        /** Converting or merging chapters. */
        WRITING(Notifications.ID_LOCAL_WRITING, MR.strings.notification_writing_chapters),

        /** Getting the covers and chapters of manga that came from another phone. */
        SYNCED(Notifications.ID_SYNCED_LOADING, MR.strings.notification_loading_synced),

        /** Sending a chapter that an author publishes. */
        SENDING(Notifications.ID_CHAPTER_SENDING, MR.strings.notification_sending_chapter),
    }

    /**
     * @param part how much is done, from 0 to 1.
     * @param name what it's busy with.
     * @param stop ends it early. Null if that isn't possible.
     */
    data class Job(val part: Float, val name: String, val stop: (() -> Unit)? = null)

    private val jobs = Kind.entries.associateWith { MutableStateFlow<Job?>(null) }

    /** Null while there's nothing to do. */
    fun job(kind: Kind): StateFlow<Job?> = jobs.getValue(kind)

    fun show(kind: Kind, job: Job) {
        val current = jobs.getValue(kind)
        val isNew = current.value == null
        current.value = job
        if (!isNew) return
        scope.launch {
            // Most of the time it's over before anyone could read a notification
            delay(WAIT)
            if (current.value != null) LongJobWorker.start(context, kind)
        }
    }

    fun finish(kind: Kind) {
        jobs.getValue(kind).value = null
    }

    fun stop(kind: Kind) {
        jobs.getValue(kind).value?.stop?.invoke()
    }

    fun notification(kind: Kind): Notification {
        val job = job(kind).value
        return context.notificationBuilder(Notifications.CHANNEL_LOCAL_PROGRESS) {
            val percent = NumberFormat.getPercentInstance().format(job?.percent?.div(100.0) ?: 0.0)
            setContentTitle(context.stringResource(kind.titleRes, percent))
            if (job != null && !securityPreferences.hideNotificationContent.get()) setContentText(job.name)
            setProgress(100, job?.percent ?: 0, job == null)
            setSmallIcon(R.drawable.ic_runiyomi)
            setLargeIcon(BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher))
            setOngoing(true)
            setOnlyAlertOnce(true)
            setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            setContentIntent(openApp())
            if (job?.stop != null) {
                addAction(
                    MaterialSymbolsR.drawable.rounded_close,
                    context.stringResource(MR.strings.action_cancel),
                    NotificationReceiver.stopLongJobPendingBroadcast(context, kind),
                )
            }
        }.build()
    }

    private val Job.percent get() = (part * 100).toInt().coerceIn(0, 100)

    /** Back to where the user left the app, like its icon does. */
    private fun openApp(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private companion object {
        val WAIT = 1.seconds
    }
}
