package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ChatTurn
import com.example.ai.GeminiChatService
import com.example.ai.ensureFirebaseInitialized
import com.example.data.AccentPalette
import com.example.data.AiModelChoice
import com.example.data.CornerStyle
import com.example.data.DeviceVitals
import com.example.data.DeviceVitalsReader
import com.example.data.FontScaleOption
import com.example.data.ModuleCatalog
import com.example.data.PreferencesRepository
import com.example.data.ThemeMode
import com.example.data.UserPreferences
import android.net.Uri
import com.example.server.FtpLogEntry
import com.example.server.FtpStorageHelper
import com.example.server.LocalFtpFileItem
import com.example.server.LocalFtpServer
import com.example.server.LocalWebServer
import com.example.server.NetworkToolResult
import com.example.server.NetworkTools
import com.example.server.RemoteFtpEntry
import com.example.server.ServerAccessLog
import com.example.server.SimpleFtpClient
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val TAG = "VenuServerViewModel"

data class ServerRuntimeState(
    val isRunning: Boolean = false,
    val activePort: Int = 8800,
    val errorMessage: String? = null,
    val requestsServed: Long = 0L,
    val uptimeMillis: Long = 0L,
    val accessLogs: List<ServerAccessLog> = emptyList()
)

sealed interface ChatStatus {
    data object Idle : ChatStatus
    data object Thinking : ChatStatus
    data class Streaming(val modelId: String) : ChatStatus
    data class Error(val message: String, val failedPrompt: String) : ChatStatus
}

data class ChatUiState(
    val messages: List<ChatTurn> = emptyList(),
    val status: ChatStatus = ChatStatus.Idle
)

data class ToolsUiState(
    val isRunning: Boolean = false,
    val activeTool: String? = null,
    val results: List<NetworkToolResult> = emptyList()
)

data class FtpRuntimeState(
    val isRunning: Boolean = false,
    val activePort: Int = 2121,
    val errorMessage: String? = null,
    val activeClients: Int = 0,
    val bytesUploaded: Long = 0L,
    val bytesDownloaded: Long = 0L,
    val filesTransferred: Long = 0L,
    val uptimeMillis: Long = 0L,
    val currentDir: String = "/",
    val files: List<LocalFtpFileItem> = emptyList(),
    val totalFileCount: Int = 0,
    val totalStorageBytes: Long = 0L,
    val rootDisplayPath: String = "VenuFTP",
    val logs: List<FtpLogEntry> = emptyList(),
    val statusNotice: String? = null
)

data class FtpClientUiState(
    val isBusy: Boolean = false,
    val connectedHost: String = "",
    val connectedPort: Int = 2121,
    val remotePath: String = "/",
    val entries: List<RemoteFtpEntry> = emptyList(),
    val statusMessage: String? = null,
    val isError: Boolean = false
)

class VenuServerViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application.applicationContext)
    private val geminiService = GeminiChatService()

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UserPreferences()
        )

    private val _vitals = MutableStateFlow(DeviceVitalsReader.read(application.applicationContext))
    val vitals: StateFlow<DeviceVitals> = _vitals.asStateFlow()

    private val _ramHistory = MutableStateFlow(listOf(_vitals.value.ramUsageFraction))
    val ramHistory: StateFlow<List<Float>> = _ramHistory.asStateFlow()

    private val _tempHistory = MutableStateFlow(
        listOf(_vitals.value.batteryTempC.takeIf { it > 0f } ?: 30f)
    )
    val tempHistory: StateFlow<List<Float>> = _tempHistory.asStateFlow()

    private val _serverState = MutableStateFlow(ServerRuntimeState())
    val serverState: StateFlow<ServerRuntimeState> = _serverState.asStateFlow()

    private val _chatState = MutableStateFlow(
        ChatUiState(
            messages = listOf(
                ChatTurn(
                    id = "welcome",
                    isUser = false,
                    text = "Hey **venu**! I'm your **Venu Server AI** powered by **Gemini 3.5 Flash-Lite**. Ask me to check your phone's server health, pick self-hosted modules for your RAM, write Caddyfiles or SSH configs, or help with any tech question.",
                    timestampLabel = nowLabel(),
                    modelTag = GeminiChatService.MODEL_FLASH_LITE
                )
            )
        )
    )
    val chatState: StateFlow<ChatUiState> = _chatState.asStateFlow()

    private val _toolsState = MutableStateFlow(ToolsUiState())
    val toolsState: StateFlow<ToolsUiState> = _toolsState.asStateFlow()

    private val ftpRootDir: File = FtpStorageHelper.getRootDir(application.applicationContext)

    private val _ftpState = MutableStateFlow(
        FtpRuntimeState(rootDisplayPath = ftpRootDir.absolutePath)
    )
    val ftpState: StateFlow<FtpRuntimeState> = _ftpState.asStateFlow()

    private val _ftpClientState = MutableStateFlow(FtpClientUiState())
    val ftpClientState: StateFlow<FtpClientUiState> = _ftpClientState.asStateFlow()

    private var activeChatJob: Job? = null

    private val ftpServer = LocalFtpServer(
        rootDir = ftpRootDir,
        lanIpProvider = { _vitals.value.lanIpAddress },
        prefsProvider = { preferences.value },
        onLog = { entry ->
            _ftpState.update { state ->
                state.copy(logs = (listOf(entry) + state.logs).take(60))
            }
        },
        onMetricsChanged = { metrics ->
            _ftpState.update { state ->
                state.copy(
                    activeClients = metrics.activeClients,
                    bytesUploaded = metrics.bytesUploaded,
                    bytesDownloaded = metrics.bytesDownloaded,
                    filesTransferred = metrics.filesTransferred
                )
            }
        },
        onFilesChanged = {
            refreshFtpFiles()
        },
        onStateChanged = { running, port, error ->
            _ftpState.update { state ->
                state.copy(
                    isRunning = running,
                    activePort = port,
                    errorMessage = error,
                    uptimeMillis = if (running) ftpUptimeSafe() else 0L
                )
            }
        }
    )

    private val webServer = LocalWebServer(
        vitalsProvider = { _vitals.value },
        prefsProvider = { preferences.value },
        ftpStatusProvider = {
            val f = _ftpState.value
            Triple(f.isRunning, if (f.isRunning) f.activePort else preferences.value.ftpPort, f.totalFileCount)
        },
        onAccessLog = { log ->
            _serverState.update { state ->
                state.copy(
                    accessLogs = (listOf(log) + state.accessLogs).take(40),
                    requestsServed = totalRequestsSafe()
                )
            }
        },
        onStateChanged = { running, port, error ->
            _serverState.update { state ->
                state.copy(
                    isRunning = running,
                    activePort = port,
                    errorMessage = error,
                    uptimeMillis = if (running) uptimeSafe() else 0L
                )
            }
        }
    )

    private fun totalRequestsSafe(): Long = runCatching { webServer.totalRequestsServed }.getOrDefault(0L)
    private fun uptimeSafe(): Long = runCatching { webServer.serverUptimeMillis }.getOrDefault(0L)
    private fun ftpUptimeSafe(): Long = runCatching { ftpServer.uptimeMillis }.getOrDefault(0L)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            ftpServer.ensureRootPrepared(preferences.value.ownerName)
            refreshFtpFilesInternal("/")
        }
        startVitalsPolling()
    }

    private fun startVitalsPolling() {
        viewModelScope.launch {
            while (isActive) {
                val snapshot = withContext(Dispatchers.IO) {
                    DeviceVitalsReader.read(getApplication<Application>().applicationContext)
                }
                _vitals.value = snapshot
                _ramHistory.update { hist -> (hist + snapshot.ramUsageFraction).takeLast(24) }
                if (snapshot.batteryTempC > 0f) {
                    _tempHistory.update { hist -> (hist + snapshot.batteryTempC).takeLast(24) }
                }
                if (_serverState.value.isRunning) {
                    _serverState.update { state ->
                        state.copy(
                            uptimeMillis = webServer.serverUptimeMillis,
                            requestsServed = webServer.totalRequestsServed
                        )
                    }
                }
                if (_ftpState.value.isRunning) {
                    _ftpState.update { it.copy(uptimeMillis = ftpServer.uptimeMillis) }
                }
                delay(3000L)
            }
        }
    }

    fun toggleServer() {
        viewModelScope.launch(Dispatchers.IO) {
            if (_serverState.value.isRunning) {
                webServer.stop()
            } else {
                val port = preferences.value.serverPort
                webServer.start(port)
            }
        }
    }

    fun restartServerIfRunning(newPort: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            if (_serverState.value.isRunning) {
                webServer.start(newPort)
            }
        }
    }

    fun clearAccessLogs() {
        _serverState.update { it.copy(accessLogs = emptyList()) }
    }

    fun toggleModule(moduleId: String) {
        viewModelScope.launch {
            prefsRepo.toggleModuleEnabled(moduleId)
        }
    }

    // --- Theme & Server Preferences ---

    fun setOwnerName(name: String) = viewModelScope.launch { prefsRepo.setOwnerName(name) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setAccentPalette(palette: AccentPalette) = viewModelScope.launch { prefsRepo.setAccentPalette(palette) }
    fun setFontScale(scale: FontScaleOption) = viewModelScope.launch { prefsRepo.setFontScale(scale) }
    fun setCornerStyle(style: CornerStyle) = viewModelScope.launch { prefsRepo.setCornerStyle(style) }
    fun setShowSplashAnimation(enabled: Boolean) = viewModelScope.launch { prefsRepo.setShowSplashAnimation(enabled) }
    fun setIncludeVitalsInAi(include: Boolean) = viewModelScope.launch { prefsRepo.setIncludeVitalsInAi(include) }
    fun setAiModel(choice: AiModelChoice) = viewModelScope.launch { prefsRepo.setAiModel(choice) }
    fun setGeminiApiKey(apiKey: String) = viewModelScope.launch { prefsRepo.setGeminiApiKey(apiKey) }
    fun setRequireAuthToken(required: Boolean) = viewModelScope.launch { prefsRepo.setRequireAuthToken(required) }
    fun setDockRedNightMode(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDockRedNightMode(enabled) }
    fun setDockOledDrift(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDockOledDrift(enabled) }
    fun resetThemeDefaults() = viewModelScope.launch { prefsRepo.resetThemeDefaults() }

    fun regenerateAuthToken() = viewModelScope.launch {
        prefsRepo.regenerateAuthToken()
    }

    fun setServerPort(port: Int) = viewModelScope.launch {
        val valid = port.coerceIn(1024, 65535)
        prefsRepo.setServerPort(valid)
        restartServerIfRunning(valid)
    }

    // --- Gemini 3.5 Flash-Lite AI Assistant ---

    fun sendChatMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return

        activeChatJob?.cancel()

        val prefs = preferences.value
        val previousMessages = _chatState.value.messages
            .filter { it.id != "welcome" && !it.isStreaming }

        val userTurn = ChatTurn(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = prompt,
            timestampLabel = nowLabel()
        )
        val assistantTurnId = UUID.randomUUID().toString()
        val placeholderTurn = ChatTurn(
            id = assistantTurnId,
            isUser = false,
            text = "",
            timestampLabel = nowLabel(),
            modelTag = prefs.aiModel.modelId,
            isStreaming = true
        )

        _chatState.update { state ->
            state.copy(
                messages = state.messages + userTurn + placeholderTurn,
                status = ChatStatus.Thinking
            )
        }

        val systemInstruction = buildSystemPrompt(prefs)

        activeChatJob = viewModelScope.launch {
            val resolvedApiKey = prefs.geminiApiKey.takeIf { GeminiChatService.isUsableApiKey(it) }
                ?: GeminiChatService.buildConfigApiKey()

            if (resolvedApiKey == null && ensureFirebaseInitialized(getApplication()) == null) {
                Log.w(TAG, "No Gemini API key configured and default FirebaseApp is not initialized.")
                removePlaceholderAndSetError(
                    assistantTurnId,
                    "Add your Gemini API key in Settings -> Gemini AI Engine (or set GEMINI_API_KEY in GitHub secrets) to start chatting.",
                    prompt
                )
                return@launch
            }
            try {
                val result = geminiService.sendMessageStreaming(
                    preferredModel = prefs.aiModel,
                    systemPrompt = systemInstruction,
                    historyTurns = previousMessages,
                    userMessage = prompt,
                    apiKey = resolvedApiKey,
                    onDelta = { accumulated, modelId ->
                        _chatState.update { state ->
                            state.copy(
                                status = ChatStatus.Streaming(modelId),
                                messages = state.messages.map { turn ->
                                    if (turn.id == assistantTurnId) {
                                        turn.copy(text = accumulated, modelTag = modelId, isStreaming = true)
                                    } else {
                                        turn
                                    }
                                }
                            )
                        }
                    }
                )

                if (result.text.isNotBlank()) {
                    _chatState.update { state ->
                        state.copy(
                            status = ChatStatus.Idle,
                            messages = state.messages.map { turn ->
                                if (turn.id == assistantTurnId) {
                                    turn.copy(
                                        text = result.text.trim(),
                                        modelTag = result.modelUsed,
                                        isStreaming = false,
                                        timestampLabel = nowLabel()
                                    )
                                } else {
                                    turn
                                }
                            }
                        )
                    }
                } else {
                    removePlaceholderAndSetError(
                        assistantTurnId,
                        "Model returned an empty response. Please try again.",
                        prompt
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini chat request timed out", e)
                removePlaceholderAndSetError(
                    assistantTurnId,
                    "Response timed out after trying primary and fallback models. Check your connection and retry.",
                    prompt
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini chat request failed", e)
                removePlaceholderAndSetError(
                    assistantTurnId,
                    e.localizedMessage ?: "Failed to reach Gemini AI service.",
                    prompt
                )
            }
        }
    }

    fun stopChatGeneration() {
        activeChatJob?.cancel()
        activeChatJob = null
        _chatState.update { state ->
            val cleaned = state.messages.mapNotNull { turn ->
                if (turn.isStreaming) {
                    if (turn.text.isBlank()) null else turn.copy(isStreaming = false)
                } else {
                    turn
                }
            }
            state.copy(messages = cleaned, status = ChatStatus.Idle)
        }
    }

    fun clearChat() {
        activeChatJob?.cancel()
        activeChatJob = null
        val owner = preferences.value.ownerName
        _chatState.value = ChatUiState(
            messages = listOf(
                ChatTurn(
                    id = "welcome",
                    isUser = false,
                    text = "Chat cleared, **$owner**! Ready to help with your **Venu Server** or anything else.",
                    timestampLabel = nowLabel(),
                    modelTag = preferences.value.aiModel.modelId
                )
            ),
            status = ChatStatus.Idle
        )
    }

    fun dismissChatError() {
        _chatState.update { it.copy(status = ChatStatus.Idle) }
    }

    private fun removePlaceholderAndSetError(placeholderId: String, message: String, failedPrompt: String) {
        _chatState.update { state ->
            state.copy(
                messages = state.messages.filterNot { it.id == placeholderId && it.text.isBlank() }
                    .map { if (it.id == placeholderId) it.copy(isStreaming = false) else it },
                status = ChatStatus.Error(message = message, failedPrompt = failedPrompt)
            )
        }
    }

    private fun buildSystemPrompt(prefs: UserPreferences): String = buildString {
        appendLine("You are Venu Server AI, an intelligent, concise, friendly assistant built into the Venu Server Android home-server app created for ${prefs.ownerName}.")
        appendLine("Address the user naturally as ${prefs.ownerName} when greeting or personalizing recommendations.")
        appendLine("You can help with self-hosting, Linux/Alpine/proot commands, Caddy reverse proxy, Jellyfin, Immich, Home Assistant, MQTT, Tailscale, Cloudflare Tunnel, Syncthing, Vaultwarden, Docker/OCI, networking, Android battery/thermal care, and general coding or questions.")
        appendLine("Respond in English by default, or warmly mirror Tanglish/Tamil if ${prefs.ownerName} writes in Tanglish/Tamil.")
        appendLine("Format commands cleanly in fenced code blocks and keep answers practical and structured.")
        if (prefs.includeVitalsInAi) {
            appendLine()
            val runtime = _serverState.value
            appendLine(
                _vitals.value.toAiContextSummary(
                    ownerName = prefs.ownerName,
                    serverRunning = runtime.isRunning,
                    serverPort = if (runtime.isRunning) runtime.activePort else prefs.serverPort,
                    enabledCount = prefs.enabledModuleIds.size
                )
            )
            val enabledNames = ModuleCatalog.all
                .filter { it.id in prefs.enabledModuleIds }
                .joinToString(", ") { "${it.name} (:${it.defaultPort})" }
            appendLine("- Tracked modules: $enabledNames")
            val ftp = _ftpState.value
            val ftpPort = if (ftp.isRunning) ftp.activePort else prefs.ftpPort
            appendLine(
                "- Embedded FTP Server: ${if (ftp.isRunning) "ONLINE at ftp://${prefs.ftpUsername}@${_vitals.value.lanIpAddress}:$ftpPort" else "STOPPED (port $ftpPort)"} " +
                    "(${ftp.totalFileCount} shared files, read-only: ${prefs.ftpReadOnly})"
            )
        }
    }

    // --- Embedded FTP Server, Shared File Manager & Remote FTP Client ---

    fun toggleFtpServer() {
        viewModelScope.launch(Dispatchers.IO) {
            if (_ftpState.value.isRunning) {
                ftpServer.stop()
            } else {
                ftpServer.start(preferences.value.ftpPort)
            }
        }
    }

    fun setFtpPort(port: Int) = viewModelScope.launch {
        val valid = port.coerceIn(1024, 65535)
        prefsRepo.setFtpPort(valid)
        if (_ftpState.value.isRunning) {
            withContext(Dispatchers.IO) { ftpServer.start(valid) }
        }
    }

    fun setFtpCredentials(username: String, password: String) = viewModelScope.launch {
        prefsRepo.setFtpCredentials(username, password)
        _ftpState.update { it.copy(statusNotice = "FTP credentials saved") }
    }

    fun regenerateFtpPassword() = viewModelScope.launch {
        prefsRepo.regenerateFtpPassword()
        _ftpState.update { it.copy(statusNotice = "Generated new FTP password") }
    }

    fun setFtpAllowAnonymous(allow: Boolean) = viewModelScope.launch {
        prefsRepo.setFtpAllowAnonymous(allow)
    }

    fun setFtpReadOnly(readOnly: Boolean) = viewModelScope.launch {
        prefsRepo.setFtpReadOnly(readOnly)
    }

    fun clearFtpLogs() {
        _ftpState.update { it.copy(logs = emptyList()) }
    }

    fun clearFtpNotice() {
        _ftpState.update { it.copy(statusNotice = null) }
    }

    fun refreshFtpFiles() {
        viewModelScope.launch {
            refreshFtpFilesInternal(_ftpState.value.currentDir)
        }
    }

    fun openFtpDirectory(relativeDir: String) {
        viewModelScope.launch {
            refreshFtpFilesInternal(relativeDir)
        }
    }

    fun navigateFtpUp() {
        val cur = _ftpState.value.currentDir.trimEnd('/')
        if (cur.isEmpty() || cur == "/") return
        val parent = cur.substringBeforeLast('/', "").ifBlank { "/" }
        openFtpDirectory(parent)
    }

    fun createFtpFolder(name: String) {
        viewModelScope.launch {
            val res = FtpStorageHelper.createFolder(ftpRootDir, _ftpState.value.currentDir, name)
            refreshFtpFilesInternal(_ftpState.value.currentDir)
            _ftpState.update {
                it.copy(statusNotice = res.fold({ n -> "Created folder '$n'" }, { e -> e.message }))
            }
        }
    }

    fun createFtpTextNote(fileName: String, content: String) {
        viewModelScope.launch {
            val res = FtpStorageHelper.createTextFile(ftpRootDir, _ftpState.value.currentDir, fileName, content)
            refreshFtpFilesInternal(_ftpState.value.currentDir)
            _ftpState.update {
                it.copy(statusNotice = res.fold({ n -> "Saved '$n'" }, { e -> e.message }))
            }
        }
    }

    fun importFilesToFtp(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val (count, bytes) = FtpStorageHelper.importUris(
                getApplication<Application>().applicationContext,
                ftpRootDir,
                _ftpState.value.currentDir,
                uris
            )
            refreshFtpFilesInternal(_ftpState.value.currentDir)
            _ftpState.update {
                it.copy(statusNotice = "Imported $count file(s) (${LocalFtpServer.formatBytes(bytes)})")
            }
        }
    }

    fun exportFtpFileToUri(relativePath: String, targetUri: Uri) {
        viewModelScope.launch {
            val res = FtpStorageHelper.exportToUri(
                getApplication<Application>().applicationContext,
                ftpRootDir,
                relativePath,
                targetUri
            )
            _ftpState.update {
                it.copy(
                    statusNotice = res.fold(
                        { bytes -> "Exported ${LocalFtpServer.formatBytes(bytes)}" },
                        { e -> "Export failed: ${e.message}" }
                    )
                )
            }
        }
    }

    fun renameFtpItem(relativePath: String, newName: String) {
        viewModelScope.launch {
            val res = FtpStorageHelper.renameItem(ftpRootDir, relativePath, newName)
            refreshFtpFilesInternal(_ftpState.value.currentDir)
            _ftpState.update {
                it.copy(statusNotice = res.fold({ n -> "Renamed to '$n'" }, { e -> e.message }))
            }
        }
    }

    fun deleteFtpItem(item: LocalFtpFileItem) {
        viewModelScope.launch {
            val ok = FtpStorageHelper.deleteItem(ftpRootDir, item.relativePath)
            refreshFtpFilesInternal(_ftpState.value.currentDir)
            _ftpState.update {
                it.copy(statusNotice = if (ok) "Deleted '${item.name}'" else "Could not delete '${item.name}'")
            }
        }
    }

    private suspend fun refreshFtpFilesInternal(dir: String) {
        val safeDir = if (dir.startsWith("/")) dir else "/$dir"
        val items = FtpStorageHelper.listDirectory(ftpRootDir, safeDir)
        val (count, bytes) = FtpStorageHelper.countAllFiles(ftpRootDir)
        _ftpState.update {
            it.copy(
                currentDir = safeDir,
                files = items,
                totalFileCount = count,
                totalStorageBytes = bytes
            )
        }
    }

    // Remote FTP Client actions
    fun connectAndListRemoteFtp(host: String, port: Int, user: String, pass: String, path: String = "/") {
        viewModelScope.launch {
            _ftpClientState.update { it.copy(isBusy = true, statusMessage = "Connecting to $host:$port…", isError = false) }
            val result = SimpleFtpClient.listDirectory(host, port, user, pass, path)
            _ftpClientState.update {
                it.copy(
                    isBusy = false,
                    connectedHost = if (result.success) host.trim() else it.connectedHost,
                    connectedPort = if (result.success) port else it.connectedPort,
                    remotePath = if (result.success) path else it.remotePath,
                    entries = if (result.success) result.data.orEmpty() else it.entries,
                    statusMessage = result.message,
                    isError = !result.success
                )
            }
        }
    }

    fun downloadRemoteFtpFile(host: String, port: Int, user: String, pass: String, entry: RemoteFtpEntry) {
        viewModelScope.launch {
            val remoteDir = _ftpClientState.value.remotePath.trimEnd('/')
            val remoteFull = if (remoteDir.isEmpty()) "/${entry.name}" else "$remoteDir/${entry.name}"
            val localDir = FtpStorageHelper.resolveInsideRoot(ftpRootDir, _ftpState.value.currentDir) ?: ftpRootDir
            val safeName = FtpStorageHelper.sanitizeName(entry.name)
            val dest = File(localDir, safeName)
            _ftpClientState.update { it.copy(isBusy = true, statusMessage = "Downloading ${entry.name}…", isError = false) }
            val result = SimpleFtpClient.downloadFile(host, port, user, pass, remoteFull, dest)
            refreshFtpFilesInternal(_ftpState.value.currentDir)
            _ftpClientState.update {
                it.copy(isBusy = false, statusMessage = result.message, isError = !result.success)
            }
        }
    }

    fun uploadLocalFileToRemoteFtp(host: String, port: Int, user: String, pass: String, localItem: LocalFtpFileItem) {
        viewModelScope.launch {
            val file = FtpStorageHelper.resolveInsideRoot(ftpRootDir, localItem.relativePath) ?: return@launch
            val remoteDir = _ftpClientState.value.remotePath
            _ftpClientState.update { it.copy(isBusy = true, statusMessage = "Uploading ${localItem.name}…", isError = false) }
            val result = SimpleFtpClient.uploadFile(host, port, user, pass, remoteDir, file)
            if (result.success) {
                val refreshed = SimpleFtpClient.listDirectory(host, port, user, pass, remoteDir)
                _ftpClientState.update {
                    it.copy(
                        isBusy = false,
                        entries = if (refreshed.success) refreshed.data.orEmpty() else it.entries,
                        statusMessage = result.message,
                        isError = false
                    )
                }
            } else {
                _ftpClientState.update {
                    it.copy(isBusy = false, statusMessage = result.message, isError = true)
                }
            }
        }
    }

    // --- Real Network Tools ---

    fun runDnsLookup(host: String) = executeTool("DNS Lookup") {
        NetworkTools.dnsLookup(host)
    }

    fun runHttpCheck(url: String) = executeTool("HTTP Check") {
        NetworkTools.httpCheck(url)
    }

    fun runTcpProbe(host: String, port: Int) = executeTool("TCP Port Probe") {
        NetworkTools.tcpPortProbe(host, port)
    }

    fun runWakeOnLan(mac: String, broadcast: String) = executeTool("Wake on LAN") {
        NetworkTools.sendWakeOnLan(mac, broadcast)
    }

    fun clearToolResults() {
        _toolsState.update { it.copy(results = emptyList()) }
    }

    private fun executeTool(name: String, block: suspend () -> NetworkToolResult) {
        viewModelScope.launch {
            _toolsState.update { it.copy(isRunning = true, activeTool = name) }
            val result = block()
            _toolsState.update { state ->
                state.copy(
                    isRunning = false,
                    activeTool = null,
                    results = (listOf(result) + state.results).take(20)
                )
            }
        }
    }

    override fun onCleared() {
        webServer.stop()
        ftpServer.stop()
        super.onCleared()
    }

    private fun nowLabel(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())
}
