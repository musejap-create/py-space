package com.pyspace.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pyspace.app.data.TunnelConnectionState
import com.pyspace.app.data.WorkspaceProfile
import com.pyspace.app.i18n.Strings
import com.pyspace.app.network.TunnelRuntimeStatus
import com.pyspace.app.ui.theme.PyColors
import com.pyspace.app.ui.theme.QuotaProgressBar
import com.pyspace.app.ui.theme.goldCard

@Composable
fun WorkspacesScreen(
    workspaces: List<WorkspaceProfile>,
    tunnelStatus: TunnelRuntimeStatus,
    strings: Strings,
    isMultiProfileSupported: Boolean,
    onOpenWorkspace: (WorkspaceProfile) -> Unit,
    onEditWorkspace: (WorkspaceProfile) -> Unit,
    onAddWorkspace: () -> Unit,
    onToggleTunnel: (WorkspaceProfile) -> Unit,
    onDetectIp: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(workspaces, query) {
        val q = query.trim().lowercase()
        val sorted = workspaces.sortedWith(compareByDescending<WorkspaceProfile> { it.pinned }.thenByDescending { it.lastActiveMs })
        if (q.isEmpty()) sorted else sorted.filter {
            it.name.lowercase().contains(q) ||
                it.url.lowercase().contains(q) ||
                it.tunnelConfig.endpoint.lowercase().contains(q)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(PyColors.Obsidian)) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (!isMultiProfileSupported) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x28FBBF24))
                        .border(1.dp, PyColors.Amber, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = PyColors.Amber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(strings.webviewWarningTitle, color = PyColors.Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(strings.webviewWarningDesc, color = PyColors.Ivory, fontSize = 11.sp)
                    }
                }
            }

            // Live Global Tunnel & IP Status Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .goldCard(highlight = tunnelStatus.state == TunnelConnectionState.CONNECTED, radius = 14.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val dotColor = when (tunnelStatus.state) {
                            TunnelConnectionState.CONNECTED -> PyColors.Emerald
                            TunnelConnectionState.CONNECTING -> PyColors.Amber
                            TunnelConnectionState.FAILED -> PyColors.Crimson
                            else -> PyColors.Muted
                        }
                        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when (tunnelStatus.state) {
                                TunnelConnectionState.CONNECTED -> "${strings.connectedToLabel}: ${tunnelStatus.connectedTo}"
                                TunnelConnectionState.CONNECTING -> strings.tunnelConnecting
                                TunnelConnectionState.FAILED -> "${strings.tunnelFailed}: ${tunnelStatus.lastError.take(28)}"
                                else -> "IP: ${if (tunnelStatus.ipInfo.ip.isNotBlank()) tunnelStatus.ipInfo.display else "Direct"}"
                            },
                            color = PyColors.Ivory,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (tunnelStatus.state == TunnelConnectionState.CONNECTED && tunnelStatus.ipInfo.ip.isNotBlank()) {
                        Text(
                            text = "IP: ${tunnelStatus.ipInfo.display} • ${tunnelStatus.protocol.name}",
                            color = PyColors.GoldLight,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = strings.cookieIsolationOn,
                            color = PyColors.Muted,
                            fontSize = 11.sp
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .border(1.dp, PyColors.GoldBorder, RoundedCornerShape(8.dp))
                        .clickable { onDetectIp() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (tunnelStatus.isDetectingIp) "..." else strings.detectIp,
                        color = PyColors.GoldLight,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Search + Best Quota Quick Action
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(strings.searchPlaceholder, fontSize = 12.sp, color = PyColors.Muted) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = PyColors.Gold, modifier = Modifier.size(18.dp)) },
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
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(PyColors.GoldSoftBg)
                        .border(1.dp, PyColors.GoldBorder, RoundedCornerShape(12.dp))
                        .clickable {
                            workspaces.maxByOrNull { it.quotaPercent }?.let(onOpenWorkspace)
                        }
                        .padding(horizontal = 10.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = PyColors.GoldLight, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(strings.accountsCount(workspaces.size), color = PyColors.GoldLight, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 84.dp)
            ) {
                items(filtered, key = { it.id }) { profile ->
                    val isThisActive = tunnelStatus.activeProfileId == profile.id
                    val isThisConnected = isThisActive && tunnelStatus.state == TunnelConnectionState.CONNECTED
                    val isThisConnecting = isThisActive && tunnelStatus.state == TunnelConnectionState.CONNECTING
                    val isThisFailed = isThisActive && tunnelStatus.state == TunnelConnectionState.FAILED
                    val isUnlocked = !profile.isTunnelRequired || isThisConnected

                    WorkspaceCard(
                        profile = profile,
                        strings = strings,
                        isUnlocked = isUnlocked,
                        isConnected = isThisConnected,
                        isConnecting = isThisConnecting,
                        isFailed = isThisFailed,
                        onOpen = { onOpenWorkspace(profile) },
                        onEdit = { onEditWorkspace(profile) },
                        onToggleTunnel = { onToggleTunnel(profile) }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = onAddWorkspace,
            containerColor = PyColors.Gold,
            contentColor = PyColors.Obsidian,
            shape = CircleShape,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = strings.addWorkspace)
        }
    }
}

