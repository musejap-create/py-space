package com.pyspace.app.data

import org.json.JSONArray
import org.json.JSONObject

enum class ProxyProtocol {
    DIRECT,
    HTTP,
    HTTPS,
    SOCKS5,
    WIREGUARD
}

enum class TunnelConnectionState {
    DIRECT,
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    FAILED
}

enum class RoomMode {
    COMMANDER,
    PARALLEL,
    RELAY
}

enum class TaskStepStatus {
    QUEUED,
    WORKING,
    RELAYING,
    DONE,
    LOCKED,
    ERROR
}

data class TunnelConfig(
    val protocol: ProxyProtocol = ProxyProtocol.DIRECT,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = "",
    val rawConfig: String = "",
    val fileName: String = "",
    val bypassList: String = "localhost,127.0.0.1"
) {
    val endpoint: String
        get() = if (host.isNotBlank() && port > 0) "$host:$port" else host

    val requiresTunnelBeforeOpen: Boolean
        get() = protocol != ProxyProtocol.DIRECT
}

data class IpInfo(
    val ip: String = "",
    val country: String = "",
    val city: String = "",
    val latencyMs: Int = 0,
    val viaTunnel: Boolean = false,
    val error: String = ""
) {
    val display: String
        get() = when {
            ip.isNotBlank() && country.isNotBlank() -> "$ip • $country${if (latencyMs > 0) " (${latencyMs}ms)" else ""}"
            ip.isNotBlank() -> "$ip${if (latencyMs > 0) " (${latencyMs}ms)" else ""}"
            error.isNotBlank() -> error
            else -> "—"
        }
}

data class WorkspaceProfile(
    val id: String,
    val name: String,
    val role: String = "Agent",
    val url: String = "https://muse.ai",
    val colorHex: Long = 0xFFD4AF37,
    val quotaPercent: Int = 100,
    val quotaNote: String = "",
    val desktopMode: Boolean = false,
    val pinned: Boolean = false,
    val inCommandRoom: Boolean = true,
    val tunnelConfig: TunnelConfig = TunnelConfig(),
    val lastActiveMs: Long = System.currentTimeMillis()
) {
    val profileKey: String
        get() = "pyspace_${id.replace(Regex("[^a-zA-Z0-9_-]"), "_")}"

    val isTunnelRequired: Boolean
        get() = tunnelConfig.requiresTunnelBeforeOpen

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("role", role)
        put("url", url)
        put("colorHex", colorHex)
        put("quotaPercent", quotaPercent)
        put("quotaNote", quotaNote)
        put("desktopMode", desktopMode)
        put("pinned", pinned)
        put("inCommandRoom", inCommandRoom)
        put("lastActiveMs", lastActiveMs)
        put("tunnel", JSONObject().apply {
            put("protocol", tunnelConfig.protocol.name)
            put("host", tunnelConfig.host)
            put("port", tunnelConfig.port)
            put("username", tunnelConfig.username)
            put("password", tunnelConfig.password)
            put("rawConfig", tunnelConfig.rawConfig)
            put("fileName", tunnelConfig.fileName)
            put("bypassList", tunnelConfig.bypassList)
        })
    }

    companion object {
        fun fromJson(o: JSONObject): WorkspaceProfile {
            val t = o.optJSONObject("tunnel")
            val proto = runCatching {
                ProxyProtocol.valueOf(t?.optString("protocol", "DIRECT") ?: "DIRECT")
            }.getOrDefault(ProxyProtocol.DIRECT)
            return WorkspaceProfile(
                id = o.getString("id"),
                name = o.optString("name", "Workspace"),
                role = o.optString("role", "Agent"),
                url = o.optString("url", "https://muse.ai"),
                colorHex = o.optLong("colorHex", 0xFFD4AF37),
                quotaPercent = o.optInt("quotaPercent", 100).coerceIn(0, 100),
                quotaNote = o.optString("quotaNote", ""),
                desktopMode = o.optBoolean("desktopMode", false),
                pinned = o.optBoolean("pinned", false),
                inCommandRoom = o.optBoolean("inCommandRoom", true),
                lastActiveMs = o.optLong("lastActiveMs", System.currentTimeMillis()),
                tunnelConfig = TunnelConfig(
                    protocol = proto,
                    host = t?.optString("host", "") ?: "",
                    port = t?.optInt("port", 0) ?: 0,
                    username = t?.optString("username", "") ?: "",
                    password = t?.optString("password", "") ?: "",
                    rawConfig = t?.optString("rawConfig", "") ?: "",
                    fileName = t?.optString("fileName", "") ?: "",
                    bypassList = t?.optString("bypassList", "localhost,127.0.0.1") ?: "localhost,127.0.0.1"
                )
            )
        }
    }
}

