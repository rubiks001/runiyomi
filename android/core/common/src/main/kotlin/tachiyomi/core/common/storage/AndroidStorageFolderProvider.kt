package tachiyomi.core.common.storage

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import java.io.File

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidStorageFolderProvider(
    private val context: Context,
) : FolderProvider {

    /** In Documents, as Android 11 and newer don't let apps make folders next to it. */
    override fun directory(): File {
        return File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            context.stringResource(MR.strings.app_name),
        )
    }

    override fun uri(folder: File): String = folder.toUri().toString()

    override fun access(): FolderAccess = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> FolderAccess.OWN_FILES
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED -> FolderAccess.ALL_FILES
        else -> FolderAccess.NOT_ALLOWED
    }
}
