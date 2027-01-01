package runiyomi.language

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Public
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import java.util.Locale

/**
 * The very first thing someone new sees, before there is anything to read. Each language is written in itself, so that everyone finds
 * their own. What is above and below the list is in the one that is ticked.
 */
@Composable
internal fun LanguageDialog(onChosen: () -> Unit) {
    val context = LocalContext.current
    val available = remember { AppLanguages.available(context) }
    val phone = remember { AppLanguages.ofPhone(AppLanguages.phone(context), available) }
    val (complete, partly) = remember { AppLanguages.choices(available, phone) }
    var chosen by rememberSaveable { mutableStateOf(phone) }
    val configuration = LocalConfiguration.current
    val inChosen = remember(chosen, configuration) {
        context.createConfigurationContext(Configuration(configuration).apply { setLocale(Locale.forLanguageTag(chosen)) })
    }

    // Everyone has one, so there is nothing to close
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.widthIn(max = 480.dp).padding(vertical = 24.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(MaterialSymbols.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                    Text(
                        text = inChosen.stringResource(MR.strings.language_choose),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { heading() },
                    )
                }
                HorizontalDivider()
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).selectableGroup()) {
                    languages(complete, chosen) { chosen = it }
                    item {
                        Text(
                            text = inChosen.stringResource(MR.strings.language_partly),
                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp),
                        )
                    }
                    languages(partly, chosen) { chosen = it }
                }
                HorizontalDivider()
                Button(
                    onClick = {
                        // First, as Android starts the screen again in the other language
                        onChosen()
                        AppLanguages.use(AppLanguages.toSave(chosen, phone))
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 16.dp).heightIn(min = 52.dp),
                ) {
                    Text(inChosen.stringResource(MR.strings.terms_continue), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

private fun LazyListScope.languages(all: List<AppLanguages.Choice>, chosen: String, onChoose: (String) -> Unit) = items(all, key = { it.tag }) {
    val isChosen = it.tag == chosen
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(MaterialTheme.shapes.large)
            .selectable(selected = isChosen, role = Role.RadioButton) { onChoose(it.tag) }
            .then(if (isChosen) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = isChosen, onClick = null)
        Text(
            text = it.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isChosen) FontWeight.Bold else null,
            color = if (isChosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        )
    }
}
