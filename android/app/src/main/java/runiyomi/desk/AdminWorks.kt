package runiyomi.desk

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.presentation.util.Screen
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import runiyomi.originals.plain
import runiyomi.works.PrivateCover
import runiyomi.works.WorkPagesScreen

// The manga that authors publish, as admins see it, see the end of site/works.js.

/** What is the same wherever a manga is shown. */
interface KnownManga {
    val title: String
    val pen: String
    val lang: String
    val adult: Boolean
    val ai: Boolean
}

@Serializable
data class WorksDesk(
    val waiting: List<Waiting> = emptyList(),
    val reports: List<Reported> = emptyList(),
    val series: List<Listed> = emptyList(),
    val used: Long = 0,
    val most: Long = 1,
    val open: Boolean = false,
    /** What authors deleted. Only for super admins. */
    val gone: List<Deleted> = emptyList(),
) {
    /** @param kind series or chapter, see [runiyomi.works.Deleted]. */
    @Serializable
    data class Deleted(
        val kind: String,
        val id: Int,
        val title: String,
        val pen: String = "",
        val number: Double? = null,
        val name: String? = null,
        val pages: Int = 0,
        val size: Long = 0,
        val until: Long = 0,
    ) {
        /** What it is, with the chapter if it's only one. */
        val what get() = title + number?.let { ", chapter ${named(it, name)}" }.orEmpty()
    }

    /** A chapter that an admin has to look at. @param first whether it's the first one of a new author. */
    @Serializable
    data class Waiting(
        val id: Int,
        val series: Int,
        override val title: String,
        override val pen: String = "",
        override val lang: String = "en",
        override val adult: Boolean = false,
        override val ai: Boolean = false,
        val cover: Long? = null,
        val about: String = "",
        val number: Double = 0.0,
        val name: String? = null,
        val pages: Int = 0,
        val size: Long = 0,
        val since: Long = 0,
        val first: Boolean = false,
    ) : KnownManga

    @Serializable
    data class Reported(val series: Int, val title: String, val pen: String = "", val adult: Boolean = false, val cover: Long? = null, val all: List<Report> = emptyList())

    @Serializable
    data class Report(val id: Int, val reason: String, val note: String? = null, val made: Long = 0, val number: Double? = null)

    /** @param author the state of its author, as their manga is hidden too when they are shut out or have deleted their account (leaving). */
    @Serializable
    data class Listed(
        val id: Int,
        override val title: String,
        override val pen: String = "",
        override val lang: String = "en",
        override val adult: Boolean = false,
        override val ai: Boolean = false,
        val cover: Long? = null,
        val state: String = "ok",
        val author: String = "yes",
        val updated: Long? = null,
        val chapters: Int = 0,
        val reads: Int = 0,
        val size: Long = 0,
    ) : KnownManga
}

/** One manga with everything in it. */
@Serializable
data class DeskWork(
    val id: Int,
    override val title: String,
    override val pen: String = "",
    override val lang: String = "en",
    override val adult: Boolean = false,
    override val ai: Boolean = false,
    val cover: Long? = null,
    val about: String = "",
    val genres: List<String> = emptyList(),
    val state: String = "ok",
    val note: String? = null,
    val chapters: List<Chapter> = emptyList(),
    @SerialName("super") val isSuper: Boolean = false,
) : KnownManga {
    @Serializable
    data class Chapter(val id: Int, val number: Double, val name: String? = null, val state: String = "", val note: String? = null, val pages: Int = 0, val size: Long = 0, val reads: Int = 0)
}

private fun facts(one: KnownManga) = listOfNotNull("by ${one.pen}", languageName(one.lang), "18+".takeIf { one.adult }, "AI made some of the art".takeIf { one.ai }).joinToString(" · ")

private fun named(number: Double, name: String?) = listOfNotNull(plain(number), name?.ifEmpty { null }).joinToString(": ")

@Composable
private fun size(bytes: Long) = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Composable
private fun Cover(website: AdminWebsite, series: Int, version: Long?, modifier: Modifier = Modifier) =
    PrivateCover(version?.takeIf { it > 0 }?.let { "cover $series $it" }, modifier.width(64.dp)) { website.workCover(series) }

@Composable
private fun Written(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))

@Composable
private fun NoteField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(1000)) },
        label = { Text("Message to the author") },
        supportingText = { Text("Needed unless you accept") },
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Chapters that wait, what readers reported, and every manga there is. */
class AdminWorksScreen : Screen() {

