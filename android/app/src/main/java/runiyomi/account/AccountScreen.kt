package runiyomi.account

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.more.settings.widget.SwitchPreferenceWidget
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.relativeTimeSpanString
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.AccountCircle
import mihon.icons.materialsymbols.rounded.CloudOff
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.Mail
import mihon.icons.materialsymbols.rounded.Sync
import mihon.icons.materialsymbols.rounded.Undo
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

/**
 * Signing in, and what an account does.
 *
 * @param googleResult what the browser brought back after choosing a Google account.
 */
class AccountScreen(private val googleResult: String? = null) : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<AccountViewModel>()
        val state by viewModel.state.collectAsState()
        val token by viewModel.preferences.token.collectAsState()

        var wasAnswered by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (googleResult != null && !wasAnswered) viewModel.googleAnswered(googleResult)
            wasAnswered = true
        }
        if (state.hadOne) {
            LaunchedEffect(Unit) {
                context.toast(MR.strings.account_had_one)
                viewModel.hadOneShown()
            }
        }
        if (state.wasDeleted) {
            LaunchedEffect(Unit) {
                context.toast(MR.strings.account_deleted)
                viewModel.deletionShown()
            }
        }

        Scaffold(
            topBar = { AppBar(title = stringResource(MR.strings.account), navigateUp = navigator::pop, scrollBehavior = it) },
        ) { contentPadding ->
            Column(
                modifier = Modifier
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(contentPadding)
                    .padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (token.isEmpty()) SignedOut(viewModel, state) else SignedIn(viewModel, state)
            }
        }
    }
}

private val widest = Modifier.widthIn(max = 480.dp).fillMaxWidth()

