package app.carlauncher.feature.launcher.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.launcher.R
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Barra de status propria do launcher (tarefa 2.6): hora 24h, Wi-Fi e
 * Bluetooth quando existirem/permissoes permitirem, e controle de volume.
 */
@Composable
fun StatusBar(
    onOpenSettings: () -> Unit,
    onOpenMap: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
) {
    val context = LocalContext.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusClock()
        Spacer(Modifier.weight(1f))
        WifiStatus(context)
        BluetoothStatus(context)
        VolumeControls(context)
        CarIconButton(onClick = onOpenSearch) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = stringResource(R.string.status_open_search),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        CarIconButton(onClick = onOpenMap) {
            Icon(
                imageVector = Icons.Default.Map,
                contentDescription = stringResource(R.string.status_open_map),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        CarIconButton(onClick = onOpenSettings) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = stringResource(R.string.status_open_settings),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun StatusClock() {
    val time by
        produceState(initialValue = "") {
            while (true) {
                value = LocalTime.now().format(timeFormatter)
                delay(1_000)
            }
        }
    Text(
        text = time,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 8.dp),
    )
}

@Composable
private fun WifiStatus(context: Context) {
    val connected by
        produceState(initialValue = false) {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@produceState
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        value = hasWifiTransport(cm, network)
                    }

                    override fun onLost(network: Network) {
                        value = hasWifiTransport(cm, cm.activeNetwork)
                    }
                }
            val request =
                NetworkRequest
                    .Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .build()
            runCatching { cm.registerNetworkCallback(request, callback) }
            value = hasWifiTransport(cm, cm.activeNetwork)
            awaitCancellation()
        }
    Icon(
        imageVector = if (connected) Icons.Default.Wifi else Icons.Default.WifiOff,
        contentDescription =
            stringResource(
                if (connected) R.string.status_wifi_on else R.string.status_wifi_off,
            ),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

private fun hasWifiTransport(
    cm: ConnectivityManager,
    network: Network?,
): Boolean =
    network
        ?.let { cm.getNetworkCapabilities(it) }
        ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

@Composable
private fun BluetoothStatus(context: Context) {
    val enabled by
        produceState(initialValue = false) {
            while (true) {
                value = bluetoothEnabled(context)
                delay(5_000)
            }
        }
    if (enabled) {
        Icon(
            imageVector = Icons.Default.Bluetooth,
            contentDescription = stringResource(R.string.status_bluetooth_on),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Suppress("DEPRECATION")
private fun bluetoothEnabled(context: Context): Boolean {
    if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) !=
        PackageManager.PERMISSION_GRANTED
    ) {
        return false
    }
    return BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
}

@Composable
private fun VolumeControls(context: Context) {
    val audioManager =
        remember(context) { context.getSystemService(AudioManager::class.java) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        CarIconButton(
            onClick = {
                audioManager?.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_LOWER,
                    0,
                )
            },
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeDown,
                contentDescription = stringResource(R.string.status_volume_down),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        CarIconButton(
            onClick = {
                audioManager?.adjustStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    AudioManager.ADJUST_RAISE,
                    0,
                )
            },
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = stringResource(R.string.status_volume_up),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
