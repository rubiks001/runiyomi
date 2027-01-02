package eu.kanade.tachiyomi.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldLayout
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldValue
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastMap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabNavigator
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.isTabletUi
import eu.kanade.tachiyomi.ui.browse.BrowseTab
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.library.LibraryTab
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.more.MoreTab
import eu.kanade.tachiyomi.ui.updates.UpdatesTab
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import runiyomi.layout.AppLayout
import runiyomi.layout.GlassNavigationBar
import runiyomi.layout.KeepReading
import runiyomi.layout.LayoutNavigationBar
import runiyomi.layout.LayoutTab
import runiyomi.layout.LocalAppLayout
import runiyomi.layout.MosaicNavigationBar
import runiyomi.layout.SpotlightNavigationBar
import runiyomi.layout.glassBarSpace
import runiyomi.layout.mosaicBarSpace
import runiyomi.layout.rememberBackdrop
import runiyomi.layout.seenThrough
import runiyomi.layout.spotlightBarSpace
import runiyomi.layout.tabLabelSize
import runiyomi.player.chapterIntent
import runiyomi.problem.PhoneFacts
import soup.compose.material.motion.animation.materialFadeThroughIn
import soup.compose.material.motion.animation.materialFadeThroughOut
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.LocalBarOverContent
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.util.collectAsState

object HomeScreen : Screen() {

    private val librarySearchEvent = Channel<String>()
    private val openTabEvent = Channel<Tab>()
    private val showBottomNavEvent = Channel<Boolean>()

    @Suppress("ConstPropertyName")
    private const val TabFadeDuration = 200

    @Suppress("ConstPropertyName")
    private const val TabNavigatorKey = "HomeTabs"

