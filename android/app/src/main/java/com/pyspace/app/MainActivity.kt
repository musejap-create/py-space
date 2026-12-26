package com.pyspace.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pyspace.app.data.BackupManager
import com.pyspace.app.data.BackupPayload
import com.pyspace.app.data.InvalidPassphraseException
import com.pyspace.app.data.PassphraseRequiredException
import com.pyspace.app.data.ProxyProtocol
import com.pyspace.app.data.RestoreMode
import com.pyspace.app.data.RoomRunRecord
import com.pyspace.app.data.TunnelConnectionState
import com.pyspace.app.data.WorkspaceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.pyspace.app.i18n.AppStrings
import com.pyspace.app.network.CloudflareSyncClient
import com.pyspace.app.ui.screens.CommandRoomScreen
import com.pyspace.app.ui.screens.ProfileEditorDialog
import com.pyspace.app.ui.screens.SettingsScreen
import com.pyspace.app.ui.screens.WorkspaceSessionScreen
import com.pyspace.app.ui.screens.WorkspacesScreen
import com.pyspace.app.ui.theme.PyColors
import com.pyspace.app.ui.theme.PySpaceTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as PySpaceApp
        setContent {
            PySpaceTheme {
                PySpaceRoot(app)
            }
        }
    }
}

private enum class BottomTab { WORKSPACES, ROOM, SETTINGS }

