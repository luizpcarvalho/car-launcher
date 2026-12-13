@file:Suppress("TooManyFunctions") // picker coeso: query MediaStore + scan + thumbnails

package app.carlauncher.feature.settings.ui

import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.carlauncher.feature.settings.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val GRID_COLUMNS = 4
private const val MAX_IMAGES = 120
private const val MAX_SCAN_DEPTH = 4
private const val THUMB_SIZE_PX = 384

/** Reconsulta do MediaStore enquanto o media scanner indexa (TS18). */
private const val SCAN_POLL_MS = 600L
private const val SCAN_POLL_ATTEMPTS = 25
private const val SCAN_STABLE_POLLS = 2

/** Estado do picker: grade atual + flag de indexacao em andamento. */
private data class PickerImages(
    val images: List<Uri>,
    val indexing: Boolean,
)

/** Permissao de leitura de imagens exigida pela versao do Android. */
internal fun storageImagesPermission(): String =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        android.Manifest.permission.READ_MEDIA_IMAGES
    } else {
        @Suppress("InlinedApi")
        android.Manifest.permission.READ_EXTERNAL_STORAGE
    }

fun hasStorageImagesPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, storageImagesPermission()) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Picker de papel de parede sem depender de DocumentsUI: head units
 * chinesas frequentemente nao tem activity para ACTION_OPEN_DOCUMENT
 * (crash reportado na TS18). Lista as imagens mais recentes do
 * MediaStore numa grade; o toque devolve a [Uri] content:// para o
 * fluxo normal de importacao.
 */
@Composable
internal fun WallpaperPickerDialog(
    onDismiss: () -> Unit,
    onPick: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val picker by
        produceState(PickerImages(emptyList(), false), context) {
            var images = withContext(Dispatchers.IO) { queryRecentImages(context) }
            if (images.isEmpty()) {
                // MediaStore vazio + filesystem bloqueado (scoped
                // storage na API 29): pede ao MediaProvider para
                // indexar os diretorios conhecidos e reconsulta.
                value = PickerImages(emptyList(), true)
                images =
                    scanMediaStoreAndRequery(context) { partial ->
                        value = PickerImages(partial, true)
                    }
                value = PickerImages(images, false)
            } else {
                value = PickerImages(images, false)
            }
        }
    // Fallback para ROMs sem grade util: galeria do sistema via SAF.
    val galleryPicker =
        rememberLauncherForActivityResult(
            ActivityResultContracts.GetContent(),
        ) { uri -> uri?.let(onPick) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_wallpaper_pick_title)) },
        text = {
            Box(modifier = Modifier.height(420.dp).fillMaxWidth()) {
                PickerContent(
                    picker = picker,
                    onPick = onPick,
                    onPickGallery = { galleryPicker.launch("image/*") },
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        },
    )
}

/** Grade de imagens, estado de indexacao ou vazio + fallback SAF. */
@Composable
private fun PickerContent(
    picker: PickerImages,
    onPick: (Uri) -> Unit,
    onPickGallery: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        when {
            picker.images.isNotEmpty() -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(GRID_COLUMNS),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(picker.images, key = { it }) { uri ->
                        WallpaperThumb(
                            uri = uri,
                            onClick = { onPick(uri) },
                            modifier = Modifier.aspectRatio(1f),
                        )
                    }
                }
            }
            picker.indexing -> {
                Text(
                    text = stringResource(R.string.settings_wallpaper_indexing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            else -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.settings_wallpaper_no_images),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    OutlinedButton(
                        onClick = onPickGallery,
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        Text(stringResource(R.string.settings_wallpaper_pick_gallery))
                    }
                }
            }
        }
    }
}

/** Grade de thumbnails via [ContentResolver.loadThumbnail] (API 29+). */
@Composable
private fun WallpaperThumb(
    uri: Uri,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap by
        produceState<Bitmap?>(initialValue = null, uri) {
            value = withContext(Dispatchers.IO) { loadThumbnail(context, uri) }
        }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
    }
}

/**
 * Uris das imagens mais recentes. MediaStore primeiro; head units
 * chinesas muitas vezes nao rodam o media scanner — a galeria existe
 * mas o indice fica vazio ou parcial. Quando o store nao enche o teto,
 * o filesystem e varrido como fonte alternativa e fica a lista mais
 * rica — nunca as duas juntas, para nao duplicar a mesma foto
 * (content:// e file:// nao sao dedupaveis por Uri).
 */
