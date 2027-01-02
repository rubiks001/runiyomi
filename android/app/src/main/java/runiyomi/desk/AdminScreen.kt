package runiyomi.desk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import java.time.LocalDate
import kotlin.math.ceil
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowForward
import mihon.icons.materialsymbols.rounded.Book
import mihon.icons.materialsymbols.rounded.BugReport
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.Group
import mihon.icons.materialsymbols.rounded.Mail
import mihon.icons.materialsymbols.rounded.Newspaper
import mihon.icons.materialsymbols.rounded.QueryStats
import mihon.icons.materialsymbols.rounded.Schedule
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.VerifiedUser
import mihon.icons.materialsymbols.roundedfilled.Dangerous
import runiyomi.account.AccountRefusal
import runiyomi.account.ErrorText
import runiyomi.account.SignInCard
import runiyomi.account.SignInForm
import runiyomi.account.TermsLinks
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.util.collectAsState

/**
 * For admins: signing in, and then what waits for them, with a way to each section.
 *
 * @param googleResult what the browser brought back after choosing a Google account.
 */
class AdminScreen(private val googleResult: String? = null) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<AdminViewModel>()
        val me by viewModel.me.collectAsState()
        val token by viewModel.preferences.token.collectAsState()

        var wasAnswered by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (googleResult != null && !wasAnswered) viewModel.googleAnswered(googleResult)
            wasAnswered = true
        }
        // One of the sections found out that nobody is signed in any more
        LaunchedEffect(token) { if (token.isEmpty() && viewModel.me.value != null) viewModel.signedOut() }

        val known = me
        if (token.isNotEmpty() && known?.agreed == true) {
            AdminPage("Admin", load = { Overview.load(this) }) { overview, _, _ -> Home(overview, navigator, viewModel::signOut) }
        } else {
            Scaffold(topBar = { AppBar(title = "Admin", navigateUp = navigator::pop, scrollBehavior = it) }) { contentPadding ->
                Column(
                    modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(contentPadding).padding(bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (token.isEmpty()) SignedOut(viewModel) else Opening(viewModel, known)
                }
            }
        }
    }
}

@Composable
private fun SignedOut(viewModel: AdminViewModel) {
    val state by viewModel.state.collectAsState()
    var usesEmail by rememberSaveable { mutableStateOf(false) }
    SignInCard(
        title = MR.strings.account_sign_in_title,
        text = null,
        isTyping = state.doors?.email == true && (usesEmail || state.codeFor != null),
    ) {
        Hint("Only for admins of Runiyomi. An address that isn’t on the list gets no code.")
        if (state.isStranger) {
            Text("This Google account isn’t on the admin list. Choose another one, or use a code by email.", color = MaterialTheme.colorScheme.error)
        }
        SignInForm(state, viewModel, usesEmail, useEmail = { usesEmail = true }, canCreate = false)
    }
}

