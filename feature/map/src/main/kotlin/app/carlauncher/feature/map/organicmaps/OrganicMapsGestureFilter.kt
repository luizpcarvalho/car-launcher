package app.carlauncher.feature.map.organicmaps

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Container do MapView que bloqueia o gesto de rotacao do mapa.
 *
 * O SDK Organic Maps nao expoe toggle para o gesto de dois dedos que
 * rotaciona o mapa — a rotacao e decidida no codigo nativo durante o
 * SCALE ([Navigator::DoScale]). Este ViewGroup observa o stream de touch
 * antes de repassar ao MapView: quando detecta rotacao (angulo entre os
 * dois ponteiros varia alem de [ROTATE_THRESHOLD_RAD] enquanto a
 * distancia entre eles se mantem dentro da faixa de escala que o OM
 * considera "pinch", mesma heuristica do engine), sintetiza um
 * ACTION_CANCEL para o nativo e consome o restante do gesto.
 *
 * Pan (1 dedo), pinch zoom, taps e gestos de dois dedos sem rotacao
 * continuam intactos. Vale para todos os hosts: o container e criado
 * por [OrganicMapsSurface], compartilhado por mini-mapa e tela cheia.
 */
internal class OrganicMapsGestureFilter(
    context: Context,
) : FrameLayout(context) {
    // Baseline do gesto de dois dedos: angulo e distancia entre os
    // ponteiros 0 e 1 (mesmos indices que Map.onTouch repassa ao nativo).
    private var baseAngle = 0.0
    private var baseDistance = 0f
    private var hasBaseline = false

    // Gesto classificado como rotacao: cancelado no nativo e todos os
    // eventos seguintes engolidos ate todos os dedos subirem.
    private var blocked = false

    // Estado do gesto tap-candidato (ver OrganicMapsMapTouch): um dedo
    // so, sem deslocamento significativo. Pan/pinch/rotacao NUNCA
    // alimentam o relogio de toque deliberado do painel de lugar.
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var tapCandidate = false
    private var tapDownX = 0f
    private var tapDownY = 0f

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Relogio de interacao do auto-recentralizar: qualquer evento
        // conta — inclusive dos gestos de rotacao engolidos abaixo —
        // porque o que importa e o usuario mexendo no mapa, nao o
        // destino do evento.
        OrganicMapsMapTouch.lastInteractionMs = android.os.SystemClock.elapsedRealtime()
        trackTapCandidate(ev)
        val consumed =
            when {
                blocked -> {
                    if (ev.actionMasked == MotionEvent.ACTION_UP ||
                        ev.actionMasked == MotionEvent.ACTION_CANCEL
                    ) {
                        blocked = false
                        hasBaseline = false
                    }
                    true
                }

                isRotationStart(ev) -> {
                    blocked = true
                    hasBaseline = false
                    val cancel = cancelEvent(ev)
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    true
                }

                else -> {
                    trackBaseline(ev)
                    super.dispatchTouchEvent(ev)
                }
            }
        return consumed
    }

    /**
     * Alimenta [OrganicMapsMapTouch] com o stream de gestos: so um
     * gesto de dedo unico e quase estatico conta como toque deliberado.
     * Roda antes de qualquer consumo — inclusive dos eventos engolidos
     * pelo bloqueio de rotacao — porque o que importa e a intencao do
     * usuario, nao o destino do evento.
     */
    private fun trackTapCandidate(ev: MotionEvent) {
        val now = android.os.SystemClock.elapsedRealtime()
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tapCandidate = true
                tapDownX = ev.x
                tapDownY = ev.y
                OrganicMapsMapTouch.ongoingTapSinceMs = now
            }

            MotionEvent.ACTION_POINTER_DOWN -> invalidateTapCandidate()

            MotionEvent.ACTION_MOVE -> {
                if (tapCandidate) {
                    val moved = hypot(ev.x - tapDownX, ev.y - tapDownY)
                    if (moved > touchSlop) invalidateTapCandidate()
                }
            }

            MotionEvent.ACTION_UP -> {
                if (tapCandidate) OrganicMapsMapTouch.lastTapMs = now
                invalidateTapCandidate()
            }

            MotionEvent.ACTION_CANCEL -> invalidateTapCandidate()
        }
    }

    private fun invalidateTapCandidate() {
        tapCandidate = false
        OrganicMapsMapTouch.ongoingTapSinceMs = 0L
    }

    private fun isRotationStart(ev: MotionEvent): Boolean =
        ev.actionMasked == MotionEvent.ACTION_MOVE &&
            ev.pointerCount >= 2 &&
            hasBaseline &&
            isRotation(ev)

    private fun trackBaseline(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
            -> {
                hasBaseline = false
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (ev.pointerCount == 2) captureBaseline(ev)
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // Um dedo subiu: se sobrou so um, o baseline morre — o
                // proximo segundo dedo inicia um novo gesto de scale.
                if (ev.pointerCount <= 2) hasBaseline = false
            }
        }
    }

    private fun captureBaseline(ev: MotionEvent) {
        val (x0, y0) = pointer01(ev)
        val (x1, y1) = pointer11(ev)
        baseAngle = atan2((y1 - y0).toDouble(), (x1 - x0).toDouble())
        baseDistance = hypot((x1 - x0).toFloat(), (y1 - y0).toFloat())
        hasBaseline = baseDistance > 0f
    }

    /**
     * Mesma regra do engine: rotacao conta quando o angulo sai de
     * [ROTATE_THRESHOLD_RAD] E a escala (razao de distancias) permanece
     * dentro de (1/[SCALE_BOUND], [SCALE_BOUND]) — fora dessa faixa o OM
     * trata como pinch puro e nao rotaciona.
     */
    private fun isRotation(ev: MotionEvent): Boolean {
        val (x0, y0) = pointer01(ev)
        val (x1, y1) = pointer11(ev)
        val dx = x1 - x0
        val dy = y1 - y0
        val distance = hypot(dx.toFloat(), dy.toFloat())
        val scale = if (distance > 0f && baseDistance > 0f) distance / baseDistance else 0f
        if (scale <= 1f / SCALE_BOUND || scale >= SCALE_BOUND) return false
        val angle = atan2(dy.toDouble(), dx.toDouble())
        var delta = angle - baseAngle
        while (delta > Math.PI) delta -= 2 * Math.PI
        while (delta < -Math.PI) delta += 2 * Math.PI
        return abs(delta) > ROTATE_THRESHOLD_RAD
    }

    private fun pointer01(ev: MotionEvent): Pair<Float, Float> = ev.getX(0) to ev.getY(0)

    private fun pointer11(ev: MotionEvent): Pair<Float, Float> = ev.getX(1) to ev.getY(1)

    /** ACTION_CANCEL sintetico com os mesmos ponteiros, p/ encerrar o gesto nativo. */
    private fun cancelEvent(src: MotionEvent): MotionEvent {
        val count = src.pointerCount
        val props =
            Array(count) { i ->
                MotionEvent.PointerProperties().also { src.getPointerProperties(i, it) }
            }
        val coords =
            Array(count) { i ->
                MotionEvent.PointerCoords().also { src.getPointerCoords(i, it) }
            }
        return MotionEvent.obtain(
            src.downTime,
            src.eventTime,
            MotionEvent.ACTION_CANCEL,
            count,
            props,
            coords,
            src.metaState,
            src.buttonState,
            src.xPrecision,
            src.yPrecision,
            src.deviceId,
            src.edgeFlags,
            src.source,
            src.flags,
        )
    }
}

// OM usa 10° (aThresh em Navigator::DoScale) e razão de escala 1.2.
private const val ROTATE_THRESHOLD_RAD = 10.0 * Math.PI / 180.0
private const val SCALE_BOUND = 1.2f
