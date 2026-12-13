package app.carlauncher.core.data.location

import app.carlauncher.core.model.GeoFix
import kotlinx.coroutines.flow.Flow

/** Fonte do ultimo fix de GPS conhecida pelo app (leitura, sem iniciar GPS). */
interface LocationFixSource {
    val lastFix: Flow<GeoFix?>
}
