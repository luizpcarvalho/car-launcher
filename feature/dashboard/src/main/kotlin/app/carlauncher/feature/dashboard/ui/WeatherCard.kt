package app.carlauncher.feature.dashboard.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.carlauncher.core.common.weather.WEATHER_ZONE_ID
import app.carlauncher.core.common.weather.WeatherCondition
import app.carlauncher.feature.dashboard.DashboardUiState
import app.carlauncher.feature.dashboard.R
import app.carlauncher.feature.dashboard.data.WeatherDisplay
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Sombra sutil dos textos menores para leitura sobre a arte do fundo. */
private val WeatherTextShadow =
    Shadow(
        color = Color.Black.copy(alpha = 0.6f),
        offset = Offset(0f, 1f),
        blurRadius = 3f,
    )

/** Fundo tematico do card de clima; null = fundo neutro do card. */
internal fun weatherBackgroundRes(
    condition: WeatherCondition?,
    isDay: Boolean?,
): Int? {
    if (condition == null || isDay == null) return null
    return when (condition) {
        WeatherCondition.CLEAR ->
            if (isDay) R.drawable.weather_clear_day else R.drawable.weather_clear_night
        WeatherCondition.PARTLY_CLOUDY ->
            if (isDay) R.drawable.weather_partly_cloudy_day else R.drawable.weather_partly_cloudy_night
        WeatherCondition.CLOUDY ->
            if (isDay) R.drawable.weather_cloudy_day else R.drawable.weather_cloudy_night
        WeatherCondition.FOG ->
            if (isDay) R.drawable.weather_fog_day else R.drawable.weather_fog_night
        WeatherCondition.DRIZZLE ->
            if (isDay) R.drawable.weather_drizzle_day else R.drawable.weather_drizzle_night
        WeatherCondition.RAIN ->
            if (isDay) R.drawable.weather_rain_day else R.drawable.weather_rain_night
        WeatherCondition.THUNDERSTORM ->
            if (isDay) R.drawable.weather_thunderstorm_day else R.drawable.weather_thunderstorm_night
        WeatherCondition.SNOW ->
            if (isDay) R.drawable.weather_snow_day else R.drawable.weather_snow_night
    }
}

@Composable
internal fun WeatherContent(state: DashboardUiState) {
    val display = state.weather
    val forecast = display?.forecast
    val hour = forecast?.currentHour(state.nowMs)
    val condition = hour?.condition ?: display?.legacy?.currentCondition
    val conditionLabel = condition?.let { weatherConditionLabel(it) }
    val tempC = hour?.tempC ?: display?.legacy?.currentTempC
    val glyph =
        when (condition) {
            WeatherCondition.CLEAR -> "☀"
            WeatherCondition.PARTLY_CLOUDY -> "⛅"
            WeatherCondition.CLOUDY -> "☁"
            WeatherCondition.FOG -> "🌫"
            WeatherCondition.DRIZZLE -> "🌦"
            WeatherCondition.RAIN -> "🌧"
            WeatherCondition.THUNDERSTORM -> "⛈"
            WeatherCondition.SNOW -> "❄"
            null -> "·"
        }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                if (forecast != null) {
                    WeatherLocationLabel(display?.locationName)
                } else {
                    Spacer(Modifier.weight(1f))
                }
                WeatherSideInfo(
                    display = display,
                    nowMs = state.nowMs,
                )
            }
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // Reserva a faixa do rodape (overlay) para o bloco
                        // de condicao nao sobrepor a atribuicao.
                        .padding(
                            bottom = if (forecast != null) 34.dp else 0.dp,
                        ),
                contentAlignment = Alignment.CenterStart,
            ) {
                WeatherNowBlock(
                    glyph = glyph,
                    conditionLabel = conditionLabel,
                    tempC = tempC,
                )
            }
        }
        if (forecast != null) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        // Aproxima a fonte da borda inferior ate igualar a
                        // margem do topo (padding interno do card).
                        .offset(y = 16.dp),
            ) {
                WeatherAttribution()
            }
        }
    }
}

