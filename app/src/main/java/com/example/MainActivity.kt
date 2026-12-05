package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.ui.components.AnimatedLaunchSplash
import com.example.ui.screens.AiChatScreen
import com.example.ui.screens.DockModeScreen
import com.example.ui.screens.FtpServerScreen
import com.example.ui.screens.ModulesScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.VenuServerTheme
import com.example.viewmodel.VenuServerViewModel

enum class AppDestination(
    val routeId: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    OVERVIEW("overview", R.string.nav_overview, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    FTP("ftp", R.string.nav_ftp, Icons.Rounded.FolderShared, Icons.Outlined.FolderShared),
    MODULES("modules", R.string.nav_modules, Icons.Rounded.Dns, Icons.Outlined.Dns),
    CHAT("chat", R.string.nav_chat, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    SETTINGS("settings", R.string.nav_settings, Icons.Rounded.Palette, Icons.Outlined.Palette)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        // STEP 2: Enable full edge-to-edge drawing
        enableEdgeToEdge()

        // STEP 3: Render Compose UI
        setContent {
            VenuServerApp()
        }
    }
}

@Composable
private fun VenuServerApp(
    viewModel: VenuServerViewModel = viewModel()
) {
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val vitals by viewModel.vitals.collectAsStateWithLifecycle()
    val ramHistory by viewModel.ramHistory.collectAsStateWithLifecycle()
    val tempHistory by viewModel.tempHistory.collectAsStateWithLifecycle()
    val serverState by viewModel.serverState.collectAsStateWithLifecycle()
    val ftpState by viewModel.ftpState.collectAsStateWithLifecycle()
    val ftpClientState by viewModel.ftpClientState.collectAsStateWithLifecycle()
    val chatState by viewModel.chatState.collectAsStateWithLifecycle()
    val toolsState by viewModel.toolsState.collectAsStateWithLifecycle()

    var currentDestination by rememberSaveable { mutableStateOf(AppDestination.OVERVIEW) }
    var showSplash by rememberSaveable { mutableStateOf(true) }
    var splashReplayKey by rememberSaveable { mutableIntStateOf(0) }
    var inDockMode by rememberSaveable { mutableStateOf(false) }
    var showNetTools by rememberSaveable { mutableStateOf(false) }

    // Close Network Tools overlay on system back press
    BackHandler(enabled = !showSplash && !inDockMode && showNetTools) {
        showNetTools = false
    }

    // Return to Overview from any secondary tab on system back press
    BackHandler(enabled = !showSplash && !inDockMode && !showNetTools && currentDestination != AppDestination.OVERVIEW) {
        currentDestination = AppDestination.OVERVIEW
    }

    val openAiWithPrompt: (String) -> Unit = { prompt ->
        showNetTools = false
        currentDestination = AppDestination.CHAT
        viewModel.sendChatMessage(prompt)
    }

    VenuServerTheme(preferences = preferences) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    if (useRail) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                Spacer(modifier = Modifier.statusBarsPadding())
                                AppDestination.entries.forEach { dest ->
                                    val selected = currentDestination == dest
                                    val label = stringResource(dest.labelRes)
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentDestination = dest },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = label
                                            )
                                        },
                                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        modifier = Modifier.testTag("nav_item_${dest.routeId}")
                                    )
                                }
                            }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Scaffold(
                                contentWindowInsets = WindowInsets.safeDrawing,
                                containerColor = MaterialTheme.colorScheme.background
                            ) { innerPadding ->
                                DestinationHost(
                                    destination = currentDestination,
                                    viewModel = viewModel,
                                    preferences = preferences,
                                    vitals = vitals,
                                    ramHistory = ramHistory,
                                    tempHistory = tempHistory,
                                    serverState = serverState,
                                    ftpState = ftpState,
                                    ftpClientState = ftpClientState,
                                    chatState = chatState,
                                    onOpenDockMode = { inDockMode = true },
                                    onOpenNetTools = { showNetTools = true },
                                    onOpenAiWithPrompt = openAiWithPrompt,
                                    onNavigate = { currentDestination = it },
                                    onReplaySplash = {
                                        splashReplayKey++
                                        showSplash = true
                                    },
                                    modifier = Modifier.padding(innerPadding)
                                )
                            }
                        }
                    } else {
                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            containerColor = MaterialTheme.colorScheme.background,
                            bottomBar = {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    tonalElevation = 2.dp
                                ) {
                                    AppDestination.entries.forEach { dest ->
                                        val selected = currentDestination == dest
                                        val label = stringResource(dest.labelRes)
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { currentDestination = dest },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                    contentDescription = label
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = label,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            modifier = Modifier.testTag("nav_item_${dest.routeId}")
                                        )
                                    }
                                }
                            }
                        ) { innerPadding ->
                            DestinationHost(
                                destination = currentDestination,
                                viewModel = viewModel,
                                preferences = preferences,
                                vitals = vitals,
                                ramHistory = ramHistory,
                                tempHistory = tempHistory,
                                serverState = serverState,
                                ftpState = ftpState,
                                ftpClientState = ftpClientState,
                                chatState = chatState,
                                onOpenDockMode = { inDockMode = true },
                                onOpenNetTools = { showNetTools = true },
                                onOpenAiWithPrompt = openAiWithPrompt,
                                onNavigate = { currentDestination = it },
                                onReplaySplash = {
                                    splashReplayKey++
                                    showSplash = true
                                },
                                modifier = Modifier.padding(innerPadding)
                            )
                        }
                    }
                }

                // Full-screen Network Tools sub-screen overlay (launched from Overview)
                AnimatedVisibility(
                    visible = showNetTools,
                    enter = fadeIn(tween(200)),
                    exit = fadeOut(tween(180))
                ) {
                    Scaffold(
                        contentWindowInsets = WindowInsets.safeDrawing,
                        containerColor = MaterialTheme.colorScheme.background
                    ) { innerPadding ->
                        ToolsScreen(
                            serverPort = if (serverState.isRunning) serverState.activePort else preferences.serverPort,
                            toolsState = toolsState,
                            onRunDns = viewModel::runDnsLookup,
                            onRunHttp = viewModel::runHttpCheck,
                            onRunTcpProbe = viewModel::runTcpProbe,
                            onRunWakeOnLan = viewModel::runWakeOnLan,
                            onClearResults = viewModel::clearToolResults,
                            onBack = { showNetTools = false },
                            modifier = Modifier.padding(innerPadding)
                        )
                    }
                }

                // Full-screen Dock standby clock overlay
                AnimatedVisibility(
                    visible = inDockMode,
                    enter = fadeIn(tween(260)),
                    exit = fadeOut(tween(220))
                ) {
                    DockModeScreen(
                        preferences = preferences,
                        vitals = vitals,
                        serverState = serverState,
                        onToggleRedNight = viewModel::setDockRedNightMode,
                        onToggleOledDrift = viewModel::setDockOledDrift,
                        onExit = { inDockMode = false }
                    )
                }

                // Full-screen animated launch splash overlay (also replayable from Settings)
                val shouldShowSplash = showSplash && (preferences.showSplashAnimation || splashReplayKey > 0)
                AnimatedVisibility(
                    visible = shouldShowSplash,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(300))
                ) {
                    androidx.compose.runtime.key(splashReplayKey) {
                        AnimatedLaunchSplash(
                            ownerName = preferences.ownerName,
                            onFinished = { showSplash = false }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationHost(
    destination: AppDestination,
    viewModel: VenuServerViewModel,
    preferences: com.example.data.UserPreferences,
    vitals: com.example.data.DeviceVitals,
    ramHistory: List<Float>,
    tempHistory: List<Float>,
    serverState: com.example.viewmodel.ServerRuntimeState,
    ftpState: com.example.viewmodel.FtpRuntimeState,
    ftpClientState: com.example.viewmodel.FtpClientUiState,
    chatState: com.example.viewmodel.ChatUiState,
    onOpenDockMode: () -> Unit,
    onOpenNetTools: () -> Unit,
    onOpenAiWithPrompt: (String) -> Unit,
    onNavigate: (AppDestination) -> Unit,
    onReplaySplash: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = destination,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
        modifier = modifier.fillMaxSize(),
        label = "destination_transition"
    ) { target ->
        when (target) {
            AppDestination.OVERVIEW -> OverviewScreen(
                preferences = preferences,
                vitals = vitals,
                ramHistory = ramHistory,
                tempHistory = tempHistory,
                serverState = serverState,
                ftpState = ftpState,
                onToggleServer = viewModel::toggleServer,
                onToggleFtpServer = viewModel::toggleFtpServer,
                onClearLogs = viewModel::clearAccessLogs,
                onOpenDockMode = onOpenDockMode,
                onOpenAiWithPrompt = onOpenAiWithPrompt,
                onOpenFtp = { onNavigate(AppDestination.FTP) },
                onOpenNetTools = onOpenNetTools,
                onOpenModules = { onNavigate(AppDestination.MODULES) },
                onOpenThemeSettings = { onNavigate(AppDestination.SETTINGS) }
            )

            AppDestination.FTP -> FtpServerScreen(
                preferences = preferences,
                vitals = vitals,
                ftpState = ftpState,
                clientState = ftpClientState,
                onToggleServer = viewModel::toggleFtpServer,
                onSetPort = viewModel::setFtpPort,
                onSaveCredentials = viewModel::setFtpCredentials,
                onRegeneratePassword = viewModel::regenerateFtpPassword,
                onSetAllowAnonymous = viewModel::setFtpAllowAnonymous,
                onSetReadOnly = viewModel::setFtpReadOnly,
                onClearLogs = viewModel::clearFtpLogs,
                onClearNotice = viewModel::clearFtpNotice,
                onRefreshFiles = viewModel::refreshFtpFiles,
                onOpenDirectory = viewModel::openFtpDirectory,
                onNavigateUp = viewModel::navigateFtpUp,
                onCreateFolder = viewModel::createFtpFolder,
                onCreateTextNote = viewModel::createFtpTextNote,
                onImportUris = viewModel::importFilesToFtp,
                onExportFile = viewModel::exportFtpFileToUri,
                onRenameItem = viewModel::renameFtpItem,
                onDeleteItem = viewModel::deleteFtpItem,
                onClientConnectList = { host, port, user, pass, path ->
                    viewModel.connectAndListRemoteFtp(host, port, user, pass, path)
                },
                onClientDownload = viewModel::downloadRemoteFtpFile,
                onClientUpload = viewModel::uploadLocalFileToRemoteFtp
            )

            AppDestination.MODULES -> ModulesScreen(
                vitals = vitals,
                enabledModuleIds = preferences.enabledModuleIds,
                onToggleModule = viewModel::toggleModule,
                onAskGemini = onOpenAiWithPrompt
            )

            AppDestination.CHAT -> AiChatScreen(
                preferences = preferences,
                chatState = chatState,
                onSendMessage = viewModel::sendChatMessage,
                onStopGeneration = viewModel::stopChatGeneration,
                onClearChat = viewModel::clearChat,
                onDismissError = viewModel::dismissChatError,
                onToggleVitalsContext = viewModel::setIncludeVitalsInAi,
                onSelectModel = viewModel::setAiModel,
                onOpenSettings = { onNavigate(AppDestination.SETTINGS) }
            )

            AppDestination.SETTINGS -> SettingsScreen(
                preferences = preferences,
                onSetOwnerName = viewModel::setOwnerName,
                onSetThemeMode = viewModel::setThemeMode,
                onSetAccentPalette = viewModel::setAccentPalette,
                onSetFontScale = viewModel::setFontScale,
                onSetCornerStyle = viewModel::setCornerStyle,
                onSetShowSplash = viewModel::setShowSplashAnimation,
                onReplaySplash = onReplaySplash,
                onSetServerPort = viewModel::setServerPort,
                onSetRequireAuth = viewModel::setRequireAuthToken,
                onRegenerateToken = viewModel::regenerateAuthToken,
                onSetAiModel = viewModel::setAiModel,
                onSetGeminiApiKey = viewModel::setGeminiApiKey,
                onSetIncludeVitalsInAi = viewModel::setIncludeVitalsInAi,
                onResetTheme = viewModel::resetThemeDefaults
            )
        }
    }
}
