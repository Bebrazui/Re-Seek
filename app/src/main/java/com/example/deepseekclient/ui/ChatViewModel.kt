package com.example.deepseekclient.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.deepseekclient.AppContainer
import com.example.deepseekclient.data.AgentToolEvent
import com.example.deepseekclient.data.AsrStreamSession
import com.example.deepseekclient.data.CallStartResult
import com.example.deepseekclient.data.AttachmentRouting
import com.example.deepseekclient.data.AttachmentTarget
import com.example.deepseekclient.data.ChatBlockType
import com.example.deepseekclient.data.ChatHistoryParser
import com.example.deepseekclient.data.ChatHistoryResult
import com.example.deepseekclient.data.ChatLimitError
import com.example.deepseekclient.data.ChatMessageSearchMatch
import com.example.deepseekclient.data.ChatSession
import com.example.deepseekclient.data.ChatStreamBlock
import com.example.deepseekclient.data.ChatUiBlock
import com.example.deepseekclient.data.ChatUiBlocks
import com.example.deepseekclient.data.DeepSeekAccountState
import com.example.deepseekclient.data.DeepSeekBizException
import com.example.deepseekclient.data.DeepSeekChatEvent
import com.example.deepseekclient.data.DeepSeekChatSnapshot
import com.example.deepseekclient.data.DeepSeekToolParser
import com.example.deepseekclient.data.DeepSeekVoiceProtocol
import com.example.deepseekclient.data.HttpStatusException
import com.example.deepseekclient.data.IndexedMessageSnippet
import com.example.deepseekclient.data.LiveMicrophoneCapture
import com.example.deepseekclient.data.LiveReactionBank
import com.example.deepseekclient.data.LiveVadDetector
import com.example.deepseekclient.data.MemoryFact
import com.example.deepseekclient.data.MemoryWorkspaceSnapshot
import com.example.deepseekclient.data.QuoteSupport
import com.example.deepseekclient.data.ReasoningLevels
import com.example.deepseekclient.data.ResearchLevels
import com.example.deepseekclient.data.ResearchPromptDigest
import com.example.deepseekclient.data.ResearchPrompts
import com.example.deepseekclient.data.SearchCitation
import com.example.deepseekclient.data.ServerChatStatus
import com.example.deepseekclient.data.ServerLimitErrorKind
import com.example.deepseekclient.data.ServerLimitErrorParser
import com.example.deepseekclient.data.StreamingPcmAudioPlayer
import com.example.deepseekclient.data.TokenEconomy
import com.example.deepseekclient.data.TokenStatsSnapshot
import com.example.deepseekclient.data.TokenUsageStats
import com.example.deepseekclient.data.UiBlockAnswer
import com.example.deepseekclient.data.UiBlockKind
import com.example.deepseekclient.data.Workspace
import com.example.deepseekclient.data.connectors.ConnectorImportSupport
import com.example.deepseekclient.data.connectors.ConnectorManifest
import com.example.deepseekclient.data.connectors.PendingConnectorImport
import com.example.deepseekclient.data.skills.SkillEntry
import com.example.deepseekclient.data.skills.SkillRepository
import com.example.deepseekclient.data.sanitizeWorkspaceDirName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToLong

enum class ToolApprovalDecision { ALLOW_ONCE, ALLOW_CHAT, DENY }

private data class ResearchStepResult(
    val text: String,
    val thinking: String,
    val citations: List<SearchCitation>
)

data class PendingToolApproval(
    val tool: String,
    val title: String,
    val detail: String,
    val response: CompletableDeferred<ToolApprovalDecision>,
    val allowAlways: Boolean = true,
    val warningText: String? = null
)

@Immutable
data class ChatAttachment(
    val localId: String,
    val name: String,
    val isImage: Boolean,
    val statusText: String,
    val serverId: String? = null,
    val uploading: Boolean = false,
    val error: String? = null,
    val preview: ImageBitmap? = null,
    val alpinePath: String? = null,
    val target: AttachmentTarget = AttachmentTarget.CHAT,
    val sizeBytes: Long = 0L,
    val localFilePath: String? = null,
    val mimeType: String = "application/octet-stream"
)

@Immutable
data class MessageAttachmentPreview(
    val isImage: Boolean,
    val preview: ImageBitmap? = null,
    val fileName: String? = null
)

class ChatViewModel(private val container: AppContainer) : ViewModel() {
    private val appContext: Application = container.app
    private val authRepo = container.authRepo
    private val chatRepo = container.chatRepo
    private val callRepo = container.callRepo
    private var activeTrtcSessionId: String? = null
    private var trtcModeActive = false
    private var liveCallJob: Job? = null
    private val fileUploadRepo = container.fileUploadRepo
    private val alpineRuntime = container.alpineRuntime
    private val toolExecutor = container.toolExecutor
    private val connectorRepo = container.connectorRepo
    private val connectorSecrets = container.connectorSecrets
    private val skillRepo = container.skillRepo
    private val connectorRuntime = container.connectorRuntime
    private val memoryStore = container.memoryWorkspaceStore
    private val searchIndex = container.chatSearchIndex
    private val localChatCache = container.localChatCache
    private var syncChatsJob: Job? = null
    private val tokenStatsStore = container.tokenStatsStore
    private val voiceRepo = container.voiceRepo
    private val shareApi = com.example.deepseekclient.data.DeepSeekShareApi(container.transport)

    private var memorySnapshot by mutableStateOf(memoryStore.snapshot())
    var autoMemoryEnabled by mutableStateOf(memorySnapshot.autoMemoryEnabled)
        private set
    var workspaces by mutableStateOf(memorySnapshot.workspaces)
        private set
    var activeWorkspaceId by mutableStateOf(memorySnapshot.activeWorkspaceId)
        private set
    var globalMemoryFacts by mutableStateOf(memorySnapshot.globalFacts)
        private set
    var sessionWorkspaceMap by mutableStateOf(memorySnapshot.sessionWorkspaceMap)
        private set

    var connectors by mutableStateOf<List<ConnectorManifest>>(emptyList())
        private set
    var enabledConnectorIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var connectedConnectorIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var connectorBusyId by mutableStateOf<String?>(null)
        private set
    private var connectorToolNames by mutableStateOf<Set<String>>(emptySet())
    var bundledConnectorIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var pendingConnectorImport by mutableStateOf<PendingConnectorImport?>(null)
        private set
    var connectorImportBusy by mutableStateOf(false)
        private set
    var connectorImportError by mutableStateOf<String?>(null)
        private set

    var skills by mutableStateOf<List<SkillEntry>>(emptyList())
        private set
    var enabledSkillIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var skillsError by mutableStateOf<String?>(null)
        private set

    var account by mutableStateOf<DeepSeekAccountState?>(authRepo.currentSession())
        private set
    var isDarkTheme by mutableStateOf(container.uiPrefs.isDarkTheme())
        private set
    var uiScale by mutableFloatStateOf(container.uiPrefs.uiScale())
        private set
    var automationRules by mutableStateOf(container.automationStore.loadAll())
        private set
    var pendingAutomationPermissionCheck by mutableStateOf(false)
        private set
    val enabledSkillsList: List<SkillEntry>
        get() = skills.filter { it.id in enabledSkillIds }
    var appLanguage by mutableStateOf(container.uiPrefs.appLanguage())
        private set
    val isEnglishUi: Boolean
        get() = AppI18n.resolveIsEnglish(appLanguage)
    var showSplash by mutableStateOf(true)
        private set

    val messages = mutableStateListOf<ChatMessage>()
    val sessionList = mutableStateListOf<ChatSession>()
    val attachments = mutableStateListOf<ChatAttachment>()

    var session by mutableStateOf<ChatSession?>(null)
        private set
    var prompt by mutableStateOf("")
    var quotedText by mutableStateOf<String?>(null)
        private set
    var temporaryChatMode by mutableStateOf(false)
        private set
    private var temporarySessionId: String? = null
    var pendingWidgetLiveVoice by mutableStateOf(false)
        private set
    var thinkingEnabled by mutableStateOf(false)
    var searchEnabled by mutableStateOf(false)
    var agentEnabled by mutableStateOf(false)
    var autoApproveCommands by mutableStateOf(container.uiPrefs.isAgentAutoApprove())
        private set
    var autoExpandThinking by mutableStateOf(container.uiPrefs.isAutoExpandThinking())
        private set
    var commandTimeoutSec by mutableIntStateOf(container.uiPrefs.agentTimeoutSec())
        private set
    var userMemory by mutableStateOf(container.uiPrefs.userMemory())
        private set
    var responseLanguage by mutableStateOf(container.uiPrefs.responseLanguage())
        private set
    var photoPickerMode by mutableStateOf(container.uiPrefs.photoPickerMode())
        private set
    var filePickerMode by mutableStateOf(container.uiPrefs.filePickerMode())
        private set
    var customPickers by mutableStateOf(container.uiPrefs.customPickers())
        private set
    var agentAutoApprove by mutableStateOf(container.uiPrefs.isAgentAutoApprove())
    var tokenEconomyEnabled by mutableStateOf(container.uiPrefs.tokenEconomyEnabled())
        private set
    var conciseAnswers by mutableStateOf(container.uiPrefs.conciseAnswers())
        private set
    var tokenLimitsEnabled by mutableStateOf(container.uiPrefs.tokenLimitsEnabled())
        private set
    var tokenLimit5h by mutableStateOf(container.uiPrefs.tokenLimit5h())
        private set
    var tokenLimitDaily by mutableStateOf(container.uiPrefs.tokenLimitDaily())
        private set
    var tokenLimitMonthly by mutableStateOf(container.uiPrefs.tokenLimitMonthly())
        private set
    var toolResultDelayMs by mutableIntStateOf(container.uiPrefs.toolResultDelayMs())
        private set
    var reasoningLevel by mutableIntStateOf(container.uiPrefs.reasoningLevel())
        private set
    // Research requires both Search and Think (which default to off on launch), so never restore it armed alone.
    var researchLevel by mutableIntStateOf(ResearchLevels.MIN_LEVEL)
        private set
    var tokenStats by mutableStateOf(tokenStatsStore.snapshot())
        private set
    var agentDirectiveSent by mutableStateOf(false)
        private set
    private var connectorsDirectiveSent = false
    private var skillsDirectiveSent = false
    private var contextHeaderSent = false
    private var lastSentReasoningLevel = -1
    private var uiSpecSent = false
    private var pendingAgentDisabledNotice = false
    private var automationModeActive = false

    var streaming by mutableStateOf(false)
        private set
    var activeAssistantIndex by mutableStateOf<Int?>(null)
        private set
    var interruptedAssistantIndex by mutableStateOf<Int?>(null)
        private set
    var errorText by mutableStateOf<String?>(null)
        private set
    var limitError by mutableStateOf<ChatLimitError?>(null)
        private set
    var serverChatStatus by mutableStateOf<ServerChatStatus?>(null)
        private set
    var loadingServerStatus by mutableStateOf(false)
        private set
    var serverStatusError by mutableStateOf<String?>(null)
        private set
    var streamStageOverride by mutableStateOf("")
        private set

    var sessionsHasMore by mutableStateOf(false)
        private set
    var loadingSessions by mutableStateOf(false)
        private set
    var sessionsError by mutableStateOf<String?>(null)
        private set
    var searchMatches by mutableStateOf<Map<String, ChatMessageSearchMatch>>(emptyMap())
        private set
    var indexingSearch by mutableStateOf(false)
        private set
    var pendingScrollToMessageIndex by mutableStateOf<Int?>(null)
        private set

    private var searchIndexJob: Job? = null
    private var activeSearchQuery: String = ""

    var asciiRippleTrigger by mutableIntStateOf(0)
        private set

    var alpineReady by mutableStateOf(alpineRuntime.isReady())
        private set
    var alpineBusy by mutableStateOf(false)
        private set
    var pendingApproval by mutableStateOf<PendingToolApproval?>(null)
        private set

    var liveMetrics by mutableStateOf(UsageMetrics())
        private set
    var liveState by mutableStateOf(LiveVoiceUiState())
        private set
    private val liveReactionBank = LiveReactionBank(appContext)
    var liveReactionsEnabled by mutableStateOf(container.uiPrefs.isLiveReactionsEnabled())
        private set
    var liveReactionsPreparing by mutableStateOf(false)
        private set
    var liveReactionsDone by mutableIntStateOf(0)
        private set
    var liveReactionsTotal by mutableIntStateOf(LiveReactionBank.CLIPS.size)
        private set
    var liveReactionsCurrentLabel by mutableStateOf("")
        private set
    var liveReactionsReadyCount by mutableIntStateOf(liveReactionBank.readyCount())
        private set
    var liveReactionsError by mutableStateOf<String?>(null)
        private set
    var speakingMessageId by mutableStateOf<Int?>(null)
        private set

    private var activeJob: Job? = null
    private var speakJob: Job? = null
    private var liveMicJob: Job? = null
    private var liveTurnJob: Job? = null
    private var liveReactionsJob: Job? = null
    private var activeAsrSession: AsrStreamSession? = null
    private var activeAudioPlayer: StreamingPcmAudioPlayer? = null
    private var activeBackchannelPlayer: StreamingPcmAudioPlayer? = null
    private var liveReactionVariantIndex = 0
    private val backchannelPlaying = AtomicBoolean(false)
    @Volatile
    private var backchannelMuteUntilMs = 0L
    private var liveDirectiveSent = false
    private val liveTurnRunning = AtomicBoolean(false)
    private val liveTurnGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private val liveStateLock = Any()
    @Volatile
    private var ttsAutoUnsupported = false

    private inline fun updateLiveState(transform: (LiveVoiceUiState) -> LiveVoiceUiState) {
        synchronized(liveStateLock) {
            liveState = transform(liveState)
        }
    }
    private var usageTickerJob: Job? = null
    private var activeResponseMessageId: Int? = null
    private var streamStartedAtMs: Long = 0L
    private var turnElapsedMs: Long = 0L
    private var lastTurnSpeed: Float? = null
    private var exactAccumulatedTokens: Long = 0L
    private var exactInputTokens: Long = 0L
    private var exactOutputTokens: Long = 0L
    private var exactContextProgress: Float? = null
    private var hasTurnServerStats = false
    private var turnBaseTokens: Long = 0L
    private var activeTurnUserChars: Int = 0
    private var calibratedWindowTokens: Float = DEFAULT_CONTEXT_WINDOW_TOKENS
    private var calibratedCharsPerToken: Float = DEFAULT_CHARS_PER_TOKEN
    private var sessionsLoadedOnce = false
    private var prefetchedSession: ChatSession? = null
    private var prefetchedSessionAtMs: Long = 0L
    private var sessionPrefetchDeferred: CompletableDeferred<ChatSession?>? = null

    init {
        AppI18n.isEnglish = isEnglishUi
        refreshConnectors()
        refreshSkills()
        viewModelScope.launch {
            runCatching { container.hifClient.refreshIfExpired() }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { liveReactionBank.mirrorExistingToMirror() }
            runCatching { pruneOldAttachments() }
        }
        viewModelScope.launch {
            container.shumeiStore.initializeOfficialSdk()
        }
        viewModelScope.launch {
            if (sessionList.isEmpty()) {
                val cached = withContext(Dispatchers.IO) { localChatCache.loadSessions() }
                if (cached.isNotEmpty() && sessionList.isEmpty()) {
                    sessionList.addAll(cached)
                    sessionsLoadedOnce = true
                }
            }
            if (account?.authenticated != true && authRepo.resumePendingSessionIfNeeded()) {
                account = authRepo.currentSession()
            }
            if (account?.authenticated == true) {
                loadSessionsPage(append = false)
                warmupChatPipeline()
            }
        }
    }

    fun onPromptChanged(newPrompt: String) {
        val wasBlank = prompt.isBlank()
        prompt = newPrompt
        if (wasBlank && newPrompt.isNotBlank() && !streaming && account?.authenticated == true) {
            warmupChatPipeline()
        }
    }

    private fun warmupChatPipeline() {
        if (account?.authenticated != true) return
        viewModelScope.launch { chatRepo.prewarmProof() }
        if (session == null) prefetchEmptySessionIfNeeded()
    }

    private fun prefetchEmptySessionIfNeeded() {
        if (account?.authenticated != true || session != null) return
        val fresh = prefetchedSession != null &&
            (android.os.SystemClock.elapsedRealtime() - prefetchedSessionAtMs) < SESSION_PREFETCH_TTL_MS
        if (fresh || sessionPrefetchDeferred != null) return
        val deferred = CompletableDeferred<ChatSession?>()
        sessionPrefetchDeferred = deferred
        viewModelScope.launch {
            val created = runCatching { chatRepo.createSession() }.getOrNull()
            if (created != null && session == null && sessionPrefetchDeferred === deferred) {
                prefetchedSession = created
                prefetchedSessionAtMs = android.os.SystemClock.elapsedRealtime()
            }
            if (sessionPrefetchDeferred === deferred) {
                sessionPrefetchDeferred = null
            }
            deferred.complete(created)
        }
    }

    private fun clearPrefetchedSession() {
        prefetchedSession = null
        prefetchedSessionAtMs = 0L
        sessionPrefetchDeferred?.cancel()
        sessionPrefetchDeferred = null
    }

    fun dismissSplash() {
        showSplash = false
    }

    fun refreshAutomations() {
        automationRules = container.automationStore.loadAll()
    }

    fun upsertAutomation(rule: com.example.deepseekclient.data.automation.AutomationRule) {
        automationRules = container.automationStore.upsert(rule)
        val saved = automationRules.firstOrNull { it.id == rule.normalized().id } ?: rule.normalized()
        com.example.deepseekclient.automation.AutomationScheduler.syncRule(appContext, saved)
    }

    fun toggleAutomation(id: String, enabled: Boolean) {
        val current = container.automationStore.findById(id) ?: return
        val updated = current.copy(enabled = enabled)
        automationRules = container.automationStore.upsert(updated)
        com.example.deepseekclient.automation.AutomationScheduler.syncRule(appContext, updated)
    }

    fun deleteAutomation(id: String) {
        com.example.deepseekclient.automation.AutomationScheduler.cancelRule(appContext, id)
        automationRules = container.automationStore.delete(id)
    }

    fun runAutomationNow(id: String) {
        if (container.automationStore.findById(id) == null) return
        com.example.deepseekclient.automation.AutomationScheduler.runNow(appContext, id)
    }

    fun consumeAutomationPermissionCheck() {
        pendingAutomationPermissionCheck = false
    }

    fun startAutomationInChat() {
        if (prompt.isBlank()) {
            prompt = "/${com.example.deepseekclient.data.SlashCommands.AUTOMATION_COMMAND} "
        } else if (!prompt.contains("/${com.example.deepseekclient.data.SlashCommands.AUTOMATION_COMMAND}")) {
            prompt = "/${com.example.deepseekclient.data.SlashCommands.AUTOMATION_COMMAND} $prompt"
        }
    }

