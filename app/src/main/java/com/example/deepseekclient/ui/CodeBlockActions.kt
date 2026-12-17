package com.example.deepseekclient.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.deepseekclient.data.CodeDownloader
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shared header actions for code blocks: Download on the left, Copy on the right.
 */
@Composable
fun CodeBlockActionButtons(
    code: String,
    lang: String,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 28.dp,
    iconSize: Dp = 14.dp
) {
    val du = MaterialTheme.deepUpgrade
    val context = LocalContext.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember(code) { mutableStateOf(false) }
    var downloaded by remember(code, lang) { mutableStateOf(false) }
    var downloading by remember(code, lang) { mutableStateOf(false) }
    val savedMessage = tr("Код сохранён в Downloads", "Code saved to Downloads")
    val failedMessage = tr("Не удалось скачать код", "Couldn't save code")

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = {
                if (downloading) return@IconButton
                downloading = true
                scope.launch {
                    val result = CodeDownloader.save(
                        context = context,
                        code = code,
                        lang = lang
                    )
                    downloading = false
                    result.fold(
                        onSuccess = {
                            downloaded = true
                            Toast.makeText(
                                context,
                                savedMessage,
                                Toast.LENGTH_SHORT
                            ).show()
                            delay(1400)
                            downloaded = false
                        },
                        onFailure = {
                            Toast.makeText(
                                context,
                                failedMessage,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                }
            },
            enabled = !downloading,
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(
                imageVector = if (downloaded) AppIcons.Check else AppIcons.Download,
                contentDescription = tr("Скачать код", "Download code"),
                tint = if (downloaded) du.accentOk else du.textMuted,
                modifier = Modifier.size(iconSize)
            )
        }

        IconButton(
            onClick = {
                clipboard.setText(AnnotatedString(code))
                copied = true
                scope.launch {
                    delay(1400)
                    copied = false
                }
            },
            modifier = Modifier.size(buttonSize)
        ) {
            Icon(
                imageVector = if (copied) AppIcons.Check else AppIcons.Copy,
                contentDescription = tr("Копировать код", "Copy code"),
                tint = if (copied) du.accentOk else du.textMuted,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}
