package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.RadioChannel
import com.example.data.Transmission
import com.example.data.UiState
import com.example.ui.components.OledSignalDisplay
import com.example.ui.components.SpeakerGrilleHeader
import com.example.ui.components.TactilePttConsole
import com.example.ui.components.TransmissionLogCard
import com.example.ui.theme.GunmetalElevated
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianChassis
import com.example.ui.theme.OledBlack
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalOrangeBright
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.TitaniumWhite

@Composable
fun WalkieScreen(
    viewModel: WalkieViewModel,
    currentUserId: String,
    userEmail: String?,
    defaultCallsign: String,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val selectedChannel by viewModel.selectedChannel.collectAsStateWithLifecycle()
    val transmissionsState by viewModel.transmissionsState.collectAsStateWithLifecycle()
    val pttStatus by viewModel.pttStatus.collectAsStateWithLifecycle()
    val liveAmplitude by viewModel.liveAmplitude.collectAsStateWithLifecycle()
    val latchMode by viewModel.latchMode.collectAsStateWithLifecycle()
    val playingTxId by viewModel.playingTransmissionId.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (!granted) {
            // Inform user gracefully without crashing
            // Snackbar handled below if needed
        }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var showJoinDialog by remember { mutableStateOf(false) }
    var showChannelSwitcher by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val copyChannelCode: (String) -> Unit = { code ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Channel Code", code))
    }

    val activeCallsign = userProfile?.callsign ?: defaultCallsign
    val channelsList = (channelsState as? UiState.Success)?.data.orEmpty()

    Scaffold(
        containerColor = ObsidianChassis,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(listOf(ObsidianChassis, OledBlack))
                )
                .padding(innerPadding)
        ) {
            val isWideScreen = maxWidth >= 700.dp

            if (isWideScreen) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // Left Pane: Radio Hardware Transceiver
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        TopRadioBar(
                            selectedChannel = selectedChannel,
                            onOpenSwitcher = { showChannelSwitcher = true },
                            onCopyCode = { selectedChannel?.channelCode?.let(copyChannelCode) },
                            onOpenSettings = { showSettingsDialog = true }
                        )
                        RadioDeckCard(
                            callsign = activeCallsign,
                            selectedChannel = selectedChannel,
                            pttStatus = pttStatus,
                            liveAmplitude = liveAmplitude,
                            hasMicPermission = hasMicPermission,
                            latchMode = latchMode,
                            onRequestMicPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onStartPtt = { viewModel.startPtt() },
                            onStopPtt = { viewModel.stopPtt() },
                            onToggleLatchMode = { viewModel.toggleLatchMode() }
                        )
                    }

                    // Right Pane: Channels & Transmission Tape Log
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ChannelActionsBar(
                            onCreateChannel = { showCreateDialog = true },
                            onJoinChannel = { showJoinDialog = true }
                        )
                        TransmissionHistoryPane(
                            channelsState = channelsState,
                            selectedChannel = selectedChannel,
                            transmissionsState = transmissionsState,
                            currentUserId = currentUserId,
                            playingTxId = playingTxId,
                            onReplay = { viewModel.replayTransmission(it) },
                            onCreateChannel = { showCreateDialog = true },
                            onJoinChannel = { showJoinDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                // Compact Handheld Layout
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TopRadioBar(
                        selectedChannel = selectedChannel,
                        onOpenSwitcher = { showChannelSwitcher = true },
                        onCopyCode = { selectedChannel?.channelCode?.let(copyChannelCode) },
                        onOpenSettings = { showSettingsDialog = true }
                    )

                    if (channelsState is UiState.Success && channelsList.isEmpty()) {
                        EmptyChannelOnboardingCard(
                            onCreateChannel = { showCreateDialog = true },
                            onJoinChannel = { showJoinDialog = true }
                        )
                    } else {
                        RadioDeckCard(
                            callsign = activeCallsign,
                            selectedChannel = selectedChannel,
                            pttStatus = pttStatus,
                            liveAmplitude = liveAmplitude,
                            hasMicPermission = hasMicPermission,
                            latchMode = latchMode,
                            onRequestMicPermission = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onStartPtt = { viewModel.startPtt() },
                            onStopPtt = { viewModel.stopPtt() },
                            onToggleLatchMode = { viewModel.toggleLatchMode() }
                        )

                        TransmissionHistoryPane(
                            channelsState = channelsState,
                            selectedChannel = selectedChannel,
                            transmissionsState = transmissionsState,
                            currentUserId = currentUserId,
                            playingTxId = playingTxId,
                            onReplay = { viewModel.replayTransmission(it) },
                            onCreateChannel = { showCreateDialog = true },
                            onJoinChannel = { showJoinDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateChannelDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, freq, code -> viewModel.createChannel(name, freq, code) }
        )
    }

    if (showJoinDialog) {
        JoinChannelDialog(
            onDismiss = { showJoinDialog = false },
            onJoin = { code -> viewModel.joinChannel(code) }
        )
    }

    if (showChannelSwitcher) {
        ChannelSwitcherDialog(
            channels = channelsList,
            selectedChannelId = selectedChannel?.id,
            currentUserId = currentUserId,
            onSelectChannel = { viewModel.selectChannel(it) },
            onCopyCode = copyChannelCode,
            onLeaveOrDelete = { viewModel.leaveOrDeleteChannel(it) },
            onOpenCreate = { showCreateDialog = true },
            onOpenJoin = { showJoinDialog = true },
            onDismiss = { showChannelSwitcher = false }
        )
    }

    if (showSettingsDialog) {
        RadioSettingsDialog(
            profile = userProfile,
            fallbackCallsign = defaultCallsign,
            userEmail = userEmail,
            onSave = { callsign, roger, monitor ->
                viewModel.updateSettings(callsign, roger, monitor)
            },
            onSignOut = onSignOut,
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun TopRadioBar(
    selectedChannel: RadioChannel?,
    onOpenSwitcher: () -> Unit,
    onCopyCode: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = GunmetalSurface,
            border = BorderStroke(1.dp, HairlineBorder),
            modifier = Modifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenSwitcher)
                .testTag("channel_switcher_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Radio,
                        contentDescription = "Channels",
                        tint = SignalOrange,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = selectedChannel?.let { "${it.name} · ${it.channelCode}" } ?: "Select Channel",
                        style = MaterialTheme.typography.titleMedium,
                        color = TitaniumWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Switch channel",
                    tint = SlateMuted
                )
            }
        }

        if (selectedChannel != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = GunmetalSurface,
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                IconButton(
                    onClick = onCopyCode,
                    modifier = Modifier.testTag("copy_channel_code_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy channel code",
                        tint = SignalOrangeBright
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = GunmetalSurface,
            border = BorderStroke(1.dp, HairlineBorder)
        ) {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = "Radio settings",
                    tint = TitaniumWhite
                )
            }
        }
    }
}

