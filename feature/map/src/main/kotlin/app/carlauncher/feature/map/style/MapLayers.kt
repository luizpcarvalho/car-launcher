package app.carlauncher.feature.map.style

import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer

private const val SOURCE = "protomaps"

/** Font-stacks sanitizados (sem espaco) — ver MapStyleProvider.ensureFontsDir. */
private const val FONT_STACK = "NotoSansMedium"
private const val FONT_STACK_REGULAR = "NotoSansRegular"

private val NAME_PT =
    Expression.coalesce(
        Expression.get("name:pt"),
        Expression.get("name"),
        Expression.get("name:en"),
        Expression.literal(""),
    )

// `Expression.in` com literal de array derruba o setFilter nativo do
// MapLibre 13.8 (SIGSEGV em Layer::setFilter) — `any` de `eq` e equivalente.
@Suppress("SpreadOperator") // Expression.any so aceita vararg
private fun fieldIs(
    field: String,
    values: List<String>,
): Expression =
    Expression.any(
        *values.map { Expression.eq(Expression.get(field), it) }.toTypedArray(),
    )

private fun kindIs(kinds: List<String>): Expression = fieldIs("kind", kinds)

private fun kindDetailIs(details: List<String>): Expression = fieldIs("kind_detail", details)

private fun kindIs(vararg kinds: String): Expression = kindIs(kinds.toList())

/** `kind_detail` de POIs que possuem sprite na basemap-assets (pack/sprites). */
private val POI_SPRITE_KINDS =
    listOf(
        "aerodrome",
        "animal",
        "artwork",
        "attraction",
        "bar",
        "beach",
        "beauty",
        "bench",
        "books",
        "building",
        "bus_stop",
        "cafe",
        "clothes",
        "convenience",
        "drinking_water",
        "electronics",
        "fast_food",
        "ferry_terminal",
        "forest",
        "garden",
        "library",
        "marina",
        "museum",
        "park",
        "peak",
        "post_office",
        "restaurant",
        "school",
        "stadium",
        "supermarket",
        "theatre",
        "toilets",
        "townspot",
        "train_station",
        "university",
        "zoo",
    )

/**
 * Camadas do basemap Protomaps (schema v4: earth, landcover, landuse,
 * water, boundaries, roads, buildings, places, pois) — Etapa 7.
 * Adicionadas em codigo para trocar de tema sem recarregar o estilo.
 */
fun Style.addBasemapLayers(palette: MapPalette) {
    addLandLayers(palette)
    addWaterLayers(palette)
    addRoadSurfaceLayers(palette)
    addRoadDetailLayers(palette)
    addLabelAndPoiLayers(palette)
}

private fun Style.addLandLayers(palette: MapPalette) {
    // 1. oceano/fundo
    addLayer(
        BackgroundLayer("basemap-background").withProperties(
            PropertyFactory.backgroundColor(palette.background),
        ),
    )

    // 2. terra
    addLayer(
        FillLayer("basemap-earth", SOURCE)
            .withSourceLayer("earth")
            .withFilter(Expression.eq(Expression.get("kind"), "earth"))
            .withProperties(PropertyFactory.fillColor(palette.land)),
    )

    // 3. cobertura vegetal
    addLayer(
        FillLayer("basemap-landcover", SOURCE)
            .withSourceLayer("landcover")
            .withProperties(
                PropertyFactory.fillColor(
                    Expression.match(
                        Expression.get("kind"),
                        Expression.literal(palette.land),
                        Expression.stop("forest", palette.forest),
                        Expression.stop("glacier", palette.land),
                        Expression.stop("barren", palette.park),
                        Expression.stop("grassland", palette.park),
                        Expression.stop("scrub", palette.park),
                        Expression.stop("urban_area", palette.land),
                        Expression.stop("farmland", palette.land),
                    ),
                ),
            ),
    )

    // 4. uso do solo
    addLayer(
        FillLayer("basemap-landuse", SOURCE)
            .withSourceLayer("landuse")
            .withProperties(
                PropertyFactory.fillColor(
                    Expression.match(
                        Expression.get("kind"),
                        Expression.literal(palette.land),
                        Expression.stop("park", palette.park),
                        Expression.stop("garden", palette.park),
                        Expression.stop("forest", palette.forest),
                        Expression.stop("beach", palette.water),
                        Expression.stop("cemetery", palette.park),
                        Expression.stop("golf_course", palette.park),
                        Expression.stop("pitch", palette.park),
                        Expression.stop("playground", palette.park),
                        Expression.stop("recreation_ground", palette.park),
                        Expression.stop("meadow", palette.park),
                        Expression.stop("village_green", palette.park),
                        Expression.stop("wetland", palette.water),
                        Expression.stop("reservoir", palette.water),
                        Expression.stop("basin", palette.water),
                    ),
                ),
            ),
    )

    // 5. limites administrativos
    addLayer(
        LineLayer("basemap-boundaries", SOURCE)
            .withSourceLayer("boundaries")
            .withFilter(kindIs(listOf("country", "region")))
            .withProperties(
                PropertyFactory.lineColor(palette.boundary),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.exponential(1.5),
                        Expression.zoom(),
                        Expression.stop(4, 0.5f),
                        Expression.stop(8, 1.0f),
                    ),
                ),
                PropertyFactory.lineOpacity(0.7f),
            ),
    )
}