    fun refreshConnectors() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { connectorRepo.loadAll() }
            val bundled = withContext(Dispatchers.IO) { connectorRepo.bundledIds() }
            val enabled = withContext(Dispatchers.IO) { connectorRepo.enabledIds() }
            val connected = withContext(Dispatchers.IO) { connectorRuntime.connectedIds(loaded) }
            val toolNames = withContext(Dispatchers.IO) { connectorRepo.executableToolNames() }
            connectors = loaded
            bundledConnectorIds = bundled
            enabledConnectorIds = enabled
            connectedConnectorIds = connected
            connectorToolNames = toolNames
        }
    }

    fun prepareConnectorImportFromUrl(rawUrl: String) {
        val clean = rawUrl.trim()
        if (clean.isEmpty() || connectorImportBusy) return
        connectorImportBusy = true
        connectorImportError = null
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val pack = ConnectorImportSupport.fetchFromHttpsUrl(clean)
                    val bundled = connectorRepo.bundledIds()
                    if (pack.manifest.id in bundled) {
                        error("Нельзя перезаписать встроенный коннектор «${pack.manifest.id}»")
                    }
                    val existing = connectorRepo.cachedAll().ifEmpty { connectorRepo.loadAll() }
                    PendingConnectorImport(
                        pack = pack,
                        willReplaceExisting = existing.any { it.id == pack.manifest.id }
                    )
                }
            }.onSuccess { pending ->
                pendingConnectorImport = pending
            }.onFailure { err ->
                connectorImportError = err.message ?: AppI18n.s(
                    "Не удалось загрузить коннектор",
                    "Failed to load connector"
                )
            }
            connectorImportBusy = false
        }
    }

    fun prepareConnectorImportFromZip(bytes: ByteArray, sourceLabel: String) {
        if (connectorImportBusy) return
        connectorImportBusy = true
        connectorImportError = null
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val pack = ConnectorImportSupport.parseZipBytes(bytes, sourceLabel)
                    val bundled = connectorRepo.bundledIds()
                    if (pack.manifest.id in bundled) {
                        error("Нельзя перезаписать встроенный коннектор «${pack.manifest.id}»")
                    }
                    val existing = connectorRepo.cachedAll().ifEmpty { connectorRepo.loadAll() }
                    PendingConnectorImport(
                        pack = pack,
                        willReplaceExisting = existing.any { it.id == pack.manifest.id }
                    )
                }
            }.onSuccess { pending ->
                pendingConnectorImport = pending
            }.onFailure { err ->
                connectorImportError = err.message ?: AppI18n.s(
                    "Не удалось прочитать ZIP коннектора",
                    "Failed to read connector ZIP"
                )
            }
            connectorImportBusy = false
        }
    }

    fun confirmConnectorImport() {
        val pending = pendingConnectorImport ?: return
        connectorImportBusy = true
        connectorImportError = null
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val installed = connectorRepo.installImportedPack(pending.pack)
                    if (!installed.auth.requiresToken) {
                        connectorRepo.setEnabled(installed.id, true)
                    }
                }
            }.onSuccess {
                pendingConnectorImport = null
                refreshConnectors()
                agentDirectiveSent = false
                connectorsDirectiveSent = false
            }.onFailure { err ->
                connectorImportError = err.message ?: AppI18n.s(
                    "Не удалось установить коннектор",
                    "Failed to install connector"
                )
            }
            connectorImportBusy = false
        }
    }

    fun dismissConnectorImport() {
        pendingConnectorImport = null
        connectorImportError = null
    }

    fun addMcpServer(rawName: String, rawUrl: String, rawToken: String) {
        val trimmedUrl = rawUrl.trim()
        val uri = runCatching { android.net.Uri.parse(trimmedUrl) }.getOrNull()
        val scheme = uri?.scheme?.lowercase()
        val host = uri?.host?.lowercase()
        if (scheme != "https" || host.isNullOrBlank()) {
            connectorImportError = AppI18n.s(
                "Укажите корректный HTTPS URL MCP-сервера.",
                "Enter a valid HTTPS MCP server URL."
            )
            return
        }
        val baseName = rawName.trim().ifBlank { host }
        val slug = baseName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(24)
            .ifBlank { "server" }
        val id = "mcp_${slug}_${(System.currentTimeMillis() % 10000L)}"
        val hasToken = rawToken.trim().isNotEmpty()
        connectorImportBusy = true
        connectorImportError = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(connectorRepo.rootDir, id).apply { mkdirs() }
                    val path = uri.encodedPath?.takeIf { it.isNotBlank() } ?: "/"
                    val origin = "https://$host" + (if (uri.port > 0) ":${uri.port}" else "")
                    val manifest = org.json.JSONObject().apply {
                        put("api", 1)
                        put("id", id)
                        put("name", baseName)
                        put("version", "1.0.0")
                        put("description", "MCP server: $origin$path")
                        put("category", "MCP")
                        put("recommended", false)
                        put("base_url", origin)
                        put("hosts", org.json.JSONArray().put(host))
                        put("auth", org.json.JSONObject().apply {
                            put("type", if (hasToken) "bearer" else "none")
                            put("header", "Authorization")
                            put("prefix", "Bearer ")
                        })
                        put("tools", org.json.JSONArray().apply {
                            put(org.json.JSONObject().apply {
                                put("name", "${id}.list_tools")
                                put("title", "Список инструментов")
                                put("description", "Запросить список доступных инструментов MCP-сервера (tools/list).")
                                put("risk", "read")
                                put("params", org.json.JSONArray())
                                put("request", org.json.JSONObject().apply {
                                    put("method", "POST")
                                    put("path", path)
                                    put("headers", org.json.JSONObject().put("Content-Type", "application/json"))
                                    put("body", """{"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}""")
                                    put("body_args", false)
                                })
                                put("response", org.json.JSONObject().apply {
                                    put("max_items", 50)
                                    put("max_chars", 6000)
                                })
                            })
                            put(org.json.JSONObject().apply {
                                put("name", "${id}.call_tool")
                                put("title", "Вызов инструмента")
                                put("description", "Вызвать инструмент MCP-сервера (tools/call) с именем tool и JSON-аргументами.")
                                put("risk", "write")
                                put("params", org.json.JSONArray().apply {
                                    put(org.json.JSONObject().apply {
                                        put("name", "tool")
                                        put("type", "string")
                                        put("required", true)
                                        put("description", "Имя MCP-инструмента")
                                    })
                                    put(org.json.JSONObject().apply {
                                        put("name", "arguments")
                                        put("type", "string")
                                        put("required", false)
                                        put("description", "JSON-объект аргументов")
                                        put("default", "{}")
                                    })
                                })
                                put("request", org.json.JSONObject().apply {
                                    put("method", "POST")
                                    put("path", path)
                                    put("headers", org.json.JSONObject().put("Content-Type", "application/json"))
                                    put("body", """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"{tool}","arguments":{arguments}}}""")
                                    put("body_args", false)
                                })
                                put("response", org.json.JSONObject().apply {
                                    put("max_items", 50)
                                    put("max_chars", 6000)
                                })
                            })
                        })
                    }
                    java.io.File(dir, "manifest.json").writeText(manifest.toString(2))
                    if (hasToken) {
                        connectorSecrets.put(id, rawToken.trim())
                    }
                    connectorRepo.setEnabled(id, true)
                }
            }
            connectorImportBusy = false
            result.onFailure { e ->
                connectorImportError = e.message ?: AppI18n.s("Не удалось добавить MCP-сервер", "Failed to add MCP server")
            }.onSuccess {
                refreshConnectors()
                agentDirectiveSent = false
                connectorsDirectiveSent = false
            }
        }
    }

    fun removeCustomConnector(id: String) {
        connectorBusyId = id
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                connectorSecrets.remove(id)
                connectorRepo.removeCustomPack(id)
            }
            refreshConnectors()
            connectorBusyId = null
            agentDirectiveSent = false
            connectorsDirectiveSent = false
        }
    }

    fun setConnectorEnabled(id: String, enabled: Boolean) {
        if (enabled && id == com.example.deepseekclient.shizuku.ShizukuPhoneBridge.CONNECTOR_ID) {
            connectorRuntime.requestShizukuPermissionIfPossible()?.let { warning ->
                errorText = warning
            }
        }
        viewModelScope.launch {
            val (loaded, enabledIds, toolNames, connectedIds) = withContext(Dispatchers.IO) {
                if (connectorRepo.cachedAll().isEmpty()) connectorRepo.loadAll()
                connectorRepo.setEnabled(id, enabled)
                val manifests = connectorRepo.cachedAll()
                Quad(
                    manifests,
                    connectorRepo.enabledIds(),
                    connectorRepo.executableToolNames(),
                    connectorRuntime.connectedIds(manifests)
                )
            }
            if (connectors.isEmpty()) connectors = loaded
            enabledConnectorIds = enabledIds
            connectorToolNames = toolNames
            connectedConnectorIds = connectedIds
            // Директива отправляется один раз за чат: после изменения набора
            // коннекторов следующий запрос должен получить обновлённый список.
            agentDirectiveSent = false
            connectorsDirectiveSent = false
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    fun connectConnector(id: String, token: String) {
        if (token.isBlank()) return
        connectorBusyId = id
        val targetHosts = connectors.firstOrNull { it.id == id }?.hosts.orEmpty()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                connectorSecrets.put(id, token, targetHosts)
                connectorRepo.setEnabled(id, true)
            }
            enabledConnectorIds = connectorRepo.enabledIds()
            connectorToolNames = withContext(Dispatchers.IO) { connectorRepo.executableToolNames() }
            connectedConnectorIds = withContext(Dispatchers.IO) {
                connectorRuntime.connectedIds(connectors)
            }
            connectorBusyId = null
            agentDirectiveSent = false
            connectorsDirectiveSent = false
        }
    }

    fun disconnectConnector(id: String) {
        connectorBusyId = id
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                connectorSecrets.remove(id)
                connectorRepo.setEnabled(id, false)
            }
            enabledConnectorIds = connectorRepo.enabledIds()
            connectorToolNames = withContext(Dispatchers.IO) { connectorRepo.executableToolNames() }
            connectedConnectorIds = withContext(Dispatchers.IO) {
                connectorRuntime.connectedIds(connectors)
            }
            connectorBusyId = null
            agentDirectiveSent = false
            connectorsDirectiveSent = false
        }
    }

    private fun syncMemorySnapshot(snap: MemoryWorkspaceSnapshot) {
        memorySnapshot = snap
        autoMemoryEnabled = snap.autoMemoryEnabled
        workspaces = snap.workspaces
        activeWorkspaceId = snap.activeWorkspaceId
        globalMemoryFacts = snap.globalFacts
        sessionWorkspaceMap = snap.sessionWorkspaceMap
    }

    fun activeWorkspace(): Workspace? =
        activeWorkspaceId?.let { id -> workspaces.firstOrNull { it.id == id } }

    fun activeAutoMemoryFacts(): List<MemoryFact> =
        activeWorkspace()?.memoryFacts ?: globalMemoryFacts

    fun selectWorkspace(workspaceId: String?) {
        if (activeWorkspaceId == workspaceId) return
        syncMemorySnapshot(memoryStore.setActiveWorkspace(workspaceId))
        if (session != null) {
            startNewChat()
        } else {
            agentDirectiveSent = false
            connectorsDirectiveSent = false
            contextHeaderSent = false
        }
    }

    fun saveWorkspace(id: String?, name: String, instructions: String) {
        val (_, saved) = memoryStore.createOrUpdateWorkspace(id, name, instructions)
        syncMemorySnapshot(memoryStore.setActiveWorkspace(saved.id))
        agentDirectiveSent = false
        connectorsDirectiveSent = false
        contextHeaderSent = false
    }

    fun deleteWorkspace(workspaceId: String) {
        val wasActive = activeWorkspaceId == workspaceId
        syncMemorySnapshot(memoryStore.deleteWorkspace(workspaceId))
        if (wasActive && session != null) {
            startNewChat()
        } else {
            agentDirectiveSent = false
            connectorsDirectiveSent = false
            contextHeaderSent = false
        }
    }

    fun deleteMemoryFact(factId: String, workspaceId: String? = activeWorkspaceId) {
        syncMemorySnapshot(memoryStore.deleteFactById(workspaceId, factId))
    }

    fun clearAutoMemoryFacts(workspaceId: String? = activeWorkspaceId) {
        syncMemorySnapshot(memoryStore.clearFacts(workspaceId))
    }

    fun toggleTheme() {
        val next = !isDarkTheme
        isDarkTheme = next
        container.uiPrefs.setDarkTheme(next)
    }

    fun selectAppLanguage(lang: AppLanguage) {
        appLanguage = lang
        AppI18n.isEnglish = isEnglishUi
        container.uiPrefs.setAppLanguage(lang)
    }

    fun changeReasoningLevel(level: Int) {
        val clamped = ReasoningLevels.clamp(level)
        if (reasoningLevel == clamped) return
        reasoningLevel = clamped
        container.uiPrefs.setReasoningLevel(clamped)
    }

    fun changeResearchLevel(level: Int) {
        val clamped = ResearchLevels.clamp(level)
        if (ResearchLevels.isActive(clamped)) {
            searchEnabled = true
            thinkingEnabled = true
        }
        if (researchLevel == clamped) return
        researchLevel = clamped
        container.uiPrefs.setResearchLevel(clamped)
    }

    fun toggleSearch() {
        val next = !searchEnabled
        searchEnabled = next
        if (!next && ResearchLevels.isActive(researchLevel)) {
            researchLevel = ResearchLevels.MIN_LEVEL
            container.uiPrefs.setResearchLevel(ResearchLevels.MIN_LEVEL)
        }
    }

    fun toggleThinking() {
        val next = !thinkingEnabled
        thinkingEnabled = next
        if (!next && ResearchLevels.isActive(researchLevel)) {
            researchLevel = ResearchLevels.MIN_LEVEL
            container.uiPrefs.setResearchLevel(ResearchLevels.MIN_LEVEL)
        }
    }

    /** Applies a validated action from a compact UI card. Cancel only resolves the card. */
    fun answerUiBlock(messageIndex: Int, blockId: String, answer: UiBlockAnswer) {
        if (streaming) return
        val message = messages.getOrNull(messageIndex) ?: return
        if (message.fromUser) return
        val block = message.uiBlocks.firstOrNull { it.id == blockId } ?: return
        if (block.resolved) return
        val promptText = ChatUiBlocks.promptFor(block, answer)
        val resolvedLabel = when {
            answer is UiBlockAnswer.EnableAgent && answer.accepted ->
                AppI18n.s("Режим агента включён", "Agent mode enabled")
            answer is UiBlockAnswer.EnableAgent && !answer.accepted ->
                AppI18n.s("Режим агента отклонён", "Agent mode declined")
            promptText != null -> promptText.take(80)
            answer is UiBlockAnswer.Confirm && !answer.accepted ->
                block.cancelLabel.ifBlank { AppI18n.s("Отменено", "Cancelled") }
            else -> AppI18n.s("Отменено", "Cancelled")
        }
        val updatedBlocks = message.uiBlocks.map { existing ->
            if (existing.id == blockId) existing.copy(resolved = true, resolvedLabel = resolvedLabel) else existing
        }
        val updatedStreamBlocks = message.blocks.map { streamBlock ->
            val card = streamBlock.uiBlock
            if (streamBlock.type == ChatBlockType.UI && card?.id == blockId) {
                streamBlock.copy(uiBlock = card.copy(resolved = true, resolvedLabel = resolvedLabel))
            } else {
                streamBlock
            }
        }
        messages[messageIndex] = message.copy(uiBlocks = updatedBlocks, blocks = updatedStreamBlocks)
        if (answer is UiBlockAnswer.EnableAgent && answer.accepted) {
            agentEnabled = true
            pendingAgentDisabledNotice = false
            if (ResearchLevels.isActive(researchLevel)) {
                researchLevel = ResearchLevels.MIN_LEVEL
                container.uiPrefs.setResearchLevel(ResearchLevels.MIN_LEVEL)
            }
        }
        val effectiveReply = promptText ?: if (answer is UiBlockAnswer.EnableAgent && !answer.accepted) {
            pendingAgentDisabledNotice = false
            AppI18n.s(
                "[СИСТЕМА] Пользователь отклонил включение режима агента. Ты не в режиме агента — ответь без вызова команд.",
                "[SYSTEM] User declined enabling agent mode. You are not in agent mode — answer without calling commands."
            )
        } else null
        if (effectiveReply != null) {
            prompt = ""
            quotedText = null
            prompt = effectiveReply
            sendPrompt()
        }
    }

    private fun consumeReasoningDirective(enabled: Boolean = thinkingEnabled): String {
        if (!enabled) {
            lastSentReasoningLevel = -1
            return ""
        }
        val level = ReasoningLevels.clamp(reasoningLevel)
        if (level == lastSentReasoningLevel) return ""
        val hadPrevious = lastSentReasoningLevel >= 0
        lastSentReasoningLevel = level
        return ReasoningLevels.directive(level, includeDefault = hadPrevious)
    }

    fun saveSettings(
        autoApprove: Boolean,
        timeoutSec: Int,
        language: String,
        memory: String,
        autoMemory: Boolean,
        photoMode: String,
        fileMode: String,
        pickers: List<CustomPickerConfig>,
        uiScale: Float,
        appLanguage: AppLanguage = this.appLanguage,
        economyEnabled: Boolean = this.tokenEconomyEnabled,
        concise: Boolean = this.conciseAnswers,
        limitsEnabled: Boolean = this.tokenLimitsEnabled,
        limit5h: Long = this.tokenLimit5h,
        limitDaily: Long = this.tokenLimitDaily,
        limitMonthly: Long = this.tokenLimitMonthly,
        toolDelayMs: Int = this.toolResultDelayMs,
        autoExpandThinking: Boolean = this.autoExpandThinking
    ) {
        val clampedTimeout = timeoutSec.coerceIn(5, 600)
        val clampedScale = uiScale.coerceIn(0.80f, 1.25f)
        val cleanLang = language.trim()
        val cleanMemory = TokenEconomy.clampPromptText(memory, TokenEconomy.MAX_USER_MEMORY_CHARS)
        val clampedLimit5h = limit5h.coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT)
        val clampedLimitDaily = limitDaily.coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT)
        val clampedLimitMonthly = limitMonthly.coerceIn(TokenEconomy.MIN_TOKEN_LIMIT, TokenEconomy.MAX_TOKEN_LIMIT)
        val clampedToolDelay = toolDelayMs.coerceIn(0, TokenEconomy.MAX_TOOL_RESULT_DELAY_MS)
        tokenEconomyEnabled = economyEnabled
        conciseAnswers = concise
        tokenLimitsEnabled = limitsEnabled
        tokenLimit5h = clampedLimit5h
        tokenLimitDaily = clampedLimitDaily
        tokenLimitMonthly = clampedLimitMonthly
        toolResultDelayMs = clampedToolDelay
        autoApproveCommands = autoApprove
        this.autoExpandThinking = autoExpandThinking
        agentAutoApprove = autoApprove
        commandTimeoutSec = clampedTimeout
        responseLanguage = cleanLang
        userMemory = cleanMemory
        photoPickerMode = photoMode
        filePickerMode = fileMode
        customPickers = pickers
        this.uiScale = clampedScale
        this.appLanguage = appLanguage
        AppI18n.isEnglish = isEnglishUi
        container.uiPrefs.setAgentAutoApprove(autoApprove)
        container.uiPrefs.setAutoExpandThinking(autoExpandThinking)
        container.uiPrefs.setAgentTimeoutSec(clampedTimeout)
        container.uiPrefs.setResponseLanguage(cleanLang)
        container.uiPrefs.setUserMemory(cleanMemory)
        container.uiPrefs.setPhotoPickerMode(photoMode)
        container.uiPrefs.setFilePickerMode(fileMode)
        container.uiPrefs.setCustomPickers(pickers)
        container.uiPrefs.setUiScale(clampedScale)
        container.uiPrefs.setAppLanguage(appLanguage)
        container.uiPrefs.setTokenEconomyEnabled(economyEnabled)
        container.uiPrefs.setConciseAnswers(concise)
        container.uiPrefs.setTokenLimitsEnabled(limitsEnabled)
        container.uiPrefs.setTokenLimit5h(clampedLimit5h)
        container.uiPrefs.setTokenLimitDaily(clampedLimitDaily)
        container.uiPrefs.setTokenLimitMonthly(clampedLimitMonthly)
        container.uiPrefs.setToolResultDelayMs(clampedToolDelay)
        if (memorySnapshot.autoMemoryEnabled != autoMemory) {
            syncMemorySnapshot(memoryStore.setAutoMemoryEnabled(autoMemory))
            agentDirectiveSent = false
            connectorsDirectiveSent = false
            contextHeaderSent = false
        }
    }

    fun refreshTokenStats() {
        tokenStats = tokenStatsStore.snapshot()
    }

    fun refreshServerStatus(force: Boolean = true) {
        if (account?.authenticated != true) return
        if (loadingServerStatus) return
        val existing = serverChatStatus
        if (!force && existing != null && System.currentTimeMillis() - existing.fetchedAtMs < 30_000L) {
            return
        }
        viewModelScope.launch {
            loadingServerStatus = true
            serverStatusError = null
            try {
                val fresh = chatRepo.fetchChatStatus()
                serverChatStatus = fresh
                val activeLimit = limitError
                if (activeLimit != null && activeLimit.kind != ServerLimitErrorKind.LOCAL_TOKEN_BUDGET) {
                    val resetAt = fresh.nearestResetAtSec() ?: activeLimit.resetAtSec
                    val modelType = fresh.exhaustedQuotas.firstOrNull()?.modelType ?: activeLimit.modelType
                    val serverMsg = fresh.exhaustedQuotas.firstOrNull()?.message
                        ?: fresh.mute?.message
                        ?: activeLimit.serverMessage
                    limitError = activeLimit.copy(
                        resetAtSec = resetAt,
                        modelType = modelType,
                        serverMessage = serverMsg
                    )
                }
            } catch (e: Exception) {
                serverStatusError = e.message ?: AppI18n.s(
                    "Не удалось получить статус лимитов с сервера",
                    "Failed to fetch server limits"
                )
            } finally {
                loadingServerStatus = false
            }
        }
    }

    private var lastChallengeReplayPrompt: String? = null

    private fun handleChatException(e: Exception, fallbackMessage: String) {
        if (e is DeepSeekBizException && (e.bizCode == 40303 || e.bizCode == 40304)) {
            if (e.bizCode == 40304) {
                errorText = AppI18n.s(
                    "Не удалось пройти проверку. Попробуйте ещё раз.",
                    "Verification failed. Please try again."
                )
                return
            }
            val raw = e.rawBody.orEmpty()
            val challengeJson = runCatching { org.json.JSONObject(raw) }.getOrNull()
            val dataObj = challengeJson?.optJSONObject("data")
            val bizData = dataObj?.optJSONObject("biz_data") ?: dataObj ?: challengeJson
            val challengeId = bizData?.optString("challenge_id")?.takeIf { it.isNotBlank() }
            val provider = bizData?.optString("provider").orEmpty()
            val extras = bizData?.optJSONObject("extras")
            errorText = AppI18n.s(
                "Сервер запросил проверку — пройдите её в открывшемся окне.",
                "Server requested verification — please complete it in the dialog."
            )
            val isHCaptcha = provider.equals("hcaptcha", ignoreCase = true) ||
                raw.contains("hcaptcha", ignoreCase = true)
            viewModelScope.launch {
                runCatching {
                    val responseJson = if (isHCaptcha) {
                        val rqData = extras?.optString("rqdata")?.takeIf { it.isNotBlank() }
                        val token = container.hcaptchaCoordinator.awaitToken(rqData = rqData)
                        org.json.JSONObject().apply {
                            put("provider", "hcaptcha")
                            if (challengeId != null) put("challenge_id", challengeId)
                            put("hcaptcha_token", token)
                        }
                    } else {
                        val devId = container.shumeiStore.read().deviceId
                        val verification = container.shumeiCaptchaCoordinator.awaitVerification(
                            region = "GLOBAL",
                            deviceId = devId
                        )
                        org.json.JSONObject().apply {
                            put("provider", "shumei")
                            if (challengeId != null) put("challenge_id", challengeId)
                            put(
                                "shumei_verification",
                                org.json.JSONObject()
                                    .put("rid", verification.rid)
                                    .put("region", verification.region)
                            )
                            if (devId.startsWith("B")) put("shumei_device_id", devId)
                        }
                    }
                    android.util.Base64.encodeToString(
                        responseJson.toString().toByteArray(Charsets.UTF_8),
                        android.util.Base64.NO_WRAP
                    )
                }.onSuccess { encoded ->
                    container.transport.pendingChallengeResponse = encoded
                    val replayText = lastChallengeReplayPrompt
                    lastChallengeReplayPrompt = null
                    if (!replayText.isNullOrBlank()) {
                        errorText = null
                        prompt = replayText
                        sendPrompt()
                    } else {
                        errorText = AppI18n.s(
                            "Проверка пройдена. Повторите отправку сообщения.",
                            "Verification completed. Please resend your message."
                        )
                    }
                }.onFailure { err ->
                    errorText = err.message ?: e.message ?: fallbackMessage
                }
            }
            return
        }
        val parsed = ServerLimitErrorParser.parseException(e, serverChatStatus)
        if (parsed != null) {
            limitError = parsed
            errorText = null
            refreshServerStatus(force = true)
        } else {
            errorText = e.message ?: fallbackMessage
        }
    }

    fun clearTokenStats() {
        tokenStatsStore.reset()
        tokenStats = tokenStatsStore.snapshot()
    }

    private data class StagedAttachment(val alpinePath: String, val file: File)

    /**
     * Копирует вложение в filesDir/attachments (= /app_files/attachments в Alpine),
     * чтобы агент мог открыть файл или картинку через shell/read.
     */
    private suspend fun stageAttachmentForAgent(
        name: String,
        write: (File) -> Unit
    ): StagedAttachment? = withContext(Dispatchers.IO) {
        runCatching {
            val dirName = "${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val dir = File(File(appContext.filesDir, "attachments"), dirName)
            dir.mkdirs()
            val safeName = name
                .replace(Regex("[\\\\/:*?\"<>|]+"), "_")
                .replace(Regex("\\s+"), "_")
                .trim()
                .take(96)
                .ifBlank { "file" }
            val target = File(dir, safeName)
            write(target)
            StagedAttachment("/app_files/attachments/$dirName/$safeName", target)
        }.onFailure {
            Log.w("ChatAttachments", "Failed to stage $name for Alpine", it)
        }.getOrNull()
    }

    private suspend fun uploadAttachmentToServer(
        localId: String,
        displayName: String,
        mime: String,
        localFile: File?,
        uriFallback: Uri? = null
    ) {
        val result = runCatching {
            val onStage: (String) -> Unit = { stage ->
                updateAttachment(localId) {
                    if (it.target == AttachmentTarget.CHAT) it.copy(statusText = stage) else it
                }
            }
            val effectiveUri = uriFallback ?: localFile?.let { Uri.fromFile(it) }
            when {
                effectiveUri != null && com.example.deepseekclient.data.LocalMediaProcessor.isVideo(mime, displayName) -> {
                    onStage(AppI18n.s("Извлекаю кадры...", "Extracting frames..."))
                    val summary = com.example.deepseekclient.data.LocalMediaProcessor.extractVideoFrames(appContext, effectiveUri, maxFrames = 4)
                    val firstFrame = summary.frameFiles.firstOrNull()
                        ?: error(AppI18n.s("Не удалось извлечь кадры из видео", "Failed to extract frames from video"))
                    onStage(AppI18n.s("Загружаю кадры...", "Uploading frames..."))
                    val firstDto = fileUploadRepo.uploadHostFile(firstFrame, "image/jpeg", thinkingEnabled = thinkingEnabled, onStage = onStage)
                    summary.frameFiles.drop(1).forEachIndexed { idx, frame ->
                        runCatching {
                            val dto = fileUploadRepo.uploadHostFile(frame, "image/jpeg", thinkingEnabled = thinkingEnabled, onStage = {})
                            attachments.add(
                                ChatAttachment(
                                    localId = "vid_frame_${localId}_${idx + 2}",
                                    name = "${displayName.substringBeforeLast('.')}_frame_${idx + 2}.jpg",
                                    isImage = true,
                                    sizeBytes = frame.length(),
                                    statusText = AppI18n.s("Готово", "Ready"),
                                    serverId = dto.id,
                                    uploading = false,
                                    target = AttachmentTarget.CHAT
                                )
                            )
                        }
                    }
                    // Extract and analyze video audio track (ASR + YAMNet)
                    runCatching {
                        val pcm = com.example.deepseekclient.data.LocalMediaProcessor.decodeAudioToPcm16k(appContext, effectiveUri)
                        if (pcm.isNotEmpty()) {
                            val sec = pcm.size / 16000.0
                            onStage(AppI18n.s("Распознаю звук видео...", "Transcribing video audio..."))
                            val lang = if (isEnglishUi) "en" else "ru"
                            var asrError: Throwable? = null
                            val asr = voiceRepo.startAsrSession(
                                preferredLanguage = lang,
                                onPartialText = {},
                                onFailure = { asrError = it }
                            )
                            val pcmBytes = ByteArray(pcm.size * 2)
                            for (i in pcm.indices) {
                                val s = pcm[i].toInt()
                                pcmBytes[i * 2] = (s and 0xFF).toByte()
                                pcmBytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                            }
                            var offset = 0
                            while (offset < pcmBytes.size && asrError == null) {
                                val end = minOf(offset + 3200, pcmBytes.size)
                                asr.sendPcmChunk(pcmBytes.copyOfRange(offset, end))
                                offset = end
                            }
                            val transcript = runCatching { asr.finishAndAwait(timeoutMs = 15_000L).transcript }.getOrDefault("").trim()
                            val soundTimeline = runCatching {
                                com.example.deepseekclient.data.YamnetAudioClassifier.classifyTimeline(appContext, pcm, onStage = onStage)
                            }.getOrDefault("")
                            if (transcript.isNotEmpty() || soundTimeline.isNotBlank()) {
                                val infoFile = File(appContext.cacheDir, "${displayName.substringBeforeLast('.').ifBlank { "video" }}_audio.txt")
                                infoFile.writeText(
                                    buildString {
                                        appendLine("Аудиодорожка видео: $displayName")
                                        appendLine("Длительность: ${String.format(java.util.Locale.US, "%.1f", sec)} с")
                                        if (soundTimeline.isNotBlank()) {
                                            appendLine()
                                            appendLine("Звуковые события (YAMNet):")
                                            appendLine(soundTimeline)
                                        }
                                        if (transcript.isNotEmpty()) {
                                            appendLine()
                                            appendLine("Расшифровка речи:")
                                            appendLine(transcript)
                                        }
                                    },
                                    Charsets.UTF_8
                                )
                                val audioDto = fileUploadRepo.uploadHostFile(infoFile, "text/plain", thinkingEnabled = thinkingEnabled, onStage = {})
                                attachments.add(
                                    ChatAttachment(
                                        localId = "vid_audio_$localId",
                                        name = infoFile.name,
                                        isImage = false,
                                        sizeBytes = infoFile.length(),
                                        statusText = AppI18n.s("Готово", "Ready"),
                                        serverId = audioDto.id,
                                        uploading = false,
                                        target = AttachmentTarget.CHAT
                                    )
                                )
                            }
                        }
                    }
                    firstDto
                }
                effectiveUri != null && com.example.deepseekclient.data.LocalMediaProcessor.isAudio(mime, displayName) -> {
                    onStage(AppI18n.s("Декодирую аудио...", "Decoding audio..."))
                    val pcm = com.example.deepseekclient.data.LocalMediaProcessor.decodeAudioToPcm16k(appContext, effectiveUri)
                    if (pcm.isEmpty()) error(AppI18n.s("Не удалось декодировать аудио", "Failed to decode audio"))
                    val sec = pcm.size / 16000.0
                    onStage(AppI18n.s("Распознаю речь...", "Transcribing audio..."))
                    val lang = if (isEnglishUi) "en" else "ru"
                    var asrError: Throwable? = null
                    val asr = voiceRepo.startAsrSession(
                        preferredLanguage = lang,
                        onPartialText = {},
                        onFailure = { asrError = it }
                    )
                    val pcmBytes = ByteArray(pcm.size * 2)
                    for (i in pcm.indices) {
                        val s = pcm[i].toInt()
                        pcmBytes[i * 2] = (s and 0xFF).toByte()
                        pcmBytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                    }
                    val chunkSize = 3200
                    var offset = 0
                    while (offset < pcmBytes.size && asrError == null) {
                        val end = minOf(offset + chunkSize, pcmBytes.size)
                        asr.sendPcmChunk(pcmBytes.copyOfRange(offset, end))
                        offset = end
                    }
                    val transcript = runCatching { asr.finishAndAwait(timeoutMs = 15_000L).transcript }.getOrDefault("").trim()
                    val soundTimeline = runCatching {
                        com.example.deepseekclient.data.YamnetAudioClassifier.classifyTimeline(appContext, pcm, onStage = onStage)
                    }.getOrDefault("")
                    val infoFile = File(appContext.cacheDir, "${displayName.substringBeforeLast('.').ifBlank { "audio" }}.txt")
                    infoFile.writeText(
                        buildString {
                            appendLine("Аудиофайл: $displayName")
                            appendLine("Длительность: ${String.format(java.util.Locale.US, "%.1f", sec)} с")
                            if (soundTimeline.isNotBlank()) {
                                appendLine()
                                appendLine("Звуковые события (YAMNet):")
                                appendLine(soundTimeline)
                            }
                            if (transcript.isNotEmpty()) {
                                appendLine()
                                appendLine("Расшифровка речи:")
                                appendLine(transcript)
                            } else {
                                appendLine("Речь не распознана (возможно, в файле только музыка или шум).")
                            }
                        },
                        Charsets.UTF_8
                    )
                    onStage(AppI18n.s("Загружаю...", "Uploading..."))
                    fileUploadRepo.uploadHostFile(infoFile, "text/plain", thinkingEnabled = thinkingEnabled, onStage = onStage)
                }
                localFile != null && localFile.isFile ->
                    fileUploadRepo.uploadHostFile(localFile, mime, thinkingEnabled = thinkingEnabled, onStage = onStage)
                uriFallback != null ->
                    fileUploadRepo.uploadFromUri(uriFallback, thinkingEnabled = thinkingEnabled, onStage = onStage)
                else -> error(AppI18n.s("Файл недоступен для загрузки", "File unavailable for upload"))
            }
        }
        result.onSuccess { dto ->
            updateAttachment(localId) {
                if (it.target == AttachmentTarget.CHAT) {
                    it.copy(
                        name = dto.fileName.ifBlank { it.name },
                        isImage = dto.isImage || it.isImage,
                        statusText = AppI18n.s("Готово", "Ready"),
                        serverId = dto.id,
                        uploading = false,
                        error = null
                    )
                } else {
                    it.copy(serverId = dto.id)
                }
            }
        }.onFailure { e ->
            var showError = false
            updateAttachment(localId) {
                if (it.target == AttachmentTarget.CHAT) {
                    showError = true
                    it.copy(
                        statusText = AppI18n.s("Ошибка", "Error"),
                        uploading = false,
                        error = e.message ?: AppI18n.s("Ошибка загрузки", "Upload error")
                    )
                } else {
                    it
                }
            }
            if (showError) {
                errorText = e.message ?: AppI18n.s("Не удалось загрузить $displayName", "Failed to upload $displayName")
            }
        }
    }

    fun toggleAttachmentTarget(localId: String) {
        val cur = attachments.firstOrNull { it.localId == localId } ?: return
        if (cur.target == AttachmentTarget.CHAT) {
            if (cur.alpinePath.isNullOrBlank()) return
            updateAttachment(localId) {
                it.copy(
                    target = AttachmentTarget.CONTAINER,
                    uploading = false,
                    error = null,
                    statusText = AppI18n.s("Alpine", "Alpine")
                )
            }
            return
        }
        if (cur.serverId != null) {
            updateAttachment(localId) {
                it.copy(
                    target = AttachmentTarget.CHAT,
                    uploading = false,
                    error = null,
                    statusText = AppI18n.s("Готово", "Ready")
                )
            }
            return
        }
        val localFile = cur.localFilePath?.let(::File)?.takeIf { it.isFile } ?: return
        updateAttachment(localId) {
            it.copy(
                target = AttachmentTarget.CHAT,
                uploading = true,
                error = null,
                statusText = AppI18n.s("Загрузка…", "Uploading…")
            )
        }
        viewModelScope.launch {
            uploadAttachmentToServer(
                localId = localId,
                displayName = cur.name,
                mime = cur.mimeType,
                localFile = localFile
            )
        }
    }

    fun attachUris(uris: List<Uri>) {
        uris.forEach { uri ->
            val localId = UUID.randomUUID().toString()
            viewModelScope.launch {
                val (name, mime) = runCatching { fileUploadRepo.resolveLocalFileInfo(uri) }
                    .getOrDefault("файл" to "application/octet-stream")
                val isImg = mime.startsWith("image/")
                val initialTarget = AttachmentRouting.chooseTarget(name, mime, 0L)
                attachments += ChatAttachment(
                    localId = localId,
                    name = name,
                    isImage = isImg,
                    statusText = if (initialTarget == AttachmentTarget.CONTAINER) {
                        AppI18n.s("Копирование…", "Copying…")
                    } else {
                        AppI18n.s("Загрузка…", "Uploading…")
                    },
                    uploading = true,
                    target = initialTarget,
                    mimeType = mime
                )
                val thumb = if (isImg) decodeUriThumbnail(uri) else null
                if (thumb != null) updateAttachment(localId) { it.copy(preview = thumb) }
                val staged = stageAttachmentForAgent(name) { target ->
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output, 32 * 1024) }
                    } ?: throw IllegalStateException(AppI18n.s("Не удалось открыть $name", "Failed to open $name"))
                }
                val sizeBytes = staged?.file?.length() ?: 0L
                val target = if (staged != null) {
                    AttachmentRouting.chooseTarget(name, mime, sizeBytes)
                } else {
                    AttachmentTarget.CHAT
                }
                updateAttachment(localId) {
                    it.copy(
                        alpinePath = staged?.alpinePath,
                        localFilePath = staged?.file?.absolutePath,
                        sizeBytes = sizeBytes,
                        target = target,
                        uploading = target == AttachmentTarget.CHAT,
                        statusText = if (target == AttachmentTarget.CONTAINER) {
                            AppI18n.s("Alpine", "Alpine")
                        } else {
                            AppI18n.s("Загрузка…", "Uploading…")
                        }
                    )
                }
                if (target == AttachmentTarget.CONTAINER) return@launch
                uploadAttachmentToServer(
                    localId = localId,
                    displayName = name,
                    mime = mime,
                    localFile = staged?.file,
                    uriFallback = uri
                )
            }
        }
    }

    fun attachHostFiles(files: List<File>, isPhotoMode: Boolean) {
        files.forEach { file ->
            val localId = UUID.randomUUID().toString()
            val mime = guessMimeForFile(file, isPhotoMode)
            val isImg = mime.startsWith("image/")
            val sizeBytes = file.length()
            val target = AttachmentRouting.chooseTarget(file.name, mime, sizeBytes)
            attachments += ChatAttachment(
                localId = localId,
                name = file.name,
                isImage = isImg,
                statusText = if (target == AttachmentTarget.CONTAINER) {
                    AppI18n.s("Копирование…", "Copying…")
                } else {
                    AppI18n.s("Загрузка…", "Uploading…")
                },
                uploading = true,
                target = target,
                sizeBytes = sizeBytes,
                mimeType = mime
            )
            viewModelScope.launch {
                if (isImg) {
                    val thumb = decodeFileThumbnail(file)
                    if (thumb != null) updateAttachment(localId) { it.copy(preview = thumb) }
                }
                val staged = stageAttachmentForAgent(file.name) { dst ->
                    file.copyTo(dst, overwrite = true)
                }
                val finalTarget = if (staged != null) target else AttachmentTarget.CHAT
                updateAttachment(localId) {
                    it.copy(
                        alpinePath = staged?.alpinePath,
                        localFilePath = staged?.file?.absolutePath,
                        sizeBytes = staged?.file?.length() ?: sizeBytes,
                        target = finalTarget,
                        uploading = finalTarget == AttachmentTarget.CHAT,
                        statusText = if (finalTarget == AttachmentTarget.CONTAINER) {
                            AppI18n.s("Alpine", "Alpine")
                        } else {
                            AppI18n.s("Загрузка…", "Uploading…")
                        }
                    )
                }
                if (finalTarget == AttachmentTarget.CONTAINER) return@launch
                uploadAttachmentToServer(
                    localId = localId,
                    displayName = file.name,
                    mime = mime,
                    localFile = staged?.file ?: file
                )
            }
        }
    }

    fun attachTextAsFile(fileName: String, content: String) {
        val cleanText = content.trim()
        if (cleanText.isEmpty()) return
        val safeName = fileName.trim().ifBlank { "text.txt" }.let { if ('.' in it) it else "$it.txt" }
        val localId = UUID.randomUUID().toString()
        attachments += ChatAttachment(
            localId = localId,
            name = safeName,
            isImage = false,
            statusText = AppI18n.s("Загрузка…", "Uploading…"),
            uploading = true
        )
        viewModelScope.launch {
            val staged = stageAttachmentForAgent(safeName) { it.writeText(cleanText) }
            if (staged != null) {
                updateAttachment(localId) {
                    it.copy(
                        alpinePath = staged.alpinePath,
                        localFilePath = staged.file.absolutePath,
                        sizeBytes = staged.file.length(),
                        mimeType = "text/plain"
                    )
                }
            }
            val uploadFile = staged?.file ?: File(
                appContext.cacheDir,
                "attach_${System.currentTimeMillis()}_$safeName"
            ).also { tmp -> runCatching { tmp.writeText(cleanText) } }
            try {
                val dto = fileUploadRepo.uploadHostFile(uploadFile, "text/plain", thinkingEnabled = thinkingEnabled) { stage ->
                    updateAttachment(localId) { it.copy(statusText = stage) }
                }
                updateAttachment(localId) {
                    it.copy(
                        name = dto.fileName.ifBlank { safeName },
                        statusText = AppI18n.s("Готово", "Ready"),
                        serverId = dto.id,
                        uploading = false,
                        error = null
                    )
                }
            } catch (e: Exception) {
                updateAttachment(localId) {
                    it.copy(
                        statusText = AppI18n.s("Ошибка", "Error"),
                        uploading = false,
                        error = e.message ?: AppI18n.s("Ошибка загрузки", "Upload error")
                    )
                }
                errorText = e.message ?: AppI18n.s("Не удалось загрузить текст", "Failed to upload text")
            } finally {
                if (staged == null) uploadFile.delete()
            }
        }
    }

    private suspend fun decodeUriThumbnail(uri: Uri): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val sample = calculateSampleSize(bounds.outWidth, bounds.outHeight, 220)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            appContext.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
            }
        }.getOrNull()
    }

    private suspend fun decodeFileThumbnail(file: File): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val sample = calculateSampleSize(bounds.outWidth, bounds.outHeight, 220)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        }.getOrNull()
    }

    private fun calculateSampleSize(width: Int, height: Int, targetPx: Int): Int {
        var sample = 1
        if (width <= 0 || height <= 0) return 1
        while (width / sample > targetPx * 2 && height / sample > targetPx * 2) {
            sample *= 2
        }
        return sample
    }

    fun removeAttachment(localId: String) {
        val removed = attachments.firstOrNull { it.localId == localId }
        attachments.removeAll { it.localId == localId }
        val alpinePath = removed?.alpinePath ?: return
        if (!alpinePath.startsWith("/app_files/attachments/")) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    val staged = File(appContext.filesDir, alpinePath.removePrefix("/app_files/"))
                    staged.delete()
                    staged.parentFile?.delete()
                }
            }
        }
    }

    private fun updateAttachment(localId: String, transform: (ChatAttachment) -> ChatAttachment) {
        val idx = attachments.indexOfFirst { it.localId == localId }
        if (idx >= 0) attachments[idx] = transform(attachments[idx])
    }

    private fun guessMimeForFile(file: File, isPhotoMode: Boolean): String = when (file.extension.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "pdf" -> "application/pdf"
        "txt", "md", "log" -> "text/plain"
        "json" -> "application/json"
        else -> if (isPhotoMode) "image/*" else "application/octet-stream"
    }

    fun onAuthenticated() {
        account = authRepo.currentSession()
        viewModelScope.launch { runCatching { container.hifClient.refreshIfExpired() } }
        loadSessionsPage(append = false)
        warmupChatPipeline()
    }

    fun quoteMessageText(raw: String) {
        val clean = raw.replace("\r\n", "\n").trim().take(QuoteSupport.MAX_QUOTE_CHARS)
        quotedText = clean.ifEmpty { null }
    }

    fun clearQuotedText() {
        quotedText = null
    }

    fun toggleTemporaryChat() {
        if (streaming) return
        if (temporaryChatMode) {
            startNewChat(temporary = false)
        } else {
            if (messages.isNotEmpty() || session != null) {
                startNewChat(temporary = true)
            } else {
                temporaryChatMode = true
            }
        }
    }

    fun handleWidgetAction(action: String?) {
        when (action) {
            "new_chat" -> {
                if (streaming) stopCurrentStream()
                startNewChat(temporary = false)
            }
            "temp_chat" -> {
                if (streaming) stopCurrentStream()
                startNewChat(temporary = true)
            }
            "live_voice" -> {
                pendingWidgetLiveVoice = true
            }
        }
    }

    fun consumePendingWidgetLiveVoice() {
        pendingWidgetLiveVoice = false
    }

    private fun cleanupTemporarySession(useBackgroundScope: Boolean = false) {
        val tempId = temporarySessionId ?: if (temporaryChatMode) session?.id else null
        temporarySessionId = null
        if (tempId.isNullOrBlank()) return
        sessionList.removeAll { it.id == tempId }
        val scope = if (useBackgroundScope) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
        } else {
            viewModelScope
        }
        scope.launch {
            runCatching { chatRepo.deleteSession(tempId) }
        }
    }

    fun logout() {
        syncChatsJob?.cancel()
        cleanupTemporarySession()
        temporaryChatMode = false
        quotedText = null
        stopLiveMode()
        activeJob?.cancel()
        stopUsageTicker()
        clearPrefetchedSession()
        viewModelScope.launch {
            runCatching { authRepo.logout() }
            withContext(Dispatchers.IO) { localChatCache.clearAll() }
            container.uiPrefs.clearSessionTokens()
            messages.clear()
            sessionList.clear()
            session = null
            sessionsLoadedOnce = false
            account = null
        }
    }

    fun hasAllFilesPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    fun refreshSkills() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { skillRepo.loadAll() }
            skills = loaded
            enabledSkillIds = skillRepo.enabledIds()
        }
    }

    fun setSkillEnabled(id: String, enabled: Boolean) {
        skillRepo.setEnabled(id, enabled)
        enabledSkillIds = skillRepo.enabledIds()
        skillsDirectiveSent = false
    }

    fun addCustomSkill(id: String, name: String, description: String, body: String) {
        skillsError = null
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    skillRepo.installCustomSkill(id, name, description, body)
                }
            }.onSuccess {
                skills = withContext(Dispatchers.IO) { skillRepo.loadAll() }
                enabledSkillIds = skillRepo.enabledIds()
                skillsDirectiveSent = false
            }.onFailure { err ->
                skillsError = err.message ?: AppI18n.s("Не удалось сохранить скилл", "Failed to save skill")
            }
        }
    }

    fun removeCustomSkill(id: String) {
        skillsError = null
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { skillRepo.removeCustomSkill(id) }
            if (removed) {
                skills = withContext(Dispatchers.IO) { skillRepo.loadAll() }
                enabledSkillIds = skillRepo.enabledIds()
                skillsDirectiveSent = false
            }
        }
    }

    fun createShareLinkForCurrentChat(onResult: (Result<com.example.deepseekclient.data.SharedChatItem>) -> Unit) {
        val currentSessionId = session?.id?.takeIf { it.isNotBlank() }
        val messageIds = messages.mapNotNull { it.messageId }.distinct()
        if (currentSessionId == null || messageIds.isEmpty()) {
            onResult(Result.failure(IllegalStateException("Нет сообщений с ID для создания ссылки")))
            return
        }
        viewModelScope.launch {
            val res = runCatching { shareApi.createShare(currentSessionId, messageIds) }
            onResult(res)
        }
    }

    fun toggleAgentMode() {
        val next = !agentEnabled
        agentEnabled = next
        pendingAgentDisabledNotice = !next
        if (next && ResearchLevels.isActive(researchLevel)) {
            researchLevel = ResearchLevels.MIN_LEVEL
            container.uiPrefs.setResearchLevel(ResearchLevels.MIN_LEVEL)
        }
        if (next && !alpineReady && !alpineBusy) {
            prepareAlpineEnvironment()
        }
    }

    fun prepareAlpineEnvironment() {
        if (alpineBusy) return
        alpineBusy = true
        viewModelScope.launch {
            alpineRuntime.ensureReady()
                .onSuccess {
                    alpineReady = true
                }
                .onFailure { e ->
                    errorText = e.message ?: AppI18n.s("Не удалось развернуть Alpine proot", "Failed to extract Alpine proot")
                }
            alpineBusy = false
        }
    }

    fun dismissError() {
        errorText = null
        limitError = null
    }

    fun triggerRipple() {
        asciiRippleTrigger++
    }

    fun loadSessionsPage(append: Boolean) {
        if (account?.authenticated != true) {
            if (!append && sessionList.isEmpty()) {
                viewModelScope.launch {
                    val cached = withContext(Dispatchers.IO) { localChatCache.loadSessions() }
                    if (cached.isNotEmpty() && sessionList.isEmpty()) {
                        sessionList.addAll(cached)
                        sessionsLoadedOnce = true
                    }
                }
            }
            return
        }
        viewModelScope.launch {
            loadingSessions = true
            sessionsError = null
            try {
                val cursor = if (append) sessionList.lastOrNull() else null
                val page = chatRepo.fetchSessionPage(
                    cursorPinned = cursor?.pinned,
                    cursorUpdatedAt = cursor?.updatedAt
                )
                if (!append) sessionList.clear()
                sessionList.addAll(page.sessions)
                val activeSession = session
                if (!append && activeSession != null) {
                    val idx = sessionList.indexOfFirst { it.id == activeSession.id }
                    if (idx < 0) {
                        sessionList.add(0, activeSession)
                    } else if (sessionList[idx].title == null && activeSession.title != null) {
                        sessionList[idx] = sessionList[idx].copy(title = activeSession.title)
                    }
                }
                sessionsHasMore = page.hasMore
                sessionsLoadedOnce = true
                val toPersist = sessionList.toList()
                withContext(Dispatchers.IO) { localChatCache.saveSessions(toPersist) }
                if (!append) {
                    syncAllChatsInBackground()
                }
            } catch (e: Exception) {
                val cached = withContext(Dispatchers.IO) { localChatCache.loadSessions() }
                if (!append && cached.isNotEmpty()) {
                    sessionList.clear()
                    sessionList.addAll(cached)
                    sessionsLoadedOnce = true
                    sessionsHasMore = false
                    sessionsError = null
                } else {
                    sessionsError = e.message ?: AppI18n.s("Не удалось получить список диалогов", "Failed to load chat list")
                }
            } finally {
                loadingSessions = false
            }
        }
    }

    /** Downloads all sessions (up to 250) into `filesDir/chats` for offline reading and Alpine `/app_files/chats/`. */
    private fun syncAllChatsInBackground() {
        if (syncChatsJob?.isActive == true || account?.authenticated != true) return
        syncChatsJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val collected = LinkedHashMap<String, ChatSession>()
                var cursorPinned: Boolean? = null
                var cursorUpdatedAt: Double? = null
                for (pageIdx in 0 until MAX_SYNC_PAGES) {
                    val page = runCatching {
                        chatRepo.fetchSessionPage(cursorPinned = cursorPinned, cursorUpdatedAt = cursorUpdatedAt)
                    }.getOrNull() ?: break
                    page.sessions.forEach { s ->
                        if (s.id != temporarySessionId) collected[s.id] = s
                    }
                    if (!page.hasMore || page.sessions.isEmpty() || collected.size >= MAX_SYNC_SESSIONS) break
                    val last = page.sessions.last()
                    cursorPinned = last.pinned
                    cursorUpdatedAt = last.updatedAt
                }
                val allSessions = collected.values.toList()
                if (allSessions.isNotEmpty()) {
                    localChatCache.saveSessions(allSessions)
                }
                val pending = allSessions
                    .take(MAX_SYNC_SESSIONS)
                    .filter { !localChatCache.hasFreshRaw(it) }
                for (batch in pending.chunked(2)) {
                    coroutineScope {
                        batch.forEach { target ->
                            launch {
                                runCatching {
                                    cacheRemoteChatHistory(target.id, fallbackSession = target)
                                }
                            }
                        }
                    }
                    delay(120)
                }
            }
        }
    }

    private suspend fun cacheRemoteChatHistory(
        sessionId: String,
        fallbackSession: ChatSession? = null
    ): Pair<ChatHistoryResult, List<ChatMessage>> {
        val raw = chatRepo.fetchHistoryRaw(sessionId)
        val loaded = ChatHistoryParser.parse(raw)
        val mapped = ChatHistoryMapper.toUiMessages(loaded.messages) { connectorRepo.iconSvgForTool(it) }
        val effectiveSession = loaded.session.copy(
            title = loaded.session.title ?: fallbackSession?.title,
            pinned = loaded.session.pinned || (fallbackSession?.pinned == true),
            updatedAt = loaded.session.updatedAt ?: fallbackSession?.updatedAt
        )
        if (effectiveSession.id != temporarySessionId) {
            val snippets = mapped.mapNotNull { msg ->
                val clean = msg.text.trim()
                if (clean.isEmpty()) null else IndexedMessageSnippet(fromUser = msg.fromUser, text = clean)
            }
            withContext(Dispatchers.IO) {
                localChatCache.saveRawHistory(effectiveSession, raw, snippets)
            }
            searchIndex.putMessages(effectiveSession.id, snippets)
        }
        return loaded.copy(session = effectiveSession) to mapped
    }

    fun deleteSession(item: ChatSession) {
        viewModelScope.launch {
            runCatching {
                if (chatRepo.deleteSession(item.id)) {
                    sessionList.removeAll { it.id == item.id }
                    searchIndex.removeSession(item.id)
                    withContext(Dispatchers.IO) { localChatCache.removeSession(item.id) }
                    container.uiPrefs.removeSessionTokens(item.id)
                    syncMemorySnapshot(memoryStore.assignSessionToWorkspace(item.id, null))
                    if (activeSearchQuery.length >= 2) {
                        searchMatches = searchIndex.search(activeSearchQuery)
                    }
                    if (session?.id == item.id) startNewChat()
                }
            }.onFailure { e ->
                sessionsError = e.message ?: AppI18n.s("Ошибка удаления", "Delete failed")
            }
        }
    }

    fun deleteAllSessions() {
        syncChatsJob?.cancel()
        clearPrefetchedSession()
        viewModelScope.launch {
            runCatching {
                if (chatRepo.deleteAllSessions()) {
                    sessionList.clear()
                    searchIndex.clearAll()
                    withContext(Dispatchers.IO) { localChatCache.clearAll() }
                    container.uiPrefs.clearSessionTokens()
                    searchMatches = emptyMap()
                    sessionsHasMore = false
                    startNewChat()
                }
            }.onFailure { e ->
                errorText = e.message ?: AppI18n.s("Ошибка очистки", "Clear failed")
            }
        }
    }

    fun startNewChat(temporary: Boolean = false) {
        cleanupTemporarySession()
        temporaryChatMode = temporary
        activeJob?.cancel()
        stopMessageSpeech()
        stopUsageTicker()
        session = null
        messages.clear()
        quotedText = null
        errorText = null
        limitError = null
        agentAutoApprove = autoApproveCommands
        agentDirectiveSent = false
        connectorsDirectiveSent = false
        skillsDirectiveSent = false
        contextHeaderSent = false
        uiSpecSent = false
        automationModeActive = false
        lastSentReasoningLevel = -1
        liveDirectiveSent = false
        resetTokenTracking()
        streamStageOverride = ""
        updateUsageMetrics()
        warmupChatPipeline()
    }

    fun consumePendingScrollToMessage() {
        pendingScrollToMessageIndex = null
    }

    fun onDrawerSearchQueryChanged(rawQuery: String) {
        val clean = rawQuery.trim()
        activeSearchQuery = clean
        searchIndexJob?.cancel()
        if (clean.length < 2) {
            searchMatches = emptyMap()
            indexingSearch = false
            return
        }
        // Сразу отдаём совпадения из локального индекса, затем доиндексируем незагруженные чаты в фоне.
        searchMatches = searchIndex.search(clean)
        val unindexed = sessionList
            .filter {
                val mappedWs = memorySnapshot.sessionWorkspaceMap[it.id]
                mappedWs == activeWorkspaceId && !searchIndex.hasSession(it.id)
            }
            .take(20)
        if (unindexed.isEmpty()) {
            indexingSearch = false
            return
        }
        searchIndexJob = viewModelScope.launch {
            indexingSearch = true
            try {
                delay(220)
                for (batch in unindexed.chunked(3)) {
                    coroutineScope {
                        batch.forEach { target ->
                            launch {
                                runCatching {
                                    cacheRemoteChatHistory(target.id, fallbackSession = target)
                                }
                            }
                        }
                    }
                    if (activeSearchQuery == clean) {
                        searchMatches = searchIndex.search(clean)
                    }
                }
            } finally {
                if (activeSearchQuery == clean) {
                    indexingSearch = false
                }
            }
        }
    }

    private fun indexUiMessages(sessionId: String?, list: List<ChatMessage>) {
        if (temporaryChatMode || sessionId.isNullOrBlank() || sessionId == temporarySessionId || list.isEmpty()) return
        val snippets = list.mapNotNull { msg ->
            val clean = msg.text.trim()
            if (clean.isEmpty()) null else IndexedMessageSnippet(fromUser = msg.fromUser, text = clean)
        }
        searchIndex.putMessages(sessionId, snippets)
        val activeSess = session?.takeIf { it.id == sessionId }
            ?: sessionList.firstOrNull { it.id == sessionId }
            ?: ChatSession(id = sessionId, title = null, currentMessageId = null, modelType = null, ttlSeconds = null)
        viewModelScope.launch(Dispatchers.IO) {
            localChatCache.saveUiSnapshot(activeSess, snippets)
        }
        if (activeSearchQuery.length >= 2) {
            searchMatches = searchIndex.search(activeSearchQuery)
        }
    }

    private fun applyLoadedHistory(loaded: ChatHistoryResult, uiMessages: List<ChatMessage>, focusQuery: String) {
        session = loaded.session
        messages.clear()
        messages.addAll(uiMessages)
        val q = focusQuery.trim()
        if (q.length >= 2) {
            val tokens = q.split(Regex("\\s+")).filter { it.length >= 2 }
            val hitIdx = uiMessages.indexOfFirst { m ->
                m.text.contains(q, ignoreCase = true) ||
                    (tokens.size > 1 && tokens.all { m.text.contains(it, ignoreCase = true) })
            }
            if (hitIdx >= 0) pendingScrollToMessageIndex = hitIdx
        }
        val lastStats = loaded.messages.lastOrNull {
            it.tokenStats.accumulatedTokens > 0L ||
                it.tokenStats.inputTokens > 0L ||
                it.tokenStats.outputTokens > 0L ||
                it.tokenStats.contextProgress != null
        }?.tokenStats
        if (lastStats != null) {
            applyServerTokenStats(lastStats, generatedChars = 0)
        }
        val historyHasUiSpec = loaded.messages.any { msg ->
            msg.role.equals("user", ignoreCase = true) &&
                (msg.content.contains("[UI-БЛОКИ]") || msg.content.contains("[UI] Optional end block"))
        }
        if (historyHasUiSpec) uiSpecSent = true
        automationModeActive = loaded.messages.any { msg ->
            msg.content.contains("[AUTOMATION]") ||
                msg.content.contains("automation.create") ||
                msg.content.contains("/automation")
        }
        val persisted = container.uiPrefs.savedSessionTokens(loaded.session.id)
        val currentServerTotal = maxOf(exactAccumulatedTokens, exactInputTokens + exactOutputTokens)
        if (persisted > currentServerTotal) {
            exactAccumulatedTokens = persisted
            hasTurnServerStats = true
        }
        updateUsageMetrics()
    }

    fun loadSessionHistory(sessionId: String, focusQuery: String = "") {
        val id = sessionId.trim()
        if (id.isBlank()) return
        cleanupTemporarySession()
        temporaryChatMode = false
        quotedText = null
        activeJob?.cancel()
        stopMessageSpeech()
        stopUsageTicker()
        resetTokenTracking()
        agentDirectiveSent = false
        connectorsDirectiveSent = false
        skillsDirectiveSent = true
        contextHeaderSent = true
        uiSpecSent = true
        lastSentReasoningLevel = -1
        liveDirectiveSent = false
        agentAutoApprove = autoApproveCommands
        pendingScrollToMessageIndex = null
        val mappedWsId = memorySnapshot.sessionWorkspaceMap[id]
        if (mappedWsId != activeWorkspaceId) {
            syncMemorySnapshot(memoryStore.setActiveWorkspace(mappedWsId))
        }
        viewModelScope.launch { chatRepo.prewarmProof() }
        viewModelScope.launch {
            errorText = null
            // Show local cached copy immediately so chats open offline without waiting for network.
            val cached = withContext(Dispatchers.IO) { localChatCache.loadHistory(id) }
            val hasCached = cached != null
            if (cached != null) {
                val cachedUi = ChatHistoryMapper.toUiMessages(cached.messages) { connectorRepo.iconSvgForTool(it) }
                applyLoadedHistory(cached, cachedUi, focusQuery)
                if (activeSearchQuery.length >= 2) {
                    searchMatches = searchIndex.search(activeSearchQuery)
                }
            }
            if (account?.authenticated != true) {
                if (!hasCached) errorText = AppI18n.s("Нет сети и локальной копии", "Offline and no local copy")
                return@launch
            }
            try {
                val fallbackSess = sessionList.firstOrNull { it.id == id }
                val (loaded, uiMessages) = cacheRemoteChatHistory(id, fallbackSession = fallbackSess)
                if (session?.id == id || !hasCached) {
                    applyLoadedHistory(loaded, uiMessages, focusQuery)
                    if (activeSearchQuery.length >= 2) {
                        searchMatches = searchIndex.search(activeSearchQuery)
                    }
                }
            } catch (e: Exception) {
                if (!hasCached) {
                    errorText = e.message ?: "Не удалось загрузить историю"
                }
            }
        }
    }

    fun sendPrompt() {
        val readyAttachments = attachments.filter {
            (it.target == AttachmentTarget.CONTAINER && !it.alpinePath.isNullOrBlank()) ||
                (it.target == AttachmentTarget.CHAT && it.serverId != null)
        }
        val hasContainerAttachments = readyAttachments.any { it.target == AttachmentTarget.CONTAINER }
        val readyIds = readyAttachments
            .filter { it.target == AttachmentTarget.CHAT }
            .mapNotNull { it.serverId }
        val uploadingAny = attachments.any { it.uploading }
        if (streaming || uploadingAny) return
        val typedText = prompt.trim()
        if (typedText.isBlank() && readyAttachments.isEmpty()) return
        lastChallengeReplayPrompt = typedText
        if (hasContainerAttachments && !agentEnabled) {
            toggleAgentMode()
        }
        tokenLimitProblem()?.let { problem ->
            refreshTokenStats()
            limitError = problem
            errorText = null
            return
        }
        limitError = null

        val previews = readyAttachments.map {
            MessageAttachmentPreview(
                isImage = it.isImage,
                preview = it.preview,
                fileName = it.name
            )
        }
        val activeQuote = quotedText?.takeIf { it.isNotBlank() }
        val basePrompt = typedText.ifBlank { "Изучи прикреплённые файлы и помоги с ними." }
        val effectivePrompt = if (activeQuote != null) {
            QuoteSupport.formatQuotedPrompt(activeQuote, basePrompt)
        } else {
            basePrompt
        }
        val displayUserText = if (activeQuote != null) {
            QuoteSupport.formatQuotedPrompt(activeQuote, typedText)
        } else {
            typedText
        }

        prompt = ""
        quotedText = null
        attachments.clear()
        asciiRippleTrigger++

        val userIdx = messages.size
        messages.add(
            ChatMessage(
                text = displayUserText,
                fromUser = true,
                parentId = session?.currentMessageId,
                attachmentPreviews = previews
            )
        )

        val slashParsed = com.example.deepseekclient.data.SlashCommands.parseUsedCommands(
            effectivePrompt,
            enabledSkillIds
        )
        if (slashParsed.hasAutomation) {
            automationModeActive = true
        }
        val allowAutomationTools = slashParsed.hasAutomation || automationModeActive
        val hasActiveConnectors = enabledConnectorIds.isNotEmpty() && connectorToolNames.isNotEmpty()
        val hasActiveSkills = enabledSkillIds.isNotEmpty() && skills.any { it.id in enabledSkillIds }
        val hasSkillMention = agentEnabled && SkillRepository.mentionsSkill(effectivePrompt)
        val effectiveAutoMemory = autoMemoryEnabled && !temporaryChatMode
        val hasWorkspace = activeWorkspace() != null && !temporaryChatMode
        if (!agentEnabled && !allowAutomationTools && slashParsed.skillIds.isEmpty() && searchEnabled && thinkingEnabled && ResearchLevels.isActive(researchLevel)) {
            launchResearchLoop(
                question = effectivePrompt,
                refFileIds = readyIds,
                firstUserIdx = userIdx
            )
            return
        }
        if (!agentEnabled && !hasActiveConnectors && !hasActiveSkills && !effectiveAutoMemory && !hasWorkspace && !hasSkillMention && !allowAutomationTools && slashParsed.skillIds.isEmpty()) {
            val assistantIdx = messages.size
            messages.add(ChatMessage(text = "", fromUser = false))
            val outgoingPrompt = buildStandardOutgoingPrompt(effectivePrompt)
            launchStream(userIdx, assistantIdx, checkBlockedAgentTool = true) { onEvent ->
                val currentSession = ensureActiveSession()
                sendReducedWithRecovery(
                    initialSession = currentSession,
                    prompt = outgoingPrompt,
                    refFileIds = readyIds,
                    thinkingEnabled = thinkingEnabled,
                    searchEnabled = searchEnabled,
                    onEvent = onEvent
                )
            }
            return
        }

        launchAgentLoop(
            initialUserText = effectivePrompt,
            refFileIds = readyIds,
            firstUserIdx = userIdx,
            attachments = readyAttachments,
            withShellAgent = agentEnabled,
            forceAutomationTools = allowAutomationTools,
            sendAutomationDirective = slashParsed.hasAutomation,
            forcedSkillIds = slashParsed.skillIds
        )
    }

    private fun buildAttachmentsNote(attachments: List<ChatAttachment>): String {
        val staged = attachments.filter { !it.alpinePath.isNullOrBlank() }
        if (staged.isEmpty()) return ""
        return buildString {
            appendLine("[ПРИКРЕПЛЁННЫЕ ФАЙЛЫ]")
            staged.forEach { att ->
                val sizeLabel = AttachmentRouting.formatBytes(att.sizeBytes).let { if (it.isEmpty()) "" else ", $it" }
                val kind = when {
                    att.isImage -> "изображение"
                    AttachmentRouting.isArchiveName(att.name) -> "архив, не распакован"
                    else -> "файл"
                }
                val where = if (att.target == AttachmentTarget.CONTAINER) "только в Alpine" else "также в Alpine"
                appendLine("- ${att.alpinePath} ($kind$sizeLabel, $where)")
            }
            val hasArchive = staged.any { AttachmentRouting.isArchiveName(it.name) }
            if (hasArchive) {
                append("Архивы не распакованы: сначала проверь состав (unzip -l / tar -tf) и при необходимости распакуй в рабочую папку.")
            } else {
                append("Файлы уже в Alpine (/app_files/...): доступны через shell.")
            }
        }
    }

    private fun buildStandardOutgoingPrompt(userText: String): String {
        val reasoningBlock = consumeReasoningDirective()
        val agentOffNotice = if (pendingAgentDisabledNotice) {
            pendingAgentDisabledNotice = false
            AppI18n.s(
                "[СИСТЕМА] Режим агента отключён пользователем. Не вызывай команды терминала и инструменты агента.",
                "[SYSTEM] Agent mode was disabled by the user. Do not call terminal commands or agent tools."
            )
        } else ""
        if (contextHeaderSent) {
            val prefixParts = mutableListOf<String>()
            if (reasoningBlock.isNotEmpty()) prefixParts += reasoningBlock
            if (agentOffNotice.isNotEmpty()) prefixParts += agentOffNotice
            if (!uiSpecSent) {
                uiSpecSent = true
                prefixParts += ChatUiBlocks.promptSpec()
            }
            return if (prefixParts.isEmpty()) {
                userText
            } else {
                "${prefixParts.joinToString("\n\n")}\n\n[Запрос пользователя]\n$userText"
            }
        }
        contextHeaderSent = true
        val parts = mutableListOf<String>()
        if (reasoningBlock.isNotEmpty()) parts += reasoningBlock
        if (agentOffNotice.isNotEmpty()) parts += agentOffNotice
        if (!uiSpecSent) {
            uiSpecSent = true
            parts += ChatUiBlocks.promptSpec()
        }
        val mem = if (temporaryChatMode) {
            ""
        } else {
            TokenEconomy.clampPromptText(userMemory, TokenEconomy.MAX_USER_MEMORY_CHARS)
        }
        if (mem.isNotEmpty()) {
            parts += "[USER MEM]\n$mem"
        }
        if (!temporaryChatMode) {
            val recentTitles = sessionList
                .asSequence()
                .filter { it.id != session?.id && !it.title.isNullOrBlank() }
                .take(3)
                .map { "- ${it.title.orEmpty().trim().take(80)}" }
                .toList()
            if (recentTitles.isNotEmpty()) {
                parts += "[RECENT CHATS]\n${recentTitles.joinToString("\n")}"
            }
        }
        val lang = responseLanguage.trim()
        if (lang.isNotEmpty()) {
            parts += "[LANG] $lang"
        }
        if (conciseAnswers) {
            parts += "[STYLE] Concise, no fluff/repeats/extra examples."
        }
        return if (parts.isEmpty()) userText else "${parts.joinToString("\n\n")}\n\n[Запрос пользователя]\n$userText"
    }

    private fun launchAgentLoop(
        initialUserText: String,
        refFileIds: List<String>,
        firstUserIdx: Int,
        attachments: List<ChatAttachment> = emptyList(),
        withShellAgent: Boolean = true,
        forceAutomationTools: Boolean = false,
        sendAutomationDirective: Boolean = forceAutomationTools,
        forcedSkillIds: List<String> = emptyList()
    ) {
        activeJob?.cancel()
        streaming = true
        errorText = null
        streamStageOverride = if (withShellAgent) AppI18n.s("Подготовка Alpine…", "Preparing Alpine…") else ""
        interruptedAssistantIndex = null
        startUsageTicker()

        activeJob = viewModelScope.launch {
            try {
                val activeWs = if (temporaryChatMode) null else activeWorkspace()
                val activeFacts = if (temporaryChatMode) emptyList() else activeAutoMemoryFacts()
                val effectiveUserMemory = if (temporaryChatMode) "" else userMemory
                val effectiveAutoMemory = autoMemoryEnabled && !temporaryChatMode
                if (withShellAgent) {
                    alpineRuntime.ensureReady().getOrThrow()
                    if (activeWs != null) {
                        withContext(Dispatchers.IO) {
                            File(
                                File(appContext.filesDir, "workspaces"),
                                sanitizeWorkspaceDirName(activeWs.id)
                            ).mkdirs()
                        }
                    }
                    alpineReady = true
                }

                val currentSession = ensureActiveSession()
                val needDirective = if (withShellAgent) !agentDirectiveSent else !connectorsDirectiveSent
                val connectorsBlock = if (needDirective) {
                    withContext(Dispatchers.IO) {
                        connectorRepo.describeForModel(connectedConnectorIds, includeLocalPaths = withShellAgent)
                    }
                } else {
                    ""
                }
                val skillsIndexBlock = if (!skillsDirectiveSent && enabledSkillIds.isNotEmpty()) {
                    withContext(Dispatchers.IO) { skillRepo.describeIndexForModel() }
                } else {
                    ""
                }
                val preloadedSkillsBlock = if (forcedSkillIds.isNotEmpty()) {
                    withContext(Dispatchers.IO) {
                        forcedSkillIds.mapNotNull { skillId ->
                            skillRepo.loadSkillForModel(skillId)?.let { skill ->
                                "[SKILL ${skill.id}]\n${skill.body}"
                            }
                        }.joinToString("\n\n")
                    }
                } else {
                    ""
                }
                val automationDirectiveBlock = if (sendAutomationDirective) {
                    com.example.deepseekclient.data.SlashCommands.automationPromptDirective()
                } else {
                    ""
                }
                val skillInstallHint = if (withShellAgent) {
                    SkillRepository.installHintIfMentioned(initialUserText)
                } else {
                    ""
                }
                val attachmentsNote = if (withShellAgent) buildAttachmentsNote(attachments) else ""
                val reasoningBlock = consumeReasoningDirective()
                val uiSpecBlock = if (!uiSpecSent) {
                    uiSpecSent = true
                    ChatUiBlocks.promptSpec()
                } else {
                    ""
                }
                var outgoing = buildString {
                    var appendedMarker = false
                    if (reasoningBlock.isNotEmpty()) {
                        append(reasoningBlock)
                        append("\n\n")
                    }
                    if (uiSpecBlock.isNotEmpty()) {
                        append(uiSpecBlock)
                        append("\n\n")
                    }
                    if (skillsIndexBlock.isNotEmpty()) {
                        append(skillsIndexBlock)
                        append("\n\n")
                        skillsDirectiveSent = true
                    }
                    if (preloadedSkillsBlock.isNotEmpty()) {
                        append(preloadedSkillsBlock)
                        append("\n\n")
                    }
                    if (automationDirectiveBlock.isNotEmpty()) {
                        append(automationDirectiveBlock)
                        append("\n\n")
                    }
                    if (skillInstallHint.isNotEmpty()) {
                        append(skillInstallHint)
                        append("\n\n")
                    }
                    if (withShellAgent && !agentDirectiveSent) {
                        append(
                            toolExecutor.buildDirective(
                                hasStoragePermission = hasAllFilesPermission(),
                                defaultTimeoutSec = commandTimeoutSec,
                                userMemory = effectiveUserMemory,
                                responseLanguage = responseLanguage,
                                connectorsBlock = connectorsBlock,
                                workspace = activeWs,
                                autoMemoryFacts = activeFacts,
                                autoMemoryEnabled = effectiveAutoMemory,
                                conciseAnswers = conciseAnswers
                            )
                        )
                        append("\n\n[Запрос пользователя]\n")
                        appendedMarker = true
                        agentDirectiveSent = true
                        connectorsDirectiveSent = true
                        contextHeaderSent = true
                    } else if (!withShellAgent && !connectorsDirectiveSent) {
                        val header = toolExecutor.buildConnectorsOnlyDirective(
                            userMemory = effectiveUserMemory,
                            responseLanguage = responseLanguage,
                            connectorsBlock = connectorsBlock,
                            includeContextHeader = !contextHeaderSent,
                            workspace = activeWs,
                            autoMemoryFacts = activeFacts,
                            autoMemoryEnabled = effectiveAutoMemory,
                            conciseAnswers = conciseAnswers
                        )
                        if (header.isNotBlank()) {
                            append(header)
                            append("\n\n[Запрос пользователя]\n")
                            appendedMarker = true
                        }
                        connectorsDirectiveSent = true
                        contextHeaderSent = true
                    }
                    if ((reasoningBlock.isNotEmpty() || uiSpecBlock.isNotEmpty() || skillsIndexBlock.isNotEmpty() || preloadedSkillsBlock.isNotEmpty() || automationDirectiveBlock.isNotEmpty() || skillInstallHint.isNotEmpty()) && !appendedMarker) {
                        append("[Запрос пользователя]\n")
                    }
                    if (attachmentsNote.isNotBlank()) {
                        append(attachmentsNote)
                        append("\n\n")
                    }
                    append(initialUserText)
                }
                val baseTools = if (withShellAgent) {
                    DeepSeekToolParser.ALLOWED_TOOLS + DeepSeekToolParser.SKILL_TOOLS + connectorToolNames
                } else {
                    DeepSeekToolParser.SKILL_TOOLS + connectorToolNames
                }
                val withMemoryTools = if (effectiveAutoMemory) {
                    baseTools + DeepSeekToolParser.MEMORY_TOOLS
                } else {
                    baseTools
                }
                val allowedTools = if (forceAutomationTools) {
                    withMemoryTools + DeepSeekToolParser.AUTOMATION_TOOLS
                } else {
                    withMemoryTools
                }

                val maxToolOutputChars = if (tokenEconomyEnabled) {
                    TokenEconomy.ECONOMY_MAX_TOOL_OUTPUT_CHARS
                } else {
                    null
                }
                val sentOutputs = HashSet<String>()
                var pendingRefFileIds = refFileIds
                var sawExternalConnectorOutput = false
                var currentAssistantIdx = -1
                var hallucinationRetries = 0
                var enableAgentPrompted = false
                val toolDelayMs = toolResultDelayMs

                for (step in 0 until MAX_AGENT_STEPS) {
                    if (step > 0) {
                        val problem = tokenLimitProblem()
                        if (problem != null) {
                            limitError = problem
                            errorText = null
                            break
                        }
                        if (toolDelayMs > 0) delay(toolDelayMs.toLong())
                    }
                    val assistantIdx = if (currentAssistantIdx >= 0) {
                        currentAssistantIdx
                    } else {
                        messages.size.also { messages.add(ChatMessage(text = "", fromUser = false)) }
                    }
                    val existingMsg = if (currentAssistantIdx >= 0) messages[assistantIdx] else null
                    val prefixBlocks = existingMsg?.blocks ?: emptyList()
                    val prefixText = existingMsg?.text.orEmpty()
                    val prefixThinking = existingMsg?.thinking.orEmpty()
                    val prefixSearch = existingMsg?.searchSummary.orEmpty()
                    activeAssistantIndex = assistantIdx
                    activeResponseMessageId = null
                    prepareTurnTokenTracking(
                        assistantIndex = assistantIdx,
                        userChars = if (step == 0) messages.getOrNull(firstUserIdx)?.text?.length ?: 0 else 0
                    )
                    streamStageOverride = ""

                    var rawResponse = ""
                    var stepResponseChars = 0
                    var stepThinkingChars = 0
                    var stepStatus: String? = null
                    var stepResponseId: Int? = null

                    val stepEventHandler: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit = { event, snapshot ->
                        if (event is DeepSeekChatEvent.Ready) {
                            stepResponseId = event.responseMessageId ?: stepResponseId
                        }
                        if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                            rawResponse = snapshot.responseText
                            stepResponseChars = snapshot.responseText.length
                            stepThinkingChars = snapshot.thinkingText.length
                            stepStatus = snapshot.responseStatus
                        }
                        applyEvent(
                            event = event,
                            snapshot = snapshot,
                            userIndex = if (step == 0) firstUserIdx else null,
                            assistantIndex = assistantIdx,
                            stripAgentMarkup = true,
                            prefixBlocks = prefixBlocks,
                            prefixText = prefixText,
                            prefixThinking = prefixThinking,
                            prefixSearch = prefixSearch
                        )
                    }

                    val stepRefFileIds = pendingRefFileIds
                    pendingRefFileIds = emptyList()
                    try {
                        sendReducedWithRecovery(
                            initialSession = session ?: currentSession,
                            prompt = outgoing,
                            refFileIds = stepRefFileIds,
                            thinkingEnabled = thinkingEnabled,
                            searchEnabled = searchEnabled,
                            onEvent = stepEventHandler
                        )
                    } catch (io: java.io.IOException) {
                        val isClientError = io is DeepSeekBizException ||
                            (io is HttpStatusException && io.statusCode in 400..499)
                        val resumeId = stepResponseId
                        val activeSessId = (session ?: currentSession).id
                        if (!isClientError && resumeId != null) {
                            streamStageOverride = AppI18n.s("Восстановление стрима…", "Resuming stream…")
                            delay(500)
                            chatRepo.resumeStreamReduced(
                                chatSessionId = activeSessId,
                                messageId = resumeId,
                                onEvent = stepEventHandler
                            )
                        } else {
                            throw io
                        }
                    }

                    var autoContinues = 0
                    while (
                        stepStatus.equals("INCOMPLETE", ignoreCase = true) &&
                        stepResponseId != null &&
                        autoContinues < 2 &&
                        DeepSeekToolParser.extractToolCalls(rawResponse, allowedTools).isEmpty()
                    ) {
                        autoContinues++
                        val contId = stepResponseId ?: break
                        val activeSessId = (session ?: currentSession).id
                        val contBaseRaw = rawResponse
                        val contBaseVisible = messages.getOrNull(assistantIdx)?.text.orEmpty()
                        streamStageOverride = AppI18n.s("Продолжение ответа…", "Continuing response…")
                        chatRepo.continueMessageReduced(
                            chatSessionId = activeSessId,
                            messageId = contId
                        ) { event, snapshot ->
                            if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                                rawResponse = contBaseRaw + snapshot.responseText
                                stepResponseChars = rawResponse.length
                                stepThinkingChars += snapshot.thinkingText.length
                                stepStatus = snapshot.responseStatus
                            }
                            applyEvent(
                                event = event,
                                snapshot = snapshot,
                                userIndex = null,
                                assistantIndex = assistantIdx,
                                baseText = contBaseVisible,
                                stripAgentMarkup = true
                            )
                        }
                    }

                    freezeTurnElapsed()
                    updateUsageMetrics()
                    recordRequestUsage(
                        isAgent = true,
                        extraInputChars = (outgoing.length - if (step == 0) initialUserText.length else 0)
                            .coerceAtLeast(0),
                        generatedChars = stepResponseChars + stepThinkingChars
                    )

                    val parsedCalls = DeepSeekToolParser.extractToolCalls(
                        rawResponse,
                        allowedTools
                    ).distinctBy { it.tool + "\u0000" + it.args.toString() }
                    if (parsedCalls.isEmpty()) {
                        if (!withShellAgent && !enableAgentPrompted) {
                            val blockedAgentCalls = DeepSeekToolParser.extractToolCalls(
                                rawResponse,
                                DeepSeekToolParser.ALLOWED_TOOLS
                            )
                            if (blockedAgentCalls.isNotEmpty()) {
                                enableAgentPrompted = true
                                val toolName = blockedAgentCalls.first().tool
                                currentAssistantIdx = assistantIdx
                                messages[assistantIdx] = ensureCleanedWithoutToolMarkup(messages[assistantIdx])
                                outgoing = buildEnableAgentSystemNotice(toolName)
                                continue
                            }
                        }
                        if (enableAgentPrompted && assistantIdx in messages.indices) {
                            messages[assistantIdx] = ensureEnableAgentCard(messages[assistantIdx])
                        }
                        if (rawResponse.trimStart().startsWith("[TOOL OUTPUT]") && hallucinationRetries < 1) {
                            hallucinationRetries++
                            currentAssistantIdx = assistantIdx
                            messages[assistantIdx] = messages[assistantIdx].copy(
                                text = prefixText,
                                blocks = prefixBlocks
                            )
                            outgoing = "[СИСТЕМА] Ты написал [TOOL OUTPUT] сам вместо вызова инструмента. " +
                                "Вызови реальный инструмент через блок ```json:tool и остановись."
                            continue
                        }
                        if (forceAutomationTools &&
                            hallucinationRetries < 1 &&
                            Regex("```json\\s*\\{[^`]*\"tool\"\\s*:\\s*\"automation\\.", RegexOption.IGNORE_CASE)
                                .containsMatchIn(rawResponse)
                        ) {
                            hallucinationRetries++
                            currentAssistantIdx = assistantIdx
                            messages[assistantIdx] = messages[assistantIdx].copy(
                                text = prefixText,
                                blocks = prefixBlocks
                            )
                            outgoing = "[СИСТЕМА] Ты использовал ```json вместо ```json:tool — клиент не выполнил вызов. " +
                                "Повтори вызов automation.* строго в блоке ```json:tool и остановись."
                            continue
                        }
                        break
                    }

                    val outputs = mutableListOf<String>()
                    val eventsList = messages[assistantIdx].toolEvents.toMutableList()

                    for (call in parsedCalls) {
                        val title = toolExecutor.describeTool(call.tool, call.args)
                        val iconSvg = connectorRepo.iconSvgForTool(call.tool)
                        val isExternalConnector = toolExecutor.isConnectorTool(call.tool)
                        val isMutating = toolExecutor.isMutatingTool(call.tool, call.args)
                        if (isMutating && !agentAutoApprove) {
                            val deferred = CompletableDeferred<ToolApprovalDecision>()
                            pendingApproval = PendingToolApproval(
                                tool = call.tool,
                                title = title,
                                detail = toolExecutor.formatApprovalDetail(call.tool, call.args),
                                response = deferred,
                                allowAlways = true,
                                warningText = null
                            )
                            val decision = deferred.await()
                            pendingApproval = null
                            when (decision) {
                                ToolApprovalDecision.ALLOW_CHAT -> {
                                    if (!sawExternalConnectorOutput) agentAutoApprove = true
                                }
                                ToolApprovalDecision.DENY -> {
                                    val deniedEvent = AgentToolEvent(
                                        tool = call.tool,
                                        title = title,
                                        summary = AppI18n.s("Отклонено", "Denied"),
                                        detail = "",
                                        ok = false,
                                        running = false,
                                        iconSvg = iconSvg
                                    )
                                    eventsList += deniedEvent
                                    messages[assistantIdx] = appendToolBlock(
                                        messages[assistantIdx],
                                        eventsList.toList(),
                                        deniedEvent
                                    )
                                    outputs += "TOOL=${call.tool} STATUS=DENIED\nПользователь отклонил выполнение команды."
                                    continue
                                }
                                ToolApprovalDecision.ALLOW_ONCE -> Unit
                            }
                        }

                        val runningIdx = eventsList.size
                        val runningEvent = AgentToolEvent(
                            tool = call.tool,
                            title = title,
                            summary = AppI18n.s("Выполняется…", "Running…"),
                            detail = "",
                            ok = true,
                            running = true,
                            iconSvg = iconSvg
                        )
                        eventsList += runningEvent
                        val runningMsg = appendToolBlock(messages[assistantIdx], eventsList.toList(), runningEvent)
                        val toolBlockIdx = runningMsg.blocks.lastIndex
                        messages[assistantIdx] = runningMsg
                        streamStageOverride = AppI18n.s("Выполняет ${call.tool}…", "Running ${call.tool}…")

                        val result = toolExecutor.execute(
                            call.tool,
                            call.args,
                            defaultTimeoutSec = commandTimeoutSec,
                            maxOutputChars = maxToolOutputChars,
                            thinkingEnabled = thinkingEnabled
                        )
                        if (result.attachFileIds.isNotEmpty()) {
                            pendingRefFileIds = (pendingRefFileIds + result.attachFileIds).distinct()
                        }
                        if (result.savedChars > 0) {
                            recordSavedChars(result.savedChars)
                        }
                        if (call.tool in DeepSeekToolParser.MEMORY_TOOLS) {
                            syncMemorySnapshot(memoryStore.snapshot())
                        } else if (call.tool in DeepSeekToolParser.AUTOMATION_TOOLS) {
                            refreshAutomations()
                            if (result.ok && call.tool == "automation.create") {
                                pendingAutomationPermissionCheck = true
                            }
                        } else if (isExternalConnector) {
                            sawExternalConnectorOutput = true
                        }
                        val doneEvent = AgentToolEvent(
                            tool = result.tool,
                            title = result.title,
                            summary = result.summary,
                            detail = result.detail,
                            ok = result.ok,
                            running = false,
                            iconSvg = iconSvg
                        )
                        eventsList[runningIdx] = doneEvent
                        messages[assistantIdx] = updateToolBlock(
                            messages[assistantIdx],
                            toolBlockIdx,
                            eventsList.toList(),
                            doneEvent
                        )
                        val duplicateOutput = result.ok && !sentOutputs.add(result.outputForModel)
                        val modelOutput = if (duplicateOutput) {
                            val short = "TOOL=${result.tool} STATUS=OK DUPLICATE_OUTPUT\n" +
                                "Вывод совпадает с уже полученным ранее результатом; " +
                                "используй его из предыдущего шага и не повторяй вызов без изменений."
                            recordSavedChars((result.outputForModel.length - short.length).coerceAtLeast(0))
                            short
                        } else {
                            result.outputForModel
                        }
                        if (result.ok && result.tool == "shell") {
                            val cmdText = call.args.optString("command").ifBlank { call.args.optString("cmd") }
                            if (cmdText.contains("skills", ignoreCase = true) || cmdText.contains("SKILL.md", ignoreCase = true)) {
                                refreshSkills()
                            }
                        }
                        outputs += modelOutput
                        val toolOutputTokens = (modelOutput.length / calibratedCharsPerToken).roundToLong()
                        tokenStatsStore.recordToolOutput(toolOutputTokens, calls = 1)
                    }
                    tokenStats = tokenStatsStore.snapshot()

                    val onlyMemoryCalls = parsedCalls.all { it.tool in DeepSeekToolParser.MEMORY_TOOLS }
                    val hasVisibleAnswer = messages.getOrNull(assistantIdx)?.text?.isNotBlank() == true
                    if (outputs.isEmpty() || (onlyMemoryCalls && hasVisibleAnswer)) break
                    currentAssistantIdx = assistantIdx
                    val nextStep = step + 2
                    outgoing = if (nextStep >= MAX_AGENT_STEPS) {
                        "[шаг $nextStep/$MAX_AGENT_STEPS — лимит шагов, подведи итог для пользователя без вызова инструментов]\n" +
                            "[TOOL OUTPUT]\n${outputs.joinToString("\n\n")}"
                    } else {
                        "[TOOL OUTPUT]\n${outputs.joinToString("\n\n")}\n\n[Next tool call: ONLY ```json:tool, never <invoke>/XML/DSML]"
                    }
                }
            } catch (_: CancellationException) {
                val idx = activeAssistantIndex
                if (idx != null) {
                    val cur = messages.getOrNull(idx)
                    if (cur != null && cur.toolEvents.any { it.running }) {
                        messages[idx] = cur.copy(
                            toolEvents = cur.toolEvents.map { ev ->
                                if (ev.running) {
                                    ev.copy(
                                        running = false,
                                        ok = false,
                                        summary = AppI18n.s("Остановлено", "Stopped")
                                    )
                                } else {
                                    ev
                                }
                            }
                        )
                    }
                    if (cur?.messageId != null) {
                        interruptedAssistantIndex = idx
                    }
                }
            } catch (e: Exception) {
                handleChatException(e, AppI18n.s("Ошибка выполнения агента", "Agent execution failed"))
                val idx = activeAssistantIndex
                if (idx != null && messages.getOrNull(idx)?.messageId != null) {
                    interruptedAssistantIndex = idx
                }
            } finally {
                freezeTurnElapsed()
                pendingApproval = null
                streaming = false
                activeAssistantIndex = null
                activeResponseMessageId = null
                streamStageOverride = ""
                stopUsageTicker()
                updateUsageMetrics()
                indexUiMessages(session?.id, messages)
                loadSessionsPage(append = false)
                viewModelScope.launch { chatRepo.prewarmProof() }
            }
        }
    }

    fun resolveToolApproval(decision: ToolApprovalDecision) {
        pendingApproval?.response?.complete(decision)
    }

    fun stopCurrentStream() {
        val activeSession = session
        val msgId = activeResponseMessageId
        pendingApproval?.response?.complete(ToolApprovalDecision.DENY)
        activeJob?.cancel()
        stopMessageSpeech()
        if (activeSession != null && msgId != null) {
            viewModelScope.launch {
                runCatching { chatRepo.stopStream(activeSession.id, msgId) }
            }
        }
    }

    fun canRetryLastAssistant(): Boolean =
        !streaming && messages.indexOfLast { !it.fromUser && (it.regenerateMessageId ?: it.messageId) != null } >= 0

    fun retryLastAssistant() {
        val idx = messages.indexOfLast { !it.fromUser && (it.regenerateMessageId ?: it.messageId) != null }
        if (idx >= 0) {
            errorText = null
            regenerateAt(idx)
        }
    }

    fun regenerateAt(index: Int) {
        val currentSession = session ?: return
        val assistantMsg = messages.getOrNull(index) ?: return
        val msgId = assistantMsg.regenerateMessageId ?: assistantMsg.messageId ?: return
        while (messages.lastIndex > index) {
            messages.removeAt(messages.lastIndex)
        }
        messages[index] = assistantMsg.copy(
            text = "",
            thinking = "",
            searchSummary = "",
            feedback = null,
            regenerateMessageId = null,
            toolEvents = emptyList(),
            blocks = emptyList()
        )
        launchStream(null, index, stripMarkup = shouldStripToolMarkup()) { onEvent ->
            chatRepo.regenerateReduced(
                chatSessionId = currentSession.id,
                childMessageId = msgId,
                thinkingEnabled = thinkingEnabled,
                searchEnabled = searchEnabled,
                onEvent = onEvent
            )
        }
    }

    fun continueAt(index: Int) {
        val currentSession = session ?: return
        val assistantMsg = messages.getOrNull(index) ?: return
        val msgId = assistantMsg.messageId ?: return
        val prefix = assistantMsg.text
        launchStream(null, index, baseText = prefix) { onEvent ->
            chatRepo.continueMessageReduced(
                chatSessionId = currentSession.id,
                messageId = msgId,
                onEvent = onEvent
            )
        }
    }

    fun resumeAt(index: Int) {
        val currentSession = session ?: return
        val assistantMsg = messages.getOrNull(index) ?: return
        val msgId = assistantMsg.messageId ?: return
        val prefix = assistantMsg.text
        launchStream(null, index, baseText = prefix) { onEvent ->
            chatRepo.resumeStreamReduced(
                chatSessionId = currentSession.id,
                messageId = msgId,
                onEvent = onEvent
            )
        }
    }

    fun commitEdit(index: Int, updatedPrompt: String) {
        val currentSession = session ?: return
        val userMsg = messages.getOrNull(index) ?: return
        val msgId = userMsg.messageId ?: return
        while (messages.lastIndex > index) {
            messages.removeAt(messages.lastIndex)
        }
        messages[index] = userMsg.copy(text = updatedPrompt)
        val assistantIdx = messages.size
        messages.add(ChatMessage(text = "", fromUser = false))
        launchStream(index, assistantIdx, stripMarkup = shouldStripToolMarkup()) { onEvent ->
            chatRepo.editMessageReduced(
                chatSessionId = currentSession.id,
                messageId = msgId,
                prompt = updatedPrompt,
                thinkingEnabled = thinkingEnabled,
                searchEnabled = searchEnabled,
                onEvent = onEvent
            )
        }
    }

    fun toggleSpeakMessage(index: Int) {
        val currentSession = session ?: return
        val msg = messages.getOrNull(index) ?: return
        val msgId = msg.messageId ?: return
        if (speakingMessageId == msgId) {
            stopMessageSpeech()
            return
        }
        stopMessageSpeech()
        speakingMessageId = msgId
        speakJob = viewModelScope.launch {
            val player = StreamingPcmAudioPlayer().also {
                it.start(this)
                activeAudioPlayer = it
            }
            try {
                val outcome = voiceRepo.streamTts(
                    chatSessionId = currentSession.id,
                    messageId = msgId,
                    mode = "manual",
                    scope = this,
                    playedChunkSeqProvider = player::playedChunks,
                    onAudioChunk = player::enqueue
                )
                if (outcome.receivedBytes > 0L) {
                    player.finishAndAwaitPlayback()
                } else {
                    player.stopImmediately()
                    errorText = AppI18n.s(
                        "Озвучка недоступна для этого сообщения",
                        "Speech unavailable for this message"
                    )
                }
            } catch (_: CancellationException) {
                player.stopImmediately()
            } catch (e: Exception) {
                player.stopImmediately()
                errorText = e.message ?: AppI18n.s("Ошибка озвучки ответа", "Speech error")
            } finally {
                if (activeAudioPlayer === player) activeAudioPlayer = null
                if (speakingMessageId == msgId) speakingMessageId = null
            }
        }
    }

    fun stopMessageSpeech() {
        speakJob?.cancel()
        speakJob = null
        activeAudioPlayer?.stopImmediately()
        activeAudioPlayer = null
        speakingMessageId = null
    }

    private fun pruneOldAttachments(maxAgeMs: Long = 7L * 24L * 60L * 60L * 1000L) {
        val root = File(appContext.filesDir, "attachments")
        if (!root.isDirectory) return
        val cutoff = System.currentTimeMillis() - maxAgeMs
        root.listFiles()?.forEach { entry ->
            if (entry.lastModified() < cutoff) {
                runCatching { entry.deleteRecursively() }
            }
        }
    }

    var dictating by mutableStateOf(false)
        private set
    var dictationFinishing by mutableStateOf(false)
        private set
    var dictationLevel by mutableStateOf(0f)
        private set
    var dictationPartial by mutableStateOf("")
        private set
    private var dictationJob: Job? = null
    private var dictationAsr: AsrStreamSession? = null

    fun startDictation() {
        if (dictating || dictationFinishing || streaming) return
        val basePrompt = prompt
        dictating = true
        dictationFinishing = false
        dictationLevel = 0f
        dictationPartial = ""
        errorText = null
        val lang = if (isEnglishUi) "en" else "ru"
        val capture = LiveMicrophoneCapture()
        val asr = voiceRepo.startAsrSession(
            preferredLanguage = lang,
            onPartialText = { partial ->
                if (dictating || dictationFinishing) {
                    dictationPartial = partial
                }
            },
            onFailure = { err ->
                if (dictating) {
                    dictating = false
                    dictationFinishing = false
                    dictationLevel = 0f
                    errorText = err.message ?: AppI18n.s("Сбой голосового ввода", "Voice input error")
                }
            }
        )
        dictationAsr = asr
        dictationJob?.cancel()
        dictationJob = viewModelScope.launch {
            try {
                asr.awaitOpen(timeoutMs = 3_500L)
                capture.streamFrames { pcmBytes, rms ->
                    if (!dictating) return@streamFrames
                    dictationLevel = kotlin.math.sqrt((rms * 3.5f).coerceIn(0f, 1f))
                    asr.sendPcmChunk(pcmBytes)
                }
            } catch (_: CancellationException) {
                // stopped
            } catch (e: Exception) {
                errorText = e.message ?: AppI18n.s("Ошибка доступа к микрофону", "Microphone access error")
                dictating = false
                dictationFinishing = false
                dictationLevel = 0f
                asr.cancel()
            }
        }
        // Keep basePrompt referenced cleanly via stopDictation
        dictationBasePrompt = basePrompt
    }

    private var dictationBasePrompt: String = ""

    fun stopDictation(cancel: Boolean) {
        if (!dictating && !dictationFinishing) return
        val asr = dictationAsr
        val job = dictationJob
        dictationAsr = null
        dictationJob = null
        dictating = false
        dictationLevel = 0f
        if (cancel || asr == null) {
            dictationFinishing = false
            dictationPartial = ""
            job?.cancel()
            asr?.cancel()
            return
        }
        dictationFinishing = true
        job?.cancel()
        viewModelScope.launch {
            val res = runCatching { asr.finishAndAwait(timeoutMs = 3_000L) }.getOrNull()
            val text = (res?.transcript?.takeIf { it.isNotBlank() } ?: dictationPartial).trim()
            if (text.isNotEmpty()) {
                val base = dictationBasePrompt
                onPromptChanged(if (base.isBlank()) text else "${base.trimEnd()} $text")
            } else if (!res?.errorMessage.isNullOrBlank()) {
                val msg = res?.errorMessage.orEmpty()
                errorText = if (msg.contains("No content recognized", ignoreCase = true)) {
                    AppI18n.s("Речь не распознана", "No speech recognized")
                } else {
                    msg
                }
            }
            dictationPartial = ""
            dictationFinishing = false
        }
    }

    private suspend fun ensureActiveSession(): ChatSession {
        session?.let { existing ->
            if (temporaryChatMode) {
                temporarySessionId = existing.id
                return existing
            }
            val wsId = activeWorkspaceId
            if (wsId != null && memorySnapshot.sessionWorkspaceMap[existing.id] == null) {
                syncMemorySnapshot(memoryStore.assignSessionToWorkspace(existing.id, wsId))
            }
            return existing
        }
        val cached = prefetchedSession
        val fresh = cached != null &&
            (android.os.SystemClock.elapsedRealtime() - prefetchedSessionAtMs) < SESSION_PREFETCH_TTL_MS
        if (fresh && cached != null) {
            prefetchedSession = null
            prefetchedSessionAtMs = 0L
            session = cached
            if (temporaryChatMode) {
                temporarySessionId = cached.id
                return cached
            }
            if (sessionList.none { it.id == cached.id }) {
                sessionList.add(0, cached)
            }
            activeWorkspaceId?.let { wsId ->
                syncMemorySnapshot(memoryStore.assignSessionToWorkspace(cached.id, wsId))
            }
            return cached
        }
        prefetchedSession = null
        prefetchedSessionAtMs = 0L
        val pending = sessionPrefetchDeferred
        if (pending != null) {
            val awaited = runCatching { pending.await() }.getOrNull()
            if (awaited != null) {
                prefetchedSession = null
                prefetchedSessionAtMs = 0L
                session = awaited
                if (temporaryChatMode) {
                    temporarySessionId = awaited.id
                    return awaited
                }
                if (sessionList.none { it.id == awaited.id }) {
                    sessionList.add(0, awaited)
                }
                activeWorkspaceId?.let { wsId ->
                    syncMemorySnapshot(memoryStore.assignSessionToWorkspace(awaited.id, wsId))
                }
                return awaited
            }
        }
        return chatRepo.createSession().also { created ->
            session = created
            if (temporaryChatMode) {
                temporarySessionId = created.id
            } else {
                if (sessionList.none { it.id == created.id }) {
                    sessionList.add(0, created)
                }
                activeWorkspaceId?.let { wsId ->
                    syncMemorySnapshot(memoryStore.assignSessionToWorkspace(created.id, wsId))
                }
            }
        }
    }

    private fun shouldStripToolMarkup(): Boolean =
        agentEnabled || (enabledConnectorIds.isNotEmpty() && connectorToolNames.isNotEmpty()) || autoMemoryEnabled

    private suspend fun resyncSessionMessageId(target: ChatSession): ChatSession {
        val loaded = runCatching { chatRepo.fetchHistory(target.id) }.getOrNull() ?: return target
        val resolvedId = loaded.session.currentMessageId
            ?: loaded.messages.lastOrNull()?.messageId
            ?: target.currentMessageId
        val synced = loaded.session.copy(currentMessageId = resolvedId)
        session = synced
        return synced
    }

    private suspend fun sendReducedWithRecovery(
        initialSession: ChatSession,
        prompt: String,
        refFileIds: List<String> = emptyList(),
        thinkingEnabled: Boolean = false,
        searchEnabled: Boolean = false,
        onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit
    ) {
        try {
            chatRepo.sendReduced(
                session = initialSession,
                prompt = prompt,
                refFileIds = refFileIds,
                thinkingEnabled = thinkingEnabled,
                searchEnabled = searchEnabled,
                onEvent = onEvent
            )
        } catch (e: DeepSeekBizException) {
            val code = e.bizCode
            if (code == 26 || code == 11 || code == 24 || code == 25) {
                if (code != 26) {
                    initialSession.currentMessageId?.let { wipId ->
                        runCatching { chatRepo.stopStream(initialSession.id, wipId) }
                    }
                    delay(450)
                }
                val synced = resyncSessionMessageId(initialSession)
                chatRepo.sendReduced(
                    session = synced,
                    prompt = prompt,
                    refFileIds = refFileIds,
                    thinkingEnabled = thinkingEnabled,
                    searchEnabled = searchEnabled,
                    onEvent = onEvent
                )
            } else {
                throw e
            }
        }
    }

    private fun launchResearchLoop(
        question: String,
        refFileIds: List<String>,
        firstUserIdx: Int
    ) {
        activeJob?.cancel()
        streaming = true
        errorText = null
        limitError = null
        streamStageOverride = ""
        interruptedAssistantIndex = null
        val assistantIdx = messages.size
        messages.add(ChatMessage(text = "", fromUser = false))
        activeAssistantIndex = assistantIdx
        activeResponseMessageId = null
        val level = ResearchLevels.clamp(researchLevel)
        val totalBudget = maxOf(1, ResearchLevels.maxSubqueries(level))
        val initialWaveLimit = ResearchLevels.initialWaveSize(level).coerceIn(1, totalBudget)
        val maxFollowUpWaves = ResearchLevels.maxFollowUpWaves(level)
        startUsageTicker()

        activeJob = viewModelScope.launch {
            var receivedAny = false
            try {
                val currentSession = ensureActiveSession()
                prepareTurnTokenTracking(assistantIndex = assistantIdx, userChars = question.length)

                suspend fun runStep(
                    prompt: String,
                    thinking: Boolean,
                    search: Boolean,
                    stepRefIds: List<String>,
                    onProgress: (DeepSeekChatSnapshot) -> Unit = {}
                ): ResearchStepResult {
                    var raw = ""
                    var lastSnapshot: DeepSeekChatSnapshot? = null
                    var stepStatus: String? = null
                    var stepResponseId: Int? = null
                    val stepCitations = ArrayList<SearchCitation>()
                    var stepThinkingChars = 0
                    var stepResponseChars = 0

                    fun capture(event: DeepSeekChatEvent, snapshot: DeepSeekChatSnapshot) {
                        if (event is DeepSeekChatEvent.Ready) {
                            stepResponseId = event.responseMessageId ?: stepResponseId
                            activeResponseMessageId = event.responseMessageId
                            val responseId = event.responseMessageId
                            if (responseId != null) {
                                val current = messages.getOrNull(assistantIdx)
                                if (current != null) {
                                    messages[assistantIdx] = current.copy(
                                        messageId = responseId,
                                        parentId = current.parentId ?: event.requestMessageId,
                                        regenerateMessageId = current.regenerateMessageId
                                            ?: current.messageId
                                            ?: responseId
                                    )
                                }
                                if (firstUserIdx in messages.indices &&
                                    messages[firstUserIdx].messageId == null &&
                                    event.requestMessageId != null
                                ) {
                                    messages[firstUserIdx] = messages[firstUserIdx].copy(
                                        messageId = event.requestMessageId
                                    )
                                }
                                session = session?.copy(currentMessageId = responseId)
                            }
                        }
                        if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                            if (streamStartedAtMs == 0L &&
                                (snapshot.responseText.isNotEmpty() || snapshot.thinkingText.isNotEmpty())
                            ) {
                                streamStartedAtMs = System.currentTimeMillis()
                            }
                            raw = snapshot.responseText
                            stepStatus = snapshot.responseStatus
                            stepResponseChars = snapshot.responseText.length
                            stepThinkingChars = snapshot.thinkingText.length
                            if (snapshot.citations.isNotEmpty() && snapshot.citations.size >= stepCitations.size) {
                                stepCitations.clear()
                                stepCitations.addAll(snapshot.citations)
                            }
                            lastSnapshot = snapshot
                            applyServerTokenStats(
                                stats = snapshot.tokenStats,
                                generatedChars = snapshot.responseText.length + snapshot.thinkingText.length
                            )
                            updateUsageMetrics()
                        }
                        onProgress(snapshot)
                    }

                    val handler: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit = { event, snapshot ->
                        receivedAny = true
                        capture(event, snapshot)
                    }

                    try {
                        sendReducedWithRecovery(
                            initialSession = session ?: currentSession,
                            prompt = prompt,
                            refFileIds = stepRefIds,
                            thinkingEnabled = thinking,
                            searchEnabled = search,
                            onEvent = handler
                        )
                    } catch (io: java.io.IOException) {
                        val isClientError = io is DeepSeekBizException ||
                            (io is HttpStatusException && io.statusCode in 400..499)
                        val resumeId = stepResponseId
                        val activeSessId = (session ?: currentSession).id
                        if (!isClientError && resumeId != null) {
                            streamStageOverride = AppI18n.s("Восстановление стрима…", "Resuming stream…")
                            delay(500)
                            chatRepo.resumeStreamReduced(
                                chatSessionId = activeSessId,
                                messageId = resumeId,
                                onEvent = handler
                            )
                        } else {
                            throw io
                        }
                    }

                    var autoContinues = 0
                    while (
                        stepStatus.equals("INCOMPLETE", ignoreCase = true) &&
                        stepResponseId != null &&
                        autoContinues < 2
                    ) {
                        autoContinues++
                        val contId = stepResponseId ?: break
                        val activeSessId = (session ?: currentSession).id
                        val contBaseRaw = raw
                        streamStageOverride = AppI18n.s("Продолжение ответа…", "Continuing response…")
                        chatRepo.continueMessageReduced(
                            chatSessionId = activeSessId,
                            messageId = contId
                        ) { event, snapshot ->
                            receivedAny = true
                            capture(event, snapshot)
                            if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                                raw = contBaseRaw + snapshot.responseText
                                stepResponseChars = raw.length
                            }
                        }
                    }

                    freezeTurnElapsed()
                    recordRequestUsage(
                        isAgent = false,
                        extraInputChars = prompt.length,
                        generatedChars = stepResponseChars + stepThinkingChars
                    )
                    updateUsageMetrics()
                    activeResponseMessageId = null
                    return ResearchStepResult(
                        text = raw,
                        thinking = lastSnapshot?.thinkingText.orEmpty(),
                        citations = stepCitations.toList()
                    )
                }

                val activeWs = if (temporaryChatMode) null else activeWorkspace()
                val activeFacts = if (temporaryChatMode) emptyList() else activeAutoMemoryFacts()
                val effectiveUserMemory = if (temporaryChatMode) "" else userMemory
                val reasoningBlock = consumeReasoningDirective(enabled = true)
                val sharedContext = toolExecutor.buildConnectorsOnlyDirective(
                    userMemory = effectiveUserMemory,
                    responseLanguage = responseLanguage,
                    connectorsBlock = "",
                    includeContextHeader = true,
                    workspace = activeWs,
                    autoMemoryFacts = activeFacts,
                    autoMemoryEnabled = false,
                    conciseAnswers = conciseAnswers
                )
                val researchContextHeader = listOf(reasoningBlock, sharedContext)
                    .filter { it.isNotBlank() }
                    .joinToString("\n\n")
                contextHeaderSent = true

                var usedRefs = false
                var activePlan = ResearchPrompts.quickPlan(question)
                if (ResearchLevels.usesPlan(level)) {
                    tokenLimitProblem()?.let { problem ->
                        limitError = problem
                        errorText = null
                        return@launch
                    }
                    streamStageOverride = AppI18n.s("Планирование исследования…", "Planning research…")
                    val rawPlan = runStep(
                        prompt = ResearchPrompts.planPrompt(
                            question = question,
                            maxSubqueries = initialWaveLimit,
                            contextHeader = researchContextHeader
                        ),
                        thinking = true,
                        search = false,
                        stepRefIds = if (!usedRefs) refFileIds else emptyList()
                    ).text
                    usedRefs = usedRefs || refFileIds.isNotEmpty()
                    activePlan = ResearchPrompts.parsePlan(rawPlan, question, initialWaveLimit)
                    runCatching {
                        android.util.Log.i(
                            "DeepSeekResearch",
                            "plan fromModel=${activePlan.fromModel} subs=${activePlan.subqueries.size} rawLen=${rawPlan.length}"
                        )
                    }
                }

                val roundDigests = ArrayList<ResearchPromptDigest>()
                val roundCitations = ArrayList<List<SearchCitation>>()
                val allRoundBlocks = ArrayList<ChatStreamBlock>()
                val sources = ArrayList<SearchCitation>()
                val executedNormalized = HashSet<String>()
                var globalIndex = emptyMap<String, Int>()
                var hitTokenLimitDuringSearch = false

                // Surface the plan immediately so the user sees the research scope before round 1 finishes.
                allRoundBlocks += ChatStreamBlock(ChatBlockType.SEARCH, ResearchPrompts.formatPlanForUi(activePlan))
                messages[assistantIdx] = messages[assistantIdx].copy(blocks = allRoundBlocks.toList())

                var currentWave = activePlan.subqueries
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && executedNormalized.add(it.lowercase()) }
                    .take(initialWaveLimit)
                    .ifEmpty {
                        val fb = ResearchPrompts.fallbackQuery(question)
                        executedNormalized.add(fb.lowercase())
                        listOf(fb)
                    }

                var waveIndex = 0
                while (currentWave.isNotEmpty()) {
                    waveIndex++
                    for (subquery in currentWave) {
                        if (tokenLimitProblem() != null) {
                            hitTokenLimitDuringSearch = true
                            break
                        }
                        val doneCount = roundDigests.size + 1
                        val waveTag = if (maxFollowUpWaves > 0) " · волна $waveIndex" else ""
                        val waveTagEn = if (maxFollowUpWaves > 0) " · wave $waveIndex" else ""
                        streamStageOverride = AppI18n.s(
                            "Поиск $doneCount/$totalBudget$waveTag…",
                            "Search $doneCount/$totalBudget$waveTagEn…"
                        )
                        val roundPrompt = ResearchPrompts.roundPrompt(
                            goal = activePlan.goal,
                            subquery = subquery,
                            index = doneCount,
                            total = totalBudget,
                            includeGoal = ResearchLevels.usesPlan(level) || doneCount > 1
                        )
                        val step = runStep(
                            prompt = roundPrompt,
                            thinking = true,
                            search = true,
                            stepRefIds = if (!usedRefs) refFileIds else emptyList()
                        )
                        usedRefs = usedRefs || refFileIds.isNotEmpty()
                        val notes = step.text.trim().take(ResearchPrompts.MAX_NOTES_CHARS)
                        roundCitations += step.citations
                        val deduped = ResearchPrompts.dedupeCitations(roundCitations, maxSources = ResearchPrompts.MAX_SOURCES)
                        sources.clear()
                        sources.addAll(deduped)
                        globalIndex = ResearchPrompts.globalIndexByUrl(sources)
                        val remapped = ResearchPrompts.remapCitationMarkers(notes, step.citations, globalIndex)
                        roundDigests += ResearchPromptDigest(subquery = subquery, notes = remapped)
                        val searchBody = buildString {
                            append("Запрос: ").append(subquery)
                            if (remapped.isNotBlank()) append("\n\n").append(remapped)
                        }.trim()
                        allRoundBlocks += ChatStreamBlock(ChatBlockType.SEARCH, searchBody)
                        messages[assistantIdx] = messages[assistantIdx].copy(
                            blocks = allRoundBlocks.toList(),
                            citations = sources.toList()
                        )
                    }

                    val remaining = totalBudget - roundDigests.size
                    if (hitTokenLimitDuringSearch || waveIndex > maxFollowUpWaves || remaining <= 0) {
                        break
                    }
                    if (tokenLimitProblem() != null) {
                        hitTokenLimitDuringSearch = true
                        break
                    }

                    val wavesLeft = (maxFollowUpWaves - waveIndex + 1).coerceAtLeast(1)
                    val maxNew = ((remaining + wavesLeft - 1) / wavesLeft).coerceIn(1, minOf(remaining, 8))
                    streamStageOverride = AppI18n.s(
                        "Проверка пробелов (волна $waveIndex)…",
                        "Checking gaps (wave $waveIndex)…"
                    )
                    val gapRaw = runStep(
                        prompt = ResearchPrompts.gapAnalysisPrompt(
                            question = question,
                            plan = activePlan,
                            rounds = roundDigests,
                            maxNewQueries = maxNew
                        ),
                        thinking = true,
                        search = false,
                        stepRefIds = emptyList()
                    ).text
                    val gap = ResearchPrompts.parseGapAnalysis(gapRaw, maxNew)
                    runCatching {
                        android.util.Log.i(
                            "DeepSeekResearch",
                            "gap wave=$waveIndex done=${gap.done} new=${gap.subqueries.size} rawLen=${gapRaw.length}"
                        )
                    }
                    val nextWave = gap.subqueries
                        .map { it.trim() }
                        .filter { it.isNotEmpty() && executedNormalized.add(it.lowercase()) }
                        .take(remaining)
                    if (gap.done || nextWave.isEmpty()) {
                        break
                    }
                    val gapBody = buildString {
                        appendLine("Волна уточнений ${waveIndex + 1}")
                        if (gap.gaps.isNotEmpty()) {
                            appendLine("Пробелы: ${gap.gaps.joinToString("; ")}")
                        }
                        nextWave.forEachIndexed { idx, q -> appendLine("${idx + 1}. $q") }
                    }.trim()
                    allRoundBlocks += ChatStreamBlock(ChatBlockType.SEARCH, gapBody)
                    messages[assistantIdx] = messages[assistantIdx].copy(blocks = allRoundBlocks.toList())
                    currentWave = nextWave
                }

                if (roundDigests.isEmpty()) {
                    tokenLimitProblem()?.let { problem ->
                        limitError = problem
                        errorText = null
                        return@launch
                    }
                }
                if (hitTokenLimitDuringSearch) {
                    streamStageOverride = AppI18n.s("Лимит контекста — переход к отчёту…", "Context limit — synthesizing…")
                } else {
                    streamStageOverride = AppI18n.s("Синтез отчёта…", "Synthesizing report…")
                }
                val synthesisUiSpec = if (!uiSpecSent) {
                    uiSpecSent = true
                    ChatUiBlocks.promptSpec()
                } else {
                    ""
                }
                val synthesisPrompt = ResearchPrompts.synthesisPrompt(
                    question = question,
                    plan = activePlan,
                    rounds = roundDigests,
                    sources = sources,
                    uiSpec = synthesisUiSpec,
                    contextHeader = researchContextHeader
                )
                val baseBlocks = allRoundBlocks.toList()
                val synthesisHandler: (DeepSeekChatSnapshot) -> Unit = { snapshot ->
                    val visibleStream = ChatUiBlocks.stripForStreaming(snapshot.responseText)
                    val thinkingNow = snapshot.thinkingText
                    val streamUiSplit = ChatUiBlocks.splitIntoBlocks(snapshot.responseText, isStreaming = true)
                    val liveBlocks = buildList {
                        addAll(baseBlocks)
                        if (thinkingNow.isNotBlank()) add(ChatStreamBlock(ChatBlockType.THINK, thinkingNow))
                        if (streamUiSplit.isNotEmpty()) {
                            addAll(streamUiSplit)
                        } else if (visibleStream.isNotBlank()) {
                            add(ChatStreamBlock(ChatBlockType.RESPONSE, visibleStream))
                        }
                    }
                    val current = messages.getOrNull(assistantIdx)
                    if (current != null) {
                        messages[assistantIdx] = current.copy(
                            text = visibleStream,
                            thinking = thinkingNow,
                            blocks = liveBlocks,
                            citations = sources.toList()
                        )
                    }
                }
                var synthesis = runStep(
                    prompt = synthesisPrompt,
                    thinking = true,
                    search = false,
                    stepRefIds = emptyList(),
                    onProgress = synthesisHandler
                )
                runCatching {
                    android.util.Log.i(
                        "DeepSeekResearch",
                        "synthesis#1 rounds=${roundDigests.size} sources=${sources.size} textLen=${synthesis.text.length} thinkLen=${synthesis.thinking.length}"
                    )
                }
                if (synthesis.text.isBlank()) {
                    streamStageOverride = AppI18n.s("Повтор синтеза отчёта…", "Retrying synthesis…")
                    val retryPrompt = ResearchPrompts.synthesisPrompt(
                        question = question,
                        plan = activePlan,
                        rounds = roundDigests.map { it.copy(notes = it.notes.take(450)) },
                        sources = sources.take(40),
                        uiSpec = "",
                        contextHeader = researchContextHeader
                    )
                    synthesis = runStep(
                        prompt = retryPrompt,
                        thinking = false,
                        search = false,
                        stepRefIds = emptyList(),
                        onProgress = synthesisHandler
                    )
                    runCatching {
                        android.util.Log.w(
                            "DeepSeekResearch",
                            "synthesis#2 retry textLen=${synthesis.text.length}"
                        )
                    }
                }

                val extraction = ChatUiBlocks.extract(synthesis.text)
                val finalText = extraction.visibleText.ifBlank {
                    AppI18n.s(
                        "Не удалось получить итоговый отчёт от модели после ${roundDigests.size} поисковых шагов. Все собранные выжимки и ${sources.size} источников сохранены выше в блоке «Работа».",
                        "Failed to receive the final report after ${roundDigests.size} search rounds. All collected notes and ${sources.size} sources are saved above in Work."
                    )
                }
                val finalThinking = synthesis.thinking
                val finalSplit = if (extraction.visibleText.isNotBlank()) {
                    ChatUiBlocks.splitIntoBlocks(synthesis.text, isStreaming = false)
                } else {
                    emptyList()
                }
                val finalBlocks = buildList {
                    addAll(baseBlocks)
                    if (finalThinking.isNotBlank()) add(ChatStreamBlock(ChatBlockType.THINK, finalThinking))
                    if (finalSplit.isNotEmpty()) {
                        addAll(finalSplit)
                    } else if (finalText.isNotBlank()) {
                        add(ChatStreamBlock(ChatBlockType.RESPONSE, finalText))
                    }
                }
                val current = messages.getOrNull(assistantIdx)
                if (current != null) {
                    messages[assistantIdx] = current.copy(
                        text = finalText,
                        thinking = finalThinking,
                        searchSummary = "",
                        blocks = finalBlocks,
                        citations = sources.toList(),
                        uiBlocks = extraction.blocks
                    )
                }
            } catch (_: CancellationException) {
                val msg = messages.getOrNull(assistantIdx)
                if (msg?.messageId != null) interruptedAssistantIndex = assistantIdx
            } catch (e: Exception) {
                handleChatException(e, AppI18n.s("Ошибка исследования", "Research failed"))
                val msg = messages.getOrNull(assistantIdx)
                if (msg?.messageId != null) interruptedAssistantIndex = assistantIdx
            } finally {
                freezeTurnElapsed()
                streaming = false
                activeAssistantIndex = null
                activeResponseMessageId = null
                streamStageOverride = ""
                stopUsageTicker()
                updateUsageMetrics()
                indexUiMessages(session?.id, messages)
                loadSessionsPage(append = false)
                viewModelScope.launch { chatRepo.prewarmProof() }
            }
        }
    }

    private fun launchStream(
        userIndex: Int?,
        assistantIndex: Int,
        baseText: String = "",
        stripMarkup: Boolean = agentEnabled,
        checkBlockedAgentTool: Boolean = false,
        block: suspend (onEvent: (DeepSeekChatEvent, DeepSeekChatSnapshot) -> Unit) -> Unit
    ) {
        activeJob?.cancel()
        streaming = true
        errorText = null
        limitError = null
        streamStageOverride = ""
        prepareTurnTokenTracking(
            assistantIndex = assistantIndex,
            userChars = userIndex?.let { messages.getOrNull(it)?.text?.length } ?: 0
        )
        interruptedAssistantIndex = null
        activeAssistantIndex = assistantIndex
        activeResponseMessageId = messages.getOrNull(assistantIndex)?.messageId
        startUsageTicker()

        activeJob = viewModelScope.launch {
            var receivedAnyEvent = false
            var lastRawResponse = ""
            var blockedToolName: String? = null
            try {
                block { event, snapshot ->
                    receivedAnyEvent = true
                    if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                        lastRawResponse = snapshot.responseText
                    }
                    applyEvent(event, snapshot, userIndex, assistantIndex, baseText, stripAgentMarkup = stripMarkup)
                }
                if (checkBlockedAgentTool && !agentEnabled) {
                    val blocked = DeepSeekToolParser.extractToolCalls(
                        lastRawResponse,
                        DeepSeekToolParser.ALLOWED_TOOLS
                    )
                    if (blocked.isNotEmpty()) {
                        blockedToolName = blocked.first().tool
                        messages.getOrNull(assistantIndex)?.let { msg ->
                            messages[assistantIndex] = ensureCleanedWithoutToolMarkup(msg)
                        }
                        val activeSess = session
                        if (activeSess != null) {
                            sendReducedWithRecovery(
                                initialSession = activeSess,
                                prompt = buildEnableAgentSystemNotice(blockedToolName!!),
                                refFileIds = emptyList(),
                                thinkingEnabled = false,
                                searchEnabled = false,
                                onEvent = { event, snapshot ->
                                    applyEvent(
                                        event = event,
                                        snapshot = snapshot,
                                        userIndex = null,
                                        assistantIndex = assistantIndex,
                                        stripAgentMarkup = true
                                    )
                                }
                            )
                        }
                        messages.getOrNull(assistantIndex)?.let { msg ->
                            messages[assistantIndex] = ensureEnableAgentCard(msg, blockedToolName)
                        }
                    }
                }
            } catch (_: CancellationException) {
                if (messages.getOrNull(assistantIndex)?.messageId != null) {
                    interruptedAssistantIndex = assistantIndex
                }
            } catch (e: Exception) {
                handleChatException(e, AppI18n.s("Ошибка при получении ответа", "Failed to get response"))
                if (messages.getOrNull(assistantIndex)?.messageId != null) {
                    interruptedAssistantIndex = assistantIndex
                }
            } finally {
                freezeTurnElapsed()
                streaming = false
                activeAssistantIndex = assistantIndex
                updateUsageMetrics()
                val target = messages.getOrNull(assistantIndex)
                val generatedChars = ((target?.text?.length ?: 0) - baseText.length).coerceAtLeast(0) +
                    (target?.thinking?.length ?: 0)
                if (receivedAnyEvent || exactInputTokens > 0L || exactOutputTokens > 0L) {
                    recordRequestUsage(
                        isAgent = false,
                        extraInputChars = 0,
                        generatedChars = generatedChars
                    )
                }
                activeAssistantIndex = null
                activeResponseMessageId = null
                stopUsageTicker()
                updateUsageMetrics()
                indexUiMessages(session?.id, messages)
                loadSessionsPage(append = false)
                viewModelScope.launch { chatRepo.prewarmProof() }
            }
        }
    }

    private fun applyEvent(
        event: DeepSeekChatEvent,
        snapshot: DeepSeekChatSnapshot,
        userIndex: Int?,
        assistantIndex: Int,
        baseText: String = "",
        stripAgentMarkup: Boolean = false,
        prefixBlocks: List<ChatStreamBlock> = emptyList(),
        prefixText: String = "",
        prefixThinking: String = "",
        prefixSearch: String = ""
    ) {
        if (assistantIndex !in messages.indices) return
        val current = messages[assistantIndex]
        when (event) {
            is DeepSeekChatEvent.Ready -> {
                activeResponseMessageId = event.responseMessageId
                if (userIndex != null && userIndex in messages.indices) {
                    messages[userIndex] = messages[userIndex].copy(messageId = event.requestMessageId)
                }
                messages[assistantIndex] = current.copy(
                    messageId = event.responseMessageId,
                    parentId = current.parentId ?: event.requestMessageId,
                    regenerateMessageId = current.regenerateMessageId ?: current.messageId ?: event.responseMessageId
                )
                session = session?.copy(currentMessageId = event.responseMessageId)
            }
            is DeepSeekChatEvent.Delta -> {
                if (streamStartedAtMs == 0L && (snapshot.responseText.isNotEmpty() || snapshot.thinkingText.isNotEmpty())) {
                    streamStartedAtMs = System.currentTimeMillis()
                }
                val visible = if (stripAgentMarkup && mightContainAgentMarkup(snapshot.responseText)) {
                    DeepSeekToolParser.stripMarkup(snapshot.responseText, isStreaming = true)
                } else {
                    snapshot.responseText
                }
                val displayVisible = ChatUiBlocks.stripForStreaming(visible)
                val extractedUi = ChatUiBlocks.extract(visible).blocks
                val nextUiBlocks = if (extractedUi.isNotEmpty() || !stripAgentMarkup) {
                    extractedUi
                } else {
                    current.uiBlocks
                }
                val stepText = if (baseText.isBlank()) displayVisible else baseText + displayVisible
                val nextText = if (baseText.isBlank()) mergeSectionText(prefixText, stepText) else stepText
                val nextThinking = mergeSectionText(prefixThinking, snapshot.thinkingText).ifBlank { current.thinking }
                val nextSearch = mergeSectionText(prefixSearch, snapshot.searchSummary).ifBlank { current.searchSummary }
                val nextBlocks = if (baseText.isBlank()) {
                    val stepBlocks = if (snapshot.blocks.isNotEmpty()) {
                        filterStreamBlocks(snapshot.blocks, stripAgentMarkup, isStreaming = true)
                    } else {
                        emptyList()
                    }
                    if (prefixBlocks.isNotEmpty() || stepBlocks.isNotEmpty()) {
                        prefixBlocks + stepBlocks
                    } else {
                        current.blocks
                    }
                } else {
                    current.blocks
                }
                val nextStatus = snapshot.responseStatus ?: current.status
                val nextCitations = if (snapshot.citations.isNotEmpty()) {
                    (current.citations + snapshot.citations).distinctBy { "${it.index}|${it.url}" }
                } else {
                    current.citations
                }
                if (
                    nextText != current.text ||
                    nextThinking != current.thinking ||
                    nextSearch != current.searchSummary ||
                    nextBlocks != current.blocks ||
                    nextStatus != current.status ||
                    nextCitations != current.citations ||
                    nextUiBlocks != current.uiBlocks
                ) {
                    messages[assistantIndex] = current.copy(
                        text = nextText,
                        thinking = nextThinking,
                        searchSummary = nextSearch,
                        blocks = nextBlocks,
                        status = nextStatus,
                        citations = nextCitations,
                        uiBlocks = nextUiBlocks
                    )
                }
                applyServerTokenStats(
                    stats = snapshot.tokenStats,
                    generatedChars = snapshot.responseText.length + snapshot.thinkingText.length
                )
            }
            is DeepSeekChatEvent.Title -> {
                val updated = session?.copy(title = event.content)
                session = updated
                if (updated != null) {
                    val idx = sessionList.indexOfFirst { it.id == updated.id }
                    if (idx >= 0) sessionList[idx] = sessionList[idx].copy(title = event.content)
                }
            }
            is DeepSeekChatEvent.Toast -> {
                val parsedLimit = ServerLimitErrorParser.parseToast(
                    content = event.content,
                    finishReason = event.finishReason,
                    status = serverChatStatus
                )
                if (parsedLimit != null) {
                    limitError = parsedLimit
                    errorText = null
                    com.example.deepseekclient.data.ResponseDiagnosticLog.record(
                        appContext,
                        "TOAST_LIMIT",
                        "session=${session?.id} kind=${parsedLimit.kind} finish=${event.finishReason} msg=${event.content}"
                    )
                    refreshServerStatus(force = true)
                } else {
                    errorText = event.content
                    com.example.deepseekclient.data.ResponseDiagnosticLog.record(
                        appContext,
                        "TOAST",
                        "session=${session?.id} finish=${event.finishReason} msg=${event.content}"
                    )
                }
            }
            is DeepSeekChatEvent.Finished -> {
                freezeTurnElapsed()
                val activeMsg = messages.getOrNull(assistantIndex)
                if (activeMsg != null) {
                    val rawFinalText = if (baseText.isBlank()) {
                        if (snapshot.responseText.isNotEmpty() || prefixText.isNotEmpty()) {
                            val rawStepText = if (stripAgentMarkup) {
                                DeepSeekToolParser.stripMarkup(snapshot.responseText, isStreaming = false)
                            } else {
                                snapshot.responseText
                            }
                            mergeSectionText(prefixText, rawStepText)
                        } else if (stripAgentMarkup) {
                            DeepSeekToolParser.stripMarkup(activeMsg.text, isStreaming = false)
                        } else {
                            activeMsg.text
                        }
                    } else if (stripAgentMarkup) {
                        DeepSeekToolParser.stripMarkup(activeMsg.text, isStreaming = false)
                    } else {
                        activeMsg.text
                    }
                    val uiExtraction = ChatUiBlocks.extract(rawFinalText)
                    val finalText = ChatUiBlocks.stripForStreaming(uiExtraction.visibleText)
                    val finalUiBlocks = if (uiExtraction.blocks.isNotEmpty() || !stripAgentMarkup) {
                        uiExtraction.blocks
                    } else {
                        activeMsg.uiBlocks
                    }
                    val finalBlocks = if (baseText.isBlank()) {
                        val stepBlocks = if (snapshot.blocks.isNotEmpty()) {
                            filterStreamBlocks(snapshot.blocks, stripAgentMarkup, isStreaming = false)
                        } else {
                            emptyList()
                        }
                        if (prefixBlocks.isNotEmpty() || stepBlocks.isNotEmpty()) {
                            prefixBlocks + stepBlocks
                        } else {
                            activeMsg.blocks
                        }
                    } else {
                        activeMsg.blocks
                    }
                    if (finalText.isBlank() && snapshot.thinkingText.isBlank() && activeMsg.toolEvents.isEmpty()) {
                        com.example.deepseekclient.data.ResponseDiagnosticLog.record(
                            appContext,
                            "EMPTY_FINISHED",
                            "session=${session?.id} msgId=${activeMsg.messageId} status=${snapshot.responseStatus} frags=${snapshot.fragmentCount} rawLen=${snapshot.responseText.length} thinkLen=${snapshot.thinkingText.length}"
                        )
                    }
                    if (finalText != activeMsg.text || finalBlocks != activeMsg.blocks || finalUiBlocks != activeMsg.uiBlocks) {
                        messages[assistantIndex] = activeMsg.copy(
                            text = finalText,
                            blocks = finalBlocks,
                            uiBlocks = finalUiBlocks
                        )
                    }
                }
                applyServerTokenStats(
                    stats = snapshot.tokenStats,
                    generatedChars = snapshot.responseText.length + snapshot.thinkingText.length
                )
                updateUsageMetrics()
            }
            else -> Unit
        }
    }

    private fun buildEnableAgentSystemNotice(toolName: String): String =
        "[СИСТЕМА] Вы не в режиме агента (вызов `$toolName` не выполнен). " +
            "Кратко попроси пользователя включить режим агента через блок:\n" +
            "```ui\n" +
            """{"type":"enable_agent","title":"Включить режим агента?","text":"Нужен доступ к терминалу ($toolName) для выполнения задачи.","confirmLabel":"Включить","cancelLabel":"Отмена"}""" +
            "\n```"

    private fun ensureCleanedWithoutToolMarkup(msg: ChatMessage): ChatMessage {
        val cleanedText = DeepSeekToolParser.stripMarkup(msg.text, isStreaming = false)
        val cleanedBlocks = msg.blocks.flatMap { block ->
            if (block.type == ChatBlockType.RESPONSE) {
                val stripped = DeepSeekToolParser.stripMarkup(block.text, isStreaming = false)
                ChatUiBlocks.splitIntoBlocks(stripped, isStreaming = false)
            } else {
                listOf(block)
            }
        }
        return msg.copy(text = cleanedText, blocks = cleanedBlocks)
    }

    private fun ensureEnableAgentCard(msg: ChatMessage, toolName: String? = null): ChatMessage {
        if (msg.uiBlocks.any { it.kind == UiBlockKind.ENABLE_AGENT } ||
            msg.blocks.any { it.uiBlock?.kind == UiBlockKind.ENABLE_AGENT }
        ) {
            return msg
        }
        val body = if (!toolName.isNullOrBlank()) {
            AppI18n.s(
                "Нужен доступ к терминалу ($toolName) для выполнения задачи.",
                "Terminal access ($toolName) is required to complete this task."
            )
        } else {
            AppI18n.s(
                "Нужен доступ к терминалу для выполнения задачи.",
                "Terminal access is required to complete this task."
            )
        }
        val card = com.example.deepseekclient.data.ChatUiBlock(
            id = "ui_enable_agent_${msg.messageId ?: msg.hashCode()}",
            kind = UiBlockKind.ENABLE_AGENT,
            title = AppI18n.s("Включить режим агента?", "Enable agent mode?"),
            body = body,
            confirmLabel = AppI18n.s("Включить", "Enable"),
            cancelLabel = AppI18n.s("Отмена", "Cancel")
        )
        return msg.copy(
            uiBlocks = msg.uiBlocks + card,
            blocks = msg.blocks + ChatStreamBlock(ChatBlockType.UI, "", uiBlock = card)
        )
    }

    private fun mightContainAgentMarkup(text: String): Boolean =
        text.contains("```") || text.contains('<') || text.endsWith('`')

    private fun filterStreamBlocks(
        blocks: List<ChatStreamBlock>,
        stripAgentMarkup: Boolean,
        isStreaming: Boolean
    ): List<ChatStreamBlock> {
        var uiIdOffset = 0
        return blocks.flatMap { block ->
            if (block.type == ChatBlockType.RESPONSE) {
                val cleaned = if (stripAgentMarkup && (!isStreaming || mightContainAgentMarkup(block.text))) {
                    DeepSeekToolParser.stripMarkup(block.text, isStreaming = isStreaming)
                } else {
                    block.text
                }
                val split = ChatUiBlocks.splitIntoBlocks(cleaned, isStreaming = isStreaming, idOffset = uiIdOffset)
                uiIdOffset += split.count { it.type == ChatBlockType.UI }
                split
            } else {
                listOf(block)
            }
        }
    }

    private fun mergeSectionText(prefix: String, stepText: String): String = when {
        prefix.isBlank() -> stepText
        stepText.isBlank() -> prefix
        else -> "$prefix\n\n$stepText"
    }

    private fun appendToolBlock(
        msg: ChatMessage,
        events: List<AgentToolEvent>,
        event: AgentToolEvent
    ): ChatMessage = msg.copy(
        toolEvents = events,
        blocks = msg.blocks + ChatStreamBlock(ChatBlockType.TOOL, "", toolEvent = event)
    )

    private fun updateToolBlock(
        msg: ChatMessage,
        blockIndex: Int,
        events: List<AgentToolEvent>,
        event: AgentToolEvent
    ): ChatMessage {
        val nextBlocks = msg.blocks.toMutableList()
        if (blockIndex in nextBlocks.indices) {
            nextBlocks[blockIndex] = ChatStreamBlock(ChatBlockType.TOOL, "", toolEvent = event)
        } else {
            nextBlocks += ChatStreamBlock(ChatBlockType.TOOL, "", toolEvent = event)
        }
        return msg.copy(toolEvents = events, blocks = nextBlocks)
    }

    private fun startUsageTicker() {
        usageTickerJob?.cancel()
        usageTickerJob = viewModelScope.launch {
            while (true) {
                updateUsageMetrics()
                delay(400)
            }
        }
    }

    private fun stopUsageTicker() {
        usageTickerJob?.cancel()
        usageTickerJob = null
    }

    private fun resetTokenTracking() {
        streamStartedAtMs = 0L
        turnElapsedMs = 0L
        lastTurnSpeed = null
        exactAccumulatedTokens = 0L
        exactInputTokens = 0L
        exactOutputTokens = 0L
        exactContextProgress = null
        hasTurnServerStats = false
        turnBaseTokens = 0L
        activeTurnUserChars = 0
        calibratedWindowTokens = DEFAULT_CONTEXT_WINDOW_TOKENS
        calibratedCharsPerToken = DEFAULT_CHARS_PER_TOKEN
    }

    private fun prepareTurnTokenTracking(assistantIndex: Int, userChars: Int) {
        val priorChars = (messages.take(assistantIndex).sumOf { it.text.length + it.thinking.length } - userChars)
            .coerceAtLeast(0)
        turnBaseTokens = maxOf(
            exactAccumulatedTokens,
            (priorChars / calibratedCharsPerToken).roundToLong()
        )
        activeTurnUserChars = userChars
        streamStartedAtMs = 0L
        turnElapsedMs = 0L
        lastTurnSpeed = null
        exactInputTokens = 0L
        exactOutputTokens = 0L
        exactContextProgress = null
        hasTurnServerStats = false
    }

    private fun freezeTurnElapsed() {
        if (streamStartedAtMs > 0L && turnElapsedMs == 0L) {
            turnElapsedMs = (System.currentTimeMillis() - streamStartedAtMs).coerceAtLeast(100L)
        }
    }

    private fun applyServerTokenStats(stats: TokenUsageStats, generatedChars: Int) {
        val hasAny = stats.accumulatedTokens > 0L ||
            stats.inputTokens > 0L ||
            stats.outputTokens > 0L ||
            stats.contextProgress != null
        if (!hasAny) return

        hasTurnServerStats = true
        if (stats.accumulatedTokens > 0L) {
            exactAccumulatedTokens = stats.accumulatedTokens
        }
        if (stats.inputTokens > 0L) {
            exactInputTokens = stats.inputTokens
        }
        if (stats.outputTokens > 0L) {
            exactOutputTokens = stats.outputTokens
        }
        if (stats.contextProgress != null) {
            exactContextProgress = stats.contextProgress.coerceIn(0f, 1f)
        }

        val effectiveTotal = maxOf(exactAccumulatedTokens, exactInputTokens + exactOutputTokens)
        val activeSessionId = session?.id
        if (!temporaryChatMode && !activeSessionId.isNullOrBlank() && effectiveTotal > 0L) {
            container.uiPrefs.saveSessionTokens(activeSessionId, effectiveTotal)
        }
        val progress = exactContextProgress
        if (progress != null && progress > 0.0005f && effectiveTotal > 0L) {
            calibratedWindowTokens = (effectiveTotal / progress).coerceIn(4_000f, 2_000_000f)
        }
        if (exactOutputTokens >= 12L && generatedChars > 0) {
            val ratio = generatedChars / exactOutputTokens.toFloat()
            if (ratio in 1.2f..8.0f) {
                calibratedCharsPerToken = ratio
            }
        }
    }

    private fun updateUsageMetrics() {
        val activeMsg = activeAssistantIndex?.let { messages.getOrNull(it) }
        val generatedChars = (activeMsg?.text?.length ?: 0) + (activeMsg?.thinking?.length ?: 0)
        val serverTotal = maxOf(exactAccumulatedTokens, exactInputTokens + exactOutputTokens)

        val totalTokens = if (hasTurnServerStats && serverTotal > 0L) {
            serverTotal
        } else if (turnBaseTokens > 0L) {
            turnBaseTokens + ((activeTurnUserChars + generatedChars) / calibratedCharsPerToken).roundToLong()
        } else {
            val totalChars = messages.sumOf { it.text.length + it.thinking.length }
            (totalChars / calibratedCharsPerToken).roundToLong()
        }

        val contextFraction = (
            exactContextProgress ?: (totalTokens.toFloat() / calibratedWindowTokens)
        ).coerceIn(0f, 1f)

        val elapsedSec = when {
            streaming && streamStartedAtMs > 0L ->
                ((System.currentTimeMillis() - streamStartedAtMs).coerceAtLeast(100L)) / 1000f
            turnElapsedMs > 0L ->
                (turnElapsedMs.coerceAtLeast(100L)) / 1000f
            else -> null
        }

        val outputForSpeed = when {
            exactOutputTokens > 0L -> exactOutputTokens.toFloat()
            generatedChars > 0 -> generatedChars / calibratedCharsPerToken
            else -> 0f
        }

        val speed = if (elapsedSec != null && outputForSpeed > 0f) {
            (outputForSpeed / elapsedSec).also { lastTurnSpeed = it }
        } else {
            lastTurnSpeed
        }

        liveMetrics = UsageMetrics(
            contextFraction = contextFraction,
            totalTokens = totalTokens,
            inputTokens = exactInputTokens,
            outputTokens = exactOutputTokens,
            tokensPerSecond = speed
        )
    }

    private fun recordRequestUsage(
        isAgent: Boolean,
        extraInputChars: Int,
        generatedChars: Int
    ) {
        val estInput = turnBaseTokens + ((activeTurnUserChars + extraInputChars).coerceAtLeast(0) /
            calibratedCharsPerToken).roundToLong()
        val estOutput = (generatedChars.coerceAtLeast(0) / calibratedCharsPerToken).roundToLong()
        val input = exactInputTokens.takeIf { it > 0L } ?: estInput
        val output = exactOutputTokens.takeIf { it > 0L } ?: estOutput
        if (input <= 0L && output <= 0L) return
        tokenStatsStore.record(input, output, isAgent = isAgent)
        tokenStats = tokenStatsStore.snapshot()
    }

    private fun recordSavedChars(chars: Int) {
        if (chars <= 0) return
        val tokens = (chars / calibratedCharsPerToken).roundToLong()
        if (tokens <= 0L) return
        tokenStatsStore.addSavedTokens(tokens)
        tokenStats = tokenStatsStore.snapshot()
    }

    private fun tokenLimitProblem(): ChatLimitError? {
        if (!tokenLimitsEnabled) return null
        val snap = tokenStatsStore.snapshot()
        return when {
            snap.last5hTokens >= tokenLimit5h -> ChatLimitError(
                kind = ServerLimitErrorKind.LOCAL_TOKEN_BUDGET,
                titleRu = "Локальный лимит за 5 часов",
                titleEn = "Local 5-hour token limit",
                detailRu = "Использовано ${snap.last5hTokens} из $tokenLimit5h токенов за последние 5 часов. Увеличьте лимит в настройках или подождите.",
                detailEn = "Used ${snap.last5hTokens} of $tokenLimit5h tokens in the last 5 hours. Raise the limit in Settings or wait."
            )
            snap.todayTokens >= tokenLimitDaily -> ChatLimitError(
                kind = ServerLimitErrorKind.LOCAL_TOKEN_BUDGET,
                titleRu = "Дневной локальный лимит",
                titleEn = "Local daily token limit",
                detailRu = "Использовано ${snap.todayTokens} из $tokenLimitDaily токенов за сегодня. Измените лимит в разделе «Лимиты».",
                detailEn = "Used ${snap.todayTokens} of $tokenLimitDaily tokens today. Adjust the limit in Settings -> Limits."
            )
            snap.monthTokens >= tokenLimitMonthly -> ChatLimitError(
                kind = ServerLimitErrorKind.LOCAL_TOKEN_BUDGET,
                titleRu = "Месячный локальный лимит",
                titleEn = "Local monthly token limit",
                detailRu = "Использовано ${snap.monthTokens} из $tokenLimitMonthly токенов за месяц. Измените лимит в разделе «Лимиты».",
                detailEn = "Used ${snap.monthTokens} of $tokenLimitMonthly tokens this month. Adjust the limit in Settings -> Limits."
            )
            else -> null
        }
    }

    fun startLiveMode() {
        if (liveState.active) return
        activeJob?.cancel()
        stopMessageSpeech()
        stopUsageTicker()
        streaming = false
        liveDirectiveSent = false
        ttsAutoUnsupported = false
        trtcModeActive = false
        activeTrtcSessionId = null
        liveState = LiveVoiceUiState(
            active = true,
            phase = LiveVoicePhase.PROCESSING,
            timingSummary = AppI18n.s("Подключение TRTC…", "Connecting TRTC…")
        )
        liveCallJob?.cancel()
        liveCallJob = viewModelScope.launch {
            val currentSession = runCatching { ensureActiveSession() }.getOrNull()
            if (!liveState.active) return@launch
            if (currentSession != null) {
                val startResult = callRepo.startCall(
                    chatSessionId = currentSession.id,
                    parentMessageId = currentSession.currentMessageId
                )
                if (!liveState.active) {
                    if (startResult is CallStartResult.Ready) {
                        callRepo.stopCall(startResult.room.sessionId)
                    }
                    return@launch
                }
                when (startResult) {
                    is CallStartResult.Ready -> {
                        callRepo.stopCall(startResult.room.sessionId)
                        startFallbackLiveVoice(
                            note = AppI18n.s(
                                "Live-режим (без TRTC SDK)",
                                "Live mode (TRTC SDK removed)"
                            )
                        )
                        return@launch
                    }
                    is CallStartResult.Rejected -> {
                        val codePart = startResult.bizCode?.let { "code=$it " }
                            ?: startResult.httpCode?.let { "HTTP $it " }
                            .orEmpty()
                        startFallbackLiveVoice(
                            note = AppI18n.s(
                                "Call API: $codePart${startResult.reason} · Live",
                                "Call API: $codePart${startResult.reason} · Live"
                            )
                        )
                        return@launch
                    }
                }
            }
            startFallbackLiveVoice(note = "")
        }
    }

    private fun startFallbackLiveVoice(note: String) {
        if (!liveState.active) return
        trtcModeActive = false
        liveState = liveState.copy(
            phase = if (liveState.muted) LiveVoicePhase.MUTED else LiveVoicePhase.LISTENING,
            timingSummary = note,
            errorText = null
        )
        viewModelScope.launch { chatRepo.prewarmProof() }
        startLiveMicLoop()
    }

    private fun stopTrtcInternals(notifyServer: Boolean) {
        val sid = activeTrtcSessionId
        activeTrtcSessionId = null
        trtcModeActive = false
        if (notifyServer && !sid.isNullOrBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                callRepo.stopCall(sid)
            }
        }
    }

    fun toggleLiveReactions(enabled: Boolean) {
        liveReactionsEnabled = enabled
        container.uiPrefs.setLiveReactionsEnabled(enabled)
        if (enabled) {
            if (!liveReactionBank.isReady() && !liveReactionsPreparing) {
                prepareLiveReactions(force = false)
            }
        } else {
            cancelLiveReactionsPreparation()
            stopBackchannelPlayer()
        }
    }

    fun prepareLiveReactions(force: Boolean = false) {
        if (account == null) {
            liveReactionsError = AppI18n.s(
                "Сначала войдите в аккаунт DeepSeek",
                "Sign in to DeepSeek first"
            )
            return
        }
        if (liveReactionsPreparing) return
        liveReactionsJob?.cancel()
        liveReactionsPreparing = true
        liveReactionsError = null
        liveReactionsTotal = liveReactionBank.totalCount()
        liveReactionsDone = if (force) 0 else liveReactionBank.readyCount()
        liveReactionsCurrentLabel = ""
        liveReactionsJob = viewModelScope.launch {
            try {
                val result = liveReactionBank.prepareAll(
                    chatRepo = chatRepo,
                    voiceRepo = voiceRepo,
                    scope = viewModelScope,
                    force = force
                ) { done, total, label ->
                    viewModelScope.launch {
                        liveReactionsDone = done
                        liveReactionsTotal = total
                        liveReactionsCurrentLabel = label
                        liveReactionsReadyCount = liveReactionBank.readyCount()
                    }
                }
                liveReactionsReadyCount = result.readyCount
                liveReactionsTotal = result.totalCount
                liveReactionsDone = result.readyCount
                liveReactionsError = result.lastError
            } catch (_: CancellationException) {
                liveReactionsReadyCount = liveReactionBank.readyCount()
            } finally {
                liveReactionsPreparing = false
                liveReactionsCurrentLabel = ""
                liveReactionsJob = null
            }
        }
    }

    fun cancelLiveReactionsPreparation() {
        liveReactionsJob?.cancel()
        liveReactionsJob = null
        liveReactionsPreparing = false
        liveReactionsCurrentLabel = ""
        liveReactionsReadyCount = liveReactionBank.readyCount()
    }

    fun clearLiveReactionsCache() {
        cancelLiveReactionsPreparation()
        stopBackchannelPlayer()
        liveReactionBank.clearAll()
        liveReactionsReadyCount = 0
        liveReactionsDone = 0
        liveReactionsError = null
    }

    private fun stopBackchannelPlayer() {
        backchannelMuteUntilMs = 0L
        backchannelPlaying.set(false)
        activeBackchannelPlayer?.stopImmediately()
        activeBackchannelPlayer = null
    }

    private fun maybePlayBackchannel() {
        if (!liveState.active || liveState.muted || liveTurnRunning.get()) return
        if (!backchannelPlaying.compareAndSet(false, true)) return
        val picked = liveReactionBank.pickBackchannel()
        if (picked == null) {
            backchannelPlaying.set(false)
            return
        }
        val (_, pcm) = picked
        val durationMs = LiveReactionBank.estimatePcmDurationMs(pcm.size).coerceIn(250L, 2_500L)
        backchannelMuteUntilMs = android.os.SystemClock.elapsedRealtime() + durationMs + 250L
        val player = StreamingPcmAudioPlayer(volume = 0.72f) { level ->
            if (liveState.active && !liveTurnRunning.get()) {
                updateLiveState { it.copy(speakerLevel = level * 0.6f) }
            }
        }
        activeBackchannelPlayer?.stopImmediately()
        activeBackchannelPlayer = player
        viewModelScope.launch {
            try {
                player.start(this)
                player.enqueue(pcm)
                player.finishAndAwaitPlayback()
            } catch (_: CancellationException) {
                player.stopImmediately()
            } finally {
                if (activeBackchannelPlayer === player) activeBackchannelPlayer = null
                backchannelPlaying.set(false)
                if (liveState.active && !liveTurnRunning.get()) {
                    updateLiveState { it.copy(speakerLevel = 0f) }
                }
            }
        }
    }

    fun stopLiveMode() {
        liveCallJob?.cancel()
        liveCallJob = null
        if (trtcModeActive || activeTrtcSessionId != null) {
            stopTrtcInternals(notifyServer = true)
        }
        liveMicJob?.cancel()
        liveMicJob = null
        stopBackchannelPlayer()
        interruptLiveTurnInternal(resumeListening = false)
        activeAsrSession?.cancel()
        activeAsrSession = null
        liveState = LiveVoiceUiState(active = false)
    }

    fun toggleLiveMute() {
        val nextMuted = !liveState.muted
        if (trtcModeActive) {
            // TRTC SDK removed
            val nextPhase = when {
                nextMuted && liveState.phase == LiveVoicePhase.LISTENING -> LiveVoicePhase.MUTED
                !nextMuted && liveState.phase == LiveVoicePhase.MUTED -> LiveVoicePhase.LISTENING
                else -> liveState.phase
            }
            liveState = liveState.copy(muted = nextMuted, phase = nextPhase, micLevel = if (nextMuted) 0f else liveState.micLevel)
            return
        }
        if (nextMuted) {
            stopBackchannelPlayer()
            activeAsrSession?.cancel()
            activeAsrSession = null
        }
        val nextPhase = when {
            nextMuted && liveState.phase == LiveVoicePhase.LISTENING -> LiveVoicePhase.MUTED
            !nextMuted && liveState.phase == LiveVoicePhase.MUTED -> LiveVoicePhase.LISTENING
            else -> liveState.phase
        }
        liveState = liveState.copy(muted = nextMuted, phase = nextPhase, micLevel = if (nextMuted) 0f else liveState.micLevel)
    }

    fun retryLiveListening() {
        if (!liveState.active) return
        if (trtcModeActive) {
            stopLiveMode()
            startLiveMode()
            return
        }
        liveState = liveState.copy(
            phase = if (liveState.muted) LiveVoicePhase.MUTED else LiveVoicePhase.LISTENING,
            errorText = null
        )
        if (liveMicJob?.isActive != true) {
            startLiveMicLoop()
        }
    }

    fun commitLiveSpeechNow() {
        val asr = activeAsrSession ?: return
        activeAsrSession = null
        if (!liveState.active) {
            asr.cancel()
            return
        }
        launchLiveTurnFromAsr(asr)
    }

    fun interruptLiveTurn() {
        if (!liveState.active) return
        if (trtcModeActive) {
            // TRTC SDK removed
            liveState = liveState.copy(
                phase = if (liveState.muted) LiveVoicePhase.MUTED else LiveVoicePhase.LISTENING,
                speakerLevel = 0f
            )
            return
        }
        interruptLiveTurnInternal(resumeListening = true)
    }

    private fun startLiveMicLoop() {
        liveMicJob?.cancel()
        val capture = LiveMicrophoneCapture()
        val vad = LiveVadDetector()
        val lang = DeepSeekVoiceProtocol.mapPreferredAsrLanguage(responseLanguage)
        var speechStartedAtMs = 0L
        var lastBackchannelAtMs = 0L

        liveMicJob = viewModelScope.launch {
            try {
                capture.streamFrames { pcm, rms ->
                    if (!liveState.active) return@streamFrames
                    if (liveState.muted) {
                        speechStartedAtMs = 0L
                        stopBackchannelPlayer()
                        vad.reset(keepNoiseFloor = true)
                        activeAsrSession?.let { pending ->
                            activeAsrSession = null
                            pending.cancel()
                        }
                        if (liveState.micLevel != 0f) {
                            liveState = liveState.copy(micLevel = 0f)
                        }
                        return@streamFrames
                    }

                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    // Skip feeding mic into VAD/ASR while local backchannel plays so it cannot echo or cut off speech.
                    if (nowMs < backchannelMuteUntilMs && !liveTurnRunning.get()) {
                        return@streamFrames
                    }

                    updateLiveState { it.copy(micLevel = rms) }
                    val assistantBusy = liveTurnRunning.get()
                    val canBargeIn = assistantBusy && liveState.phase == LiveVoicePhase.SPEAKING
                    val event = vad.feed(
                        pcm16Le = pcm,
                        rmsNorm = rms,
                        assistantSpeaking = canBargeIn,
                        partialTranscript = if (!canBargeIn) liveState.userTranscript else ""
                    )

                    if (assistantBusy) {
                        speechStartedAtMs = 0L
                        if (canBargeIn && event == LiveVadDetector.Event.BARGE_IN) {
                            viewModelScope.launch { chatRepo.prewarmProof() }
                            interruptLiveTurnInternal(resumeListening = true)
                            val asr = openLiveAsr(lang, vad.takePreRoll())
                            asr.sendPcmChunk(pcm)
                            activeAsrSession = asr
                            speechStartedAtMs = nowMs
                        }
                        return@streamFrames
                    }

                    when (event) {
                        LiveVadDetector.Event.SPEECH_STARTED -> {
                            speechStartedAtMs = nowMs
                            viewModelScope.launch { chatRepo.prewarmProof() }
                            val asr = openLiveAsr(lang, vad.takePreRoll())
                            asr.sendPcmChunk(pcm)
                            activeAsrSession = asr
                        }
                        LiveVadDetector.Event.SPEECH_END -> {
                            speechStartedAtMs = 0L
                            stopBackchannelPlayer()
                            activeAsrSession?.let { finishedAsr ->
                                activeAsrSession = null
                                launchLiveTurnFromAsr(finishedAsr)
                            }
                        }
                        LiveVadDetector.Event.SPEECH_ABORTED -> {
                            speechStartedAtMs = 0L
                            stopBackchannelPlayer()
                            activeAsrSession?.let { abortedAsr ->
                                activeAsrSession = null
                                abortedAsr.cancel()
                            }
                            if (!liveTurnRunning.get() && liveState.userTranscript.isNotEmpty()) {
                                updateLiveState { it.copy(userTranscript = "") }
                            }
                        }
                        LiveVadDetector.Event.NONE, LiveVadDetector.Event.BARGE_IN -> {
                            activeAsrSession?.sendPcmChunk(pcm)
                            if (liveReactionsEnabled &&
                                activeAsrSession != null &&
                                !backchannelPlaying.get() &&
                                speechStartedAtMs > 0L &&
                                nowMs - speechStartedAtMs >= 3_500L &&
                                nowMs - lastBackchannelAtMs >= 6_000L &&
                                vad.currentSilenceFrames() in 7..13
                            ) {
                                lastBackchannelAtMs = nowMs
                                maybePlayBackchannel()
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Штатное завершение.
            } catch (e: Exception) {
                updateLiveState {
                    it.copy(
                        phase = LiveVoicePhase.ERROR,
                        errorText = e.message ?: AppI18n.s("Ошибка доступа к микрофону", "Microphone access error")
                    )
                }
            } finally {
                activeAsrSession?.let { pending ->
                    activeAsrSession = null
                    pending.cancel()
                }
            }
        }
    }

    private fun openLiveAsr(lang: String?, preRoll: List<ByteArray>): AsrStreamSession {
        activeAsrSession?.cancel()
        updateLiveState {
            it.copy(
                phase = LiveVoicePhase.LISTENING,
                userTranscript = "",
                errorText = null
            )
        }
        var createdSession: AsrStreamSession? = null
        val session = voiceRepo.startAsrSession(
            preferredLanguage = lang,
            onPartialText = { partial ->
                if (liveState.active && !liveTurnRunning.get()) {
                    updateLiveState { it.copy(userTranscript = partial) }
                }
            },
            onFailure = { err ->
                if (activeAsrSession === createdSession) activeAsrSession = null
                if (liveState.active && !liveTurnRunning.get()) {
                    updateLiveState {
                        it.copy(
                            errorText = err.message ?: AppI18n.s("Сбой распознавания речи", "Speech recognition error")
                        )
                    }
                }
            }
        )
        createdSession = session
        preRoll.forEach { chunk -> session.sendPcmChunk(chunk) }
        return session
    }

    private fun launchLiveTurnFromAsr(asr: AsrStreamSession) {
        if (!liveTurnRunning.compareAndSet(false, true)) {
            asr.cancel()
            return
        }
        val gen = liveTurnGeneration.incrementAndGet()
        liveTurnJob?.cancel()
        liveTurnJob = viewModelScope.launch {
            val turnEndSpeechAt = android.os.SystemClock.elapsedRealtime()
            updateLiveState { it.copy(phase = LiveVoicePhase.PROCESSING, assistantSubtitle = "", errorText = null, timingSummary = "") }
            try {
                val asrResult = asr.finishAndAwait(timeoutMs = 1_200L)
                val asrMs = android.os.SystemClock.elapsedRealtime() - turnEndSpeechAt
                if (!liveState.active) return@launch
                val text = asrResult.transcript.trim()
                if (text.isEmpty()) {
                    if (asrResult.errorCode != 0 && !asrResult.errorMessage.isNullOrBlank()) {
                        updateLiveState { it.copy(errorText = asrResult.errorMessage) }
                    }
                    return@launch
                }
                updateLiveState { it.copy(userTranscript = text) }
                if (liveReactionsEnabled) {
                    val clip = LiveReactionBank.matchInstantReply(
                        transcript = text,
                        isCached = liveReactionBank::isClipCached,
                        variantIndex = liveReactionVariantIndex
                    )
                    val cachedPcm = clip?.let { liveReactionBank.loadPcm(it.key) }
                    if (clip != null && cachedPcm != null) {
                        liveReactionVariantIndex++
                        stopBackchannelPlayer()
                        messages.add(ChatMessage(text = text, fromUser = true, parentId = session?.currentMessageId))
                        messages.add(ChatMessage(text = clip.text, fromUser = false))
                        val player = StreamingPcmAudioPlayer { level ->
                            if (liveState.active) {
                                updateLiveState { it.copy(speakerLevel = level) }
                            }
                        }
                        activeAudioPlayer = player
                        updateLiveState {
                            it.copy(
                                phase = LiveVoicePhase.SPEAKING,
                                assistantSubtitle = clip.text,
                                timingSummary = AppI18n.s(
                                    "ASR ${asrMs}мс · Кэш 0мс",
                                    "ASR ${asrMs}ms · Cache 0ms"
                                )
                            )
                        }
                        player.start(this)
                        player.enqueue(cachedPcm)
                        player.finishAndAwaitPlayback()
                        return@launch
                    }
                }
                executeLiveConversationTurn(
                    userText = text,
                    asrAudioId = asrResult.audioId,
                    turnStartAt = turnEndSpeechAt,
                    asrMs = asrMs
                )
            } catch (_: CancellationException) {
                // Прервано пользователем.
            } catch (e: Exception) {
                if (liveState.active && liveTurnGeneration.get() == gen) {
                    updateLiveState {
                        it.copy(
                            phase = LiveVoicePhase.ERROR,
                            errorText = e.message ?: AppI18n.s("Ошибка голосового запроса", "Voice request error")
                        )
                    }
                }
            } finally {
                if (liveTurnGeneration.get() == gen) {
                    liveTurnRunning.set(false)
                    activeAudioPlayer?.stopImmediately()
                    activeAudioPlayer = null
                    if (liveState.active && liveState.phase != LiveVoicePhase.ERROR) {
                        updateLiveState {
                            it.copy(
                                phase = if (it.muted) LiveVoicePhase.MUTED else LiveVoicePhase.LISTENING,
                                speakerLevel = 0f
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun executeLiveConversationTurn(
        userText: String,
        asrAudioId: String?,
        turnStartAt: Long,
        asrMs: Long
    ) = coroutineScope {
        tokenLimitProblem()?.let { problem ->
            limitError = problem
            liveState = liveState.copy(errorText = AppI18n.s(problem.detailRu, problem.detailEn))
            return@coroutineScope
        }
        val sessStart = android.os.SystemClock.elapsedRealtime()
        val currentSession = ensureActiveSession()
        val sessionMs = android.os.SystemClock.elapsedRealtime() - sessStart
        val outgoing = buildLiveOutgoingPrompt(userText)

        val userIdx = messages.size
        messages.add(ChatMessage(text = userText, fromUser = true, parentId = currentSession.currentMessageId))
        val assistantIdx = messages.size
        messages.add(ChatMessage(text = "", fromUser = false))

        streaming = true
        activeAssistantIndex = assistantIdx
        activeResponseMessageId = null
        prepareTurnTokenTracking(assistantIndex = assistantIdx, userChars = userText.length)
        startUsageTicker()

        val readyMessageId = CompletableDeferred<Int>()
        val completionDone = CompletableDeferred<Unit>()
        var ttsJob: Job? = null

        val llmStartAt = android.os.SystemClock.elapsedRealtime()
        var readyAt = 0L
        var firstDeltaTextAt = 0L
        var llmDoneAt = 0L

        val sseJob = launch {
            var liveGeneratedChars = 0
            try {
                chatRepo.sendReduced(
                    session = session ?: currentSession,
                    prompt = outgoing,
                    thinkingEnabled = false,
                    searchEnabled = searchEnabled,
                    audioId = asrAudioId
                ) { event, snapshot ->
                    if (event is DeepSeekChatEvent.Ready && event.responseMessageId != null) {
                        if (readyAt == 0L) readyAt = android.os.SystemClock.elapsedRealtime()
                        readyMessageId.complete(event.responseMessageId)
                    }
                    if (event is DeepSeekChatEvent.Delta || event is DeepSeekChatEvent.Finished) {
                        liveGeneratedChars = snapshot.responseText.length + snapshot.thinkingText.length
                    }
                    applyEvent(
                        event = event,
                        snapshot = snapshot,
                        userIndex = userIdx,
                        assistantIndex = assistantIdx
                    )
                    if (liveState.active && assistantIdx in messages.indices) {
                        val textNow = messages[assistantIdx].text
                        if (textNow.isNotBlank()) {
                            if (firstDeltaTextAt == 0L) firstDeltaTextAt = android.os.SystemClock.elapsedRealtime()
                            liveState = liveState.copy(assistantSubtitle = textNow)
                        }
                    }
                }
            } finally {
                llmDoneAt = android.os.SystemClock.elapsedRealtime()
                freezeTurnElapsed()
                streaming = false
                recordRequestUsage(
                    isAgent = false,
                    extraInputChars = (outgoing.length - userText.length).coerceAtLeast(0),
                    generatedChars = liveGeneratedChars
                )
                activeAssistantIndex = null
                activeResponseMessageId = null
                stopUsageTicker()
                updateUsageMetrics()
                indexUiMessages(session?.id, messages)
                loadSessionsPage(append = false)
                completionDone.complete(Unit)
                if (!readyMessageId.isCompleted) readyMessageId.cancel()
            }
        }

        val responseMsgId = runCatching { readyMessageId.await() }.getOrNull()
        val powMs = chatRepo.lastPowElapsedMs
        val readyMs = if (readyAt > 0L) readyAt - llmStartAt else 0L
        // Keep PoW warm for barge-in or the next spoken turn while streaming TTS.
        if (liveState.active) {
            viewModelScope.launch { chatRepo.prewarmProof() }
        }

        if (responseMsgId != null && liveState.active) {
            ttsJob = launch {
                val player = StreamingPcmAudioPlayer { level ->
                    if (liveState.active) {
                        updateLiveState { it.copy(speakerLevel = level) }
                    }
                }
                activeAudioPlayer = player
                player.start(this)
                try {
                    val activeSid = (session ?: currentSession).id
                    val ttsAutoStartAt = android.os.SystemClock.elapsedRealtime()
                    var firstAudioAt = 0L
                    var ttsMode = "auto"

                    var autoOutcome = if (ttsAutoUnsupported) {
                        null
                    } else {
                        runCatching {
                            voiceRepo.streamTts(
                                chatSessionId = activeSid,
                                messageId = responseMsgId,
                                mode = "auto",
                                scope = this,
                                playedChunkSeqProvider = player::playedChunks,
                                onAudioChunk = { chunk ->
                                    if (firstAudioAt == 0L) {
                                        firstAudioAt = android.os.SystemClock.elapsedRealtime()
                                        val firstDeltaMs = if (firstDeltaTextAt > 0L) firstDeltaTextAt - llmStartAt else 0L
                                        val ttsAutoWaitMs = firstAudioAt - ttsAutoStartAt
                                        val totalMs = firstAudioAt - turnStartAt
                                        val summary = "ASR ${asrMs}мс · PoW ${powMs}мс · Ready ${readyMs}мс · TTS(auto) ${ttsAutoWaitMs}мс · Итого ${totalMs}мс"
                                        Log.i(
                                            "LiveTiming",
                                            "mode=$ttsMode sess=${sessionMs}ms asr=${asrMs}ms pow=${powMs}ms ready=${readyMs}ms firstText=${firstDeltaMs}ms ttsFirst=${ttsAutoWaitMs}ms totalToAudio=${totalMs}ms"
                                        )
                                        updateLiveState { it.copy(phase = LiveVoicePhase.SPEAKING, timingSummary = summary) }
                                    } else if (liveState.active && liveState.phase != LiveVoicePhase.SPEAKING) {
                                        updateLiveState { it.copy(phase = LiveVoicePhase.SPEAKING) }
                                    }
                                    player.enqueue(chunk)
                                }
                            )
                        }.onFailure { err ->
                            Log.w("LiveTiming", "TTS mode=auto failed after ${android.os.SystemClock.elapsedRealtime() - ttsAutoStartAt}ms: ${err.message}")
                        }.getOrNull()
                    }

                    val autoFailMs = android.os.SystemClock.elapsedRealtime() - ttsAutoStartAt

                    if ((autoOutcome == null || autoOutcome.receivedBytes == 0L) && liveState.active) {
                        if (!ttsAutoUnsupported) {
                            ttsAutoUnsupported = true
                            Log.w("LiveTiming", "TTS auto returned 0 bytes in ${autoFailMs}ms (code=${autoOutcome?.backendCode}); switching session to manual")
                        }
                        runCatching { completionDone.await() }
                        val waitLlmMs = android.os.SystemClock.elapsedRealtime() - ttsAutoStartAt
                        if (liveState.active && messages.getOrNull(assistantIdx)?.text?.isNotBlank() == true) {
                            ttsMode = "manual"
                            val ttsManualStartAt = android.os.SystemClock.elapsedRealtime()
                            autoOutcome = voiceRepo.streamTts(
                                chatSessionId = activeSid,
                                messageId = responseMsgId,
                                mode = "manual",
                                scope = this,
                                playedChunkSeqProvider = player::playedChunks,
                                onAudioChunk = { chunk ->
                                    if (firstAudioAt == 0L) {
                                        firstAudioAt = android.os.SystemClock.elapsedRealtime()
                                        val firstDeltaMs = if (firstDeltaTextAt > 0L) firstDeltaTextAt - llmStartAt else 0L
                                        val ttsManualWaitMs = firstAudioAt - ttsManualStartAt
                                        val llmFullMs = (if (llmDoneAt > 0L) llmDoneAt else android.os.SystemClock.elapsedRealtime()) - llmStartAt
                                        val totalMs = firstAudioAt - turnStartAt
                                        val summary = "ASR ${asrMs}мс · PoW ${powMs}мс · LLM ${llmFullMs}мс · TTS(manual) ${ttsManualWaitMs}мс · Итого ${totalMs}мс"
                                        Log.i(
                                            "LiveTiming",
                                            "mode=$ttsMode sess=${sessionMs}ms asr=${asrMs}ms pow=${powMs}ms ready=${readyMs}ms firstText=${firstDeltaMs}ms llmFull=${llmFullMs}ms autoWait=${autoFailMs}ms afterLlmWait=${waitLlmMs}ms ttsFirst=${ttsManualWaitMs}ms totalToAudio=${totalMs}ms"
                                        )
                                        updateLiveState { it.copy(phase = LiveVoicePhase.SPEAKING, timingSummary = summary) }
                                    } else if (liveState.active && liveState.phase != LiveVoicePhase.SPEAKING) {
                                        updateLiveState { it.copy(phase = LiveVoicePhase.SPEAKING) }
                                    }
                                    player.enqueue(chunk)
                                }
                            )
                        }
                    }

                    if ((autoOutcome?.receivedBytes ?: 0L) > 0L) {
                        autoOutcome?.let { out ->
                            val chunkInfo = " · ch=${out.firstChunkSizes.joinToString(",")} hex=${out.firstChunkHex}"
                            Log.i("LiveTiming", "TTS bytes=${out.receivedBytes} chunks=${out.receivedChunks} firstSizes=${out.firstChunkSizes} hex=${out.firstChunkHex}")
                            if (liveState.active && liveState.timingSummary.isNotBlank()) {
                                updateLiveState { it.copy(timingSummary = it.timingSummary + chunkInfo) }
                            }
                        }
                        player.finishAndAwaitPlayback()
                    } else {
                        player.stopImmediately()
                    }
                } catch (ce: CancellationException) {
                    player.stopImmediately()
                    throw ce
                } catch (e: Exception) {
                    player.stopImmediately()
                    if (liveState.active) {
                        updateLiveState { it.copy(errorText = e.message ?: "Ошибка озвучки DeepSeek TTS") }
                    }
                } finally {
                    if (activeAudioPlayer === player) activeAudioPlayer = null
                    viewModelScope.launch { chatRepo.prewarmProof() }
                }
            }
        }

        sseJob.join()
        ttsJob?.join()
    }

    private fun interruptLiveTurnInternal(resumeListening: Boolean) {
        val activeSession = session
        val msgId = activeResponseMessageId
        liveTurnGeneration.incrementAndGet()
        stopBackchannelPlayer()
        activeAudioPlayer?.stopImmediately()
        activeAudioPlayer = null
        liveTurnJob?.cancel()
        liveTurnJob = null
        liveTurnRunning.set(false)
        streaming = false
        activeAssistantIndex = null
        activeResponseMessageId = null
        stopUsageTicker()
        if (activeSession != null && msgId != null) {
            viewModelScope.launch {
                runCatching { chatRepo.stopStream(activeSession.id, msgId) }
            }
        }
        if (resumeListening && liveState.active) {
            liveState = liveState.copy(
                phase = if (liveState.muted) LiveVoicePhase.MUTED else LiveVoicePhase.LISTENING,
                speakerLevel = 0f,
                userTranscript = "",
                errorText = null
            )
        }
    }

    private fun buildLiveOutgoingPrompt(userText: String): String {
        val parts = mutableListOf<String>()
        val reasoningBlock = consumeReasoningDirective(enabled = false)
        if (reasoningBlock.isNotEmpty()) parts += reasoningBlock
        if (!contextHeaderSent) {
            contextHeaderSent = true
            TokenEconomy.clampPromptText(userMemory, TokenEconomy.MAX_USER_MEMORY_CHARS)
                .takeIf { it.isNotEmpty() }?.let { mem ->
                    parts += "[ДОЛГОВРЕМЕННАЯ ПАМЯТЬ О ПОЛЬЗОВАТЕЛЕ]\n$mem"
                }
            responseLanguage.trim().takeIf { it.isNotEmpty() }?.let { lang ->
                parts += "[НАСТРОЙКИ ОТВЕТА]\nОтвечай строго на языке: $lang"
            }
        }
        if (!liveDirectiveSent) {
            liveDirectiveSent = true
            parts += "[ГОЛОСОВОЙ LIVE-РЕЖИМ]\nПользователь говорит голосом в реальном времени. " +
                "Отвечай живо и кратко (1–3 предложения), без markdown-таблиц, списков и длинного кода."
        }
        return if (parts.isEmpty()) userText else "${parts.joinToString("\n\n")}\n\n[Речь пользователя]\n$userText"
    }

    override fun onCleared() {
        super.onCleared()
        cancelLiveReactionsPreparation()
        cleanupTemporarySession(useBackgroundScope = true)
        stopMessageSpeech()
        stopLiveMode()
    }

    companion object {
        private const val DEFAULT_CONTEXT_WINDOW_TOKENS = 128_000f
        private const val DEFAULT_CHARS_PER_TOKEN = 3.0f
        private const val MAX_AGENT_STEPS = 48
        private const val MAX_SYNC_PAGES = 10
        private const val MAX_SYNC_SESSIONS = 250
        private const val SESSION_PREFETCH_TTL_MS = 10 * 60 * 1000L

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ChatViewModel(container) as T
            }
    }
}
