package eu.kanade.tachiyomi.ui.main

import android.animation.ValueAnimator
import android.app.SearchManager
import android.app.assist.AssistContent
import android.content.Intent
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.core.animation.doOnEnd
import androidx.core.net.toUri
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.interpolator.view.animation.LinearOutSlowInInterpolator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metro.Inject
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.source.interactor.GetIncognitoState
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AppStateBanners
import eu.kanade.presentation.components.DownloadedOnlyBannerBackgroundColor
import eu.kanade.presentation.components.IncognitoModeBannerBackgroundColor
import eu.kanade.presentation.components.IndexingBannerBackgroundColor
import eu.kanade.presentation.more.AppMigratingScreen
import eu.kanade.presentation.more.settings.screen.browse.ExtensionStoresScreen
import eu.kanade.presentation.more.settings.screen.data.RestoreBackupScreen
import eu.kanade.presentation.util.AssistContentScreen
import eu.kanade.presentation.util.DefaultNavigatorScreenTransition
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.library.LibraryUpdateWorker
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.deeplink.DeepLinkScreen
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.more.NewUpdateScreen
import eu.kanade.tachiyomi.ui.more.OnboardingScreen
import eu.kanade.tachiyomi.ui.setting.SettingsScreen
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.isBenchmarkBuildType
import eu.kanade.tachiyomi.util.system.isNavigationBarNeedsScrim
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.updaterEnabled
import eu.kanade.tachiyomi.util.view.setComposeContent
import java.io.IOException
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.app.di.appGraph
import mihon.core.metro.metroGraph
import mihon.core.migration.Migrator
import mihon.domain.database.repository.DatabaseRepository
import runiyomi.account.AccountScreen
import runiyomi.brand.OpeningAnimation
import runiyomi.layout.AppLayout
import runiyomi.layout.RateLayoutDialog
import runiyomi.local.FolderShelfScreen
import runiyomi.local.LocalReader
import runiyomi.local.SlimReaderProgress
import runiyomi.moment.ConnectionMoments
import runiyomi.moment.CubeMoments
import runiyomi.problem.CrashDialog
import runiyomi.problem.PhoneFacts
import runiyomi.problem.ProblemNewsDialog
import runiyomi.problem.ReportProblemScreen
import runiyomi.notify.NotificationQuestion
import runiyomi.theme.InkTransition
import runiyomi.theme.OpeningMode
import runiyomi.trash.UndoMessages
import runiyomi.update.AppUpdateWorker
import runiyomi.desk.AdminScreen
import runiyomi.desk.AuthorScreen
import runiyomi.language.LanguageDialog
import runiyomi.today.Message
import runiyomi.today.MessageDialog
import runiyomi.today.Survey
import runiyomi.today.SurveyDialog
import runiyomi.update.WhatsNew
import tachiyomi.core.common.Constants
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.util.collectAsState
import tachiyomi.source.local.LocalSource

class MainActivity : BaseActivity() {

    private val graph: AppGraph by lazy { metroGraph() }

    @Inject private lateinit var libraryPreferences: LibraryPreferences

    @Inject private lateinit var preferences: BasePreferences

    @Inject private lateinit var downloadCache: DownloadCache

    @Inject private lateinit var chapterCache: ChapterCache

    @Inject private lateinit var databaseRepository: DatabaseRepository

    private val isAppMigrating = MutableStateFlow(Migrator.isRunning)

    @Inject private lateinit var getIncognitoState: GetIncognitoState

    @Inject private lateinit var extensionManager: ExtensionManager

    // To be checked by splash screen. If true then splash screen will be removed.
    var ready = false

    /** For how many seconds the cube hopped on Android's opening screen, null as long as that is there. */
    private var splashSeconds by mutableStateOf<Float?>(null)

    private var navigator: Navigator? = null

    private var layoutToRate by mutableStateOf<AppLayout?>(null)
    private var surveyToAsk by mutableStateOf<Survey?>(null)
    private var messageToShow by mutableStateOf<Message?>(null)

    @Inject private lateinit var localReader: LocalReader

    @Inject private lateinit var uiPreferences: UiPreferences

    // Kept until the screens are there, as Android already delivers it while they are being restored
    private val newIntents = Channel<Intent>(Channel.UNLIMITED)

