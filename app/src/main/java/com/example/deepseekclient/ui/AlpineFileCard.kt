package com.example.deepseekclient.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.deepseekclient.data.AlpineFileDownloader
import com.example.deepseekclient.data.AlpineFileResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class AlpineCardFile(
    val file: File,
    val size: Long,
    val mime: String,
    val isImage: Boolean,
    val isDirectory: Boolean = false,
    val itemCount: Int = 0
)

/**
 * Карточка файла или папки из Alpine, которую модель показывает markdown-ссылкой
 * `[имя](/путь)`: иконка/превью, имя, размер и кнопка «Скачать».
 */
@Composable
fun AlpineFileCard(
    label: String,
    path: String,
    modifier: Modifier = Modifier
) {
    val du = MaterialTheme.deepUpgrade
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val loaded by produceState<AlpineCardFile?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            val file = AlpineFileResolver.resolve(context, path) ?: return@withContext null
            val info = AlpineFileResolver.info(context, path) ?: return@withContext null
            AlpineCardFile(
                file = file,
                size = info.sizeBytes,
                mime = info.mime,
                isImage = info.isImage,
                isDirectory = info.isDirectory,
                itemCount = info.itemCount
            )
        }
    }

    val preview by produceState<ImageBitmap?>(initialValue = null, loaded?.file?.absolutePath) {
        val file = loaded?.file
        value = if (file != null && loaded?.isImage == true) {
            withContext(Dispatchers.IO) { decodePreviewBitmap(file, maxSidePx = 1600) }
        } else {
            null
        }
    }

    var saving by remember(path) { mutableStateOf(false) }
    var status by remember(path) { mutableStateOf<Pair<String, Boolean>?>(null) }
    var fullscreenOpen by remember(path) { mutableStateOf(false) }

    val displayName = loaded?.file?.name?.takeIf { it.isNotBlank() }
        ?: label.trim().ifBlank { path.substringAfterLast('/').ifBlank { tr("файл", "file") } }
    val accent = if (loaded?.isDirectory == true) du.textPrimary else fileAccent(displayName)
    val meta = when {
        loaded == null -> tr("не найдено", "not found")
        loaded?.isDirectory == true -> {
            val count = loaded?.itemCount ?: 0
            val countLabel = if (AppI18n.isEnglish) "$count files" else "$count ф."
            "${tr("Папка", "Folder")} · $countLabel · ${AlpineFileResolver.formatSize(loaded?.size ?: 0L)}"
        }
        else -> {
            val ext = displayName.substringAfterLast('.', "").uppercase()
            val kind = if (loaded?.isImage == true) tr("изображение", "image") else if (ext.isBlank()) tr("файл", "file") else ext
            "$kind · ${AlpineFileResolver.formatSize(loaded?.size ?: 0L)}"
        }
    }

    val saveFile: () -> Unit = {
        scope.launch {
            saving = true
            status = null
            val result = AlpineFileDownloader.save(
                context = context,
                rawPath = path,
                displayName = loaded?.file?.name?.takeIf { it.isNotBlank() } ?: displayName
            )
            status = result.fold(
                onSuccess = { "${AppI18n.s("Сохранено", "Saved")}: ${it.location}" to true },
                onFailure = { (it.message ?: AppI18n.s("Не удалось сохранить", "Save failed")) to false }
            )
            saving = false
        }
    }

    val imagePreview = preview
    if (loaded?.isImage == true && imagePreview != null) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusLg),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderSubtle)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(du.bgCode)
                        .clickable { fullscreenOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = imagePreview,
                        contentDescription = displayName,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 460.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            color = du.textPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = meta,
                            color = du.textMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                        status?.let { (message, ok) ->
                            Text(
                                text = message,
                                color = if (ok) du.accentOk else du.accentDanger,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    DownloadFileButton(
                        enabled = !saving,
                        saving = saving,
                        onClick = saveFile
                    )
                }
            }
        }

        if (fullscreenOpen) {
            FullscreenImageViewer(
                bitmap = imagePreview,
                title = displayName,
                saving = saving,
                onSave = saveFile,
                onDismiss = { fullscreenOpen = false }
            )
        }
        return
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                    .background(accent.copy(alpha = if (du.isDark) 0.20f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (loaded?.isDirectory == true) AppIcons.Folder else fileIcon(displayName),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    color = du.textPrimary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = meta,
                    color = if (loaded == null) du.accentDanger else du.textMuted,
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    text = path,
                    color = du.textDim,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                status?.let { (message, ok) ->
                    Text(
                        text = message,
                        color = if (ok) du.accentOk else du.accentDanger,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(2.dp))

            DownloadFileButton(
                enabled = loaded != null && !saving,
                saving = saving,
                onClick = saveFile
            )
        }
    }
}

@Composable
private fun DownloadFileButton(
    enabled: Boolean,
    saving: Boolean,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Surface(
        shape = RoundedCornerShape(ThemeTokens.RadiusPill),
        color = if (enabled) du.bgSurfaceSub else du.bgCode,
        border = BorderStroke(1.dp, if (enabled) du.borderDefault else du.borderSubtle),
        modifier = Modifier
            .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = AppIcons.Download,
                contentDescription = null,
                tint = if (enabled) du.textPrimary else du.textDim,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = when {
                    saving -> "…"
                    enabled -> tr("Скачать", "Download")
                    else -> tr("Нет файла", "Missing")
                },
                color = if (enabled) du.textPrimary else du.textDim,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
internal fun FullscreenImageViewer(
    bitmap: ImageBitmap,
    title: String,
    saving: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = nextScale
                            offset = if (nextScale > 1f) offset + pan else Offset.Zero
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = tr("Закрыть", "Close"),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = title,
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onSave, enabled = !saving, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = AppIcons.Download,
                        contentDescription = tr("Скачать", "Download"),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun decodePreviewBitmap(file: File, maxSidePx: Int): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > maxSidePx || bounds.outHeight / sample > maxSidePx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@runCatching null
    applyExifOrientation(file, raw).asImageBitmap()
}.getOrNull()

private fun applyExifOrientation(file: File, bitmap: Bitmap): Bitmap {
    val orientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        else -> return bitmap
    }
    return runCatching {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }.getOrDefault(bitmap)
}

private fun fileIcon(name: String): ImageVector {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg" -> AppIcons.Photo
        "txt", "md", "markdown", "json", "csv", "log" -> AppIcons.TextDoc
        "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "css", "html", "sh", "c", "cpp", "rs", "go" ->
            AppIcons.Terminal
        "zip", "gz", "tgz", "tar", "7z", "rar" -> AppIcons.Folder
        else -> AppIcons.FileDoc
    }
}

private fun fileAccent(name: String): Color {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg" -> Color(0xFFF59E0B)
        "zip", "gz", "tgz", "tar", "7z", "rar" -> Color(0xFF8B5CF6)
        "pdf" -> Color(0xFFEF4444)
        "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx", "css", "html", "sh", "c", "cpp", "rs", "go" ->
            Color(0xFF3B82F6)
        else -> Color(0xFF10B981)
    }
}
