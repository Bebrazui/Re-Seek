package com.example.deepseekclient.automation

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.deepseekclient.data.automation.AutomationRule
import com.example.deepseekclient.data.automation.AutomationScheduleMath
import com.example.deepseekclient.data.automation.AutomationScheduleType
import com.example.deepseekclient.data.automation.AutomationStore
import java.util.concurrent.TimeUnit

object AutomationScheduler {
    const val KEY_RULE_ID = "rule_id"
    const val ACTION_RUN_ALARM = "com.example.deepseekclient.ACTION_RUN_AUTOMATION"

    private fun periodicName(id: String) = "reseek_auto_periodic_$id"
    private fun onceName(id: String) = "reseek_auto_once_$id"

    fun syncAll(context: Context, store: AutomationStore = AutomationStore(context)) {
        store.loadAll().forEach { syncRule(context, it) }
    }

    fun syncRule(context: Context, rule: AutomationRule) {
        cancelRule(context, rule.id)
        if (!rule.enabled) return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        when (rule.scheduleType) {
            AutomationScheduleType.PERIODIC -> {
                val interval = rule.intervalMinutes.coerceIn(15, 7 * 24 * 60).toLong()
                val req = PeriodicWorkRequestBuilder<AutomationWorker>(interval, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .setInputData(Data.Builder().putString(KEY_RULE_ID, rule.id).build())
                    .build()
                WorkManager.getInstance(context)
                    .enqueueUniquePeriodicWork(periodicName(rule.id), ExistingPeriodicWorkPolicy.UPDATE, req)
            }
            AutomationScheduleType.DAILY_TIME -> {
                scheduleDailyAlarm(context, rule)
            }
        }
    }

    fun cancelRule(context: Context, ruleId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(periodicName(ruleId))
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(alarmPendingIntent(context, ruleId))
    }

    fun runNow(context: Context, ruleId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = OneTimeWorkRequestBuilder<AutomationWorker>()
            .setConstraints(constraints)
            .setInputData(Data.Builder().putString(KEY_RULE_ID, ruleId).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(onceName(ruleId), ExistingWorkPolicy.REPLACE, req)
    }

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return am.canScheduleExactAlarms()
    }

    internal fun scheduleDailyAlarm(context: Context, rule: AutomationRule) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = AutomationScheduleMath.nextDailyTriggerMillis(rule.hour, rule.minute)
        val pi = alarmPendingIntent(context, rule.id)
        if (canScheduleExactAlarms(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    private fun alarmPendingIntent(context: Context, ruleId: String): PendingIntent {
        val intent = Intent(context, AutomationAlarmReceiver::class.java).apply {
            action = ACTION_RUN_ALARM
            putExtra(KEY_RULE_ID, ruleId)
        }
        return PendingIntent.getBroadcast(
            context,
            ruleId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class AutomationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ruleId = intent.getStringExtra(AutomationScheduler.KEY_RULE_ID) ?: return
        val store = AutomationStore(context)
        val rule = store.findById(ruleId) ?: return
        if (!rule.enabled) return
        if (rule.scheduleType == AutomationScheduleType.DAILY_TIME &&
            rule.lastRunAtMs > 0L &&
            System.currentTimeMillis() - rule.lastRunAtMs < 600_000L
        ) {
            AutomationScheduler.scheduleDailyAlarm(context, rule)
            return
        }
        AutomationScheduler.runNow(context, ruleId)
        if (rule.scheduleType == AutomationScheduleType.DAILY_TIME) {
            AutomationScheduler.scheduleDailyAlarm(context, rule)
        }
    }
}

class AutomationBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            AutomationScheduler.syncAll(context)
        }
    }
}
