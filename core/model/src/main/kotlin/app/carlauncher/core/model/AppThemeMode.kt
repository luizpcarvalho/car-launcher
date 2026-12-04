package app.carlauncher.core.model

/** Modo de tema do app (Etapa 5, tarefa 5.6). */
enum class AppThemeMode {
    /** Claro ou escuro conforme o sistema. */
    SYSTEM,

    /** Claro fixo. */
    LIGHT,

    /** Escuro fixo. */
    DARK,

    /** Automatico por nascer/pôr do sol ([SunCalc]). */
    AUTO_SUNCALC,
}
