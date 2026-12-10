package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.RadioChannel
import com.example.data.Transmission
import com.example.ui.PttStatus
import com.example.ui.theme.GunmetalElevated
import com.example.ui.theme.GunmetalHigher
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.OledBlack
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.PhosphorGreenContainer
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalOrangeBright
import com.example.ui.theme.SignalOrangeContainer
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.TelemetryAmber
import com.example.ui.theme.TitaniumWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sin

@Composable
fun SpeakerGrilleHeader(
    pttStatus: PttStatus,
    callsign: String,
    modifier: Modifier = Modifier
) {
    val ledColor by animateColorAsState(
        targetValue = when (pttStatus) {
            is PttStatus.Transmitting, is PttStatus.Connecting -> SignalOrange
            is PttStatus.Receiving -> PhosphorGreen
            is PttStatus.Busy -> TelemetryAmber
            PttStatus.Idle -> SlateMuted.copy(alpha = 0.45f)
        },
        label = "ledColor"
    )
    val statusText = when (pttStatus) {
        is PttStatus.Transmitting -> "TX LIVE"
        is PttStatus.Connecting -> "TX SYNC"
        is PttStatus.Receiving -> "RX ACTIVE"
        is PttStatus.Busy -> "FLOOR BUSY"
        PttStatus.Idle -> "STANDBY"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // LED Status Indicator
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(ledColor)
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = if (pttStatus == PttStatus.Idle) SlateMuted else ledColor
            )
        }

        // Perforated hardware speaker grille pattern
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .padding(horizontal = 16.dp)
        ) {
            val cols = 14
            val rows = 2
            val spacingX = size.width / cols
            val spacingY = size.height / (rows + 1)
            for (r in 1..rows) {
                for (c in 0 until cols) {
                    drawCircle(
                        color = Color(0xFF2B323B),
                        radius = 1.8.dp.toPx(),
                        center = Offset(
                            x = c * spacingX + spacingX / 2f,
                            y = r * spacingY
                        )
                    )
                }
            }
        }

        // Unit Callsign Badge
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = GunmetalElevated,
            border = BorderStroke(1.dp, HairlineBorder)
        ) {
            Text(
                text = callsign.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = TitaniumWhite,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun OledSignalDisplay(
    channel: RadioChannel?,
    pttStatus: PttStatus,
    liveAmplitude: Float,
    modifier: Modifier = Modifier
) {
    val activeAccent by animateColorAsState(
        targetValue = when (pttStatus) {
            is PttStatus.Transmitting, is PttStatus.Connecting -> SignalOrange
            is PttStatus.Receiving -> PhosphorGreen
            is PttStatus.Busy -> TelemetryAmber
            PttStatus.Idle -> SlateMuted
        },
        label = "oledAccent"
    )

    // Keep rolling history of 32 amplitude bars for live oscilloscope
    val waveHistory = remember { mutableStateListOf<Float>().apply { repeat(32) { add(0.06f) } } }
    LaunchedEffect(liveAmplitude, pttStatus) {
        val next = when (pttStatus) {
            is PttStatus.Transmitting, is PttStatus.Receiving -> liveAmplitude.coerceIn(0.08f, 1f)
            is PttStatus.Connecting -> 0.25f
            is PttStatus.Busy -> 0.14f
            PttStatus.Idle -> 0.05f
        }
        if (waveHistory.size >= 32) {
            waveHistory.removeAt(0)
        }
        waveHistory.add(next)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "scanPhase")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 6.283f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing)),
        label = "phase"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = OledBlack,
        border = BorderStroke(1.5.dp, if (pttStatus == PttStatus.Idle) HairlineBorder else activeAccent.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel?.frequencyLabel ?: "---.--- MHz",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = MaterialTheme.typography.labelLarge.fontFamily
                        ),
                        color = TitaniumWhite
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = channel?.name?.uppercase() ?: "NO CHANNEL SELECTED",
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Transmission timer or speaker badge
                when (pttStatus) {
                    is PttStatus.Transmitting -> {
                        val secs = pttStatus.elapsedMs / 1000f
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = SignalOrangeContainer
                        ) {
                            Text(
                                text = String.format(Locale.US, "TX %.1fs", secs),
                                style = MaterialTheme.typography.labelMedium,
                                color = SignalOrangeBright,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    is PttStatus.Receiving -> {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = PhosphorGreenContainer
                        ) {
                            Text(
                                text = "RX: ${pttStatus.speakerName.uppercase()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = PhosphorGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    is PttStatus.Busy -> {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = GunmetalElevated
                        ) {
                            Text(
                                text = "BUSY: ${pttStatus.speakerName.uppercase()}",
                                style = MaterialTheme.typography.labelMedium,
                                color = TelemetryAmber,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    else -> {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = GunmetalSurface
                        ) {
                            Text(
                                text = if (channel != null) "${channel.memberUids.size} UNIT(S)" else "OFFLINE",
                                style = MaterialTheme.typography.labelSmall,
                                color = SlateMuted,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Live Oscilloscope Canvas
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF050708))
            ) {
                // Subtle grid lines
                drawLine(
                    color = Color(0xFF161C22),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1.dp.toPx()
                )

                val barCount = waveHistory.size
                val slotWidth = size.width / barCount
                val barWidth = (slotWidth * 0.58f).coerceAtLeast(3.dp.toPx())
                val centerY = size.height / 2f

                for (i in 0 until barCount) {
                    val amp = waveHistory[i]
                    val shimmer = if (pttStatus == PttStatus.Idle) {
                        0.03f * (sin(phase + i * 0.45f) + 1f)
                    } else 0f
                    val finalAmp = (amp + shimmer).coerceIn(0.05f, 1f)
                    val barHeight = (size.height * 0.82f * finalAmp).coerceAtLeast(4.dp.toPx())
                    val x = i * slotWidth + (slotWidth - barWidth) / 2f
                    val y = centerY - barHeight / 2f

                    drawRoundRect(
                        color = if (pttStatus == PttStatus.Idle) {
                            SlateMuted.copy(alpha = 0.35f)
                        } else {
                            activeAccent.copy(alpha = 0.55f + 0.45f * finalAmp)
                        },
                        topLeft = Offset(x, y),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }

            // Bottom OLED Telemetry Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CODEC: IMA-ADPCM 16K",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted
                )
                Text(
                    text = channel?.let { "CODE: ${it.channelCode}" } ?: "NO LINK",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (channel != null) SignalOrangeBright else SlateMuted
                )
            }
        }
    }
}

@Composable
fun TactilePttConsole(
    hasMicPermission: Boolean,
    hasChannel: Boolean,
    pttStatus: PttStatus,
    latchMode: Boolean,
    onRequestMicPermission: () -> Unit,
    onStartPtt: () -> Unit,
    onStopPtt: () -> Unit,
    onToggleLatchMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isTransmitting = pttStatus is PttStatus.Transmitting || pttStatus is PttStatus.Connecting
    val isBlockedByOther = pttStatus is PttStatus.Receiving || pttStatus is PttStatus.Busy

    val scale by animateFloatAsState(
        targetValue = if (isTransmitting) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "pttScale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseProgress"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!hasMicPermission) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = GunmetalSurface,
                border = BorderStroke(1.dp, SignalOrange.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.MicOff,
                        contentDescription = null,
                        tint = SignalOrange,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = "Microphone access is required for Push-to-Talk voice streaming.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TitaniumWhite
                    )
                    Button(
                        onClick = onRequestMicPermission,
                        colors = ButtonDefaults.buttonColors(containerColor = SignalOrange),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("grant_mic_button")
                    ) {
                        Text("ENABLE MICROPHONE", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(216.dp)
            ) {
                // Animated TX shockwave rings
                if (isTransmitting) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxRadius = size.minDimension / 2f
                        val minRadius = maxRadius * 0.68f
                        val r1 = minRadius + (maxRadius - minRadius) * pulseProgress
                        val alpha1 = (1f - pulseProgress) * 0.55f
                        drawCircle(
                            color = SignalOrange.copy(alpha = alpha1),
                            radius = r1,
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }

                // Outer Machined Aluminum Bezel
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(180.dp)
                        .scale(scale)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(GunmetalHigher, GunmetalSurface)
                            )
                        )
                        .border(
                            width = 2.dp,
                            color = when {
                                isTransmitting -> SignalOrange
                                pttStatus is PttStatus.Receiving -> PhosphorGreen
                                else -> HairlineBorder
                            },
                            shape = CircleShape
                        )
                        .then(
                            if (hasChannel && !isBlockedByOther) {
                                if (latchMode) {
                                    Modifier.clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (isTransmitting) onStopPtt() else onStartPtt()
                                    }
                                } else {
                                    Modifier.pointerInput(hasChannel, isBlockedByOther) {
                                        awaitEachGesture {
                                            awaitFirstDown(requireUnconsumed = false)
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onStartPtt()
                                            waitForUpOrCancellation()
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onStopPtt()
                                        }
                                    }
                                }
                            } else Modifier
                        )
                        .testTag("ptt_button")
                ) {
                    // Inner Tactile Orange/Charcoal Cap
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(144.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isTransmitting -> Brush.verticalGradient(
                                        listOf(SignalOrangeBright, SignalOrange)
                                    )
                                    isBlockedByOther -> Brush.verticalGradient(
                                        listOf(GunmetalElevated, GunmetalSurface)
                                    )
                                    !hasChannel -> Brush.verticalGradient(
                                        listOf(GunmetalSurface, OledBlack)
                                    )
                                    else -> Brush.verticalGradient(
                                        listOf(Color(0xFF282F38), Color(0xFF191E24))
                                    )
                                }
                            )
                            .border(
                                width = 1.dp,
                                color = if (isTransmitting) Color(0xFFFFAB91) else HairlineBorder,
                                shape = CircleShape
                            )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = when {
                                    isTransmitting -> Icons.Filled.GraphicEq
                                    isBlockedByOther -> Icons.Filled.Lock
                                    else -> Icons.Filled.Mic
                                },
                                contentDescription = "Push to talk",
                                tint = when {
                                    isTransmitting -> TitaniumWhite
                                    isBlockedByOther -> TelemetryAmber
                                    !hasChannel -> SlateMuted
                                    else -> SignalOrange
                                },
                                modifier = Modifier.size(38.dp)
                            )
                            Text(
                                text = when {
                                    isTransmitting -> if (latchMode) "TAP TO STOP" else "TRANSMITTING"
                                    pttStatus is PttStatus.Receiving -> "RECEIVING"
                                    pttStatus is PttStatus.Busy -> "BUSY"
                                    !hasChannel -> "NO CHANNEL"
                                    latchMode -> "TAP TO TALK"
                                    else -> "HOLD TO TALK"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isTransmitting) TitaniumWhite else SlateMuted
                            )
                        }
                    }
                }
            }

            // Hands-Free Latch Mode Pill
            Surface(
                shape = RoundedCornerShape(99.dp),
                color = if (latchMode) SignalOrangeContainer else GunmetalSurface,
                border = BorderStroke(1.dp, if (latchMode) SignalOrange else HairlineBorder),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(99.dp))
                    .clickable(onClick = onToggleLatchMode)
                    .testTag("latch_mode_toggle")
            ) {
                Text(
                    text = if (latchMode) "MODE: TAP LATCH (HANDS-FREE)" else "MODE: HOLD-TO-TALK",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (latchMode) SignalOrangeBright else SlateMuted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
fun TransmissionLogCard(
    transmission: Transmission,
    isSelf: Boolean,
    isPlaying: Boolean,
    onReplayClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val timeString = remember(transmission.createdAt) {
        transmission.createdAt?.toDate()?.let { timeFormat.format(it) } ?: "JUST NOW"
    }
    val durationSec = (transmission.durationMs / 1000f).coerceAtLeast(0.1f)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isPlaying) GunmetalHigher else GunmetalSurface,
        border = BorderStroke(1.dp, if (isPlaying) PhosphorGreen.copy(alpha = 0.6f) else HairlineBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(
                onClick = onReplayClick,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isPlaying) PhosphorGreenContainer else GunmetalElevated)
                    .testTag("replay_tx_${transmission.id}")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = if (isPlaying) "Stop playback" else "Replay transmission",
                    tint = if (isPlaying) PhosphorGreen else SignalOrange
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isSelf) "${transmission.speakerName} (YOU)" else transmission.speakerName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelf) SignalOrangeBright else TitaniumWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = String.format(Locale.US, "%.1fs · %s", durationSec, timeString),
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateMuted
                    )
                }

                // Mini Waveform Preview
                val bars = remember(transmission.waveform) {
                    if (transmission.waveform.isNotEmpty()) {
                        transmission.waveform.map { (it / 100f).coerceIn(0.12f, 1f) }
                    } else {
                        List(18) { 0.2f }
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                ) {
                    val count = bars.size.coerceAtLeast(1)
                    val slotW = size.width / count
                    val barW = (slotW * 0.55f).coerceAtLeast(2.dp.toPx())
                    for (i in 0 until count) {
                        val h = size.height * bars[i]
                        drawRoundRect(
                            color = if (isPlaying) PhosphorGreen else SlateMuted.copy(alpha = 0.6f),
                            topLeft = Offset(i * slotW, (size.height - h) / 2f),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }
        }
    }
}
