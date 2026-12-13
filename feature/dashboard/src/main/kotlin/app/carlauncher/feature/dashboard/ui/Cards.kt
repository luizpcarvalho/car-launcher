package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarDimens

/** Moldura comum dos cards do dashboard (titulo opcional + conteudo). */
@Composable
internal fun DashboardCard(
    title: String?,
    modifier: Modifier = Modifier,
    background: Painter? = null,
    contentPadding: PaddingValues = PaddingValues(CarDimens.CardPadding),
    content: @Composable () -> Unit,
) {
    CarCard(
        modifier = modifier,
        background = background,
        contentPadding = contentPadding,
    ) {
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
