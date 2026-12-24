package app.carlauncher.core.common.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackChangeLegitimacyPolicyTest {
    private val policy = TrackChangeLegitimacyPolicy()

    @Test
    fun firstUsefulIdentityIsBaselineNotChange() {
        // Ruido de propagacao de boot: vazio→preenchido NAO e troca de
        // faixa. Se contasse, todo fantasma se auto-legitimaria.
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        assertFalse(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 2_000))
    }

    @Test
    fun titleChangeWithinWindowLegitimates() {
        // Cenario do design: usuario liga o carro e escolhe no telefone
        // uma musica DIFERENTE da pausada — metadata-first, a troca
        // chega ainda pausada e o PLAYING propaga segundos depois.
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Come As You Are"), nowElapsedMs = 3_000)
        assertTrue(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 6_000))
    }

    @Test
    fun changeAtWindowBoundaryLegitimates() {
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Come As You Are"), nowElapsedMs = 1_000)
        // Exatamente 5 s antes do PLAYING: borda inclusiva.
        assertTrue(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 6_000))
        assertTrue(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 1_000))
    }

    @Test
    fun changeOutsideWindowDoesNotLegitimate() {
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Come As You Are"), nowElapsedMs = 2_000)
        // 5001 ms de distancia: fora da janela.
        assertFalse(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 7_001L))
    }

    @Test
    fun changeAfterPlayingDoesNotLegitimate() {
        // Ordenacao state-first: a troca so chega DEPOIS do PLAYING —
        // fora da janela backward por construcao (limitacao do design).
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Come As You Are"), nowElapsedMs = 5_000)
        assertFalse(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 4_000))
    }

    @Test
    fun noChangeNeverLegitimates() {
        // O fantasma tipico: auto-resume retoma a MESMA faixa pausada —
        // nenhuma transicao de identidade acontece, defesa mantida.
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 2_000)
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 3_000)
        assertFalse(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 3_000))
    }

    @Test
    fun metadataRefinementIsNotAChange() {
        // Buraco estrutural fechado pelo requisito de diferenca
        // confiante: no boot o fallback de fila preenche titulo/artista
        // sem duracao; quando a sessao reativa, o metadado direto
        // completa chega — MESMA faixa, composito mais rico. Artista
        // nulo e duracao zero nao testemunham transicao.
        policy.observe(PKG, identity("Lithium", artist = null, durationMs = 0), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Lithium", artist = "Nirvana", durationMs = 264_200), nowElapsedMs = 2_000)
        assertFalse(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 2_500))
    }

    @Test
    fun sameTitleDifferentDurationIsChange() {
        // Versao ao vivo/remix: mesmo titulo e artista, duracao
        // diferente com ambas positivas — discrimina a troca.
        policy.observe(PKG, identity("Lithium", durationMs = 264_200), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Lithium", durationMs = 251_000), nowElapsedMs = 2_000)
        assertTrue(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 3_000))
    }

    @Test
    fun sameTitleDifferentArtistIsChange() {
        policy.observe(PKG, identity("Lithium", artist = "Nirvana"), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Lithium", artist = "Cover Band"), nowElapsedMs = 2_000)
        assertTrue(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 3_000))
    }

    @Test
    fun nullIdentityIsSkippedWithoutRebaseline() {
        // Oscilacao de propagacao (titulo some e volta) nao zera o
        // baseline nem produz transicao.
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        policy.observe(PKG, null, nowElapsedMs = 2_000)
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 3_000)
        assertFalse(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 3_500))
        // E a troca real continua detectavel depois da oscilacao.
        policy.observe(PKG, identity("Drain You"), nowElapsedMs = 4_000)
        assertTrue(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 5_000))
    }

    @Test
    fun packageChangeResetsBaseline() {
        // Identidades de sessoes diferentes nao se comparam: a primeira
        // identidade do pacote novo e baseline silencioso, nao troca.
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        policy.observe("com.spotify.music", identity("Come As You Are"), nowElapsedMs = 2_000)
        assertFalse(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 2_500))
    }

    @Test
    fun refinementThenRealChangeStillDetected() {
        // Baseline refina silenciosamente; a troca seguinte compara
        // contra a identidade mais rica e discrimina normalmente.
        policy.observe(PKG, identity("Lithium", artist = null, durationMs = 0), nowElapsedMs = 1_000)
        policy.observe(PKG, identity("Lithium", artist = "Nirvana", durationMs = 264_200), nowElapsedMs = 1_500)
        policy.observe(PKG, identity("Lithium", artist = "Nirvana", durationMs = 251_000), nowElapsedMs = 2_000)
        assertTrue(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 3_000))
    }

    @Test
    fun sessionLossResetsBaseline() {
        // Buraco do processo quente: baseline do ciclo de ignicao
        // anterior nao pode atravessar a morte da sessao — senao a
        // simples propagacao de metadados do connect (faixa diferente
        // porque o usuario ouviu outra coisa fora do carro) viraria
        // falsa troca e o fantasma se auto-legitimaria.
        policy.observe(PKG, identity("Lithium"), nowElapsedMs = 1_000)
        policy.reset()
        policy.observe(PKG, identity("Come As You Are"), nowElapsedMs = 2_000)
        assertFalse(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 2_500))
        // E depois do re-baseline, a troca genuina do usuario volta a
        // ser detectada normalmente.
        policy.observe(PKG, identity("Drain You"), nowElapsedMs = 3_000)
        assertTrue(policy.isLegitimatedByTrackChange(playingSinceElapsedMs = 4_000))
    }

    private fun identity(
        title: String,
        artist: String? = "Nirvana",
        durationMs: Long = 264_200L,
    ): TrackIdentity = TrackIdentity(title = title, artist = artist, durationMs = durationMs)

    private companion object {
        const val PKG = "com.android.bluetooth"
    }
}