    init {
        registerSecureActivity(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        graph.inject(this)
        val isLaunch = savedInstanceState == null

        // Prevent splash screen showing up on configuration changes
        val splashScreen = if (isLaunch) installSplashScreen() else null

        super.onCreate(savedInstanceState)
        addOnNewIntentListener { newIntents.trySend(it) }

        lifecycleScope.launch {
            Migrator.awaitAndRelease()
            isAppMigrating.value = false
        }
        // Uncaught on purpose: a failed database migration otherwise leaves the migrating screen up for good,
        // while the crash screen tells what went wrong and lets the logs be shared
        lifecycleScope.launch { databaseRepository.awaitOpen() }

        // Do not let the launcher create a new activity http://stackoverflow.com/questions/16283079
        if (!isTaskRoot) {
            // Gone first, or the link below would come back to this copy
            finish()
            // Some browsers open on top of the app, and then this is a second copy that knows who signed in
            if (intent.isAccountLink()) {
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .setAction(Intent.ACTION_VIEW)
                        .setData(intent.data)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
            return
        }

        // Opened by a notification or a link, there is something else to see
        val opening = uiPreferences.openingAnimation.get()
        val showOpening = isLaunch && !isBenchmarkBuildType && intent.action == Intent.ACTION_MAIN &&
            opening != OpeningMode.NONE && ValueAnimator.areAnimatorsEnabled()
        val isLongOpening = opening == OpeningMode.LONG || !uiPreferences.shownLongOpening.get()

        val isOpenedByUser = isLaunch && intent.action == Intent.ACTION_MAIN
        if (isOpenedByUser && !preferences.showWhatsNew.get()) {
            layoutToRate = graph.layoutRatings.toAsk()
            if (layoutToRate == null) surveyToAsk = graph.today.toAsk()
        }
        // Someone who is setting up the app has enough to read for now
        if (preferences.shownOnboardingFlow.get()) {
            var mayAsk = isOpenedByUser && layoutToRate == null && !preferences.showWhatsNew.get()
            graph.today.changes.onEach {
                messageToShow = graph.today.toShow()
                // Also when it arrives after the app was opened, but one question at a time
                if (surveyToAsk != null) mayAsk = false
                if (mayAsk) surveyToAsk = graph.today.toAsk()
            }.launchIn(lifecycleScope)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                graph.crashes.opened()
                while (true) {
                    graph.today.opened()
                    graph.problems.opened()
                    delay(1.minutes)
                }
            }
        }

        setComposeContent {
            val appMigrating by isAppMigrating.collectAsState()
            val databaseMigrating by databaseRepository.isMigrating.collectAsState()
            val migrating = appMigrating || databaseMigrating
            var migratingSince by remember { mutableStateOf(if (migrating) TimeSource.Monotonic.markNow() else null) }
            LaunchedEffect(migrating) {
                val since = migratingSince
                if (migrating) {
                    if (since == null) migratingSince = TimeSource.Monotonic.markNow()
                } else if (since != null) {
                    // A migration that finishes right away would otherwise only flash the screen
                    delay(MIGRATING_SCREEN_MIN_DURATION - since.elapsedNow())
                    migratingSince = null
                }
            }
            if (migrating || migratingSince != null) {
                AppMigratingScreen()
                // Release the splash screen so the reason for the wait shows
                LaunchedEffect(Unit) { ready = true }
                return@setComposeContent
            }

            var incognito by remember { mutableStateOf(false) }
            val downloadOnly by preferences.downloadedOnly.collectAsState()
            val indexing by downloadCache.isInitializing.collectAsState()

            val isSystemInDarkTheme = isSystemInDarkTheme()
            val statusBarBackgroundColor = when {
                indexing -> IndexingBannerBackgroundColor
                downloadOnly -> DownloadedOnlyBannerBackgroundColor
                incognito -> IncognitoModeBannerBackgroundColor
                else -> MaterialTheme.colorScheme.surface
            }
            var isOpening by remember { mutableStateOf(showOpening) }
            LaunchedEffect(isSystemInDarkTheme, statusBarBackgroundColor, isOpening) {
                // Draw edge-to-edge and set system bars color to transparent
                val lightStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.BLACK)
                val darkStyle = SystemBarStyle.dark(Color.TRANSPARENT)
                enableEdgeToEdge(
                    statusBarStyle = if (statusBarBackgroundColor.luminance() > 0.5 && !isOpening) lightStyle else darkStyle,
                    navigationBarStyle = if (isSystemInDarkTheme || isOpening) darkStyle else lightStyle,
                )
            }

            Navigator(
                screen = HomeScreen,
                disposeBehavior = NavigatorDisposeBehavior(disposeNestedNavigators = false, disposeSteps = true),
            ) { navigator ->
                LaunchedEffect(navigator) {
                    this@MainActivity.navigator = navigator

                    if (isLaunch) {
                        // Set start screen
                        handleIntentAction(intent, navigator)

                        // Reset Incognito Mode on relaunch
                        preferences.incognitoMode.set(false)
                    }
                }
                LaunchedEffect(navigator.lastItem) { PhoneFacts.open(this@MainActivity, navigator.lastItem.javaClass.simpleName) }
                LaunchedEffect(navigator.lastItem) {
                    (navigator.lastItem as? BrowseSourceScreen)?.sourceId
                        .let(getIncognitoState::subscribe)
                        .collectLatest { incognito = it }
                }

                val scaffoldInsets = WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)
                Scaffold(
                    topBar = {
                        AppStateBanners(
                            downloadedOnlyMode = downloadOnly,
                            incognitoMode = incognito,
                            indexing = indexing,
                            modifier = Modifier.windowInsetsPadding(scaffoldInsets),
                        )
                    },
                    contentWindowInsets = scaffoldInsets,
                ) { contentPadding ->
                    // Consume insets already used by app state banners
                    Box {
                        // Shows current screen
                        DefaultNavigatorScreenTransition(
                            navigator = navigator,
                            modifier = Modifier
                                .padding(contentPadding)
                                .consumeWindowInsets(contentPadding),
                        )

                        UndoMessages(Modifier.align(Alignment.BottomCenter))

                        CubeMoments.Host(Modifier.align(Alignment.BottomCenter))
                        ConnectionMoments()

                        val reading by localReader.progress.collectAsState()
                        // These show more than this themselves
                        val isLocalScreen = navigator.lastItem is FolderShelfScreen ||
                            (navigator.lastItem as? BrowseSourceScreen)?.sourceId == LocalSource.ID
                        if (!isLocalScreen) {
                            SlimReaderProgress(
                                progress = reading,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(contentPadding)
                                    .consumeWindowInsets(contentPadding)
                                    .statusBarsPadding(),
                            )
                        }

                        // Draw navigation bar scrim when needed
                        if (remember { isNavigationBarNeedsScrim() }) {
                            Spacer(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .windowInsetsBottomHeight(WindowInsets.navigationBars)
                                    .alpha(0.8f)
                                    .background(MaterialTheme.colorScheme.surfaceContainer),
                            )
                        }
                    }
                }

                // Pop source-related screens when incognito mode is turned off
                LaunchedEffect(Unit) {
                    preferences.incognitoMode.changes()
                        .drop(1)
                        .filter { !it }
                        .onEach {
                            val currentScreen = navigator.lastItem
                            if (currentScreen is BrowseSourceScreen ||
                                (currentScreen is MangaScreen && currentScreen.fromSource)
                            ) {
                                navigator.popUntilRoot()
                            }
                        }
                        .launchIn(this)
                }

                HandleOnNewIntent(navigator = navigator)

                if (!isBenchmarkBuildType) {
                    if (isLaunch) CheckForUpdates()
                    ShowOnboarding()
                }

                if (isOpening) {
                    LaunchedEffect(Unit) {
                        // Some launchers start the app without Android's opening screen. Where it is there, it stays
                        // until the app is ready, and the opening must not begin behind it.
                        withTimeoutOrNull(SPLASH_MAX_DURATION.toLong()) { while (!ready) delay(50) }
                        delay(SPLASH_MISSING_AFTER)
                        if (splashSeconds == null) splashSeconds = 0f
                    }
                    val signature = remember {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@remember null
                        AppCompatResources.getDrawable(this@MainActivity, R.drawable.made_by_rubiks)
                    }
                    OpeningAnimation(
                        isLong = isLongOpening,
                        hopping = splashSeconds,
                        signature = signature,
                        onEnd = {
                            isOpening = false
                            uiPreferences.shownLongOpening.set(true)
                        },
                    )
                } else if (navigator.lastItem !is OnboardingScreen) {
                    val isNews by preferences.showWhatsNew.collectAsState()
                    WhatsNew.Dialog(preferences)
                    // One question at a time, and not when someone comes to see something else
                    val isHome = navigator.lastItem is HomeScreen
                    val question = layoutToRate?.takeIf { isHome }
                    val survey = surveyToAsk?.takeIf { isHome }
                    val message = messageToShow
                    val reports by graph.problems.sent.collectAsState()
                    val news = reports.find { !it.isHeard }
                    val crash by graph.crashes.toAsk.collectAsState()
                    val fell = crash
                    if (fell != null) {
                        CrashDialog(fell)
                    } else if (message != null && !isNews) {
                        MessageDialog(message, onClose = { graph.today.shown(message) })
                    } else if (isHome && !isNews && news != null) {
                        ProblemNewsDialog(news, onClose = { graph.problems.heard(news.mark) })
                    } else if (question != null) {
                        RateLayoutDialog(question, onClose = { layoutToRate = null })
                    } else if (survey != null) {
                        SurveyDialog(survey, onClose = { surveyToAsk = null })
                    } else if (!isNews) {
                        NotificationQuestion.Dialog(preferences)
                    }
                } else {
                    val isChosen by preferences.choseLanguage.collectAsState()
                    val isSetUp by preferences.shownOnboardingFlow.collectAsState()
                    if (!isChosen && !isSetUp) LanguageDialog(onChosen = { preferences.choseLanguage.set(true) })
                }
            }
        }

