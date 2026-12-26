package com.pyspace.app.network

import com.pyspace.app.data.IpInfo
import com.pyspace.app.data.ProxyProtocol
import com.pyspace.app.data.TunnelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.URL

object IpDetector {

    suspend fun detectPublicIp(
        config: TunnelConfig? = null,
        expectTunnel: Boolean = false
    ): IpInfo = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val proxy = buildJavaProxy(config)
        val useAuth = config != null &&
            config.protocol != ProxyProtocol.DIRECT &&
            config.protocol != ProxyProtocol.WIREGUARD &&
            config.username.isNotBlank()

        if (useAuth && config != null) {
            Authenticator.setDefault(object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication {
                    return PasswordAuthentication(config.username, config.password.toCharArray())
                }
            })
        } else {
            Authenticator.setDefault(null)
        }

        try {
            // Primary: ipwho.is (returns IP + country code + city)
            val info = fetchJson("https://ipwho.is/", proxy)
            val latency = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(1)
            if (info != null && info.optBoolean("success", true) && info.optString("ip").isNotBlank()) {
                return@withContext IpInfo(
                    ip = info.optString("ip"),
                    country = info.optString("country_code", info.optString("country", "")),
                    city = info.optString("city", ""),
                    latencyMs = latency,
                    viaTunnel = expectTunnel
                )
            }

            // Fallback: api.ipify.org
            val fallback = fetchJson("https://api.ipify.org?format=json", proxy)
            val lat2 = (System.currentTimeMillis() - startMs).toInt().coerceAtLeast(1)
            val ip = fallback?.optString("ip").orEmpty()
            if (ip.isNotBlank()) {
                return@withContext IpInfo(
                    ip = ip,
                    latencyMs = lat2,
                    viaTunnel = expectTunnel
                )
            }

            IpInfo(error = "Unable to detect IP", viaTunnel = expectTunnel)
        } catch (e: Exception) {
            IpInfo(error = e.message ?: "Connection failed", viaTunnel = false)
        }
    }

    private fun buildJavaProxy(config: TunnelConfig?): Proxy {
        if (config == null || config.protocol == ProxyProtocol.DIRECT || config.protocol == ProxyProtocol.WIREGUARD) {
            return Proxy.NO_PROXY
        }
        val type = when (config.protocol) {
            ProxyProtocol.SOCKS5 -> Proxy.Type.SOCKS
            ProxyProtocol.HTTP, ProxyProtocol.HTTPS -> Proxy.Type.HTTP
            else -> return Proxy.NO_PROXY
        }
        return Proxy(type, InetSocketAddress(config.host, config.port))
    }

    private fun fetchJson(urlStr: String, proxy: Proxy): JSONObject? {
        val conn = (URL(urlStr).openConnection(proxy) as HttpURLConnection).apply {
            connectTimeout = 9000
            readTimeout = 9000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode in 200..299) {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                JSONObject(text)
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }
}
