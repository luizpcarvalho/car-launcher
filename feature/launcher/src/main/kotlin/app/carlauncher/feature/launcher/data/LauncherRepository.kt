package app.carlauncher.feature.launcher.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.UserHandle
import android.util.LruCache
import app.carlauncher.core.common.launcher.FavoriteAppsPolicy
import app.carlauncher.core.data.dao.AppUsageDao
import app.carlauncher.core.data.dao.FavoriteAppDao
import app.carlauncher.core.data.dao.HiddenAppDao
import app.carlauncher.core.data.entity.AppUsageEntity
import app.carlauncher.core.data.entity.FavoriteAppEntity
import app.carlauncher.core.data.entity.HiddenAppEntity
import app.carlauncher.core.data.prefs.LauncherPreferences
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.LauncherApp
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Acesso aos apps instalados, favoritos, ocultos e estatisticas de uso
 * (Etapa 2, tarefas 2.2 e 2.4).
 *
 * Todo I/O de PackageManager/Room acontece fora da thread principal;
 * [iconFor] usa cache LRU para nao recarregar icones a cada recomposicao.
 */
@Singleton
@Suppress("TooManyFunctions")
class LauncherRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val favoriteAppDao: FavoriteAppDao,
        private val hiddenAppDao: HiddenAppDao,
        private val appUsageDao: AppUsageDao,
        private val launcherPreferences: LauncherPreferences,
    ) {
        private val favoritesMutex = Mutex()
        private val packageManager: PackageManager get() = context.packageManager

        private val iconCache = LruCache<String, Drawable>(MAX_CACHED_ICONS)

        private val _packageChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

        /** Emitido quando apps sao instalados, removidos ou alterados. */
        val packageChanges: SharedFlow<Unit> = _packageChanges.asSharedFlow()

        private val launcherAppsCallback =
            object : LauncherApps.Callback() {
                override fun onPackageAdded(
                    packageName: String?,
                    user: UserHandle?,
                ) = notifyPackageChanged()

                override fun onPackageRemoved(
                    packageName: String?,
                    user: UserHandle?,
                ) = notifyPackageChanged()

                override fun onPackageChanged(
                    packageName: String?,
                    user: UserHandle?,
                ) = notifyPackageChanged()

                override fun onPackagesAvailable(
                    packageNames: Array<out String>?,
                    user: UserHandle?,
                    replacing: Boolean,
                ) = notifyPackageChanged()

                override fun onPackagesSuspended(
                    packageNames: Array<out String>?,
                    user: UserHandle?,
                ) = notifyPackageChanged()

                override fun onPackagesUnavailable(
                    packageNames: Array<out String>?,
                    user: UserHandle?,
                    replacing: Boolean,
                ) = notifyPackageChanged()

                private fun notifyPackageChanged() {
                    iconCache.evictAll()
                    _packageChanges.tryEmit(Unit)
                }
            }

        private val packageChangeLeases =
            PackageChangeLeases(
                register = {
                    val launcherApps = context.getSystemService(LauncherApps::class.java)
                    if (launcherApps == null) {
                        false
                    } else {
                        launcherApps.registerCallback(launcherAppsCallback)
                        true
                    }
                },
                unregister = {
                    context
                        .getSystemService(LauncherApps::class.java)
                        ?.unregisterCallback(launcherAppsCallback)
                },
                onError = { Timber.w(it, "Falha no callback de pacotes do launcher") },
            )

        /** Registra o callback de pacotes. Retorna funcao para desfazer. */
        fun observePackageChanges(): () -> Unit = packageChangeLeases.acquire()

        /** Todos os apps com Activity LAUNCHER, exceto o proprio launcher. */
        suspend fun loadApps(): List<LauncherApp> =
            withContext(Dispatchers.IO) {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                packageManager
                    .queryIntentActivities(intent, 0)
                    .asSequence()
                    .filter { it.activityInfo.packageName != context.packageName }
                    .distinctBy { it.activityInfo.packageName }
                    .map { info ->
                        LauncherApp(
                            packageName = info.activityInfo.packageName,
                            label =
                                info.loadLabel(packageManager)?.toString()
                                    ?: info.activityInfo.packageName,
                            className = info.activityInfo.name,
                        )
                    }.toList()
            }

        /** Icone do app com cache LRU; null se nao resolvido. */
        suspend fun iconFor(app: LauncherApp): Drawable? {
            iconCache.get(app.key)?.let { return it }
            return withContext(Dispatchers.IO) {
                iconCache.get(app.key) ?: run {
                    val drawable =
                        runCatching {
                            packageManager.getApplicationIcon(app.packageName)
                        }.onFailure {
                            Timber.w(it, "Falha ao carregar icone de %s", app.packageName)
                        }.getOrNull()
                    drawable?.also { iconCache.put(app.key, it) }
                }
            }
        }

        /** Abre o app e registra o uso para as ordenacoes. Retorna false se nao abriu. */
        suspend fun launch(app: LauncherApp): Boolean {
            val intent = packageManager.getLaunchIntentForPackage(app.packageName)
            if (intent == null) {
                Timber.w("Sem intent LAUNCHER para %s", app.packageName)
                return false
            }
            return try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                appUsageDao.recordLaunch(app.packageName, System.currentTimeMillis())
                true
            } catch (e: ActivityNotFoundException) {
                Timber.w(e, "ActivityNotFound ao abrir %s", app.packageName)
                false
            }
        }

        val favorites: Flow<List<FavoriteAppEntity>> = favoriteAppDao.observeAll()

        val hiddenApps: Flow<List<HiddenAppEntity>> = hiddenAppDao.observeAll()

        val appUsages: Flow<List<AppUsageEntity>> = appUsageDao.observeAll()

        val sortMode: Flow<AppSortMode> = launcherPreferences.sortMode

        suspend fun setSortMode(mode: AppSortMode) = launcherPreferences.setSortMode(mode)

        suspend fun addFavorite(app: LauncherApp): Boolean =
            favoritesMutex.withLock {
                if (favoriteAppDao.exists(app.key)) return@withLock true
                if (!FavoriteAppsPolicy.canAdd(favoriteAppDao.count())) return@withLock false
                favoriteAppDao.upsert(
                    FavoriteAppEntity(
                        appKey = app.key,
                        position = (favoriteAppDao.maxPosition() ?: -1) + 1,
                        addedAtMs = System.currentTimeMillis(),
                    ),
                )
                true
            }

        suspend fun removeFavorite(appKey: String) {
            favoritesMutex.withLock {
                favoriteAppDao.deleteByKey(appKey)
                favoriteAppDao.getAll().forEachIndexed { index, entity ->
                    favoriteAppDao.updatePosition(entity.appKey, index)
                }
            }
        }

        suspend fun moveFavorite(
            appKey: String,
            up: Boolean,
        ) {
            favoritesMutex.withLock {
                val favorites = favoriteAppDao.getAll()
                FavoriteAppsPolicy.move(favorites.map { it.appKey }, appKey, up).forEachIndexed { index, key ->
                    favoriteAppDao.updatePosition(key, index)
                }
            }
        }

        suspend fun toggleFavorite(app: LauncherApp) {
            if (favoriteAppDao.exists(app.key)) removeFavorite(app.key) else addFavorite(app)
        }

        suspend fun setHidden(
            app: LauncherApp,
            hidden: Boolean,
        ) {
            if (hidden) {
                hiddenAppDao.insert(HiddenAppEntity(app.key))
            } else {
                hiddenAppDao.deleteByKey(app.key)
            }
        }

        suspend fun unhide(appKey: String) = hiddenAppDao.deleteByKey(appKey)

        private companion object {
            const val MAX_CACHED_ICONS = 120
        }
    }
