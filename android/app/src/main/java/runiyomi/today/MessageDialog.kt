package runiyomi.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.kanade.tachiyomi.util.system.openInBrowser
import runiyomi.brand.RuniyomiCube
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/** What the people behind Runiyomi want to tell everyone. It stays until someone closes it, so that nobody misses it by a slip of the finger. */
@Composable
internal fun MessageDialog(message: Message, onClose: () -> Unit) {
    val context = LocalContext.current
    val link = message.safeLink
    MessageLook.of(message.look)?.let { return LookDialog(it, message, onClose) }
    val close = @Composable { isMain: Boolean ->
        if (isMain) Button(onClose) { Text(stringResource(MR.strings.action_ok)) } else TextButton(onClose) { Text(stringResource(MR.strings.action_close)) }
    }
    AlertDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(dismissOnClickOutside = false),
        icon = { RuniyomiCube(Modifier.height(56.dp)) },
        title = { Text(message.title, style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Content), textAlign = TextAlign.Center) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // As wide as the pop-up, as a message can run the other way than the app
                Text(message.text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content))
            }
        },
        confirmButton = {
            if (link == null) {
                close(true)
            } else {
                Button(
                    onClick = {
                        context.openInBrowser(link)
                        onClose()
                    },
                ) { Text(stringResource(MR.strings.action_open_in_browser)) }
            }
        },
        dismissButton = if (link == null) null else ({ close(false) }),
    )
}

/** The same with a picture above it. */
@Composable
private fun LookDialog(look: MessageLook, message: Message, onClose: () -> Unit) {
    val context = LocalContext.current
    val link = message.safeLink
    val style = TextDirection.Content
    Dialog(onDismissRequest = onClose, properties = DialogProperties(dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LookPicture(look, height = 190.dp)
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 24.dp, top = 20.dp, end = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(message.title, Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineMedium.copy(textDirection = style), textAlign = TextAlign.Center)
                    Text(message.text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge.copy(textDirection = style), textAlign = TextAlign.Center)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    if (link == null) {
                        Button(onClose, Modifier.widthIn(min = 140.dp)) { Text(stringResource(MR.strings.action_ok)) }
                    } else {
                        TextButton(onClose) { Text(stringResource(MR.strings.action_close)) }
                        Button(
                            onClick = {
                                context.openInBrowser(link)
                                onClose()
                            },
                        ) { Text(stringResource(MR.strings.action_open_in_browser)) }
                    }
                }
            }
        }
    }
}
