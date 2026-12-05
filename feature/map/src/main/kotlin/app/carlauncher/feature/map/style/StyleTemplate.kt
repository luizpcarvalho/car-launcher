package app.carlauncher.feature.map.style

/**
 * Substituicao pura dos placeholders do estilo (`light.json`/`dark.json`
 * do pacote, ver tools/data-pipeline/styles/): `{{PMTILES_URL}}`,
 * `{{GLYPHS_URL}}` e `{{SPRITE_URL}}`.
 */
object StyleTemplate {
    const val PMTILES_PLACEHOLDER = "{{PMTILES_URL}}"
    const val GLYPHS_PLACEHOLDER = "{{GLYPHS_URL}}"
    const val SPRITE_PLACEHOLDER = "{{SPRITE_URL}}"

    fun render(
        template: String,
        pmtilesUrl: String,
        glyphsUrl: String,
        spriteUrl: String,
    ): String =
        template
            .replace(PMTILES_PLACEHOLDER, pmtilesUrl)
            .replace(GLYPHS_PLACEHOLDER, glyphsUrl)
            .replace(SPRITE_PLACEHOLDER, spriteUrl)
}
