package website.rubiks.runiyomi.app

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import website.rubiks.runiyomi.library.ReadingProgress
import website.rubiks.runiyomi.library.openDesktopDatabase
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.Properties
import javax.swing.JFileChooser

class DesktopPlatform(private val settingsFile: File, override val savedFolder: Path) : Platform {
    override val files = FileSystem.SYSTEM
    override val background = Dispatchers.IO
    private val settings = Properties().apply { if (settingsFile.exists()) settingsFile.inputStream().use(::load) }

    override val progress by lazy {
        settingsFile.parentFile.mkdirs()
        ReadingProgress(openDesktopDatabase(settingsFile.resolveSibling("library.db")))
    }

    override fun now() = System.currentTimeMillis()

    override fun setting(key: String): String? = settings.getProperty(key)

    override fun saveSetting(key: String, value: String) {
        settings.setProperty(key, value)
        settingsFile.parentFile.mkdirs()
        settingsFile.outputStream().use { settings.store(it, null) }
    }

    override fun pickFolder(): Path? {
        if (!isMac) {
            val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
            return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.toOkioPath() else null
        }
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            val dialog = FileDialog(null as Frame?, "Choose your manga folder").apply { isVisible = true }
            return dialog.file?.let { File(dialog.directory, it).toOkioPath() }
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    }
}

private val isMac = System.getProperty("os.name").startsWith("Mac")

private fun settingsFolder(): File {
    val home = File(System.getProperty("user.home"))
    val windows = System.getenv("APPDATA")
    return when {
        isMac -> home.resolve("Library/Application Support/Runiyomi")
        windows != null -> File(windows, "Runiyomi")
        else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "runiyomi")
    }
}

fun main() = application {
    Window(::exitApplication, title = "Runiyomi") {
        val scope = rememberCoroutineScope()
        val state = remember {
            val saved = File(System.getProperty("user.home"), "Pictures/Runiyomi").toOkioPath()
            AppState(DesktopPlatform(settingsFolder().resolve("settings.properties"), saved), scope)
        }
        App(state)
    }
}
