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
import com.example.deepseekclient.data.ChatBlockType
import com.example.deepseekclient.data.ChatLimitError
import com.example.deepseekclient.data.ChatMessageSearchMatch
import com.example.deepseekclient.data.ChatSession
import com.example.deepseekclient.data.ChatStreamBlock
import com.example.deepseekclient.data.DeepSeekAccountState
import com.example.deepseekclient.data.DeepSeekBizException
import com.example.deepseekclient.data.DeepSeekChatEvent
import com.example.deepseekclient.data.DeepSeekChatSnapshot
import com.example.deepseekclient.data.DeepSeekToolParser
import com.example.deepseekclient.data.DeepSeekVoiceProtocol
import com.example.deepseekclient.data.HttpStatusException
import com.example.deepseekclient.data.IndexedMessageSnippet
import com.example.deepseekclient.data.LiveMicrophoneCapture
import com.example.deepseekclient.data.LiveVadDetector
import com.example.deepseekclient.data.MemoryFact
import com.example.deepseekclient.data.MemoryWorkspaceSnapshot
import com.example.deepseekclient.data.QuoteSupport
import com.example.deepseekclient.data.ReasoningLevels
import com.example.deepseekclient.data.ServerChatStatus
import com.example.deepseekclient.data.ServerLimitErrorKind
import com.example.deepseekclient.data.ServerLimitErrorParser
import com.example.deepseekclient.data.StreamingPcmAudioPlayer
import com.example.deepseekclient.data.TokenEconomy
import com.example.deepseekclient.data.TokenStatsSnapshot
import com.example.deepseekclient.data.TokenUsageStats
import com.example.deepseekclient.data.Workspace
import com.example.deepseekclient.data.connectors.ConnectorImportSupport
import com.example.deepseekclient.data.connectors.ConnectorManifest
import com.example.deepseekclient.data.connectors.PendingConnectorImport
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
    val alpinePath: String? = null
)

@Immutable
data class MessageAttachmentPreview(
    val isImage: Boolean,
    val preview: ImageBitmap? = null
)

class ChatViewModel(private val container: AppContainer) : ViewModel() {
    private val appContext: Application = container.app
    private val authRepo = container.authRepo
    private val chatRepo = container.chatRepo
    private val fileUploadRepo = container.fileUploadRepo
    private val alpineRuntime = container.alpineRuntime
    private val toolExecutor = container.toolExecutor
    private val connectorRepo = container.connectorRepo
    private val connectorSecrets = container.connectorSecrets
    private val connectorRuntime = container.connectorRuntime
    private val memoryStore = container.memoryWorkspaceStore
    private val searchIndex = container.chatSearchIndex
    private val tokenStatsStore = container.tokenStatsStore
    private val voiceRepo = container.voiceRepo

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

    var account by mutableStateOf<DeepSeekAccountState?>(authRepo.currentSession())
        private set
    var isDarkTheme by mutableStateOf(container.uiPrefs.isDarkTheme())
        private set
    var uiScale by mutableFloatStateOf(container.uiPrefs.uiScale())
        private set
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
    var tokenStats by mutableStateOf(tokenStatsStore.snapshot())
        private set
    var agentDirectiveSent by mutableStateOf(false)
        private set
    private var connectorsDirectiveSent = false
    private var contextHeaderSent = false
    private var lastSentReasoningLevel = -1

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
    var speakingMessageId by mutableStateOf<Int?>(null)
        private set

