package com.pyspace.app.webview

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pyspace.app.data.SelectorConfig
import com.pyspace.app.data.WorkspaceProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.resume

class IsolatedWebViewManager(private val appContext: Context) {

    val isMultiProfileSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    private val profileStore: ProfileStore?
        get() = if (isMultiProfileSupported) ProfileStore.getInstance() else null

    private fun getOrCreateProfile(profile: WorkspaceProfile): Profile? {
        return profileStore?.getOrCreateProfile(profile.profileKey)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(webView: WebView, profile: WorkspaceProfile) {
        if (isMultiProfileSupported) {
            runCatching {
                WebViewCompat.setProfile(webView, profile.profileKey)
            }
        }
        val cookieManager = getCookieManagerFor(profile)
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportMultipleWindows(false)
            if (profile.desktopMode) {
                userAgentString = DESKTOP_UA
            }
        }
    }

    fun getCookieManagerFor(profile: WorkspaceProfile): CookieManager {
        return getOrCreateProfile(profile)?.cookieManager ?: CookieManager.getInstance()
    }

    fun readCookiesFor(profile: WorkspaceProfile): String {
        val cm = getCookieManagerFor(profile)
        return cm.getCookie(profile.url).orEmpty()
    }

    fun clearSessionFor(profile: WorkspaceProfile, onComplete: () -> Unit = {}) {
        val p = getOrCreateProfile(profile)
        if (p != null) {
            p.cookieManager.removeAllCookies {
                p.cookieManager.flush()
                p.webStorage.deleteAllData()
                onComplete()
            }
        } else {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies {
                cm.flush()
                onComplete()
            }
        }
    }

    /**
     * Injects a prompt into an isolated WebView using editable DOM selectors
     * and returns the latest assistant response text once idle.
     */
    suspend fun executePromptInWebView(
        webView: WebView,
        promptText: String,
        selectors: SelectorConfig
    ): String = withContext(Dispatchers.Main) {
        val safePrompt = JSONObject.quote(promptText)
        val safeInputSel = JSONObject.quote(selectors.inputSelector)
        val safeBtnSel = JSONObject.quote(selectors.sendButtonSelector)

        val injectScript = """
            (function() {
              try {
                const inputSel = $safeInputSel;
                const btnSel = $safeBtnSel;
                const text = $safePrompt;
                const el = document.querySelector(inputSel);
                if (!el) return JSON.stringify({ ok: false, error: 'Input box not found' });
                el.focus();
                if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
                  const setter = Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype, 'value')?.set
                    || Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')?.set;
                  if (setter) setter.call(el, text); else el.value = text;
                  el.dispatchEvent(new Event('input', { bubbles: true }));
                  el.dispatchEvent(new Event('change', { bubbles: true }));
                } else {
                  el.textContent = text;
                  el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text }));
                }
                setTimeout(() => {
                  const btn = document.querySelector(btnSel);
                  if (btn && !btn.disabled) btn.click();
                  else el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', bubbles: true }));
                }, 180);
                return JSON.stringify({ ok: true });
              } catch (e) {
                return JSON.stringify({ ok: false, error: String(e) });
              }
            })();
        """.trimIndent()

        val result = evalJs(webView, injectScript)
        if (result.contains("\"ok\":false")) {
            return@withContext "Selector mismatch: $result"
        }
        "Dispatched to ${webView.title ?: "workspace"}"
    }

    suspend fun readLatestResponse(webView: WebView, selectors: SelectorConfig): String = withContext(Dispatchers.Main) {
        val safeRespSel = JSONObject.quote(selectors.responseSelector)
        val safeBusySel = JSONObject.quote(selectors.busySelector)
        val script = """
            (function() {
              const busy = !!document.querySelector($safeBusySel);
              const nodes = document.querySelectorAll($safeRespSel);
              const last = nodes.length > 0 ? (nodes[nodes.length - 1].innerText || '') : '';
              return JSON.stringify({ busy, text: last.trim().slice(0, 2000) });
            })();
        """.trimIndent()
        evalJs(webView, script)
    }

    private suspend fun evalJs(webView: WebView, js: String): String = suspendCancellableCoroutine { cont ->
        webView.evaluateJavascript(js) { value ->
            if (cont.isActive) cont.resume(value ?: "")
        }
    }

    fun attachSafeClient(
        webView: WebView,
        onPageStarted: (String) -> Unit = {},
        onPageFinished: (String) -> Unit = {}
    ) {
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                onPageStarted(url.orEmpty())
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                onPageFinished(url.orEmpty())
            }
        }
    }

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
