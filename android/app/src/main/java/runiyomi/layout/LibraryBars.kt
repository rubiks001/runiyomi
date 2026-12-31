package runiyomi.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import kotlinx.coroutines.flow.drop
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.FlipToBack
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.SelectAll
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.clearFocusOnSoftKeyboardHide

/** A search field that is always there, with the buttons next to it. For the top or the bottom of the library. */
@Composable
internal fun SearchFieldBar(
    query: String?,
    onQueryChange: (String?) -> Unit,
    actions: @Composable RowScope.() -> Unit,
) {
    val state = rememberTextFieldState(query.orEmpty())
    val currentQuery by rememberUpdatedState(query)
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    val focusManager = LocalFocusManager.current

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.drop(1).collect {
            if (it != currentQuery.orEmpty()) currentOnQueryChange(it)
        }
    }
    LaunchedEffect(query) {
        when {
            query == null -> {
                state.clearText()
                focusManager.clearFocus()
            }
            query != state.text.toString() -> state.setTextAndPlaceCursorAtEnd(query)
        }
    }

    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background)
            .barInsets()
            .padding(start = 12.dp, end = 4.dp)
            .heightIn(min = TopAppBarDefaults.TopAppBarExpandedHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            state = state,
            modifier = Modifier
                .weight(1f)
                // Back leaves the search, like after tapping the button in other layouts
                .onFocusChanged { if (it.isFocused && currentQuery == null) currentOnQueryChange("") }
                .clearFocusOnSoftKeyboardHide(),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { focusManager.clearFocus() },
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(colors.primary),
            decorator = { field ->
                Row(
                    modifier = Modifier
                        .background(colors.card, CircleShape)
                        .heightIn(min = 48.dp)
                        .padding(start = 16.dp, end = if (query.isNullOrEmpty()) 16.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(MaterialSymbols.Rounded.Search, contentDescription = null, tint = colors.onSurfaceVariant)
                    Box(Modifier.weight(1f).padding(start = 10.dp)) {
                        if (state.text.isEmpty()) {
                            Text(
                                text = stringResource(MR.strings.action_search_hint),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        field()
                    }
                    if (!query.isNullOrEmpty()) {
                        IconButton(onClick = { onQueryChange(null) }) {
                            Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_reset))
                        }
                    }
                }
            },
        )
        actions()
    }
}

/** What is selected, for layouts that have their buttons at the bottom. */
@Composable
internal fun SelectionBar(
    selectedCount: Int,
    onClickUnselectAll: () -> Unit,
    onClickSelectAll: () -> Unit,
    onClickInvertSelection: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 4.dp)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClickUnselectAll) {
            Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_cancel), tint = LocalContentColor.current)
        }
        Text(selectedCount.toString(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        AppBarActions(
            listOf(
                AppBar.Action(
                    title = stringResource(MR.strings.action_select_all),
                    icon = MaterialSymbols.Rounded.SelectAll,
                    onClick = onClickSelectAll,
                ),
                AppBar.Action(
                    title = stringResource(MR.strings.action_select_inverse),
                    icon = MaterialSymbols.Rounded.FlipToBack,
                    onClick = onClickInvertSelection,
                ),
            ),
        )
    }
}

@Composable
private fun Modifier.barInsets(): Modifier {
    if (!LocalAppLayout.current.hasBarAtBottom) return windowInsetsPadding(TopAppBarDefaults.windowInsets)
    // Next to the bar on the side of a tablet there is nothing below this one
    return windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
}