private fun Style.addWaterLayers(palette: MapPalette) {
    // 6. agua (poligonos)
    addLayer(
        FillLayer("basemap-water", SOURCE)
            .withSourceLayer("water")
            .withProperties(
                PropertyFactory.fillColor(
                    Expression.match(
                        Expression.get("kind"),
                        Expression.literal(palette.water),
                        Expression.stop("ocean", palette.ocean),
                    ),
                ),
            ),
    )

    // 7. rios/canais (linhas dentro da camada water)
    addLayer(
        LineLayer("basemap-waterways", SOURCE)
            .withSourceLayer("water")
            .withFilter(kindDetailIs(listOf("river", "stream", "canal", "drain", "dock")))
            .withProperties(
                PropertyFactory.lineColor(palette.waterLine),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.exponential(1.5),
                        Expression.zoom(),
                        Expression.stop(10, 0.5f),
                        Expression.stop(15, 2.5f),
                    ),
                ),
            ),
    )
}

private fun Style.addRoadSurfaceLayers(palette: MapPalette) {
    // 8. casing das estradas
    addLayer(
        LineLayer("basemap-roads-casing", SOURCE)
            .withSourceLayer("roads")
            .withFilter(kindIs(listOf("major_road", "minor_road")))
            .withProperties(
                PropertyFactory.lineColor(palette.roadCasing),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.exponential(1.4),
                        Expression.zoom(),
                        Expression.stop(10, 1.5f),
                        Expression.stop(15, 7.0f),
                    ),
                ),
            ),
    )

    // 9. estradas principais
    addLayer(
        LineLayer("basemap-roads-major", SOURCE)
            .withSourceLayer("roads")
            .withFilter(
                Expression.all(
                    Expression.eq(Expression.get("kind"), "major_road"),
                    Expression.neq(Expression.get("is_bridge"), true),
                ),
            ).withProperties(
                PropertyFactory.lineColor(palette.roadMajor),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.exponential(1.4),
                        Expression.zoom(),
                        Expression.stop(9, 1.0f),
                        Expression.stop(12, 2.5f),
                        Expression.stop(15, 6.0f),
                    ),
                ),
            ),
    )

    // 10. estradas secundarias
    addLayer(
        LineLayer("basemap-roads-minor", SOURCE)
            .withSourceLayer("roads")
            .withFilter(
                Expression.all(
                    Expression.eq(Expression.get("kind"), "minor_road"),
                    Expression.neq(Expression.get("is_bridge"), true),
                ),
            ).withProperties(
                PropertyFactory.lineColor(palette.roadMinor),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.exponential(1.4),
                        Expression.zoom(),
                        Expression.stop(12, 0.8f),
                        Expression.stop(15, 4.0f),
                    ),
                ),
            ),
    )
}