private fun queryRecentImages(context: Context): List<Uri> {
    val fromStore = queryMediaStore(context)
    if (fromStore.size >= MAX_IMAGES) return fromStore
    val fromFiles = scanImageFiles(context)
    app.carlauncher.core.ui.debug.FieldLog.log(
        context,
        "wallpaper",
        "store=${fromStore.size} files=${fromFiles.size} sdk=${Build.VERSION.SDK_INT} " +
            "perm=${hasStorageImagesPermission(context)} " +
            "topDirs=${android.os.Environment
                .getExternalStorageDirectory()
                .listFiles()
                ?.size ?: -1} " +
            diagnoseStorage(context),
    )
    return if (fromFiles.size > fromStore.size) fromFiles else fromStore
}

/**
 * Diagnostico round 2 (TS18, scoped storage na API 29): estado do
 * storage externo, status de listagem das raizes conhecidas e contagem
 * na tabela MediaStore.Files — distingue "indice vazio" de "indice
 * populado mas consulta errada".
 */
private fun diagnoseStorage(context: Context): String {
    val env = android.os.Environment.getExternalStorageDirectory()
    val state = android.os.Environment.getExternalStorageState()
    val roots =
        imageScanRoots().joinToString(",") { dir ->
            val listed = runCatching { dir.listFiles()?.size }.getOrNull()
            "${dir.name}:${if (dir.isDirectory) "dir" else "?"}/$listed"
        }
    return "state=$state ext=${env.absolutePath} roots=[$roots] filesStore=${countFilesStoreImages(context)}"
}

/** Quantidade de linhas de imagem em MediaStore.Files (indice "cru"). */
private fun countFilesStoreImages(context: Context): Int =
    runCatching {
        context.contentResolver
            .query(
                MediaStore.Files.getContentUri("external"),
                arrayOf(MediaStore.Files.FileColumns._ID),
                "${MediaStore.Files.FileColumns.MIME_TYPE} LIKE 'image/%'",
                null,
                null,
            )?.use { cursor -> cursor.count } ?: -1
    }.getOrDefault(-1)

/**
 * Pede ao MediaProvider (MediaScannerConnection) que indexe os
 * diretorios publicos conhecidos e reconsulta o MediaStore ate a grade
 * encher ou estabilizar. Em ROM sem media scanner isso pode nao
 * surtir efeito — o chamador cai no fallback do [queryRecentImages].
 */
private suspend fun scanMediaStoreAndRequery(
    context: Context,
    onPartial: (List<Uri>) -> Unit,
): List<Uri> {
    val paths = imageScanRoots().map { it.absolutePath }.toTypedArray()
    var scanned = 0
    runCatching {
        MediaScannerConnection.scanFile(
            context,
            paths,
            null,
        ) { _, uri ->
            if (uri != null) scanned++
        }
    }.onFailure {
        app.carlauncher.core.ui.debug.FieldLog.log(
            context,
            "wallpaper",
            "scanFile falhou: ${it.message}",
        )
    }
    app.carlauncher.core.ui.debug.FieldLog.log(
        context,
        "wallpaper",
        "scanFile disparado: ${paths.size} raizes",
    )
    var lastSize = -1
    var stable = 0
    repeat(SCAN_POLL_ATTEMPTS) {
        delay(SCAN_POLL_MS)
        val found = queryMediaStore(context)
        onPartial(found)
        if (found.isNotEmpty() && found.size == lastSize) {
            stable++
            if (stable >= SCAN_STABLE_POLLS) {
                app.carlauncher.core.ui.debug.FieldLog.log(
                    context,
                    "wallpaper",
                    "scanFile: store=${found.size} callbacks=$scanned (estavel)",
                )
                return found
            }
        } else {
            stable = 0
        }
        lastSize = found.size
    }
    app.carlauncher.core.ui.debug.FieldLog.log(
        context,
        "wallpaper",
        "scanFile timeout: store=$lastSize callbacks=$scanned",
    )
    return queryRecentImages(context)
}