@Composable
private fun ChannelActionsBar(
    onCreateChannel: () -> Unit,
    onJoinChannel: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            onClick = onCreateChannel,
            colors = ButtonDefaults.buttonColors(containerColor = SignalOrange),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("create_channel_button")
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("NEW CHANNEL", style = MaterialTheme.typography.labelLarge)
        }
        OutlinedButton(
            onClick = onJoinChannel,
            border = BorderStroke(1.dp, HairlineBorder),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("join_channel_button")
        ) {
            Icon(Icons.Filled.GroupAdd, contentDescription = null, tint = TitaniumWhite, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("JOIN CODE", style = MaterialTheme.typography.labelLarge, color = TitaniumWhite)
        }
    }
}

@Composable
private fun RadioDeckCard(
    callsign: String,
    selectedChannel: RadioChannel?,
    pttStatus: PttStatus,
    liveAmplitude: Float,
    hasMicPermission: Boolean,
    latchMode: Boolean,
    onRequestMicPermission: () -> Unit,
    onStartPtt: () -> Unit,
    onStopPtt: () -> Unit,
    onToggleLatchMode: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = GunmetalSurface,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SpeakerGrilleHeader(
                pttStatus = pttStatus,
                callsign = callsign
            )
            OledSignalDisplay(
                channel = selectedChannel,
                pttStatus = pttStatus,
                liveAmplitude = liveAmplitude
            )
            TactilePttConsole(
                hasMicPermission = hasMicPermission,
                hasChannel = selectedChannel != null,
                pttStatus = pttStatus,
                latchMode = latchMode,
                onRequestMicPermission = onRequestMicPermission,
                onStartPtt = onStartPtt,
                onStopPtt = onStopPtt,
                onToggleLatchMode = onToggleLatchMode
            )
        }
    }
}

@Composable
private fun EmptyChannelOnboardingCard(
    onCreateChannel: () -> Unit,
    onJoinChannel: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = GunmetalSurface,
        border = BorderStroke(1.dp, HairlineBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Radio,
                contentDescription = null,
                tint = SignalOrange,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "Open a Frequency",
                style = MaterialTheme.typography.headlineMedium,
                color = TitaniumWhite
            )
            Text(
                text = "Create your own walkie-talkie channel and share the code, or tune into an existing channel code.",
                style = MaterialTheme.typography.bodyMedium,
                color = SlateMuted
            )
            ChannelActionsBar(
                onCreateChannel = onCreateChannel,
                onJoinChannel = onJoinChannel
            )
        }
    }
}

@Composable
private fun TransmissionHistoryPane(
    channelsState: UiState<List<RadioChannel>>,
    selectedChannel: RadioChannel?,
    transmissionsState: UiState<List<Transmission>>,
    currentUserId: String,
    playingTxId: String?,
    onReplay: (Transmission) -> Unit,
    onCreateChannel: () -> Unit,
    onJoinChannel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "RECENT TRANSMISSIONS",
                style = MaterialTheme.typography.labelMedium,
                color = SlateMuted
            )
            if (selectedChannel != null) {
                Text(
                    text = "CH ${selectedChannel.channelCode}",
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalOrangeBright
                )
            }
        }

        when {
            channelsState is UiState.Loading || (selectedChannel != null && transmissionsState is UiState.Loading) -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = SignalOrange)
                }
            }
            channelsState is UiState.Error -> {
                ErrorBanner(message = channelsState.message)
            }
            transmissionsState is UiState.Error -> {
                ErrorBanner(message = transmissionsState.message)
            }
            selectedChannel == null -> {
                EmptyChannelOnboardingCard(
                    onCreateChannel = onCreateChannel,
                    onJoinChannel = onJoinChannel
                )
            }
            else -> {
                val list = (transmissionsState as? UiState.Success)?.data.orEmpty()
                if (list.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = GunmetalElevated.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = SlateMuted
                            )
                            Text(
                                text = "Frequency quiet. Hold the PTT button above to stream live voice.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateMuted
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(list, key = { it.id }) { tx ->
                            TransmissionLogCard(
                                transmission = tx,
                                isSelf = tx.speakerId == currentUserId,
                                isPlaying = playingTxId == tx.id,
                                onReplayClick = { onReplay(tx) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = TitaniumWhite,
            modifier = Modifier.padding(14.dp)
        )
    }
}
