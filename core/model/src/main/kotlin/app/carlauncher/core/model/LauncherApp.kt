package app.carlauncher.core.model

/**
 * App instalavel exibido na grade do launcher (Etapa 2).
 *
 * Modelo puro (JVM): nao carrega [android.graphics.drawable.Drawable] nem
 * [android.content.ComponentName]. O icone e resolvido na camada Android
 * ([app.carlauncher.feature.launcher.data.LauncherRepository.iconFor]) e a
 * inicializacao usa [packageName] + [className] com
 * `packageManager.getLaunchIntentForPackage`.
 */
data class LauncherApp(
    val packageName: String,
    /** Rotulo exibido (ja resolvido, pt-BR vem do proprio app). */
    val label: String,
    /** Classe da Activity LAUNCHER, quando conhecida (atalho manual). */
    val className: String? = null,
) {
    /** Chave estavel para favoritos, ocultos e estatisticas de uso. */
    val key: String get() = if (className != null) "$packageName/$className" else packageName
}

/** Ordenacao da grade de apps (RF-02, tarefa 2.3). */
enum class AppSortMode {
    ALPHABETICAL,
    MOST_USED,
    RECENT,
}

/** Estatistica de uso coletada pelo proprio launcher (sem UsageStatsManager). */
data class AppUsage(
    val packageName: String,
    val launchCount: Int,
    val lastLaunchedAtMs: Long,
)
