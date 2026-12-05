package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.ChatTurn
import com.example.ai.GeminiChatService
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
import com.example.server.LocalWebServer
import com.example.server.NetworkToolResult
import com.example.server.NetworkTools
import com.example.server.ServerAccessLog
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

    private var activeChatJob: Job? = null

    private val webServer = LocalWebServer(
        vitalsProvider = { _vitals.value },
        prefsProvider = { preferences.value },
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

    init {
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
            try {
                val result = geminiService.sendMessageStreaming(
                    preferredModel = prefs.aiModel,
                    systemPrompt = systemInstruction,
                    historyTurns = previousMessages,
                    userMessage = prompt,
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
        super.onCleared()
    }

    private fun nowLabel(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())
}