    @Composable
    override fun Content() = AdminPage("Manga", AdminWebsite::works) { desk, work, website ->
        val navigator = LocalNavigator.currentOrThrow
        var sought by rememberSaveable { mutableStateOf("") }
        var order by rememberSaveable { mutableStateOf("updated") }
        if (!desk.open) Hint("Uploading is closed. You can open it under Settings.")

        if (desk.waiting.isEmpty() && desk.reports.isEmpty()) Panel { Text("No chapters are waiting, and nothing is reported.", style = MaterialTheme.typography.titleMedium) }
        if (desk.waiting.isNotEmpty()) Title("Waiting for you (${desk.waiting.size})")
        desk.waiting.forEach { one -> key(one.id) { WaitingCard(one, work, website) } }

        if (desk.reports.isNotEmpty()) Title("Reported by readers (${desk.reports.size})")
        desk.reports.forEach { one ->
            Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Cover(website, one.series, one.cover)
                    Column {
                        Written(one.title)
                        Hint("by ${one.pen}${if (one.adult) " · 18+" else ""}")
                    }
                }
                one.all.forEach { told ->
                    Text(reportReason(told.reason) + told.number?.let { ", chapter ${plain(it)}" }.orEmpty(), style = MaterialTheme.typography.titleSmall)
                    if (!told.note.isNullOrEmpty()) Text("“${told.note}”", style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
                    Hint(time(told.made))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { navigator.push(AdminWorkScreen(one.series)) }) { Text("Look at it") }
                    OutlinedButton(onClick = { work.run("The reports are closed.") { website.closeReports(one.series) } }, enabled = !work.isBusy) { Text("Nothing is wrong") }
                }
            }
        }

        Title("All manga (${desk.series.size})")
        OutlinedTextField(sought, { sought = it }, label = { Text("Search") }, placeholder = { Text("Title or author") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Choice("Order", WORK_ORDERS, order, Modifier.fillMaxWidth()) { order = it }
        val fitting = desk.series.fitting(sought, order)
        if (fitting.isEmpty()) Hint(if (sought.isBlank()) "No author has added a manga yet." else "No manga fits what you typed.")
        fitting.forEach { one ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { navigator.push(AdminWorkScreen(one.id)) }.padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(website, one.id, one.cover)
                Column(Modifier.weight(1f)) {
                    Written(one.title)
                    Hint(facts(one))
                    Hint("${counted(one.chapters, "chapter", "chapters")} · ${counted(one.reads, "reader", "readers")} · ${size(one.size)}")
                    val hidden = if (one.state == "out") "Removed" else if (one.author == "leaving") "Its author deleted their account" else if (one.author != "yes") "Its author is shut out" else null
                    hidden?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        if (desk.gone.isNotEmpty()) {
            Title("Deleted by their authors (${desk.gone.size})")
            Hint("Each stays for 30 days in case it was a mistake. Only you and the other super admins see this list.")
        }
        desk.gone.forEach { one ->
            key(one.kind, one.id) {
                Panel {
                    Written(one.what)
                    val whole = "the whole manga · ".takeIf { one.number == null }.orEmpty()
                    Hint("by ${one.pen} · $whole${counted(one.pages, "page", "pages")} · ${size(one.size)} · its author can bring it back until ${time(one.until)}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (one.number != null) OutlinedButton(onClick = { navigator.push(WorkPagesScreen(one.what, one.id, one.pages, isAdmin = true)) }) { Text("Read it") }
                        DestroyButton("“${one.what}”", work.isBusy) { work.run("It’s gone for good.") { website.destroyWork(one.kind, one.id) } }
                    }
                }
            }
        }
        Hint("${size(desk.used)} of ${size(desk.most)} used by all authors together.")
    }
}

/** Deletes something before its thirty days are over, for super admins. */
@Composable
internal fun DestroyButton(what: String, isBusy: Boolean, onYes: () -> Unit) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { isAsking = true }, enabled = !isBusy) { Text("Delete for good now", color = MaterialTheme.colorScheme.error) }
    if (isAsking) Sure("Delete for good?", "This deletes $what. Nobody can bring it back after that, not even you.", "Delete", onClose = { isAsking = false }, onYes = onYes)
}

