package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "venu_server_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
    OLED("OLED Black")
}

enum class AccentPalette(val label: String, val subtitle: String, val previewHex: Long) {
    FOREST("Forest", "Emerald & Cyan", 0xFF10B981),
    OCEAN("Ocean", "Cyan & Sky", 0xFF06B6D4),
    AMBER("Terminal", "Amber & Gold", 0xFFF59E0B),
    CRIMSON("Crimson", "Ruby & Rose", 0xFFF43F5E),
    VIOLET("Nebula", "Violet & Indigo", 0xFF8B5CF6),
    DYNAMIC("Wallpaper", "Material You (12+)", 0xFF38BDF8)
}

enum class FontScaleOption(val label: String, val multiplier: Float) {
    COMPACT("Compact", 0.92f),
    STANDARD("Standard", 1.0f),
    LARGE("Large", 1.12f)
}

enum class CornerStyle(val label: String, val cardDp: Int, val chipDp: Int) {
    SHARP("Crisp", 10, 6),
    BALANCED("Balanced", 18, 12),
    SOFT("Soft", 26, 18)
}

enum class AiModelChoice(val label: String, val modelId: String, val badge: String) {
    FLASH_LITE_35("Gemini 3.5 Flash-Lite", "gemini-3.5-flash-lite", "Ultra Fast"),
    HYDROGEN_4("Gemini 4 Hydrogen", "gemini-4-hydrogen", "Deep")
}

