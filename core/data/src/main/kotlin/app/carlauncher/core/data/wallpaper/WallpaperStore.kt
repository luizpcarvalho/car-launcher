package app.carlauncher.core.data.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Armazena o papel de parede escolhido (Etapa 13, tarefa 13.2): a imagem
 * da galeria e reduzida na carga (maior lado <= [MAX_DIMENSION_PX]) e
 * salva como JPEG em `filesDir` — uma foto de 12 MP nao estoura memoria
 * nem disco. O *dim* fica em [app.carlauncher.core.data.prefs.WallpaperPreferences].
 */
@Singleton
class WallpaperStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val mutableVersion = MutableStateFlow(0L)

        /** Emits after successful imports and clear operations. */
        val version: StateFlow<Long> = mutableVersion.asStateFlow()

        val file: File get() = File(context.filesDir, FILE_NAME)

        /** Importa a imagem da [uri] SAF, reduzindo para caber em memoria. */
        suspend fun import(uri: Uri): Boolean =
            withContext(Dispatchers.IO) {
                runCatching {
                    val bitmap =
                        decodeSampled(uri)
                            ?: decodeWithImageDecoder(uri)
                            ?: run {
                                Timber.w("Wallpaper: nenhum decoder aceitou %s", uri)
                                return@runCatching false
                            }
                    // Escrita atomica: comprime num .tmp e so entao
                    // renomeia — uma falha no meio nao trunca o wallpaper
                    // atual nem deixa um JPEG corrompido no lugar.
                    val tmp = File(context.filesDir, "$FILE_NAME.tmp")
                    try {
                        tmp.outputStream().use { out ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                        }
                        check(tmp.renameTo(file)) { "rename de wallpaper falhou" }
                    } finally {
                        tmp.delete()
                    }
                    bitmap.recycle()
                    mutableVersion.value += 1
                    Timber.i("Wallpaper importado de %s", uri)
                    true
                }.onFailure { Timber.w(it, "Wallpaper: import falhou para %s", uri) }
                    .getOrDefault(false)
            }

        /** BitmapFactory com downsampling; null se os bounds nao decodificam. */
        private fun decodeSampled(uri: Uri): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            val valid = bounds.outWidth > 0 && bounds.outHeight > 0
            if (!valid) return null

            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / (sample * 2) >= MAX_DIMENSION_PX) sample *= 2

            val opts =
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
            return context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, opts)
            }
        }

        /**
         * Fallback via [ImageDecoder] (API 28+): cobre formatos que o
         * BitmapFactory nao abre, como HEIC/HEIF de galerias modernas.
         */
        private fun decodeWithImageDecoder(uri: Uri): Bitmap? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
            return runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val longest = maxOf(info.size.width, info.size.height)
                    var sample = 1
                    while (longest / (sample * 2) >= MAX_DIMENSION_PX) sample *= 2
                    decoder.setTargetSampleSize(sample)
                }
            }.getOrNull()
        }

        fun clear() {
            file.delete()
            mutableVersion.value += 1
        }

        /** Decodifica o wallpaper ja reduzido (barato: arquivo pequeno). */
        suspend fun bitmap(): Bitmap? =
            withContext(Dispatchers.IO) {
                if (!file.isFile) return@withContext null
                runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            }

        companion object {
            const val FILE_NAME = "wallpaper.jpg"
            private const val MAX_DIMENSION_PX = 1280
            private const val JPEG_QUALITY = 85
        }
    }
