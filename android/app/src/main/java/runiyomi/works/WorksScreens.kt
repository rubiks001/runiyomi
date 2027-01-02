package runiyomi.works

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.util.Screen
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Close
import runiyomi.account.dayOf
import runiyomi.account.websiteLanguage
import runiyomi.brand.CubeAnimation
import runiyomi.brand.CubeScene
import runiyomi.desk.Choice
import runiyomi.desk.Hint
import runiyomi.desk.Panel
import runiyomi.desk.Sure
import runiyomi.desk.Tick
import runiyomi.desk.Title
import runiyomi.originals.languageName
import runiyomi.originals.plain
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

private val STATUSES = listOf("ongoing" to MR.strings.works_ongoing, "complete" to MR.strings.works_complete, "paused" to MR.strings.works_paused)
private val DIRECTIONS = listOf("rtl" to MR.strings.works_rtl, "ltr" to MR.strings.works_ltr, "strip" to MR.strings.works_strip)
private val STATES = mapOf("up" to MR.strings.works_state_up, "waiting" to MR.strings.works_state_waiting, "open" to MR.strings.works_state_open, "no" to MR.strings.works_state_no)

@Composable
private fun List<Pair<String, StringResource>>.named() = map { (id, text) -> id to stringResource(text) }

@Composable
private fun facts(one: Work) = listOfNotNull(languageName(one.lang), STATUSES.find { it.first == one.status }?.let { stringResource(it.second) }, "18+".takeIf { one.adult }).joinToString(" · ")

private val WorkChapter.title
    @Composable get() = listOfNotNull(stringResource(MR.strings.display_mode_chapter, plain(number)), name?.ifEmpty { null }).joinToString(": ")

/** What someone typed as the number of a chapter, in the digits of any language. */
fun numberOf(text: String): Double? = text.trim().replace(',', '.').map { if (it.isDigit()) '0' + Character.getNumericValue(it) else it }.joinToString("")
    .takeIf { Regex("""\d{1,5}(\.\d{1,2})?""").matches(it) }?.toDouble()

@Composable
private fun MyCover(one: Work, viewModel: WorksViewModel, modifier: Modifier = Modifier) =
    PrivateCover(one.cover?.takeIf { one.hasCover }?.let { "cover ${one.id} $it" }, modifier) { viewModel.website.cover(one.id) }

