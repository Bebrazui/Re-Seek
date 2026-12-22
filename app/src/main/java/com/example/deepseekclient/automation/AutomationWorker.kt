package com.example.deepseekclient.automation

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.deepseekclient.DeepSeekApplication
import com.example.deepseekclient.MainActivity
import com.example.deepseekclient.R
import com.example.deepseekclient.assist.AssistOverlayActivity
import com.example.deepseekclient.data.ChatHistoryParser
import com.example.deepseekclient.data.DeepSeekChatEvent
import com.example.deepseekclient.data.DeepSeekToolParser
import com.example.deepseekclient.data.IndexedMessageSnippet
import com.example.deepseekclient.data.automation.AutomationPreCheck
import com.example.deepseekclient.data.automation.AutomationRule
import com.example.deepseekclient.data.automation.PreCheckOutcome
import okhttp3.Request
import java.io.IOException

/** Short-lived background worker: runs optional HTTPS pre-check, calls DeepSeek only when triggered, then exits. */
class AutomationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ruleId = inputData.getString(AutomationScheduler.KEY_RULE_ID) ?: return Result.success()
        val app = applicationContext as? DeepSeekApplication ?: return Result.failure()
        val container = app.container
        val store = container.automationStore
        val rule = store.findById(ruleId) ?: return Result.success()
        if (!rule.enabled) return Result.success()

        var nextHash: String? = null
        if (rule.checkUrl.isNotBlank()) {
            if (!AutomationPreCheck.isSafeHttpsUrl(rule.checkUrl)) {
                store.updateStatus(ruleId, "INVALID_URL")
                return Result.success()
            }
            val checkOutcome = runCatching {
                val req = Request.Builder().url(rule.checkUrl).get().build()
                container.transport.execute(req).use { resp ->
                    val raw = resp.body?.source()?.let { src ->
                        src.request(MAX_PRECHECK_BYTES)
                        val take = minOf(src.buffer.size, MAX_PRECHECK_BYTES)
                        src.buffer.clone().readUtf8(take)
                    }.orEmpty()
                    AutomationPreCheck.evaluate(rule, resp.code, raw)
                }
            }.getOrElse { err ->
                store.updateStatus(ruleId, "CHECK_ERROR:${err.javaClass.simpleName}")
                return Result.success()
            }
            when (checkOutcome) {
                is PreCheckOutcome.Skip -> {
                    store.updateStatus(ruleId, checkOutcome.status, checkHash = checkOutcome.newHash)
                    return Result.success()
                }
                is PreCheckOutcome.Run -> nextHash = checkOutcome.newHash
            }
        }

        if (container.sessions.bearerToken().isNullOrBlank()) {
            store.updateStatus(ruleId, "NO_AUTH", checkHash = nextHash)
            return Result.success()
        }

        var sessionCreated = false
        return try {
            val session = container.chatRepo.createSession()
            sessionCreated = true
            var currentSession = session
            var answerText = ""
            if (rule.agentEnabled) {
                container.alpineRuntime.ensureReady().getOrThrow()
                val allowedTools = DeepSeekToolParser.ALLOWED_TOOLS + DeepSeekToolParser.SKILL_TOOLS
                var outgoing = buildString {
                    append(
                        container.toolExecutor.buildDirective(
                            hasStoragePermission = false,
                            defaultTimeoutSec = AGENT_TIMEOUT_SEC,
                            conciseAnswers = true
                        )
                    )
                    append("\n\n[Запрос пользователя]\n")
                    append(rule.prompt)
                }
                for (step in 0 until MAX_AGENT_STEPS) {
                    var stepText = ""
                    var nextParentId: Int? = currentSession.currentMessageId
                    container.chatRepo.sendReduced(
                        session = currentSession,
                        prompt = outgoing,
                        thinkingEnabled = rule.thinkingEnabled,
                        searchEnabled = rule.searchEnabled
                    ) { event, snapshot ->
                        if (event is DeepSeekChatEvent.Ready) {
                            nextParentId = event.responseMessageId ?: nextParentId
                        }
                        if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                            stepText = snapshot.responseText
                        }
                    }
                    currentSession = currentSession.copy(currentMessageId = nextParentId)
                    val calls = DeepSeekToolParser.extractToolCalls(stepText, allowedTools)
                    answerText = DeepSeekToolParser.stripMarkup(stepText, isStreaming = false)
                    if (calls.isEmpty()) break
                    val outputs = calls.map { call ->
                        container.toolExecutor.execute(
                            tool = call.tool,
                            args = call.args,
                            defaultTimeoutSec = AGENT_TIMEOUT_SEC,
                            thinkingEnabled = rule.thinkingEnabled
                        ).outputForModel
                    }
                    outgoing = if (step + 1 >= MAX_AGENT_STEPS - 1) {
                        "[шаг ${step + 2}/$MAX_AGENT_STEPS — подведи итог без инструментов]\n[TOOL OUTPUT]\n${outputs.joinToString("\n\n")}"
                    } else {
                        "[TOOL OUTPUT]\n${outputs.joinToString("\n\n")}"
                    }
                }
            } else {
                container.chatRepo.sendReduced(
                    session = currentSession,
                    prompt = rule.prompt,
                    thinkingEnabled = rule.thinkingEnabled,
                    searchEnabled = rule.searchEnabled
                ) { event, snapshot ->
                    if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                        answerText = snapshot.responseText
                    }
                }
            }
            runCatching {
                val rawHistory = container.chatRepo.fetchHistoryRaw(session.id)
                val parsed = ChatHistoryParser.parse(rawHistory)
                val turns = parsed.messages.map {
                    IndexedMessageSnippet(fromUser = it.role.equals("USER", ignoreCase = true), text = it.content)
                }
                container.localChatCache.saveRawHistory(
                    session = parsed.session.copy(title = parsed.session.title ?: rule.title),
                    rawJson = rawHistory,
                    markdownTurns = turns
                )
            }
            store.updateStatus(
                id = ruleId,
                status = "OK",
                sessionId = session.id,
                checkHash = nextHash
            )
            postCompletionNotification(rule, session.id, answerText)
            Result.success()
        } catch (io: IOException) {
            store.updateStatus(ruleId, "ERR:${io.message?.take(60) ?: io.javaClass.simpleName}")
            if (sessionCreated) Result.success() else Result.retry()
        } catch (e: Exception) {
            store.updateStatus(ruleId, "ERR:${e.javaClass.simpleName}")
            Result.success()
        }
    }

    private fun postCompletionNotification(rule: AutomationRule, sessionId: String, answer: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Автоматизации",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        nm.createNotificationChannel(channel)
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AssistOverlayActivity.EXTRA_OPEN_SESSION_ID, sessionId)
        }
        val pi = PendingIntent.getActivity(
            applicationContext,
            sessionId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val preview = answer.replace(Regex("\\s+"), " ").trim().take(180)
            .ifBlank { "Ответ сохранён в чате." }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(rule.title)
            .setContentText(preview)
            .setStyle(NotificationCompat.BigTextStyle().bigText(preview))
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(rule.id.hashCode(), notification)
    }

    private companion object {
        const val CHANNEL_ID = "reseek_automations"
        const val MAX_PRECHECK_BYTES = 131_072L
        const val MAX_AGENT_STEPS = 5
        const val AGENT_TIMEOUT_SEC = 25
    }
}
