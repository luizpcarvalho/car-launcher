package app.carlauncher.core.data.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        val file: File get() = File(context.filesDir, FILE_NAME)

        /** Importa a imagem da [uri] SAF, reduzindo para caber em memoria. */
        suspend fun import(uri: Uri): Boolean =
            withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        BitmapFactory.decodeStream(input, null, bounds)
                    } ?: return@runCatching false
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching false

                    var sample = 1
                    val longest = maxOf(bounds.outWidth, bounds.outHeight)
                    while (longest / (sample * 2) >= MAX_DIMENSION_PX) sample *= 2

                    val opts =
                        BitmapFactory.Options().apply {
                            inSampleSize = sample
                            inPreferredConfig = Bitmap.Config.RGB_565
                        }
                    val bitmap =
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            BitmapFactory.decodeStream(input, null, opts)
                        } ?: return@runCatching false

                    file.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    }
                    bitmap.recycle()
                    true
                }.getOrDefault(false)
            }

        fun clear() {
            file.delete()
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
