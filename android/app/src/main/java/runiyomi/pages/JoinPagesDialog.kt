package runiyomi.pages

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** Asks how the pages go together. */
@Composable
fun JoinPagesDialog(onDismissRequest: () -> Unit, onJoin: (JoinLayout) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.join_pages)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                Text(stringResource(MR.strings.join_pages_message))
                JoinLayout.entries.forEach { layout ->
                    Surface(
                        onClick = {
                            onJoin(layout)
                            onDismissRequest()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Row(
                            modifier = Modifier.padding(MaterialTheme.padding.small),
                            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LayoutPicture(layout)
                            Text(stringResource(layout.label), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
private fun LayoutPicture(layout: JoinLayout) {
    Box(Modifier.size(48.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        when (layout) {
            JoinLayout.STACKED -> Column {
                Half("1", width = 32.dp, height = 24.dp)
                Half("2", width = 32.dp, height = 24.dp)
            }
            JoinLayout.LEFT_FIRST -> Row {
                Half("1", width = 24.dp, height = 36.dp)
                Half("2", width = 24.dp, height = 36.dp)
            }
            JoinLayout.RIGHT_FIRST -> Row {
                Half("2", width = 24.dp, height = 36.dp)
                Half("1", width = 24.dp, height = 36.dp)
            }
        }
    }
}

@Composable
private fun Half(number: String, width: Dp, height: Dp) {
    Box(
        modifier = Modifier.size(width, height).border(1.dp, MaterialTheme.colorScheme.outline),
        contentAlignment = Alignment.Center,
    ) {
        Text(number, style = MaterialTheme.typography.labelMedium)
    }
}
