package com.example.deepseekclient.shizuku

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.example.deepseekclient.BuildConfig
import com.example.deepseekclient.data.AgentToolResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.util.Locale

/**
 * Token-efficient Android phone control bridge over Shizuku UserService (UID 2000).
 * Exposes two tools via the bundled `shizuku_adb` connector:
 * - `shizuku_adb.screen`: compressed indexed UI map (~300-600 tokens)
 * - `shizuku_adb.act`: tap/type/key/swipe/open/shell with element IDs and optional refresh
 */
class ShizukuPhoneBridge(context: Context) {
    private val appContext = context.applicationContext
    private val bindMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var shellService: IShizukuShellService? = null

    @Volatile
    private var lastNodes: List<UiNodeCompact> = emptyList()

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, ShizukuShellService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("shizuku_shell")
        .tag("reseek_shizuku_shell")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    fun isBinderAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean =
        isBinderAlive() && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

    fun requestPermissionIfPossible(): String? {
        if (!isBinderAlive()) {
            return "Shizuku не запущен. Откройте приложение Shizuku, запустите службу и попробуйте снова."
        }
        if (hasPermission()) return null
        return runCatching {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            null
        }.getOrElse { it.message ?: "Не удалось запросить доступ у Shizuku" }
    }

    suspend fun execute(
        toolName: String,
        args: JSONObject,
        timeoutSec: Int
    ): AgentToolResult = withContext(Dispatchers.IO) {
        if (!isBinderAlive()) {
            return@withContext fail(
                toolName,
                "Shizuku не запущен. Запустите службу в приложении Shizuku."
            )
        }
        if (!hasPermission()) {
            runCatching { Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE) }
            return@withContext fail(
                toolName,
                "Нет разрешения Shizuku. Подтвердите запрос доступа для Re:seek в Shizuku и повторите."
            )
        }

        val service = ensureBoundService()
            ?: return@withContext fail(toolName, "Не удалось подключиться к Shizuku UserService.")

