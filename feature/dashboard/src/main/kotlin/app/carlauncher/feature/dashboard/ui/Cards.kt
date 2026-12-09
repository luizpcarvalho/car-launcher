package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.R

/** Limiar de luminancia do fundo para decidir texto preto ou branco. */
private const val LUMINANCE_MID = 0.5f

/** Moldura comum dos cards do dashboard (titulo opcional + conteudo). */
@Composable
internal fun DashboardCard(
    title: String?,
    modifier: Modifier = Modifier,
    background: Painter? = null,
    content: @Composable () -> Unit,
) {
    CarCard(modifier = modifier, background = background) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        content()
    }
}

@Composable
internal fun SpeedContent(state: DashboardUiState) {
    // Tema do launcher: fundo escuro -> numero branco; claro -> preto.
    val strongContentColor =
        if (MaterialTheme.colorScheme.background.luminance() < LUMINANCE_MID) {
            Color.White
        } else {
            Color.Black
        }
    // So o numero, auto-dimensionado para preencher o card; o status do
    // GPS virou icone na barra de status do launcher.
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = state.speedKmh?.let { "$it km/h" } ?: "-- km/h",
            modifier = Modifier.fillMaxWidth(),
            style =
                MaterialTheme.typography.displayLarge.copy(
                    color = strongContentColor,
                    textAlign = TextAlign.Center,
                ),
            maxLines = 1,
            autoSize =
                TextAutoSize.StepBased(
                    minFontSize = 18.sp,
                    // Teto para "300 km/h" (8 glifos) caber quase em
                    // tamanho cheio na coluna estreita do dashboard.
                    maxFontSize = 52.sp,
                    stepSize = 1.sp,
                ),
        )
    }
}

/** Card-botao que abre a gaveta de apps do launcher da unidade. */
@Composable
internal fun AppsCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CarCard(modifier = modifier, onClick = onClick) {
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Apps,
                contentDescription = stringResource(R.string.card_apps),
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun ClockContent(nowMs: Long) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = formatClock(nowMs),
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White,
        )
        Text(
            text = formatDate(nowMs),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
        )
    }
}
