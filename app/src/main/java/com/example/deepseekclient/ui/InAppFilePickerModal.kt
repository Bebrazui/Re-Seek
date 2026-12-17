package com.example.deepseekclient.ui

import android.os.Environment
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.io.File

private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif")

@Composable
fun InAppFilePickerModal(
    kind: PickerTargetKind,
    hasStoragePermission: Boolean,
    onRequestStoragePermission: () -> Unit,
    onSelectFiles: (List<File>) -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val context = LocalContext.current
    val sdcard = remember { Environment.getExternalStorageDirectory() }
    val appFiles = remember { context.filesDir }

    val startDir = remember(hasStoragePermission, kind) {
        if (hasStoragePermission) {
            if (kind == PickerTargetKind.PHOTO) {
                listOf(File(sdcard, "DCIM"), File(sdcard, "Pictures"), File(sdcard, "Download"), sdcard)
                    .firstOrNull { it.isDirectory } ?: sdcard
            } else {
                listOf(File(sdcard, "Download"), sdcard).firstOrNull { it.isDirectory } ?: sdcard
            }
        } else {
            appFiles
        }
    }

    var currentDir by remember(startDir) { mutableStateOf(startDir) }
    val selected = remember { mutableStateListOf<File>() }

    val entries = remember(currentDir, kind) {
        val raw = runCatching { currentDir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        val filtered = raw.filter { f ->
            if (f.name.startsWith(".")) return@filter false
            if (f.isDirectory) return@filter true
            if (kind == PickerTargetKind.PHOTO) {
                f.extension.lowercase() in IMAGE_EXTENSIONS
            } else {
                true
            }
        }
        filtered.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(ThemeTokens.RadiusXl),
            color = du.bgSurface,
            border = BorderStroke(1.dp, du.borderDefault)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (kind == PickerTargetKind.PHOTO) {
                            tr("Встроенный выбор фото", "Built-in photo picker")
                        } else {
                            tr("Встроенный выбор файлов", "Built-in file picker")
                        },
                        color = du.textPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(AppIcons.Close, contentDescription = tr("Закрыть", "Close"), tint = du.textMuted, modifier = Modifier.size(16.dp))
                    }
                }

                if (!hasStoragePermission) {
                    Surface(
                        shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                        color = du.bgCode,
                        border = BorderStroke(1.dp, du.accentWarn),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr("Нет доступа к /sdcard", "No access to /sdcard"),
                                color = du.textBody,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = tr("Выдать", "Grant"),
                                color = du.accentWarn,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.clickable(onClick = onRequestStoragePermission).padding(4.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val quickRoots = buildList {
                        if (hasStoragePermission) {
                            add("/sdcard" to sdcard)
                            add("Download" to File(sdcard, "Download"))
                            add("DCIM" to File(sdcard, "DCIM"))
                            add("Pictures" to File(sdcard, "Pictures"))
                        }
                        add(tr("Файлы приложения", "App files") to appFiles)
                    }.filter { it.second.isDirectory }

                    quickRoots.forEach { (title, dir) ->
                        val active = currentDir.canonicalPath == dir.canonicalPath
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                                .background(if (active) du.accentSoft else du.bgCode)
                                .clickable { currentDir = dir }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = title,
                                color = if (active) du.textPrimary else du.textMuted,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val parent = currentDir.parentFile
                    val canUp = parent != null && parent.canRead()
                    if (canUp) {
                        Text(
                            text = "..",
                            color = du.textPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                                .background(du.bgCode)
                                .clickable { currentDir = parent!! }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = currentDir.absolutePath,
                        color = du.textDim,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                HorizontalDivider(color = du.borderSubtle)

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (entries.isEmpty()) {
                        item {
                            Text(
                                text = if (kind == PickerTargetKind.PHOTO) {
                                    tr("В этой папке нет изображений", "No images in this folder")
                                } else {
                                    tr("Папка пуста", "Folder is empty")
                                },
                                color = du.textDim,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    items(entries, key = { it.absolutePath }) { entry ->
                        val isDir = entry.isDirectory
                        val isPicked = !isDir && selected.any { it.absolutePath == entry.absolutePath }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                                .background(if (isPicked) du.bgActive else du.bgSurface)
                                .clickable {
                                    if (isDir) {
                                        currentDir = entry
                                    } else if (isPicked) {
                                        selected.removeAll { it.absolutePath == entry.absolutePath }
                                    } else {
                                        selected.add(entry)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    isDir -> AppIcons.Folder
                                    entry.extension.lowercase() in IMAGE_EXTENSIONS -> AppIcons.Photo
                                    else -> AppIcons.FileDoc
                                },
                                contentDescription = null,
                                tint = if (isPicked) du.textPrimary else du.textMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = entry.name,
                                color = if (isPicked || isDir) du.textPrimary else du.textBody,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (!isDir) {
                                Text(
                                    text = formatBytesShort(entry.length()),
                                    color = du.textDim,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (isPicked) {
                                Icon(
                                    imageVector = AppIcons.Check,
                                    contentDescription = tr("Выбрано", "Selected"),
                                    tint = du.accentOk,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(tr("Отмена", "Cancel"), color = du.textMuted, style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.width(6.dp))
                    val enabled = selected.isNotEmpty()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(ThemeTokens.RadiusMd))
                            .background(du.textPrimary.copy(alpha = if (enabled) 1f else 0.35f))
                            .clickable(enabled = enabled) { onSelectFiles(selected.toList()) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (selected.isEmpty()) {
                                tr("Прикрепить", "Attach")
                            } else {
                                tr("Прикрепить (${selected.size})", "Attach (${selected.size})")
                            },
                            color = du.bgPage,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

private fun formatBytesShort(bytes: Long): String = when {
    bytes < 1024 -> "$bytes ${AppI18n.s("Б", "B")}"
    bytes < 1024 * 1024 -> "${bytes / 1024} ${AppI18n.s("КБ", "KB")}"
    else -> "${((bytes * 10L) / (1024 * 1024)) / 10.0} ${AppI18n.s("МБ", "MB")}"
}
