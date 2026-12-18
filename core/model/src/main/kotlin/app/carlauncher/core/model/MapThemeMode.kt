package app.carlauncher.core.model

/** Tema do mapa Organic Maps, independente do tema do app. */
enum class MapThemeMode {
    /** segue o tema efetivo do app (claro/escuro/suncalc). */
    AUTO,

    /** mapa claro fixo. */
    LIGHT,

    /** mapa escuro fixo. */
    DARK,

    /**
     * claro em manha/tarde e escuro em noite/madrugada, pelas faixas
     * fixas de TimeOfDay (core:common) — antes uma toggle avulsa das
     * configuracoes, integrada ao seletor de tema em dez/2026.
     */
    TIME_OF_DAY,
}
