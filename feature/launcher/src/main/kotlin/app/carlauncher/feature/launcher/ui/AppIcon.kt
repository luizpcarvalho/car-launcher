package app.carlauncher.feature.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.carlauncher.core.model.LauncherApp
import app.carlauncher.feature.launcher.LauncherViewModel

/**
 * Icone do app carregado fora da thread principal (via [LauncherViewModel.iconFor])
 * e com cache LRU no repositorio.
 */
@Composable
fun AppIcon(
    app: LauncherApp,
    viewModel: LauncherViewModel,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
) {
    val drawable by
        produceState<android.graphics.drawable.Drawable?>(initialValue = null, app.key) {
            value = viewModel.iconFor(app)
        }
    val bitmap =
        remember(drawable) {
            drawable?.let { runCatching { it.toBitmap() }.getOrNull() }
        }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = app.label,
                modifier = Modifier.size(size),
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        }
    }
}
