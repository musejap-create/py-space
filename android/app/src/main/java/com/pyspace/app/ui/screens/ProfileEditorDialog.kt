package com.pyspace.app.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pyspace.app.data.ProxyProtocol
import com.pyspace.app.data.TunnelConfig
import com.pyspace.app.data.TunnelConnectionState
import com.pyspace.app.data.WorkspaceProfile
import com.pyspace.app.i18n.Strings
import com.pyspace.app.network.ConfigParser
import com.pyspace.app.network.TunnelRuntimeStatus
import com.pyspace.app.ui.theme.PyColors
import com.pyspace.app.ui.theme.QuotaProgressBar

private val colorPalette = listOf(0xFFF2D06B, 0xFF34D399, 0xFF60A5FA, 0xFFF472B6, 0xFFA78BFA, 0xFFFB923C)

@Composable
fun ProfileEditorDialog(
    initial: WorkspaceProfile?,
    isNew: Boolean,
    tunnelStatus: TunnelRuntimeStatus,
    strings: Strings,
    onDismiss: () -> Unit,
    onSave: (WorkspaceProfile) -> Unit,
    onDelete: (() -> Unit)?,
    onToggleTunnel: (WorkspaceProfile) -> Unit,
    onDetectIp: (WorkspaceProfile) -> Unit,
    onResetCookies: (WorkspaceProfile) -> Unit,
    onCopyCookies: (WorkspaceProfile) -> Unit
) {
    val context = LocalContext.current

    var name by remember { mutableStateOf(initial?.name ?: "") }
    var role by remember { mutableStateOf(initial?.role ?: "Agent") }
    var url by remember { mutableStateOf(initial?.url ?: "https://muse.ai") }
    var colorHex by remember { mutableStateOf(initial?.colorHex ?: colorPalette.first()) }
    var quota by remember { mutableFloatStateOf((initial?.quotaPercent ?: 100).toFloat()) }
    var quotaNote by remember { mutableStateOf(initial?.quotaNote ?: "") }
    var desktopMode by remember { mutableStateOf(initial?.desktopMode ?: false) }
    var inRoom by remember { mutableStateOf(initial?.inCommandRoom ?: true) }

    var proxyTab by remember { mutableStateOf("config") }
    var protocol by remember { mutableStateOf(initial?.tunnelConfig?.protocol ?: ProxyProtocol.DIRECT) }
    var host by remember { mutableStateOf(initial?.tunnelConfig?.host ?: "") }
    var portText by remember { mutableStateOf((initial?.tunnelConfig?.port ?: 0).let { if (it > 0) it.toString() else "" }) }
    var user by remember { mutableStateOf(initial?.tunnelConfig?.username ?: "") }
    var pass by remember { mutableStateOf(initial?.tunnelConfig?.password ?: "") }
    var rawConfig by remember { mutableStateOf(initial?.tunnelConfig?.rawConfig ?: "") }
    var fileName by remember { mutableStateOf(initial?.tunnelConfig?.fileName ?: "") }
    var parseFeedback by remember { mutableStateOf("") }
    var parseOk by remember { mutableStateOf(true) }

    fun buildCurrentProfile(): WorkspaceProfile = WorkspaceProfile(
        id = initial?.id ?: "ws_${System.currentTimeMillis()}",
        name = name.trim().ifBlank { "Workspace" },
        role = role.trim().ifBlank { "Agent" },
        url = url.trim().ifBlank { "https://muse.ai" },
        colorHex = colorHex,
        quotaPercent = quota.toInt().coerceIn(0, 100),
        quotaNote = quotaNote.trim(),
        desktopMode = desktopMode,
        pinned = initial?.pinned ?: false,
        inCommandRoom = inRoom,
        tunnelConfig = TunnelConfig(
            protocol = protocol,
            host = host.trim(),
            port = portText.toIntOrNull() ?: 0,
            username = user.trim(),
            password = pass,
            rawConfig = rawConfig,
            fileName = fileName
        ),
        lastActiveMs = System.currentTimeMillis()
    )

    fun applyParsedConfig(text: String, pickedFile: String) {
        val result = ConfigParser.parse(text, pickedFile)
        result.onSuccess { cfg ->
            protocol = cfg.protocol
            host = cfg.host
            portText = if (cfg.port > 0) cfg.port.toString() else ""
            user = cfg.username
            pass = cfg.password
            rawConfig = cfg.rawConfig
            fileName = cfg.fileName
            parseOk = true
            parseFeedback = "✓ ${cfg.protocol.name} → ${cfg.endpoint}" +
                if (cfg.username.isNotBlank()) " (${cfg.username})" else ""
        }.onFailure { err ->
            parseOk = false
            parseFeedback = err.message ?: "Invalid config"
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val pickedName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: "config.conf"
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull().orEmpty()
            if (content.isNotBlank()) {
                rawConfig = content
                fileName = pickedName
                applyParsedConfig(content, pickedName)
            } else {
                parseOk = false
                parseFeedback = "Could not read selected file"
            }
        }
    }

    val isThisConnected = !isNew && tunnelStatus.activeProfileId == initial?.id &&
        tunnelStatus.state == TunnelConnectionState.CONNECTED

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 720.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(PyColors.Card)
                .border(1.dp, PyColors.GoldBorder, RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isNew) strings.addWorkspace else strings.editWorkspace,
                    color = PyColors.GoldLight,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                if (!isNew && onDelete != null) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = strings.deleteWorkspace,
                        tint = PyColors.Crimson,
                        modifier = Modifier.size(22.dp).clickable { onDelete() }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Color picker
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    colorPalette.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (colorHex == hex) 2.5.dp else 0.dp,
                                    color = PyColors.Ivory,
                                    shape = CircleShape
                                )
                                .clickable { colorHex = hex }
                        )
                    }
                }

                GoldField(name, { name = it }, strings.nameLabel)
                GoldField(role, { role = it }, strings.roleLabel)
                GoldField(url, { url = it }, strings.urlLabel)

                // Quota bar editor
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PyColors.Obsidian)
                        .border(1.dp, PyColors.SubtleBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(strings.quotaLabel, color = PyColors.Ivory, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("${quota.toInt()}%", color = PyColors.GoldLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    QuotaProgressBar(percent = quota.toInt())
                    Slider(
                        value = quota,
                        onValueChange = { quota = it },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(thumbColor = PyColors.GoldLight, activeTrackColor = PyColors.Gold)
                    )
                    GoldField(quotaNote, { quotaNote = it }, strings.quotaNoteLabel)
                }

                // Tunnel / Proxy Section
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(PyColors.Obsidian)
                        .border(1.dp, PyColors.GoldBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(strings.tunnelSectionTitle, color = PyColors.GoldLight, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        if (protocol != ProxyProtocol.DIRECT) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (isThisConnected) PyColors.Gold else PyColors.CardElevated)
                                    .border(1.dp, PyColors.GoldBorder, RoundedCornerShape(999.dp))
                                    .clickable { onToggleTunnel(buildCurrentProfile()) }
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (isThisConnected) "ON" else "OFF",
                                    color = if (isThisConnected) PyColors.Obsidian else PyColors.GoldLight,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    // Connected To & Detect IP Status
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(PyColors.Card)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.connectedToLabel, color = PyColors.Muted, fontSize = 10.sp)
                            Text(
                                text = when {
                                    isThisConnected -> "${protocol.name} • $host:$portText"
                                    protocol == ProxyProtocol.DIRECT -> strings.directMode
                                    host.isNotBlank() -> "${protocol.name} • $host:$portText (Standby)"
                                    else -> "—"
                                },
                                color = if (isThisConnected) PyColors.Emerald else PyColors.Ivory,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (tunnelStatus.ipInfo.ip.isNotBlank()) {
                                Text("IP: ${tunnelStatus.ipInfo.display}", color = PyColors.GoldLight, fontSize = 10.sp)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, PyColors.GoldBorder, RoundedCornerShape(6.dp))
                                .clickable { onDetectIp(buildCurrentProfile()) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (tunnelStatus.isDetectingIp) "..." else strings.detectIp,
                                color = PyColors.GoldLight,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Mode Tabs: Config / Manual
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("config" to strings.configTab, "manual" to strings.manualTab).forEach { (key, label) ->
                            val selected = proxyTab == key
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) PyColors.Gold else PyColors.CardElevated)
                                    .clickable { proxyTab = key }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) PyColors.Obsidian else PyColors.Muted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (proxyTab == "config") {
                        OutlinedButton(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, PyColors.GoldBorder)
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = null, tint = PyColors.GoldLight, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = fileName.ifBlank { strings.importConfigFile },
                                color = PyColors.GoldLight,
                                fontSize = 11.sp
                            )
                        }

                        OutlinedTextField(
                            value = rawConfig,
                            onValueChange = { rawConfig = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(strings.pasteConfigHint, fontSize = 10.sp, color = PyColors.Muted) },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PyColors.Gold,
                                unfocusedBorderColor = PyColors.SubtleBorder,
                                focusedTextColor = PyColors.Ivory,
                                unfocusedTextColor = PyColors.Ivory
                            )
                        )

                        Button(
                            onClick = { applyParsedConfig(rawConfig, fileName) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = PyColors.Gold, contentColor = PyColors.Obsidian),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(strings.parseApplyConfig, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }

                        if (parseFeedback.isNotBlank()) {
                            Text(
                                text = parseFeedback,
                                color = if (parseOk) PyColors.Emerald else PyColors.Crimson,
                                fontSize = 11.sp
                            )
                        }
                    } else {
                        // Manual protocol chips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ProxyProtocol.entries.forEach { p ->
                                val sel = protocol == p
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (sel) PyColors.GoldSoftBg else PyColors.CardElevated)
                                        .border(1.dp, if (sel) PyColors.Gold else PyColors.SubtleBorder, RoundedCornerShape(6.dp))
                                        .clickable { protocol = p }
                                        .padding(vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (p == ProxyProtocol.WIREGUARD) "WG" else p.name,
                                        color = if (sel) PyColors.GoldLight else PyColors.Muted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        if (protocol != ProxyProtocol.DIRECT) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.weight(2f)) { GoldField(host, { host = it }, strings.hostLabel) }
                                Box(Modifier.weight(1f)) { GoldField(portText, { portText = it }, strings.portLabel) }
                            }
                            if (protocol != ProxyProtocol.WIREGUARD) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(Modifier.weight(1f)) { GoldField(user, { user = it }, strings.usernameLabel) }
                                    Box(Modifier.weight(1f)) { GoldField(pass, { pass = it }, strings.passwordLabel, isPassword = true) }
                                }
                            }
                        }
                    }
                }

                // Toggles
                ToggleRow(strings.desktopModeLabel, desktopMode) { desktopMode = it }
                ToggleRow(strings.includeInRoomLabel, inRoom) { inRoom = it }

                if (!isNew && initial != null) {
                    HorizontalDivider(color = PyColors.SubtleBorder)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onCopyCookies(initial) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, PyColors.GoldBorder)
                        ) {
                            Text(strings.exportCookies, color = PyColors.GoldLight, fontSize = 10.sp)
                        }
                        OutlinedButton(
                            onClick = { onResetCookies(initial) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, PyColors.Crimson)
                        ) {
                            Text(strings.resetCookies, color = PyColors.Crimson, fontSize = 10.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, PyColors.SubtleBorder)
                ) {
                    Text(strings.cancel, color = PyColors.Muted)
                }
                Button(
                    onClick = { onSave(buildCurrentProfile()) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = PyColors.Gold, contentColor = PyColors.Obsidian),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(strings.save, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun GoldField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isPassword: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label, fontSize = 11.sp, color = PyColors.Muted) },
        singleLine = true,
        visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        shape = RoundedCornerShape(10.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PyColors.Gold,
            unfocusedBorderColor = PyColors.SubtleBorder,
            focusedContainerColor = PyColors.CardElevated,
            unfocusedContainerColor = PyColors.CardElevated,
            focusedTextColor = PyColors.Ivory,
            unfocusedTextColor = PyColors.Ivory
        )
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = PyColors.Ivory, fontSize = 12.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PyColors.Obsidian,
                checkedTrackColor = PyColors.Gold
            )
        )
    }
}