/** Uris content:// das imagens mais recentes do MediaStore (teto [MAX_IMAGES]). */
private fun queryMediaStore(context: Context): List<Uri> {
    val resolver = context.contentResolver
    val projection =
        arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_ADDED,
        )
    val selection = "${MediaStore.Images.Media.MIME_TYPE} LIKE 'image/%'"
    val sort = "${MediaStore.Images.Media.DATE_ADDED} DESC"
    return runCatching {
        resolver
            .query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sort,
            )?.use { cursor ->
                buildList {
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    while (cursor.moveToNext() && size < MAX_IMAGES) {
                        val id = cursor.getLong(idCol)
                        add(
                            android.content.ContentUris.withAppendedId(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                id,
                            ),
                        )
                    }
                }
            } ?: emptyList()
    }.getOrDefault(emptyList())
}

private val IMAGE_EXTENSIONS =
    setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "jfif")

/** Raizes provaveis de fotos, varridas primeiro para nao perder a cota. */
private fun imageScanRoots(): List<java.io.File> =
    listOf(
        android.os.Environment.DIRECTORY_DCIM,
        android.os.Environment.DIRECTORY_PICTURES,
        android.os.Environment.DIRECTORY_DOWNLOADS,
    ).map { android.os.Environment.getExternalStoragePublicDirectory(it) }

/**
 * Varredura recursiva (profundidade limitada) ordenada por data de
 * modificacao — cobre aparelhos sem media scanner. Depois das raizes
 * conhecidas, percorre os demais diretórios de primeiro nivel do
 * storage compartilhado (/sdcard/Wallpapers, /sdcard/Camera etc.),
 * pulando Android/ e ocultos. Retorna Uris file:// consumidas pelo
 * mesmo fluxo de importacao (ContentResolver abre file://).
 */
private fun scanImageFiles(context: Context): List<Uri> {
    val roots = imageScanRoots()
    val found = LinkedHashSet<java.io.File>()
    roots.forEach { collectImages(it, 0, found) }
    // Comparacao por nome: /sdcard e getExternalStoragePublicDirectory
    // podem ter representacoes de path diferentes para o mesmo dir.
    val coveredNames = roots.mapTo(mutableSetOf()) { it.name.lowercase() }
    android.os.Environment.getExternalStorageDirectory().listFiles()?.forEach { child ->
        if (isScannableTopLevelDir(child, coveredNames)) {
            collectImages(child, 1, found)
        }
    }
    return found
        .sortedByDescending { it.lastModified() }
        .take(MAX_IMAGES)
        .map { Uri.fromFile(it) }
        .also {
            app.carlauncher.core.ui.debug.FieldLog.log(
                context,
                "wallpaper",
                "scan: ${it.size} imagens (raw=${found.size})",
            )
        }
}

/** Diretório de primeiro nível varrível: pasta real, não oculta, fora de Android/ e das raízes já cobertas. */
private fun isScannableTopLevelDir(
    dir: java.io.File,
    coveredNames: Set<String>,
): Boolean =
    dir.isDirectory &&
        !dir.name.startsWith(".") &&
        !dir.name.equals("Android", ignoreCase = true) &&
        dir.name.lowercase() !in coveredNames

private fun collectImages(
    dir: java.io.File,
    depth: Int,
    out: MutableSet<java.io.File>,
) {
    if (depth > MAX_SCAN_DEPTH || out.size >= MAX_IMAGES * 4) return
    val children = runCatching { dir.listFiles() }.getOrNull().orEmpty()
    children.forEach { child ->
        if (out.size < MAX_IMAGES * 4) {
            if (child.isDirectory) {
                collectImages(child, depth + 1, out)
            } else if (child.extension.lowercase() in IMAGE_EXTENSIONS) {
                out += child
            }
        }
    }
}

private fun loadThumbnail(
    context: Context,
    uri: Uri,
): Bitmap? =
    runCatching {
        // loadThumbnail e otimizado para content://; file:// (scan de
        // fallback sem media scanner) vai direto ao decode amostrado.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            uri.scheme != ContentResolver.SCHEME_FILE
        ) {
            context.contentResolver.loadThumbnail(
                uri,
                Size(THUMB_SIZE_PX, THUMB_SIZE_PX),
                null,
            )
        } else {
            decodeSampled(context, uri)
        }
    }.getOrNull()

/** Fallback pre-API 29: decode com amostragem manual. */
private fun decodeSampled(
    context: Context,
    uri: Uri,
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / (sample * 2) >= THUMB_SIZE_PX) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    } ?: run {
        // Formatos que o BitmapFactory nao abre (HEIC): tenta ImageDecoder.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.setTargetSampleSize(sample)
                }
            }.getOrNull()
        } else {
            null
        }
    }
}
