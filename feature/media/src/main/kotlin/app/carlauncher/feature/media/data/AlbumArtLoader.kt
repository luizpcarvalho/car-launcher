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
 *
 * Cache de entrada unica por faixa: o poll de 2 s do `MediaRepository`
 * refaz o rebuild para sempre enquanto ha sessao ativa — sem cache,
 * cada ciclo redecodificava a mesma capa (2x decode por URI: bounds +
 * pixels) numa CPU de head unit. Alem do custo, devolver a MESMA
 * instancia de Bitmap permite a dedupe por igualdade do StateFlow
 * (Bitmap nao sobrescreve equals) — o card nao recompoe quando nada
 * mudou.
 */
@Singleton
class AlbumArtLoader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private var cacheKey: String? = null
        private var cacheBitmap: Bitmap? = null

        suspend fun load(metadata: MediaMetadata?): Bitmap? {
            if (metadata == null) return null
            val key = cacheKeyOf(metadata)
            val bitmap =
                if (key != null && key == cacheKey) {
                    cacheBitmap
                } else {
                    (
                        metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                            ?: loadFromUri(metadata.getString(MediaMetadata.METADATA_KEY_ART_URI))
                    ).also { loaded ->
                        if (key != null) {
                            cacheKey = key
                            cacheBitmap = loaded
                        }
                    }
                }
            return bitmap
        }

        /**
         * Chave estavel da arte: ART_URI quando existe; senao a tripla
         * faixa/artista/album (bitmap direto nao tem identidade estavel
         * entre parcels — a tripla cobre a troca de faixa, que e o caso
         * em que a capa realmente muda).
         */
        private fun cacheKeyOf(metadata: MediaMetadata): String? {
            val uri = metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
            val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            return when {
                !uri.isNullOrEmpty() -> uri
                title.isNullOrEmpty() -> null
                else ->
                    listOf(
                        title,
                        metadata.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(),
                        metadata.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
                    ).joinToString("|")
            }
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