data class SelectorConfig(
    val inputSelector: String = "textarea, [contenteditable='true']",
    val sendButtonSelector: String = "button[type='submit'], button[aria-label*='Send' i], button[aria-label*='Kirim' i]",
    val responseSelector: String = "[data-message-author-role='assistant'], .assistant-message, main p",
    val busySelector: String = "button[aria-label*='Stop' i], [aria-busy='true'], .animate-spin"
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("inputSelector", inputSelector)
        put("sendButtonSelector", sendButtonSelector)
        put("responseSelector", responseSelector)
        put("busySelector", busySelector)
    }

    companion object {
        fun fromJson(o: JSONObject): SelectorConfig = SelectorConfig(
            inputSelector = o.optString("inputSelector", "textarea, [contenteditable='true']"),
            sendButtonSelector = o.optString("sendButtonSelector", "button[type='submit'], button[aria-label*='Send' i]"),
            responseSelector = o.optString("responseSelector", "[data-message-author-role='assistant'], .assistant-message, main p"),
            busySelector = o.optString("busySelector", "button[aria-label*='Stop' i], [aria-busy='true']")
        )
    }
}

data class AppSettings(
    val language: String = "id", // "id" or "en"
    val cloudflareWorkerUrl: String = "",
    val cloudflareApiToken: String = "",
    val autoSwitchTunnelOnOpen: Boolean = true,
    val selectors: SelectorConfig = SelectorConfig()
)

data class RoomTaskStep(
    val profileId: String,
    val profileName: String,
    val role: String,
    val status: TaskStepStatus = TaskStepStatus.QUEUED,
    val output: String = "",
    val detail: String = ""
)

data class RoomRunRecord(
    val id: String,
    val brief: String,
    val mode: RoomMode,
    val steps: List<RoomTaskStep>,
    val finalSynthesis: String = "",
    val completed: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

object SampleDefaults {
    fun defaultWorkspaces(): List<WorkspaceProfile> = listOf(
        WorkspaceProfile(
            id = "muse_alpha",
            name = "Muse Alpha",
            role = "Research",
            url = "https://muse.ai",
            colorHex = 0xFFF2D06B,
            quotaPercent = 85,
            quotaNote = "Primary account",
            pinned = true,
            inCommandRoom = true
        ),
        WorkspaceProfile(
            id = "muse_beta",
            name = "Muse Beta",
            role = "Builder",
            url = "https://muse.ai",
            colorHex = 0xFF34D399,
            quotaPercent = 60,
            quotaNote = "Secondary account",
            inCommandRoom = true
        ),
        WorkspaceProfile(
            id = "muse_gamma",
            name = "Muse Gamma",
            role = "Reviewer",
            url = "https://muse.ai",
            colorHex = 0xFF60A5FA,
            quotaPercent = 100,
            quotaNote = "Backup & QA",
            inCommandRoom = true
        )
    )

    fun listToJsonString(items: List<WorkspaceProfile>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        return arr.toString()
    }

    fun listFromJsonString(json: String): List<WorkspaceProfile> {
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    add(WorkspaceProfile.fromJson(arr.getJSONObject(i)))
                }
            }
        }.getOrDefault(emptyList())
    }
}
