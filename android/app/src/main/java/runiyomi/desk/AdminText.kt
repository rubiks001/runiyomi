package runiyomi.desk

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// What the pages for admins say. They are in English only, like the ones on the website, as admins work together.

internal fun LocalDate.said(pattern: String): String = format(DateTimeFormatter.ofPattern(pattern, ADMIN_LOCALE))

/** @param day as 2027-01-31. */
internal fun date(day: String): String = runCatching { LocalDate.parse(day) }.getOrNull()?.said("d MMM yyyy") ?: day

internal fun time(at: Long): String = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", ADMIN_LOCALE))

internal fun languageName(code: String?): String = if (code == null) "Another one" else Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)

internal fun countryName(code: String?): String = if (code == null) "Not known" else Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH)

internal fun counted(n: Int, one: String, many: String) = "${number(n)} ${if (n == 1) one else many}"

/** Why the website said no. */
internal fun adminError(reason: String): String = when (reason) {
    "email" -> "That doesn’t look like an email address."
    "changed" -> "This was changed in the meantime. Here is how it is now."
    "wrong" -> "Please write a message to the author first."
    "quick" -> "Too many tries. Wait a minute."
    "place" -> "Too many tries today."
    "there" -> "This address is an admin already."
    "most" -> "There is no room for more admins. Remove one first."
    "super" -> "You can’t do that."
    "right" -> "You can’t do this any more."
    "terms" -> "The terms have just changed. Go back to read them."
    "survey" -> "Write the question in English, and two to six answers."
    "dates" -> "Please check the days. The last one can’t be before the first, and a survey can’t start in the past or take longer than a year."
    "begun" -> "This survey has started, so its question can’t change any more."
    "open" -> "End the survey first."
    "message" -> "Write a title and a text in English."
    "messages" -> "There is no room for another message. At most five can be open or coming, and 50 in all. Stop or remove one first."
    "message-open" -> "Stop the message first."
    "link" -> "This link doesn’t work. It has to start with https://"
    "way-link" -> "This link doesn’t fit the service. Open your page there, and copy its address from the browser."
    "way-words" -> "Write your own words, at most 40 letters."
    "way-name" -> "Write the name of the website, at most 40 letters."
    "donation-note" -> "The message can have at most 300 letters."
    "surveys" -> "There are 50 surveys already. Remove an old one first."
    "name" -> "This name is too long."
    "problem" -> "This text is too long."
    "offline" -> "There’s no connection to the website."
    else -> "Something went wrong. Try again later."
}

// ---- Authors ----

internal val AUTHOR_GROUPS = listOf("asked" to "Waiting for you", "more" to "Waiting for an answer", "yes" to "Authors", "no" to "Declined", "out" to "Shut out")

/** What an admin can decide from each state. */
internal val DECISIONS = mapOf(
    "asked" to listOf("yes" to "Accept", "more" to "Ask something", "no" to "Decline"),
    "more" to listOf("yes" to "Accept", "no" to "Decline"),
    "yes" to listOf("out" to "Shut out"),
    "no" to listOf("yes" to "Accept after all"),
    "out" to listOf("yes" to "Let back in"),
)

// ---- Activity ----

/** What happened, in words. The name of an author or an address comes after it. Something newer than this app is shown as it is. */
internal val Entry.did: String
    get() = when (what) {
        "in" -> if (was == "google") "signed in with Google" else "signed in"
        "terms" -> "accepted the terms of"
        "survey-add" -> "made the survey"
        "survey-change" -> "changed the survey"
        "survey-end" -> "ended the survey early"
        "survey-remove" -> "removed the survey"
        "message-add" -> "sent the message"
        "message-end" -> "stopped the message"
        "message-remove" -> "removed the message"
        "event" -> "changed the yearly event"
        "setting" -> "changed the setting"
        "add" -> "added the admin"
        "remove" -> "removed the admin"
        "rights" -> "changed the privileges of"
        "work-yes" -> if (was == "no") "gave back" else "accepted"
        "work-no" -> if (was == "open") "took away" else "declined"
        "work-out" -> "removed the manga"
        "work-back" -> "gave back the manga"
        "work-adult" -> if (note == "yes") "marked as 18+" else "took the 18+ label off"
        "work-reports" -> "closed the reports about"
        "work-destroy" -> "deleted for good"
        "destroy" -> "deleted for good the account of"
        "more" -> "asked a question to"
        "no" -> "declined"
        "out" -> "shut out"
        "yes" -> when (was) {
            "out" -> "let back in"
            "no" -> "accepted after all"
            else -> "accepted"
        }
        else -> what
    }

