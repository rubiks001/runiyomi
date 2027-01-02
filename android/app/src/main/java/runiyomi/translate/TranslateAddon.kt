package runiyomi.translate

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.extension.model.InstallStep
import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
import eu.kanade.tachiyomi.extension.util.ExtensionLoader
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.domain.extension.model.ContentWarning
import mihon.domain.extension.model.ExtensionStore
import okio.Buffer
import runiyomi.account.websiteAddress
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

/** Whose AI it is. [link] is where its keys are made, and [first] the model that suits most people. */
data class AiMaker(val id: String, val name: String, val company: String, val link: String, val first: String)
data class AiModel(val id: String, val name: String, val maker: String)

/** What the add-on has and can do. Languages are codes such as "ja" and "zh-Hans". */
data class AddonState(
    val version: String,
    val languages: List<String>,
    /** Those that the phone can translate into by itself. */
    val free: Set<String>,
    /** Those that are on the phone. */
    val ready: Set<String>,
    /** Whether it has what reads Japanese and Chinese comics well, and whether this phone could use that. */
    val readsComics: Boolean,
    val couldReadComics: Boolean,
    val makers: List<AiMaker>,
    val models: List<AiModel>,
    val model: String,
    /** The makers it has a key for. The keys themselves never leave it. */
    val keys: Set<String>,
) {
    val maker get() = models.first { it.id == model }.maker
    val hasKey get() = maker in keys

    /** What to go on with when someone changes to this maker. */
    fun modelOf(maker: AiMaker) = if (maker.id == this.maker) model else maker.first

    /** With whose it is, unless it says so itself. */
    fun nameOf(model: AiModel): String {
        val maker = makers.first { it.id == model.maker }.name
        return if (model.name.startsWith(maker)) model.name else "$maker: ${model.name}"
    }
}

/** The newest add-on on the website. */
@Serializable
data class AddonRelease(val version: String, val code: Long, val files: Map<String, AddonFile>) {
    @Serializable
    data class AddonFile(val url: String, val size: Long)

    fun forPhone(kinds: List<String> = Build.SUPPORTED_ABIS.toList()): AddonFile? = kinds.firstNotNullOfOrNull(files::get)
}

/**
 * Transight for Runiyomi, a small app without a screen that translates pages. Its code is in the Transight project,
 * in android/runiyomi, and PageDesk.kt there says what can be asked.
 */
