package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.RadioChannel
import com.example.data.UserProfile
import com.example.data.WalkieRepository
import com.example.ui.theme.GunmetalElevated
import com.example.ui.theme.GunmetalSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.PhosphorGreen
import com.example.ui.theme.SignalOrange
import com.example.ui.theme.SignalOrangeBright
import com.example.ui.theme.SignalOrangeContainer
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.TitaniumWhite

private val FREQUENCY_PRESETS = listOf(
    "462.562 MHz",
    "462.612 MHz",
    "467.637 MHz",
    "146.520 MHz"
)

@Composable
fun CreateChannelDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, frequencyLabel: String, customCode: String?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedFrequency by remember { mutableStateOf(FREQUENCY_PRESETS.first()) }
    var customCode by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GunmetalSurface,
        titleContentColor = TitaniumWhite,
        textContentColor = TitaniumWhite,
        title = {
            Text("Create Radio Channel", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        if (it.length <= 40) name = it
                        validationError = null
                    },
                    label = { Text("Channel Name") },
                    placeholder = { Text("e.g. Base Camp Alpha") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_channel_name_input")
                )

                Text(
                    text = "FREQUENCY BAND",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FREQUENCY_PRESETS.forEach { freq ->
                        FilterChip(
                            selected = selectedFrequency == freq,
                            onClick = { selectedFrequency = freq },
                            label = {
                                Text(freq, style = MaterialTheme.typography.labelSmall)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SignalOrangeContainer,
                                selectedLabelColor = SignalOrangeBright
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = customCode,
                    onValueChange = { raw ->
                        customCode = WalkieRepository.normalizeChannelCode(raw).take(16)
                        validationError = null
                    },
                    label = { Text("Channel Code (optional)") },
                    placeholder = { Text("Auto-generated e.g. BRAVO7") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_channel_code_input")
                )

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SignalRed
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.length < 2) {
                        validationError = "Channel name must be at least 2 characters."
                        return@Button
                    }
                    if (customCode.isNotEmpty() && customCode.length < 4) {
                        validationError = "Custom code must be 4-16 letters/numbers."
                        return@Button
                    }
                    onCreate(trimmed, selectedFrequency, customCode.ifBlank { null })
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SignalOrange),
                modifier = Modifier.testTag("confirm_create_channel_button")
            ) {
                Text("CREATE", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = SlateMuted)
            }
        }
    )
}

@Composable
fun JoinChannelDialog(
    onDismiss: () -> Unit,
    onJoin: (code: String) -> Unit
) {
    var code by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GunmetalSurface,
        titleContentColor = TitaniumWhite,
        textContentColor = TitaniumWhite,
        title = {
            Text("Join Channel by Code", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter the 4-16 character channel code shared by another operator.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { raw ->
                        code = WalkieRepository.normalizeChannelCode(raw).take(16)
                        validationError = null
                    },
                    label = { Text("Channel Code") },
                    placeholder = { Text("e.g. ALPHA1") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("join_channel_code_input")
                )
                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SignalRed
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (code.length < 4) {
                        validationError = "Enter a valid 4-16 character code."
                        return@Button
                    }
                    onJoin(code)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SignalOrange),
                modifier = Modifier.testTag("confirm_join_channel_button")
            ) {
                Text("TUNE IN", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = SlateMuted)
            }
        }
    )
}

