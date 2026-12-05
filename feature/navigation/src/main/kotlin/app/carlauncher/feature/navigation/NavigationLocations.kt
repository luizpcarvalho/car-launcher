package app.carlauncher.feature.navigation

import app.carlauncher.core.model.LatLon
import uniffi.ferrostar.GeographicCoordinate
import uniffi.ferrostar.UserLocation
import uniffi.ferrostar.Waypoint
import uniffi.ferrostar.WaypointKind
import java.time.Instant
import kotlin.math.roundToInt

/** Localizacao GPS do `LocationSource` no formato `UserLocation` do Ferrostar. */
internal fun android.location.Location.toUserLocation(): UserLocation =
    UserLocation(
        coordinates = GeographicCoordinate(latitude, longitude),
        horizontalAccuracy = accuracy.toDouble(),
        courseOverGround =
            if (hasBearing()) {
                uniffi.ferrostar.CourseOverGround(
                    (bearing * 10).roundToInt().toUShort(),
                    intArrayOf(0)[0].toUShort(),
                )
            } else {
                null
            },
        timestamp = Instant.ofEpochMilli(time),
        speed = uniffi.ferrostar.Speed(speed.toDouble(), null),
    )

internal fun LatLon.toWaypoint(): Waypoint =
    Waypoint(
        coordinate = GeographicCoordinate(lat, lon),
        kind = WaypointKind.BREAK,
        properties = ByteArray(0),
    )

/** Localizacao inicial do simulador antes do primeiro fix real. */
internal fun fallbackLocation(): android.location.Location =
    android.location.Location("carlauncher-gps").apply {
        latitude = -19.9167
        longitude = -43.9345
    }
