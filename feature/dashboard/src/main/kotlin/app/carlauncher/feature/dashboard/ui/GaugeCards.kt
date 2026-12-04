package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.carlauncher.feature.dashboard.R
import app.carlauncher.feature.dashboard.data.Tilt
import java.util.Locale

@Composable
internal fun CompassContent(headingDeg: Float?) {
    Column {
        Text(
            text = headingDeg?.let { "${it.toInt()}°" } ?: "—",
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = headingDeg?.let { cardinalLabel(it) } ?: "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun cardinalLabel(deg: Float): String {
    val cardinals =
        listOf(
            R.string.cardinal_n,
            R.string.cardinal_ne,
            R.string.cardinal_e,
            R.string.cardinal_se,
            R.string.cardinal_s,
            R.string.cardinal_so,
            R.string.cardinal_o,
            R.string.cardinal_no,
        )
    val index = ((deg + 22.5f) / 45f).toInt() % 8
    return stringResource(cardinals[index])
}

@Composable
internal fun InclinometerContent(tilt: Tilt?) {
    Column {
        Text(
            text = tilt?.let { "P ${"%.1f".format(Locale.US, it.pitchDeg)}°" } ?: "—",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = tilt?.let { "R ${"%.1f".format(Locale.US, it.rollDeg)}°" } ?: "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun GForceContent(gForce: Float?) {
    Column {
        Text(
            text = gForce?.let { "${"%.2f".format(Locale.US, it)} g" } ?: "—",
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(R.string.gforce_label),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun AltitudeContent(altitudeM: Double?) {
    Column {
        Text(
            text = altitudeM?.let { "${it.toInt()} m" } ?: "—",
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = stringResource(R.string.altitude_label),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
