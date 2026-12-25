package app.carlauncher.feature.map.organicmaps

/**
 * Relogio process-wide do ultimo toque DELIBERADO no mapa.
 *
 * O listener de place page do SDK dispara para qualquer ativacao de
 * selecao do core — inclusive as potencialmente PROGRAMATICAS (bug de
 * campo 12/2025: o painel "Lugar" abria sozinho no meio da navegacao).
 * Como busca e favoritos planejam rota direto por
 * [OrganicMapsRoute.selectDestination] — nunca via painel — a unica
 * fonte legitima de painel e o toque fisico deliberado do usuario.
 *
 * "Deliberado" aqui e gesto de UM DEDO SO e sem deslocamento
 * significativo (tap ou long-press): pan, pinch, rotacao e qualquer
 * gesto multi-toque nao contaminam o relogio — caso contrario uma
 * ativacao programatica colada num pan inocente passaria no gate sem
 * toque deliberado algum. Quem mede e o [OrganicMapsGestureFilter],
 * que todo host de surface usa; a janela de aceite fica em
 * [OrganicMapsPlaceTapKt]/rememberOrganicMapsPlaceTap.
 *
 * Dois sinais complementares:
 * - [ongoingTapSinceMs]: gesto tap-candidato EM CURSO — cobre o
 *   long-press, cuja ativacao dispara com o dedo ainda na tela;
 * - [lastTapMs]: conclusao do ultimo tap valido — a ativacao do tap
 *   simples dispara no/apos o ACTION_UP.
 */
internal object OrganicMapsMapTouch {
    /** Inicio do gesto tap-candidato em curso (elapsedRealtime); 0 = nenhum. */
    @Volatile
    var ongoingTapSinceMs = 0L

    /** Conclusao do ultimo tap valido (elapsedRealtime); 0 = nunca. */
    @Volatile
    var lastTapMs = 0L

    /**
     * Ultimo evento de toque QUALQUER no mapa (elapsedRealtime); 0 =
     * nenhum desde o inicio do processo. Diferente dos relogios de tap
     * acima — restritos a gesto de um dedo quase estatico — este conta
     * pan, pinch, rotacao bloqueada e qualquer contato: e a ancora do
     * countdown do auto-recentralizar (ADR 0021), para quem interessa
     * apenas "ha quanto tempo o usuario parou de mexer no mapa".
     */
    @Volatile
    var lastInteractionMs = 0L

    /**
     * true se ha um gesto tap-like em curso ou concluido dentro de
     * [windowMs] de [nowMs]. Limite causal do desenho: um tap numa
     * area vazia (que nao seleciona nada) seguido de uma ativacao
     * programatica dentro da janela ainda passaria — sem correlacao
     * geo da posicao tocada com o objeto ativado, e o melhor
     * discriminante disponivel.
     */
    fun isDeliberateTouchRecent(
        nowMs: Long,
        windowMs: Long,
    ): Boolean =
        (ongoingTapSinceMs > 0L && nowMs - ongoingTapSinceMs <= windowMs) ||
            (lastTapMs > 0L && nowMs - lastTapMs <= windowMs)
}