@Composable
private fun SignedOut(viewModel: AccountViewModel, state: AccountViewModel.State) {
    val wasSignedOut by viewModel.preferences.wasSignedOut.collectAsState()
    var usesEmail by rememberSaveable { mutableStateOf(false) }
    // The keyboard takes half the screen then, so what is typed and the button below get the room
    val isTyping = state.doors?.email == true && (usesEmail || state.codeFor != null)

    Card(
        modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium).then(widest),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CubeAnimation(CubeScene.SAVED, Modifier.padding(top = 8.dp).height(if (isTyping) 64.dp else 112.dp), runs = 2)
            Text(
                text = stringResource(
                    when {
                        state.pending != null -> MR.strings.terms_account_title
                        state.isNew -> MR.strings.account_create_title
                        else -> MR.strings.account_sign_in_title
                    },
                ),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (!isTyping && state.pending == null) {
                Text(
                    text = stringResource(if (wasSignedOut) MR.strings.account_was_signed_out else MR.strings.account_intro),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Doors(viewModel, state, usesEmail, useEmail = { usesEmail = true })
        }
    }
    if (state.pending == null) WhatIsSaved(Modifier.padding(top = 24.dp))
}

@Composable
private fun ColumnScope.Doors(viewModel: AccountViewModel, state: AccountViewModel.State, usesEmail: Boolean, useEmail: () -> Unit) {
    val context = LocalContext.current
    val doors = state.doors
    when {
        state.pending != null -> {
            AcceptTerms(state.error, state.isBusy) { viewModel.agree() }
            TextButton(onClick = { viewModel.decline() }, enabled = !state.isBusy) { Text(stringResource(MR.strings.action_cancel)) }
        }
        doors == null && state.isBusy -> CircularProgressIndicator()
        doors == null -> {
            ErrorText(state.error)
            OutlinedButton(onClick = { viewModel.loadDoors() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(MR.strings.action_retry))
            }
        }
        !doors.google && !doors.email -> Text(
            text = stringResource(MR.strings.account_not_open),
            textAlign = TextAlign.Center,
        )
        state.unknown != null -> NoAccount(viewModel, state, state.unknown)
        state.codeFor != null -> EnterCode(viewModel, state, state.codeFor)
        else -> {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                listOf(MR.strings.account_sign_in, MR.strings.account_create).forEachIndexed { index, title ->
                    SegmentedButton(
                        selected = state.isNew == (index == 1),
                        onClick = { viewModel.choose(isNew = index == 1) },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                        enabled = !state.isBusy,
                        icon = {},
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        Text(stringResource(title), textAlign = TextAlign.Center)
                    }
                }
            }
            if (doors.google) {
                OutlinedButton(
                    onClick = { context.openInBrowser(viewModel.googleAddress()) },
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(MR.strings.account_google), modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (doors.email && usesEmail) {
                EnterEmail(viewModel, state)
            } else {
                ErrorText(state.error)
                if (doors.email) {
                    OutlinedButton(onClick = useEmail, modifier = Modifier.fillMaxWidth()) {
                        Icon(MaterialSymbols.Rounded.Mail, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(MR.strings.account_email), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

/** What was typed is right, but nobody has an account with it. Nobody gets one without asking for it. */
@Composable
private fun ColumnScope.NoAccount(viewModel: AccountViewModel, state: AccountViewModel.State, proof: Proof) {
    Text(
        text = when (proof) {
            is Proof.Email -> stringResource(MR.strings.account_none_email, proof.email)
            is Proof.Google -> stringResource(MR.strings.account_none_google)
        },
        textAlign = TextAlign.Center,
    )
    ErrorText(state.error)
    BusyButton(MR.strings.account_create_now, state.isBusy, enabled = true) { viewModel.createUnknown() }
    TextButton(onClick = { viewModel.choose(isNew = false) }, enabled = !state.isBusy) { Text(stringResource(MR.strings.action_cancel)) }
}

@Composable
internal fun ColumnScope.ErrorText(error: StringResource?) {
    if (error == null) return
    Text(
        text = stringResource(error),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.align(Alignment.Start),
    )
}

@Composable
private fun ColumnScope.EnterEmail(viewModel: AccountViewModel, state: AccountViewModel.State) {
    var email by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val send = { if (email.contains('@')) viewModel.sendCode(email) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = email,
        onValueChange = { email = it },
        label = { Text(stringResource(MR.strings.account_email_label)) },
        singleLine = true,
        isError = state.error != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Send, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSend = { send() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
    ErrorText(state.error)
    Text(
        text = stringResource(MR.strings.account_no_password),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
    BusyButton(MR.strings.account_send_code, state.isBusy, enabled = email.contains('@')) { send() }
}

@Composable
private fun ColumnScope.EnterCode(viewModel: AccountViewModel, state: AccountViewModel.State, email: String) {
    var code by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val enter = { if (code.length == CODE_LENGTH) viewModel.enterCode(code) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Text(stringResource(MR.strings.account_code_sent, email), textAlign = TextAlign.Center)
    OutlinedTextField(
        value = code,
        onValueChange = { text ->
            code = text.filter { it.isDigit() }.take(CODE_LENGTH)
            // Nothing else is left to do after the last one
            if (code.length == CODE_LENGTH && !state.isBusy) enter()
        },
        label = { Text(stringResource(MR.strings.account_code_label)) },
        singleLine = true,
        isError = state.error != null,
        textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { enter() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
    ErrorText(state.error)
    BusyButton(if (state.isNew) MR.strings.account_create else MR.strings.account_sign_in, state.isBusy, enabled = code.length == CODE_LENGTH) { enter() }
    Row {
        TextButton(onClick = { viewModel.useOtherEmail() }) { Text(stringResource(MR.strings.account_other_email)) }
        TextButton(onClick = { viewModel.sendCode(email) }, enabled = !state.isBusy) { Text(stringResource(MR.strings.account_send_again)) }
    }
}

private const val CODE_LENGTH = 6

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BusyButton(title: StringResource, isBusy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val place = remember { BringIntoViewRequester() }
    val hasKeyboard = WindowInsets.isImeVisible
    LaunchedEffect(hasKeyboard) { if (hasKeyboard) place.bringIntoView() }
    Button(onClick = onClick, enabled = enabled && !isBusy, modifier = Modifier.fillMaxWidth().bringIntoViewRequester(place)) {
        if (isBusy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text(stringResource(title))
    }
}

@Composable
private fun WhatIsSaved(modifier: Modifier = Modifier) {
    Column(modifier.then(widest).padding(horizontal = MaterialTheme.padding.medium), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        InfoCard(MaterialSymbols.Rounded.Sync, MR.strings.account_saved_title, MR.strings.account_saved_text)
        InfoCard(MaterialSymbols.Rounded.CloudOff, MR.strings.account_never_title, MR.strings.account_never_text)
        TermsLinks(Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun InfoCard(icon: ImageVector, title: StringResource, text: StringResource) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private enum class Asking { OLDER, SIGN_OUT, DELETE }

@Composable
private fun SignedIn(viewModel: AccountViewModel, state: AccountViewModel.State) {
    val preferences = viewModel.preferences
    val context = LocalContext.current
    val door by preferences.door.collectAsState()
    val lastSync by preferences.lastSync.collectAsState()
    val nextSave by preferences.nextSave.collectAsState()
    val problem by preferences.problem.collectAsState()
    val syncsByItself by preferences.syncsByItself.collectAsState()
    val isWorking by viewModel.isWorking.collectAsState()
    val question by viewModel.question.collectAsState()
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }

    if (isWorking) LinearProgressIndicator(Modifier.fillMaxWidth())

    TextPreferenceWidget(
        title = if (door == AccountViewModel.GOOGLE) {
            stringResource(MR.strings.account_signed_in_google)
        } else {
            stringResource(MR.strings.account_signed_in_email, door)
        },
        subtitle = when {
            isWorking -> stringResource(MR.strings.account_syncing)
            lastSync == 0L -> stringResource(MR.strings.account_never_synced)
            else -> stringResource(MR.strings.account_last_sync, relativeTimeSpanString(lastSync))
        },
        icon = MaterialSymbols.Rounded.AccountCircle,
    )

    Column(widest.padding(horizontal = MaterialTheme.padding.medium), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val hasAccepted = state.info?.agreed != false
        if (!hasAccepted) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(MR.strings.terms_account_title), style = MaterialTheme.typography.titleMedium)
                    AcceptTerms(state.error, state.isBusy) { viewModel.agree() }
                }
            }
        }
        question?.let { Question(it, isWorking, viewModel::syncNow) }
        AccountViewModel.problemText(problem)?.let { ErrorText(it) }
        if (hasAccepted) ErrorText(state.error)
        if (nextSave > System.currentTimeMillis()) {
            Text(
                text = stringResource(MR.strings.account_next_save, DateFormat.getTimeFormat(context).format(nextSave)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.waiting > 0 && !isWorking) {
            Text(
                text = stringResource(MR.strings.account_waiting, state.waiting),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (question == null) {
            Button(onClick = { viewModel.syncNow() }, enabled = !isWorking, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(MR.strings.account_sync_now))
            }
        }
    }

    SwitchPreferenceWidget(
        modifier = Modifier.padding(top = 8.dp),
        title = stringResource(MR.strings.account_by_itself),
        subtitle = stringResource(MR.strings.account_by_itself_summary),
        icon = MaterialSymbols.Rounded.Sync,
        checked = syncsByItself,
        onCheckedChanged = preferences.syncsByItself::set,
    )
    val older = state.info?.older
    if (older != null && !isWorking) {
        TextPreferenceWidget(
            title = stringResource(MR.strings.account_older, olderDate(older)),
            icon = MaterialSymbols.Rounded.Undo,
            onPreferenceClick = { asking = Asking.OLDER },
        )
    }
    TextPreferenceWidget(
        title = stringResource(MR.strings.account_sign_out),
        icon = MaterialSymbols.Rounded.AccountCircle,
        onPreferenceClick = { asking = Asking.SIGN_OUT },
    )
    TextPreferenceWidget(
        title = stringResource(MR.strings.account_delete),
        icon = MaterialSymbols.Rounded.Delete,
        iconTint = MaterialTheme.colorScheme.error,
        onPreferenceClick = { asking = Asking.DELETE },
    )
    HorizontalDivider(Modifier.padding(vertical = 16.dp))
    WhatIsSaved()

    when (asking) {
        Asking.OLDER -> Confirm(
            title = stringResource(MR.strings.account_older, olderDate(older ?: 0)),
            text = MR.strings.account_older_text,
            action = MR.strings.action_ok,
            onDismiss = { asking = null },
            onConfirm = { viewModel.syncNow(SyncAnswer.OLDER) },
        )
        Asking.SIGN_OUT -> Confirm(
            title = stringResource(MR.strings.account_sign_out),
            text = MR.strings.account_sign_out_text,
            action = MR.strings.account_sign_out,
            onDismiss = { asking = null },
            onConfirm = { viewModel.signOut() },
        )
        Asking.DELETE -> Confirm(
            title = stringResource(MR.strings.account_delete),
            text = MR.strings.account_delete_text,
            action = MR.strings.action_delete,
            onDismiss = { asking = null },
            onConfirm = { viewModel.delete() },
        )
        null -> Unit
    }
}

@Composable
private fun olderDate(millis: Long) = DateUtils.formatDateTime(
    LocalContext.current,
    millis,
    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
)

@Composable
private fun Confirm(title: String, text: StringResource, action: StringResource, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(stringResource(text)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            ) {
                Text(stringResource(action))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) } },
    )
}

@Composable
private fun Question(question: SyncResult.Ask, isWorking: Boolean, onAnswer: (SyncAnswer) -> Unit) {
    val isFirst = question.why == AskWhy.FIRST
    val answers = listOf(
        SyncAnswer.TOGETHER to MR.strings.account_ask_together,
        SyncAnswer.PHONE to MR.strings.account_ask_phone,
        SyncAnswer.SAVED to MR.strings.account_ask_saved,
    )
    // Nothing gets lost with either of these
    var chosen by rememberSaveable { mutableStateOf(SyncAnswer.TOGETHER) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(if (isFirst) MR.strings.account_ask_first_title else MR.strings.account_ask_gone_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(if (isFirst) MR.strings.account_ask_first else MR.strings.account_ask_gone))
            Text(
                text = stringResource(MR.strings.account_ask_counts, question.onPhone, question.saved),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.selectableGroup()) {
                answers.forEach { (answer, title) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = chosen == answer, role = Role.RadioButton) { chosen = answer }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = chosen == answer, onClick = null)
                        Text(stringResource(title))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(MaterialSymbols.Rounded.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(MR.strings.account_ask_backup), style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = { onAnswer(chosen) }, enabled = !isWorking, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(MR.strings.account_ask_go))
            }
        }
    }
}