        InkTransition.continueIn(this)

        val startTime = System.currentTimeMillis()
        splashScreen?.setKeepOnScreenCondition {
            val elapsed = System.currentTimeMillis() - startTime
            // The opening starts with the same picture, so there's no need to wait for that to be seen
            (!showOpening && elapsed <= SPLASH_MIN_DURATION) || (!ready && elapsed <= SPLASH_MAX_DURATION)
        }
        if (showOpening) {
            // It lies under Android's screen with the same picture and goes on from there
            splashScreen?.setOnExitAnimationListener { splash ->
                val start = splash.iconAnimationStartMillis
                splashSeconds = if (start > 0) (System.currentTimeMillis() - start).coerceAtLeast(0) / 1000f else 0f
                splash.remove()
            }
        } else {
            setSplashScreenExitAnimation(splashScreen)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // From the next time on
            getSplashScreen().setSplashScreenTheme(
                if (opening == OpeningMode.NONE) R.style.Theme_Tachiyomi_SplashScreen_Still else Resources.ID_NULL,
            )
        }

        if (isLaunch && libraryPreferences.autoClearChapterCache.get()) {
            lifecycleScope.launch(Dispatchers.IO) {
                chapterCache.clear()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        graph.layoutRatings.opened()
    }

    override fun onProvideAssistContent(outContent: AssistContent) {
        super.onProvideAssistContent(outContent)
        when (val screen = navigator?.lastItem) {
            is AssistContentScreen -> {
                screen.onProvideAssistUrl()?.let { outContent.webUri = it.toUri() }
            }
        }
    }

    override fun reportFullyDrawn() {
        try {
            super.reportFullyDrawn()
        } catch (e: SecurityException) {
            // Some Samsung Android 9 to 11 builds deny the platform's fully drawn broadcast
            // and the report only feeds startup metrics, so it shouldn't crash the app
            logcat(LogPriority.WARN, e)
        }
    }

    @Composable
    private fun HandleOnNewIntent(navigator: Navigator) {
        LaunchedEffect(Unit) {
            for (intent in newIntents) handleIntentAction(intent, navigator)
        }
    }

    @Composable
    private fun CheckForUpdates() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow

        // App updates
        LaunchedEffect(Unit) {
            AppUpdateWorker.setup(context)
            if (!updaterEnabled) return@LaunchedEffect
            val times = appGraph.appUpdateTimes
            // The app can stay open for days now, so a cold start alone rarely checks.
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                times.opened(sinceStart)
                while (true) {
                    delay(times.untilNextLook(sinceStart))
                    val worked = try {
                        if (preferences.appUpdateNotices.get()) showAppUpdate(navigator)
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e)
                        false
                    }
                    times.looked(sinceStart, worked)
                }
            }
        }

        // Local folders
        LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { localReader.start() } }

        // New chapters
        LaunchedEffect(Unit) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    LibraryUpdateWorker.startIfOverdue(context)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logcat(LogPriority.ERROR, e)
                }
            }
        }

        // Extensions updates
        LaunchedEffect(Unit) {
            try {
                extensionManager.checkForUpdates()
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            }
        }
    }

    @Composable
    private fun ShowOnboarding() {
        val navigator = LocalNavigator.currentOrThrow

        LaunchedEffect(Unit) {
            if (!preferences.shownOnboardingFlow.get() && navigator.lastItem !is OnboardingScreen) {
                navigator.push(OnboardingScreen())
            }
        }
    }

    /**
     * Sets custom splash screen exit animation on devices prior to Android 12.
     *
     * When custom animation is used, status and navigation bar color will be set to transparent and will be restored
     * after the animation is finished.
     */
    @Suppress("Deprecation")
    private fun setSplashScreenExitAnimation(splashScreen: SplashScreen?) {
        val root = findViewById<View>(android.R.id.content)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && splashScreen != null) {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT

            splashScreen.setOnExitAnimationListener { splashProvider ->
                // For some reason the SplashScreen applies (incorrect) Y translation to the iconView
                splashProvider.iconView.translationY = 0F

                val activityAnim = ValueAnimator.ofFloat(1F, 0F).apply {
                    interpolator = LinearOutSlowInInterpolator()
                    duration = SPLASH_EXIT_ANIM_DURATION
                    addUpdateListener { va ->
                        val value = va.animatedValue as Float
                        root.translationY = value * 16.dpToPx
                    }
                }

                val splashAnim = ValueAnimator.ofFloat(1F, 0F).apply {
                    interpolator = FastOutSlowInInterpolator()
                    duration = SPLASH_EXIT_ANIM_DURATION
                    addUpdateListener { va ->
                        val value = va.animatedValue as Float
                        splashProvider.view.alpha = value
                    }
                    doOnEnd {
                        splashProvider.remove()
                    }
                }

                activityAnim.start()
                splashAnim.start()
            }
        }
    }

    /** Opens the screen that installs the newest version, if there is one. */
    private suspend fun showAppUpdate(navigator: Navigator, evenIfSkipped: Boolean = false) {
        val result = appGraph.updateChecker.checkForUpdate()
        if (result !is GetApplicationRelease.Result.NewUpdate) return
        val release = result.release
        if (!evenIfSkipped && release.version == preferences.skippedAppUpdate.get()) return
        val shown = navigator.items.filterIsInstance<NewUpdateScreen>()
        if (shown.any { it.versionName == release.version }) return
        if (!evenIfSkipped && !appGraph.appUpdateTimes.mayShow(release.version, sinceStart)) return
        appGraph.appUpdateTimes.shown(release.version, sinceStart)
        // An older one can still be open, as Android brings it back after closing the app
        if (shown.isNotEmpty()) navigator.popUntil { it !is NewUpdateScreen }
        // A notification would only repeat it
        preferences.appUpdateTold.set(release.version)
        navigator.push(
            NewUpdateScreen(
                versionName = release.version,
                changelogInfo = release.info,
                releaseLink = release.releaseLink,
                downloadLink = release.downloadLink,
            ),
        )
    }

    private fun handleIntentAction(intent: Intent, navigator: Navigator): Boolean {
        // For those who build the app, to see what a freeze looks like
        if (BuildConfig.DEBUG) intent.getLongExtra("freeze", 0).takeIf { it > 0 }?.let(Thread::sleep)
        val notificationId = intent.getIntExtra("notificationId", -1)
        if (notificationId > -1) {
            NotificationReceiver.dismissNotification(
                applicationContext,
                notificationId,
                intent.getIntExtra("groupId", 0),
            )
        }

        val tabToOpen = when (intent.action) {
            Constants.SHORTCUT_LIBRARY -> HomeScreen.Tab.Library()
            Constants.SHORTCUT_MANGA -> {
                val idToOpen = intent.extras?.getLong(Constants.MANGA_EXTRA) ?: return false
                navigator.popUntilRoot()
                HomeScreen.Tab.Library(idToOpen)
            }
            Constants.SHORTCUT_UPDATES -> HomeScreen.Tab.Updates
            Constants.SHORTCUT_HISTORY -> HomeScreen.Tab.History
            Constants.SHORTCUT_SOURCES -> HomeScreen.Tab.Browse(false)
            Constants.SHORTCUT_EXTENSIONS -> HomeScreen.Tab.Browse(true)
            Constants.SHORTCUT_APP_UPDATE -> {
                lifecycleScope.launch {
                    try {
                        showAppUpdate(navigator, evenIfSkipped = true)
                    } catch (e: IOException) {
                        logcat(LogPriority.ERROR, e)
                        toast(MR.strings.app_update_failed)
                    }
                }
                return true
            }
            Constants.SHORTCUT_DOWNLOADS -> {
                navigator.popUntilRoot()
                HomeScreen.Tab.More(toDownloads = true)
            }
            Intent.ACTION_APPLICATION_PREFERENCES -> {
                navigator.popUntilRoot()
                navigator.push(SettingsScreen())
                null
            }
            Intent.ACTION_SEARCH, Intent.ACTION_SEND, "com.google.android.gms.actions.SEARCH_ACTION" -> {
                // If the intent match the "standard" Android search intent
                // or the Google-specific search intent (triggered by saying or typing "search *query* on *Tachiyomi*" in Google Search/Google Assistant)

                // Get the search query provided in extras, and if not null, perform a global search with it.
                val query = intent.getStringExtra(SearchManager.QUERY) ?: intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!query.isNullOrEmpty()) {
                    navigator.popUntilRoot()
                    navigator.push(DeepLinkScreen(query))
                }
                null
            }
            INTENT_SEARCH -> {
                val query = intent.getStringExtra(INTENT_SEARCH_QUERY)
                if (!query.isNullOrEmpty()) {
                    val filter = intent.getStringExtra(INTENT_SEARCH_FILTER)
                    navigator.popUntilRoot()
                    navigator.push(GlobalSearchScreen(query, filter))
                }
                null
            }
            Intent.ACTION_VIEW -> {
                // Handling opening of backup files
                if (intent.data.toString().endsWith(".tachibk")) {
                    navigator.popUntilRoot()
                    navigator.push(RestoreBackupScreen(intent.data.toString()))
                }
                // Deep link to add extension store
                else if (intent.isAddExtensionStoreIntent()) {
                    intent.data?.getQueryParameter("url")?.let { repoUrl ->
                        navigator.popUntilRoot()
                        navigator.push(ExtensionStoresScreen(repoUrl))
                    }
                }
                // Back from choosing a Google account in the browser, or sent here by the website to report something
                else if (intent.isAccountLink()) {
                    val result = intent.data?.lastPathSegment
                    val screen = when (intent.data?.host) {
                        "author" -> AuthorScreen(result)
                        "admin" -> AdminScreen(result)
                        "problem" -> ReportProblemScreen()
                        else -> AccountScreen(result)
                    }
                    if (navigator.lastItem::class == screen::class) {
                        // Popped and pushed at once, the old one would never be cleared
                        navigator.replace(screen)
                    } else {
                        navigator.popUntilRoot()
                        navigator.push(screen)
                    }
                }
                null
            }
            else -> return false
        }

        if (tabToOpen != null) {
            lifecycleScope.launch { HomeScreen.openTab(tabToOpen) }
        }

        ready = true
        return true
    }

    private fun Intent.isAddExtensionStoreIntent(): Boolean {
        return (scheme == "tachiyomi" && data?.host == "add-repo") ||
            (scheme == "mihon" && data?.host == "extension-store")
    }

    companion object {
        const val INTENT_SEARCH = "eu.kanade.tachiyomi.SEARCH"
        const val INTENT_SEARCH_QUERY = "query"
        const val INTENT_SEARCH_FILTER = "filter"
    }
}

// Splash screen
private const val SPLASH_MIN_DURATION = 500 // ms
private const val SPLASH_MAX_DURATION = 5000 // ms
private const val SPLASH_MISSING_AFTER = 1000L // ms
private const val SPLASH_EXIT_ANIM_DURATION = 400L // ms

private val MIGRATING_SCREEN_MIN_DURATION = 1.seconds

private fun Intent.isAccountLink() = action == Intent.ACTION_VIEW && data?.host in setOf("account", "author", "admin", "problem") && scheme.orEmpty().startsWith("runiyomi")

/** Goes on while the phone sleeps, unlike the monotonic clock. */
private val sinceStart get() = SystemClock.elapsedRealtime().milliseconds
