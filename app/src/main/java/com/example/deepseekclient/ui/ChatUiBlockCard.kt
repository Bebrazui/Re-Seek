package com.example.deepseekclient.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.deepseekclient.data.ChatUiBlock
import com.example.deepseekclient.data.UiBlockAnswer
import com.example.deepseekclient.data.UiBlockKind

/** Compact, safe interactive card parsed from the allow-listed ```ui block protocol. */
@Composable
internal fun ChatUiBlockCard(
    block: ChatUiBlock,
    enabled: Boolean,
    onAction: (UiBlockAnswer) -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val interactive = enabled && !block.resolved
    val cardShape = RoundedCornerShape(ThemeTokens.RadiusLg)
    var inputText by rememberSaveable(block.id) { mutableStateOf("") }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape,
        color = du.bgSurface,
        border = BorderStroke(1.dp, du.borderDefault)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = uiBlockIcon(block.kind),
                    contentDescription = null,
                    tint = du.textMuted,
                    modifier = Modifier.padding(top = 1.dp).size(16.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = block.title,
                        color = du.textPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (block.body.isNotBlank()) {
                        Text(
                            text = block.body,
                            color = du.textMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            if (block.resolved) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        tint = du.accentOk,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = block.resolvedLabel.ifBlank { tr("Готово", "Done") },
                        color = du.textMuted,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                when (block.kind) {
                    UiBlockKind.CONFIRM -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UiCardAction(
                                label = block.cancelLabel.ifBlank { tr("Отмена", "Cancel") },
                                enabled = interactive,
                                primary = false,
                                icon = AppIcons.Close,
                                onClick = { onAction(UiBlockAnswer.Confirm(accepted = false)) }
                            )
                            UiCardAction(
                                label = block.confirmLabel.ifBlank { tr("Подтвердить", "Confirm") },
                                enabled = interactive,
                                primary = true,
                                icon = AppIcons.Check,
                                onClick = { onAction(UiBlockAnswer.Confirm(accepted = true)) }
                            )
                        }
                    }
                    UiBlockKind.CHOICE -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            block.options.forEach { option ->
                                UiChoiceRow(
                                    label = option.label,
                                    enabled = interactive,
                                    onClick = { onAction(UiBlockAnswer.Choice(option.label)) }
                                )
                            }
                        }
                    }
                    UiBlockKind.INPUT -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(ThemeTokens.RadiusMd),
                                color = du.bgCode,
                                border = BorderStroke(1.dp, du.borderSubtle)
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
                                    if (inputText.isEmpty()) {
                                        Text(
                                            text = block.placeholder.ifBlank {
                                                tr("Введите ответ…", "Type your answer…")
                                            },
                                            color = du.textDim,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = inputText,
                                        onValueChange = { if (it.length <= 300) inputText = it },
                                        enabled = interactive,
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(color = du.textPrimary),
                                        cursorBrush = SolidColor(du.textPrimary),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            UiCardAction(
                                label = block.submitLabel.ifBlank { tr("Отправить", "Send") },
                                enabled = interactive && inputText.isNotBlank(),
                                primary = true,
                                icon = AppIcons.Send,
                                onClick = { onAction(UiBlockAnswer.Input(inputText)) }
                            )
                        }
                    }
                    UiBlockKind.ENABLE_AGENT -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            UiCardAction(
                                label = block.cancelLabel.ifBlank { tr("Отмена", "Cancel") },
                                enabled = interactive,
                                primary = false,
                                icon = AppIcons.Close,
                                onClick = { onAction(UiBlockAnswer.EnableAgent(accepted = false)) }
                            )
                            UiCardAction(
                                label = block.confirmLabel.ifBlank { tr("Включить", "Enable") },
                                enabled = interactive,
                                primary = true,
                                icon = AppIcons.Terminal,
                                onClick = { onAction(UiBlockAnswer.EnableAgent(accepted = true)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UiChoiceRow(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val shape = RoundedCornerShape(ThemeTokens.RadiusMd)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = du.bgSurfaceSub,
        border = BorderStroke(1.dp, du.borderSubtle)
    ) {
        Text(
            text = label,
            color = du.textBody,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun UiCardAction(
    label: String,
    enabled: Boolean,
    primary: Boolean,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val shape = RoundedCornerShape(ThemeTokens.RadiusPill)
    val background = if (primary) du.textPrimary else du.bgSurfaceSub
    val foreground = if (primary) du.bgPage else du.textBody
    Surface(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        shape = shape,
        color = background,
        border = if (primary) null else BorderStroke(1.dp, du.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                color = foreground,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun uiBlockIcon(kind: UiBlockKind): ImageVector = when (kind) {
    UiBlockKind.CONFIRM -> AppIcons.AlertCircle
    UiBlockKind.CHOICE -> AppIcons.MoreDots
    UiBlockKind.INPUT -> AppIcons.Edit
    UiBlockKind.ENABLE_AGENT -> AppIcons.Terminal
}