    private val TABS = listOf(
        LibraryTab,
        UpdatesTab,
        HistoryTab,
        BrowseTab,
        MoreTab,
    )

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        TabNavigator(
            tab = LibraryTab,
            key = TabNavigatorKey,
        ) { tabNavigator ->
            LaunchedEffect(tabNavigator.current) { PhoneFacts.open(context, tabNavigator.current.javaClass.simpleName) }
            // Provide usable navigator to content screen
            CompositionLocalProvider(LocalNavigator provides navigator) {
                val tabletUi = isTabletUi()
                val navigationSuiteType = if (tabletUi) {
                    NavigationSuiteType.NavigationRail
                } else {
                    NavigationSuiteType.NavigationBar
                }
                // The brand's own bar is as light as the page, with a line above it
                val appTheme by remember { context.appGraph.uiPreferences.appTheme }.collectAsState()
                val isBrandTheme = appTheme == AppTheme.DEFAULT
                val navigationSuiteState = rememberNavigationSuiteScaffoldState()
                LaunchedEffect(navigationSuiteState, tabletUi) {
                    if (tabletUi) navigationSuiteState.show()
                    showBottomNavEvent.receiveAsFlow().collectLatest { show ->
                        if (tabletUi || show) {
                            navigationSuiteState.show()
                        } else {
                            navigationSuiteState.hide()
                        }
                    }
                }

                val layout = LocalAppLayout.current
                val hasOwnBar = !layout.isClassic && !tabletUi
                val showsLine = isBrandTheme && !tabletUi && !hasOwnBar &&
                    navigationSuiteState.targetValue == NavigationSuiteScaffoldValue.Visible
                val lineColor = MaterialTheme.colorScheme.outlineVariant
                // Movable, so an open tab stays as it is when another layout puts it elsewhere
                val movableTabs = remember(tabNavigator) {
                    movableContentOf { modifier: Modifier ->
                        AnimatedContent(
                            modifier = modifier,
                            targetState = tabNavigator.current,
                            transitionSpec = {
                                materialFadeThroughIn(
                                    initialScale = 1f,
                                    durationMillis = TabFadeDuration,
                                ) togetherWith materialFadeThroughOut(durationMillis = TabFadeDuration)
                            },
                            label = "tabContent",
                        ) {
                            tabNavigator.saveableState(key = "currentTab", it) {
                                it.Content()
                            }
                        }
                    }
                }
                val tabContent = @Composable {
                    movableTabs(
                        Modifier.drawWithContent {
                            drawContent()
                            if (showsLine) {
                                drawLine(
                                    lineColor,
                                    Offset(0f, size.height),
                                    Offset(size.width, size.height),
                                    2.dp.toPx(),
                                )
                            }
                        },
                    )
                }

                if (hasOwnBar && layout.hasFloatingBar) {
                    val isGlass = layout == AppLayout.GLASS
                    val backdrop = rememberBackdrop()
                    val isBarShown = navigationSuiteState.targetValue == NavigationSuiteScaffoldValue.Visible
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(if (isGlass) Modifier.seenThrough(backdrop) else Modifier) {
                            val space = when (layout) {
                                AppLayout.GLASS -> glassBarSpace
                                AppLayout.MOSAIC -> mosaicBarSpace
                                else -> spotlightBarSpace
                            }
                            CompositionLocalProvider(
                                LocalBarOverContent provides if (isBarShown) space else 0.dp,
                                content = tabContent,
                            )
                        }
                        Box(contentAlignment = Alignment.BottomCenter) {
                            AnimatedVisibility(
                                visible = isBarShown,
                                // Jumps up from below the edge, shadow and all
                                enter = slideInVertically(spring(0.6f, Spring.StiffnessMediumLow)) { it * 5 / 4 },
                                exit = slideOutVertically { it * 5 / 4 },
                            ) {
                                val tabs = TABS.fastMap { layoutTab(it) }
                                if (isGlass) {
                                    GlassNavigationBar(tabs, backdrop)
                                } else if (layout == AppLayout.MOSAIC) {
                                    MosaicNavigationBar(tabs)
                                } else {
                                    SpotlightNavigationBar(
                                        tabs = tabs,
                                        reading = rememberKeepReading(tabNavigator.current),
                                        onContinue = {
                                            context.startActivity(
                                                chapterIntent(context, it.manga.id, it.chapter.id, it.chapter.url),
                                            )
                                        },
                                        onOpen = { navigator.push(MangaScreen(it.manga.id)) },
                                    )
                                }
                            }
                        }
                    }
                } else if (hasOwnBar) {
                    NavigationSuiteScaffoldLayout(
                        navigationSuite = { LayoutNavigationBar(layout, TABS.fastMap { layoutTab(it) }) },
                        navigationSuiteType = navigationSuiteType,
                        state = navigationSuiteState,
                    ) {
                        val isBarGone = !navigationSuiteState.isAnimating &&
                            navigationSuiteState.currentValue == NavigationSuiteScaffoldValue.Hidden
                        Box(
                            Modifier.consumeWindowInsets(
                                if (isBarGone) {
                                    WindowInsets()
                                } else {
                                    NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Bottom)
                                },
                            ),
                        ) { tabContent() }
                    }
                } else {
                    NavigationSuiteScaffold(
                        navigationSuiteType = navigationSuiteType,
                        state = navigationSuiteState,
                        navigationSuiteColors = NavigationSuiteDefaults.colors(
                            navigationBarContainerColor = if (isBrandTheme) {
                                MaterialTheme.colorScheme.surface
                            } else {
                                NavigationSuiteDefaults.colors().navigationBarContainerColor
                            },
                            navigationRailContainerColor = MaterialTheme.colorScheme
                                .surfaceColorAtElevation(3.dp),
                        ),
                        navigationItemVerticalArrangement = Arrangement.Center,
                        navigationItems = {
                            TABS.fastForEach { NavigationSuiteItem(it, navigationSuiteType) }
                        },
                        content = tabContent,
                    )
                }
            }

            val goToLibraryTab = { tabNavigator.current = LibraryTab }

            BackHandler(enabled = tabNavigator.current != LibraryTab, onBack = goToLibraryTab)

            LaunchedEffect(Unit) {
                launch {
                    librarySearchEvent.receiveAsFlow().collectLatest {
                        goToLibraryTab()
                        LibraryTab.search(it)
                    }
                }
                launch {
                    openTabEvent.receiveAsFlow().collectLatest {
                        tabNavigator.current = when (it) {
                            is Tab.Library -> LibraryTab
                            Tab.Updates -> UpdatesTab
                            Tab.History -> HistoryTab
                            is Tab.Browse -> {
                                if (it.toExtensions) {
                                    BrowseTab.showExtension()
                                }
                                BrowseTab
                            }
                            is Tab.More -> MoreTab
                        }

                        if (it is Tab.Library && it.mangaIdToOpen != null) {
                            navigator.push(MangaScreen(it.mangaIdToOpen))
                        }
                        if (it is Tab.More && it.toDownloads) {
                            navigator.push(DownloadQueueScreen)
                        }
                    }
                }
            }
        }
    }

    /** What to go on with, looked up again whenever the user comes back or changes the tab. */
    @Composable
    private fun rememberKeepReading(tab: Any): KeepReading? {
        val context = LocalContext.current
        val mode by remember { context.appGraph.uiPreferences.keepReading }.collectAsState()
        val isWanted = mode.resolve(inLayout = true)
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var reading by remember { mutableStateOf<KeepReading?>(null) }
        LaunchedEffect(tab, isWanted) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                reading = if (isWanted) context.appGraph.keepReadingFinder.find() else null
            }
        }
        return reading
    }

    @Composable
    private fun NavigationSuiteItem(
        tab: eu.kanade.presentation.util.Tab,
        navigationSuiteType: NavigationSuiteType,
    ) {
        val item = layoutTab(tab)
        NavigationSuiteItem(
            navigationSuiteType = navigationSuiteType,
            selected = item.isSelected,
            onClick = item.onClick,
            icon = {
                Icon(
                    painter = item.icon,
                    contentDescription = item.title,
                )
            },
            label = {
                Text(
                    text = item.title,
                    autoSize = tabLabelSize(MaterialTheme.typography.labelLarge),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            badge = item.badge,
        )
    }

    @Composable
    private fun layoutTab(tab: eu.kanade.presentation.util.Tab): LayoutTab {
        val tabNavigator = LocalTabNavigator.current
        val navigator = LocalNavigator.currentOrThrow
        val scope = rememberCoroutineScope()
        val selected = tabNavigator.current::class == tab::class
        val options = tab.options
        return LayoutTab(
            title = options.title,
            icon = options.icon!!,
            isSelected = selected,
            onClick = {
                if (!selected) {
                    tabNavigator.current = tab
                } else {
                    scope.launch { tab.onReselect(navigator) }
                }
            },
            badge = tabBadge(tab),
        )
    }

    @Composable
    private fun tabBadge(tab: eu.kanade.presentation.util.Tab): (@Composable () -> Unit)? {
        val context = LocalContext.current
        val count by produceState(initialValue = 0, tab) {
            val graph = context.appGraph
            when (tab) {
                is UpdatesTab -> {
                    combine(
                        graph.libraryPreferences.newShowUpdatesCount.changes(),
                        graph.libraryPreferences.newUpdatesCount.changes(),
                    ) { show, count ->
                        if (show) count else 0
                    }
                        .collectLatest { value = it }
                }

                is BrowseTab -> {
                    graph.sourcePreferences.extensionUpdatesCount.changes()
                        .collectLatest { value = it }
                }

                else -> value = 0
            }
        }
        if (count <= 0) return null
        return {
            Badge {
                val desc = when (tab) {
                    is UpdatesTab -> pluralStringResource(
                        MR.plurals.notification_chapters_generic,
                        count = count,
                        count,
                    )

                    is BrowseTab -> pluralStringResource(
                        MR.plurals.update_check_notification_ext_updates,
                        count = count,
                        count,
                    )

                    else -> null
                }
                Text(
                    text = count.toString(),
                    modifier = Modifier.semantics {
                        if (desc != null) contentDescription = desc
                    },
                )
            }
        }
    }

    suspend fun search(query: String) {
        librarySearchEvent.send(query)
    }

    suspend fun openTab(tab: Tab) {
        openTabEvent.send(tab)
    }

    suspend fun showBottomNav(show: Boolean) {
        showBottomNavEvent.send(show)
    }

    sealed interface Tab {
        data class Library(val mangaIdToOpen: Long? = null) : Tab
        data object Updates : Tab
        data object History : Tab
        data class Browse(val toExtensions: Boolean = false) : Tab
        data class More(val toDownloads: Boolean) : Tab
    }
}