private val DAY = Regex("""\d{4}-\d\d-\d\d""")

/** What was written about it, or how it was before and how it is now. */
internal val Entry.said: String?
    get() = when {
        what == "rights" -> "${Right.names(was)} → ${Right.names(note)}"
        note.isNullOrEmpty() || what == "work-adult" -> null
        what in setOf("yes", "more", "no", "out", "work-no", "work-out") -> "“$note”"
        what in setOf("event", "setting", "survey-change") && was != null -> "$was → $note"
        else -> note
    }?.replace(DAY) { date(it.value) }

internal val ACTIONS = listOf(
    "" to "Everything", "in" to "Signing in", "terms" to "Accepted terms", "yes" to "Accepted authors", "more" to "Questions to authors",
    "no" to "Declined authors", "out" to "Authors shut out", "add" to "Added admins", "remove" to "Removed admins", "rights" to "Changed privileges",
    "survey-add,survey-change,survey-end,survey-remove" to "Surveys", "message-add,message-end,message-remove" to "Messages",
    "work-yes,work-no" to "Chapters", "work-out,work-back" to "Manga removed or given back", "work-destroy,destroy" to "Deleted for good", "work-adult,work-reports" to "18+ labels and reports", "event" to "Yearly event", "setting" to "Settings",
)

// ---- Manga ----

internal val WORK_STATES = mapOf("open" to "Readers see it", "waiting" to "Waiting for you", "no" to "Not shown")
internal val WORK_ORDERS = listOf("updated" to "Last updated", "reads" to "Most read", "size" to "Largest", "title" to "Title")

internal fun reportReason(reason: String) = when (reason) {
    "copied" -> "Copied from someone else"
    "minors" -> "Minors shown sexually"
    "people" -> "Shows a real person"
    "label" -> "Should have an 18+ label"
    "hate" -> "Hate or threats"
    "other" -> "Something else"
    else -> reason
}

internal fun List<WorksDesk.Listed>.fitting(sought: String, order: String): List<WorksDesk.Listed> =
    filter { "${it.title} ${it.pen}".contains(sought.trim(), ignoreCase = true) }.sortedWith(
        when (order) {
            "reads" -> compareByDescending { it.reads }
            "size" -> compareByDescending { it.size }
            "title" -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            else -> compareByDescending { it.updated ?: 0 }
        },
    )

// ---- Schedule ----

internal fun YearlyEvent.says(today: LocalDate): String {
    if (!on) return "It’s turned off, so the app doesn’t show it."
    val (first, last) = LocalDate.parse(starts) to LocalDate.parse(ends)
    val away = { day: LocalDate -> ChronoUnit.DAYS.between(today, day).toInt() }
    val long = { day: LocalDate -> day.said("d MMMM yyyy") }
    return if (open) {
        "It’s open now, until ${long(last)}. ${counted(away(last) + 1, "day", "days")} left."
    } else {
        "It opens on ${long(first)}, in ${counted(away(first), "day", "days")}, and ends on ${long(last)}."
    }
}

// ---- Surveys ----

internal val SURVEY_LANGUAGES = listOf("ar", "de", "es", "fr", "id", "ja", "ko", "pt", "ru", "zh")

/** What is sent of what was typed, always in the same order: without languages that were left empty, and without answers where there are cubes. */
internal fun surveyWords(kind: String, typed: Map<String, Words>): Map<String, Words> = typed
    .mapValues { (_, one) -> Words(one.question.trim(), if (kind == Survey.CUBES) emptyList() else one.answers.map(String::trim).filter(String::isNotEmpty)) }
    .filter { (lang, one) -> lang == "en" || one.question.isNotEmpty() || one.answers.isNotEmpty() }
    .entries.sortedBy { SURVEY_LANGUAGES.indexOf(it.key) }.associate { it.toPair() }

/** @return the language that isn't right yet, or null. Each has as many answers as the English one. */
internal fun surveyProblem(kind: String, words: Map<String, Words>): String? = words.entries.firstOrNull { (_, one) ->
    one.question.isBlank() ||
        (kind == Survey.CHOICE && (one.answers.size !in 2..6 || one.answers.size != words["en"]?.answers?.size || one.answers.any { it.length > 80 }))
}?.key

