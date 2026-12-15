package app.carlauncher.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Package do app sob teste. Nao derivar de targetContext: neste modulo
// com.android.test o instrumentation tem targetPackage apontando para o
// proprio APK de teste, entao targetContext.packageName retorna
// "app.carlauncher.baselineprofile" e o BaselineProfileRule mata o
// processo do teste ao force-stop. As tasks generate*BaselineProfile
// sempre miram a variante nonMinifiedRelease do :app (sem sufixo).
private const val PACKAGE_NAME = "app.carlauncher"

// Ancoras estaveis da UI atual (contentDescription real — textos de
// titulo NAO casam com By.desc):
// - HOME: botao "Aplicativos" da status bar (open_apps);
// - mini-mapa da home: botao "Tela cheia" (card_minimap_fullscreen)
//   abre o mapa fullscreen;
// - mapa fullscreen: botao "Centralizar no veiculo" (map_recenter);
// - gaveta de apps: botao "Voltar" (apps_back).
private const val DESC_HOME_APPS = "Aplicativos"
private const val DESC_MINIMAP_FULLSCREEN = "Tela cheia"

// Ancoras especificas de cada destino — By.pkg().depth(0) casa
// qualquer no do app e retornaria antes da tela abrir de fato.
private const val DESC_MAP_RECENTER = "Centralizar no veiculo"
private const val DESC_APPS_BACK = "Voltar"

// 30 s e nao 10: o botao "Tela cheia" so existe quando o engine OM
// termina o init — no primeiro boot pos-install (verificacao ART do
// APK release + scan de storage + init nativo) isso passa de 10 s ate
// no emulador x86 (falha observada: transitions morreu no tapDesc;
// no segundo boot, quente, passa). Na TS18, muito mais lenta, a folga
// e ainda mais necessaria. O timeout nao distorce o perfil — ele so
// limita a espera da ancora; os metodos capturados sao os mesmos.
private const val WAIT_TIMEOUT_MS = 30_000L

/**
 * Gerador de Baseline Profile (Sprint 3 do plano de startup).
 *
 * Jornadas cobertas:
 * - [startup]: cold start ate a HOME pronta (Application.onCreate,
 *   MainActivity, primeira composicao, mini-mapa OM).
 * - [transitions]: HOME -> mapa fullscreen -> HOME -> gaveta de apps,
 *   os caminhos quentes de navegacao.
 *
 * Regenerar com `:app:generate<Variante>BaselineProfile` (ex.:
 * `generateOnlineDebugBaselineProfile`) ou
 * `:baselineprofile:connectedDebugAndroidTest` conforme o plugin.
 * O perfil e um snapshot do codigo: regenerar apos refactors que toquem
 * os caminhos quentes (ver docs/baseline-profile.md).
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startup() =
        baselineProfileRule.collect(
            packageName = PACKAGE_NAME,
            includeInStartupProfile = true,
        ) {
            launchApp()
            waitForHome()
            device.waitForIdle()
        }

    @Test
    fun transitions() =
        baselineProfileRule.collect(
            packageName = PACKAGE_NAME,
            includeInStartupProfile = false,
        ) {
            launchApp()
            waitForHome()

            // HOME -> mapa fullscreen (OM) -> HOME
            tapDesc(DESC_MINIMAP_FULLSCREEN)
            waitForDesc(DESC_MAP_RECENTER)
            device.waitForIdle()
            device.pressBack()
            waitForHome()

            // HOME -> gaveta de apps -> HOME
            tapDesc(DESC_HOME_APPS)
            waitForDesc(DESC_APPS_BACK)
            device.waitForIdle()
            device.pressBack()
            waitForHome()
        }

    private fun androidx.benchmark.macro.MacrobenchmarkScope.launchApp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent =
            context.packageManager
                .getLaunchIntentForPackage(packageName)
                ?: error("Sem launch intent para $packageName")
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivityAndWait(intent)
        device.waitForIdle()
    }

    private fun androidx.benchmark.macro.MacrobenchmarkScope.waitForHome() {
        // Ancora estavel da HOME: botao "Aplicativos" da barra de status.
        waitForDesc(DESC_HOME_APPS)
        device.waitForIdle()
    }

    private fun androidx.benchmark.macro.MacrobenchmarkScope.waitForDesc(desc: String) {
        device.wait(Until.hasObject(By.desc(desc)), WAIT_TIMEOUT_MS)
    }

    private fun androidx.benchmark.macro.MacrobenchmarkScope.tapDesc(desc: String) {
        val obj = device.wait(Until.findObject(By.desc(desc)), WAIT_TIMEOUT_MS)
        checkNotNull(obj) { "Objeto com contentDescription '$desc' nao encontrado" }
        obj.click()
        device.waitForIdle()
    }
}
