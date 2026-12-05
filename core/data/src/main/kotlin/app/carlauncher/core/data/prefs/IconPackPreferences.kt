package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.iconPackPreferencesDataStore by preferencesDataStore(name = "icon_pack_preferences")

/**
 * Pacote de icones selecionado (Etapa 13, tarefa 13.3): guarda o
 * packageName do app que fornece o `appfilter.xml`; vazio = icones
 * originais.
 */
@Singleton
class IconPackPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        val selectedPackage: Flow<String> =
            context.iconPackPreferencesDataStore.data.map { it[PACKAGE_KEY] ?: "" }

        suspend fun setSelectedPackage(packageName: String) {
            context.iconPackPreferencesDataStore.edit {
                if (packageName.isEmpty()) it.remove(PACKAGE_KEY) else it[PACKAGE_KEY] = packageName
            }
        }

        private companion object {
            val PACKAGE_KEY = stringPreferencesKey("icon_pack_package")
        }
    }