/** Between signing in and the sections: loading, and the terms. */
@Composable
private fun Opening(viewModel: AdminViewModel, me: Admin?) {
    val state by viewModel.state.collectAsState()
    Column(
        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (me != null) {
            var isTicked by rememberSaveable { mutableStateOf(false) }
            Panel {
                Text("One more thing", style = MaterialTheme.typography.titleLarge)
                Tick("I’m at least 18, and I accept the terms, with the part for admins.", isTicked, enabled = !state.isBusy) { isTicked = it }
                TermsLinks()
                ErrorText(state.error)
                Button(onClick = viewModel::agree, enabled = isTicked && !state.isBusy, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
            }
        } else if (state.isBusy) {
            CircularProgressIndicator()
        } else {
            ErrorText(state.error)
            OutlinedButton(onClick = viewModel::refresh, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
        }
        if (!state.isBusy) TextButton(onClick = viewModel::signOut) { Text("Sign out") }
    }
}

/** What an admin sees first: what waits for them, and two numbers. Parts they may not use are null. */
internal class Overview(val me: Admin, val requests: Requests?, val analytics: Analytics?, val works: WorksDesk? = null, val problems: ProblemDesk? = null, val crashes: CrashDesk? = null) {

    /** In which section, how many, and of what. Nothing that is at zero. */
    val waiting: List<Triple<String, String, String>>
        get() = buildList {
            fun add(section: String, n: Int?, one: String, many: String) {
                if (n != null && n > 0) add(Triple(section, number(n), if (n == 1) one else many))
            }
            add(Right.AUTHORS.title, requests?.waiting, "author wants to publish", "authors want to publish")
            add(Right.WORKS.title, works?.waiting?.size, "chapter to look at", "chapters to look at")
            add(Right.WORKS.title, works?.reports?.size, "reported manga", "reported manga")
            add(PROBLEMS, problems?.of(ProblemDesk.OPEN)?.size, "problem to look at", "problems to look at")
            add(CRASHES, crashes?.of(ProblemDesk.OPEN)?.size, "crash to look at", "crashes to look at")
            analytics?.use?.fullest?.takeIf { it > 0.8 }?.let { add(Triple(Right.ANALYTICS.title, "${ceil(it * 100).toInt()}%", "of the free plan is used")) }
        }

    val tiles: List<TileText>
        get() = analytics?.let { seen ->
            val week = span(Period.WEEK, LocalDate.parse(seen.today))
            val now = total(seen.downloads.inside(week.days))
            listOf(
                TileText(number(now), "Downloads in 7 days", compare(now, total(seen.downloads.inside(week.before!!)), week)),
                TileText(number(seen.accounts.all), "Accounts", "${number(seen.accounts.active)} active in 30 days"),
            )
        }.orEmpty()

    companion object {
        /** Only super admins have these two. */
        const val PROBLEMS = "Problems"
        const val CRASHES = "Crashes"

        suspend fun load(website: AdminWebsite): Overview = coroutineScope {
            val me = website.me()
            val requests = async { part(me.can(Right.AUTHORS)) { website.authors() } }
            val analytics = async { part(me.can(Right.ANALYTICS)) { website.analytics() } }
            val works = async { part(me.can(Right.WORKS)) { website.works() } }
            val problems = async { part(me.isSuper) { website.problems() } }
            val crashes = async { part(me.isSuper) { website.crashes() } }
            Overview(me, requests.await(), analytics.await(), works.await(), problems.await(), crashes.await())
        }

        /** One that the website can't tell right now doesn't keep an admin from all the others. Its own page says what is wrong. */
        private suspend fun <T> part(isAllowed: Boolean, load: suspend () -> T): T? = try {
            if (isAllowed) load() else null
        } catch (e: AccountRefusal) {
            if (e.status < 500) throw e
            null
        }
    }
}

private fun screenOf(right: Right) = when (right) {
    Right.AUTHORS -> AdminAuthorsScreen()
    Right.ANALYTICS -> AdminAnalyticsScreen()
    Right.SURVEYS -> AdminSurveysScreen()
    Right.MESSAGES -> AdminMessagesScreen()
    Right.SCHEDULE -> AdminScheduleScreen()
    Right.SETTINGS -> AdminSettingsScreen()
    Right.ACTIVITY -> AdminActivityScreen()
    Right.WORKS -> AdminWorksScreen()
}

/** One of the sections, on the first page. */
private class Section(val title: String, val icon: ImageVector, val screen: () -> Screen, val waiting: Int = 0)

private fun icon(right: Right): ImageVector = when (right) {
    Right.AUTHORS -> MaterialSymbols.Rounded.Edit
    Right.ANALYTICS -> MaterialSymbols.Rounded.QueryStats
    Right.SURVEYS -> MaterialSymbols.Rounded.Newspaper
    Right.MESSAGES -> MaterialSymbols.Rounded.Mail
    Right.SCHEDULE -> MaterialSymbols.Rounded.Schedule
    Right.SETTINGS -> MaterialSymbols.Rounded.Settings
    Right.ACTIVITY -> MaterialSymbols.Rounded.VerifiedUser
    Right.WORKS -> MaterialSymbols.Rounded.Book
}

/** What belongs together, as in the menu of the website. Groups without anything for this admin are left out. */
private fun sections(overview: Overview): List<Pair<String, List<Section>>> {
    val me = overview.me
    fun of(right: Right, waiting: Int? = null) = Section(right.title, icon(right), { screenOf(right) }, waiting ?: 0).takeIf { me.can(right) }
    return listOf(
        "Publishing" to listOfNotNull(
            of(Right.AUTHORS, overview.requests?.waiting),
            of(Right.WORKS, overview.works?.let { it.waiting.size + it.reports.size }),
        ),
        "Readers" to listOfNotNull(of(Right.SURVEYS), of(Right.MESSAGES), of(Right.SCHEDULE)),
        "Runiyomi" to listOfNotNull(
            of(Right.ANALYTICS),
            Section(Overview.PROBLEMS, MaterialSymbols.Rounded.BugReport, { AdminProblemsScreen() }, overview.problems?.of(ProblemDesk.OPEN)?.size ?: 0).takeIf { me.isSuper },
            Section(Overview.CRASHES, MaterialSymbols.RoundedFilled.Dangerous, { AdminCrashesScreen() }, overview.crashes?.of(ProblemDesk.OPEN)?.size ?: 0).takeIf { me.isSuper },
            Section("Donations", MaterialSymbols.Rounded.Favorite, { AdminDonationsScreen() }).takeIf { me.isSuper },
            of(Right.SETTINGS),
        ),
        "Team" to listOfNotNull(
            Section("Admins", MaterialSymbols.Rounded.Group, { AdminTeamScreen(me.email) }).takeIf { me.isSuper },
            of(Right.ACTIVITY),
        ),
    ).filter { it.second.isNotEmpty() }
}

@Composable
private fun Home(overview: Overview, navigator: Navigator, onSignOut: () -> Unit) {
    val me = overview.me
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    val waiting = overview.waiting
    val screens = sections(overview).flatMap { it.second }.associate { it.title to it.screen }
    waiting.forEach { (section, n, what) ->
        Surface(onClick = { screens[section]?.let { navigator.push(it()) } }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(n, style = MaterialTheme.typography.headlineMedium)
                Text(what, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(MaterialSymbols.AutoMirroredRounded.ArrowForward, contentDescription = null)
            }
        }
    }
    if (waiting.isEmpty()) {
        Panel {
            val isClear = overview.requests != null || overview.works != null || overview.problems != null
            Text(if (isClear) "All done. Nothing is waiting for you." else if (me.rights.isEmpty()) "There is nothing for you here yet." else "Choose a section.", style = MaterialTheme.typography.titleMedium)
        }
    }
    if (overview.tiles.isNotEmpty()) Tiles(overview.tiles.map { it.copy(onClick = { navigator.push(AdminAnalyticsScreen()) }) })
    sections(overview).forEach { (title, all) ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            all.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { SectionButton(it, Modifier.weight(1f).fillMaxHeight()) { navigator.push(it.screen()) } }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    Hint(me.email, Modifier.padding(top = 8.dp))
    OutlinedButton(onClick = { isLeaving = true }) { Text("Sign out") }
    if (isLeaving) Sure("Sign out", "You need a code or Google to come back in.", "Sign out", onClose = { isLeaving = false }, onYes = onSignOut)
}

@Composable
private fun SectionButton(section: Section, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(section.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(section.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (section.waiting > 0) Badge { Text("${section.waiting}") }
        }
    }
}

/** One thing that an admin did. */
@Composable
internal fun EntryRow(entry: Entry) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            buildAnnotatedString {
                append("${entry.who} ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(entry.did) }
                entry.about?.let { append(" $it") }
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        entry.said?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(time(entry.at), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}
