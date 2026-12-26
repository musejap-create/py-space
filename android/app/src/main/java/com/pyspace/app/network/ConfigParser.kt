package com.pyspace.app.network

import com.pyspace.app.data.ProxyProtocol
import com.pyspace.app.data.TunnelConfig
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder

object ConfigParser {

    fun parse(rawInput: String, fileName: String = ""): Result<TunnelConfig> {
        val raw = rawInput.trim()
        if (raw.isEmpty()) {
            return Result.failure(IllegalArgumentException("Config is empty"))
        }

        // 1. WireGuard .conf format
        if (raw.contains("[Interface]", ignoreCase = true) && raw.contains("[Peer]", ignoreCase = true)) {
            val endpointMatch = Regex("""(?im)^\s*Endpoint\s*=\s*([^\s#;]+)""").find(raw)
            val endpointStr = endpointMatch?.groupValues?.get(1)?.trim() ?: ""
            val (host, port) = splitHostPort(endpointStr, defaultPort = 51820)
            if (host.isBlank()) {
                return Result.failure(IllegalArgumentException("WireGuard Endpoint not found"))
            }
            return Result.success(
                TunnelConfig(
                    protocol = ProxyProtocol.WIREGUARD,
                    host = host,
                    port = port,
                    rawConfig = raw,
                    fileName = fileName.ifBlank { "wireguard.conf" }
                )
            )
        }

        // 2. JSON config format
        if (raw.startsWith("{")) {
            return runCatching {
                val obj = JSONObject(raw)
                val typeRaw = obj.optString("type", obj.optString("protocol", "http")).uppercase()
                val protocol = when (typeRaw) {
                    "SOCKS", "SOCKS5" -> ProxyProtocol.SOCKS5
                    "HTTPS" -> ProxyProtocol.HTTPS
                    "WIREGUARD", "WG" -> ProxyProtocol.WIREGUARD
                    "DIRECT", "NONE" -> ProxyProtocol.DIRECT
                    else -> ProxyProtocol.HTTP
                }
                val host = obj.optString("host", obj.optString("server", "")).trim()
                val port = obj.optInt("port", if (protocol == ProxyProtocol.SOCKS5) 1080 else 8080)
                val user = obj.optString("username", obj.optString("user", "")).trim()
                val pass = obj.optString("password", obj.optString("pass", "")).trim()
                val bypass = obj.optString("bypass", "localhost,127.0.0.1")
                if (protocol != ProxyProtocol.DIRECT && host.isBlank()) {
                    throw IllegalArgumentException("JSON config missing 'host'")
                }
                TunnelConfig(
                    protocol = protocol,
                    host = host,
                    port = port,
                    username = user,
                    password = pass,
                    rawConfig = raw,
                    fileName = fileName.ifBlank { "proxy.json" },
                    bypassList = bypass
                )
            }
        }

        // 3. URI format: http://user:pass@host:port | socks5://...
        val firstLine = raw.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
            ?: return Result.failure(IllegalArgumentException("No valid config line found"))

        if (firstLine.contains("://")) {
            return runCatching {
                val uri = URI(firstLine)
                val protocol = when (uri.scheme?.lowercase()) {
                    "socks5", "socks5h", "socks" -> ProxyProtocol.SOCKS5
                    "https" -> ProxyProtocol.HTTPS
                    "http" -> ProxyProtocol.HTTP
                    else -> throw IllegalArgumentException("Unsupported scheme: ${uri.scheme}")
                }
                val host = uri.host ?: throw IllegalArgumentException("Missing host in URI")
                val port = if (uri.port > 0) uri.port else if (protocol == ProxyProtocol.SOCKS5) 1080 else 8080
                var user = ""
                var pass = ""
                if (!uri.rawUserInfo.isNullOrBlank()) {
                    val split = uri.rawUserInfo.split(":", limit = 2)
                    user = URLDecoder.decode(split[0], "UTF-8")
                    if (split.size > 1) pass = URLDecoder.decode(split[1], "UTF-8")
                }
                TunnelConfig(
                    protocol = protocol,
                    host = host,
                    port = port,
                    username = user,
                    password = pass,
                    rawConfig = firstLine,
                    fileName = fileName
                )
            }
        }

        // 4. Provider short format: host:port:user:pass or host:port
        val parts = firstLine.split(":")
        if (parts.size >= 2) {
            val host = parts[0].trim()
            val port = parts[1].trim().toIntOrNull()
                ?: return Result.failure(IllegalArgumentException("Invalid port: ${parts[1]}"))
            val user = parts.getOrNull(2)?.trim().orEmpty()
            val pass = parts.getOrNull(3)?.trim().orEmpty()
            if (host.isBlank()) return Result.failure(IllegalArgumentException("Missing host"))
            return Result.success(
                TunnelConfig(
                    protocol = ProxyProtocol.HTTP,
                    host = host,
                    port = port,
                    username = user,
                    password = pass,
                    rawConfig = firstLine,
                    fileName = fileName
                )
            )
        }

        return Result.failure(IllegalArgumentException("Unrecognized proxy or WireGuard config format"))
    }

    private fun splitHostPort(endpoint: String, defaultPort: Int): Pair<String, Int> {
        if (endpoint.isBlank()) return "" to defaultPort
        val idx = endpoint.lastIndexOf(':')
        return if (idx > 0 && idx < endpoint.length - 1) {
            val host = endpoint.substring(0, idx).trim('[', ']')
            val port = endpoint.substring(idx + 1).toIntOrNull() ?: defaultPort
            host to port
        } else {
            endpoint to defaultPort
        }
    }
}
