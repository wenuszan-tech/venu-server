package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.LaunchBackdrop
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AnimatedLaunchSplash(
    ownerName: String,
    onFinished: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    val iconScale = remember { Animatable(0.45f) }
    val iconAlpha = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }
    var showTitle by remember { mutableStateOf(false) }
    var showOwnerBadge by remember { mutableStateOf(false) }
    var bootStepIndex by remember { mutableIntStateOf(0) }
    var dismissed by remember { mutableStateOf(false) }

    val bootSteps = remember(ownerName) {
        listOf(
            "INIT  // Mounting hardware telemetry sensors",
            "NET   // Preparing LAN HTTP dashboard engine",
            "AI    // Binding Gemini 3.5 Flash-Lite stream",
            "READY // Welcome back, $ownerName"
        )
    }

    val infinite = rememberInfiniteTransition(label = "splash_infinite")
    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing)
        ),
        label = "radar_sweep"
    )
    val pulseRadius by infinite.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sonar_pulse"
    )
    val pulseAlpha by infinite.animateFloat(
        initialValue = 0.48f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sonar_alpha"
    )

    LaunchedEffect(Unit) {
        launch {
            iconAlpha.animateTo(1f, animationSpec = tween(380))
        }
        launch {
            iconScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            )
        }
        launch {
            progress.animateTo(1f, animationSpec = tween(durationMillis = 2200, easing = FastOutSlowInEasing))
        }

        delay(280)
        showTitle = true
        delay(220)
        showOwnerBadge = true
        delay(320)
        bootStepIndex = 1
        delay(480)
        bootStepIndex = 2
        delay(500)
        bootStepIndex = 3
        delay(460)
        if (!dismissed) {
            dismissed = true
            exitAlpha.animateTo(0f, animationSpec = tween(340))
            onFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(exitAlpha.value)
            .background(LaunchBackdrop)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (!dismissed) {
                    dismissed = true
                    onFinished()
                }
            }
            .testTag("launch_splash_container")
    ) {
        // Animated radial glow, subtle telemetry grid & rotating orbital rings
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height * 0.41f)
            val baseRadius = size.minDimension * 0.24f

            // Subtle circuit grid
            val step = 42.dp.toPx()
            val gridColor = primary.copy(alpha = 0.055f)
            var x = 0f
            while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }

            // Ambient radial glow behind emblem
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.26f),
                        secondary.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius * 2.7f
                ),
                center = center,
                radius = baseRadius * 2.7f
            )

            // Expanding sonar pulse ring
            drawCircle(
                color = primary.copy(alpha = pulseAlpha),
                radius = baseRadius * pulseRadius * 1.45f,
                center = center,
                style = Stroke(width = 2.5f)
            )

            // Static crisp orbital track
            drawCircle(
                color = primary.copy(alpha = 0.18f),
                radius = baseRadius * 1.18f,
                center = center,
                style = Stroke(width = 1.5f)
            )
            drawCircle(
                color = secondary.copy(alpha = 0.12f),
                radius = baseRadius * 1.55f,
                center = center,
                style = Stroke(width = 1f)
            )

            // Rotating glowing sweep arc
            rotate(degrees = sweepAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.68f to Color.Transparent,
                        0.90f to primary.copy(alpha = 0.65f),
                        1f to secondary
                    ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(center.x - baseRadius * 1.18f, center.y - baseRadius * 1.18f),
                    size = androidx.compose.ui.geometry.Size(baseRadius * 2.36f, baseRadius * 2.36f),
                    style = Stroke(width = 4f, cap = StrokeCap.Round)
                )
            }
        }

        // Skip affordance in top-right safe area
        Surface(
            onClick = {
                if (!dismissed) {
                    dismissed = true
                    onFinished()
                }
            },
            color = Color.White.copy(alpha = 0.08f),
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .testTag("splash_skip_button")
        ) {
            Text(
                text = stringResource(R.string.splash_skip),
                color = Color(0xFFD7ECEF),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }

        // Center Hero Brand Stack
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Glowing Venu Server Emblem
            Box(
                modifier = Modifier
                    .size(134.dp)
                    .scale(iconScale.value)
                    .alpha(iconAlpha.value)
                    .clip(RoundedCornerShape(34.dp))
                    .border(
                        width = 1.5.dp,
                        brush = Brush.linearGradient(listOf(primary, secondary)),
                        shape = RoundedCornerShape(34.dp)
                    )
                    .background(LaunchBackdrop),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.venu_server_icon_1796468156984),
                    contentDescription = stringResource(R.string.app_logo_desc),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(30.dp))

            AnimatedVisibility(
                visible = showTitle,
                enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 3 }
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.splash_title),
                        fontFamily = DisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 31.sp,
                        letterSpacing = 4.sp,
                        color = Color(0xFFEAF7F8)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.splash_tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF8AAAB0),
                        letterSpacing = 0.6.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            AnimatedVisibility(
                visible = showOwnerBadge,
                enter = fadeIn(tween(380)) + slideInVertically(tween(380)) { it / 2 }
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(primary.copy(alpha = 0.14f))
                        .border(1.dp, primary.copy(alpha = 0.45f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.owner_pill_format, ownerName),
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.5.sp,
                        letterSpacing = 0.8.sp,
                        color = Color(0xFFE6FFF7)
                    )
                }
            }

            Spacer(modifier = Modifier.height(64.dp))

            // Boot sequence terminal ticker & progress bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 360.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = bootSteps[bootStepIndex],
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        color = secondary.copy(alpha = 0.92f),
                        maxLines = 1
                    )
                    Text(
                        text = "${(progress.value * 100).toInt()}%",
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = primary
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { progress.value },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = primary,
                    trackColor = Color.White.copy(alpha = 0.10f),
                    strokeCap = StrokeCap.Round
                )
            }
        }
    }
}
