package app.carlauncher.core.common.units

enum class SpeedUnit { KMH, MPH }

enum class DistanceUnit { METER, FOOT }

object UnitConverter {
    fun speedToKmh(
        value: Double,
        unit: SpeedUnit,
    ): Double =
        when (unit) {
            SpeedUnit.KMH -> value
            SpeedUnit.MPH -> value * 1.609344
        }

    fun speedFromKmh(
        kmh: Double,
        unit: SpeedUnit,
    ): Double =
        when (unit) {
            SpeedUnit.KMH -> kmh
            SpeedUnit.MPH -> kmh / 1.609344
        }

    fun distanceToMeters(
        value: Double,
        unit: DistanceUnit,
    ): Double =
        when (unit) {
            DistanceUnit.METER -> value
            DistanceUnit.FOOT -> value * 0.3048
        }

    fun distanceFromMeters(
        meters: Double,
        unit: DistanceUnit,
    ): Double =
        when (unit) {
            DistanceUnit.METER -> meters
            DistanceUnit.FOOT -> meters / 0.3048
        }
}