@Composable
private fun WorkspaceCard(
    profile: WorkspaceProfile,
    strings: Strings,
    isUnlocked: Boolean,
    isConnected: Boolean,
    isConnecting: Boolean,
    isFailed: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onToggleTunnel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .goldCard(highlight = isConnected)
            .clickable { onOpen() }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(profile.colorHex)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = profile.name.take(1).uppercase(),
                    color = PyColors.Obsidian,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profile.name,
                    color = PyColors.Ivory,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${profile.role} • ${profile.url}",
                    color = PyColors.Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (profile.isTunnelRequired) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isConnected) PyColors.Gold else PyColors.CardElevated)
                        .border(1.dp, if (isConnected) PyColors.GoldLight else PyColors.GoldBorder, RoundedCornerShape(999.dp))
                        .clickable { onToggleTunnel() }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            isConnecting -> "..."
                            isConnected -> "ON"
                            else -> "OFF"
                        },
                        color = if (isConnected) PyColors.Obsidian else PyColors.GoldLight,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Settings, contentDescription = strings.editWorkspace, tint = PyColors.Gold, modifier = Modifier.size(18.dp))
            }
        }

        // Quota bar row
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "${strings.quotaLabel}: ${profile.quotaPercent}%",
                    color = PyColors.GoldLight,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                if (profile.quotaNote.isNotBlank()) {
                    Text(profile.quotaNote, color = PyColors.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            QuotaProgressBar(percent = profile.quotaPercent)
        }

        // Security / Kill-Switch Status Badge Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val (badgeText, badgeColor, badgeBg, icon) = when {
                !profile.isTunnelRequired -> Quad(strings.directMode, PyColors.Muted, PyColors.CardElevated, Icons.Default.Shield)
                isConnected -> Quad("${profile.tunnelConfig.protocol.name} • ${profile.tunnelConfig.endpoint}", PyColors.Emerald, PyColors.EmeraldBg, Icons.Default.Shield)
                isConnecting -> Quad(strings.tunnelConnecting, PyColors.Amber, Color(0x26FBBF24), Icons.Default.Lock)
                isFailed -> Quad(strings.tunnelFailed, PyColors.Crimson, PyColors.CrimsonBg, Icons.Default.Lock)
                else -> Quad(strings.lockedNeedTunnel, PyColors.GoldLight, PyColors.GoldSoftBg, Icons.Default.Lock)
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text(badgeText, color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isUnlocked) "${strings.openSession} →" else "🔒",
                color = if (isUnlocked) PyColors.GoldLight else PyColors.Amber,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
