package app.carlauncher.feature.navigation.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.carlauncher.feature.map.ui.createPuckBitmap
import app.carlauncher.feature.map.ui.puckIconFor
import org.maplibre.android.annotations.Icon
import org.maplibre.android.annotations.IconFactory

/** Recursos do puck compartilhados pelas telas de mapa da navegacao. */
internal class PuckAssets(
    val bitmap: Bitmap,
    val icons: MutableMap<Int, Icon>,
    val iconFactory: IconFactory,
) {
    fun iconFor(bearingDeg: Double?): Icon = puckIconFor(bearingDeg, bitmap, icons, iconFactory)
}

@Composable
internal fun rememberPuckAssets(darkTheme: Boolean): PuckAssets {
    val context = LocalContext.current
    return remember(darkTheme) {
        PuckAssets(
            bitmap = createPuckBitmap(darkTheme),
            icons = mutableMapOf(),
            iconFactory = IconFactory.getInstance(context),
        )
    }
}
