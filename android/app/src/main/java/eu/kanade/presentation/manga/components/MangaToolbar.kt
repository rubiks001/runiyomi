package eu.kanade.presentation.manga.components

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.presentation.components.DownloadDropdownMenu
import eu.kanade.presentation.manga.DownloadAction
import eu.kanade.presentation.util.isTabletUi
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Download
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.FilterList
import mihon.icons.materialsymbols.rounded.FlipToBack
import mihon.icons.materialsymbols.rounded.SelectAll
import runiyomi.layout.LocalAppLayout
import runiyomi.layout.onCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.active

@Composable
fun MangaToolbar(
    title: String,
    hasFilters: Boolean,
    navigateUp: () -> Unit,
    onClickFilter: () -> Unit,
    onClickShare: (() -> Unit)?,
    onClickDownload: ((DownloadAction) -> Unit)?,
    onClickEditCategory: (() -> Unit)?,
    onClickRefresh: () -> Unit,
    onClickMigrate: (() -> Unit)?,
    onClickEditNotes: () -> Unit,
    onClickEditLocal: (() -> Unit)?,
    onClickReport: (() -> Unit)?,
    onClickDeleteLocal: (() -> Unit)?,
    onClickRenameChapter: (() -> Unit)?,
    onClickRearrangePages: (() -> Unit)?,
    onClickConvertChapters: (() -> Unit)?,
    onClickMergeChapters: (() -> Unit)?,
    onClickRearrangeChapters: (() -> Unit)?,
    onClickCombine: (() -> Unit)?,

    // For action mode
    actionModeCounter: Int,
    onCancelActionMode: () -> Unit,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,

    titleAlphaProvider: () -> Float,
    backgroundAlphaProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val isActionMode = actionModeCounter > 0
    AppBar(
        titleContent = {
            if (isActionMode) {
                AppBarTitle(actionModeCounter.toString())
            } else {
                AppBarTitle(title, modifier = Modifier.alpha(titleAlphaProvider()))
            }
        },
        modifier = modifier,
        buttonModifier = if (isActionMode || isTabletUi()) {
            Modifier
        } else {
            Modifier.onCover(LocalAppLayout.current) { 1f - backgroundAlphaProvider() }
        },
        backgroundColor = MaterialTheme.colorScheme
            .surfaceColorAtElevation(3.dp)
            .copy(alpha = if (isActionMode) 1f else backgroundAlphaProvider()),
        navigateUp = navigateUp,
        actions = {
            var downloadExpanded by remember { mutableStateOf(false) }
            if (onClickDownload != null) {
                val onDismissRequest = { downloadExpanded = false }
                DownloadDropdownMenu(
                    expanded = downloadExpanded,
                    onDismissRequest = onDismissRequest,
                    onDownloadClicked = onClickDownload,
                )
            }

            val filterTint = if (hasFilters) MaterialTheme.colorScheme.active else LocalContentColor.current
            AppBarActions(
                actions = buildList {
                    if (isActionMode) {
                        if (onClickRenameChapter != null) {
                            add(
                                AppBar.Action(
                                    title = stringResource(MR.strings.local_rename_chapter),
                                    icon = MaterialSymbols.Rounded.Edit,
                                    onClick = onClickRenameChapter,
                                ),
                            )
                        }
                        add(
                            AppBar.Action(
                                title = stringResource(MR.strings.action_select_all),
                                icon = MaterialSymbols.Rounded.SelectAll,
                                onClick = onSelectAll,
                            ),
                        )
                        add(
                            AppBar.Action(
                                title = stringResource(MR.strings.action_select_inverse),
                                icon = MaterialSymbols.Rounded.FlipToBack,
                                onClick = onInvertSelection,
                            ),
                        )
                        if (onClickRearrangePages != null) {
                            add(
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.rearrange_pages),
                                    onClick = onClickRearrangePages,
                                ),
                            )
                        }
                        if (onClickMergeChapters != null) {
                            add(
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.merge_chapters),
                                    onClick = onClickMergeChapters,
                                ),
                            )
                        }
                        if (onClickConvertChapters != null) {
                            add(
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.convert_chapters),
                                    onClick = onClickConvertChapters,
                                ),
                            )
                        }
                        return@buildList
                    }
                    if (onClickDownload != null) {
                        add(
                            AppBar.Action(
                                title = stringResource(MR.strings.manga_download),
                                icon = MaterialSymbols.Rounded.Download,
                                onClick = { downloadExpanded = !downloadExpanded },
                            ),
                        )
                    }
                    add(
                        AppBar.Action(
                            title = stringResource(MR.strings.action_filter),
                            icon = MaterialSymbols.Rounded.FilterList,
                            iconTint = filterTint,
                            onClick = onClickFilter,
                        ),
                    )
                    add(
                        AppBar.OverflowAction(
                            title = stringResource(MR.strings.action_webview_refresh),
                            onClick = onClickRefresh,
                        ),
                    )
                    if (onClickEditCategory != null) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.action_edit_categories),
                                onClick = onClickEditCategory,
                            ),
                        )
                    }
                    if (onClickCombine != null) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.combined_sources),
                                onClick = onClickCombine,
                            ),
                        )
                    }
                    if (onClickMigrate != null) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.action_migrate),
                                onClick = onClickMigrate,
                            ),
                        )
                    }
                    if (onClickShare != null) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.action_share),
                                onClick = onClickShare,
                            ),
                        )
                    }
                    add(
                        AppBar.OverflowAction(
                            title = stringResource(MR.strings.action_notes),
                            onClick = onClickEditNotes,
                        ),
                    )
                    if (onClickRearrangeChapters != null) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.rearrange_chapters),
                                onClick = onClickRearrangeChapters,
                            ),
                        )
                    }
                    if (onClickEditLocal != null) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.local_edit_details),
                                onClick = onClickEditLocal,
                            ),
                        )
                    }
                    if (onClickReport != null) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.originals_report),
                                onClick = onClickReport,
                            ),
                        )
                    }
                    if (onClickDeleteLocal != null) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.local_action_delete),
                                onClick = onClickDeleteLocal,
                            ),
                        )
                    }
                },
            )
        },
        isActionMode = isActionMode,
        onCancelActionMode = onCancelActionMode,
    )
}
