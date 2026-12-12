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

/** Atribuicoes exigidas pela regra 11 (OSM/ODbL, Organic Maps, fontes). */
private val LICENSES =
    listOf(
        "OpenStreetMap" to "Dados © OpenStreetMap contributors — ODbL 1.0 (openstreetmap.org/copyright)",
        "Organic Maps" to "Mapa, busca e roteamento offline — MIT (github.com/organicmaps/organicmaps)",
        "Noto Sans" to "Fonte de glifos do mapa — SIL Open Font License 1.1",
        "sherpa-onnx" to "Inferência de voz offline — Apache License 2.0",
        "piper-phonemize" to "Conversão fonética — MIT License",
        "Piper pt-BR (faber-medium)" to "Modelo de voz — MIT License",
        "eSpeak NG data" to "Dados de pronúncia — GNU General Public License v3.0",
    )
