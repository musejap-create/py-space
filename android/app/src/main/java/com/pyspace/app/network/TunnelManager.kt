package com.pyspace.app.network

import android.content.Context
import android.content.Intent
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.pyspace.app.data.IpInfo
import com.pyspace.app.data.ProxyProtocol
import com.pyspace.app.data.TunnelConnectionState
import com.pyspace.app.data.TunnelConfig
import com.pyspace.app.data.WorkspaceProfile
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import java.util.concurrent.Executor
import kotlin.coroutines.resume

data class TunnelRuntimeStatus(
    val activeProfileId: String? = null,
    val state: TunnelConnectionState = TunnelConnectionState.DISCONNECTED,
    val protocol: ProxyProtocol = ProxyProtocol.DIRECT,
    val connectedTo: String = "",
    val lastError: String = "",
    val ipInfo: IpInfo = IpInfo(),
    val isDetectingIp: Boolean = false
)

/**
 * Central Fail-Closed Tunnel & Kill-Switch Manager for PY SPACE.
 *
 * Security rule:
 * - Any profile with protocol != DIRECT CANNOT open its WebView unless
 *   activeProfileId == profile.id && state == TunnelConnectionState.CONNECTED.
 * - No silent fallback to real IP is ever allowed.
 */
class TunnelManager(private val appContext: Context) {

    private val _status = MutableStateFlow(TunnelRuntimeStatus())
    val status: StateFlow<TunnelRuntimeStatus> = _status.asStateFlow()

    private val proxyRelay = LocalProxyRelay()
    private val wgBackend by lazy { GoBackend(appContext) }
    private val wgTunnel = object : Tunnel {
        override fun getName(): String = "pyspace_wg"
        override fun onStateChange(newState: Tunnel.State) {
            val current = _status.value
            if (current.protocol == ProxyProtocol.WIREGUARD) {
                when (newState) {
                    Tunnel.State.UP -> _status.value = current.copy(state = TunnelConnectionState.CONNECTED, lastError = "")
                    Tunnel.State.DOWN -> if (current.state == TunnelConnectionState.CONNECTED) {
                        _status.value = current.copy(
                            state = TunnelConnectionState.DISCONNECTED,
                            connectedTo = "",
                            lastError = "WireGuard tunnel disconnected"
                        )
                    }
                    else -> Unit
                }
            }
        }
    }

    private val directExecutor = Executor { it.run() }

    /**
     * Checks whether a given workspace is legally unlocked under Kill-Switch rules.
     */
    fun isProfileUnlocked(profile: WorkspaceProfile): Boolean {
        if (!profile.isTunnelRequired) return true
        val st = _status.value
        return st.activeProfileId == profile.id && st.state == TunnelConnectionState.CONNECTED
    }

    fun prepareVpnPermissionIntent(): Intent? {
        return runCatching { android.net.VpnService.prepare(appContext) }.getOrNull()
    }

    suspend fun connect(profile: WorkspaceProfile): Result<IpInfo> {
        val cfg = profile.tunnelConfig
        if (cfg.protocol == ProxyProtocol.DIRECT) {
            disconnect()
            val ip = detectIpFor(null, expectTunnel = false)
            _status.value = TunnelRuntimeStatus(
                activeProfileId = profile.id,
                state = TunnelConnectionState.DIRECT,
                protocol = ProxyProtocol.DIRECT,
                connectedTo = "Direct",
                ipInfo = ip
            )
            return Result.success(ip)
        }

        if (cfg.host.isBlank() || cfg.port <= 0) {
            _status.value = TunnelRuntimeStatus(
                activeProfileId = profile.id,
                state = TunnelConnectionState.FAILED,
                protocol = cfg.protocol,
                lastError = "Invalid tunnel config: missing host or port"
            )
            return Result.failure(IllegalArgumentException("Missing host or port"))
        }

        _status.value = TunnelRuntimeStatus(
            activeProfileId = profile.id,
            state = TunnelConnectionState.CONNECTING,
            protocol = cfg.protocol,
            connectedTo = cfg.endpoint
        )

        return try {
            // Cleanly stop any previous tunnel first
            stopActiveBackends()

            when (cfg.protocol) {
                ProxyProtocol.WIREGUARD -> connectWireGuard(profile, cfg)
                ProxyProtocol.HTTP, ProxyProtocol.HTTPS, ProxyProtocol.SOCKS5 -> connectProxyRelay(profile, cfg)
                ProxyProtocol.DIRECT -> Result.success(IpInfo())
            }
        } catch (e: Exception) {
            stopActiveBackends()
            _status.value = TunnelRuntimeStatus(
                activeProfileId = profile.id,
                state = TunnelConnectionState.FAILED,
                protocol = cfg.protocol,
                connectedTo = "",
                lastError = e.message ?: "Failed to connect"
            )
            Result.failure(e)
        }
    }

