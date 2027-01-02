package runiyomi.desk

import android.content.Context
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.util.system.WebViewUtil
import eu.kanade.tachiyomi.util.system.toast
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import mihon.app.di.appGraph
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import runiyomi.account.AccountRefusal
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.util.collectAsState

// What every page for admins is made of.

/**
 * One page: what it shows, and one thing at a time that it does. There is always a word about what went wrong.
 * It stays while another page is on top, so that coming back is to the same place.
 */
internal class PageWork<T>(private val load: suspend () -> T, private val onSignedOut: () -> Unit) : ViewModel() {
    var data by mutableStateOf<T?>(null)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    val notices = SnackbarHostState()

    fun reload() = run {}

    /** Does [work], and shows how everything is after it. */
    fun run(said: String? = null, work: suspend () -> Unit) = runSaying({ said }) { work() }

    /**
     * @param said what to say about what [work] came to.
     * @param isLast whether what the page is about is gone after it, so that there is nothing to load again.
     */
    fun <R> runSaying(said: (R) -> String?, isLast: Boolean = false, work: suspend () -> R) {
        if (isBusy) return
        isBusy = true
        viewModelScope.launch {
            val wrong = attempt {
                val result = work()
                if (!isLast) data = load()
                said(result)?.let(::tell)
            }
            // What is on the screen is old then
            if (wrong in setOf("changed", "right", "terms")) attempt { data = load() }
            error = wrong?.let(::adminError)
            if (data != null) error?.let(::tell)
            isBusy = false
        }
    }

    /** @return why it didn't work, or null. */
    private suspend fun attempt(block: suspend () -> Unit): String? {
        try {
            block()
        } catch (e: AccountRefusal) {
            if (e.reason == DeskViewModel.SIGNED_OUT) onSignedOut()
            return e.reason
        } catch (_: IOException) {
            return "offline"
        } catch (_: SerializationException) {
            return "broken"
        }
        return null
    }

    fun tell(text: String) {
        viewModelScope.launch {
            notices.currentSnackbarData?.dismiss()
            notices.showSnackbar(text)
        }
    }
}

@Composable
internal fun <T> AdminPage(title: String, load: suspend AdminWebsite.() -> T, content: @Composable ColumnScope.(T, PageWork<T>, AdminWebsite) -> Unit) {
    val context = LocalContext.current
    val navigator = LocalNavigator.currentOrThrow
    val website = remember { context.appGraph.adminWebsite }
    val preferences = remember { context.appGraph.adminPreferences }
    val work = viewModel { PageWork(load = { website.load() }, onSignedOut = { preferences.token.delete() }) }
    val token by preferences.token.collectAsState()
    LaunchedEffect(Unit) { work.reload() }
    LaunchedEffect(token) { if (token.isEmpty()) navigator.popUntil { it is AdminScreen } }
    Scaffold(
        topBar = { AppBar(title = title, navigateUp = navigator::pop, scrollBehavior = it) },
        snackbarHost = { SnackbarHost(work.notices) },
    ) { contentPadding ->
        Column(
            modifier = Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val data = work.data
            // Keeps its place, so that nothing jumps
            if (work.isBusy && data != null) LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp)) else Box(Modifier.height(4.dp))
            Column(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    data != null -> content(data, work, website)
                    work.error != null -> {
                        Text(work.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = work::reload, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                    }
                    else -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(32.dp))
                }
            }
        }
    }
}

@Composable
internal fun Title(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(top = 12.dp).semantics { heading() })
}

@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** A card with things below each other. */
@Composable
internal fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

internal data class TileText(val number: String, val label: String, val more: String? = null, val onClick: (() -> Unit)? = null)

/** Two beside each other. */
@Composable
internal fun Tiles(tiles: List<TileText>) {
    tiles.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { tile ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .then(tile.onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(tile.label, style = MaterialTheme.typography.bodyMedium)
                    Text(tile.number, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    tile.more?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
    }
}

/** @param options pairs of a value and its name. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Choice(label: String, options: List<Pair<String, String>>, value: String, modifier: Modifier = Modifier, enabled: Boolean = true, onChange: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = isOpen, onExpandedChange = { isOpen = enabled && it }, modifier = modifier) {
        OutlinedTextField(
            value = options.find { it.first == value }?.second ?: value,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(isOpen) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled),
        )
        ExposedDropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        isOpen = false
                        if (id != value) onChange(id)
                    },
                )
            }
        }
    }
}

/** @param value as 2027-01-31, or empty where [canClear] says that no day is fine too. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DayField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    first: String = "",
    enabled: Boolean = true,
    canClear: Boolean = false,
    onChange: (String) -> Unit,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = if (value.isEmpty()) "Any day" else date(value),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            modifier = Modifier.fillMaxWidth(),
        )
        // The field itself would only take the cursor
        Box(Modifier.matchParentSize().clickable(enabled = enabled, onClickLabel = label) { isOpen = true })
    }
    if (isOpen) {
        val day = { millis: Long -> Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString() }
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = value.ifEmpty { null }?.let { LocalDate.parse(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() },
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = first.isEmpty() || day(utcTimeMillis) >= first
            },
        )
        DatePickerDialog(
            onDismissRequest = { isOpen = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        isOpen = false
                        picker.selectedDateMillis?.let { onChange(day(it)) }
                    },
                ) { Text("OK") }
            },
            dismissButton = {
                if (canClear) {
                    TextButton(
                        onClick = {
                            isOpen = false
                            onChange("")
                        },
                    ) { Text("Any day") }
                }
                TextButton(onClick = { isOpen = false }) { Text("Cancel") }
            },
        ) { DatePicker(picker) }
    }
}

@Composable
internal fun Tick(text: String, value: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().toggleable(value = value, enabled = enabled, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = value, onCheckedChange = null, enabled = enabled)
        Text(text)
    }
}

/** Asks once more before something that can't be undone. */
@Composable
internal fun Sure(title: String, text: String, action: String, onClose: () -> Unit, cancel: String = "Cancel", onYes: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = {
                    onClose()
                    onYes()
                },
            ) { Text(action, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(cancel) } },
    )
}

