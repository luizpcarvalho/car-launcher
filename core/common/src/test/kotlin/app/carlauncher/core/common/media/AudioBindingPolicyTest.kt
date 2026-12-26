package app.carlauncher.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioBindingPolicyTest {
    private val pkg = "com.android.bluetooth"

    @Test
    fun `tolerated playing fires binding once per episode`() {
        val policy = AudioBindingPolicy()
        assertEquals(
            AudioBindingPolicy.Decision.FIRE_BINDING,
            policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = true),
        )
        // Mesma âncora, ticks seguintes: não repete.
        assertEquals(
            AudioBindingPolicy.Decision.NONE,
            policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = true),
        )
    }

    @Test
    fun `new episode anchor re-arms binding`() {
        val policy = AudioBindingPolicy()
        policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = true)
        policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = -1, enabled = true)
        assertEquals(
            AudioBindingPolicy.Decision.FIRE_BINDING,
            policy.evaluate(pkg, isPlaying = true, playingSinceMs = 5000, trackChangeAtMs = -1, enabled = true),
        )
    }

    @Test
    fun `defense-paused episode never gets binding`() {
        val policy = AudioBindingPolicy()
        policy.onDefensePause(playingSinceMs = 1000)
        // O episodio segue reportando PLAYING durante a propagacao do
        // pause (~3 s em campo) — nao pode receber binding em nenhum tick.
        assertEquals(
            AudioBindingPolicy.Decision.NONE,
            policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = true),
        )
    }

    @Test
    fun `defense-paused episode with track change in window fires resume`() {
        val policy = AudioBindingPolicy()
        policy.onDefensePause(playingSinceMs = 1000)
        // Evidencia de troca observada 2 s depois do inicio do episodio
        // — ordenacao state-first da logs-test13.
        assertEquals(
            AudioBindingPolicy.Decision.FIRE_RESUME,
            policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = 3000, enabled = true),
        )
    }

    @Test
    fun `resume fires even after playback stopped`() {
        val policy = AudioBindingPolicy()
        policy.onDefensePause(playingSinceMs = 1000)
        // O pause da defesa ja virou STOPPED no telefone — a vigilia
        // retroativa sobrevive a transicao de estado.
        policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = -1, enabled = true)
        assertEquals(
            AudioBindingPolicy.Decision.FIRE_RESUME,
            policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = 4500, enabled = true),
        )
    }

    @Test
    fun `resume fires only once`() {
        val policy = AudioBindingPolicy()
        policy.onDefensePause(playingSinceMs = 1000)
        assertEquals(
            AudioBindingPolicy.Decision.FIRE_RESUME,
            policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = 2000, enabled = true),
        )
        assertEquals(
            AudioBindingPolicy.Decision.NONE,
            policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = 2000, enabled = true),
        )
    }

    @Test
    fun `track change outside retroactive window does not resume`() {
        val policy = AudioBindingPolicy()
        policy.onDefensePause(playingSinceMs = 1000)
        // Troca 6 s depois do inicio — fora da janela de 4 s: pode ser
        // avanco natural de fila, nao evidencia do play pausado.
        assertEquals(
            AudioBindingPolicy.Decision.NONE,
            policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = 7000, enabled = true),
        )
    }

    @Test
    fun `resume fire counts as binding - episode does not bind again`() {
        val policy = AudioBindingPolicy()
        policy.onDefensePause(playingSinceMs = 1000)
        policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = 2000, enabled = true)
        // O episodio retomado volta a reportar PLAYING com a mesma
        // ancora — o play() da retomada ja vinculou, binding seria
        // redundante.
        assertEquals(
            AudioBindingPolicy.Decision.NONE,
            policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = 2000, enabled = true),
        )
    }

    @Test
    fun `disabled policy is completely inert`() {
        val policy = AudioBindingPolicy()
        assertEquals(
            AudioBindingPolicy.Decision.NONE,
            policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = false),
        )
        policy.onDefensePause(playingSinceMs = 2000)
        assertEquals(
            AudioBindingPolicy.Decision.NONE,
            policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = 3000, enabled = false),
        )
    }

    @Test
    fun `package change resets episode memory`() {
        val policy = AudioBindingPolicy()
        policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = true)
        // Mesma ancora numerica em pacote novo e episodio novo.
        assertEquals(
            AudioBindingPolicy.Decision.FIRE_BINDING,
            policy.evaluate("other.pkg", isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = true),
        )
    }

    @Test
    fun `reset re-arms everything`() {
        val policy = AudioBindingPolicy()
        policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = true)
        policy.reset()
        assertEquals(
            AudioBindingPolicy.Decision.FIRE_BINDING,
            policy.evaluate(pkg, isPlaying = true, playingSinceMs = 1000, trackChangeAtMs = -1, enabled = true),
        )
    }

    @Test
    fun `not playing and no suppression is always none`() {
        val policy = AudioBindingPolicy()
        assertEquals(
            AudioBindingPolicy.Decision.NONE,
            policy.evaluate(pkg, isPlaying = false, playingSinceMs = null, trackChangeAtMs = 500, enabled = true),
        )
    }
}
