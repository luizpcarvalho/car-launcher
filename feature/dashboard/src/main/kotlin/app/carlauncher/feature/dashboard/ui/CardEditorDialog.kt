package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import app.carlauncher.core.model.DashboardCardId
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.DashboardViewModel
import app.carlauncher.feature.dashboard.R

/**
 * Editor de cards do dashboard (Etapa 5, tarefa 5.5): liga/desliga e
 * reordena os cards visiveis na fileira do launcher.
 */
@Composable
fun CardEditorDialog(
    state: DashboardUiState,
    onDismiss: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val visible = state.visibleCards.toSet()
    val ordered = state.visibleCards + DashboardCardId.entries.filter { it !in visible }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.card_editor_title)) },
        text = {
            LazyColumn {
                items(ordered, key = { it }) { card ->
                    val enabled = card in visible
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = cardTitle(card),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (enabled) {
                            CardMoveButton(
                                imageVector = Icons.Default.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.card_move_up),
                            ) {
                                viewModel.moveCard(card, up = true)
                            }
                            CardMoveButton(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.card_move_down),
                            ) {
                                viewModel.moveCard(card, up = false)
                            }
                        }
                        Switch(
                            checked = enabled,
                            enabled = card != DashboardCardId.WEATHER,
                            onCheckedChange = { viewModel.setCardEnabled(card, it) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row {
                // Etapa 13 (13.5): restaura a configuracao padrao.
                TextButton(onClick = { viewModel.resetCards() }) {
                    Text(stringResource(R.string.card_editor_reset))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        },
    )
}

@Composable
private fun CardMoveButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    CarIconButton(onClick = onClick) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}
