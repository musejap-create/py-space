package com.pyspace.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pyspace.app.data.RoomMode
import com.pyspace.app.data.RoomRunRecord
import com.pyspace.app.data.TaskStepStatus
import com.pyspace.app.data.TunnelConnectionState
import com.pyspace.app.data.WorkspaceProfile
import com.pyspace.app.i18n.Strings
import com.pyspace.app.network.TunnelRuntimeStatus
import com.pyspace.app.ui.theme.PyColors
import com.pyspace.app.ui.theme.goldCard

@Composable
fun CommandRoomScreen(
    workspaces: List<WorkspaceProfile>,
    tunnelStatus: TunnelRuntimeStatus,
    runs: List<RoomRunRecord>,
    isRunning: Boolean,
    strings: Strings,
    onToggleParticipant: (WorkspaceProfile) -> Unit,
    onDispatchTask: (String, RoomMode) -> Unit
) {
    var mode by remember { mutableStateOf(RoomMode.COMMANDER) }
    var brief by remember { mutableStateOf("") }
    val participants = workspaces.filter { it.inCommandRoom }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PyColors.Obsidian)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(strings.roomTitle, color = PyColors.GoldLight, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(PyColors.EmeraldBg)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(strings.roomConnected(participants.size), color = PyColors.Emerald, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Mode Pills
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            RoomMode.entries.forEach { m ->
                val selected = mode == m
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) PyColors.Gold else PyColors.Card)
                        .border(1.dp, if (selected) PyColors.GoldLight else PyColors.SubtleBorder, RoundedCornerShape(10.dp))
                        .clickable { mode = m }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when (m) {
                            RoomMode.COMMANDER -> "Commander"
                            RoomMode.PARALLEL -> "Parallel"
                            RoomMode.RELAY -> "A2A Relay"
                        },
                        color = if (selected) PyColors.Obsidian else PyColors.Muted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Participant Selector Chips
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            workspaces.forEach { w ->
                val unlocked = !w.isTunnelRequired ||
                    (tunnelStatus.activeProfileId == w.id && tunnelStatus.state == TunnelConnectionState.CONNECTED)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (w.inCommandRoom) PyColors.GoldSoftBg else PyColors.Card)
                        .border(1.dp, if (w.inCommandRoom) PyColors.Gold else PyColors.SubtleBorder, RoundedCornerShape(999.dp))
                        .clickable { onToggleParticipant(w) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!unlocked) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = PyColors.Crimson, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = (if (w.inCommandRoom) "✓ " else "+ ") + w.name,
                        color = if (w.inCommandRoom) PyColors.GoldLight else PyColors.Muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Feed
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (runs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .goldCard()
                            .padding(16.dp)
                    ) {
                        Text(strings.roomEmpty, color = PyColors.Muted, fontSize = 12.sp)
                    }
                }
            }
            items(runs, key = { it.id }) { run ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .goldCard(highlight = run.completed)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(run.brief, color = PyColors.Ivory, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(6.dp))
                        Text(run.mode.name, color = PyColors.GoldLight, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    run.steps.forEach { step ->
                        val (stText, stColor) = when (step.status) {
                            TaskStepStatus.QUEUED -> strings.queued to PyColors.Muted
                            TaskStepStatus.WORKING -> strings.working to PyColors.GoldLight
                            TaskStepStatus.RELAYING -> strings.relaying to PyColors.Amber
                            TaskStepStatus.DONE -> strings.done to PyColors.Emerald
                            TaskStepStatus.LOCKED -> strings.lockedSkipped to PyColors.Crimson
                            TaskStepStatus.ERROR -> "Error" to PyColors.Crimson
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(PyColors.Obsidian)
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${step.profileName} • ${step.role}", color = PyColors.Ivory, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(step.detail, color = PyColors.Muted, fontSize = 10.sp)
                            }
                            Text(stText, color = stColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (run.finalSynthesis.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1F1A0F))
                                .border(1.dp, PyColors.Gold, RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("✦ ${strings.finalResultTitle}", color = PyColors.GoldLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            Text(run.finalSynthesis, color = PyColors.Ivory, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Dispatch Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = brief,
                onValueChange = { brief = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(strings.roomBriefHint, fontSize = 12.sp, color = PyColors.Muted) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = PyColors.Gold,
                    unfocusedBorderColor = PyColors.SubtleBorder,
                    focusedContainerColor = PyColors.Card,
                    unfocusedContainerColor = PyColors.Card,
                    focusedTextColor = PyColors.Ivory,
                    unfocusedTextColor = PyColors.Ivory
                )
            )
            Button(
                onClick = {
                    val trimmed = brief.trim()
                    if (trimmed.isNotEmpty() && !isRunning && participants.isNotEmpty()) {
                        onDispatchTask(trimmed, mode)
                        brief = ""
                    }
                },
                enabled = !isRunning && participants.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = PyColors.Gold, contentColor = PyColors.Obsidian),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = strings.dispatchTask, modifier = Modifier.size(16.dp))
            }
        }
    }
}
