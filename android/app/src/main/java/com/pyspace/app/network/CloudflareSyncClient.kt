package com.pyspace.app.network

import com.pyspace.app.data.AppSettings
import com.pyspace.app.data.BackupManager
import com.pyspace.app.data.BackupPayload
import com.pyspace.app.data.SelectorConfig
import com.pyspace.app.data.WorkspaceProfile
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
        settings: AppSettings,
        passphrase: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = workerUrl.trim().trimEnd('/')
            if (cleanUrl.isBlank()) throw IllegalArgumentException("Cloudflare Worker URL empty")
            val payload = BackupManager.exportBackup(workspaces, settings, passphrase)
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
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) {
                    val errText = conn.errorStream?.bufferedReader()?.use { it.readText() }?.take(120).orEmpty()
                    throw IllegalStateException("HTTP ${conn.responseCode}${if (errText.isNotBlank()) ": $errText" else ""}")
                }
                val modeLabel = if (passphrase.trim().isNotEmpty()) "AES-256" else "metadata"
                "Backup synced (${workspaces.size} workspaces, $modeLabel)"
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun pullBackup(
        workerUrl: String,
        bearerToken: String,
        passphrase: String = ""
    ): Result<BackupPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = workerUrl.trim().trimEnd('/')
            if (cleanUrl.isBlank()) throw IllegalArgumentException("Cloudflare Worker URL empty")
            val conn = (URL("$cleanUrl/api/vault").openConnection() as HttpURLConnection).apply {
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
                    val errText = conn.errorStream?.bufferedReader()?.use { it.readText() }?.take(120).orEmpty()
                    throw IllegalStateException("HTTP ${conn.responseCode}${if (errText.isNotBlank()) ": $errText" else ""}")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                BackupManager.importBackup(body, passphrase).getOrThrow()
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
