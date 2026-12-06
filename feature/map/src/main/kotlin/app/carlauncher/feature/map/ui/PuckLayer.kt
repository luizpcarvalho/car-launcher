package app.carlauncher.feature.map.ui

import android.graphics.Bitmap
import app.carlauncher.core.model.LatLon
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

const val PUCK_SOURCE = "vehicle-puck"
private const val PUCK_LAYER = "vehicle-puck-layer"
private const val PUCK_IMAGE = "vehicle-puck-icon"
private const val PUCK_ICON_SIZE = 0.6f

/**
 * Puck do veiculo como `SymbolLayer` + `GeoJsonSource` dentro do estilo
 * (pos-teste no emulador): `Marker` do MapLibre e descartado a cada
 * `setStyle` — e o estilo e recarregado na troca de tema e a cada
 * atualizacao de geometria de rota — entao a seta nunca aparecia. A
 * camada e recriada junto com o estilo e a posicao/rotacao chega via
 * GeoJSON (`bearing`), o que tambem da rotacao suave sem cache de icons.
 */
fun Style.addPuckLayer(puckBitmap: Bitmap) {
    addImage(PUCK_IMAGE, puckBitmap)
    addSource(GeoJsonSource(PUCK_SOURCE, FeatureCollection.fromFeatures(emptyList())))
    addLayer(
        SymbolLayer(PUCK_LAYER, PUCK_SOURCE).withProperties(
            PropertyFactory.iconImage(PUCK_IMAGE),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconRotate(Expression.get("bearing")),
            PropertyFactory.iconSize(PUCK_ICON_SIZE),
        ),
    )
}

/** Atualiza posicao e rumo do puck; sem posicao, esvazia a fonte. */
fun updatePuck(
    map: MapLibreMap?,
    position: LatLon?,
    bearingDeg: Double?,
) {
    val source = map?.style?.getSourceAs<GeoJsonSource>(PUCK_SOURCE) ?: return
    if (position == null) {
        source.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        return
    }
    val feature =
        Feature
            .fromGeometry(Point.fromLngLat(position.lon, position.lat))
            .apply { addNumberProperty("bearing", bearingDeg ?: 0.0) }
    source.setGeoJson(FeatureCollection.fromFeature(feature))
}
