package runiyomi.desk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.AccountCircle
import mihon.icons.materialsymbols.rounded.Book
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.Favorite
import mihon.icons.materialsymbols.rounded.Group
import mihon.icons.materialsymbols.rounded.Mail
import mihon.icons.materialsymbols.rounded.Newspaper
import mihon.icons.materialsymbols.rounded.QueryStats
import mihon.icons.materialsymbols.rounded.Schedule
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.VerifiedUser
import runiyomi.account.AccountRefusal
import runiyomi.account.ErrorText
import runiyomi.account.SignInCard
import runiyomi.account.SignInForm
import runiyomi.account.TermsLinks
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.util.collectAsState
import java.time.LocalDate
import kotlin.math.ceil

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

/** What an admin sees first. Parts they may not use are null. */
internal class Overview(val me: Admin, val requests: Requests?, val analytics: Analytics?, val surveys: Surveys?, val log: Log?, val works: WorksDesk? = null) {

    val tiles: List<Pair<Right, TileText>>
        get() = buildList {
            requests?.let { all ->
                add(Right.AUTHORS to TileText(number(all.waiting), "Authors waiting", if (all.waiting > 0) "Open the requests" else "Nobody is waiting"))
                add(Right.AUTHORS to TileText(number(all.authors.count { it.state == "yes" }), "Authors", "Accepted"))
            }
            works?.let { desk ->
                val waiting = desk.waiting.size
                add(Right.WORKS to TileText(number(waiting), if (waiting == 1) "Chapter to look at" else "Chapters to look at", if (waiting > 0) "Open the chapters" else "Nothing waits"))
                add(Right.WORKS to TileText(number(desk.reports.size), "Reported manga", if (desk.reports.isNotEmpty()) "Please look soon" else "Nothing reported"))
            }
            analytics?.let { seen ->
                val week = span(Period.WEEK, LocalDate.parse(seen.today))
                val now = total(seen.downloads.inside(week.days))
                add(Right.ANALYTICS to TileText(number(now), "Downloads in 7 days", compare(now, total(seen.downloads.inside(week.before!!)), week)))
                add(Right.ANALYTICS to TileText(number(total(seen.downloads)), "Downloads", "Since the start"))
                add(Right.ANALYTICS to TileText(number(seen.accounts.all), "Accounts", "${number(seen.accounts.active)} active in the last 30 days"))
                add(Right.ANALYTICS to TileText("${ceil(seen.use.fullest * 100).toInt()}%", "Of the free plan used", if (seen.use.fullest > 0.8) "Nearly full" else "Plenty left"))
            }
            surveys?.let { all ->
                val open = all.surveys.filter { it.open }
                val more = if (open.isEmpty()) "Ask the readers something" else "${counted(open.sumOf { it.results.n }, "answer", "answers")} so far"
                add(Right.SURVEYS to TileText(number(open.size), if (open.size == 1) "Open survey" else "Open surveys", more))
            }
        }

    companion object {
        suspend fun load(website: AdminWebsite): Overview = coroutineScope {
            val me = website.me()
            val requests = async { part(me, Right.AUTHORS) { website.authors() } }
            val analytics = async { part(me, Right.ANALYTICS) { website.analytics() } }
            val surveys = async { part(me, Right.SURVEYS) { website.surveys() } }
            val log = async { part(me, Right.ACTIVITY) { website.log() } }
            val works = async { part(me, Right.WORKS) { website.works() } }
            Overview(me, requests.await(), analytics.await(), surveys.await(), log.await(), works.await())
        }

        /** One that the website can't tell right now doesn't keep an admin from all the others. Its own page says what is wrong. */
        private suspend fun <T> part(me: Admin, right: Right, load: suspend () -> T): T? = try {
            if (me.can(right)) load() else null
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

private fun about(right: Right): Pair<ImageVector, String> = when (right) {
    Right.AUTHORS -> MaterialSymbols.Rounded.Edit to "Who asked to publish, and what you decide"
    Right.ANALYTICS -> MaterialSymbols.Rounded.QueryStats to "Downloads, accounts, ratings, and how full it is"
    Right.SURVEYS -> MaterialSymbols.Rounded.Newspaper to "Questions the app asks, and the answers"
    Right.MESSAGES -> MaterialSymbols.Rounded.Mail to "Tell everyone who uses the app something"
    Right.SCHEDULE -> MaterialSymbols.Rounded.Schedule to "The yearly event, and what is coming"
    Right.SETTINGS -> MaterialSymbols.Rounded.Settings to "What is the same for everyone"
    Right.ACTIVITY -> MaterialSymbols.Rounded.VerifiedUser to "What every admin did"
    Right.WORKS -> MaterialSymbols.Rounded.Book to "Chapters that wait, reports, and everything authors publish"
}

@Composable
private fun Home(overview: Overview, navigator: Navigator, onSignOut: () -> Unit) {
    val me = overview.me
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    Hint("${me.email} · Admin")
    Tiles(overview.tiles.map { (right, tile) -> tile.copy(onClick = { navigator.push(screenOf(right)) }) })
    Column {
        Right.entries.filter(me::can).forEach { right ->
            val (icon, text) = about(right)
            val waiting = when (right) {
                Right.AUTHORS -> overview.requests?.waiting
                Right.WORKS -> overview.works?.let { it.waiting.size + it.reports.size }
                else -> null
            } ?: 0
            TextPreferenceWidget(
                title = right.title,
                subtitle = text,
                icon = icon,
                widget = if (waiting > 0) ({ Badge { Text("$waiting") } }) else null,
                onPreferenceClick = { navigator.push(screenOf(right)) },
            )
        }
        if (me.isSuper) {
            TextPreferenceWidget(
                title = "Donations",
                subtitle = "How people can donate, and what the buttons say",
                icon = MaterialSymbols.Rounded.Favorite,
                onPreferenceClick = { navigator.push(AdminDonationsScreen()) },
            )
            TextPreferenceWidget(
                title = "Admins",
                subtitle = "Who is an admin, and what each of them may do",
                icon = MaterialSymbols.Rounded.Group,
                onPreferenceClick = { navigator.push(AdminTeamScreen(me.email)) },
            )
        }
    }
    if (me.rights.isEmpty()) Hint("There is nothing for you here yet.")
    overview.log?.entries?.take(6)?.takeIf { it.isNotEmpty() }?.let { entries ->
        Title("Last activity")
        entries.forEach { EntryRow(it) }
    }
    TextPreferenceWidget(title = "Sign out", icon = MaterialSymbols.Rounded.AccountCircle, onPreferenceClick = { isLeaving = true })
    if (isLeaving) Sure("Sign out", "You need a code or Google to come back in.", "Sign out", onClose = { isLeaving = false }, onYes = onSignOut)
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
