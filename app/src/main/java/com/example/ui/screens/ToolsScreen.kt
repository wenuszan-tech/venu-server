package com.example.ui.screens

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Http
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.server.NetworkToolResult
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.ToolsUiState

private enum class ActiveToolTab(val label: String, val icon: ImageVector) {
    HTTP("HTTP Check", Icons.Rounded.Http),
    DNS("DNS Lookup", Icons.Rounded.Dns),
    PORT("TCP Port", Icons.Rounded.Lan),
    WOL("Wake on LAN", Icons.Rounded.PowerSettingsNew)
}

@Composable
fun ToolsScreen(
    serverPort: Int,
    toolsState: ToolsUiState,
    onRunDns: (String) -> Unit,
    onRunHttp: (String) -> Unit,
    onRunTcpProbe: (String, Int) -> Unit,
    onRunWakeOnLan: (String, String) -> Unit,
    onClearResults: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var activeTab by rememberSaveable { mutableStateOf(ActiveToolTab.HTTP) }
    var httpUrl by rememberSaveable { mutableStateOf("http://127.0.0.1:$serverPort/health") }
    var dnsHost by rememberSaveable { mutableStateOf("dns.google") }
    var tcpHost by rememberSaveable { mutableStateOf("127.0.0.1") }
    var tcpPortText by rememberSaveable { mutableStateOf(serverPort.toString()) }
    var wolMac by rememberSaveable { mutableStateOf("") }
    var wolBroadcast by rememberSaveable { mutableStateOf("255.255.255.255") }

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (onBack != null) {
                        FilledTonalIconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("tools_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.nav_overview)
                            )
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.tools_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.tools_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ActiveToolTab.entries) { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            leadingIcon = {
                                Icon(tab.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("tool_tab_${tab.name.lowercase()}")
                        )
                    }
                }
            }

            item {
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
                        when (activeTab) {
                            ActiveToolTab.HTTP -> {
                                Text("HTTP / Health Probe", style = MaterialTheme.typography.titleMedium)
                                OutlinedTextField(
                                    value = httpUrl,
                                    onValueChange = { httpUrl = it },
                                    label = { Text("Endpoint URL") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("tool_http_url_input")
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val localHealth = "http://127.0.0.1:$serverPort/health"
                                            httpUrl = localHealth
                                            onRunHttp(localHealth)
                                        },
                                        enabled = !toolsState.isRunning,
                                        modifier = Modifier.testTag("tool_http_local_button")
                                    ) {
                                        Text("Self /health")
                                    }
                                    Button(
                                        onClick = { onRunHttp(httpUrl) },
                                        enabled = !toolsState.isRunning && httpUrl.isNotBlank(),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("tool_http_run_button")
                                    ) {
                                        RunButtonLabel(toolsState.isRunning, "Run HTTP Check")
                                    }
                                }
                            }

                            ActiveToolTab.DNS -> {
                                Text("DNS Record Lookup", style = MaterialTheme.typography.titleMedium)
                                OutlinedTextField(
                                    value = dnsHost,
                                    onValueChange = { dnsHost = it },
                                    label = { Text("Hostname (e.g. cloudflare.com)") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("tool_dns_host_input")
                                )
                                Button(
                                    onClick = { onRunDns(dnsHost) },
                                    enabled = !toolsState.isRunning && dnsHost.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("tool_dns_run_button")
                                ) {
                                    RunButtonLabel(toolsState.isRunning, "Resolve Hostname")
                                }
                            }

                            ActiveToolTab.PORT -> {
                                Text("TCP Port Reachability", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedTextField(
                                        value = tcpHost,
                                        onValueChange = { tcpHost = it },
                                        label = { Text("Host / IP") },
                                        singleLine = true,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .testTag("tool_tcp_host_input")
                                    )
                                    OutlinedTextField(
                                        value = tcpPortText,
                                        onValueChange = { tcpPortText = it.filter(Char::isDigit).take(5) },
                                        label = { Text("Port") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier
                                            .weight(0.7f)
                                            .testTag("tool_tcp_port_input")
                                    )
                                }
                                Button(
                                    onClick = { onRunTcpProbe(tcpHost, tcpPortText.toIntOrNull() ?: 0) },
                                    enabled = !toolsState.isRunning && tcpHost.isNotBlank() && tcpPortText.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("tool_tcp_run_button")
                                ) {
                                    RunButtonLabel(toolsState.isRunning, "Probe TCP Port")
                                }
                            }

                            ActiveToolTab.WOL -> {
                                Text("Wake on LAN Magic Packet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Broadcasts a 102-byte UDP magic packet on port 9 to wake a sleeping PC on the same LAN.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = wolMac,
                                    onValueChange = { wolMac = it },
                                    label = { Text("Target MAC (AA:BB:CC:DD:EE:FF)") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("tool_wol_mac_input")
                                )
                                OutlinedTextField(
                                    value = wolBroadcast,
                                    onValueChange = { wolBroadcast = it },
                                    label = { Text("Broadcast IP") },
                                    singleLine = true,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("tool_wol_broadcast_input")
                                )
                                Button(
                                    onClick = { onRunWakeOnLan(wolMac, wolBroadcast) },
                                    enabled = !toolsState.isRunning && wolMac.isNotBlank(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("tool_wol_run_button")
                                ) {
                                    RunButtonLabel(toolsState.isRunning, "Send Magic Packet")
                                }
                            }
                        }
                    }
                }
            }

            item {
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
                            text = stringResource(R.string.tools_results_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    if (toolsState.results.isNotEmpty()) {
                        TextButton(
                            onClick = onClearResults,
                            modifier = Modifier.testTag("tools_clear_results_button")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.logs_clear))
                        }
                    }
                }
            }

            if (toolsState.results.isEmpty()) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.tools_results_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(toolsState.results) { res ->
                    ToolResultCard(res)
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun RunButtonLabel(isRunning: Boolean, label: String) {
    if (isRunning) {
        CircularProgressIndicator(
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text("Running…")
    } else {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ToolResultCard(result: NetworkToolResult) {
    val accent = if (result.success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (result.success) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${result.toolName} · ${result.target}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "${result.latencyMs} ms",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }

            Text(
                text = result.summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (result.details.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    result.details.forEach { line ->
                        Text(
                            text = line,
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}