data class UserPreferences(
    val ownerName: String = "venu",
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentPalette: AccentPalette = AccentPalette.FOREST,
    val fontScale: FontScaleOption = FontScaleOption.STANDARD,
    val cornerStyle: CornerStyle = CornerStyle.BALANCED,
    val showSplashAnimation: Boolean = true,
    val serverPort: Int = 8800,
    val requireAuthToken: Boolean = false,
    val authToken: String = "venu-4920",
    val includeVitalsInAi: Boolean = true,
    val aiModel: AiModelChoice = AiModelChoice.FLASH_LITE_35,
    val geminiApiKey: String = "",
    val dockRedNightMode: Boolean = false,
    val dockOledDrift: Boolean = true,
    val enabledModuleIds: Set<String> = setOf("dashboard", "ftp", "caddy", "ssh", "jellyfin", "syncthing", "tailscale"),
    val ftpPort: Int = 2121,
    val ftpUsername: String = "venu",
    val ftpPassword: String = "venu-2121",
    val ftpAllowAnonymous: Boolean = false,
    val ftpReadOnly: Boolean = false
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val OWNER_NAME = stringPreferencesKey("owner_name")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val FONT_SCALE = stringPreferencesKey("font_scale")
        val CORNER_STYLE = stringPreferencesKey("corner_style")
        val SHOW_SPLASH = booleanPreferencesKey("show_splash_animation")
        val SERVER_PORT = intPreferencesKey("server_port")
        val REQUIRE_AUTH = booleanPreferencesKey("require_auth_token")
        val AUTH_TOKEN = stringPreferencesKey("auth_token")
        val INCLUDE_VITALS_AI = booleanPreferencesKey("include_vitals_in_ai")
        val AI_MODEL = stringPreferencesKey("ai_model")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val DOCK_RED_NIGHT = booleanPreferencesKey("dock_red_night")
        val DOCK_OLED_DRIFT = booleanPreferencesKey("dock_oled_drift")
        val ENABLED_MODULES = stringSetPreferencesKey("enabled_modules")
        val FTP_PORT = intPreferencesKey("ftp_port")
        val FTP_USERNAME = stringPreferencesKey("ftp_username")
        val FTP_PASSWORD = stringPreferencesKey("ftp_password")
        val FTP_ALLOW_ANON = booleanPreferencesKey("ftp_allow_anonymous")
        val FTP_READ_ONLY = booleanPreferencesKey("ftp_read_only")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            ownerName = prefs[Keys.OWNER_NAME]?.takeIf { it.isNotBlank() } ?: "venu",
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            accentPalette = prefs[Keys.ACCENT_PALETTE]?.let { runCatching { AccentPalette.valueOf(it) }.getOrNull() }
                ?: AccentPalette.FOREST,
            fontScale = prefs[Keys.FONT_SCALE]?.let { runCatching { FontScaleOption.valueOf(it) }.getOrNull() }
                ?: FontScaleOption.STANDARD,
            cornerStyle = prefs[Keys.CORNER_STYLE]?.let { runCatching { CornerStyle.valueOf(it) }.getOrNull() }
                ?: CornerStyle.BALANCED,
            showSplashAnimation = prefs[Keys.SHOW_SPLASH] ?: true,
            serverPort = (prefs[Keys.SERVER_PORT] ?: 8800).coerceIn(1024, 65535),
            requireAuthToken = prefs[Keys.REQUIRE_AUTH] ?: false,
            authToken = prefs[Keys.AUTH_TOKEN] ?: "venu-4920",
            includeVitalsInAi = prefs[Keys.INCLUDE_VITALS_AI] ?: true,
            aiModel = prefs[Keys.AI_MODEL]?.let { runCatching { AiModelChoice.valueOf(it) }.getOrNull() }
                ?: AiModelChoice.FLASH_LITE_35,
            geminiApiKey = prefs[Keys.GEMINI_API_KEY]?.trim().orEmpty(),
            dockRedNightMode = prefs[Keys.DOCK_RED_NIGHT] ?: false,
            dockOledDrift = prefs[Keys.DOCK_OLED_DRIFT] ?: true,
            enabledModuleIds = prefs[Keys.ENABLED_MODULES]
                ?: setOf("dashboard", "ftp", "caddy", "ssh", "jellyfin", "syncthing", "tailscale"),
            ftpPort = (prefs[Keys.FTP_PORT] ?: 2121).coerceIn(1024, 65535),
            ftpUsername = prefs[Keys.FTP_USERNAME]?.takeIf { it.isNotBlank() } ?: "venu",
            ftpPassword = prefs[Keys.FTP_PASSWORD]?.takeIf { it.isNotBlank() } ?: "venu-2121",
            ftpAllowAnonymous = prefs[Keys.FTP_ALLOW_ANON] ?: false,
            ftpReadOnly = prefs[Keys.FTP_READ_ONLY] ?: false
        )
    }

    suspend fun setOwnerName(name: String) {
        val cleaned = name.trim().take(28).ifBlank { "venu" }
        context.dataStore.edit { it[Keys.OWNER_NAME] = cleaned }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentPalette(palette: AccentPalette) {
        context.dataStore.edit { it[Keys.ACCENT_PALETTE] = palette.name }
    }

    suspend fun setFontScale(scale: FontScaleOption) {
        context.dataStore.edit { it[Keys.FONT_SCALE] = scale.name }
    }

    suspend fun setCornerStyle(style: CornerStyle) {
        context.dataStore.edit { it[Keys.CORNER_STYLE] = style.name }
    }

    suspend fun setShowSplashAnimation(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_SPLASH] = enabled }
    }

    suspend fun setServerPort(port: Int) {
        context.dataStore.edit { it[Keys.SERVER_PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun setRequireAuthToken(required: Boolean) {
        context.dataStore.edit { it[Keys.REQUIRE_AUTH] = required }
    }

    suspend fun regenerateAuthToken(): String {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        val suffix = buildString {
            repeat(6) { append(chars[random.nextInt(chars.length)]) }
        }
        val token = "venu-$suffix"
        context.dataStore.edit { it[Keys.AUTH_TOKEN] = token }
        return token
    }

    suspend fun setIncludeVitalsInAi(include: Boolean) {
        context.dataStore.edit { it[Keys.INCLUDE_VITALS_AI] = include }
    }

    suspend fun setAiModel(choice: AiModelChoice) {
        context.dataStore.edit { it[Keys.AI_MODEL] = choice.name }
    }

    suspend fun setGeminiApiKey(apiKey: String) {
        val cleaned = apiKey.trim().take(256)
        context.dataStore.edit { prefs ->
            if (cleaned.isEmpty()) {
                prefs.remove(Keys.GEMINI_API_KEY)
            } else {
                prefs[Keys.GEMINI_API_KEY] = cleaned
            }
        }
    }

    suspend fun setDockRedNightMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DOCK_RED_NIGHT] = enabled }
    }

    suspend fun setDockOledDrift(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DOCK_OLED_DRIFT] = enabled }
    }

    suspend fun toggleModuleEnabled(moduleId: String) {
        if (moduleId == "dashboard" || moduleId == "ftp") return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.ENABLED_MODULES]
                ?: setOf("dashboard", "ftp", "caddy", "ssh", "jellyfin", "syncthing", "tailscale")
            val updated = if (moduleId in current) current - moduleId else current + moduleId
            prefs[Keys.ENABLED_MODULES] = updated
        }
    }

    suspend fun setFtpPort(port: Int) {
        context.dataStore.edit { it[Keys.FTP_PORT] = port.coerceIn(1024, 65535) }
    }

    suspend fun setFtpCredentials(username: String, password: String) {
        val cleanUser = username.trim().take(32).ifBlank { "venu" }
        val cleanPass = password.trim().take(48).ifBlank { "venu-2121" }
        context.dataStore.edit {
            it[Keys.FTP_USERNAME] = cleanUser
            it[Keys.FTP_PASSWORD] = cleanPass
        }
    }

    suspend fun regenerateFtpPassword(): String {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        val random = SecureRandom()
        val suffix = buildString {
            repeat(8) { append(chars[random.nextInt(chars.length)]) }
        }
        val pass = "vs-$suffix"
        context.dataStore.edit { it[Keys.FTP_PASSWORD] = pass }
        return pass
    }

    suspend fun setFtpAllowAnonymous(allow: Boolean) {
        context.dataStore.edit { it[Keys.FTP_ALLOW_ANON] = allow }
    }

    suspend fun setFtpReadOnly(readOnly: Boolean) {
        context.dataStore.edit { it[Keys.FTP_READ_ONLY] = readOnly }
    }

    suspend fun resetThemeDefaults() {
        context.dataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = ThemeMode.DARK.name
            prefs[Keys.ACCENT_PALETTE] = AccentPalette.FOREST.name
            prefs[Keys.FONT_SCALE] = FontScaleOption.STANDARD.name
            prefs[Keys.CORNER_STYLE] = CornerStyle.BALANCED.name
            prefs[Keys.SHOW_SPLASH] = true
        }
    }
}
