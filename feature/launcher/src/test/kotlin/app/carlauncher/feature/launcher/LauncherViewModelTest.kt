package app.carlauncher.feature.launcher

import androidx.lifecycle.SavedStateHandle
import app.carlauncher.core.data.prefs.AppearancePreferences
import app.carlauncher.core.data.prefs.IconSize
import app.carlauncher.core.model.AppSortMode
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.feature.launcher.data.LauncherRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LauncherViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: LauncherRepository
    private lateinit var appearancePreferences: AppearancePreferences
    private val packageChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val alfa = LauncherApp("a.app", "Alfa")
    private val zeta = LauncherApp("z.app", "Zeta")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository = mockk(relaxed = true)
        appearancePreferences = mockk()
        every { appearancePreferences.iconSize } returns flowOf(IconSize.NORMAL)
        every { repository.sortMode } returns flowOf(AppSortMode.ALPHABETICAL)
        every { repository.favorites } returns flowOf(emptyList())
        every { repository.hiddenApps } returns flowOf(emptyList())
        every { repository.appUsages } returns flowOf(emptyList())
        every { repository.packageChanges } returns packageChanges
        every { repository.observePackageChanges() } returns {}
        coEvery { repository.loadApps() } returns listOf(zeta, alfa)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun LauncherViewModel.lastState(): LauncherUiState {
        val states = mutableListOf<LauncherUiState>()
        val job =
            TestScope(dispatcher).launch {
                uiState.collect { states.add(it) }
            }
        dispatcher.scheduler.advanceUntilIdle()
        job.cancel()
        return states.last()
    }

    @Test
    fun `carrega apps e ordena alfabeticamente`() =
        runTest(dispatcher) {
            val viewModel = LauncherViewModel(SavedStateHandle(), repository, appearancePreferences)
            val state = viewModel.lastState()
            assertEquals(listOf(alfa, zeta), state.visibleApps)
            assertEquals(false, state.isLoading)
        }

    @Test
    fun `query filtra a grade`() =
        runTest(dispatcher) {
            val viewModel = LauncherViewModel(SavedStateHandle(), repository, appearancePreferences)
            viewModel.onQueryChange("alf")
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(listOf(alfa), viewModel.lastState().visibleApps)
        }

    @Test
    fun `lancar app chama repositorio`() =
        runTest(dispatcher) {
            val viewModel = LauncherViewModel(SavedStateHandle(), repository, appearancePreferences)
            coEvery { repository.launch(alfa) } returns true
            viewModel.launch(alfa)
            dispatcher.scheduler.advanceUntilIdle()
            coVerify { repository.launch(alfa) }
        }
}
