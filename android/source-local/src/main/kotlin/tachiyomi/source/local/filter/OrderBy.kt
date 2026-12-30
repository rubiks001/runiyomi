package tachiyomi.source.local.filter

import android.content.Context
import eu.kanade.tachiyomi.source.model.Filter
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR

sealed class OrderBy(context: Context, selection: Selection) : Filter.Sort(
    context.stringResource(MR.strings.local_filter_order_by),
    arrayOf(
        context.stringResource(MR.strings.title),
        context.stringResource(MR.strings.local_order_changed),
        context.stringResource(MR.strings.local_order_added),
        context.stringResource(MR.strings.local_order_size),
    ),
    selection,
) {
    class Popular(context: Context, selection: Selection = DEFAULT) : OrderBy(context, selection)
    class Latest(context: Context) : OrderBy(context, Selection(CHANGED, false))

    companion object {
        const val TITLE = 0
        const val CHANGED = 1
        const val ADDED = 2
        const val SIZE = 3

        val DEFAULT = Selection(TITLE, true)

        /** For keeping it in the settings, empty for the default. */
        fun save(selection: Selection?): String {
            return if (selection == null || selection == DEFAULT) "" else "${selection.index} ${selection.ascending}"
        }

        fun restore(saved: String): Selection {
            val index = saved.substringBefore(' ').toIntOrNull()?.takeIf { it in TITLE..SIZE } ?: return DEFAULT
            return Selection(index, saved.substringAfter(' ', "true").toBoolean())
        }
    }
}