// ---- Charts. One colour, as each of them shows one thing. ----

/** One column for each day or month. Touching one says how many it was. */
@Composable
internal fun Columns(title: String, steps: List<Pair<String, Int>>, what: String) {
    if (steps.isEmpty()) return
    var at by remember(steps) { mutableIntStateOf(-1) }
    var isTable by remember { mutableStateOf(false) }
    val high = top(steps.maxOf { it.second })
    val sum = steps.sumOf { it.second }
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val bar = MaterialTheme.colorScheme.primary
    val aimed = MaterialTheme.colorScheme.surfaceContainerHighest
    val line = MaterialTheme.colorScheme.outlineVariant
    Panel {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        Hint(if (at in steps.indices) "${stepName(steps[at].first)}: ${number(steps[at].second)}" else "${number(sum)} in all. Touch a column for more.")
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(180.dp)
                .semantics { contentDescription = "$title: ${number(sum)} $what, ${stepName(steps.first().first)} to ${stepName(steps.last().first)}" }
                .pointerInput(steps) {
                    val left = 36.dp.toPx()
                    val find = { place: Offset -> at = ((place.x - left) / ((size.width - left) / steps.size)).toInt().takeIf { it in steps.indices && place.x >= left } ?: -1 }
                    detectTapGestures { find(it) }
                }
                .pointerInput(steps) {
                    val left = 36.dp.toPx()
                    detectHorizontalDragGestures { change, _ ->
                        at = ((change.position.x - left) / ((size.width - left) / steps.size)).toInt().coerceIn(steps.indices)
                    }
                },
        ) {
            val left = 36.dp.toPx()
            val above = 8.dp.toPx()
            val low = size.height - 22.dp.toPx()
            val each = (size.width - left) / steps.size
            val gap = minOf(6.dp.toPx(), maxOf(1.5.dp.toPx(), each / 4))
            val wide = minOf(24.dp.toPx(), each - gap).coerceAtLeast(1f)
            val y = { n: Int -> low - (low - above) * n / high }
            if (at in steps.indices) drawRect(aimed, Offset(left + at * each, above), Size(each, low - above))
            listOf(0, high / 2, high).forEach { n ->
                drawLine(line, Offset(left, y(n)), Offset(size.width, y(n)), 1.dp.toPx())
                val text = measurer.measure(number(n), small)
                drawText(text, topLeft = Offset(left - 6.dp.toPx() - text.size.width, y(n) - text.size.height / 2f))
            }
            steps.forEachIndexed { i, (_, n) ->
                if (n == 0) return@forEachIndexed
                val x = left + i * each + (each - wide) / 2
                val round = CornerRadius(minOf(4.dp.toPx(), wide / 2, low - y(n)))
                drawPath(Path().apply { addRoundRect(RoundRect(x, y(n), x + wide, low, topLeftCornerRadius = round, topRightCornerRadius = round)) }, bar)
            }
            // As many names as fit beside each other
            var free = left
            steps.forEachIndexed { i, (day, _) ->
                val text = measurer.measure(stepName(day, isShort = true), small)
                val x = (left + i * each + each / 2 - text.size.width / 2).coerceAtLeast(left)
                if (x < free || x + text.size.width > size.width) return@forEachIndexed
                drawText(text, topLeft = Offset(x, low + 6.dp.toPx()))
                free = x + text.size.width + 12.dp.toPx()
            }
        }
        TextButton(onClick = { isTable = !isTable }) { Text(if (isTable) "Hide the table" else "Show as a table") }
        if (isTable) {
            // The newest first, without the empty ones in front
            steps.asReversed().forEach { (day, n) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stepName(day), style = MaterialTheme.typography.bodyMedium)
                    Text(number(n), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** @param share how long the bar is, from 0 to 1. */
internal data class Bar(val label: String, val share: Double, val text: String, val isFull: Boolean = false)

@Composable
internal fun Bars(title: String, rows: List<Bar>, note: String? = null) {
    Panel {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        rows.forEach { BarRow(it) }
        if (note != null) Hint(note)
    }
}

@Composable
internal fun BarRow(row: Bar) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(row.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(row.text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        Box(Modifier.fillMaxWidth().height(10.dp).clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(
                Modifier
                    .fillMaxWidth(row.share.coerceIn(0.0, 1.0).toFloat())
                    .fillMaxHeight()
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(if (row.isFull) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/** How many of each, compared with the largest. */
internal fun counts(rows: List<Pair<String, Int>>): List<Bar> = rows.maxOfOrNull { it.second }.let { most -> rows.map { (label, n) -> Bar(label, n.toDouble() / maxOf(1, most ?: 1), number(n)) } }

// ---- Reports to keep ----

/** @param chart columns over time, where there are any. */
internal class ReportPart(val title: String, val rows: List<Bar> = emptyList(), val hasBars: Boolean = true, val chart: List<Pair<String, Int>> = emptyList(), val note: String? = null)

internal fun reportHtml(title: String, about: String, parts: List<ReportPart>): String {
    fun safe(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    val body = parts.joinToString("") { part ->
        val chart = part.chart.takeIf { it.isNotEmpty() }?.let { steps ->
            val high = top(steps.maxOf { it.second })
            val each = 640.0 / steps.size
            val columns = steps.mapIndexed { i, (_, n) -> """<rect x="${40 + i * each + each * 0.15}" y="${10 + 120.0 * (high - n) / high}" width="${each * 0.7}" height="${120.0 * n / high}" fill="#7c3aed"/>""" }.joinToString("")
            """<svg viewBox="0 0 680 150"><path d="M40 10H680M40 70H680M40 130H680" stroke="#ddd"/><text x="34" y="14">$high</text><text x="34" y="74">${high / 2}</text><text x="34" y="134">0</text>$columns<text x="40" y="147" class="s">${stepName(steps.first().first)}</text><text x="680" y="147">${stepName(steps.last().first)}</text></svg>"""
        }.orEmpty()
        val rows = part.rows.joinToString("") { 
            val bar = if (part.hasBars) """<td class="b"><i style="width:${(it.share.coerceIn(0.0, 1.0) * 100).toInt()}%"></i></td>""" else ""
            """<tr><td>${safe(it.label)}</td>$bar<td class="n">${safe(it.text)}</td></tr>"""
        }
        "<section><h2>${safe(part.title)}</h2>$chart<table>$rows</table>${part.note?.let { "<p>${safe(it)}</p>" }.orEmpty()}</section>"
    }
    return """<!doctype html><meta charset="utf-8"><style>body{font:12px sans-serif;color:#1d1b20;-webkit-print-color-adjust:exact}h1{font-size:20px;margin:0}h2{font-size:14px;margin:18px 0 6px}section{break-inside:avoid}
p,header span{color:#555;margin:4px 0;display:block}table{width:100%;border-collapse:collapse}td{padding:3px 0;vertical-align:top}.b{width:40%;padding:5px 12px}.b i{display:block;height:8px;border-radius:2px;background:#7c3aed}.n{text-align:right;white-space:nowrap}
svg{width:100%}text{font-size:10px;fill:#555;text-anchor:end}text.s{text-anchor:start}</style><header><h1>Runiyomi: ${safe(title)}</h1><span>${safe(about)}</span><span>Made on ${time(System.currentTimeMillis())}</span></header>$body"""
}

/** Android's own window opens, where someone can choose a printer or "Save as PDF". */
internal fun print(context: Context, name: String, html: String) {
    if (!WebViewUtil.supportsWebView(context)) {
        context.toast("This phone can’t make a PDF, as its WebView is missing.")
        return
    }
    val page = WebView(context)
    printing = page
    page.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            (context.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(name, view.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
            printing = null
        }
    }
    page.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
}

/** Until it's drawn, nothing else holds it. */
private var printing: WebView? = null

/** @return what saves a table, after asking where. */
@Composable
internal fun rememberTableSaver(): (name: String, text: String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var waiting by remember { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { place: Uri? ->
        if (place == null) return@rememberLauncherForActivityResult
        scope.launch {
            val isSaved = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(place, "wt")!!.use { it.write(waiting.toByteArray()) }
                    true
                } catch (_: IOException) {
                    false
                }
            }
            context.toast(if (isSaved) "The table is saved." else "The table couldn’t be saved.")
        }
    }
    return { name, text ->
        waiting = text
        launcher.launch("$name.csv")
    }
}

/** A card that is closed, with an arrow to open it. */
@Composable
internal fun Folded(title: String, onClick: () -> Unit) {
    Card(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content), modifier = Modifier.weight(1f))
            Icon(MaterialSymbols.Rounded.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun Exports(title: String, onPdf: () -> Unit, tables: List<Pair<String, () -> Unit>>) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Column {
        TextButton(onClick = { isOpen = !isOpen }) { Text(title) }
        if (isOpen) {
            TextButton(onClick = onPdf) { Text("Everything as PDF") }
            tables.forEach { (name, save) -> TextButton(onClick = save) { Text(name) } }
        }
    }
}
