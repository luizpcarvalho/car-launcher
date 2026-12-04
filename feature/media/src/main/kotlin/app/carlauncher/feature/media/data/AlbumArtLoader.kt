package app.carlauncher.feature.media.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Carga de capa de midia (Etapa 3, tarefa 3.8): tenta os bitmaps diretos
 * (`ALBUM_ART`, `ART`) e depois `ART_URI` com decodificacao reduzida
 * (max. [MAX_COVER_PX] px por lado) para nao estourar a memoria da unidade.
 */
@Singleton
class AlbumArtLoader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        suspend fun load(metadata: MediaMetadata?): Bitmap? {
            if (metadata == null) return null
            return metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: loadFromUri(metadata.getString(MediaMetadata.METADATA_KEY_ART_URI))
        }

        private suspend fun loadFromUri(uriString: String?): Bitmap? {
            if (uriString == null) return null
            return withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver
                        .openInputStream(Uri.parse(uriString))
                        ?.use { stream -> decodeScaled(stream.readBytes()) }
                }.onFailure { Timber.w(it, "Falha ao carregar capa %s", uriString) }
                    .getOrNull()
            }
        }

        private fun decodeScaled(bytes: ByteArray): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_COVER_PX ||
                bounds.outHeight / (sample * 2) >= MAX_COVER_PX
            ) {
                sample *= 2
            }
            return BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
        }

        private companion object {
            const val MAX_COVER_PX = 512
        }
    }
