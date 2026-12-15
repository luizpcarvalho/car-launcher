package app.carlauncher.feature.map.organicmaps

/**
 * Relogio process-wide do ultimo toque real no mapa.
 *
 * O listener de place page do SDK dispara para qualquer ativacao de
 * selecao do core — inclusive as PROGRAMATICAS: durante a navegacao o
 * recalculo automatico de rota ativa o place page como se o usuario
 * tivesse tocado o mapa (bug de campo 12/2025: o painel "Lugar" abria
 * sozinho mostrando a rua atual no meio da navegacao). Como busca e
 * favoritos planejam rota direto por [OrganicMapsRoute.selectDestination]
 * — nunca via painel — a unica fonte legitima de painel e o toque
 * fisico do usuario no mapa. O [OrganicMapsGestureFilter], que todo
 * host de surface usa, registra cada ACTION_DOWN aqui; a janela de
 * aceite fica em [OrganicMapsPlaceTapKt]/rememberOrganicMapsPlaceTap.
 */
internal object OrganicMapsMapTouch {
    @Volatile
    var lastTouchMs = 0L
}
