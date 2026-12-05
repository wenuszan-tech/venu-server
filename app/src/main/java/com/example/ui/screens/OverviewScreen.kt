package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DeviceVitals
import com.example.data.UserPreferences
import com.example.server.LocalFtpServer
import com.example.server.ServerAccessLog
import com.example.ui.components.RadialVitalGauge
import com.example.ui.components.TelemetrySparkline
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.FtpRuntimeState
import com.example.viewmodel.ServerRuntimeState
import java.util.Locale

@Composable
fun OverviewScreen(
    preferences: UserPreferences,
    vitals: DeviceVitals,
    ramHistory: List<Float>,
    tempHistory: List<Float>,
    serverState: ServerRuntimeState,
    ftpState: FtpRuntimeState,
    onToggleServer: () -> Unit,
    onToggleFtpServer: () -> Unit,
    onClearLogs: () -> Unit,
    onOpenDockMode: () -> Unit,
    onOpenAiWithPrompt: (String) -> Unit,
    onOpenFtp: () -> Unit,
    onOpenNetTools: () -> Unit,
    onOpenModules: () -> Unit,
    onOpenThemeSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val activePort = if (serverState.isRunning) serverState.activePort else preferences.serverPort
    val tokenQuery = if (preferences.requireAuthToken) "?token=${preferences.authToken}" else ""
    val lanUrl = "http://${vitals.lanIpAddress}:$activePort$tokenQuery"
    val localUrl = "http://127.0.0.1:$activePort$tokenQuery"
    val copiedToast = stringResource(R.string.server_copied_toast)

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
            // Identity Top Header featuring user's name "venu"
            item {
                OverviewHeader(
                    ownerName = preferences.ownerName,
                    deviceModel = vitals.deviceModel,
                    onOpenDockMode = onOpenDockMode,
                    onOpenThemeSettings = onOpenThemeSettings
                )
            }

            // Hero Server Control Card
            item {
                ServerControlHeroCard(
                    ownerName = preferences.ownerName,
                    serverState = serverState,
                    lanUrl = lanUrl,
                    lanIp = vitals.lanIpAddress,
                    activePort = activePort,
                    requireAuth = preferences.requireAuthToken,
                    enabledModulesCount = preferences.enabledModuleIds.size,
                    onToggleServer = onToggleServer,
                    onCopyUrl = {
                        clipboard.setText(AnnotatedString(lanUrl))
                        Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                    },
                    onOpenBrowser = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(localUrl))
                        runCatching { context.startActivity(intent) }
                            .onFailure {
                                clipboard.setText(AnnotatedString(localUrl))
                                Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                            }
                    }
                )
            }

            // Live FTP File Server Quick Card
            item {
                val activeFtpPort = if (ftpState.isRunning) ftpState.activePort else preferences.ftpPort
                val ftpEndpoint = if (preferences.ftpAllowAnonymous) {
                    "ftp://${vitals.lanIpAddress}:$activeFtpPort"
                } else {
                    "ftp://${preferences.ftpUsername}@${vitals.lanIpAddress}:$activeFtpPort"
                }
                FtpQuickCard(
                    ftpState = ftpState,
                    ftpEndpoint = ftpEndpoint,
                    readOnly = preferences.ftpReadOnly,
                    onToggleFtp = onToggleFtpServer,
                    onOpenFtp = onOpenFtp
                )
            }

            // Quick AI, Net Tools & Modules Action Strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            onOpenAiWithPrompt(
                                "Analyze my current Venu Server device vitals and recommend the top 4 self-hosted modules that fit comfortably on my phone."
                            )
                        },
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("overview_ask_ai_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.nav_chat),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenNetTools,
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("overview_net_tools_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Build,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.quick_net_tools),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenModules,
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                        modifier = Modifier
                            .widthIn(min = 68.dp)
                            .testTag("overview_modules_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = stringResource(R.string.nav_modules),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "${preferences.enabledModuleIds.size}",
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Section Title: Live Hardware Vitals
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.vitals_section_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "${vitals.primaryAbi} · ${vitals.cpuCores} cores",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            // Radial Gauges Row: RAM & Storage
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VitalGaugeCard(
                        title = "Memory",
                        icon = Icons.Rounded.Memory,
                        fraction = vitals.ramUsageFraction,
                        centerValue = "${(vitals.ramUsageFraction * 100).toInt()}%",
                        centerLabel = "RAM",
                        line1 = "${vitals.usedRamGbFormatted} / ${vitals.totalRamGbFormatted}",
                        line2 = "${vitals.freeRamGbFormatted} free",
                        accentIsSecondary = false,
                        modifier = Modifier.weight(1f)
                    )
                    VitalGaugeCard(
                        title = "Storage",
                        icon = Icons.Rounded.Storage,
                        fraction = vitals.storageUsageFraction,
                        centerValue = "${(vitals.storageUsageFraction * 100).toInt()}%",
                        centerLabel = "DISK",
                        line1 = String.format(
                            Locale.US,
                            "%.1f / %.1f GB",
                            vitals.usedStorageGb,
                            vitals.totalStorageGb
                        ),
                        line2 = String.format(Locale.US, "%.1f GB free", vitals.freeStorageGb),
                        accentIsSecondary = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Real Sparkline Memory & Thermal Card
            item {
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
                            Text(
                                text = "RAM Pressure Trend",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${vitals.usedRamMb} MB live",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        TelemetrySparkline(
                            values = ramHistory,
                            lineColor = MaterialTheme.colorScheme.primary,
                            minBound = 0f,
                            maxBound = 1f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CompactMetricTile(
                                icon = if (vitals.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                label = "Battery",
                                value = if (vitals.batteryPercent >= 0) "${vitals.batteryPercent}%" else "N/A",
                                sub = if (vitals.isCharging) vitals.batteryChargeSource else "On battery",
                                modifier = Modifier.weight(1f)
                            )
                            CompactMetricTile(
                                icon = Icons.Rounded.Thermostat,
                                label = "Thermal",
                                value = if (vitals.batteryTempC > 0f) {
                                    String.format(Locale.US, "%.1f°C", vitals.batteryTempC)
                                } else {
                                    "N/A"
                                },
                                sub = vitals.thermalStatusLabel,
                                modifier = Modifier.weight(1f)
                            )
                            CompactMetricTile(
                                icon = Icons.Rounded.Schedule,
                                label = "Uptime",
                                value = vitals.uptimeFormatted,
                                sub = vitals.networkInterfaceName,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (tempHistory.size > 1 && vitals.batteryTempC > 0f) {
                            Spacer(modifier = Modifier.height(10.dp))
                            TelemetrySparkline(
                                values = tempHistory,
                                lineColor = MaterialTheme.colorScheme.secondary,
                                minBound = 20f,
                                maxBound = 55f,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                            )
                        }
                    }
                }
            }

            // Live HTTP Access Logs
            item {
                AccessLogCard(
                    logs = serverState.accessLogs,
                    onClearLogs = onClearLogs
                )
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun OverviewHeader(
    ownerName: String,
    deviceModel: String,
    onOpenDockMode: () -> Unit,
    onOpenThemeSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Image(
                painter = painterResource(id = R.drawable.venu_server_icon_1796468156984),
                contentDescription = stringResource(R.string.app_logo_desc),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        onClick = onOpenThemeSettings,
                        modifier = Modifier.testTag("owner_name_badge")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = ownerName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                Text(
                    text = "${stringResource(R.string.overview_greeting_format, ownerName)} · $deviceModel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        FilledTonalIconButton(
            onClick = onOpenDockMode,
            modifier = Modifier
                .size(48.dp)
                .testTag("open_dock_mode_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Bedtime,
                contentDescription = stringResource(R.string.overview_dock_mode_desc)
            )
        }
    }
}

@Composable
private fun ServerControlHeroCard(
    ownerName: String,
    serverState: ServerRuntimeState,
    lanUrl: String,
    lanIp: String,
    activePort: Int,
    requireAuth: Boolean,
    enabledModulesCount: Int,
    onToggleServer: () -> Unit,
    onCopyUrl: () -> Unit,
    onOpenBrowser: () -> Unit
) {
    val isRunning = serverState.isRunning
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surface = MaterialTheme.colorScheme.surfaceContainer

    val borderColor by animateColorAsState(
        targetValue = if (isRunning) primary.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(320),
        label = "hero_border"
    )

    val pulse = rememberInfiniteTransition(label = "live_dot")
    val dotScale by pulse.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dot_scale"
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
                        colors = if (isRunning) {
                            listOf(
                                primary.copy(alpha = 0.16f),
                                secondary.copy(alpha = 0.08f),
                                surface
                            )
                        } else {
                            listOf(
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                                surface
                            )
                        }
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
                                if (isRunning) primary.copy(alpha = 0.18f)
                                else MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .scale(if (isRunning) dotScale else 1f)
                                .clip(CircleShape)
                                .background(if (isRunning) primary else MaterialTheme.colorScheme.outline)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isRunning) {
                                stringResource(R.string.server_status_online)
                            } else {
                                stringResource(R.string.server_status_offline)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isRunning) primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = "${ownerName}@lan:$activePort",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // LAN Address display
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Router,
                                contentDescription = null,
                                tint = if (isRunning) secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "http://$lanIp:$activePort",
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (requireAuth) "Token protection enabled" else stringResource(R.string.server_lan_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Live server metrics strip when running
                AnimatedVisibility(visible = isRunning) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ServerMiniStat("Requests", "${serverState.requestsServed}")
                        ServerMiniStat("Session", formatShortDuration(serverState.uptimeMillis))
                        ServerMiniStat("Modules", "$enabledModulesCount tracked")
                        ServerMiniStat("Auth", if (requireAuth) "Token" else "LAN Open")
                    }
                }

                // Error notice if port bind failed
                serverState.errorMessage?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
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

                // Primary Start/Stop + Copy + Open controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("toggle_server_button")
                    ) {
                        Icon(
                            imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isRunning) {
                                stringResource(R.string.server_stop_button)
                            } else {
                                stringResource(R.string.server_start_button)
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }

                    FilledTonalIconButton(
                        onClick = onCopyUrl,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("copy_server_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.server_copy_url)
                        )
                    }

                    if (isRunning) {
                        FilledTonalIconButton(
                            onClick = onOpenBrowser,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("open_server_browser_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = stringResource(R.string.server_open_browser)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerMiniStat(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun FtpQuickCard(
    ftpState: FtpRuntimeState,
    ftpEndpoint: String,
    readOnly: Boolean,
    onToggleFtp: () -> Unit,
    onOpenFtp: () -> Unit
) {
    val isRunning = ftpState.isRunning
    val accent = MaterialTheme.colorScheme.secondary
    val borderColor by animateColorAsState(
        targetValue = if (isRunning) accent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(260),
        label = "ftp_quick_border"
    )

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isRunning) accent.copy(alpha = 0.18f)
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderShared,
                            contentDescription = null,
                            tint = if (isRunning) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.ftp_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = ftpEndpoint,
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = CircleShape,
                    color = if (isRunning) accent.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isRunning) accent else MaterialTheme.colorScheme.outline)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (isRunning) {
                                stringResource(R.string.ftp_status_online)
                            } else {
                                stringResource(R.string.ftp_status_offline)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isRunning) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val statsLine = if (isRunning) {
                    "${ftpState.totalFileCount} files · ↑ ${LocalFtpServer.formatBytes(ftpState.bytesUploaded)} · ↓ ${LocalFtpServer.formatBytes(ftpState.bytesDownloaded)}"
                } else {
                    "${ftpState.totalFileCount} files shared · ${LocalFtpServer.formatBytes(ftpState.totalStorageBytes)}" +
                        if (readOnly) " · Read-only" else ""
                }
                Text(
                    text = statsLine,
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            ftpState.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onToggleFtp,
                    shape = MaterialTheme.shapes.small,
                    colors = if (isRunning) {
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    } else {
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("overview_toggle_ftp_button")
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isRunning) {
                            stringResource(R.string.ftp_stop_button)
                        } else {
                            stringResource(R.string.ftp_start_button)
                        },
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onOpenFtp,
                    shape = MaterialTheme.shapes.small,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("overview_open_ftp_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderShared,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.nav_ftp) + " & Files",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun VitalGaugeCard(
    title: String,
    icon: ImageVector,
    fraction: Float,
    centerValue: String,
    centerLabel: String,
    line1: String,
    line2: String,
    accentIsSecondary: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = if (accentIsSecondary) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            RadialVitalGauge(
                fraction = fraction,
                valueText = centerValue,
                labelText = centerLabel,
                accentColor = accent,
                sizeDp = 86.dp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = line1,
                fontFamily = MonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = line2,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CompactMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AccessLogCard(
    logs: List<ServerAccessLog>,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.logs_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (logs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearLogs,
                        modifier = Modifier.testTag("clear_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.logs_clear))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (logs.isEmpty()) {
                Text(
                    text = stringResource(R.string.logs_empty),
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
                    logs.take(10).forEach { entry ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${entry.timestamp} ${entry.method} ${entry.path}",
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${entry.statusCode}",
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    entry.statusCode in 200..299 -> MaterialTheme.colorScheme.primary
                                    entry.statusCode in 400..499 -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.secondary
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatShortDuration(ms: Long): String {
    val secs = (ms / 1000L).coerceAtLeast(0L)
    val h = secs / 3600
    val m = (secs % 3600) / 60
    val s = secs % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m ${s}s"
}
