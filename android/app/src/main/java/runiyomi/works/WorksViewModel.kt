package runiyomi.works

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import runiyomi.account.AccountRefusal
import runiyomi.account.AccountViewModel
import runiyomi.desk.AuthorPreferences
import runiyomi.desk.DeskViewModel
import tachiyomi.i18n.MR
import java.io.IOException

/** Something to tell an author, in their language. */
data class Said(val string: StringResource, val values: List<String> = emptyList())

/** Why something didn't work. */
fun WorkProblem.said(): Said = when (reason) {
    "picture" -> Said(MR.strings.works_e_picture, listOf(of))
    "large" -> Said(MR.strings.works_e_large)
    "pages" -> Said(MR.strings.works_e_pages)
    "room" -> Said(MR.strings.works_e_room)
    "full" -> Said(MR.strings.works_e_full)
    "there" -> Said(MR.strings.works_e_there)
    "cover" -> Said(MR.strings.works_e_cover)
    "most" -> Said(MR.strings.works_e_most)
    "chapters" -> Said(MR.strings.works_e_chapters)
    "wrong", "number" -> Said(MR.strings.works_e_wrong)
    "zip" -> Said(MR.strings.works_e_zip)
    "stopped" -> Said(MR.strings.works_e_stopped)
    "closed" -> Said(MR.strings.works_closed)
    "out" -> Said(MR.strings.works_out)
    "offline" -> Said(MR.strings.account_problem_offline_now)
    else -> Said(AccountViewModel.errorText(reason))
}

/** What every screen about an author's manga does: one thing at a time, with a word about how it went. */
@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class WorksViewModel(
    val website: WorksWebsite,
    private val works: MyWorks,
    private val maker: PageMaker,
    val sender: ChapterSender,
    val preferences: AuthorPreferences,
) : ViewModel() {

    data class State(val isBusy: Boolean = false, val said: Said? = null)

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    val all = works.all

    fun load() = run {}

    /** Does [work], and shows how everything is after it. @param then only when it went well. */
    fun run(said: Said? = null, then: () -> Unit = {}, work: suspend () -> Unit) = runSaying(then) {
        work()
        said
    }

    /** The same, for [work] that only knows afterwards what there is to say. */
    fun runSaying(then: () -> Unit = {}, work: suspend () -> Said?) {
        if (state.value.isBusy) return
        mutableState.value = State(isBusy = true)
        viewModelScope.launch {
            var said: Said? = null
            val problem = attempt {
                said = work()
                works.load()
            }
            // What is on the screen is old then
            if (problem?.reason in setOf("changed", "unknown", "out", "closed")) attempt { works.load() }
            mutableState.value = State(said = problem?.said() ?: said)
            if (problem == null) then()
        }
    }

    private suspend fun attempt(block: suspend () -> Unit): WorkProblem? {
        try {
            block()
        } catch (e: WorkProblem) {
            return e
        } catch (e: AccountRefusal) {
            if (e.reason == DeskViewModel.SIGNED_OUT) preferences.token.delete()
            return WorkProblem(e.reason)
        } catch (_: IOException) {
            return WorkProblem("offline")
        } catch (_: SerializationException) {
            return WorkProblem("broken")
        }
        return null
    }

    fun heard() = mutableState.update { it.copy(said = null) }

    /**
     * Adds a manga, or changes the one with the id in [details].
     *
     * @param onMade gets the id of a new one. From then on it's there, also when its cover doesn't arrive.
     */
    fun save(details: WorkDetails, cover: Uri?, onMade: (Int) -> Unit, then: () -> Unit) = run(MR.strings.works_saved.let(::Said).takeIf { details.id != null }, then) {
        if (details.title.isBlank() || details.about.isBlank()) throw WorkProblem("wrong")
        val old = all.value?.series?.find { it.id == details.id }
        if (cover == null && old?.hasCover != true) throw WorkProblem("cover")
        val picture = cover?.let { maker.cover(it, all.value?.limits ?: Works.Limits()) }
        val id = details.id?.also { website.change(details) } ?: website.add(details).also(onMade)
        if (picture != null) {
            try {
                website.setCover(id, picture)
            } finally {
                works.load()
            }
        }
    }
}
