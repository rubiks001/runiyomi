package runiyomi.account

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.system.openInBrowser
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Mail
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** How far someone is with signing in. Readers, authors and admins have the same steps. */
interface SignInState {
    /** The ways to sign in, null while that isn't known. */
    val doors: AccountDoors?
    val isBusy: Boolean

    /** Whether someone is creating an account, not signing in to one. */
    val isNew: Boolean

    /** The address a code was sent to. */
    val codeFor: String?

    /** What was right, but belongs to no account yet. */
    val unknown: Proof?

    /** What was right, but belongs to an account that was deleted and can still come back. */
    val leaving: Leaving?
    val error: StringResource?
}

interface SignInActions {
    fun loadDoors()

    /** Signing in and creating an account look alike, but nobody gets an account without having chosen so. */
    fun choose(isNew: Boolean)
    fun sendCode(email: String)
    fun enterCode(code: String)

    /** Creates the account that was missing, with the same code or the same answer of Google. */
    fun createUnknown()

    /** Brings back the account that was deleted, with everything in it. */
    fun bringBack()
    fun useOtherEmail()

    /** @return the page to open in the browser. */
    fun googleAddress(): String
}

/** The card that every way in starts with. It gets smaller while someone types, as the keyboard takes half the screen. */
@Composable
internal fun SignInCard(title: StringResource, text: StringResource?, isTyping: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium).widthIn(max = 480.dp).fillMaxWidth(),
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
                text = stringResource(title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (!isTyping && text != null) {
                Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            content()
        }
    }
}

/**
 * @param canCreate whether someone can make an account here. Nobody can make themselves an admin.
 * @param none says that an address has no account yet.
 * @param noneGoogle says the same about a Google account.
 */
@Composable
internal fun ColumnScope.SignInForm(
    state: SignInState,
    actions: SignInActions,
    usesEmail: Boolean,
    useEmail: () -> Unit,
    canCreate: Boolean = true,
    none: StringResource = MR.strings.account_none_email,
    noneGoogle: StringResource = MR.strings.account_none_google,
) {
    val context = LocalContext.current
    val doors = state.doors
    val unknown = state.unknown
    val leaving = state.leaving
    val codeFor = state.codeFor
    when {
        doors == null && state.isBusy -> CircularProgressIndicator()
        doors == null -> {
            ErrorText(state.error)
            OutlinedButton(onClick = actions::loadDoors, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(MR.strings.action_retry))
            }
        }
        !doors.google && !doors.email -> Text(
            text = stringResource(MR.strings.account_not_open),
            textAlign = TextAlign.Center,
        )
        unknown != null -> {
            Text(
                text = when (unknown) {
                    is Proof.Email -> stringResource(none, unknown.email)
                    is Proof.Google -> stringResource(noneGoogle)
                },
                textAlign = TextAlign.Center,
            )
            ErrorText(state.error)
            BusyButton(MR.strings.account_create_now, state.isBusy, enabled = true, onClick = actions::createUnknown)
            TextButton(onClick = { actions.choose(isNew = false) }, enabled = !state.isBusy) { Text(stringResource(MR.strings.action_cancel)) }
        }
        leaving != null -> {
            Text(stringResource(MR.strings.account_gone, dayOf(leaving.goneAt)), textAlign = TextAlign.Center)
            ErrorText(state.error)
            BusyButton(MR.strings.account_bring_back, state.isBusy, enabled = true, onClick = actions::bringBack)
            TextButton(onClick = { actions.choose(isNew = false) }, enabled = !state.isBusy) { Text(stringResource(MR.strings.action_cancel)) }
        }
        codeFor != null -> EnterCode(state, actions, codeFor)
        else -> {
            if (canCreate) NewOrNot(state, actions)
            if (doors.google) {
                OutlinedButton(
                    onClick = { context.openInBrowser(actions.googleAddress()) },
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(MR.strings.account_google), modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (doors.email && usesEmail) {
                EnterEmail(state, actions)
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

/** Says until when an account that was deleted on this phone can come back. */
@Composable
internal fun LeavingNotice(goneAt: Long) {
    if (goneAt <= System.currentTimeMillis()) return
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(MR.strings.account_leaving, dayOf(goneAt)), textAlign = TextAlign.Center, modifier = Modifier.padding(12.dp))
    }
}

@Composable
internal fun dayOf(millis: Long): String = dayOf(LocalContext.current, millis)

internal fun dayOf(context: Context, millis: Long): String = DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR)

@Composable
private fun NewOrNot(state: SignInState, actions: SignInActions) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        listOf(MR.strings.account_sign_in, MR.strings.account_create).forEachIndexed { index, title ->
            SegmentedButton(
                selected = state.isNew == (index == 1),
                onClick = { actions.choose(isNew = index == 1) },
                shape = SegmentedButtonDefaults.itemShape(index, 2),
                enabled = !state.isBusy,
                icon = {},
                modifier = Modifier.fillMaxHeight(),
            ) {
                Text(stringResource(title), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun ColumnScope.EnterEmail(state: SignInState, actions: SignInActions) {
    var email by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val send = { if (email.contains('@')) actions.sendCode(email) }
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
private fun ColumnScope.EnterCode(state: SignInState, actions: SignInActions, email: String) {
    var code by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val enter = { if (code.length == CODE_LENGTH) actions.enterCode(code) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Text(stringResource(MR.strings.account_code_sent, email), textAlign = TextAlign.Center)
    OutlinedTextField(
        value = code,
        onValueChange = { text ->
            code = codeIn(text)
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
        TextButton(onClick = actions::useOtherEmail) { Text(stringResource(MR.strings.account_other_email)) }
        TextButton(onClick = { actions.sendCode(email) }, enabled = !state.isBusy) { Text(stringResource(MR.strings.account_send_again)) }
    }
}

internal const val CODE_LENGTH = 6

/** The code in what was typed or pasted, also where it has other digits than ours or the rest of the email around it. */
internal fun codeIn(text: String): String = text.mapNotNull { it.digitToIntOrNull() }.take(CODE_LENGTH).joinToString("")
