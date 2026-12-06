package app.carlauncher.feature.navigation.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.carlauncher.feature.map.ui.createPuckBitmap

/** Bitmap do puck compartilhado pelas telas de mapa da navegacao. */
internal class PuckAssets(
    val bitmap: Bitmap,
)

@Composable
internal fun rememberPuckAssets(darkTheme: Boolean): PuckAssets =
    remember(darkTheme) {
        PuckAssets(bitmap = createPuckBitmap(darkTheme))
    }
