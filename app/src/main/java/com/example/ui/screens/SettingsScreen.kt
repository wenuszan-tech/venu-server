package com.example.ui.screens

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsEthernet
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.ai.GeminiChatService
import com.example.ai.ensureFirebaseInitialized
import com.example.data.AccentPalette
import com.example.data.AiModelChoice
import com.example.data.CornerStyle
import com.example.data.FontScaleOption
import com.example.data.ThemeMode
import com.example.data.UserPreferences
import com.example.ui.theme.MonoFontFamily

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    onSetOwnerName: (String) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccentPalette: (AccentPalette) -> Unit,
    onSetFontScale: (FontScaleOption) -> Unit,
    onSetCornerStyle: (CornerStyle) -> Unit,
    onSetShowSplash: (Boolean) -> Unit,
    onReplaySplash: () -> Unit,
    onSetServerPort: (Int) -> Unit,
    onSetRequireAuth: (Boolean) -> Unit,
    onRegenerateToken: () -> Unit,
    onSetAiModel: (AiModelChoice) -> Unit,
    onSetGeminiApiKey: (String) -> Unit,
    onSetIncludeVitalsInAi: (Boolean) -> Unit,
    onResetTheme: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var ownerDraft by remember { mutableStateOf(preferences.ownerName) }
    var portDraft by remember { mutableStateOf(preferences.serverPort.toString()) }
    var apiKeyDraft by remember { mutableStateOf(preferences.geminiApiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    val hasBuildApiKey = remember { GeminiChatService.buildConfigApiKey() != null }
    val hasFirebaseReady = remember(context) { ensureFirebaseInitialized(context) != null }

    LaunchedEffect(preferences.ownerName) { ownerDraft = preferences.ownerName }
    LaunchedEffect(preferences.serverPort) { portDraft = preferences.serverPort.toString() }
    LaunchedEffect(preferences.geminiApiKey) { apiKeyDraft = preferences.geminiApiKey }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.settings_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = {
                            onResetTheme()
                            Toast.makeText(context, "Theme reset to Forest Dark", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("settings_reset_theme_button")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.settings_reset_theme))
                    }
                }
            }

            // Live Interactive Theme Preview Banner
            item {
                ThemeLivePreviewCard(preferences = preferences)
            }

            // UI Theme Studio: Appearance Mode
            item {
                SettingsCard(title = "Appearance Mode", icon = Icons.Rounded.DarkMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = preferences.themeMode == mode
                            Surface(
                                onClick = { onSetThemeMode(mode) },
                                shape = MaterialTheme.shapes.small,
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("theme_mode_${mode.name.lowercase()}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                    Text(
                                        text = if (mode == ThemeMode.OLED) "OLED" else mode.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // UI Theme Studio: Accent Palette Swatches
            item {
                SettingsCard(title = "Accent Palette", icon = Icons.Rounded.ColorLens) {
                    val palettes = AccentPalette.entries.filter {
                        it != AccentPalette.DYNAMIC || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        palettes.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowItems.forEach { palette ->
                                    val selected = preferences.accentPalette == palette
                                    PaletteSwatchTile(
                                        palette = palette,
                                        selected = selected,
                                        onClick = { onSetAccentPalette(palette) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (rowItems.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // Typography Scale & Corner Style
            item {
                SettingsCard(title = "Layout & Typography", icon = Icons.Rounded.FormatSize) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Text size",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FontScaleOption.entries.forEach { opt ->
                                FilterChip(
                                    selected = preferences.fontScale == opt,
                                    onClick = { onSetFontScale(opt) },
                                    label = { Text(opt.label) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("font_scale_${opt.name.lowercase()}")
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.RoundedCorner,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Card corner style",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CornerStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = preferences.cornerStyle == style,
                                    onClick = { onSetCornerStyle(style) },
                                    label = { Text(style.label) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("corner_style_${style.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // Launch Animation Settings + Instant Replay
            item {
                SettingsCard(title = "Opening Animation", icon = Icons.Rounded.PlayCircle) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Show boot animation on launch",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Animated radar emblem & ${preferences.ownerName} greeting",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = preferences.showSplashAnimation,
                                onCheckedChange = onSetShowSplash,
                                modifier = Modifier.testTag("settings_splash_switch")
                            )
                        }
                        FilledTonalButton(
                            onClick = onReplaySplash,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_replay_splash_button")
                        ) {
                            Icon(Icons.Rounded.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.settings_replay_splash))
                        }
                    }
                }
            }

            // Owner Identity ("venu")
            item {
                SettingsCard(title = "Owner Identity", icon = Icons.Rounded.Person) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = ownerDraft,
                            onValueChange = { ownerDraft = it.take(28) },
                            label = { Text("Display name") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_owner_input")
                        )
                        Button(
                            onClick = {
                                onSetOwnerName(ownerDraft)
                                Toast.makeText(context, "Saved owner name", Toast.LENGTH_SHORT).show()
                            },
                            enabled = ownerDraft.isNotBlank() && ownerDraft.trim() != preferences.ownerName,
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("settings_save_owner_button")
                        ) {
                            Text(stringResource(R.string.settings_save))
                        }
                    }
                }
            }

            // Gemini AI Assistant Config
            item {
                SettingsCard(title = "Gemini AI Engine", icon = Icons.Rounded.AutoAwesome) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AiModelChoice.entries.forEach { choice ->
                            val selected = preferences.aiModel == choice
                            Surface(
                                onClick = { onSetAiModel(choice) },
                                shape = MaterialTheme.shapes.small,
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_ai_${choice.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = choice.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${choice.modelId} · ${choice.badge}",
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Share live vitals with Gemini", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Sends RAM, storage, battery & IP context for smarter answers",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = preferences.includeVitalsInAi,
                                onCheckedChange = onSetIncludeVitalsInAi,
                                modifier = Modifier.testTag("settings_ai_vitals_switch")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        val hasCustomKey = GeminiChatService.isUsableApiKey(preferences.geminiApiKey)
                        val modeLabel = when {
                            hasCustomKey -> stringResource(R.string.settings_ai_mode_custom_key)
                            hasBuildApiKey -> stringResource(R.string.settings_ai_mode_build_key)
                            hasFirebaseReady -> stringResource(R.string.settings_ai_mode_firebase)
                            else -> stringResource(R.string.settings_ai_mode_missing)
                        }
                        val isConfigured = hasCustomKey || hasBuildApiKey || hasFirebaseReady

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.settings_gemini_key_label),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (isConfigured) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = modeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isConfigured) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = { apiKeyDraft = it.replace("\n", "").take(256) },
                            label = { Text(stringResource(R.string.settings_gemini_key_label)) },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.settings_gemini_key_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                IconButton(
                                    onClick = { showApiKey = !showApiKey },
                                    modifier = Modifier.testTag("settings_toggle_gemini_key_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = stringResource(R.string.settings_toggle_key_visibility)
                                    )
                                }
                            },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_gemini_key_input")
                        )

                        val savedMsg = stringResource(R.string.settings_gemini_key_saved)
                        val clearedMsg = stringResource(R.string.settings_gemini_key_cleared)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    onSetGeminiApiKey(apiKeyDraft)
                                    Toast.makeText(
                                        context,
                                        if (apiKeyDraft.isBlank()) clearedMsg else savedMsg,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                enabled = apiKeyDraft.trim() != preferences.geminiApiKey.trim(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_save_gemini_key_button")
                            ) {
                                Text(stringResource(R.string.settings_save))
                            }
                            if (preferences.geminiApiKey.isNotEmpty() || apiKeyDraft.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        apiKeyDraft = ""
                                        onSetGeminiApiKey("")
                                        Toast.makeText(context, clearedMsg, Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("settings_clear_gemini_key_button")
                                ) {
                                    Text(stringResource(R.string.settings_clear))
                                }
                            }
                        }

                        Text(
                            text = stringResource(R.string.settings_gemini_key_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Embedded HTTP Server Settings
            item {
                SettingsCard(title = "HTTP Server & Security", icon = Icons.Rounded.SettingsEthernet) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = portDraft,
                                onValueChange = { portDraft = it.filter(Char::isDigit).take(5) },
                                label = { Text("Dashboard port (1024–65535)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_port_input")
                            )
                            val parsed = portDraft.toIntOrNull()
                            val validPort = parsed != null && parsed in 1024..65535 && parsed != preferences.serverPort
                            Button(
                                onClick = {
                                    parsed?.let {
                                        onSetServerPort(it)
                                        Toast.makeText(context, "Port updated to $it", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                enabled = validPort,
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("settings_save_port_button")
                            ) {
                                Text(stringResource(R.string.settings_save))
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text("Require dashboard access token", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "Protects / and /api/* with Bearer or ?token=",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = preferences.requireAuthToken,
                                onCheckedChange = onSetRequireAuth,
                                modifier = Modifier.testTag("settings_auth_switch")
                            )
                        }

                        if (preferences.requireAuthToken) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = preferences.authToken,
                                        fontFamily = MonoFontFamily,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Row {
                                        IconButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(preferences.authToken))
                                                Toast.makeText(context, "Token copied", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.testTag("settings_copy_token_button")
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy token")
                                        }
                                        IconButton(
                                            onClick = onRegenerateToken,
                                            modifier = Modifier.testTag("settings_regen_token_button")
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate token")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Venu Server v1.0 · Crafted for ${preferences.ownerName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Powered by Firebase AI Logic (${preferences.aiModel.modelId})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun ThemeLivePreviewCard(preferences: UserPreferences) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surface = MaterialTheme.colorScheme.surfaceContainer

    Surface(
        shape = MaterialTheme.shapes.large,
        color = surface,
        border = BorderStroke(1.2.dp, primary.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(primary.copy(alpha = 0.16f), secondary.copy(alpha = 0.10f), surface)
                    )
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "LIVE THEME PREVIEW",
                    style = MaterialTheme.typography.labelSmall,
                    color = primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${preferences.ownerName}'s Venu Server",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${preferences.themeMode.label} · ${preferences.accentPalette.label} · ${preferences.cornerStyle.label} · ${preferences.fontScale.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(primary)
                        .border(2.dp, surface, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(secondary)
                        .border(2.dp, surface, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun PaletteSwatchTile(
    palette: AccentPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatchColor = Color(palette.previewHex)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .testTag("accent_palette_${palette.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(swatchColor),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Active palette",
                        tint = Color.Black,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = palette.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = palette.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}
