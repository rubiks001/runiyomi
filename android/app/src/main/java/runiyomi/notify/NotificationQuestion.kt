package runiyomi.notify

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.domain.base.BasePreferences
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.notificationManager
import kotlinx.coroutines.flow.MutableStateFlow
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/**
 * Android shows no notifications of an app until the user allows them, and the first setup can be skipped. So this asks
 * once, when there would have been something to see.
 */
object NotificationQuestion {

    private val worthAsking = setOf(
        Notifications.CHANNEL_LIBRARY_PROGRESS,
        Notifications.CHANNEL_NEW_CHAPTERS,
        Notifications.CHANNEL_DOWNLOADER_PROGRESS,
        Notifications.CHANNEL_LOCAL_PROGRESS,
    )

    private val isMissed = MutableStateFlow(false)

    /** Call when a notification couldn't be shown. */
    fun missed(channelId: String?) {
        if (channelId in worthAsking) isMissed.value = true
    }

    @Composable
    fun Dialog(preferences: BasePreferences) {
        val isMissed by isMissed.collectAsState()
        val wasAsked by preferences.askedForNotifications.collectAsState()
        val activity = LocalActivity.current ?: return
        if (!isMissed || wasAsked || activity.notificationManager.areNotificationsEnabled()) return

        val close = { preferences.askedForNotifications.set(true) }
        val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            close()
            // Android doesn't ask again after someone refused twice, only its settings can change that
            if (!isGranted && !activity.canAskAgain()) activity.openNotificationSettings()
        }
        AlertDialog(
            onDismissRequest = close,
            icon = { CubeAnimation(CubeScene.NEW_CHAPTER, Modifier.height(72.dp)) },
            title = { Text(stringResource(MR.strings.notifications_question)) },
            text = { Text(stringResource(MR.strings.notifications_question_text)) },
            confirmButton = {
                Button(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            request.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            close()
                            activity.openNotificationSettings()
                        }
                    },
                ) {
                    Text(stringResource(MR.strings.notifications_allow))
                }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(MR.strings.action_not_now)) } },
        )
    }

    private fun Activity.canAskAgain() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)

    private fun Context.openNotificationSettings() {
        startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
        )
    }
}
