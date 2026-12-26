package com.pyspace.app.data

import android.content.Context
import org.json.JSONObject

class PySpaceRepository(context: Context) {
    private val prefs = context.getSharedPreferences("py_space_store", Context.MODE_PRIVATE)

    fun loadWorkspaces(): List<WorkspaceProfile> {
        val raw = prefs.getString(KEY_WORKSPACES, null) ?: return SampleDefaults.defaultWorkspaces().also {
            saveWorkspaces(it)
        }
        val parsed = SampleDefaults.listFromJsonString(raw)
        return parsed.ifEmpty { SampleDefaults.defaultWorkspaces() }
    }

    fun saveWorkspaces(items: List<WorkspaceProfile>) {
        prefs.edit().putString(KEY_WORKSPACES, SampleDefaults.listToJsonString(items)).apply()
    }

    fun loadSettings(): AppSettings {
        val rawSel = prefs.getString(KEY_SELECTORS, null)
        val sel = rawSel?.let {
            runCatching { SelectorConfig.fromJson(JSONObject(it)) }.getOrNull()
        } ?: SelectorConfig()

        return AppSettings(
            language = prefs.getString(KEY_LANG, "id") ?: "id",
            cloudflareWorkerUrl = prefs.getString(KEY_CF_URL, "") ?: "",
            cloudflareApiToken = prefs.getString(KEY_CF_TOKEN, "") ?: "",
            autoSwitchTunnelOnOpen = prefs.getBoolean(KEY_AUTO_TUNNEL, true),
            selectors = sel
        )
    }

    fun saveSettings(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_LANG, settings.language)
            .putString(KEY_CF_URL, settings.cloudflareWorkerUrl)
            .putString(KEY_CF_TOKEN, settings.cloudflareApiToken)
            .putBoolean(KEY_AUTO_TUNNEL, settings.autoSwitchTunnelOnOpen)
            .putString(KEY_SELECTORS, settings.selectors.toJson().toString())
            .apply()
    }

    companion object {
        private const val KEY_WORKSPACES = "workspaces_json"
        private const val KEY_LANG = "app_language"
        private const val KEY_CF_URL = "cloudflare_worker_url"
        private const val KEY_CF_TOKEN = "cloudflare_api_token"
        private const val KEY_AUTO_TUNNEL = "auto_switch_tunnel"
        private const val KEY_SELECTORS = "command_room_selectors"
    }
}
