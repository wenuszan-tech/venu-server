package com.example.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DeviceVitals
import com.example.data.UserPreferences
import com.example.server.FtpLogEntry
import com.example.server.LocalFtpFileItem
import com.example.server.LocalFtpServer
import com.example.server.RemoteFtpEntry
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.FtpClientUiState
import com.example.viewmodel.FtpRuntimeState

private enum class FtpSubTab(val label: String, val icon: ImageVector) {
    FILES("Files", Icons.Rounded.FolderShared),
    CONFIG("Config", Icons.Rounded.Settings),
    CLIENT("Client", Icons.Rounded.SyncAlt),
    LOGS("Logs", Icons.Rounded.Terminal)
}

@Composable
fun FtpServerScreen(
    preferences: UserPreferences,
    vitals: DeviceVitals,
    ftpState: FtpRuntimeState,
    clientState: FtpClientUiState,
    onToggleServer: () -> Unit,
    onSetPort: (Int) -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onRegeneratePassword: () -> Unit,
    onSetAllowAnonymous: (Boolean) -> Unit,
    onSetReadOnly: (Boolean) -> Unit,
    onClearLogs: () -> Unit,
    onClearNotice: () -> Unit,
    onRefreshFiles: () -> Unit,
    onOpenDirectory: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateTextNote: (String, String) -> Unit,
    onImportUris: (List<Uri>) -> Unit,
    onExportFile: (String, Uri) -> Unit,
    onRenameItem: (String, String) -> Unit,
    onDeleteItem: (LocalFtpFileItem) -> Unit,
    onClientConnectList: (String, Int, String, String, String) -> Unit,
    onClientDownload: (String, Int, String, String, RemoteFtpEntry) -> Unit,
    onClientUpload: (String, Int, String, String, LocalFtpFileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var activeSubTab by rememberSaveable { mutableStateOf(FtpSubTab.FILES) }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewNoteDialog by remember { mutableStateOf(false) }
    var renamingItem by remember { mutableStateOf<LocalFtpFileItem?>(null) }
    var pendingExportPath by remember { mutableStateOf<String?>(null) }

    // Zero-permission Android document & photo pickers (Play Policy compliant)
    val openDocsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onImportUris(uris)
    }

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) onImportUris(uris)
    }

    val exportDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val src = pendingExportPath
        pendingExportPath = null
        if (uri != null && src != null) {
            onExportFile(src, uri)
        }
    }

    LaunchedEffect(ftpState.statusNotice) {
        ftpState.statusNotice?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            onClearNotice()
        }
    }

    val activePort = if (ftpState.isRunning) ftpState.activePort else preferences.ftpPort
    val ftpUrl = if (preferences.ftpAllowAnonymous) {
        "ftp://${vitals.lanIpAddress}:$activePort"
    } else {
        "ftp://${preferences.ftpUsername}@${vitals.lanIpAddress}:$activePort"
    }
    val copiedMsg = stringResource(R.string.ftp_copied_url)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.ftp_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = CircleShape
                        ) {
                            Text(
                                text = "${ftpState.totalFileCount} files · ${LocalFtpServer.formatBytes(ftpState.totalStorageBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.ftp_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Hero FTP Server Card
            item {
                FtpHeroCard(
                    preferences = preferences,
                    ftpState = ftpState,
                    ftpUrl = ftpUrl,
                    lanIp = vitals.lanIpAddress,
                    activePort = activePort,
                    onToggleServer = onToggleServer,
                    onCopyUrl = {
                        clipboard.setText(AnnotatedString(ftpUrl))
                        Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                    }
                )
            }

            // Sub-tab selector (Files | Config | Client | Logs)
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FtpSubTab.entries) { tab ->
                        val badge = if (tab == FtpSubTab.LOGS && ftpState.logs.isNotEmpty()) " (${ftpState.logs.size})" else ""
                        FilterChip(
                            selected = activeSubTab == tab,
                            onClick = { activeSubTab = tab },
                            leadingIcon = { Icon(tab.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("${tab.label}$badge") },
                            modifier = Modifier.testTag("ftp_subtab_${tab.name.lowercase()}")
                        )
                    }
                }
            }

            when (activeSubTab) {
                FtpSubTab.FILES -> {
                    item {
                        FtpFileToolbar(
                            currentDir = ftpState.currentDir,
                            onNavigateUp = onNavigateUp,
                            onRefresh = onRefreshFiles,
                            onImportFiles = { openDocsLauncher.launch(arrayOf("*/*")) },
                            onImportMedia = {
                                pickMediaLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            onNewFolder = { showNewFolderDialog = true },
                            onNewNote = { showNewNoteDialog = true }
                        )
                    }

                    if (ftpState.files.isEmpty()) {
                        item {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderShared,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = stringResource(R.string.ftp_empty_folder),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(ftpState.files, key = { it.relativePath }) { item ->
                            LocalFtpFileRow(
                                item = item,
                                onOpenFolder = { onOpenDirectory(item.relativePath) },
                                onExport = {
                                    pendingExportPath = item.relativePath
                                    exportDocLauncher.launch(item.name)
                                },
                                onRename = { renamingItem = item },
                                onDelete = { onDeleteItem(item) }
                            )
                        }
                    }
                }

                FtpSubTab.CONFIG -> {
                    item {
                        FtpConfigSection(
                            preferences = preferences,
                            lanIp = vitals.lanIpAddress,
                            activePort = activePort,
                            onSetPort = onSetPort,
                            onSaveCredentials = onSaveCredentials,
                            onRegeneratePassword = onRegeneratePassword,
                            onSetAllowAnonymous = onSetAllowAnonymous,
                            onSetReadOnly = onSetReadOnly
                        )
                    }
                }

                FtpSubTab.CLIENT -> {
                    item {
                        FtpClientPanel(
                            preferences = preferences,
                            localFiles = ftpState.files,
                            clientState = clientState,
                            onConnectList = onClientConnectList,
                            onDownloadEntry = onClientDownload,
                            onUploadLocalFile = onClientUpload
                        )
                    }
                }

                FtpSubTab.LOGS -> {
                    item {
                        FtpLogsCard(logs = ftpState.logs, onClearLogs = onClearLogs)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showNewFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create folder") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateFolder(name)
                        showNewFolderDialog = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showNewNoteDialog) {
        var fileName by remember { mutableStateOf("note.txt") }
        var body by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewNoteDialog = false },
            title = { Text("Create text file") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("File name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text("Contents") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateTextNote(fileName, body)
                        showNewNoteDialog = false
                    },
                    enabled = fileName.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showNewNoteDialog = false }) { Text("Cancel") }
            }
        )
    }

    renamingItem?.let { target ->
        var newName by remember(target.relativePath) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renamingItem = null },
            title = { Text("Rename item") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameItem(target.relativePath, newName)
                        renamingItem = null
                    },
                    enabled = newName.isNotBlank() && newName.trim() != target.name
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renamingItem = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FtpHeroCard(
    preferences: UserPreferences,
    ftpState: FtpRuntimeState,
    ftpUrl: String,
    lanIp: String,
    activePort: Int,
    onToggleServer: () -> Unit,
    onCopyUrl: () -> Unit
) {
    val isRunning = ftpState.isRunning
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surface = MaterialTheme.colorScheme.surfaceContainer

    val borderColor by animateColorAsState(
        targetValue = if (isRunning) secondary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(300),
        label = "ftp_hero_border"
    )
    val pulse = rememberInfiniteTransition(label = "ftp_dot")
    val dotScale by pulse.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.32f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "ftp_dot_scale"
    )

    Surface(
        shape = MaterialTheme.shapes.large,
        color = surface,
        border = BorderStroke(1.2.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        if (isRunning) listOf(secondary.copy(alpha = 0.16f), primary.copy(alpha = 0.08f), surface)
                        else listOf(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f), surface)
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isRunning) secondary.copy(alpha = 0.18f)
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .scale(if (isRunning) dotScale else 1f)
                                .clip(CircleShape)
                                .background(if (isRunning) secondary else MaterialTheme.colorScheme.outline)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRunning) stringResource(R.string.ftp_status_online)
                            else stringResource(R.string.ftp_status_offline),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isRunning) secondary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (preferences.ftpReadOnly) {
                            Surface(color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f), shape = CircleShape) {
                                Text(
                                    "READ-ONLY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = if (preferences.ftpAllowAnonymous) "anon" else preferences.ftpUsername,
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.78f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = ftpUrl,
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Host: $lanIp  ·  Port: $activePort  ·  User: ${preferences.ftpUsername}",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                AnimatedVisibility(visible = isRunning || ftpState.filesTransferred > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        FtpStatItem("Clients", "${ftpState.activeClients}")
                        FtpStatItem("Uploaded ↑", LocalFtpServer.formatBytes(ftpState.bytesUploaded))
                        FtpStatItem("Sent ↓", LocalFtpServer.formatBytes(ftpState.bytesDownloaded))
                        FtpStatItem("Transfers", "${ftpState.filesTransferred}")
                    }
                }

                ftpState.errorMessage?.let { err ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = onToggleServer,
                        shape = MaterialTheme.shapes.small,
                        colors = if (isRunning) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_ftp_server_button")
                    ) {
                        Icon(
                            imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isRunning) stringResource(R.string.ftp_stop_button)
                            else stringResource(R.string.ftp_start_button),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onCopyUrl,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("copy_ftp_url_button")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.ftp_copy_url))
                    }
                }
            }
        }
    }
}

