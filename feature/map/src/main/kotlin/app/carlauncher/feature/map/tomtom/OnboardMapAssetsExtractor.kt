package app.carlauncher.feature.map.tomtom

import android.content.Context
import timber.log.Timber
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/**
 * Extrai o mapa onboard de exemplo do TomTom SDK para o filesystem.
 *
 * A dependencia `sample-map` injeta `assets/sample-map/map.zip` (loja NDS
 * com ROOT.NDS) e `assets/sample-map/keystore.zip` (keystore.sqlite) no
 * APK — o SDK nao cria a loja, apenas le (docs: map-data-quickstart).
 * Mesmo esquema do tomtom-example-app oficial (`OnboardMapAssetsExtractor`).
 *
 * Layout resultante (espelha o exemplo oficial):
 * - `filesDir/tomtom-offline/DATA/` -> regionStorePath (contem ROOT.NDS)
 * - `filesDir/tomtom-offline/keystore.sqlite` -> keyStorePath
 *
 * Extracao pulada se ROOT.NDS ja existir (idempotente).
 */
object OnboardMapAssetsExtractor {
    private const val TAG = "OnboardMapAssets"
    private const val MAP_ASSET = "sample-map/map.zip"
    private const val KEYSTORE_ASSET = "sample-map/keystore.zip"
    private const val ROOT_NDS = "ROOT.NDS"

    /** Diretorio da loja NDS (regionStorePath). */
    fun mapDir(context: Context): File = File(onboardDir(context), "DATA")

    /** Arquivo de keystore da loja (keyStorePath). */
    fun keystorePath(context: Context): File = File(onboardDir(context), "keystore.sqlite")

    private fun onboardDir(context: Context): File = File(context.filesDir, "tomtom-offline")

    /** Extrai os assets se a loja ainda nao existir. Rodar fora da main thread. */
    fun ensureExtracted(context: Context) {
        val mapDir = mapDir(context)
        if (File(mapDir, ROOT_NDS).isFile) {
            Timber.i("$TAG: loja NDS ja extraida, pulando")
            return
        }
        Timber.i("$TAG: extraindo mapa onboard (~264 MB, primeira vez apenas)")
        mapDir.deleteRecursively()
        unzipAsset(context, MAP_ASSET, mapDir)
        unzipAsset(context, KEYSTORE_ASSET, onboardDir(context))
        Timber.i("$TAG: extracao concluida")
    }

    private fun unzipAsset(
        context: Context,
        assetPath: String,
        targetDir: File,
    ) {
        context.assets.open(assetPath).use { stream ->
            ZipInputStream(stream).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    zip.extractTo(targetDir, entry)
                    entry = zip.nextEntry
                }
            }
        }
    }

    private fun ZipInputStream.extractTo(
        dir: File,
        entry: ZipEntry,
    ) {
        val file = File(dir, entry.name)
        val canonicalDir = dir.canonicalPath
        val canonicalFile = file.canonicalPath
        // Zip Slip: entrada nao pode escapar do diretorio alvo.
        if (!canonicalFile.startsWith("$canonicalDir${File.separator}")) {
            throw SecurityException("Zip entry fora do alvo: ${entry.name}")
        }
        if (entry.isDirectory) {
            file.mkdirs()
        } else {
            file.parentFile?.mkdirs()
            file.outputStream().use { copyTo(it) }
        }
    }
}