@Composable
fun ChannelSwitcherDialog(
    channels: List<RadioChannel>,
    selectedChannelId: String?,
    currentUserId: String,
    onSelectChannel: (String) -> Unit,
    onCopyCode: (String) -> Unit,
    onLeaveOrDelete: (RadioChannel) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenJoin: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GunmetalSurface,
        titleContentColor = TitaniumWhite,
        textContentColor = TitaniumWhite,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Radio Channels", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "${channels.size} TUNED",
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalOrangeBright
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenCreate()
                        },
                        border = BorderStroke(1.dp, SignalOrange),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dialog_create_channel_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = SignalOrange)
                        Spacer(Modifier.width(4.dp))
                        Text("NEW", style = MaterialTheme.typography.labelMedium, color = SignalOrangeBright)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenJoin()
                        },
                        border = BorderStroke(1.dp, HairlineBorder),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dialog_join_channel_button")
                    ) {
                        Icon(Icons.Filled.GroupAdd, contentDescription = null, modifier = Modifier.size(16.dp), tint = TitaniumWhite)
                        Spacer(Modifier.width(4.dp))
                        Text("JOIN", style = MaterialTheme.typography.labelMedium, color = TitaniumWhite)
                    }
                }

                if (channels.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = GunmetalElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.Radio, contentDescription = null, tint = SlateMuted)
                            Text(
                                text = "No channels yet. Create one or join with a code.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateMuted
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(channels, key = { it.id }) { ch ->
                            val isSelected = ch.id == selectedChannelId
                            val isOwner = ch.ownerId == currentUserId
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) SignalOrangeContainer.copy(alpha = 0.45f) else GunmetalElevated,
                                border = BorderStroke(1.dp, if (isSelected) SignalOrange else HairlineBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectChannel(ch.id)
                                        onDismiss()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = PhosphorGreen,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ch.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TitaniumWhite,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${ch.frequencyLabel} · CODE: ${ch.channelCode} · ${ch.memberUids.size} unit(s)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SlateMuted
                                        )
                                    }
                                    IconButton(onClick = { onCopyCode(ch.channelCode) }) {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCopy,
                                            contentDescription = "Copy channel code",
                                            tint = SlateMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { onLeaveOrDelete(ch) }) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = if (isOwner) "Delete channel" else "Leave channel",
                                            tint = SignalRed.copy(alpha = 0.85f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("CLOSE", color = TitaniumWhite)
            }
        }
    )
}

@Composable
fun RadioSettingsDialog(
    profile: UserProfile?,
    fallbackCallsign: String,
    userEmail: String?,
    onSave: (callsign: String, rogerBeep: Boolean, monitorSelf: Boolean) -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit
) {
    var callsign by remember(profile) { mutableStateOf(profile?.callsign ?: fallbackCallsign) }
    var rogerBeep by remember(profile) { mutableStateOf(profile?.rogerBeepEnabled ?: true) }
    var monitorSelf by remember(profile) { mutableStateOf(profile?.monitorSelfEnabled ?: false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GunmetalSurface,
        titleContentColor = TitaniumWhite,
        textContentColor = TitaniumWhite,
        title = {
            Text("Radio Settings", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!userEmail.isNullOrBlank()) {
                    Text(
                        text = "OPERATOR: $userEmail",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateMuted
                    )
                }

                OutlinedTextField(
                    value = callsign,
                    onValueChange = {
                        if (it.length <= 30) callsign = it
                        error = null
                    },
                    label = { Text("Radio Callsign") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_callsign_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Roger Beep Tone", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "Play chirp on PTT key press & release",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateMuted
                        )
                    }
                    Switch(
                        checked = rogerBeep,
                        onCheckedChange = { rogerBeep = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = SignalOrange)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Solo Radio Check", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "Auto-replay your own clip after releasing PTT",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateMuted
                        )
                    }
                    Switch(
                        checked = monitorSelf,
                        onCheckedChange = { monitorSelf = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = PhosphorGreen)
                    )
                }

                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodyMedium, color = SignalRed)
                }

                HorizontalDivider(color = HairlineBorder)

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onSignOut()
                    },
                    border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = null,
                        tint = SignalRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("SIGN OUT", style = MaterialTheme.typography.labelLarge, color = SignalRed)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = WalkieRepository.sanitizeCallsign(callsign)
                    if (clean.length < 2) {
                        error = "Callsign must be at least 2 characters."
                        return@Button
                    }
                    onSave(clean, rogerBeep, monitorSelf)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SignalOrange),
                modifier = Modifier.testTag("save_settings_button")
            ) {
                Text("SAVE", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("CANCEL", color = SlateMuted)
            }
        }
    )
}
