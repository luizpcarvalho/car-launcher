package app.carlauncher.core.model

/** Tema do mapa Organic Maps, independente do tema do app. */
enum class MapThemeMode {
    /** segue o tema efetivo do app (claro/escuro/suncalc). */
    AUTO,

    /** mapa claro fixo. */
    LIGHT,

    /** mapa escuro fixo. */
    DARK,
}
