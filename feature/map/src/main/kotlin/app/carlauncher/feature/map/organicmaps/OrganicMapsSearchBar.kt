package app.carlauncher.feature.map.organicmaps

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.carlauncher.feature.map.R
import app.carlauncher.feature.map.organicmaps.OrganicMapsRoute.Place
import kotlinx.coroutines.delay

private const val SEARCH_DEBOUNCE_MS = 300L

/**
 * Barra de busca de destino do Organic Maps, compartilhada pelo card do
 * dashboard e pela tela cheia.
 *
 * Recolhida mostra um pill "Buscar local"; expandida vira um campo de
 * texto com dropdown de resultados do [OrganicMapsRoute]. Selecionar um
 * resultado ja planeja a rota — a origem e sempre a seta de localizacao.
 */
@Composable
fun OrganicMapsSearchBar(modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val results by OrganicMapsRoute.results.collectAsStateWithLifecycle()
    val searching by OrganicMapsRoute.searching.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(expanded) {
        if (expanded) focusRequester.requestFocus()
    }

    LaunchedEffect(query, expanded) {
        if (!expanded) return@LaunchedEffect
        if (query.isBlank()) {
            OrganicMapsRoute.clearSearch()
            return@LaunchedEffect
        }
        delay(SEARCH_DEBOUNCE_MS)
        OrganicMapsRoute.search(context, query)
    }

    Column(modifier = modifier) {
        if (expanded) {
            ExpandedSearchField(
                query = query,
                onQueryChange = { query = it },
                focusRequester = focusRequester,
                onClose = {
                    query = ""
                    OrganicMapsRoute.clearSearch()
                    expanded = false
                },
            )
            SearchResultsDropdown(
                results = results,
                searching = searching,
                onSelect = { place ->
                    OrganicMapsRoute.selectDestination(place)
                    query = ""
                    expanded = false
                },
            )
        } else {
            CollapsedSearchPill(onClick = { expanded = true })
        }
    }
}

@Composable
private fun CollapsedSearchPill(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 16.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.om_search_open),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

// Cores fixas do campo expandido: o TextField M3 e transparente por
// padrao e o texto digitado ficava direto sobre o mapa. Fundo branco +
// texto/icone/cursor escuros garantem contraste nos dois temas.
private val SearchFieldBackground = Color(0xFFFFFFFF)
private val SearchFieldContent = Color(0xFF191C1E)
private val SearchFieldHint = Color(0xFF41474E)
private val SearchFieldBorder = Color(0xFF71787F)

@Composable
private fun ExpandedSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    onClose: () -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier =
            Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
        singleLine = true,
        placeholder = { Text(stringResource(R.string.om_search_hint)) },
        colors =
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
            ),
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.om_search_close),
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        shape = RoundedCornerShape(12.dp),
    )
}

@Composable
private fun SearchResultsDropdown(
    results: List<Place>,
    searching: Boolean,
    onSelect: (Place) -> Unit,
) {
    if (!searching && results.isEmpty()) return
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
    ) {
        LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
            if (searching) {
                item {
                    Text(
                        text = stringResource(R.string.om_searching),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            items(
                items = results,
                key = { "${it.lat},${it.lon},${it.title}" },
            ) { place ->
                SearchResultRow(place = place, onSelect = onSelect)
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    place: Place,
    onSelect: (Place) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { onSelect(place) }
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = place.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (place.subtitle.isNotEmpty()) {
            Text(
                text = place.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