/** Bloco central: glifo + temperatura + condicao logo abaixo. */
@Composable
private fun WeatherNowBlock(
    glyph: String,
    conditionLabel: String?,
    tempC: Double?,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = glyph,
            style =
                MaterialTheme.typography.headlineMedium.copy(
                    shadow = WeatherTextShadow,
                ),
            modifier =
                Modifier.semantics {
                    contentDescription = conditionLabel ?: ""
                },
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                text = tempC?.let { "${it.roundToInt()}°" } ?: "--°",
                style =
                    MaterialTheme.typography.displayLarge.copy(
                        shadow = WeatherTextShadow,
                    ),
                color = Color.White,
            )
            if (conditionLabel != null) {
                Text(
                    text = conditionLabel,
                    style =
                        MaterialTheme.typography.labelLarge.copy(
                            shadow = WeatherTextShadow,
                        ),
                    color = Color.White,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** Localidade no topo esquerdo: pin + nome, ou fallback sem pin. */
@Composable
private fun WeatherLocationLabel(name: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (name != null) {
            Icon(
                imageVector = Icons.Filled.LocationOn,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = name ?: stringResource(R.string.weather_location_unavailable),
            style =
                MaterialTheme.typography.bodyMedium.copy(
                    shadow = WeatherTextShadow,
                ),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Coluna lateral: data e hora corrente empilhadas; cache legado ganha linha extra. */
@Composable
private fun WeatherSideInfo(
    display: WeatherDisplay?,
    nowMs: Long,
) {
    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = formatWeatherDate(nowMs),
            style =
                MaterialTheme.typography.bodyMedium.copy(
                    shadow = WeatherTextShadow,
                ),
            color = Color.White,
        )
        // Relogio corrente: o ticker do dashboard atualiza a cada segundo,
        // entao os minutos mudam sem esperar a virada de hora da previsao.
        Text(
            text = formatWeatherTime(nowMs),
            style =
                MaterialTheme.typography.titleLarge.copy(
                    shadow = WeatherTextShadow,
                ),
            color = Color.White,
        )
        if (display?.forecast == null && display?.legacy != null) {
            Text(
                text =
                    stringResource(
                        R.string.weather_updated_at,
                        formatWeatherTime(display.legacy!!.fetchedAtMs),
                    ),
                style =
                    MaterialTheme.typography.labelMedium.copy(
                        shadow = WeatherTextShadow,
                    ),
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WeatherAttribution() {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AttributionItem(stringResource(R.string.weather_attribution_prefix))
        AttributionItem(
            text = "Open-Meteo",
            onClick = { uriHandler.openUri(OPEN_METEO_URL) },
        )
        AttributionItem("·")
        AttributionItem(
            text = "OpenStreetMap",
            onClick = { uriHandler.openUri(OSM_URL) },
        )
    }
}

/** Item do rodape: alvo de toque de 48dp (quando clicavel) com texto centrado. */
@Composable
private fun AttributionItem(
    text: String,
    onClick: (() -> Unit)? = null,
) {
    Box(
        modifier =
            Modifier
                .heightIn(min = 48.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style =
                MaterialTheme.typography.labelSmall.copy(
                    shadow = WeatherTextShadow,
                ),
            color = Color.White.copy(alpha = 0.65f),
        )
    }
}

private fun formatWeatherTime(epochMs: Long): String =
    DateTimeFormatter
        .ofPattern("HH:mm", Locale.forLanguageTag("pt-BR"))
        .withZone(WEATHER_ZONE_ID)
        .format(Instant.ofEpochMilli(epochMs))

private fun formatWeatherDate(epochMs: Long): String =
    DateTimeFormatter
        .ofPattern("EEE, d MMM", Locale.forLanguageTag("pt-BR"))
        .withZone(WEATHER_ZONE_ID)
        .format(Instant.ofEpochMilli(epochMs))

private const val OPEN_METEO_URL = "https://open-meteo.com"
private const val OSM_URL = "https://www.openstreetmap.org/copyright"

@Composable
private fun weatherConditionLabel(condition: WeatherCondition): String =
    stringResource(
        when (condition) {
            WeatherCondition.CLEAR -> R.string.weather_clear
            WeatherCondition.PARTLY_CLOUDY -> R.string.weather_partly_cloudy
            WeatherCondition.CLOUDY -> R.string.weather_cloudy
            WeatherCondition.FOG -> R.string.weather_fog
            WeatherCondition.DRIZZLE -> R.string.weather_drizzle
            WeatherCondition.RAIN -> R.string.weather_rain
            WeatherCondition.THUNDERSTORM -> R.string.weather_thunderstorm
            WeatherCondition.SNOW -> R.string.weather_snow
        },
    )