@Composable
private fun WaitingCard(one: WorksDesk.Waiting, work: PageWork<WorksDesk>, website: AdminWebsite) {
    val navigator = LocalNavigator.currentOrThrow
    var note by rememberSaveable { mutableStateOf("") }
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(website, one.series, one.cover)
            Column {
                Written("${one.title}, chapter ${named(one.number, one.name)}")
                Hint(facts(one))
                Hint("${counted(one.pages, "page", "pages")} · ${size(one.size)} · sent ${time(one.since)}${if (one.first) " · New author" else ""}")
            }
        }
        Text(one.about, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
        NoteField(note) { note = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { navigator.push(WorkPagesScreen("${one.title} · ${plain(one.number)}", one.id, one.pages, isAdmin = true)) }) { Text("Read it") }
            Button(
                onClick = { work.run("Done. Readers can see it now, and ${one.pen} gets an email.") { website.decideChapter(one.id, "open", "") } },
                enabled = !work.isBusy,
            ) { Text("Accept") }
            OutlinedButton(
                onClick = { if (note.isBlank()) work.tell(adminError("wrong")) else work.run("Done. ${one.pen} gets an email.") { website.decideChapter(one.id, "no", note) } },
                enabled = !work.isBusy,
            ) { Text("Decline") }
        }
    }
}

/** One manga with everything an admin can do about it. */
class AdminWorkScreen(private val id: Int) : Screen() {

    @Composable
    override fun Content() = AdminPage("Manga", { work(id) }) { one, work, website ->
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        var note by rememberSaveable(one.state) { mutableStateOf("") }
        val isOut = one.state == "out"
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(website, one.id, one.cover)
            Column {
                Written(one.title)
                Hint(facts(one))
                Hint(one.genres.joinToString())
            }
        }
        Text(one.about, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content))
        if (isOut) {
            Text("Removed. Message to the author: ${one.note.orEmpty()}", color = MaterialTheme.colorScheme.error)
            Button(onClick = { work.run("Readers can see it again.") { website.decideWork(id, "ok", "") } }, enabled = !work.isBusy) { Text("Give it back to readers") }
            Hint("30 days after it was removed it’s deleted for good.")
            if (one.isSuper) {
                DestroyButton("“${one.title}”", work.isBusy) {
                    work.runSaying({ _: Unit ->
                        context.toast("It’s gone for good.")
                        navigator.pop()
                        null
                    }, isLast = true) { website.destroyWork("series", id) }
                }
            }
        } else {
            NoteField(note) { note = it }
            OutlinedButton(
                onClick = {
                    if (note.isBlank()) work.tell(adminError("wrong")) else work.run("Readers can’t see it any more, and ${one.pen} gets an email.") { website.decideWork(id, "out", note) }
                },
                enabled = !work.isBusy,
            ) { Text("Remove this manga", color = MaterialTheme.colorScheme.error) }
            Hint("It disappears at once. You can give it back within 30 days.")
        }
        Tick("Only for adults (18+)", one.adult, enabled = !work.isBusy) { isAdult ->
            work.run(if (isAdult) "It’s marked as 18+." else "The 18+ label is gone.") { website.labelWork(id, isAdult) }
        }
        Title("Chapters")
        one.chapters.forEach { chapter -> key(chapter.id) { ChapterCard(one, chapter, work, website) } }
    }
}

@Composable
private fun ChapterCard(one: DeskWork, chapter: DeskWork.Chapter, work: PageWork<DeskWork>, website: AdminWebsite) {
    val navigator = LocalNavigator.currentOrThrow
    var isTaking by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    Panel {
        Written(named(chapter.number, chapter.name))
        Text(WORK_STATES[chapter.state].orEmpty(), style = MaterialTheme.typography.labelLarge, color = if (chapter.state == "no") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Hint("${counted(chapter.pages, "page", "pages")} · ${size(chapter.size)} · ${counted(chapter.reads, "reader", "readers")}")
        chapter.note?.let { Hint("Message to the author: $it") }
        if (isTaking) NoteField(note) { note = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { navigator.push(WorkPagesScreen("${one.title} · ${plain(chapter.number)}", chapter.id, chapter.pages, isAdmin = true)) }) { Text("Read it") }
            if (chapter.state != "open") {
                Button(onClick = { work.run("Done. Readers can see it now.") { website.decideChapter(chapter.id, "open", "") } }, enabled = !work.isBusy) { Text("Accept") }
            }
            if (chapter.state != "no") {
                OutlinedButton(
                    onClick = {
                        when {
                            !isTaking -> isTaking = true
                            note.isBlank() -> work.tell(adminError("wrong"))
                            else -> work.run("Done. ${one.pen} gets an email.") { website.decideChapter(chapter.id, "no", note) }
                        }
                    },
                    enabled = !work.isBusy,
                ) { Text("Take it away") }
            }
        }
    }
}
