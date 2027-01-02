package runiyomi.desk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.toast
import runiyomi.rubiks.SupportScreen

/** How people can donate. Every change is saved at once, and everyone sees it at once. */
class AdminDonationsScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Donations", AdminWebsite::donations) { desk, work, website ->
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        var removing by remember { mutableStateOf<Int?>(null) }
        fun save(next: DonationDesk, said: String) = work.run(said) { website.saveDonations(next) }

        Hint("People find this under “Support the developer”, in the app and on the website. They pay on the website of the service, and the money goes straight to your account there.")
        OutlinedButton(onClick = { navigator.push(SupportScreen()) }, modifier = Modifier.fillMaxWidth()) { Text("See what people see") }
        if (desk.ways.size < desk.most) {
            Button(onClick = { navigator.push(AdminDonationScreen(null)) }, modifier = Modifier.fillMaxWidth()) { Text("Add a way to donate") }
        }
        if (desk.ways.isEmpty()) Hint("There is no way to donate yet. The page is there already, and says so.")
        desk.ways.forEachIndexed { at, way ->
            Panel {
                Text(desk.textOf(way), style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
                Text(desk.nameOf(way), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { context.openInBrowser(way.link) }) { Text(way.link) }
                Tick("Show it to everyone", way.on, enabled = !work.isBusy) { on ->
                    save(desk.with(at, way.copy(on = on)), if (on) "Everyone can see it now." else "Nobody sees it any more.")
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { navigator.push(AdminDonationScreen(at)) }, enabled = !work.isBusy) { Text("Change") }
                    if (at > 0) OutlinedButton(onClick = { save(desk.moved(at, at - 1), "Moved up.") }, enabled = !work.isBusy) { Text("Move up") }
                    if (at < desk.ways.lastIndex) OutlinedButton(onClick = { save(desk.moved(at, at + 1), "Moved down.") }, enabled = !work.isBusy) { Text("Move down") }
                    OutlinedButton(onClick = { removing = at }, enabled = !work.isBusy) { Text("Remove") }
                }
            }
        }

        Title("Your message")
        var note by rememberSaveable(desk.note) { mutableStateOf(desk.note) }
        OutlinedTextField(
            value = note,
            onValueChange = { note = it.take(300) },
            label = { Text("Message above the buttons") },
            supportingText = { Text("Say something nice or funny, or leave it empty. Everyone sees it as you write it, in every language.") },
            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(onClick = { save(desk.copy(note = note), "The message is saved.") }, enabled = !work.isBusy && note != desk.note, modifier = Modifier.fillMaxWidth()) { Text("Save message") }

        removing?.let { at ->
            Sure("Remove this way?", "People can’t use it any more. Your account on the other website stays as it is.", "Remove", onClose = { removing = null }) {
                save(desk.copy(ways = desk.ways.filterIndexed { i, _ -> i != at }), "Removed.")
            }
        }
    }
}

/** One way to donate: a new one, or the one [at] this place. */
class AdminDonationScreen(private val at: Int?) : Screen() {

    @Composable
    override fun Content() = AdminPage(if (at == null) "New way to donate" else "Change this way", AdminWebsite::donations) { desk, work, website ->
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val old = remember { at?.let(desk.ways::getOrNull) }
        var brand by rememberSaveable { mutableStateOf(old?.brand ?: desk.brands.firstOrNull()?.id.orEmpty()) }
        var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
        var link by rememberSaveable { mutableStateOf(old?.link.orEmpty()) }
        var words by rememberSaveable { mutableStateOf(old?.words ?: desk.buttons.firstOrNull()?.id.orEmpty()) }
        var own by rememberSaveable { mutableStateOf(old?.own.orEmpty()) }
        var isOn by rememberSaveable { mutableStateOf(old?.on ?: true) }

        Choice("Service", desk.brands.map { it.id to it.name }, brand, Modifier.fillMaxWidth()) { brand = it }
        if (brand == DonationWay.OTHER) Line(name, { name = it.take(40) }, "Its name", "What people read under the button")
        Line(link, { link = it.trim() }, "Your link there", "Your own page on that service, for example ${desk.brands.find { it.id == brand }?.example.orEmpty()}", KeyboardType.Uri)
        Choice("What the button says", desk.buttons.map { it.id to it.text } + (DonationWay.OWN to "My own words…"), words, Modifier.fillMaxWidth()) { words = it }
        if (words == DonationWay.OWN) Line(own, { own = it.take(40) }, "Your own words", "At most 40 letters. Everyone sees them as you write them, in every language.")
        Tick("Show it to everyone", isOn) { isOn = it }
        Button(
            onClick = {
                val way = DonationWay(brand, link, words, isOn, name.takeIf { brand == DonationWay.OTHER }, own.takeIf { words == DonationWay.OWN })
                work.runSaying({ _: Unit ->
                    context.toast(if (isOn) "Saved. Everyone can see it now." else "Saved. Nobody sees it until you show it.")
                    navigator.pop()
                    null
                }) { website.saveDonations(if (at == null) desk.copy(ways = desk.ways + way) else desk.with(at, way)) }
            },
            enabled = !work.isBusy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save") }
    }
}

@Composable
private fun Line(value: String, onChange: (String) -> Unit, label: String, hint: String, keyboard: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = { Text(hint) },
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = keyboard == KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
}