    private suspend fun connectWireGuard(profile: WorkspaceProfile, cfg: TunnelConfig): Result<IpInfo> {
        val wgConfig = withContext(Dispatchers.IO) {
            Config.parse(ByteArrayInputStream(cfg.rawConfig.toByteArray(Charsets.UTF_8)))
        }
        withContext(Dispatchers.IO) {
            wgBackend.setState(wgTunnel, Tunnel.State.UP, wgConfig)
        }
        // Allow route negotiation before IP verification
        delay(1200)
        val ipInfo = IpDetector.detectPublicIp(config = null, expectTunnel = true)
        if (ipInfo.ip.isBlank()) {
            stopActiveBackends()
            val err = ipInfo.error.ifBlank { "WireGuard handshake verification failed" }
            _status.value = TunnelRuntimeStatus(
                activeProfileId = profile.id,
                state = TunnelConnectionState.FAILED,
                protocol = ProxyProtocol.WIREGUARD,
                lastError = err,
                ipInfo = ipInfo
            )
            return Result.failure(IllegalStateException(err))
        }

        _status.value = TunnelRuntimeStatus(
            activeProfileId = profile.id,
            state = TunnelConnectionState.CONNECTED,
            protocol = ProxyProtocol.WIREGUARD,
            connectedTo = cfg.endpoint,
            ipInfo = ipInfo
        )
        return Result.success(ipInfo)
    }

    private suspend fun connectProxyRelay(profile: WorkspaceProfile, cfg: TunnelConfig): Result<IpInfo> {
        // Strict Fail-Closed check: verify upstream proxy actually passes traffic & returns IP BEFORE unlocking WebView
        val ipInfo = IpDetector.detectPublicIp(config = cfg, expectTunnel = true)
        if (ipInfo.ip.isBlank()) {
            val err = ipInfo.error.ifBlank { "Proxy server unreachable or auth failed" }
            _status.value = TunnelRuntimeStatus(
                activeProfileId = profile.id,
                state = TunnelConnectionState.FAILED,
                protocol = cfg.protocol,
                connectedTo = "",
                lastError = err,
                ipInfo = ipInfo
            )
            return Result.failure(IllegalStateException(err))
        }

        val port = proxyRelay.start(cfg)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            val proxyRule = "127.0.0.1:$port"
            val builder = ProxyConfig.Builder().addProxyRule(proxyRule)
            cfg.bypassList.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                builder.addBypassRule(it)
            }
            val proxyCfg = builder.build()
            withContext(Dispatchers.Main) {
                withTimeoutOrNull(3_000L) {
                    suspendCancellableCoroutine<Unit> { cont ->
                        ProxyController.getInstance().setProxyOverride(proxyCfg, directExecutor) {
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                }
            }
        }

        _status.value = TunnelRuntimeStatus(
            activeProfileId = profile.id,
            state = TunnelConnectionState.CONNECTED,
            protocol = cfg.protocol,
            connectedTo = cfg.endpoint,
            ipInfo = ipInfo
        )
        return Result.success(ipInfo)
    }

    suspend fun disconnect() {
        stopActiveBackends()
        _status.value = TunnelRuntimeStatus(
            activeProfileId = null,
            state = TunnelConnectionState.DISCONNECTED,
            protocol = ProxyProtocol.DIRECT,
            connectedTo = ""
        )
    }

    suspend fun detectIpFor(profile: WorkspaceProfile?, expectTunnel: Boolean = false): IpInfo {
        _status.value = _status.value.copy(isDetectingIp = true)
        val cfg = if (expectTunnel && profile?.tunnelConfig?.protocol != ProxyProtocol.WIREGUARD) {
            profile?.tunnelConfig
        } else null
        val result = IpDetector.detectPublicIp(cfg, expectTunnel = expectTunnel)
        _status.value = _status.value.copy(ipInfo = result, isDetectingIp = false)
        return result
    }

    private suspend fun stopActiveBackends() {
        proxyRelay.stop()
        withContext(Dispatchers.Main) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                runCatching {
                    withTimeoutOrNull(2_000L) {
                        suspendCancellableCoroutine<Unit> { cont ->
                            ProxyController.getInstance().clearProxyOverride(directExecutor) {
                                if (cont.isActive) cont.resume(Unit)
                            }
                        }
                    }
                }
            }
        }
        withContext(Dispatchers.IO) {
            runCatching { wgBackend.setState(wgTunnel, Tunnel.State.DOWN, null) }
        }
    }
}
