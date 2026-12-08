package app.carlauncher.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp

/**
 * Card base do dashboard/launcher. Fundo um pouco elevado em relacao a tela,
 * cantos generosos e padding interno padrao para leitura a distancia.
 *
 * [background] (opcional) desenha uma imagem de capa atras do conteudo,
 * com um véu escuro para manter o texto legivel nos dois temas.
 */
@Composable
fun CarCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(CarDimens.CardPadding),
    background: Painter? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hasImage = background != null
    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick ?: {},
        enabled = onClick != null,
        shape = MaterialTheme.shapes.large,
        colors =
            CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor =
                    if (hasImage) Color.White else MaterialTheme.colorScheme.onSurface,
            ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        content = {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (background != null) {
                    Image(
                        painter = background,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = IMAGE_SCRIM_ALPHA)),
                    )
                }
                Column(
                    modifier = Modifier.padding(contentPadding),
                    content = content,
                )
            }
        },
    )
}

/** Opacidade do véu escuro sobre a imagem de fundo do card. */
private const val IMAGE_SCRIM_ALPHA = 0.55f