@Composable
private fun FtpStatItem(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun FtpFileToolbar(
    currentDir: String,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onImportFiles: () -> Unit,
    onImportMedia: () -> Unit,
    onNewFolder: () -> Unit,
    onNewNote: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    if (currentDir != "/") {
                        IconButton(onClick = onNavigateUp, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Go up one folder")
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = "VenuFTP$currentDir",
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onRefresh, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh files")
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                AssistChip(
                    onClick = onImportFiles,
                    leadingIcon = { Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(stringResource(R.string.ftp_import_files)) },
                    modifier = Modifier.testTag("ftp_import_files_chip")
                )
            }
            item {
                AssistChip(
                    onClick = onImportMedia,
                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(stringResource(R.string.ftp_import_media)) },
                    modifier = Modifier.testTag("ftp_import_media_chip")
                )
            }
            item {
                AssistChip(
                    onClick = onNewFolder,
                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(stringResource(R.string.ftp_new_folder)) },
                    modifier = Modifier.testTag("ftp_new_folder_chip")
                )
            }
            item {
                AssistChip(
                    onClick = onNewNote,
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(stringResource(R.string.ftp_new_note)) },
                    modifier = Modifier.testTag("ftp_new_note_chip")
                )
            }
        }
    }
}

@Composable
private fun LocalFtpFileRow(
    item: LocalFtpFileItem,
    onOpenFolder: () -> Unit,
    onExport: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = { if (item.isDirectory) onOpenFolder() else menuExpanded = true },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(
                        if (item.isDirectory) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.secondaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                    contentDescription = null,
                    tint = if (item.isDirectory) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(21.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (item.isDirectory) "${item.childCount} item(s) · ${item.lastModifiedLabel}"
                    else "${LocalFtpServer.formatBytes(item.sizeBytes)} · ${item.lastModifiedLabel}",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "File actions for ${item.name}")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (!item.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Save copy / Export") },
                            leadingIcon = { Icon(Icons.Rounded.SaveAlt, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onExport()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FtpConfigSection(
    preferences: UserPreferences,
    lanIp: String,
    activePort: Int,
    onSetPort: (Int) -> Unit,
    onSaveCredentials: (String, String) -> Unit,
    onRegeneratePassword: () -> Unit,
    onSetAllowAnonymous: (Boolean) -> Unit,
    onSetReadOnly: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var portDraft by remember { mutableStateOf(preferences.ftpPort.toString()) }
    var userDraft by remember { mutableStateOf(preferences.ftpUsername) }
    var passDraft by remember { mutableStateOf(preferences.ftpPassword) }
    var showPass by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(preferences.ftpPort) { portDraft = preferences.ftpPort.toString() }
    LaunchedEffect(preferences.ftpUsername) { userDraft = preferences.ftpUsername }
    LaunchedEffect(preferences.ftpPassword) { passDraft = preferences.ftpPassword }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Port & Credentials", style = MaterialTheme.typography.titleMedium)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = portDraft,
                        onValueChange = { portDraft = it.filter(Char::isDigit).take(5) },
                        label = { Text("FTP Port (1024–65535)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ftp_port_input")
                    )
                    val parsed = portDraft.toIntOrNull()
                    Button(
                        onClick = { parsed?.let(onSetPort) },
                        enabled = parsed != null && parsed in 1024..65535 && parsed != preferences.ftpPort,
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("ftp_save_port_button")
                    ) { Text("Save") }
                }

                OutlinedTextField(
                    value = userDraft,
                    onValueChange = { userDraft = it.take(32) },
                    label = { Text("FTP Username") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ftp_username_input")
                )

                OutlinedTextField(
                    value = passDraft,
                    onValueChange = { passDraft = it.take(48) },
                    label = { Text("FTP Password") },
                    singleLine = true,
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { showPass = !showPass }) {
                                Icon(
                                    if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (showPass) "Hide password" else "Show password"
                                )
                            }
                            IconButton(onClick = {
                                clipboard.setText(AnnotatedString(passDraft))
                                Toast.makeText(context, "Password copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy password")
                            }
                            IconButton(onClick = onRegeneratePassword) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Generate password")
                            }
                        }
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ftp_password_input")
                )

                Button(
                    onClick = { onSaveCredentials(userDraft, passDraft) },
                    enabled = userDraft.isNotBlank() && passDraft.isNotBlank() &&
                        (userDraft.trim() != preferences.ftpUsername || passDraft.trim() != preferences.ftpPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ftp_save_creds_button")
                ) { Text("Save Credentials") }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Read-only mode", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Allow downloads only; block uploads, renames & deletes",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.ftpReadOnly,
                        onCheckedChange = onSetReadOnly,
                        modifier = Modifier.testTag("ftp_readonly_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow anonymous login", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Accept 'anonymous' or 'ftp' user on trusted LAN",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.ftpAllowAnonymous,
                        onCheckedChange = onSetAllowAnonymous,
                        modifier = Modifier.testTag("ftp_anon_switch")
                    )
                }
            }
        }

        // Quick client connection commands
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            val curlCmd = "curl -T file.zip ftp://${preferences.ftpUsername}:${preferences.ftpPassword}@$lanIp:$activePort/"
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Quick Connect Guide (Trusted LAN)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "FileZilla / WinSCP: Choose plain FTP, Host $lanIp, Port $activePort, Passive (PASV) mode.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = curlCmd,
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(curlCmd))
                            Toast.makeText(context, "Command copied", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy curl command", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FtpLogsCard(
    logs: List<FtpLogEntry>,
    onClearLogs: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Live FTP Transfer Log", style = MaterialTheme.typography.titleMedium)
                if (logs.isNotEmpty()) {
                    TextButton(onClick = onClearLogs, modifier = Modifier.testTag("ftp_clear_logs_button")) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (logs.isEmpty()) {
                Text(
                    text = stringResource(R.string.ftp_logs_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    logs.forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${entry.timestamp} [${entry.command}] ${entry.detail}",
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${entry.replyCode}",
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    entry.replyCode in 200..299 -> MaterialTheme.colorScheme.primary
                                    entry.replyCode in 300..399 -> MaterialTheme.colorScheme.secondary
                                    else -> MaterialTheme.colorScheme.error
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
