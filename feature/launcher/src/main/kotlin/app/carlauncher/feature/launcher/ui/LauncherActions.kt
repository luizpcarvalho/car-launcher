package app.carlauncher.feature.launcher.ui

/** Callbacks de navegacao da HOME (agrupados p/ detekt). */
data class LauncherActions(
    val onOpenSettings: () -> Unit,
    val onOpenPlayer: () -> Unit,
    val onOpenMap: () -> Unit,
    val onOpenNavigate: () -> Unit,
    val onOpenSearch: () -> Unit,
    val onOpenApps: () -> Unit,
)