// ---- Messages ----

/** What is sent of what was typed: without languages that were left empty. */
internal fun messageWords(typed: Map<String, MessageWords>): Map<String, MessageWords> = typed
    .mapValues { (_, one) -> MessageWords(one.title.trim(), one.text.trim()) }
    .filter { (lang, one) -> lang == "en" || one.title.isNotEmpty() || one.text.isNotEmpty() }
    .entries.sortedBy { SURVEY_LANGUAGES.indexOf(it.key) }.associate { it.toPair() }

/** @return the language that isn't right yet, or null. */
internal fun messageProblem(words: Map<String, MessageWords>): String? =
    if ("en" !in words) "en" else words.entries.firstOrNull { (_, one) -> one.title.isBlank() || one.text.isBlank() }?.key

internal fun Messages.Sent.state(today: String) = when {
    stopped != null -> "Stopped on ${date(Instant.ofEpochMilli(stopped).toString().take(10))}"
    ends < today -> "Over"
    open -> "The app shows it now"
    else -> "Not started yet"
}

internal fun Survey.state(today: String) = when {
    stopped != null -> "Ended early on ${date(Instant.ofEpochMilli(stopped).toString().take(10))}"
    ends < today -> "Ended"
    open -> "Open now"
    else -> "Not started yet"
}

// ---- Problems ----

/** What a problem can be about, as in site/problems.js. */
internal val PROBLEM_KINDS = mapOf(
    "reading" to "Reader", "library" to "Library", "sources" to "Extensions", "downloads" to "Downloads", "video" to "Videos", "translate" to "Translation",
    "account" to "Account", "looks" to "Layout", "idea" to "Idea or feedback", "other" to "Something else", "server" to "Website",
)

internal fun problemKind(kind: String) = PROBLEM_KINDS[kind] ?: kind

internal fun whySpam(why: String?) = when (why) {
    "links" -> "Put here by itself: it has several links."
    "noise" -> "Put here by itself: it doesn’t read like words."
    "again" -> "Put here by itself: this phone sent the same before."
    "sender" -> "Put here by itself: everything from this phone was spam so far."
    else -> "You put it here."
}

/** What is worth knowing at a glance: the version, the phone and the language. */
internal fun ProblemDesk.Problem.from(): String = listOfNotNull(
    about["version"],
    about["android"]?.let { "Android $it" },
    about["phone"],
    about["lang"]?.let { languageName(it) },
    about["layout"]?.let { layout -> "${layout.lowercase().replaceFirstChar(Char::uppercase)} layout" },
).joinToString(" · ")

/** What a crash can be, as in site/crashes.js. */
internal fun crashKind(what: String) = when (what) {
    "crash" -> "Crash"
    "freeze" -> "Freeze"
    "native" -> "Crash below the app"
    "memory" -> "Memory full"
    else -> what
}

private val CRASH_FACTS = mapOf(
    "version" to "Version", "code" to "Build", "android" to "Android", "phone" to "Phone", "chip" to "Chip", "lang" to "Language", "layout" to "Layout", "memory" to "Memory of the app",
    "ram" to "Free memory of the phone", "space" to "Free storage", "screen" to "Open page", "reading" to "In the reader", "up" to "Open for", "took" to "Frozen for", "thread" to "Thread",
)

/** What the phone said about itself, a line each. */
internal fun CrashReport.facts(): String = CRASH_FACTS.mapNotNull { (id, name) -> about[id]?.let { "$name: ${if (id == "lang") languageName(it) else it}" } }.joinToString("\n")

/** Everything about it, to paste somewhere. */
internal fun CrashReport.whole(crash: CrashDesk.One): String = listOf(
    "${crashKind(crash.what)}: ${crash.title}\n${counted(crash.n, "time", "times")}, versions ${crash.versions.joinToString()}",
    facts(),
    if (text.isEmpty()) "" else "They wrote: $text",
    log,
    if (steps.isEmpty()) "" else "Before that:\n$steps",
).filter { it.isNotEmpty() }.joinToString("\n\n")

/** @param sought words in what was written, or in what the phone says about itself. */
internal fun List<ProblemDesk.Problem>.sought(kind: String, sought: String) = filter { one ->
    (kind.isEmpty() || one.kind == kind) && sought.trim().split(" ").all { word -> listOf(one.text, one.from(), one.mail, one.note).any { it.contains(word, ignoreCase = true) } }
}
