package app.carlauncher.feature.launcher.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.core.data.perf.StartupTimer
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.core.ui.components.CarIconButton
import app.carlauncher.feature.launcher.LauncherViewModel
import app.carlauncher.feature.launcher.R

// Cores fixas do campo de busca (mesmo esquema da busca do mapa OM):
// o TextField M3 e transparente por padrao e o texto digitado ficava
// ilegivel sobre o papel de parede.
private val SearchFieldBackground = Color(0xFFFFFFFF)
private val SearchFieldContent = Color(0xFF191C1E)
private val SearchFieldHint = Color(0xFF41474E)
private val SearchFieldBorder = Color(0xFF71787F)

/**
 * Gaveta de apps do proprio launcher: grade dos apps instalados com
 * busca em tempo real (via [LauncherViewModel]). Abre pelo card de
 * apps da HOME; tocar num app o inicia e volta para a HOME.
 */
@Composable
fun AppsScreen(
    onBack: () -> Unit,
    actions: LauncherActions,
) {
    val viewModel: LauncherViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.isLoading) {
        if (!state.isLoading) StartupTimer.mark("apps_ready")
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        AppsTopBar(
            query = state.query,
            onQueryChange = viewModel::onQueryChange,
            onBack = onBack,
        )
        when {
            state.isLoading -> {
                // weight(1f) mantem a StatusBar ancorada embaixo tambem
                // durante o carregamento — sem ele o texto media ~uma
                // linha e a barra subia ate os apps chegarem.
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.loading_apps),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }

            state.visibleApps.isEmpty() -> {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.no_apps_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(state.iconSize.cellMinDp.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(state.visibleApps, key = { it.key }) { app ->
                        AppCell(
                            app = app,
                            iconSize = state.iconSize.iconDp.dp,
                            onClick = { viewModel.launch(app) },
                            isFavorite = app.key in state.favoriteKeys,
                            onToggleFavorite = { viewModel.toggleFavorite(app) },
                            onHide = { viewModel.setHidden(app, true) },
                            onAppInfo = {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                                        .setData(Uri.parse("package:${app.packageName}")),
                                )
                            },
                            loadIcon = { viewModel.iconFor(app) },
                        )
                    }
                }
            }
        }
        StatusBar(
            onOpenSettings = actions.onOpenSettings,
            onOpenApps = actions.onOpenApps,
        )
    }
}

@Composable
private fun AppsTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            // surfaceContainerHigh destaca o botao no tema escuro sem
            // ficar chamativo no claro.
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            CarIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.apps_back),
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        // Cores fixas do campo de busca: o TextField M3 e transparente
        // por padrao e o texto digitado ficava ilegivel sobre o
        // papel de parede. Fundo branco + texto/icone/cursor escuros
        // garantem contraste nos dois temas.
        val searchColors =
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SearchFieldBackground,
                unfocusedContainerColor = SearchFieldBackground,
                disabledContainerColor = SearchFieldBackground,
                focusedTextColor = SearchFieldContent,
                unfocusedTextColor = SearchFieldContent,
                disabledTextColor = SearchFieldContent,
                cursorColor = SearchFieldContent,
                focusedPlaceholderColor = SearchFieldHint,
                unfocusedPlaceholderColor = SearchFieldHint,
                focusedBorderColor = SearchFieldBorder,
                unfocusedBorderColor = SearchFieldBorder,
                disabledBorderColor = SearchFieldBorder,
                focusedLeadingIconColor = SearchFieldContent,
                unfocusedLeadingIconColor = SearchFieldContent,
                focusedTrailingIconColor = SearchFieldContent,
                unfocusedTrailingIconColor = SearchFieldContent,
            )
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
            singleLine = true,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            colors = searchColors,
            leadingIcon = {
                Icon(imageVector = Icons.Default.Search, contentDescription = null)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.search_clear),
                        )
                    }
                }
            },
        )
    }
}

@Composable
@Suppress("LongParameterList", "LongMethod")
private fun AppCell(
    app: LauncherApp,
    iconSize: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onHide: () -> Unit,
    onAppInfo: () -> Unit,
    loadIcon: suspend () -> android.graphics.drawable.Drawable?,
) {
    var menuOpen by remember(app.key) { mutableStateOf(false) }
    val density = LocalDensity.current
    // Decodifica ja no tamanho exibido: adaptive icons tem intrinseco
    // grande e um bitmap full-res por celula visivel pesa na unidade.
    val bitmap by produceState<ImageBitmap?>(initialValue = null, app.key, iconSize) {
        val px = with(density) { iconSize.roundToPx() }.coerceAtLeast(1)
        value =
            loadIcon()?.let { drawable ->
                drawable.toBitmap(px, px).asImageBitmap()
            }
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier =
            Modifier
                .defaultMinSize(minHeight = 96.dp)
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true }),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            val icon = bitmap
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = app.label,
                    modifier = Modifier.size(iconSize),
                )
            } else {
                // Placeholder enquanto o icone carrega do cache/PM.
                Surface(
                    modifier = Modifier.size(iconSize),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {}
            }
            Text(
                text = app.label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    if (menuOpen) {
        AlertDialog(
            onDismissRequest = { menuOpen = false },
            title = { Text(app.label) },
            text = {
                Column {
                    TextButton(onClick = {
                        onToggleFavorite()
                        menuOpen = false
                    }) {
                        Text(
                            stringResource(if (isFavorite) R.string.app_remove_favorite else R.string.app_add_favorite),
                        )
                    }
                    TextButton(onClick = {
                        onHide()
                        menuOpen = false
                    }) { Text(stringResource(R.string.app_hide)) }
                    TextButton(onClick = {
                        onAppInfo()
                        menuOpen = false
                    }) { Text(stringResource(R.string.app_info)) }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuOpen = false }) {
                    Text(stringResource(R.string.favorite_close))
                }
            },
        )
    }
}