@Inject
@SingleIn(AppScope::class)
class TranslateAddon(
    private val context: Context,
    private val network: NetworkHelper,
    private val installer: ExtensionInstaller,
    private val json: Json,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val mutableState = MutableStateFlow<AddonState?>(null)

    /** Null while it isn't there, or nobody asked yet. */
    val state: StateFlow<AddonState?> = mutableState.asStateFlow()

    private val mutableStep = MutableStateFlow<InstallStep>(InstallStep.Idle)
    val step: StateFlow<InstallStep> = mutableStep.asStateFlow()

    private val mutableDownloading = MutableStateFlow<String?>(null)

    /** The language that's on its way, or [COMICS]. */
    val downloading: StateFlow<String?> = mutableDownloading.asStateFlow()

    private val mutableShare = MutableStateFlow<Float?>(null)

    /** How much of it is here, from 0 to 1, or null when that can't be known. */
    val share: StateFlow<Float?> = mutableShare.asStateFlow()

    private val mutableTrouble = MutableStateFlow<TranslateProblem?>(null)

    /** Why the last download stopped. */
    val trouble: StateFlow<TranslateProblem?> = mutableTrouble.asStateFlow()

    private var downloads: Job? = null

    private fun installed() = try {
        context.packageManager.getPackageInfo(PACKAGE, if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES)
            .takeIf { KEY in ExtensionLoader.getSignatures(it).orEmpty() }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** Only the real one counts, as it gets to see pages and keys. */
    val isInstalled get() = installed() != null

    @Suppress("DEPRECATION")
    val installedCode: Long get() = installed()?.let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() } ?: 0

    /** Asks again what it has. */
    suspend fun refresh(): AddonState? = withContext(Dispatchers.IO) {
        try {
            read(ask("state"))
        } catch (e: TranslateProblem) {
            if (e !is TranslateProblem.Missing) logcat(LogPriority.WARN, e)
            null
        }.also { mutableState.value = it }
    }

    private fun read(answer: Bundle): AddonState {
        fun list(name: String) = answer.getStringArray(name).orEmpty().toList()
        val makers = list("makers").indices.map { AiMaker(list("makers")[it], list("makerNames")[it], list("makerCompanies")[it], list("makerLinks")[it], list("makerFirst")[it]) }
        val models = list("models").indices.map { AiModel(list("models")[it], list("modelNames")[it], list("modelMakers")[it]) }
        return AddonState(
            version = answer.getString("version").orEmpty(),
            languages = list("languages"),
            free = list("free").toSet(),
            ready = list("ready").toSet(),
            readsComics = answer.getBoolean("comics"),
            couldReadComics = answer.getBoolean("comicsWork"),
            makers = makers,
            models = models,
            model = answer.getString("model").orEmpty(),
            keys = list("keys").toSet(),
        )
    }

    /** The translated image, or null when there's nothing to translate on it, and the words. */
    suspend fun translate(image: Buffer, source: String?, target: String, withAi: Boolean): Pair<ByteArray?, List<Word>> {
        val id = UUID.randomUUID().toString()
        // Or it would go on with a page that nobody looks at any more
        return stoppable(stop = { runCatching { ask("cancel", id) } }) {
            val answer = lend(image).use { page ->
                ask(
                    "translate",
                    extras = Bundle().apply {
                        putParcelable("page", page)
                        putString("id", id)
                        putString("source", source)
                        putString("target", target)
                        putBoolean("ai", withAi)
                    },
                )
            }
            @Suppress("DEPRECATION")
            val picture = answer.getParcelable<ParcelFileDescriptor>("page")?.let { file -> ParcelFileDescriptor.AutoCloseInputStream(file).use { it.readBytes() } }
            picture to answer.getStringArray("original").orEmpty().zip(answer.getStringArray("text").orEmpty(), ::Word)
        }
    }

    /** A file that's gone as soon as both sides have closed it. */
    private fun lend(image: Buffer): ParcelFileDescriptor {
        val file = File.createTempFile("translate", null, context.cacheDir)
        return try {
            file.outputStream().use { image.copyTo(it) }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } finally {
            file.delete()
        }
    }

    /** Chooses an AI, and keeps its key when there's a new one. */
    suspend fun chooseAi(model: String, key: String? = null) = change("ai", null, Bundle().apply { putString("model", model); key?.let { putString("key", it) } })

    suspend fun remove(language: String) = change("remove", language)

    private suspend fun change(what: String, about: String?, extras: Bundle? = null) {
        withContext(Dispatchers.IO) {
            try {
                ask(what, about, extras)
            } catch (e: TranslateProblem) {
                logcat(LogPriority.WARN, e)
            }
        }
        refresh()
    }

    /** Why an earlier download stopped says nothing about what's asked for next. */
    fun forgetTrouble() {
        mutableTrouble.value = null
    }

    /** Goes on when the page that asked for it is closed. */
    fun download(languages: List<String>) {
        if (downloads?.isActive == true) return
        mutableTrouble.value = null
        downloads = scope.launch {
            try {
                for (language in languages) {
                    mutableShare.value = null
                    mutableDownloading.value = language
                    if (language == COMICS) {
                        watched(ask = { ask("progress").getFloat("progress") }, tell = { mutableShare.value = it }) { ask("download", language) }
                    } else {
                        // Google's part of Android fetches these, and doesn't say how far it is
                        ask("download", language)
                    }
                }
            } catch (e: TranslateProblem) {
                mutableTrouble.value = e
            } finally {
                mutableDownloading.value = null
                mutableShare.value = null
            }
            refresh()
        }
    }

    private fun ask(method: String, about: String? = null, extras: Bundle? = null): Bundle {
        if (!isInstalled) throw TranslateProblem.Missing
        // Unstable, or Android would close this app along with the add-on if that ran out of memory
        val desk = context.contentResolver.acquireUnstableContentProviderClient(AUTHORITY) ?: throw TranslateProblem.Missing
        val answer = try {
            desk.use { it.call(method, about, extras) }
        } catch (e: RemoteException) {
            throw TranslateProblem.Other(e.toString())
        } catch (e: SecurityException) {
            throw TranslateProblem.Other(e.toString())
        } ?: throw TranslateProblem.Other("It doesn't know $method")
        answer.getString("error")?.let { throw TranslateProblem.of(it, answer.getStringArray("languages").orEmpty().toList(), answer.getString("message").orEmpty()) }
        return answer
    }

    /** What the website has, or null without internet. */
    suspend fun latest(): AddonRelease? = withContext(Dispatchers.IO) {
        try {
            network.client.newCall(GET("${websiteAddress(context)}/addon/transight.json")).awaitSuccess().use { json.decodeFromString<AddonRelease>(it.body.string()) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.INFO, e)
            null
        }
    }

    /** Downloads the add-on, and Android asks whether to install it. */
    fun install() {
        if (!step.value.isCompleted()) return
        mutableStep.value = InstallStep.Pending
        scope.launch {
            val release = latest()
            val file = release?.forPhone()
            if (file == null) {
                mutableStep.value = InstallStep.Error
                return@launch
            }
            val store = ExtensionStore("", NAME, "", KEY, ExtensionStore.Contact("", null), false, null)
            val addon = Extension.Available(NAME, PACKAGE, release.version, release.code, 0.0, "", ContentWarning.SAFE, emptyList(), file.url, "", store)
            installer.downloadAndInstall(addon, isApp = true)
                .transformWhile { emit(it); !it.isCompleted() }
                .collect { mutableStep.value = it }
            refresh()
        }
    }

    fun uninstall() = installer.uninstallApk(PACKAGE)

    companion object {
        const val PACKAGE = "com.rubiks.transight.runiyomi"
        const val COMICS = "comics"
        private const val AUTHORITY = "$PACKAGE.desk"
        private const val NAME = "Transight for Runiyomi"

        /** Transight's signing certificate. */
        private const val KEY = "44fe0b843de3f9275a75c2132e943d11dd2b259b08f6fad07e9a07550c27817c"
    }
}

internal val WATCH_EVERY = 500.milliseconds

/** Does [work], and meanwhile passes on how far it is. Not knowing that isn't a failure. */
internal suspend fun <T> watched(ask: () -> Float, tell: (Float?) -> Unit, work: suspend () -> T): T = coroutineScope {
    val watch = launch {
        while (true) {
            delay(WATCH_EVERY)
            tell(
                try {
                    ask()
                } catch (_: TranslateProblem) {
                    null
                },
            )
        }
    }
    try {
        work()
    } finally {
        watch.cancel()
    }
}

/** Does [work], which blocks, and calls [stop] to end it early. However it then ends, that it was stopped isn't a failure. */
internal suspend fun <T> stoppable(stop: () -> Unit, work: () -> T): T = coroutineScope {
    val answer = async(Dispatchers.IO) {
        try {
            work()
        } catch (e: TranslateProblem) {
            ensureActive()
            throw e
        }
    }
    try {
        answer.await()
    } catch (e: CancellationException) {
        withContext(NonCancellable + Dispatchers.IO) { stop() }
        throw e
    }
}