@Composable
private fun PySpaceRoot(app: PySpaceApp) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var workspaces by remember { mutableStateOf(app.repository.loadWorkspaces()) }
    var settings by remember { mutableStateOf(app.repository.loadSettings()) }
    val strings = remember(settings.language) { AppStrings.of(settings.language) }
    val tunnelStatus by app.tunnelManager.status.collectAsState()

    var currentTab by remember { mutableStateOf(BottomTab.WORKSPACES) }
    var activeSessionProfile by remember { mutableStateOf<WorkspaceProfile?>(null) }
    var editingProfile by remember { mutableStateOf<WorkspaceProfile?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var pendingVpnProfile by remember { mutableStateOf<WorkspaceProfile?>(null) }

    var roomRuns by remember { mutableStateOf<List<RoomRunRecord>>(emptyList()) }
    var roomRunning by remember { mutableStateOf(false) }

    var backupStatus by remember { mutableStateOf("") }
    var backupStatusIsError by remember { mutableStateOf(false) }
    var pendingExportPassphrase by remember { mutableStateOf("") }
    var pendingImportPassphrase by remember { mutableStateOf("") }
    var pendingRestoreMode by remember { mutableStateOf(RestoreMode.MERGE) }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun setBackupFeedback(msg: String, isError: Boolean = false) {
        backupStatus = msg
        backupStatusIsError = isError
        toast(msg)
    }

    fun saveWorkspaces(updated: List<WorkspaceProfile>) {
        workspaces = updated
        app.repository.saveWorkspaces(updated)
    }

    fun formatRestoreError(err: Throwable): String = when (err) {
        is PassphraseRequiredException -> strings.backupPassphraseRequired
        is InvalidPassphraseException -> strings.backupWrongPassphrase
        else -> "Restore error: ${err.message}"
    }

    fun applyRestoredPayload(payload: BackupPayload, mode: RestoreMode, sourceLabel: String) {
        val merged = BackupManager.applyWorkspaces(workspaces, payload.workspaces, mode)
        saveWorkspaces(merged)
        val updatedSettings = settings.copy(
            language = payload.language ?: settings.language,
            autoSwitchTunnelOnOpen = payload.autoSwitchTunnelOnOpen ?: settings.autoSwitchTunnelOnOpen,
            cloudflareWorkerUrl = payload.cloudflareWorkerUrl ?: settings.cloudflareWorkerUrl,
            cloudflareApiToken = payload.cloudflareApiToken ?: settings.cloudflareApiToken,
            selectors = payload.selectors ?: settings.selectors
        )
        settings = updatedSettings
        app.repository.saveSettings(updatedSettings)
        val encTag = if (payload.wasEncrypted) "AES-256" else "metadata"
        val modeTag = if (mode == RestoreMode.MERGE) "Merge" else "Replace"
        setBackupFeedback("✓ $sourceLabel ($modeTag, ${payload.workspaces.size} → ${merged.size} akun, $encTag)")
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pass = pendingExportPassphrase
        val snapshotWorkspaces = workspaces
        val snapshotSettings = settings
        scope.launch {
            runCatching {
                val json = withContext(Dispatchers.Default) {
                    BackupManager.exportBackup(snapshotWorkspaces, snapshotSettings, pass)
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Cannot write file")
                }
            }.onSuccess {
                val encTag = if (pass.trim().isNotEmpty()) "AES-256" else "metadata"
                setBackupFeedback("✓ Export selesai (${snapshotWorkspaces.size} akun, $encTag)")
            }.onFailure { err ->
                setBackupFeedback("Export error: ${err.message}", isError = true)
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pass = pendingImportPassphrase
        val mode = pendingRestoreMode
        scope.launch {
            runCatching {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Cannot read file")
                }
                withContext(Dispatchers.Default) {
                    BackupManager.importBackup(raw, pass).getOrThrow()
                }
            }.onSuccess { payload ->
                applyRestoredPayload(payload, mode, "Restore file selesai")
            }.onFailure { err ->
                setBackupFeedback(formatRestoreError(err), isError = true)
            }
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) {
            notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        app.tunnelManager.detectIpFor(null, expectTunnel = false)
    }

    fun launchConnect(profile: WorkspaceProfile) {
        scope.launch {
            val result = app.tunnelManager.connect(profile)
            result.onSuccess { ip ->
                toast("Connected → ${ip.display}")
            }.onFailure { err ->
                toast("Kill-Switch Blocked: ${err.message}")
            }
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val pending = pendingVpnProfile
        pendingVpnProfile = null
        if (res.resultCode == Activity.RESULT_OK && pending != null) {
            launchConnect(pending)
        } else if (pending != null) {
            toast("VPN permission denied — session stays locked")
        }
    }

    fun connectOrDisconnect(profile: WorkspaceProfile, toggleOffIfSame: Boolean = true) {
        val isSameConnected = tunnelStatus.activeProfileId == profile.id &&
            tunnelStatus.state == TunnelConnectionState.CONNECTED
        if (toggleOffIfSame && isSameConnected) {
            scope.launch {
                app.tunnelManager.disconnect()
                toast("Tunnel OFF")
            }
            return
        }
        if (profile.tunnelConfig.protocol == ProxyProtocol.WIREGUARD) {
            val prep = app.tunnelManager.prepareVpnPermissionIntent()
            if (prep != null) {
                pendingVpnProfile = profile
                vpnPermissionLauncher.launch(prep)
                return
            }
        }
        launchConnect(profile)
    }

    fun openWorkspace(profile: WorkspaceProfile) {
        val touched = profile.copy(lastActiveMs = System.currentTimeMillis())
        saveWorkspaces(workspaces.map { if (it.id == touched.id) touched else it })
        activeSessionProfile = touched
        if (touched.isTunnelRequired && settings.autoSwitchTunnelOnOpen && !app.tunnelManager.isProfileUnlocked(touched)) {
            connectOrDisconnect(touched, toggleOffIfSame = false)
        }
    }

    // Active isolated WebView session (with Fail-Closed Kill-Switch gate)
    val session = activeSessionProfile
    if (session != null) {
        WorkspaceSessionScreen(
            profile = workspaces.find { it.id == session.id } ?: session,
            allWorkspaces = workspaces,
            tunnelStatus = tunnelStatus,
            webViewManager = app.webViewManager,
            strings = strings,
            onBack = { activeSessionProfile = null },
            onSwitchProfile = { next -> openWorkspace(next) },
            onConnectNow = { p -> connectOrDisconnect(p, toggleOffIfSame = false) },
            onEditTunnel = { p ->
                isCreatingNew = false
                editingProfile = p
            }
        )
    } else {
        Scaffold(
            containerColor = PyColors.Obsidian,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PyColors.Card)
                        .border(width = 0.5.dp, color = PyColors.GoldBorder)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(PyColors.GoldBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("PY", color = PyColors.Obsidian, fontWeight = FontWeight.Black, fontSize = 14.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("PY SPACE", color = PyColors.Ivory, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "v${BuildConfig.VERSION_NAME}",
                                    color = PyColors.GoldLight,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(PyColors.GoldSoftBg)
                                        .border(0.5.dp, PyColors.GoldBorder, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                            Text(strings.appSubtitle, color = PyColors.Muted, fontSize = 10.sp)
                        }
                    }
                    // Quick ID | EN Toggle Pill
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(PyColors.Obsidian)
                            .border(1.dp, PyColors.GoldBorder, RoundedCornerShape(8.dp))
                            .padding(2.dp)
                    ) {
                        listOf("id" to "ID", "en" to "EN").forEach { (code, label) ->
                            val sel = settings.language == code
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (sel) PyColors.Gold else PyColors.Obsidian)
                                    .clickable {
                                        val updated = settings.copy(language = code)
                                        settings = updated
                                        app.repository.saveSettings(updated)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(label, color = if (sel) PyColors.Obsidian else PyColors.Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            bottomBar = {
                NavigationBar(containerColor = PyColors.Card) {
                    NavigationBarItem(
                        selected = currentTab == BottomTab.WORKSPACES,
                        onClick = { currentTab = BottomTab.WORKSPACES },
                        icon = { Icon(Icons.Default.Layers, contentDescription = null) },
                        label = { Text(strings.navWorkspaces, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = PyColors.Obsidian,
                            selectedTextColor = PyColors.GoldLight,
                            indicatorColor = PyColors.Gold,
                            unselectedIconColor = PyColors.Muted,
                            unselectedTextColor = PyColors.Muted
                        )
                    )
                    NavigationBarItem(
                        selected = currentTab == BottomTab.ROOM,
                        onClick = { currentTab = BottomTab.ROOM },
                        icon = { Icon(Icons.Default.Groups, contentDescription = null) },
                        label = { Text(strings.navCommandRoom, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = PyColors.Obsidian,
                            selectedTextColor = PyColors.GoldLight,
                            indicatorColor = PyColors.Gold,
                            unselectedIconColor = PyColors.Muted,
                            unselectedTextColor = PyColors.Muted
                        )
                    )
                    NavigationBarItem(
                        selected = currentTab == BottomTab.SETTINGS,
                        onClick = { currentTab = BottomTab.SETTINGS },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text(strings.navSettings, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = PyColors.Obsidian,
                            selectedTextColor = PyColors.GoldLight,
                            indicatorColor = PyColors.Gold,
                            unselectedIconColor = PyColors.Muted,
                            unselectedTextColor = PyColors.Muted
                        )
                    )
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (currentTab) {
                    BottomTab.WORKSPACES -> WorkspacesScreen(
                        workspaces = workspaces,
                        tunnelStatus = tunnelStatus,
                        strings = strings,
                        isMultiProfileSupported = app.webViewManager.isMultiProfileSupported,
                        onOpenWorkspace = { openWorkspace(it) },
                        onEditWorkspace = {
                            isCreatingNew = false
                            editingProfile = it
                        },
                        onAddWorkspace = {
                            isCreatingNew = true
                            editingProfile = WorkspaceProfile(id = "ws_${System.currentTimeMillis()}", name = "")
                        },
                        onToggleTunnel = { connectOrDisconnect(it, toggleOffIfSame = true) },
                        onDetectIp = {
                            scope.launch {
                                val active = workspaces.find { it.id == tunnelStatus.activeProfileId }
                                val expectTun = active != null && tunnelStatus.state == TunnelConnectionState.CONNECTED
                                val ip = app.tunnelManager.detectIpFor(active, expectTun)
                                toast("IP: ${ip.display}")
                            }
                        }
                    )
                    BottomTab.ROOM -> CommandRoomScreen(
                        workspaces = workspaces,
                        tunnelStatus = tunnelStatus,
                        runs = roomRuns,
                        isRunning = roomRunning,
                        strings = strings,
                        onToggleParticipant = { target ->
                            saveWorkspaces(workspaces.map { if (it.id == target.id) it.copy(inCommandRoom = !it.inCommandRoom) else it })
                        },
                        onDispatchTask = { brief, mode ->
                            val team = workspaces.filter { it.inCommandRoom }
                            if (team.isNotEmpty()) {
                                roomRunning = true
                                scope.launch {
                                    app.commandRoom.executeRun(brief, mode, team) { progress ->
                                        roomRuns = listOf(progress) + roomRuns.filterNot { it.id == progress.id }
                                    }
                                    roomRunning = false
                                }
                            }
                        }
                    )
                    BottomTab.SETTINGS -> SettingsScreen(
                        settings = settings,
                        strings = strings,
                        backupStatus = backupStatus,
                        backupStatusIsError = backupStatusIsError,
                        onUpdateSettings = { updated ->
                            settings = updated
                            app.repository.saveSettings(updated)
                            toast(strings.save)
                        },
                        onExportBackup = { pass ->
                            pendingExportPassphrase = pass
                            exportBackupLauncher.launch(BackupManager.suggestedFileName())
                        },
                        onImportBackup = { pass, mode ->
                            pendingImportPassphrase = pass
                            pendingRestoreMode = mode
                            importBackupLauncher.launch(arrayOf("*/*"))
                        },
                        onPushCloudflare = { s, pass ->
                            scope.launch {
                                CloudflareSyncClient.pushBackup(s.cloudflareWorkerUrl, s.cloudflareApiToken, workspaces, s, pass)
                                    .onSuccess { setBackupFeedback("✓ $it") }
                                    .onFailure { setBackupFeedback("CF Sync Error: ${it.message}", isError = true) }
                            }
                        },
                        onPullCloudflareBackup = { s, pass, mode ->
                            scope.launch {
                                CloudflareSyncClient.pullBackup(s.cloudflareWorkerUrl, s.cloudflareApiToken, pass)
                                    .onSuccess { payload ->
                                        applyRestoredPayload(payload, mode, "Restore Cloudflare selesai")
                                    }
                                    .onFailure { err ->
                                        setBackupFeedback(formatRestoreError(err), isError = true)
                                    }
                            }
                        },
                        onPullSelectors = { s ->
                            scope.launch {
                                CloudflareSyncClient.fetchSelectors(s.cloudflareWorkerUrl, s.cloudflareApiToken)
                                    .onSuccess { sel ->
                                        val updated = s.copy(selectors = sel)
                                        settings = updated
                                        app.repository.saveSettings(updated)
                                        toast("Selectors updated")
                                    }
                                    .onFailure { toast("Fetch Error: ${it.message}") }
                            }
                        }
                    )
                }
            }
        }
    }

    // Create / Edit Profile & Tunnel Config Dialog
    val editTarget = editingProfile
    if (editTarget != null) {
        ProfileEditorDialog(
            initial = editTarget,
            isNew = isCreatingNew,
            tunnelStatus = tunnelStatus,
            strings = strings,
            onDismiss = { editingProfile = null },
            onSave = { saved ->
                if (isCreatingNew) {
                    saveWorkspaces(listOf(saved) + workspaces)
                } else {
                    saveWorkspaces(workspaces.map { if (it.id == saved.id) saved else it })
                    if (activeSessionProfile?.id == saved.id) activeSessionProfile = saved
                }
                editingProfile = null
                toast(strings.save)
            },
            onDelete = if (!isCreatingNew) {
                {
                    app.webViewManager.clearSessionFor(editTarget)
                    saveWorkspaces(workspaces.filterNot { it.id == editTarget.id })
                    if (activeSessionProfile?.id == editTarget.id) activeSessionProfile = null
                    editingProfile = null
                }
            } else null,
            onToggleTunnel = { p ->
                // Save changes before toggling
                if (!isCreatingNew) {
                    saveWorkspaces(workspaces.map { if (it.id == p.id) p else it })
                }
                connectOrDisconnect(p, toggleOffIfSame = true)
            },
            onDetectIp = { p ->
                scope.launch {
                    val expectTun = p.isTunnelRequired
                    val ip = app.tunnelManager.detectIpFor(p, expectTun)
                    toast("IP: ${ip.display}")
                }
            },
            onResetCookies = { p ->
                app.webViewManager.clearSessionFor(p) {
                    runCatching { toast(strings.cookiesCleared) }
                }
            },
            onCopyCookies = { p ->
                val cookieStr = app.webViewManager.readCookiesFor(p)
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("PY SPACE Cookies", cookieStr))
                toast(if (cookieStr.isBlank()) "No cookies yet" else "Copied ${cookieStr.length} chars")
            }
        )
    }
}
