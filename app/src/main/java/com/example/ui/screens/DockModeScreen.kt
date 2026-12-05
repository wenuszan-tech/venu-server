package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.ScreenRotationAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.DeviceVitals
import com.example.data.UserPreferences
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.DockNightRed
import com.example.ui.theme.DockNightRedDim
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.OledBg
import com.example.viewmodel.ServerRuntimeState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DockModeScreen(
    preferences: UserPreferences,
    vitals: DeviceVitals,
    serverState: ServerRuntimeState,
    onToggleRedNight: (Boolean) -> Unit,
    onToggleOledDrift: (Boolean) -> Unit,
    onExit: () -> Unit
) {
    BackHandler(onBack = onExit)

    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var driftStep by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    LaunchedEffect(preferences.dockOledDrift) {
        if (!preferences.dockOledDrift) {
            driftStep = 0
            return@LaunchedEffect
        }
        while (true) {
            delay(12_000L)
            driftStep = (driftStep + 1) % 6
        }
    }

    val driftTarget = when (driftStep) {
        1 -> IntOffset(14, -10)
        2 -> IntOffset(-12, -8)
        3 -> IntOffset(-14, 12)
        4 -> IntOffset(10, 14)
        5 -> IntOffset(0, -14)
        else -> IntOffset.Zero
    }
    val driftOffset by animateIntOffsetAsState(
        targetValue = if (preferences.dockOledDrift) driftTarget else IntOffset.Zero,
        animationSpec = tween(durationMillis = 2200),
        label = "oled_drift"
    )

    val redMode = preferences.dockRedNightMode
    val fgPrimary = if (redMode) DockNightRed else MaterialTheme.colorScheme.primary
    val fgMain = if (redMode) DockNightRed else Color(0xFFEAF7F8)
    val fgMuted = if (redMode) DockNightRedDim else Color(0xFF7D9BA1)
    val tileBorder = if (redMode) DockNightRedDim.copy(alpha = 0.5f) else fgPrimary.copy(alpha = 0.28f)

    val timeStr = remember(nowMillis / 1000L) {
        SimpleDateFormat("HH:mm", Locale.US).format(Date(nowMillis))
    }
    val secondsStr = remember(nowMillis / 1000L) {
        SimpleDateFormat(":ss", Locale.US).format(Date(nowMillis))
    }
    val dateStr = remember(nowMillis / 60_000L) {
        SimpleDateFormat("EEEE, MMM d", Locale.US).format(Date(nowMillis))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
            .testTag("dock_mode_screen")
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (serverState.isRunning) fgPrimary else fgMuted)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "VENU SERVER · ${preferences.ownerName.uppercase(Locale.US)}",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = fgMuted
                )
            }

            IconButton(
                onClick = onExit,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("dock_exit_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.dock_exit_desc),
                    tint = fgMuted
                )
            }
        }

        // Center Drifting Standby Clock + Live Vitals Tiles
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .offset { driftOffset },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = timeStr,
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 78.sp,
                    letterSpacing = (-2).sp,
                    color = fgMain
                )
                Text(
                    text = secondsStr,
                    fontFamily = MonoFontFamily,
                    fontSize = 24.sp,
                    color = fgPrimary,
                    modifier = Modifier.padding(bottom = 14.dp, start = 4.dp)
                )
            }

            Text(
                text = dateStr.uppercase(Locale.US),
                fontFamily = MonoFontFamily,
                letterSpacing = 2.sp,
                style = MaterialTheme.typography.labelLarge,
                color = fgMuted
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DockTile(
                    label = "HTTP",
                    value = if (serverState.isRunning) ":${serverState.activePort}" else "OFF",
                    valueColor = if (serverState.isRunning) fgPrimary else fgMuted,
                    mutedColor = fgMuted,
                    borderColor = tileBorder,
                    modifier = Modifier.weight(1f)
                )
                DockTile(
                    label = "RAM",
                    value = "${(vitals.ramUsageFraction * 100).toInt()}%",
                    valueColor = fgMain,
                    mutedColor = fgMuted,
                    borderColor = tileBorder,
                    modifier = Modifier.weight(1f)
                )
                DockTile(
                    label = "BAT",
                    value = if (vitals.batteryPercent >= 0) "${vitals.batteryPercent}%" else "N/A",
                    valueColor = fgMain,
                    mutedColor = fgMuted,
                    borderColor = tileBorder,
                    modifier = Modifier.weight(1f)
                )
                DockTile(
                    label = "TEMP",
                    value = if (vitals.batteryTempC > 0f) String.format(Locale.US, "%.0f°", vitals.batteryTempC) else "--",
                    valueColor = fgMain,
                    mutedColor = fgMuted,
                    borderColor = tileBorder,
                    modifier = Modifier.weight(1f)
                )
            }

            if (serverState.isRunning) {
                Text(
                    text = "http://${vitals.lanIpAddress}:${serverState.activePort}  ·  ${serverState.requestsServed} reqs",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = fgMuted
                )
            }
        }

        // Bottom Care Toggles
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilterChip(
                selected = preferences.dockRedNightMode,
                onClick = { onToggleRedNight(!preferences.dockRedNightMode) },
                leadingIcon = { Icon(Icons.Rounded.Nightlight, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(stringResource(R.string.dock_night_mode)) },
                colors = FilterChipDefaults.filterChipColors(
                    labelColor = fgMuted,
                    selectedLabelColor = fgPrimary,
                    selectedLeadingIconColor = fgPrimary,
                    selectedContainerColor = fgPrimary.copy(alpha = 0.14f)
                ),
                modifier = Modifier.testTag("dock_red_night_chip")
            )
            FilterChip(
                selected = preferences.dockOledDrift,
                onClick = { onToggleOledDrift(!preferences.dockOledDrift) },
                leadingIcon = { Icon(Icons.Rounded.ScreenRotationAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(stringResource(R.string.dock_oled_drift)) },
                colors = FilterChipDefaults.filterChipColors(
                    labelColor = fgMuted,
                    selectedLabelColor = fgPrimary,
                    selectedLeadingIconColor = fgPrimary,
                    selectedContainerColor = fgPrimary.copy(alpha = 0.14f)
                ),
                modifier = Modifier.testTag("dock_oled_drift_chip")
            )
        }
    }
}

@Composable
private fun DockTile(
    label: String,
    value: String,
    valueColor: Color,
    mutedColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF06090A),
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                fontFamily = MonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = mutedColor
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = valueColor,
                maxLines = 1
            )
        }
    }
}
