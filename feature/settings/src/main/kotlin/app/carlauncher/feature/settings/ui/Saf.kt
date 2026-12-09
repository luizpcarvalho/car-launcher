package app.carlauncher.feature.settings.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import app.carlauncher.feature.settings.R

/**
 * Lanca um contrato SAF (OpenDocument/CreateDocument) sem derrubar o app:
 * head units sem DocumentsUI nao tem activity para ACTION_OPEN_DOCUMENT e
 * o `launch` lanca ActivityNotFoundException na thread da UI. Sem seletor,
 * avisa por toast em vez de crashar.
 */
internal fun <I> ActivityResultLauncher<I>.launchSaf(
    input: I,
    context: Context,
) {
    runCatching { launch(input) }.onFailure {
        Toast
            .makeText(
                context,
                R.string.settings_saf_unavailable,
                Toast.LENGTH_LONG,
            ).show()
    }
}