        when (toolName) {
            "shizuku_adb.screen" -> runScreen(service, args, timeoutSec)
            "shizuku_adb.act" -> runAction(service, args, timeoutSec)
            else -> fail(toolName, "Неизвестный инструмент Shizuku: $toolName")
        }
    }

    private suspend fun ensureBoundService(): IShizukuShellService? {
        shellService?.let { existing ->
            if (existing.asBinder().pingBinder()) return existing
            shellService = null
        }
        return bindMutex.withLock {
            shellService?.let { existing ->
                if (existing.asBinder().pingBinder()) return@withLock existing
                shellService = null
            }
            val deferred = CompletableDeferred<IShizukuShellService?>()
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    val svc = if (binder != null && binder.pingBinder()) {
                        IShizukuShellService.Stub.asInterface(binder)
                    } else null
                    shellService = svc
                    if (!deferred.isCompleted) deferred.complete(svc)
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    shellService = null
                }
            }
            val started = runCatching {
                Shizuku.bindUserService(userServiceArgs, conn)
                true
            }.getOrDefault(false)
            if (!started) return@withLock null
            withTimeoutOrNull(6_000L) { deferred.await() }
        }
    }

    private fun execRaw(service: IShizukuShellService, cmd: String, timeoutSec: Int): Pair<Int, String> {
        val raw = runCatching { service.exec(cmd, timeoutSec) }
            .getOrElse { return -1 to (it.message ?: "Binder call failed") }
        return when {
            raw.startsWith("EXIT:") -> {
                val nl = raw.indexOf('\n')
                val code = raw.substring(5, if (nl >= 0) nl else raw.length).trim().toIntOrNull() ?: 0
                val body = if (nl >= 0) raw.substring(nl + 1) else ""
                code to body
            }
            raw.startsWith("ERR:") -> -1 to raw.removePrefix("ERR:")
            else -> 0 to raw
        }
    }

    private fun runScreen(
        service: IShizukuShellService,
        args: JSONObject,
        timeoutSec: Int
    ): AgentToolResult {
        val filter = args.optString("filter").takeIf { it.isNotBlank() && it != "null" }
        val maxItems = args.optInt("max_items", 45).coerceIn(5, 80)
        val dumpCmd = "uiautomator dump $DUMP_PATH >/dev/null 2>&1 && cat $DUMP_PATH"
        val (code, xml) = execRaw(service, dumpCmd, timeoutSec.coerceIn(5, 25))
        if (code != 0 || !xml.contains("<hierarchy")) {
            val snippet = xml.trim().take(240).ifBlank { "uiautomator dump failed (code=$code)" }
            return fail("shizuku_adb.screen", snippet)
        }
        val compressed = ShizukuUiTreeCompressor.compress(
            xml = xml,
            filter = filter,
            maxItems = maxItems
        )
        lastNodes = compressed.elements
        val summary = buildString {
            compressed.packageName?.let { append(it).append(" · ") }
            append(compressed.elements.size).append(" эл.")
        }
        return AgentToolResult(
            ok = true,
            tool = "shizuku_adb.screen",
            title = "Экран (Shizuku)",
            summary = summary,
            detail = compressed.compactText,
            outputForModel = compressed.compactText
        )
    }

    private suspend fun runAction(
        service: IShizukuShellService,
        args: JSONObject,
        timeoutSec: Int
    ): AgentToolResult {
        val op = args.optString("op").trim().lowercase(Locale.ROOT)
        val nodeId = if (args.has("id") && !args.isNull("id")) args.optInt("id", -1) else -1
        val text = args.optString("text").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val refresh = args.optBoolean("refresh", false)

        val targetNode = if (nodeId >= 0) lastNodes.firstOrNull { it.id == nodeId } else null
        if (nodeId >= 0 && targetNode == null) {
            return fail(
                "shizuku_adb.act",
                "Элемент [$nodeId] не найден в последнем снимке. Сначала вызовите shizuku_adb.screen."
            )
        }

        val actionSummary: String
        val (code, output) = when (op) {
            "tap" -> {
                val x = targetNode?.cx ?: args.optInt("x", -1)
                val y = targetNode?.cy ?: args.optInt("y", -1)
                if (x < 0 || y < 0) return fail("shizuku_adb.act", "Укажите id элемента или координаты x, y.")
                actionSummary = if (targetNode != null) "tap [$nodeId] \"${targetNode.label}\" @$x,$y" else "tap @$x,$y"
                execRaw(service, "input tap $x $y", timeoutSec)
            }

            "type" -> {
                if (text.isEmpty()) return fail("shizuku_adb.act", "Укажите text для ввода.")
                if (targetNode != null) {
                    execRaw(service, "input tap ${targetNode.cx} ${targetNode.cy}", timeoutSec)
                    delay(180)
                }
                actionSummary = "type \"${text.take(40)}\""
                if (text.all { it.code in 32..126 } && !text.contains('\'')) {
                    val escaped = text.replace(" ", "%s")
                    execRaw(service, "input text '$escaped'", timeoutSec)
                } else {
                    setClipboardOnMain(text)
                    delay(120)
                    execRaw(service, "input keyevent 279", timeoutSec)
                }
            }

            "key" -> {
                if (text.isEmpty()) return fail("shizuku_adb.act", "Укажите клавишу в text (BACK, HOME, ENTER, RECENTS и т.д.).")
                val keycode = mapKeyName(text)
                actionSummary = "key $keycode"
                execRaw(service, "input keyevent $keycode", timeoutSec)
            }

            "swipe" -> {
                val x1 = args.optInt("x", 540)
                val y1 = args.optInt("y", 1600)
                val x2 = args.optInt("x2", 540)
                val y2 = args.optInt("y2", 600)
                val dur = args.optInt("duration_ms", 260).coerceIn(80, 1500)
                actionSummary = "swipe ($x1,$y1)->($x2,$y2)"
                execRaw(service, "input swipe $x1 $y1 $x2 $y2 $dur", timeoutSec)
            }

            "open" -> {
                if (text.isEmpty()) return fail("shizuku_adb.act", "Укажите package name в text (например com.android.settings).")
                val safePkg = text.replace(Regex("[^a-zA-Z0-9._]"), "")
                actionSummary = "open $safePkg"
                execRaw(service, "monkey -p $safePkg -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1", timeoutSec)
            }

            "shell" -> {
                if (text.isEmpty()) return fail("shizuku_adb.act", "Укажите shell-команду в text.")
                actionSummary = "shell ${text.take(48)}"
                execRaw(service, text, timeoutSec)
            }

            else -> return fail("shizuku_adb.act", "Неизвестная операция op=\"$op\". Доступны: tap, type, key, swipe, open, shell.")
        }

        if (code != 0) {
            val err = output.trim().take(320).ifBlank { "exit=$code" }
            return fail("shizuku_adb.act", "$actionSummary -> $err")
        }

        val modelOutput = buildString {
            append("OK: ").append(actionSummary)
            val cleanOut = output.trim().take(800)
            if (op == "shell" && cleanOut.isNotEmpty()) {
                append('\n').append(cleanOut)
            }
            if (refresh) {
                delay(450)
                val refreshed = runScreen(service, JSONObject(), timeoutSec)
                if (refreshed.ok) {
                    append("\n\n").append(refreshed.outputForModel)
                }
            }
        }

        return AgentToolResult(
            ok = true,
            tool = "shizuku_adb.act",
            title = "Shizuku: $op",
            summary = actionSummary,
            detail = modelOutput,
            outputForModel = modelOutput
        )
    }

    private suspend fun setClipboardOnMain(value: String) {
        val done = CompletableDeferred<Unit>()
        mainHandler.post {
            runCatching {
                val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("reseek", value))
            }
            done.complete(Unit)
        }
        done.await()
    }

    private fun mapKeyName(raw: String): String = when (raw.trim().uppercase(Locale.ROOT)) {
        "BACK" -> "4"
        "HOME" -> "3"
        "RECENTS", "OVERVIEW" -> "187"
        "ENTER" -> "66"
        "DEL", "BACKSPACE" -> "67"
        "POWER" -> "26"
        "VOL_UP" -> "24"
        "VOL_DOWN" -> "25"
        "PASTE" -> "279"
        else -> raw.trim().replace(Regex("[^A-Za-z0-9_]"), "")
    }

    private fun fail(tool: String, message: String): AgentToolResult = AgentToolResult(
        ok = false,
        tool = tool,
        title = "Shizuku",
        summary = message.take(80),
        detail = message,
        outputForModel = "ERROR: $message"
    )

    companion object {
        const val CONNECTOR_ID = "shizuku_adb"
        const val SHIZUKU_PERMISSION_REQUEST_CODE = 4201
        private const val DUMP_PATH = "/data/local/tmp/reseek_ui.xml"
    }
}
