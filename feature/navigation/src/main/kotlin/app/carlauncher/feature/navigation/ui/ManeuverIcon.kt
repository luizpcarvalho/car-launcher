package app.carlauncher.feature.navigation.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddRoad
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import app.carlauncher.core.common.navigation.NavManeuverDirection
import app.carlauncher.core.common.navigation.NavManeuverKind

/** Icone da manobra proxima (Etapa 10, tarefa 10.9). */
@Composable
fun ManeuverIcon(
    kind: NavManeuverKind?,
    direction: NavManeuverDirection?,
    modifier: Modifier = Modifier,
) {
    val (icon, rotation) = maneuverIconFor(kind, direction)
    androidx.compose.material3.Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = modifier.rotate(rotation),
    )
}

private fun maneuverIconFor(
    kind: NavManeuverKind?,
    direction: NavManeuverDirection?,
): Pair<ImageVector, Float> =
    when (kind) {
        NavManeuverKind.ARRIVE -> Icons.Default.Place to 0f
        NavManeuverKind.DEPART -> Icons.Default.MyLocation to 0f
        NavManeuverKind.ROUNDABOUT,
        NavManeuverKind.ROTARY,
        NavManeuverKind.ROUNDABOUT_TURN,
        NavManeuverKind.EXIT_ROUNDABOUT,
        NavManeuverKind.EXIT_ROTARY,
        -> Icons.Default.Sync to 0f
        NavManeuverKind.MERGE -> Icons.Default.CallMerge to 0f
        NavManeuverKind.FORK -> Icons.Default.CallSplit to 0f
        NavManeuverKind.ON_RAMP,
        NavManeuverKind.OFF_RAMP,
        -> Icons.Default.AddRoad to 0f
        NavManeuverKind.END_OF_ROAD,
        NavManeuverKind.TURN,
        NavManeuverKind.NEW_NAME,
        NavManeuverKind.CONTINUE,
        NavManeuverKind.NOTIFICATION,
        NavManeuverKind.UNKNOWN,
        null,
        -> {
            if (direction == NavManeuverDirection.UTURN) {
                Icons.AutoMirrored.Filled.Undo to 0f
            } else {
                Icons.AutoMirrored.Filled.ArrowForward to directionDegrees(direction)
            }
        }
    }

private fun directionDegrees(direction: NavManeuverDirection?): Float =
    when (direction) {
        NavManeuverDirection.SHARP_LEFT -> -135f
        NavManeuverDirection.LEFT -> -90f
        NavManeuverDirection.SLIGHT_LEFT -> -45f
        NavManeuverDirection.SLIGHT_RIGHT -> 45f
        NavManeuverDirection.RIGHT -> 90f
        NavManeuverDirection.SHARP_RIGHT -> 135f
        else -> 0f
    }