    private var activeJob: Job? = null
    private var speakJob: Job? = null
    private var liveMicJob: Job? = null
    private var liveTurnJob: Job? = null
    private var activeAsrSession: AsrStreamSession? = null
    private var activeAudioPlayer: StreamingPcmAudioPlayer? = null
    private var liveDirectiveSent = false
    private val liveTurnRunning = AtomicBoolean(false)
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
        viewModelScope.launch {
            runCatching { container.hifClient.refreshIfExpired() }
        }
        viewModelScope.launch {
            container.shumeiStore.initializeOfficialSdk()
        }
        viewModelScope.launch {
            if (account?.authenticated != true && authRepo.resumePendingSessionIfNeeded()) {
                account = authRepo.currentSession()
            }
            if (account?.authenticated == true && !sessionsLoadedOnce) {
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

    private fun consumeReasoningDirective(): String {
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

    private fun handleChatException(e: Exception, fallbackMessage: String) {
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

    fun attachUris(uris: List<Uri>) {
        uris.forEach { uri ->
            val localId = UUID.randomUUID().toString()
            viewModelScope.launch {
                val (name, mime) = runCatching { fileUploadRepo.resolveLocalFileInfo(uri) }
                    .getOrDefault("файл" to "application/octet-stream")
                val isImg = mime.startsWith("image/")
                val thumb = if (isImg) decodeUriThumbnail(uri) else null
                val staged = stageAttachmentForAgent(name) { target ->
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output, 32 * 1024) }
                    } ?: throw IllegalStateException(AppI18n.s("Не удалось открыть $name", "Failed to open $name"))
                }
                attachments += ChatAttachment(
                    localId = localId,
                    name = name,
                    isImage = isImg,
                    statusText = AppI18n.s("Загрузка…", "Uploading…"),
                    uploading = true,
                    preview = thumb,
                    alpinePath = staged?.alpinePath
                )
                runCatching {
                    fileUploadRepo.uploadFromUri(uri, thinkingEnabled = thinkingEnabled) { stage ->
                        updateAttachment(localId) { it.copy(statusText = stage) }
                    }
                }.onSuccess { dto ->
                    updateAttachment(localId) {
                        it.copy(
                            name = dto.fileName.ifBlank { it.name },
                            isImage = dto.isImage || it.isImage,
                            statusText = AppI18n.s("Готово", "Ready"),
                            serverId = dto.id,
                            uploading = false,
                            error = null
                        )
                    }
                }.onFailure { e ->
                    updateAttachment(localId) {
                        it.copy(
                            statusText = AppI18n.s("Ошибка", "Error"),
                            uploading = false,
                            error = e.message ?: AppI18n.s("Ошибка загрузки", "Upload error")
                        )
                    }
                    errorText = e.message ?: AppI18n.s("Не удалось загрузить $name", "Failed to upload $name")
                }
            }
        }
    }

    fun attachHostFiles(files: List<File>, isPhotoMode: Boolean) {
        files.forEach { file ->
            val localId = UUID.randomUUID().toString()
            val mime = guessMimeForFile(file, isPhotoMode)
            val isImg = mime.startsWith("image/")
            attachments += ChatAttachment(
                localId = localId,
                name = file.name,
                isImage = isImg,
                statusText = AppI18n.s("Загрузка…", "Uploading…"),
                uploading = true
            )
            viewModelScope.launch {
                if (isImg) {
                    val thumb = decodeFileThumbnail(file)
                    if (thumb != null) updateAttachment(localId) { it.copy(preview = thumb) }
                }
                val staged = stageAttachmentForAgent(file.name) { target ->
                    file.copyTo(target, overwrite = true)
                }
                if (staged != null) {
                    updateAttachment(localId) { it.copy(alpinePath = staged.alpinePath) }
                }
                runCatching {
                    fileUploadRepo.uploadHostFile(file, mime, thinkingEnabled = thinkingEnabled) { stage ->
                        updateAttachment(localId) { it.copy(statusText = stage) }
                    }
                }.onSuccess { dto ->
                    updateAttachment(localId) {
                        it.copy(
                            name = dto.fileName.ifBlank { it.name },
                            isImage = dto.isImage || it.isImage,
                            statusText = AppI18n.s("Готово", "Ready"),
                            serverId = dto.id,
                            uploading = false,
                            error = null
                        )
                    }
                }.onFailure { e ->
                    updateAttachment(localId) {
                        it.copy(
                            statusText = AppI18n.s("Ошибка", "Error"),
                            uploading = false,
                            error = e.message ?: AppI18n.s("Ошибка загрузки", "Upload error")
                        )
                    }
                    errorText = e.message ?: AppI18n.s("Не удалось загрузить ${file.name}", "Failed to upload ${file.name}")
                }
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
                updateAttachment(localId) { it.copy(alpinePath = staged.alpinePath) }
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
        cleanupTemporarySession()
        temporaryChatMode = false
        quotedText = null
        stopLiveMode()
        activeJob?.cancel()
        stopUsageTicker()
        clearPrefetchedSession()
        viewModelScope.launch {
            runCatching { authRepo.logout() }
            messages.clear()
            sessionList.clear()
            session = null
            sessionsLoadedOnce = false
            account = null
        }
    }

    fun hasAllFilesPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    fun toggleAgentMode() {
        val next = !agentEnabled
        agentEnabled = next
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
        if (account?.authenticated != true) return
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
            } catch (e: Exception) {
                sessionsError = e.message ?: AppI18n.s("Не удалось получить список диалогов", "Failed to load chat list")
            } finally {
                loadingSessions = false
            }
        }
    }

    fun deleteSession(item: ChatSession) {
        viewModelScope.launch {
            runCatching {
                if (chatRepo.deleteSession(item.id)) {
                    sessionList.removeAll { it.id == item.id }
                    searchIndex.removeSession(item.id)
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
        clearPrefetchedSession()
        viewModelScope.launch {
            runCatching {
                if (chatRepo.deleteAllSessions()) {
                    sessionList.clear()
                    searchIndex.clearAll()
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
        contextHeaderSent = false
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
                                    val loaded = chatRepo.fetchHistory(target.id)
                                    val mapped = ChatHistoryMapper.toUiMessages(loaded.messages)
                                    indexUiMessages(target.id, mapped)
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
        if (activeSearchQuery.length >= 2) {
            searchMatches = searchIndex.search(activeSearchQuery)
        }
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
        contextHeaderSent = true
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
            try {
                val loaded = chatRepo.fetchHistory(id)
                session = loaded.session
                val uiMessages = ChatHistoryMapper.toUiMessages(loaded.messages) { connectorRepo.iconSvgForTool(it) }
                messages.clear()
                messages.addAll(uiMessages)
                indexUiMessages(loaded.session.id, uiMessages)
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
                updateUsageMetrics()
            } catch (e: Exception) {
                errorText = e.message ?: "Не удалось загрузить историю"
            }
        }
    }

    fun sendPrompt() {
        val readyAttachments = attachments.filter { it.serverId != null }
        val readyIds = readyAttachments.mapNotNull { it.serverId }
        val uploadingAny = attachments.any { it.uploading }
        if (streaming || uploadingAny) return
        val typedText = prompt.trim()
        if (typedText.isBlank() && readyIds.isEmpty()) return
        tokenLimitProblem()?.let { problem ->
            refreshTokenStats()
            limitError = problem
            errorText = null
            return
        }
        limitError = null

        val previews = readyAttachments.map {
            MessageAttachmentPreview(isImage = it.isImage, preview = it.preview)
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

        val hasActiveConnectors = enabledConnectorIds.isNotEmpty() && connectorToolNames.isNotEmpty()
        val effectiveAutoMemory = autoMemoryEnabled && !temporaryChatMode
        val hasWorkspace = activeWorkspace() != null && !temporaryChatMode
        if (!agentEnabled && !hasActiveConnectors && !effectiveAutoMemory && !hasWorkspace) {
            val assistantIdx = messages.size
            messages.add(ChatMessage(text = "", fromUser = false))
            val outgoingPrompt = buildStandardOutgoingPrompt(effectivePrompt)
            launchStream(userIdx, assistantIdx) { onEvent ->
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
            withShellAgent = agentEnabled
        )
    }

    private fun buildAttachmentsNote(attachments: List<ChatAttachment>): String {
        val staged = attachments.filter { !it.alpinePath.isNullOrBlank() }
        if (staged.isEmpty()) return ""
        return buildString {
            appendLine("[ПРИКРЕПЛЁННЫЕ ФАЙЛЫ]")
            staged.forEach { attachment ->
                appendLine("- ${attachment.alpinePath} (${if (attachment.isImage) "изображение" else "файл"})")
            }
            append("Файлы уже в Alpine (/app_files/...): доступны через shell; изображения можно открыть, скопировать или закодировать в base64.")
        }
    }

    private fun buildStandardOutgoingPrompt(userText: String): String {
        val reasoningBlock = consumeReasoningDirective()
        if (contextHeaderSent) {
            return if (reasoningBlock.isEmpty()) {
                userText
            } else {
                "$reasoningBlock\n\n[Запрос пользователя]\n$userText"
            }
        }
        contextHeaderSent = true
        val parts = mutableListOf<String>()
        if (reasoningBlock.isNotEmpty()) parts += reasoningBlock
        val mem = if (temporaryChatMode) {
            ""
        } else {
            TokenEconomy.clampPromptText(userMemory, TokenEconomy.MAX_USER_MEMORY_CHARS)
        }
        if (mem.isNotEmpty()) {
            parts += "[ДОЛГОВРЕМЕННАЯ ПАМЯТЬ О ПОЛЬЗОВАТЕЛЕ]\n$mem"
        }
        val lang = responseLanguage.trim()
        if (lang.isNotEmpty()) {
            parts += "[НАСТРОЙКИ ОТВЕТА]\nОтвечай строго на языке: $lang"
        }
        if (conciseAnswers) {
            parts += "[СТИЛЬ ОТВЕТА]\nОтвечай кратко и по делу: без вступлений, повторов и лишних примеров."
        }
        return if (parts.isEmpty()) userText else "${parts.joinToString("\n\n")}\n\n[Запрос пользователя]\n$userText"
    }

    private fun launchAgentLoop(
        initialUserText: String,
        refFileIds: List<String>,
        firstUserIdx: Int,
        attachments: List<ChatAttachment> = emptyList(),
        withShellAgent: Boolean = true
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
                val attachmentsNote = if (withShellAgent) buildAttachmentsNote(attachments) else ""
                val reasoningBlock = consumeReasoningDirective()
                var outgoing = buildString {
                    var appendedMarker = false
                    if (reasoningBlock.isNotEmpty()) {
                        append(reasoningBlock)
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
                    if (reasoningBlock.isNotEmpty() && !appendedMarker) {
                        append("[Запрос пользователя]\n")
                    }
                    if (attachmentsNote.isNotBlank()) {
                        append(attachmentsNote)
                        append("\n\n")
                    }
                    append(initialUserText)
                }
                val baseTools = if (withShellAgent) {
                    DeepSeekToolParser.ALLOWED_TOOLS + connectorToolNames
                } else {
                    connectorToolNames
                }
                val allowedTools = if (effectiveAutoMemory) {
                    baseTools + DeepSeekToolParser.MEMORY_TOOLS
                } else {
                    baseTools
                }

                val maxToolOutputChars = if (tokenEconomyEnabled) {
                    TokenEconomy.ECONOMY_MAX_TOOL_OUTPUT_CHARS
                } else {
                    null
                }
                val sentOutputs = HashSet<String>()
                var sawExternalConnectorOutput = false
                var currentAssistantIdx = -1
                var hallucinationRetries = 0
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

                    try {
                        sendReducedWithRecovery(
                            initialSession = session ?: currentSession,
                            prompt = outgoing,
                            refFileIds = if (step == 0) refFileIds else emptyList(),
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
                        break
                    }

                    val outputs = mutableListOf<String>()
                    val eventsList = messages[assistantIdx].toolEvents.toMutableList()

                    for (call in parsedCalls) {
                        val title = toolExecutor.describeTool(call.tool, call.args)
                        val iconSvg = connectorRepo.iconSvgForTool(call.tool)
                        val isExternalConnector = toolExecutor.isConnectorTool(call.tool)
                        val isMutating = toolExecutor.isMutatingTool(call.tool)
                        val mustPromptAfterUntrusted = sawExternalConnectorOutput && isMutating
                        if (isMutating && (!agentAutoApprove || mustPromptAfterUntrusted)) {
                            val deferred = CompletableDeferred<ToolApprovalDecision>()
                            pendingApproval = PendingToolApproval(
                                tool = call.tool,
                                title = title,
                                detail = toolExecutor.formatApprovalDetail(call.tool, call.args),
                                response = deferred,
                                allowAlways = !sawExternalConnectorOutput,
                                warningText = if (mustPromptAfterUntrusted) {
                                    "После чтения внешних данных коннектора автоодобрение отключено."
                                } else {
                                    null
                                }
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
                            maxOutputChars = maxToolOutputChars
                        )
                        if (result.savedChars > 0) {
                            recordSavedChars(result.savedChars)
                        }
                        if (call.tool in DeepSeekToolParser.MEMORY_TOOLS) {
                            syncMemorySnapshot(memoryStore.snapshot())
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
                        "[TOOL OUTPUT]\n${outputs.joinToString("\n\n")}"
                    }
                }
            } catch (_: CancellationException) {
                val idx = activeAssistantIndex
                if (idx != null && messages.getOrNull(idx)?.messageId != null) {
                    interruptedAssistantIndex = idx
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

    fun currentStreamStageLabel(): String {
        if (!streaming) return ""
        if (streamStageOverride.isNotBlank()) return streamStageOverride
        val active = activeAssistantIndex?.let { messages.getOrNull(it) }
        return when {
            active != null && active.text.isNotEmpty() -> AppI18n.s("Пишет…", "Writing…")
            active != null && active.searchSummary.isNotEmpty() -> AppI18n.s("Ищет…", "Searching…")
            active != null && active.thinking.isNotEmpty() -> AppI18n.s("Думает…", "Thinking…")
            searchEnabled -> AppI18n.s("Поиск…", "Searching…")
            thinkingEnabled -> AppI18n.s("Анализ…", "Thinking…")
            else -> AppI18n.s("Обработка...", "Thinking...")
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

    private fun launchStream(
        userIndex: Int?,
        assistantIndex: Int,
        baseText: String = "",
        stripMarkup: Boolean = agentEnabled,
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
            try {
                block { event, snapshot ->
                    receivedAnyEvent = true
                    applyEvent(event, snapshot, userIndex, assistantIndex, baseText, stripAgentMarkup = stripMarkup)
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
                val stepText = if (baseText.isBlank()) visible else baseText + visible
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
                    nextCitations != current.citations
                ) {
                    messages[assistantIndex] = current.copy(
                        text = nextText,
                        thinking = nextThinking,
                        searchSummary = nextSearch,
                        blocks = nextBlocks,
                        status = nextStatus,
                        citations = nextCitations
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
                    refreshServerStatus(force = true)
                } else {
                    errorText = event.content
                }
            }
            is DeepSeekChatEvent.Finished -> {
                freezeTurnElapsed()
                val activeMsg = messages.getOrNull(assistantIndex)
                if (activeMsg != null) {
                    val finalText = if (baseText.isBlank()) {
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
                    if (finalText != activeMsg.text || finalBlocks != activeMsg.blocks) {
                        messages[assistantIndex] = activeMsg.copy(
                            text = finalText,
                            blocks = finalBlocks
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

    private fun mightContainAgentMarkup(text: String): Boolean =
        text.contains("```") || text.contains('<') || text.endsWith('`')

    private fun filterStreamBlocks(
        blocks: List<ChatStreamBlock>,
        stripAgentMarkup: Boolean,
        isStreaming: Boolean
    ): List<ChatStreamBlock> = blocks.mapNotNull { block ->
        if (block.type == ChatBlockType.RESPONSE) {
            val cleaned = if (stripAgentMarkup && (!isStreaming || mightContainAgentMarkup(block.text))) {
                DeepSeekToolParser.stripMarkup(block.text, isStreaming = isStreaming)
            } else {
                block.text
            }
            if (cleaned.isBlank()) null else block.copy(text = cleaned)
        } else {
            block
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
        liveState = LiveVoiceUiState(active = true, phase = LiveVoicePhase.LISTENING)
        viewModelScope.launch {
            runCatching { ensureActiveSession() }
            chatRepo.prewarmProof()
        }
        startLiveMicLoop()
    }

    fun stopLiveMode() {
        liveMicJob?.cancel()
        liveMicJob = null
        interruptLiveTurnInternal(resumeListening = false)
        activeAsrSession?.cancel()
        activeAsrSession = null
        liveState = LiveVoiceUiState(active = false)
    }

    fun toggleLiveMute() {
        val nextMuted = !liveState.muted
        if (nextMuted) {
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
        interruptLiveTurnInternal(resumeListening = true)
    }

    private fun startLiveMicLoop() {
        liveMicJob?.cancel()
        val capture = LiveMicrophoneCapture()
        val vad = LiveVadDetector()
        val lang = DeepSeekVoiceProtocol.mapPreferredAsrLanguage(responseLanguage)

        liveMicJob = viewModelScope.launch {
            try {
                capture.streamFrames { pcm, rms ->
                    if (!liveState.active) return@streamFrames
                    if (liveState.muted) {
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

                    liveState = liveState.copy(micLevel = rms)
                    val assistantBusy = liveTurnRunning.get()
                    val event = vad.feed(pcm, rms, assistantSpeaking = assistantBusy)

                    if (assistantBusy) {
                        if (event == LiveVadDetector.Event.BARGE_IN && liveState.phase == LiveVoicePhase.SPEAKING) {
                            interruptLiveTurnInternal(resumeListening = true)
                            val asr = openLiveAsr(lang, vad.takePreRoll())
                            asr.sendPcmChunk(pcm)
                            activeAsrSession = asr
                        }
                        return@streamFrames
                    }

                    when (event) {
                        LiveVadDetector.Event.SPEECH_STARTED -> {
                            viewModelScope.launch { chatRepo.prewarmProof() }
                            val asr = openLiveAsr(lang, vad.takePreRoll())
                            asr.sendPcmChunk(pcm)
                            activeAsrSession = asr
                        }
                        LiveVadDetector.Event.SPEECH_END -> {
                            activeAsrSession?.let { finishedAsr ->
                                activeAsrSession = null
                                launchLiveTurnFromAsr(finishedAsr)
                            }
                        }
                        LiveVadDetector.Event.SPEECH_ABORTED -> {
                            activeAsrSession?.let { abortedAsr ->
                                activeAsrSession = null
                                abortedAsr.cancel()
                            }
                            if (!liveTurnRunning.get() && liveState.userTranscript.isNotEmpty()) {
                                liveState = liveState.copy(userTranscript = "")
                            }
                        }
                        LiveVadDetector.Event.NONE, LiveVadDetector.Event.BARGE_IN -> {
                            activeAsrSession?.sendPcmChunk(pcm)
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Штатное завершение.
            } catch (e: Exception) {
                liveState = liveState.copy(
                    phase = LiveVoicePhase.ERROR,
                    errorText = e.message ?: AppI18n.s("Ошибка доступа к микрофону", "Microphone access error")
                )
            }
        }
    }

    private fun openLiveAsr(lang: String?, preRoll: List<ByteArray>): AsrStreamSession {
        activeAsrSession?.cancel()
        liveState = liveState.copy(
            phase = LiveVoicePhase.LISTENING,
            userTranscript = "",
            errorText = null
        )
        val session = voiceRepo.startAsrSession(
            preferredLanguage = lang,
            onPartialText = { partial ->
                if (liveState.active && !liveTurnRunning.get()) {
                    liveState = liveState.copy(userTranscript = partial)
                }
            },
            onFailure = { err ->
                if (liveState.active && !liveTurnRunning.get()) {
                    liveState = liveState.copy(
                        errorText = err.message ?: AppI18n.s("Сбой распознавания речи", "Speech recognition error")
                    )
                }
            }
        )
        preRoll.forEach { chunk -> session.sendPcmChunk(chunk) }
        return session
    }

    private fun launchLiveTurnFromAsr(asr: AsrStreamSession) {
        if (!liveTurnRunning.compareAndSet(false, true)) {
            asr.cancel()
            return
        }
        liveTurnJob?.cancel()
        liveTurnJob = viewModelScope.launch {
            val turnEndSpeechAt = android.os.SystemClock.elapsedRealtime()
            liveState = liveState.copy(phase = LiveVoicePhase.PROCESSING, assistantSubtitle = "", errorText = null, timingSummary = "")
            try {
                val asrResult = asr.finishAndAwait(timeoutMs = 3_500L)
                val asrMs = android.os.SystemClock.elapsedRealtime() - turnEndSpeechAt
                if (!liveState.active) return@launch
                val text = asrResult.transcript.trim()
                if (text.isEmpty()) {
                    if (asrResult.errorCode != 0 && !asrResult.errorMessage.isNullOrBlank()) {
                        liveState = liveState.copy(errorText = asrResult.errorMessage)
                    }
                    return@launch
                }
                liveState = liveState.copy(userTranscript = text)
                executeLiveConversationTurn(
                    userText = text,
                    asrAudioId = asrResult.audioId,
                    turnStartAt = turnEndSpeechAt,
                    asrMs = asrMs
                )
            } catch (_: CancellationException) {
                // Прервано пользователем.
            } catch (e: Exception) {
                if (liveState.active) {
                    liveState = liveState.copy(
                        phase = LiveVoicePhase.ERROR,
                        errorText = e.message ?: AppI18n.s("Ошибка голосового запроса", "Voice request error")
                    )
                }
            } finally {
                liveTurnRunning.set(false)
                activeAudioPlayer?.stopImmediately()
                activeAudioPlayer = null
                if (liveState.active && liveState.phase != LiveVoicePhase.ERROR) {
                    liveState = liveState.copy(
                        phase = if (liveState.muted) LiveVoicePhase.MUTED else LiveVoicePhase.LISTENING,
                        speakerLevel = 0f
                    )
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

        if (responseMsgId != null && liveState.active) {
            ttsJob = launch {
                val player = StreamingPcmAudioPlayer { level ->
                    if (liveState.active) {
                        liveState = liveState.copy(speakerLevel = level)
                    }
                }
                activeAudioPlayer = player
                player.start(this)
                try {
                    val activeSid = (session ?: currentSession).id
                    val ttsAutoStartAt = android.os.SystemClock.elapsedRealtime()
                    var firstAudioAt = 0L
                    var ttsMode = "auto"

                    var autoOutcome = runCatching {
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
                                    liveState = liveState.copy(phase = LiveVoicePhase.SPEAKING, timingSummary = summary)
                                } else if (liveState.active && liveState.phase != LiveVoicePhase.SPEAKING) {
                                    liveState = liveState.copy(phase = LiveVoicePhase.SPEAKING)
                                }
                                player.enqueue(chunk)
                            }
                        )
                    }.onFailure { err ->
                        Log.w("LiveTiming", "TTS mode=auto failed after ${android.os.SystemClock.elapsedRealtime() - ttsAutoStartAt}ms: ${err.message}")
                    }.getOrNull()

                    val autoFailMs = android.os.SystemClock.elapsedRealtime() - ttsAutoStartAt

                    if ((autoOutcome == null || autoOutcome.receivedBytes == 0L) && liveState.active) {
                        Log.w("LiveTiming", "TTS auto returned 0 bytes in ${autoFailMs}ms (code=${autoOutcome?.backendCode}), falling back to manual after LLM")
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
                                        liveState = liveState.copy(phase = LiveVoicePhase.SPEAKING, timingSummary = summary)
                                    } else if (liveState.active && liveState.phase != LiveVoicePhase.SPEAKING) {
                                        liveState = liveState.copy(phase = LiveVoicePhase.SPEAKING)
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
                                liveState = liveState.copy(timingSummary = liveState.timingSummary + chunkInfo)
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
                        liveState = liveState.copy(errorText = e.message ?: "Ошибка озвучки DeepSeek TTS")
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
        val reasoningBlock = consumeReasoningDirective()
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
        cleanupTemporarySession(useBackgroundScope = true)
        stopMessageSpeech()
        stopLiveMode()
    }

    companion object {
        private const val DEFAULT_CONTEXT_WINDOW_TOKENS = 128_000f
        private const val DEFAULT_CHARS_PER_TOKEN = 3.0f
        private const val MAX_AGENT_STEPS = 48
        private const val SESSION_PREFETCH_TTL_MS = 10 * 60 * 1000L

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ChatViewModel(container) as T
            }
    }
}
