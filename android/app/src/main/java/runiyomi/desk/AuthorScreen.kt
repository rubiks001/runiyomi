package runiyomi.desk

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.toast
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.AccountCircle
import mihon.icons.materialsymbols.rounded.Delete
import runiyomi.account.BusyButton
import runiyomi.account.CODE_LENGTH
import runiyomi.account.Confirm
import runiyomi.account.ErrorText
import runiyomi.account.SignInCard
import runiyomi.account.SignInForm
import runiyomi.account.TermsLinks
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import runiyomi.works.MyManga
import runiyomi.works.WorksViewModel
import runiyomi.works.text
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/**
 * For who draws manga: signing in, asking to publish, and what came of it.
 *
 * @param googleResult what the browser brought back after choosing a Google account.
 */
class AuthorScreen(private val googleResult: String? = null) : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<AuthorViewModel>()
        val state by viewModel.state.collectAsState()
        val author by viewModel.author.collectAsState()
        val wasDeleted by viewModel.wasDeleted.collectAsState()
        val token by viewModel.preferences.token.collectAsState()

        var wasAnswered by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (googleResult != null && !wasAnswered) viewModel.googleAnswered(googleResult)
            wasAnswered = true
        }
        // One of the screens about their manga found out that nobody is signed in any more
        LaunchedEffect(token) { if (token.isEmpty() && viewModel.author.value != null) viewModel.signedOut() }
        if (state.hadOne) {
            LaunchedEffect(Unit) {
                context.toast(MR.strings.author_had_one)
                viewModel.hadOneShown()
            }
        }
        if (wasDeleted) {
            LaunchedEffect(Unit) {
                context.toast(MR.strings.author_deleted)
                viewModel.deletionShown()
            }
        }

        // Every step begins at its top
        val place = rememberScrollState()
        LaunchedEffect(token.isEmpty(), author?.state) { place.scrollTo(0) }
        Scaffold(
            topBar = { AppBar(title = stringResource(MR.strings.author_publish), navigateUp = navigator::pop, scrollBehavior = it) },
        ) { contentPadding ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(place)
                    .padding(contentPadding)
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val known = author
                if (token.isEmpty()) {
                    var usesEmail by rememberSaveable { mutableStateOf(false) }
                    SignInCard(
                        title = if (state.isNew) MR.strings.author_create_title else MR.strings.author_sign_in_title,
                        text = MR.strings.author_intro,
                        isTyping = state.doors?.email == true && (usesEmail || state.codeFor != null),
                    ) {
                        SignInForm(
                            state = state,
                            actions = viewModel,
                            usesEmail = usesEmail,
                            useEmail = { usesEmail = true },
                            none = MR.strings.author_none_email,
                            noneGoogle = MR.strings.author_none_google,
                        )
                    }
                    Rules(Modifier.padding(top = 24.dp))
                } else if (known == null) {
                    Column(widest, verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (state.isBusy) {
                            CircularProgressIndicator()
                        } else {
                            ErrorText(state.error)
                            OutlinedButton(onClick = viewModel::refresh, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.action_retry)) }
                        }
                    }
                } else {
                    if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    SignedIn(viewModel, state, known)
                }
            }
        }
    }
}

private val widest = Modifier.padding(horizontal = 16.dp).widthIn(max = 560.dp).fillMaxWidth()

@Composable
private fun Rules(modifier: Modifier = Modifier) {
    Column(modifier.then(widest), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(MR.strings.author_rules), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        listOf(MR.strings.author_rule_own, MR.strings.author_rule_adult, MR.strings.author_rule_ai, MR.strings.author_rule_rights).forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•", color = MaterialTheme.colorScheme.primary)
                Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TermsLinks(Modifier.align(Alignment.CenterHorizontally))
    }
}

private enum class Asking { SIGN_OUT, EVERYWHERE, DELETE }

@Composable
private fun ColumnScope.SignedIn(viewModel: AuthorViewModel, state: DeskViewModel.State, author: Author) {
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    val now = System.currentTimeMillis()

    Column(widest, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (author.state == "yes") Published { StateCard(author, viewModel.knownEmail, now) } else StateCard(author, viewModel.knownEmail, now)
        if (author.canAsk(now)) RequestForm(viewModel, state, author) else ErrorText(state.error)
    }
    HorizontalDivider(Modifier.padding(vertical = 16.dp))
    TextPreferenceWidget(
        title = stringResource(MR.strings.account_sign_out),
        subtitle = viewModel.knownEmail,
        icon = MaterialSymbols.Rounded.AccountCircle,
        onPreferenceClick = { asking = Asking.SIGN_OUT },
    )
    TextPreferenceWidget(
        title = stringResource(MR.strings.author_sign_out_everywhere),
        icon = MaterialSymbols.Rounded.AccountCircle,
        onPreferenceClick = { asking = Asking.EVERYWHERE },
    )
    TextPreferenceWidget(
        title = stringResource(MR.strings.account_delete),
        icon = MaterialSymbols.Rounded.Delete,
        iconTint = MaterialTheme.colorScheme.error,
        onPreferenceClick = { asking = Asking.DELETE },
    )

    val close = { asking = null }
    when (asking) {
        Asking.SIGN_OUT -> Confirm(stringResource(MR.strings.account_sign_out), null, MR.strings.account_sign_out, close, viewModel::signOut)
        Asking.EVERYWHERE -> Confirm(stringResource(MR.strings.author_sign_out_everywhere), null, MR.strings.account_sign_out, close, viewModel::signOutEverywhere)
        Asking.DELETE -> Confirm(stringResource(MR.strings.account_delete), MR.strings.author_delete_text, MR.strings.action_delete, close, viewModel::delete)
        null -> Unit
    }
}