/** All manga of an author, for the page that they sign in on. */
@Composable
internal fun ColumnScope.MyManga(works: Works, viewModel: WorksViewModel, navigator: Navigator) {
    Title(stringResource(MR.strings.works_title))
    if (!works.open) Hint(stringResource(MR.strings.works_closed))
    if (works.series.isEmpty()) Hint(stringResource(MR.strings.works_none))
    works.series.forEach { one ->
        Row(
            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { navigator.push(WorkScreen(one.id)) }.padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MyCover(one, viewModel, Modifier.width(64.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(one.title, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
                Hint(facts(one))
                Hint("${stringResource(MR.strings.works_chapters)}: ${one.chapters.size} · ${stringResource(MR.strings.works_readers, one.chapters.sumOf { it.reads }.toString())}")
                if (one.isOut) State("no")
            }
        }
    }
    if (works.open) {
        Button(onClick = { navigator.push(EditWorkScreen(null)) }, modifier = Modifier.fillMaxWidth()) {
            Icon(MaterialSymbols.Rounded.Add, contentDescription = null)
            Text(stringResource(MR.strings.works_new), Modifier.padding(start = 8.dp))
        }
    }
    LinearProgressIndicator(progress = { (works.used.toFloat() / works.most).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    Hint(stringResource(MR.strings.works_used, size(works.used), size(works.most)))
    if (works.gone.isNotEmpty()) Bin(works.gone, viewModel)
}

/** What was deleted, for as long as it can come back. */
@Composable
private fun ColumnScope.Bin(gone: List<Deleted>, viewModel: WorksViewModel) {
    val isBusy = viewModel.state.collectAsState().value.isBusy
    Title(stringResource(MR.strings.works_bin))
    Hint(stringResource(MR.strings.works_bin_hint))
    gone.forEach { one ->
        Panel {
            val chapter = one.number?.let { WorkChapter(one.id, it, one.name, state = "").title }
            Text(listOfNotNull(one.title, chapter).joinToString(" · "), style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
            Hint(stringResource(MR.strings.works_bin_until, dayOf(one.until)))
            OutlinedButton(onClick = { viewModel.run(Said(MR.strings.works_bin_done)) { viewModel.website.bringBack(one) } }, enabled = !isBusy) { Text(stringResource(MR.strings.works_bin_back)) }
        }
    }
}

@Composable
private fun State(state: String) {
    Text(
        text = stringResource(STATES[state] ?: return),
        style = MaterialTheme.typography.labelLarge,
        color = when (state) {
            "open" -> MaterialTheme.colorScheme.primary
            "no" -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

/** One manga: its chapters, and everything that can be done with it. */
class WorkScreen(private val id: Int) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<WorksViewModel>()
        val all by viewModel.all.collectAsState()
        val one = all?.series?.find { it.id == id }
        val draft by viewModel.sender.draft(id).collectAsState()
        val isBusy = viewModel.state.collectAsState().value.isBusy
        var isDeleting by rememberSaveable { mutableStateOf(false) }
        var deleting by rememberSaveable { mutableStateOf<Int?>(null) }
        var changing by rememberSaveable { mutableStateOf<Int?>(null) }

        WorksPage(one?.title.orEmpty(), viewModel) { works ->
            if (one == null) return@WorksPage
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MyCover(one, viewModel, Modifier.width(96.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Hint(facts(one))
                    if (works.open && !one.isOut) OutlinedButton(onClick = { navigator.push(EditWorkScreen(id)) }) { Text(stringResource(MR.strings.works_edit)) }
                }
            }
            if (one.isOut) {
                Text(stringResource(MR.strings.works_out), color = MaterialTheme.colorScheme.error)
                one.note?.let { AdminNote(it) }
            }
            Title(stringResource(MR.strings.works_chapters))
            if (one.chapters.isEmpty()) Hint("${stringResource(MR.strings.works_no_chapters)} ${stringResource(MR.strings.works_first)}")
            draft.doing?.takeIf { it.isSending }?.let { Progress(it) }
            if (works.open && !one.isOut) {
                Button(onClick = { navigator.push(SendChapterScreen(id)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.works_add)) }
            }
            one.chapters.forEach { chapter ->
                val title = chapter.title
                Panel {
                    Text(title, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content))
                    State(chapter.state)
                    val read = chapter.opened?.let { stringResource(MR.strings.works_readers, chapter.reads.toString()) }
                    Hint(listOfNotNull(stringResource(MR.strings.works_pages, chapter.pages.toString()), size(chapter.size), read).joinToString(" · "))
                    chapter.note?.let { AdminNote(it) }
                    FlowRow {
                        if (chapter.state != "up") {
                            TextButton(onClick = { navigator.push(WorkPagesScreen("${one.title} · $title", chapter.id, chapter.pages, isAdmin = false)) }) { Text(stringResource(MR.strings.works_view)) }
                            if (works.open) TextButton(onClick = { changing = chapter.id }, enabled = !isBusy) { Text(stringResource(MR.strings.works_change)) }
                        }
                        // What is being sent right now is stopped where it's sent
                        if (chapter.state != "up" || draft.doing == null) {
                            TextButton(onClick = { deleting = chapter.id }, enabled = !isBusy) { Text(stringResource(MR.strings.works_delete), color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            TextButton(onClick = { isDeleting = true }, enabled = !isBusy && draft.doing == null) {
                Text("${stringResource(MR.strings.works_delete)}: ${one.title}", color = MaterialTheme.colorScheme.error)
            }

            val cancel = stringResource(MR.strings.works_cancel)
            val delete = stringResource(MR.strings.works_delete)
            val context = LocalContext.current
            if (isDeleting) {
                Sure(one.title, stringResource(MR.strings.works_sure_series, one.title), delete, onClose = { isDeleting = false }, cancel) {
                    viewModel.run(then = navigator::pop) { viewModel.website.removeSeries(id) }
                }
            }
            one.chapters.find { it.id == deleting }?.let { chapter ->
                val sure = if (chapter.state == "up") MR.strings.works_sure_up else MR.strings.works_sure_chapter
                Sure(chapter.title, stringResource(sure, plain(chapter.number)), delete, onClose = { deleting = null }, cancel) {
                    viewModel.runSaying {
                        viewModel.website.removeChapter(chapter.id)?.let { Said(MR.strings.works_deleted, listOf(dayOf(context, it))) } ?: Said(MR.strings.works_deleted_now)
                    }
                }
            }
            one.chapters.find { it.id == changing }?.let { chapter ->
                ChangeChapter(chapter, onClose = { changing = null }) { number, name ->
                    viewModel.run(Said(MR.strings.works_saved)) { viewModel.website.rename(chapter.id, number, name) }
                }
            }
        }
    }
}

@Composable
private fun ChangeChapter(chapter: WorkChapter, onClose: () -> Unit, onSave: (Double, String) -> Unit) {
    var number by rememberSaveable { mutableStateOf(plain(chapter.number)) }
    var name by rememberSaveable { mutableStateOf(chapter.name.orEmpty()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(MR.strings.works_change)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(number) { number = it }
                WordsField(name, MR.strings.works_chapter_name, 80) { name = it }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    numberOf(number)?.let { onSave(it, name) }
                    onClose()
                },
                enabled = numberOf(number) != null,
            ) { Text(stringResource(MR.strings.works_save)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(MR.strings.works_cancel)) } },
    )
}

@Composable
private fun NumberField(value: String, enabled: Boolean = true, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(8)) },
        label = { Text(stringResource(MR.strings.works_number)) },
        enabled = enabled,
        isError = value.isNotEmpty() && numberOf(value) == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun WordsField(value: String, label: StringResource, most: Int, lines: Int = 1, enabled: Boolean = true, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(most)) },
        // What someone writes can run the other way than their app
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
        label = { Text(stringResource(label)) },
        enabled = enabled,
        singleLine = lines == 1,
        minLines = lines,
        maxLines = if (lines == 1) 1 else 12,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** What a manga is about: a new one without an [id], or one that is there. */
class EditWorkScreen(private val id: Int?) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<WorksViewModel>()
        val isBusy = viewModel.state.collectAsState().value.isBusy
        // A new one is there as soon as the website has it, also if its cover got lost on the way
        var known by rememberSaveable { mutableStateOf(id) }

        WorksPage(stringResource(if (id == null) MR.strings.works_new else MR.strings.works_edit), viewModel) { works ->
            val old = remember { works.series.find { it.id == known } }
            var title by rememberSaveable { mutableStateOf(old?.title.orEmpty()) }
            var about by rememberSaveable { mutableStateOf(old?.about.orEmpty()) }
            var lang by rememberSaveable { mutableStateOf(old?.lang ?: websiteLanguage().takeIf { it in works.langs } ?: "en") }
            var status by rememberSaveable { mutableStateOf(old?.status ?: "ongoing") }
            var direction by rememberSaveable { mutableStateOf(old?.direction ?: "rtl") }
            var genres by rememberSaveable { mutableStateOf(old?.genres.orEmpty()) }
            var isAdult by rememberSaveable { mutableStateOf(old?.adult ?: false) }
            var usesAi by rememberSaveable { mutableStateOf(old?.ai ?: false) }
            var cover by rememberSaveable { mutableStateOf<Uri?>(null) }
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) cover = it }

            WordsField(title, MR.strings.works_name, 100, enabled = !isBusy) { title = it }
            WordsField(about, MR.strings.works_about, 2000, lines = 4, enabled = !isBusy) { about = it }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val shape = Modifier.width(96.dp)
                val now = works.series.find { it.id == known }
                when {
                    cover != null -> AsyncImage(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = shape.aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small))
                    now != null -> MyCover(now, viewModel, shape)
                    else -> PrivateCover(null, shape) { ByteArray(0) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !isBusy) {
                        Text(stringResource(if (now?.hasCover == true || cover != null) MR.strings.works_cover_change else MR.strings.works_cover))
                    }
                    Hint(stringResource(MR.strings.works_cover_hint))
                }
            }
            val languages = remember(works.langs) { works.langs.map { it to languageName(it) }.sortedBy { it.second } }
            Choice(stringResource(MR.strings.works_language), languages, lang, Modifier.fillMaxWidth(), enabled = !isBusy) { lang = it }
            Choice(stringResource(MR.strings.works_status), STATUSES.named(), status, Modifier.fillMaxWidth(), enabled = !isBusy) { status = it }
            Choice(stringResource(MR.strings.works_direction), DIRECTIONS.named(), direction, Modifier.fillMaxWidth(), enabled = !isBusy) { direction = it }
            Title(stringResource(MR.strings.works_genres))
            Hint(stringResource(MR.strings.works_genres_hint))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                works.genres.forEach { (genre, name) ->
                    val isChosen = genre in genres
                    FilterChip(
                        selected = isChosen,
                        onClick = { genres = if (isChosen) genres - genre else genres + genre },
                        enabled = !isBusy && (isChosen || genres.size < MOST_GENRES),
                        label = { Text(name) },
                    )
                }
            }
            if (works.adult || old?.adult == true) {
                Tick(stringResource(MR.strings.works_adult), isAdult, enabled = !isBusy && old?.adult != true) { isAdult = it }
                Hint(stringResource(MR.strings.works_adult_hint))
            }
            Tick(stringResource(MR.strings.works_ai), usesAi, enabled = !isBusy) { usesAi = it }
            Button(
                onClick = {
                    val isNew = id == null
                    viewModel.save(WorkDetails(title, about, lang, genres, status, direction, isAdult, usesAi, known), cover, onMade = { known = it }) {
                        // The next thing to do is its first chapter
                        if (isNew) navigator.replace(WorkScreen(known!!)) else navigator.pop()
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (known == null) MR.strings.works_create else MR.strings.works_save)) }
        }
    }

    private companion object {
        const val MOST_GENRES = 6
    }
}

