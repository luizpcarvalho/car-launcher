package app.carlauncher.feature.media

import androidx.lifecycle.ViewModel
import app.carlauncher.feature.media.data.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * ViewModel da area de midia. O estado vem do [MediaRepository] (singleton),
 * entao o card compacto e a tela cheia compartilham a mesma fonte real.
 */
@HiltViewModel
class MediaViewModel
    @Inject
    constructor(
        private val repository: MediaRepository,
    ) : ViewModel() {
        val uiState: StateFlow<MediaUiState> = repository.uiState

        init {
            repository.refresh()
        }

        fun playPause() = repository.transport.playPause()

        fun next() = repository.transport.next()

        fun previous() = repository.transport.previous()

        fun seekTo(positionMs: Long) = repository.transport.seekTo(positionMs)

        fun openSourceApp() = repository.openSourceApp()

        fun listenerAdbCommand(): String = repository.listenerAdbCommand()
    }
