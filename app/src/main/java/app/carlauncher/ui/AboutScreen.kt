package app.carlauncher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.AboutUiState
import app.carlauncher.AboutViewModel
import app.carlauncher.R
import app.carlauncher.core.model.MapPackState
import app.carlauncher.core.ui.components.CarCard
import app.carlauncher.core.ui.components.CarIconButton

/**
 * Tela "Sobre" (Etapa 14, tarefa 14.3): versao, pacote de mapas e
 * atribuicoes de licenca exigidas pela regra 11 da secao 4 do spec.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    viewModel: AboutViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about_title)) },
                navigationIcon = {
                    CarIconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.about_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                AboutVersionCard(state)
            }
            item {
                AboutMapPackCard(state.mapPack)
            }
            item {
                AboutLicensesCard()
            }
        }
    }
}

@Composable
private fun AboutVersionCard(state: AboutUiState) {
    CarCard {
        Text(
            text = stringResource(R.string.about_version, state.versionName, state.versionCode),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun AboutMapPackCard(mapPack: MapPackState) {
    val description =
        when (mapPack) {
            is MapPackState.Ready ->
                stringResource(
                    R.string.about_map_pack_ready,
                    mapPack.manifest.regionName,
                    mapPack.manifest.osmExtractDate,
                )
            MapPackState.Missing -> stringResource(R.string.about_map_pack_missing)
            is MapPackState.Importing -> stringResource(R.string.about_map_pack_working)
            is MapPackState.Verifying -> stringResource(R.string.about_map_pack_working)
            is MapPackState.Corrupt -> stringResource(R.string.about_map_pack_corrupt)
        }
    CarCard {
        Text(
            text = stringResource(R.string.about_map_pack_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun AboutLicensesCard() {
    CarCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.about_licenses_title),
            style = MaterialTheme.typography.titleMedium,
        )
        LICENSES.forEach { (name, license) ->
            Column(modifier = Modifier.padding(top = 8.dp)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = license,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** Atribuicoes exigidas pela regra 11 (OSM/ODbL, Protomaps, MapLibre, Valhalla, Ferrostar, fontes). */
private val LICENSES =
    listOf(
        "OpenStreetMap" to "Dados © OpenStreetMap contributors — ODbL 1.0 (openstreetmap.org/copyright)",
        "Protomaps" to "Estilos basemap derivados — MIT (github.com/protomaps/basemaps)",
        "MapLibre GL" to "MapLibre Native — BSD-2-Clause (maplibre.org)",
        "Valhalla" to "Motor de rotas — MIT (github.com/valhalla/valhalla)",
        "Ferrostar" to "Motor de navegação — MIT (github.com/stadiamaps/ferrostar)",
        "Noto Sans" to "Fonte de glifos do mapa — SIL Open Font License 1.1",
        "valhalla-mobile" to "Binding Android do Valhalla — MIT (github.com/rallista/valhalla-mobile)",
    )
