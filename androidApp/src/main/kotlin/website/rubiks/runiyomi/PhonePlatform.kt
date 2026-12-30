package website.rubiks.runiyomi

import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Environment
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import website.rubiks.runiyomi.app.Platform
import website.rubiks.runiyomi.app.VideoRequest
import website.rubiks.runiyomi.library.ReadingProgress
import website.rubiks.runiyomi.library.openPhoneDatabase

class PhonePlatform(private val context: Context) : Platform {
    private val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    override val files = FileSystem.SYSTEM
    override val background = Dispatchers.IO
    override val savedFolder: Path =
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).resolve("Runiyomi").toOkioPath()

    override val progress by lazy { ReadingProgress(openPhoneDatabase(context)) }

    /** The phone's own storage, then any SD card. */
    override val folderRoots: List<Path>
        get() {
            val main = Environment.getExternalStorageDirectory()
            val cards = context.getExternalFilesDirs(null).filterNotNull()
                .mapNotNull { it.path.substringBefore("/Android/data/", "").takeIf(String::isNotEmpty) }
            return (listOf(main.path) + cards).distinct().map { java.io.File(it).toOkioPath() }
        }

    override fun hasFileAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else context.checkSelfPermission(WRITE_EXTERNAL_STORAGE) == PERMISSION_GRANTED

    override fun now() = System.currentTimeMillis()

    override fun setting(key: String): String? = settings.getString(key, null)

    override fun saveSetting(key: String, value: String) = settings.edit().putString(key, value).apply()

    override val playsVideo = true

    @Composable
    override fun Video(video: VideoRequest, modifier: Modifier) = VideoPlayer(video, modifier)
}
