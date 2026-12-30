package website.rubiks.runiyomi

import android.Manifest.permission.READ_EXTERNAL_STORAGE
import android.Manifest.permission.WRITE_EXTERNAL_STORAGE
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import website.rubiks.runiyomi.app.App
import website.rubiks.runiyomi.app.AppState

/** Keeps the open screen when the phone is rotated. */
class MainModel(app: Application) : ViewModel() {
    val state = AppState(PhonePlatform(app), viewModelScope)
}

class MainActivity : ComponentActivity() {
    private val model by viewModels<MainModel> { viewModelFactory { initializer { MainModel(application) } } }
    private val askPermission = registerForActivityResult(RequestMultiplePermissions()) { model.state.checkAccess() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val state = model.state
        state.requestAccess = ::requestFileAccess
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        setContent {
            BackHandler(state.canGoBack) { state.back() }
            LaunchedEffect(state.fullscreen) {
                if (state.fullscreen) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
            }
            App(state)
        }
    }

    override fun onResume() {
        super.onResume()
        model.state.checkAccess()
    }

    override fun onDestroy() {
        model.state.requestAccess = {}
        super.onDestroy()
    }

    private fun requestFileAccess() {
        if (Build.VERSION.SDK_INT < 30) return askPermission.launch(arrayOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE))
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }
}
