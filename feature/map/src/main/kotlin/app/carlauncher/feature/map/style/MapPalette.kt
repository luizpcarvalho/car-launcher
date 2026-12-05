package app.carlauncher.feature.map.style

/** Cores do basemap para os dois temas (Etapa 7, tarefa 7.6). */
data class MapPalette(
    val background: String,
    val land: String,
    val ocean: String,
    val water: String,
    val waterLine: String,
    val park: String,
    val forest: String,
    val building: String,
    val roadCasing: String,
    val roadMajor: String,
    val roadMinor: String,
    val roadPath: String,
    val boundary: String,
    val label: String,
    val labelHalo: String,
    val poiLabel: String,
)

val LightPalette =
    MapPalette(
        background = "#aad3df",
        land = "#f2efe9",
        ocean = "#aad3df",
        water = "#a5c8e8",
        waterLine = "#7fb2dd",
        park = "#c8e6c9",
        forest = "#a5d6a7",
        building = "#d8d2c8",
        roadCasing = "#efe9df",
        roadMajor = "#ffffff",
        roadMinor = "#f7f4ee",
        roadPath = "#e8e2d5",
        boundary = "#b8b2a4",
        label = "#4a4238",
        labelHalo = "#f7f4ee",
        poiLabel = "#5d564a",
    )

val DarkPalette =
    MapPalette(
        background = "#16202b",
        land = "#1e2a36",
        ocean = "#16202b",
        water = "#22405c",
        waterLine = "#3a6484",
        park = "#1f3a2a",
        forest = "#173325",
        building = "#2c3a48",
        roadCasing = "#0d141b",
        roadMajor = "#8fa3b8",
        roadMinor = "#5d7186",
        roadPath = "#3d4c5c",
        boundary = "#3a4a5c",
        label = "#d7dee6",
        labelHalo = "#101820",
        poiLabel = "#aebdca",
    )
