package app.carlauncher.feature.launcher.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.launcher.LauncherViewModel
import app.carlauncher.feature.launcher.R
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

/**
 * Barra de status propria do launcher, ancorada na base da home
 * (abaixo de todos os cards): Wi-Fi/Bluetooth e volume a esquerda;
 * mapa e configuracoes a direita.
 */
@Composable
fun StatusBar(
    onOpenSettings: () -> Unit,
    onOpenMap: () -> Unit = {},
) {
    val viewModel: LauncherViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAddFavorite by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Fundo opaco: sem ele os icones renderizam sobre o papel de parede e
    // perdem contraste quando o tema claro usa cores escuras.
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WifiStatus(context)
            BluetoothStatus(context)
            GpsStatusIcon(context)
            VolumeControls(context)
            state.dockApps.take(4).forEach { app ->
                CarIconButton(onClick = { viewModel.launch(app) }) {
                    Text(app.label.take(1), color = MaterialTheme.colorScheme.onSurface)
                }
            }
            if (state.canAddMoreFavorites) {
                CarIconButton(onClick = { showAddFavorite = true }) {
                    Text("+", color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Spacer(Modifier.weight(1f))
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
    if (showAddFavorite) {
        AlertDialog(
            onDismissRequest = { showAddFavorite = false },
            title = { Text(stringResource(R.string.favorite_add_title)) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    items(state.allLaunchableApps.filterNot { app -> state.favoriteKeys.contains(app.key) }) { app ->
                        TextButton(onClick = {
                            viewModel.addFavorite(app)
                            showAddFavorite = false
                        }) {
                            Text(app.label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showAddFavorite = false },
                ) { Text(stringResource(R.string.favorite_close)) }
            },
        )
    }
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
        tint = MaterialTheme.colorScheme.onSurface,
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
            tint = MaterialTheme.colorScheme.onSurface,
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

/**
 * Status do GPS do sistema (provider ligado + permissao de localizacao),
 * independente do pipeline de fixes do dashboard — que so roda com a
 * home visivel. Polling de 5 s como o Bluetooth: o toggle do GPS muda
 * raramente.
 */
@Composable
private fun GpsStatusIcon(context: Context) {
    val enabled by
        produceState(initialValue = false) {
            while (true) {
                value = gpsEnabled(context)
                delay(5_000)
            }
        }
    Icon(
        imageVector = if (enabled) Icons.Default.LocationOn else Icons.Default.LocationOff,
        contentDescription =
            stringResource(
                if (enabled) R.string.status_gps_on else R.string.status_gps_off,
            ),
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

private fun gpsEnabled(context: Context): Boolean {
    val locationManager =
        context.getSystemService(LocationManager::class.java) ?: return false
    val permitted =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    return permitted && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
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
