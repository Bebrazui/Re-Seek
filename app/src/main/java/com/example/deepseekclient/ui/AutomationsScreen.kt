package com.example.deepseekclient.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.deepseekclient.automation.AutomationScheduler
import com.example.deepseekclient.data.automation.AutomationRule

@Composable
fun AutomationsScreen(
    rules: List<AutomationRule>,
    onUpsert: (AutomationRule) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onRunNow: (String) -> Unit,
    onDelete: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    onCreateInChat: () -> Unit,
    onDismiss: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkNotifGranted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun checkBatteryUnrestricted(): Boolean {
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    var notifGranted by remember { mutableStateOf(checkNotifGranted()) }
    var exactAllowed by remember { mutableStateOf(AutomationScheduler.canScheduleExactAlarms(context)) }
    var batteryUnrestricted by remember { mutableStateOf(checkBatteryUnrestricted()) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted
    }

    // Automatically re-check permission statuses when returning from system settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = checkNotifGranted()
                exactAllowed = AutomationScheduler.canScheduleExactAlarms(context)
                batteryUnrestricted = checkBatteryUnrestricted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Prompt notification permission right away when opening Automations on Android 13+.
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifGranted) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = du.bgPage
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onDismiss, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = AppIcons.ArrowBack,
                        contentDescription = tr("Назад", "Back"),
                        tint = du.textPrimary
                    )
                }
                Text(
                    text = tr("Автоматизации", "Automations"),
                    color = du.textPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(ThemeTokens.RadiusPill),
                    color = du.bgSurface,
                    border = BorderStroke(1.dp, du.borderSubtle),
                    modifier = Modifier
                        .clip(RoundedCornerShape(ThemeTokens.RadiusPill))
                        .clickable(onClick = onCreateInChat)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Terminal,
                            contentDescription = null,
                            tint = du.textPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = tr("Создать в чате", "Create in chat"),
                            color = du.textPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            HorizontalDivider(color = du.borderSubtle)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val needsAnyPermission = !notifGranted || !exactAllowed || !batteryUnrestricted
                if (needsAnyPermission) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(ThemeTokens.RadiusLg),
                        color = du.bgSurface,
                        border = BorderStroke(1.dp, du.borderDefault)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = tr("Разрешения", "Permissions"),
                                color = du.textMuted,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium
                            )
                            if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                PermissionActionRow(
                                    label = tr("Уведомления о результатах", "Result notifications"),
                                    buttonLabel = tr("Разрешить", "Allow"),
                                    onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                )
                            }
                            if (!exactAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                PermissionActionRow(
                                    label = tr("Точные будильники", "Exact alarms"),
                                    buttonLabel = tr("Открыть", "Open"),
                                    onClick = {
                                        runCatching {
                                            val intent = Intent(
                                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                            context.startActivity(intent)
                                        }
                                    }
                                )
                            }
                            if (!batteryUnrestricted) {
                                PermissionActionRow(
                                    label = tr("Без ограничений батареи", "Battery unrestricted"),
                                    buttonLabel = tr("Открыть", "Open"),
                                    onClick = {
                                        runCatching {
                                            val intent = Intent(
                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                            context.startActivity(intent)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                AutomationsSettingsContent(
                    rules = rules,
                    onUpsert = onUpsert,
                    onToggle = onToggle,
                    onRunNow = onRunNow,
                    onDelete = onDelete,
                    onOpenSession = onOpenSession
                )
            }
        }
    }
}

@Composable
private fun PermissionActionRow(
    label: String,
    buttonLabel: String,
    onClick: () -> Unit
) {
    val du = MaterialTheme.deepUpgrade
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = du.textBody,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = buttonLabel,
            color = du.textPrimary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(ThemeTokens.RadiusSm))
                .clickable(onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 5.dp)
        )
    }
}
