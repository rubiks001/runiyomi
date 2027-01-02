package runiyomi.account

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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
import eu.kanade.tachiyomi.util.system.toast
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.AccountCircle
import mihon.icons.materialsymbols.rounded.CloudOff
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.Sync
import mihon.icons.materialsymbols.rounded.Undo
import mihon.icons.materialsymbols.rounded.VerifiedUser
import runiyomi.desk.AdminScreen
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
        if (state.isBack) {
            LaunchedEffect(Unit) {
                context.toast(MR.strings.account_back)
                viewModel.returnShown()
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
                if (state.pending == null) {
                    HorizontalDivider(Modifier.padding(vertical = 16.dp))
                    TextPreferenceWidget(
                        title = stringResource(MR.strings.admin_area),
                        subtitle = stringResource(MR.strings.admin_area_summary),
                        icon = MaterialSymbols.Rounded.VerifiedUser,
                        onPreferenceClick = { navigator.push(AdminScreen()) },
                    )
                }
            }
        }
    }
}

private val widest = Modifier.widthIn(max = 480.dp).fillMaxWidth()

@Composable
private fun SignedOut(viewModel: AccountViewModel, state: AccountViewModel.State) {
    val wasSignedOut by viewModel.preferences.wasSignedOut.collectAsState()
    val goneAt by viewModel.preferences.goneAt.collectAsState()
    var usesEmail by rememberSaveable { mutableStateOf(false) }

    val isPending = state.pending != null
    SignInCard(
        title = when {
            isPending -> MR.strings.terms_account_title
            state.isNew && state.leaving == null -> MR.strings.account_create_title
            else -> MR.strings.account_sign_in_title
        },
        text = (if (wasSignedOut) MR.strings.account_was_signed_out else MR.strings.account_intro).takeIf { !isPending },
        isTyping = state.doors?.email == true && (usesEmail || state.codeFor != null),
    ) {
        if (isPending) {
            AcceptTerms(state.error, state.isBusy) { viewModel.agree() }
            TextButton(onClick = { viewModel.decline() }, enabled = !state.isBusy) { Text(stringResource(MR.strings.action_cancel)) }
        } else {
            if (state.leaving == null) LeavingNotice(goneAt)
            SignInForm(state, viewModel, usesEmail, useEmail = { usesEmail = true })
        }
    }
    if (state.pending == null) WhatIsSaved(Modifier.padding(top = 24.dp))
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BusyButton(title: StringResource, isBusy: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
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
internal fun Confirm(title: String, text: StringResource?, action: StringResource, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(stringResource(it)) } },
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
