package app.carlauncher.core.model.fake

import app.carlauncher.core.model.BBox
import app.carlauncher.core.model.MapPackFile
import app.carlauncher.core.model.MapPackManifest
import app.carlauncher.core.model.MapPackRepository
import app.carlauncher.core.model.MapPackState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class FakeMapPackRepository(
    initialState: MapPackState = MapPackState.Missing,
    override val packDir: File = File("/tmp/fake-pack"),
) : MapPackRepository {
    private val _state = MutableStateFlow(initialState)
    override val state: StateFlow<MapPackState> = _state.asStateFlow()

    override suspend fun verify(): MapPackState = _state.value

    override suspend fun importFromDirectory(sourceDir: File): MapPackState = _state.value

    fun setState(newState: MapPackState) {
        _state.value = newState
    }
}

val sampleManifest =
    MapPackManifest(
        regionName = "Brasil",
        osmExtractDate = "2026-11-01",
        valhallaVersion = "test",
        searchIndexVersion = 1,
        bbox = BBox(minLat = -34.0, minLon = -74.0, maxLat = 5.4, maxLon = -34.7),
        files =
            listOf(
                MapPackFile(path = "brasil.pmtiles", sizeBytes = 1_000_000, sha256 = "abc"),
            ),
    )
