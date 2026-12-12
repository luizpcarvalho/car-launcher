package app.carlauncher.core.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.carlauncher.core.model.DashboardCardId
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dashboardPreferencesDataStore by preferencesDataStore(name = "dashboard_preferences")

/**
 * Editor de cards do dashboard (Etapa 5, tarefa 5.5): ids habilitados e
 * ordem, persistidos em DataStore. Cards ausentes da lista ficam no fim,
 * na ordem canonica de [DashboardCardId].
 */
@Singleton
class DashboardPreferences
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        /** Ordem de exibicao dos cards (vazia = ordem padrao). */
        private val cardOrder: Flow<List<DashboardCardId>> =
            context.dashboardPreferencesDataStore.data.map { prefs ->
                prefs[CARD_ORDER_KEY]
                    ?.split(',')
                    ?.map { if (it == "SPEED") "WEATHER" else it }
                    ?.mapNotNull { runCatching { DashboardCardId.valueOf(it) }.getOrNull() }
                    .orEmpty()
            }

        /** Conjunto de cards desligados (default: todos ligados). */
        private val disabledCards: Flow<Set<DashboardCardId>> =
            context.dashboardPreferencesDataStore.data.map { prefs ->
                prefs[DISABLED_CARDS_KEY]
                    ?.split(',')
                    ?.mapNotNull { runCatching { DashboardCardId.valueOf(it) }.getOrNull() }
                    ?.toSet()
                    .orEmpty()
            }

        /** Cards visiveis na ordem configurada. */
        val visibleCards: Flow<List<DashboardCardId>> =
            combine(cardOrder, disabledCards) { order, disabled ->
                effectiveOrder(order, disabled)
            }

        suspend fun setCardEnabled(
            card: DashboardCardId,
            enabled: Boolean,
        ) {
            context.dashboardPreferencesDataStore.edit { prefs ->
                val current =
                    prefs[DISABLED_CARDS_KEY]
                        ?.split(',')
                        ?.filter { it.isNotEmpty() }
                        ?.toMutableSet()
                        ?: mutableSetOf()
                if (card == DashboardCardId.WEATHER) {
                    current.remove(card.name)
                } else if (enabled) {
                    current.remove(card.name)
                } else {
                    current.add(card.name)
                }
                if (current.isEmpty()) {
                    prefs.remove(DISABLED_CARDS_KEY)
                } else {
                    prefs[DISABLED_CARDS_KEY] = current.joinToString(",")
                }
            }
        }

        suspend fun moveCard(
            card: DashboardCardId,
            up: Boolean,
        ) {
            context.dashboardPreferencesDataStore.edit { prefs ->
                val order =
                    prefs[CARD_ORDER_KEY]
                        ?.split(',')
                        ?.filter { it.isNotEmpty() }
                        ?.toMutableList()
                        ?: DashboardCardId.entries.map { it.name }.toMutableList()
                val index = order.indexOf(card.name)
                val target = if (up) index - 1 else index + 1
                if (index >= 0 && target in order.indices) {
                    order.add(target, order.removeAt(index))
                    prefs[CARD_ORDER_KEY] = order.joinToString(",")
                }
            }
        }

        private fun effectiveOrder(
            order: List<DashboardCardId>,
            disabled: Set<DashboardCardId>,
        ): List<DashboardCardId> {
            val base = order.ifEmpty { DashboardCardId.entries.toList() }
            val missing = DashboardCardId.entries.filter { it !in base }
            return (base + missing).filter { it !in disabled || it == DashboardCardId.WEATHER }
        }

        /** Restaura a configuracao padrao: todos os cards, ordem canonica (13.5). */
        suspend fun resetToDefault() {
            context.dashboardPreferencesDataStore.edit { prefs ->
                prefs.remove(CARD_ORDER_KEY)
                prefs.remove(DISABLED_CARDS_KEY)
            }
        }

        /** Estado bruto para backup JSON (13.6): "ordem" e "desabilitados". */
        suspend fun exportState(): Pair<String, String> {
            val prefs = context.dashboardPreferencesDataStore.data.first()
            return Pair(
                prefs[CARD_ORDER_KEY] ?: "",
                prefs[DISABLED_CARDS_KEY] ?: "",
            )
        }

        suspend fun restoreState(
            cardOrder: String,
            disabledCards: String,
        ) {
            context.dashboardPreferencesDataStore.edit { prefs ->
                if (cardOrder.isEmpty()) {
                    prefs.remove(CARD_ORDER_KEY)
                } else {
                    prefs[CARD_ORDER_KEY] = cardOrder
                }
                if (disabledCards.isEmpty()) {
                    prefs.remove(DISABLED_CARDS_KEY)
                } else {
                    prefs[DISABLED_CARDS_KEY] = disabledCards
                }
            }
        }

        private companion object {
            val CARD_ORDER_KEY = stringPreferencesKey("dashboard_card_order")
            val DISABLED_CARDS_KEY = stringPreferencesKey("dashboard_disabled_cards")
        }
    }
