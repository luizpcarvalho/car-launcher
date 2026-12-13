package app.carlauncher.feature.map.organicmaps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Tema efetivo do mapa (claro/escuro) exposto aos overlays do mapa OM.
 *
 * Os hosts ([app.carlauncher.feature.map.ui.OrganicMapsMapScreen] e o
 * mini-mapa do dashboard) fazem o provide a partir da preferencia
 * "Tema do mapa" (AUTO segue o tema do app). Controles flutuantes —
 * busca, voltar, recentralizar, regioes, tela cheia, favoritos, barras
 * de rota — pintam container/conteudo conforme este valor, nao o tema
 * do launcher, para manter contraste sobre o mapa.
 */
val LocalOmMapDark = compositionLocalOf { false }

/**
 * Distancia do centro da bússola nativa do OM para baixo da coluna de
 * ações do canto superior direito (~metade do widget + folga). O SDK
 * ancora a bússola pelo centro (ANCHOR_CENTER); os hosts medem a altura
 * da coluna de botões e somam esta folga ao posicionar.
 */
val OM_COMPASS_CENTER_GAP = 32.dp

// Pares container/conteudo no padrao Material baseline (superficie
// escura #141218 / clara #FEF7FF), independentes do tema do app.
private val OverlayDarkContainer = Color(0xFF141218)
private val OverlayDarkContent = Color(0xFFE6E0E9)
private val OverlayLightContainer = Color(0xFFFEF7FF)
private val OverlayLightContent = Color(0xFF1D1B20)

/** Cor de fundo dos controles flutuantes sobre o mapa. */
@Composable
fun omOverlayContainerColor(alpha: Float = 0.88f): Color =
    (if (LocalOmMapDark.current) OverlayDarkContainer else OverlayLightContainer)
        .copy(alpha = alpha)

/** Cor de icones/textos dos controles flutuantes sobre o mapa. */
@Composable
fun omOverlayContentColor(): Color = if (LocalOmMapDark.current) OverlayDarkContent else OverlayLightContent