private fun Style.addRoadDetailLayers(palette: MapPalette) {
    // 11. caminhos/trilhas/balsas
    addLayer(
        LineLayer("basemap-roads-path", SOURCE)
            .withSourceLayer("roads")
            .withFilter(kindIs(listOf("path", "aerialway", "ferry")))
            .withProperties(
                PropertyFactory.lineColor(palette.roadPath),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.exponential(1.4),
                        Expression.zoom(),
                        Expression.stop(13, 0.6f),
                        Expression.stop(16, 1.8f),
                    ),
                ),
                PropertyFactory.lineDasharray(arrayOf(1.5f, 1.0f)),
            ),
    )

    // 12. ferrovias
    addLayer(
        LineLayer("basemap-rail", SOURCE)
            .withSourceLayer("roads")
            .withFilter(Expression.eq(Expression.get("kind"), "rail"))
            .withProperties(
                PropertyFactory.lineColor(palette.boundary),
                PropertyFactory.lineWidth(1.0f),
                PropertyFactory.lineOpacity(0.5f),
            ),
    )

    // 13. pontes por cima das demais vias
    addLayer(
        LineLayer("basemap-roads-bridge", SOURCE)
            .withSourceLayer("roads")
            .withFilter(Expression.eq(Expression.get("is_bridge"), true))
            .withProperties(
                PropertyFactory.lineColor(palette.roadMinor),
                PropertyFactory.lineWidth(
                    Expression.interpolate(
                        Expression.exponential(1.4),
                        Expression.zoom(),
                        Expression.stop(12, 1.5f),
                        Expression.stop(15, 5.0f),
                    ),
                ),
            ),
    )

    // 14. nomes de estradas
    addLayer(
        SymbolLayer("basemap-road-labels", SOURCE)
            .withSourceLayer("roads")
            .withFilter(kindIs(listOf("major_road", "minor_road")))
            .withProperties(
                PropertyFactory.textField(NAME_PT),
                PropertyFactory.textFont(arrayOf(FONT_STACK)),
                PropertyFactory.textSize(
                    Expression.interpolate(
                        Expression.exponential(1.3),
                        Expression.zoom(),
                        Expression.stop(12, 9f),
                        Expression.stop(15, 12f),
                    ),
                ),
                PropertyFactory.textColor(palette.label),
                PropertyFactory.textHaloColor(palette.labelHalo),
                PropertyFactory.textHaloWidth(1.2f),
                PropertyFactory.textVariableAnchor(
                    arrayOf("top", "bottom", "left", "right"),
                ),
                PropertyFactory.textPadding(4f),
            ),
    )
}

private fun Style.addLabelAndPoiLayers(palette: MapPalette) {
    // 15. edificios (zoom urbano)
    addLayer(
        FillLayer("basemap-buildings", SOURCE)
            .withSourceLayer("buildings")
            .also { it.minZoom = 14f }
            .withProperties(
                PropertyFactory.fillColor(palette.building),
                PropertyFactory.fillOutlineColor("rgba(0,0,0,0.08)"),
            ),
    )

    // 16. nomes de lugares
    addLayer(
        SymbolLayer("basemap-place-labels", SOURCE)
            .withSourceLayer("places")
            .withProperties(
                PropertyFactory.textField(NAME_PT),
                PropertyFactory.textFont(arrayOf(FONT_STACK)),
                PropertyFactory.textSize(
                    Expression.match(
                        Expression.get("kind_detail"),
                        Expression.literal(8f),
                        Expression.stop("city", 14f),
                        Expression.stop("town", 12f),
                        Expression.stop("village", 11f),
                        Expression.stop("suburb", 10f),
                        Expression.stop("neighbourhood", 9f),
                        Expression.stop("quarter", 9f),
                        Expression.stop("locality", 9f),
                    ),
                ),
                PropertyFactory.textColor(palette.label),
                PropertyFactory.textHaloColor(palette.labelHalo),
                PropertyFactory.textHaloWidth(1.5f),
                PropertyFactory.textTransform("uppercase"),
                PropertyFactory.textLetterSpacing(0.05f),
            ),
    )

    // 17. icones de POIs (somente os que tem sprite)
    addLayer(
        SymbolLayer("basemap-pois", SOURCE)
            .withSourceLayer("pois")
            .withFilter(kindDetailIs(POI_SPRITE_KINDS))
            .withProperties(
                PropertyFactory.iconImage(Expression.get("kind_detail")),
                PropertyFactory.iconSize(
                    Expression.interpolate(
                        Expression.exponential(1.4),
                        Expression.zoom(),
                        Expression.stop(11, 0.5f),
                        Expression.stop(15, 0.9f),
                    ),
                ),
                PropertyFactory.iconAllowOverlap(false),
                PropertyFactory.iconIgnorePlacement(false),
            ),
    )

    // 18. nomes de POIs em zoom alto
    addLayer(
        SymbolLayer("basemap-poi-labels", SOURCE)
            .withSourceLayer("pois")
            .also { it.minZoom = 15f }
            .withFilter(
                Expression.any(
                    Expression.has("name:pt"),
                    Expression.has("name"),
                    Expression.has("name:en"),
                ),
            ).withProperties(
                PropertyFactory.textField(NAME_PT),
                PropertyFactory.textFont(arrayOf(FONT_STACK_REGULAR)),
                PropertyFactory.textSize(10f),
                PropertyFactory.textColor(palette.poiLabel),
                PropertyFactory.textHaloColor(palette.labelHalo),
                PropertyFactory.textHaloWidth(1.0f),
                PropertyFactory.textOffset(arrayOf(0f, 1.2f)),
                PropertyFactory.textAnchor("top"),
            ),
    )
}