/** What an author has published, or [notYet] while there is nothing and uploading isn't open. */
@Composable
private fun ColumnScope.Published(notYet: @Composable () -> Unit) {
    val navigator = LocalNavigator.currentOrThrow
    val viewModel = metroViewModel<WorksViewModel>()
    val works by viewModel.all.collectAsState()
    val state by viewModel.state.collectAsState()
    // Also when someone comes back, as an admin may have decided something
    LaunchedEffect(Unit) { viewModel.load() }
    val known = works
    when {
        known == null && (state.isBusy || state.said == null) -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        known == null -> {
            state.said?.let { Text(it.text(), color = MaterialTheme.colorScheme.error) }
            OutlinedButton(onClick = viewModel::load, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.action_retry)) }
        }
        known.open || known.series.isNotEmpty() -> MyManga(known, viewModel, navigator)
        else -> notYet()
    }
}

/** What came of the request, and what we wrote about it. */
@Composable
private fun StateCard(author: Author, email: String?, now: Long) {
    val (title, text) = when (author.state) {
        "new" -> if (author.paused) stringResource(MR.strings.author_paused_title) to stringResource(MR.strings.author_paused) else return
        "asked" -> stringResource(MR.strings.author_asked_title) to stringResource(MR.strings.author_asked, day(author.asked), email.orEmpty())
        "more" -> stringResource(MR.strings.author_more_title) to null
        "yes" -> stringResource(MR.strings.author_yes_title) to stringResource(MR.strings.author_yes)
        "no" -> stringResource(MR.strings.author_no_title) to when {
            author.paused -> stringResource(MR.strings.author_paused)
            (author.again ?: 0) > now -> stringResource(MR.strings.author_again, day(author.again))
            else -> null
        }
        "out" -> stringResource(MR.strings.author_out_title) to stringResource(MR.strings.author_out)
        else -> return
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val scene = when (author.state) {
                "asked" -> CubeScene.CHECKING
                "yes" -> CubeScene.DONE
                else -> null
            }
            if (scene != null) CubeAnimation(scene, Modifier.height(96.dp), runs = 2)
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            if (text != null) Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val note = author.note
            if (!note.isNullOrEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(MR.strings.author_note), style = MaterialTheme.typography.titleSmall)
                        Text(note, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                    }
                }
            }
        }
    }
}

@Composable
private fun day(millis: Long?) = DateUtils.formatDateTime(LocalContext.current, millis ?: 0, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR)

@Composable
private fun ColumnScope.RequestForm(viewModel: AuthorViewModel, state: DeskViewModel.State, author: Author) {
    var pen by rememberSaveable { mutableStateOf(author.pen.orEmpty()) }
    var link by rememberSaveable { mutableStateOf(author.link.orEmpty()) }
    var about by rememberSaveable { mutableStateOf(author.about.orEmpty()) }
    var address by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var isTicked by rememberSaveable { mutableStateOf(false) }
    val sentTo by viewModel.confirmSentTo.collectAsState()
    val isKnown = viewModel.knownEmail != null

    Field(pen, { pen = it.take(40) }, MR.strings.author_pen, MR.strings.author_pen_hint)
    Field(link, { link = it.take(300) }, MR.strings.author_link, MR.strings.author_link_hint, KeyboardType.Uri)
    Field(about, { about = it.take(1200) }, MR.strings.author_about, MR.strings.author_about_hint, lines = 5)
    if (!isKnown) {
        Field(address, { address = it.trim() }, MR.strings.account_email_label, MR.strings.author_confirm_hint, KeyboardType.Email)
        OutlinedButton(onClick = { viewModel.confirm(address) }, enabled = address.contains('@') && !state.isBusy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (sentTo == null) MR.strings.account_send_code else MR.strings.account_send_again))
        }
        sentTo?.let {
            Text(stringResource(MR.strings.account_code_sent, it), style = MaterialTheme.typography.bodyMedium)
            Field(code, { text -> code = text.filter(Char::isDigit).take(CODE_LENGTH) }, MR.strings.account_code_label, null, KeyboardType.NumberPassword)
        }
    }
    Rules()
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(value = isTicked, role = Role.Checkbox) { isTicked = it }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = isTicked, onCheckedChange = null)
        Text(stringResource(MR.strings.author_mine))
    }
    ErrorText(state.error)
    val isFilled = pen.isNotBlank() && link.isNotBlank() && about.trim().length >= 10 && (isKnown || (code.length == CODE_LENGTH && address.contains('@')))
    BusyButton(
        title = if (author.state == "new") MR.strings.author_send else MR.strings.author_send_again,
        isBusy = state.isBusy,
        enabled = isTicked && isFilled,
    ) { viewModel.ask(pen, link, about, address, code) }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: StringResource,
    hint: StringResource?,
    keyboard: KeyboardType = KeyboardType.Text,
    lines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        // What someone writes can run the other way than their app
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
        label = { Text(stringResource(label)) },
        supportingText = hint?.let { { Text(stringResource(it)) } },
        singleLine = lines == 1,
        minLines = lines,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            capitalization = if (keyboard == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            autoCorrectEnabled = keyboard == KeyboardType.Text,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
