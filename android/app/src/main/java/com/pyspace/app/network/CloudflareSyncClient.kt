package com.pyspace.app.network

import com.pyspace.app.data.SelectorConfig
import com.pyspace.app.data.WorkspaceProfile
import com.pyspace.app.data.SampleDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object CloudflareSyncClient {

    suspend fun pushBackup(
        workerUrl: String,
        bearerToken: String,
        workspaces: List<WorkspaceProfile>,
        selectors: SelectorConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = workerUrl.trim().trimEnd('/')
            if (cleanUrl.isBlank()) throw IllegalArgumentException("Cloudflare Worker URL empty")
            // Strip passwords/raw private keys before optional backup sync
            val safeJson = JSONObject().apply {
                put("updatedAt", System.currentTimeMillis())
                put("workspaceCount", workspaces.size)
                put("workspaces", SampleDefaults.listToJsonString(workspaces.map {
                    it.copy(tunnelConfig = it.tunnelConfig.copy(password = "", rawConfig = ""))
                }))
                put("selectors", selectors.toJson())
            }
            val conn = (URL("$cleanUrl/api/vault").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Content-Type", "application/json")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
            }
            try {
                conn.outputStream.use { it.write(safeJson.toString().toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("HTTP ${conn.responseCode}")
                }
                "Backup synced (${workspaces.size} workspaces)"
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun fetchSelectors(
        workerUrl: String,
        bearerToken: String
    ): Result<SelectorConfig> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = workerUrl.trim().trimEnd('/')
            if (cleanUrl.isBlank()) throw IllegalArgumentException("Cloudflare Worker URL empty")
            val conn = (URL("$cleanUrl/api/selectors").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/json")
                if (bearerToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $bearerToken")
                }
            }
            try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("HTTP ${conn.responseCode}")
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                SelectorConfig.fromJson(JSONObject(text))
            } finally {
                conn.disconnect()
            }
        }
    }
}
