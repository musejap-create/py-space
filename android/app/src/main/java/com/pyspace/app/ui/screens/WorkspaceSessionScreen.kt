package com.pyspace.app.ui.screens

import android.webkit.WebView
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.pyspace.app.data.TunnelConnectionState
import com.pyspace.app.data.WorkspaceProfile
import com.pyspace.app.i18n.Strings
import com.pyspace.app.network.TunnelRuntimeStatus
import com.pyspace.app.ui.theme.PyColors
import com.pyspace.app.webview.IsolatedWebViewManager
import com.pyspace.app.webview.WebLoadError

/**
 * Isolated WebView Workspace Screen with STRICT Fail-Closed Kill-Switch.
 *
 * Security guarantee:
 * When [isUnlocked] is false (tunnel required & not CONNECTED), the WebView is
 * NOT created and NO network request to the workspace URL is ever made.
 * If tunnel drops while open, DisposableEffect / recomposition unmounts it immediately.
 */
@Composable
fun WorkspaceSessionScreen(
    profile: WorkspaceProfile,
    allWorkspaces: List<WorkspaceProfile>,
    tunnelStatus: TunnelRuntimeStatus,
    webViewManager: IsolatedWebViewManager,
    strings: Strings,
    onBack: () -> Unit,
    onSwitchProfile: (WorkspaceProfile) -> Unit,
    onConnectNow: (WorkspaceProfile) -> Unit,
    onEditTunnel: (WorkspaceProfile) -> Unit
) {
    val isThisActive = tunnelStatus.activeProfileId == profile.id
    val isThisConnected = isThisActive && tunnelStatus.state == TunnelConnectionState.CONNECTED
    val isThisConnecting = isThisActive && tunnelStatus.state == TunnelConnectionState.CONNECTING
    val isUnlocked = !profile.isTunnelRequired || isThisConnected

    val normalizedUrl = remember(profile.url) { webViewManager.normalizeUrl(profile.url) }
    var webViewRef by remember(profile.id) { mutableStateOf<WebView?>(null) }
    var loadProgress by remember(profile.id) { mutableIntStateOf(0) }
    var currentUrl by remember(profile.id, normalizedUrl) { mutableStateOf(normalizedUrl) }
    var loadError by remember(profile.id) { mutableStateOf<WebLoadError?>(null) }
    var renderNonce by remember(profile.id) { mutableIntStateOf(0) }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onBack()
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(PyColors.Obsidian)) {
        // Slim Top Session Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PyColors.Card)
                .border(width = 1.dp, color = PyColors.SubtleBorder)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backToWorkspaces, tint = PyColors.GoldLight)
            }
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isUnlocked) PyColors.Emerald else PyColors.Crimson)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(profile.name, color = PyColors.Ivory, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = if (profile.isTunnelRequired && isThisConnected) {
                        "${profile.tunnelConfig.protocol.name} • ${tunnelStatus.connectedTo}"
                    } else if (profile.isTunnelRequired) {
                        strings.lockedNeedTunnel
                    } else {
                        "${strings.directMode} • $currentUrl"
                    },
                    color = if (isUnlocked) PyColors.GoldLight else PyColors.Crimson,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isUnlocked) {
                IconButton(onClick = {
                    loadError = null
                    val wv = webViewRef
                    if (wv != null) {
                        wv.reload()
                    } else {
                        renderNonce++
                    }
                }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Reload", tint = PyColors.Gold)
                }
            }
            IconButton(onClick = { onEditTunnel(profile) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Settings, contentDescription = strings.configureTunnel, tint = PyColors.Gold)
            }
        }

        if (isUnlocked && loadProgress in 1..99) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = PyColors.GoldLight,
                trackColor = PyColors.CardElevated
            )
        }

        // Main Area: Kill-Switch Lock Screen OR Isolated WebView
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (!isUnlocked) {
                // FAIL-CLOSED KILL-SWITCH LOCK SCREEN
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(PyColors.CrimsonBg)
                            .border(1.5.dp, PyColors.Crimson, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isThisConnecting) {
                            CircularProgressIndicator(color = PyColors.GoldLight, modifier = Modifier.size(30.dp), strokeWidth = 2.5.dp)
                        } else {
                            Icon(Icons.Default.Lock, contentDescription = null, tint = PyColors.Crimson, modifier = Modifier.size(34.dp))
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = if (isThisConnecting) strings.tunnelConnecting else strings.killSwitchTitle,
                        color = PyColors.GoldLight,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = strings.killSwitchDesc,
                        color = PyColors.Muted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                    if (isThisActive && tunnelStatus.lastError.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = tunnelStatus.lastError,
                            color = PyColors.Crimson,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(PyColors.CrimsonBg)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = { onConnectNow(profile) },
                        enabled = !isThisConnecting,
                        colors = ButtonDefaults.buttonColors(containerColor = PyColors.Gold, contentColor = PyColors.Obsidian),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(0.8f)
                    ) {
                        Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.retryConnect, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onEditTunnel(profile) },
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, PyColors.GoldBorder),
                        modifier = Modifier.fillMaxWidth(0.8f)
                    ) {
                        Text(strings.configureTunnel, color = PyColors.GoldLight)
                    }
                }
            } else {
                // Only mounted once Kill-Switch verifies tunnel is CONNECTED (or profile is explicitly Direct)
                key(profile.id, renderNonce) {
                    DisposableEffect(profile.id, renderNonce) {
                        onDispose {
                            webViewRef?.stopLoading()
                            webViewRef?.destroy()
                            webViewRef = null
                        }
                    }

                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webViewManager.configureWebView(this, profile)
                                webViewManager.attachSafeClient(
                                    webView = this,
                                    onPageStarted = { url ->
                                        if (url.isNotBlank()) currentUrl = url
                                        loadError = null
                                    },
                                    onPageFinished = { url ->
                                        if (url.isNotBlank()) currentUrl = url
                                        loadProgress = 100
                                    },
                                    onProgressChanged = { p ->
                                        loadProgress = p
                                    },
                                    onError = { err ->
                                        loadError = err
                                    },
                                    onRenderProcessGone = {
                                        renderNonce++
                                    }
                                )
                                loadUrl(normalizedUrl)
                                webViewRef = this
                            }
                        },
                        update = { wv ->
                            webViewRef = wv
                        }
                    )
                }

                val err = loadError
                if (err != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PyColors.Obsidian.copy(alpha = 0.96f))
                            .padding(28.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(PyColors.CrimsonBg)
                                .border(1.5.dp, PyColors.Crimson, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = PyColors.Crimson, modifier = Modifier.size(30.dp))
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = err.title,
                            color = PyColors.GoldLight,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = err.detail,
                            color = PyColors.Ivory,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                        if (err.url.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = err.url,
                                color = PyColors.Muted,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = {
                                loadError = null
                                renderNonce++
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PyColors.Gold, contentColor = PyColors.Obsidian),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(0.75f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { onEditTunnel(profile) },
                            shape = RoundedCornerShape(12.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, PyColors.GoldBorder),
                            modifier = Modifier.fillMaxWidth(0.75f)
                        ) {
                            Text(strings.configureTunnel, color = PyColors.GoldLight)
                        }
                    }
                }
            }
        }

        // 1-Tap Quick Switcher Dock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PyColors.Card)
                .border(1.dp, PyColors.SubtleBorder)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            allWorkspaces.forEach { item ->
                val isCurrent = item.id == profile.id
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isCurrent) PyColors.GoldSoftBg else PyColors.CardElevated)
                        .border(1.dp, if (isCurrent) PyColors.Gold else PyColors.SubtleBorder, RoundedCornerShape(999.dp))
                        .clickable { onSwitchProfile(item) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(Color(item.colorHex)), contentAlignment = Alignment.Center) {
                        Text(item.name.take(1).uppercase(), color = PyColors.Obsidian, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(item.name, color = if (isCurrent) PyColors.GoldLight else PyColors.Ivory, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}
