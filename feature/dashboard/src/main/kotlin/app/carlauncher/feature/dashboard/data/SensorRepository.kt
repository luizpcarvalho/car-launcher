package app.carlauncher.feature.dashboard.data

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import app.carlauncher.core.common.sensors.CircularMean
import app.carlauncher.core.common.sensors.LowPassFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

/** Leitura de inclinacao (pitch/roll) em graus. */
data class Tilt(
    val pitchDeg: Float,
    val rollDeg: Float,
)

/** Capacidades de sensor detectadas na unidade (resultado da Etapa 0). */
data class SensorCapabilities(
    val hasRotationVector: Boolean,
    val hasLinearAcceleration: Boolean,
    val hasAccelerometer: Boolean,
    val hasGravity: Boolean,
    val hasPressure: Boolean,
)

/**
 * Medidores via `SensorManager` (Etapa 5, tarefa 5.3): bussa apenas os
 * sensores que o hardware tiver — as telas escondem o que faltar.
 * Valores passam por passa-baixa ([LowPassFilter]) e media circular
 * para o rumo; a declinacao magnetica vem de [GeomagneticField].
 */
@Singleton
class SensorRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val sensorManager: SensorManager? =
            context.getSystemService(SensorManager::class.java)

        val capabilities: SensorCapabilities
            get() {
                val sm = sensorManager

                fun has(type: Int) = sm?.getDefaultSensor(type) != null
                return SensorCapabilities(
                    hasRotationVector = has(Sensor.TYPE_ROTATION_VECTOR),
                    hasLinearAcceleration = has(Sensor.TYPE_LINEAR_ACCELERATION),
                    hasAccelerometer = has(Sensor.TYPE_ACCELEROMETER),
                    hasGravity = has(Sensor.TYPE_GRAVITY),
                    hasPressure = has(Sensor.TYPE_PRESSURE),
                )
            }

        private val _headingDeg = MutableStateFlow<Float?>(null)
        val headingDeg: StateFlow<Float?> = _headingDeg.asStateFlow()

        private val _tilt = MutableStateFlow<Tilt?>(null)
        val tilt: StateFlow<Tilt?> = _tilt.asStateFlow()

        private val _gForce = MutableStateFlow<Float?>(null)
        val gForce: StateFlow<Float?> = _gForce.asStateFlow()

        private val headingWindow = ArrayDeque<Double>()
        private val pitchFilter = LowPassFilter(alpha = 0.25f)
        private val rollFilter = LowPassFilter(alpha = 0.25f)
        private val gFilter = LowPassFilter(alpha = 0.2f)

        private var declinationDeg = 0f
        private var listening = false

        private val rotationListener =
            object : SensorEventListener {
                private val rotationMatrix = FloatArray(9)
                private val orientation = FloatArray(3)

                override fun onSensorChanged(event: SensorEvent) {
                    when (event.sensor.type) {
                        Sensor.TYPE_ROTATION_VECTOR -> {
                            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                            SensorManager.getOrientation(rotationMatrix, orientation)
                            // azimuth em radianos -> graus (sem declinacao;
                            // aplicada na media para nao contaminar a janela)
                            val azimuthDeg = Math.toDegrees(orientation[0].toDouble())
                            headingWindow.addLast(azimuthDeg)
                            while (headingWindow.size > HEADING_WINDOW) headingWindow.removeFirst()
                            CircularMean
                                .ofDegrees(
                                    headingWindow.map { it + declinationDeg },
                                )?.let { _headingDeg.value = it.toFloat() }
                            val pitch = Math.toDegrees(orientation[1].toDouble())
                            val roll = Math.toDegrees(orientation[2].toDouble())
                            _tilt.value =
                                Tilt(
                                    pitchDeg = pitchFilter.filter(pitch).toFloat(),
                                    rollDeg = rollFilter.filter(roll).toFloat(),
                                )
                        }
                        Sensor.TYPE_LINEAR_ACCELERATION -> {
                            val x = event.values[0].toDouble()
                            val y = event.values[1].toDouble()
                            val z = event.values[2].toDouble()
                            val g = sqrt(x * x + y * y + z * z) / STANDARD_GRAVITY
                            _gForce.value = gFilter.filter(g).toFloat()
                        }
                        Sensor.TYPE_ACCELEROMETER -> {
                            // Sem linear acceleration: usa acelerometro bruto
                            // (inclui gravidade ~1 g em repouso).
                            val x = event.values[0].toDouble()
                            val y = event.values[1].toDouble()
                            val z = event.values[2].toDouble()
                            val g = sqrt(x * x + y * y + z * z) / STANDARD_GRAVITY
                            _gForce.value = gFilter.filter(g).toFloat()
                        }
                    }
                }

                override fun onAccuracyChanged(
                    sensor: Sensor?,
                    accuracy: Int,
                ) = Unit
            }

        /**
         * Registra os sensores disponiveis. [declinationDeg] deve vir de
         * [GeomagneticField] com a ultima posicao conhecida.
         */
        fun start(declinationDeg: Float = 0f) {
            if (listening) return
            val sm = sensorManager ?: return
            listening = true
            this.declinationDeg = declinationDeg
            sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
                sm.registerListener(rotationListener, it, SensorManager.SENSOR_DELAY_GAME)
            }
            sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)?.let {
                sm.registerListener(rotationListener, it, SensorManager.SENSOR_DELAY_GAME)
            } ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                sm.registerListener(rotationListener, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }

        fun stop() {
            if (!listening) return
            listening = false
            sensorManager?.unregisterListener(rotationListener)
            _headingDeg.value = null
            _tilt.value = null
            _gForce.value = null
            headingWindow.clear()
            pitchFilter.reset()
            rollFilter.reset()
            gFilter.reset()
        }

        /** Atualiza a declinacao magnetica (chamada quando chega um fix). */
        fun updateDeclination(declinationDeg: Float) {
            this.declinationDeg = declinationDeg
        }

        /** Declination magnetica local para a posicao atual (graus). */
        fun declinationFor(
            lat: Double,
            lon: Double,
            altitudeM: Double,
        ): Float {
            val field = GeomagneticField(lat.toFloat(), lon.toFloat(), altitudeM.toFloat(), System.currentTimeMillis())
            return field.declination
        }

        private companion object {
            const val HEADING_WINDOW = 10
            const val STANDARD_GRAVITY = 9.80665
        }
    }
