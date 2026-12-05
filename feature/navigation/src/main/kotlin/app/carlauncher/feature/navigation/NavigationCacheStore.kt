package app.carlauncher.feature.navigation

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import uniffi.ferrostar.NavigationCache
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val CACHE_FILE = "navigation-session.bin"

/**
 * Persistencia do snapshot de navegacao (Etapa 10, tarefa 10.10):
 * implementa o `NavigationCache` do Ferrostar gravando os bytes em
 * `filesDir` — sobrevive a reinicio do app/ignicao.
 */
@Singleton
class NavigationCacheStore
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : NavigationCache {
        private val file = File(context.filesDir, CACHE_FILE)

        override fun save(bytes: ByteArray) {
            runCatching { file.writeBytes(bytes) }
                .onFailure { Timber.w(it, "falha ao salvar snapshot de navegacao") }
        }

        override fun load(): ByteArray? =
            runCatching { if (file.isFile) file.readBytes() else null }
                .onFailure { Timber.w(it, "falha ao ler snapshot de navegacao") }
                .getOrNull()

        override fun delete() {
            runCatching { file.delete() }
        }
    }
