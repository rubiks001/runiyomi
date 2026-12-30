package tachiyomi.source.local.filter

import android.content.Context
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.source.model.Filter
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import kotlin.time.Duration.Companion.days

interface LocalFilterOption {
    val label: StringResource
}

/** A choice of [options], of which the first one leaves everything in. */
sealed class LocalFilter<T : LocalFilterOption>(
    context: Context,
    name: StringResource,
    private val options: List<T>,
) : Filter.Select<String>(context.stringResource(name), options.map { context.stringResource(it.label) }.toTypedArray()) {

    val selected: T get() = options[state]
}

class AddedFilter(context: Context) :
    LocalFilter<AddedFilter.Added>(context, MR.strings.local_filter_added, Added.entries) {

    enum class Added(override val label: StringResource, val days: Int?) : LocalFilterOption {
        ANY(MR.strings.local_filter_any_time, null),
        DAY(MR.strings.local_filter_last_day, 1),
        WEEK(MR.strings.local_filter_last_week, 7),
        MONTH(MR.strings.local_filter_last_month, 30),
        ;

        /** The earliest time that still counts. */
        fun since(now: Long): Long? = days?.let { now - it.days.inWholeMilliseconds }
    }
}

class ContentFilter(context: Context) :
    LocalFilter<ContentFilter.Content>(context, MR.strings.local_filter_contains, Content.entries) {

    enum class Content(override val label: StringResource) : LocalFilterOption {
        ANY(MR.strings.local_filter_anything),
        FOLDERS(MR.strings.local_filter_chapter_folders),
        ARCHIVES(MR.strings.local_filter_archives),
        VIDEOS(MR.strings.local_filter_videos),
        LOOSE_PAGES(MR.strings.local_filter_loose_pages),
    }
}

class CoverFilter(context: Context) :
    LocalFilter<CoverFilter.Cover>(context, MR.strings.local_filter_cover, Cover.entries) {

    enum class Cover(override val label: StringResource, val exists: Boolean?) : LocalFilterOption {
        ANY(MR.strings.local_filter_cover_any, null),
        WITH(MR.strings.local_filter_cover_with, true),
        WITHOUT(MR.strings.local_filter_cover_without, false),
    }
}

/** Only useful with more than one folder. [folders] are their ids and names, null being the main one. */
class FolderFilter(context: Context, private val folders: List<Pair<String?, String>>) : Filter.Select<String>(
    context.stringResource(MR.strings.local_filter_folder),
    (listOf(context.stringResource(MR.strings.local_filter_all_folders)) + folders.map { it.second }).toTypedArray(),
) {
    fun matches(folderId: String?): Boolean = state == 0 || folders[state - 1].first == folderId
}

class RememberOrder(context: Context, state: Boolean) :
    Filter.CheckBox(context.stringResource(MR.strings.local_filter_remember_order), state)
