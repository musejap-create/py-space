package com.pyspace.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class RestoreMode {
    MERGE,
    REPLACE
}

data class BackupPayload(
    val createdAtMs: Long,
    val workspaces: List<WorkspaceProfile>,
    val selectors: SelectorConfig?,
    val language: String?,
    val autoSwitchTunnelOnOpen: Boolean?,
    val cloudflareWorkerUrl: String?,
    val cloudflareApiToken: String?,
    val wasEncrypted: Boolean,
    val secretsIncluded: Boolean
)

class PassphraseRequiredException : IllegalArgumentException("Passphrase required")
class InvalidPassphraseException : IllegalArgumentException("Wrong passphrase or corrupted backup")

object BackupManager {
    private const val FORMAT_ID = "PYSPACE_BACKUP"
    private const val FORMAT_VERSION = 1
    private const val KDF_ALGO = "PBKDF2WithHmacSHA256"
    private const val KDF_ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    fun suggestedFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "py-space-backup-$stamp.pyspacebackup"
    }

    /**
     * Exports workspaces and settings into a portable JSON envelope.
     * - When [passphrase] is non-blank: encrypts the FULL payload (including proxy passwords,
     *   WireGuard raw configs, and Cloudflare token) with AES-256-GCM + PBKDF2-HMAC-SHA256.
     * - When [passphrase] is blank: exports an unencrypted metadata-only backup with
     *   proxy passwords, WireGuard raw configs, and Cloudflare token stripped for safety.
     */
    fun exportBackup(
        workspaces: List<WorkspaceProfile>,
        settings: AppSettings,
        passphrase: String
    ): String {
        val now = System.currentTimeMillis()
        val cleanPass = passphrase.trim()
        val includeSecrets = cleanPass.isNotEmpty()

        val workspaceList = if (includeSecrets) {
            workspaces
        } else {
            workspaces.map {
                it.copy(tunnelConfig = it.tunnelConfig.copy(password = "", rawConfig = ""))
            }
        }

        val inner = JSONObject().apply {
            put("createdAt", now)
            put("secretsIncluded", includeSecrets)
            put("workspaces", workspacesToJsonArray(workspaceList))
            put("selectors", settings.selectors.toJson())
            put("settings", JSONObject().apply {
                put("language", settings.language)
                put("autoSwitchTunnelOnOpen", settings.autoSwitchTunnelOnOpen)
                put("cloudflareWorkerUrl", settings.cloudflareWorkerUrl)
                if (includeSecrets) {
                    put("cloudflareApiToken", settings.cloudflareApiToken)
                }
            })
        }

        return if (includeSecrets) {
            val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
            val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
            val key = deriveKey(cleanPass, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            val ciphertext = cipher.doFinal(inner.toString().toByteArray(Charsets.UTF_8))
            val enc = Base64.getEncoder()

            JSONObject().apply {
                put("format", FORMAT_ID)
                put("version", FORMAT_VERSION)
                put("encrypted", true)
                put("kdf", KDF_ALGO)
                put("iterations", KDF_ITERATIONS)
                put("salt", enc.encodeToString(salt))
                put("iv", enc.encodeToString(iv))
                put("ciphertext", enc.encodeToString(ciphertext))
                put("createdAt", now)
                put("workspaceCount", workspaces.size)
            }.toString(2)
        } else {
            inner.apply {
                put("format", FORMAT_ID)
                put("version", FORMAT_VERSION)
                put("encrypted", false)
                put("workspaceCount", workspaces.size)
            }.toString(2)
        }
    }

    /**
     * Parses and (if needed) decrypts a backup JSON string.
     * Also supports legacy Cloudflare vault backups where `workspaces` is a JSON-encoded string.
     */
    fun importBackup(rawJson: String, passphrase: String): Result<BackupPayload> = runCatching {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Empty backup file")
        val root = JSONObject(trimmed)

        val isEncrypted = root.optBoolean("encrypted", false)
        val payloadObj: JSONObject
        if (isEncrypted) {
            val cleanPass = passphrase.trim()
            if (cleanPass.isEmpty()) throw PassphraseRequiredException()
            val dec = Base64.getDecoder()
            val iterations = root.optInt("iterations", KDF_ITERATIONS).coerceIn(10_000, 1_000_000)
            val salt = dec.decode(root.getString("salt"))
            val iv = dec.decode(root.getString("iv"))
            val ciphertext = dec.decode(root.getString("ciphertext"))
            val key = deriveKey(cleanPass, salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            val plainBytes = try {
                cipher.doFinal(ciphertext)
            } catch (_: AEADBadTagException) {
                throw InvalidPassphraseException()
            }
            payloadObj = JSONObject(String(plainBytes, Charsets.UTF_8))
        } else {
            payloadObj = root
        }

        val parsedWorkspaces = parseWorkspacesField(payloadObj)
        if (parsedWorkspaces.isEmpty() && !payloadObj.has("workspaces")) {
            throw IllegalArgumentException("Invalid backup format (missing workspaces)")
        }

        val selectors = payloadObj.optJSONObject("selectors")?.let {
            runCatching { SelectorConfig.fromJson(it) }.getOrNull()
        }
        val settingsObj = payloadObj.optJSONObject("settings")

        BackupPayload(
            createdAtMs = payloadObj.optLong("createdAt", root.optLong("updatedAt", System.currentTimeMillis())),
            workspaces = parsedWorkspaces,
            selectors = selectors,
            language = settingsObj?.optString("language")?.takeIf { it == "id" || it == "en" },
            autoSwitchTunnelOnOpen = if (settingsObj?.has("autoSwitchTunnelOnOpen") == true) {
                settingsObj.optBoolean("autoSwitchTunnelOnOpen")
            } else null,
            cloudflareWorkerUrl = settingsObj?.optString("cloudflareWorkerUrl")?.takeIf { it.isNotBlank() },
            cloudflareApiToken = settingsObj?.optString("cloudflareApiToken")?.takeIf { it.isNotBlank() },
            wasEncrypted = isEncrypted,
            secretsIncluded = payloadObj.optBoolean("secretsIncluded", isEncrypted)
        )
    }

    /**
     * Merges restored workspaces into [existing] or replaces them entirely.
     */
    fun applyWorkspaces(
        existing: List<WorkspaceProfile>,
        restored: List<WorkspaceProfile>,
        mode: RestoreMode
    ): List<WorkspaceProfile> {
        if (mode == RestoreMode.REPLACE) {
            return restored
        }
        val byId = LinkedHashMap<String, WorkspaceProfile>()
        existing.forEach { byId[it.id] = it }
        restored.forEach { byId[it.id] = it }
        return byId.values.toList()
    }

    private fun workspacesToJsonArray(items: List<WorkspaceProfile>): JSONArray {
        val arr = JSONArray()
        items.forEach { arr.put(it.toJson()) }
        return arr
    }

    private fun parseWorkspacesField(obj: JSONObject): List<WorkspaceProfile> {
        val asArray = obj.optJSONArray("workspaces")
        if (asArray != null) {
            return buildList {
                for (i in 0 until asArray.length()) {
                    runCatching { WorkspaceProfile.fromJson(asArray.getJSONObject(i)) }
                        .onSuccess { add(it) }
                }
            }
        }
        // Compatibility with legacy Cloudflare vault format where workspaces is a JSON string
        val asString = obj.optString("workspaces", "")
        if (asString.isNotBlank()) {
            return SampleDefaults.listFromJsonString(asString)
        }
        return emptyList()
    }

    private fun deriveKey(
        passphrase: String,
        salt: ByteArray,
        iterations: Int = KDF_ITERATIONS
    ): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
        val factory = SecretKeyFactory.getInstance(KDF_ALGO)
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}
