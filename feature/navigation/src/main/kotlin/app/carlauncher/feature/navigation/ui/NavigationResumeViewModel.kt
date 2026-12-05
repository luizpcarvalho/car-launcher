package app.carlauncher.feature.navigation.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.carlauncher.feature.navigation.NavigationController
import app.carlauncher.feature.navigation.NavigationResumePrompt
import app.carlauncher.feature.routing.PendingDestinationStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Ponte da retomada de sessao (Etapa 10, tarefa 10.10): observa o
 * [NavigationController.resumePrompt] e resolve o rotulo do destino a
 * partir do [PendingDestinationStore] (preenchido pela busca, Etapa 9).
 */
@HiltViewModel
class NavigationResumeViewModel
    @Inject
    constructor(
        private val controller: NavigationController,
        private val pendingDestinationStore: PendingDestinationStore,
    ) : ViewModel() {
        private val _prompt = MutableStateFlow<NavigationResumePrompt?>(null)
        val prompt: StateFlow<NavigationResumePrompt?> = _prompt.asStateFlow()

        init {
            viewModelScope.launch {
                controller.resumePrompt.collect { prompt ->
                    _prompt.value =
                        prompt?.let {
                            it.copy(
                                destinationLabel =
                                    pendingDestinationStore.pending.value?.label
                                        ?: it.destinationLabel,
                            )
                        }
                }
            }
        }

        /** Chamado na abertura do app (HOME) para verificar sessao retomavel. */
        fun refresh() {
            val label = pendingDestinationStore.pending.value?.label ?: "seu destino"
            controller.refreshResumePrompt(label)
        }

        fun resume() {
            controller.resumeNavigation()
        }

        fun discard() {
            controller.discardResume()
        }
    }