@Composable
private fun Progress(doing: Draft.Doing) {
    val n = (doing.n + 1).coerceAtMost(doing.all.coerceAtLeast(1)).toString()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (doing.all == 0) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            return@Column
        }
        Text(stringResource(if (doing.isSending) MR.strings.works_sending else MR.strings.works_preparing, n, doing.all.toString()))
        LinearProgressIndicator(progress = { doing.n.toFloat() / doing.all }, modifier = Modifier.fillMaxWidth())
    }
}

/** A new chapter: choosing its pages, looking them over, and sending it. That goes on when the author leaves. */
class SendChapterScreen(private val series: Int) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = metroViewModel<WorksViewModel>()
        val sender = viewModel.sender
        val draft by sender.draft(series).collectAsState()
        val all by viewModel.all.collectAsState()
        val one = all?.series?.find { it.id == series }
        var number by rememberSaveable(one == null) { mutableStateOf(one?.next?.toString().orEmpty()) }
        var name by rememberSaveable { mutableStateOf("") }
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty() && one != null) sender.choose(one, it) }
        val isBusy = draft.doing != null
        LaunchedEffect(draft.problem) { if (draft.problem?.reason == "signed-out") viewModel.preferences.token.delete() }

        draft.sent?.let { (at, state) ->
            WorksPage(one?.title.orEmpty(), viewModel) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CubeAnimation(CubeScene.DONE, Modifier.height(120.dp), runs = 2)
                    Text(
                        stringResource(if (state == "open") MR.strings.works_sent_open else MR.strings.works_sent_waiting, plain(at)),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = {
                            sender.seen(series)
                            navigator.pop()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(MR.strings.action_ok)) }
                }
            }
            return
        }

        WorksPage(
            title = stringResource(MR.strings.works_add),
            viewModel = viewModel,
            bottom = {
                if (one == null) return@WorksPage
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val doing = draft.doing
                        draft.problem?.let { Text(it.said().text(), color = MaterialTheme.colorScheme.error) }
                        when {
                            doing != null -> {
                                Progress(doing)
                                OutlinedButton(onClick = { sender.stop(series) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.works_cancel)) }
                            }
                            else -> {
                                if (draft.pages.isNotEmpty()) Hint("${stringResource(MR.strings.works_pages, draft.pages.size.toString())} · ${size(draft.size)}")
                                Button(onClick = { sender.send(one, numberOf(number), name.trim()) }, enabled = draft.pages.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                                    Text(stringResource(if (draft.isBegun) MR.strings.works_retry else MR.strings.works_send))
                                }
                            }
                        }
                    }
                }
            },
            whole = { _, modifier ->
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(96.dp),
                    modifier = modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            NumberField(number, enabled = !isBusy) { number = it }
                            WordsField(name, MR.strings.works_chapter_name, 80, enabled = !isBusy) { name = it }
                            OutlinedButton(onClick = { pick.launch(FILES) }, enabled = !isBusy && one != null, modifier = Modifier.fillMaxWidth()) { Text(stringResource(MR.strings.works_choose)) }
                            Hint(stringResource(MR.strings.works_files_hint))
                        }
                    }
                    itemsIndexed(draft.pages, key = { _, page -> page.name }) { at, page ->
                        Box {
                            AsyncImage(
                                model = page,
                                contentDescription = "${at + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(MaterialTheme.shapes.small),
                            )
                            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), shape = MaterialTheme.shapes.small, modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)) {
                                Text("${at + 1}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                            if (!isBusy && one != null) {
                                FilledTonalIconButton(onClick = { sender.remove(one, page) }, modifier = Modifier.align(Alignment.TopEnd)) {
                                    Icon(MaterialSymbols.Rounded.Close, contentDescription = "${stringResource(MR.strings.works_delete)}: ${at + 1}")
                                }
                            }
                        }
                    }
                }
            },
        )
    }

    private companion object {
        /** CBZ files have no type of their own on most phones. */
        val FILES = arrayOf("image/*", "application/*")
    }
}
