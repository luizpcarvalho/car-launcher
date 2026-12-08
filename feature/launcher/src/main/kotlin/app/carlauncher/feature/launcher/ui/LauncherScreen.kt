package app.carlauncher.feature.launcher.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.carlauncher.feature.dashboard.ui.DashboardCardsActions
import app.carlauncher.feature.dashboard.ui.DashboardHomeSection
import timber.log.Timber

/**
 * Tela HOME do launcher (layout Android Auto, pos-teste no emulador):
 * cards do dashboard (mini-mapa ~3/4 + pilha de midia/demais) ocupam
 * toda a area util; a barra de status fica ancorada na base, abaixo de
 * todos os cards.
 *
 * O card de apps abre a gaveta de apps do launcher padrao da unidade
 * (intent HOME), nao uma pagina interna.
 */
@Composable
fun LauncherScreen(
    darkTheme: Boolean,
    actions: LauncherActions,
) {
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            DashboardHomeSection(
                darkTheme = darkTheme,
                modifier = Modifier.fillMaxSize(),
                actions =
                    DashboardCardsActions(
                        onOpenPlayer = actions.onOpenPlayer,
                        onOpenMap = actions.onOpenMap,
                        onOpenNavigate = actions.onOpenNavigate,
                        onOpenAppsDrawer = { openSystemAppDrawer(context) },
                    ),
            )
        }
        StatusBar(
            onOpenSettings = actions.onOpenSettings,
            onOpenMap = actions.onOpenMap,
        )
    }
}

/**
 * Abre a gaveta de apps do launcher padrao da unidade. Como este app
 * tambem e HOME, resolvemos a intent explicitamente para o primeiro
 * pacote HOME diferente do nosso — caso contrario abriríamos a nos
 * mesmos.
 */
private fun openSystemAppDrawer(context: Context) {
    val packageManager = context.packageManager
    val homeIntent =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val target =
        packageManager
            .queryIntentActivities(homeIntent, 0)
            // priority >= 0 exclui o FallbackHome do Settings (-1000),
            // que abriria uma tela de erro em vez da gaveta de apps.
            .filter { it.priority >= 0 }
            .map { it.activityInfo }
            .firstOrNull { it.packageName != context.packageName }
            ?: run {
                Timber.d("Nenhum outro launcher HOME encontrado")
                return
            }
    context.startActivity(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setClassName(target.packageName, target.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
