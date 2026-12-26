package com.pyspace.app.webview

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.http.SslError
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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

data class WebLoadError(
    val title: String,
    val detail: String,
    val url: String
)

class IsolatedWebViewManager(private val appContext: Context) {

    val isMultiProfileSupported: Boolean
        get() = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        }.getOrDefault(false)

    private val profileStore: ProfileStore?
        get() = if (isMultiProfileSupported) {
            runCatching { ProfileStore.getInstance() }.getOrNull()
        } else null

    private fun getOrCreateProfile(profile: WorkspaceProfile): Profile? {
        return runCatching { profileStore?.getOrCreateProfile(profile.profileKey) }.getOrNull()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(webView: WebView, profile: WorkspaceProfile) {
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        webView.setBackgroundColor(Color.parseColor("#09090C"))

        if (isMultiProfileSupported) {
            runCatching {
                WebViewCompat.setProfile(webView, profile.profileKey)
            }
        }
        val cookieManager = getCookieManagerFor(profile)
        runCatching {
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, true)
        }

        webView.settings.apply {
            javaScriptEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            loadsImagesAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            setSupportMultipleWindows(false)
            if (profile.desktopMode) {
                userAgentString = DESKTOP_UA
            }
        }
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "https://muse.ai"
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun getCookieManagerFor(profile: WorkspaceProfile): CookieManager {
        return getOrCreateProfile(profile)?.cookieManager ?: CookieManager.getInstance()
    }

    fun readCookiesFor(profile: WorkspaceProfile): String {
        val cm = getCookieManagerFor(profile)
        return cm.getCookie(normalizeUrl(profile.url)).orEmpty()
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
        onPageFinished: (String) -> Unit = {},
        onProgressChanged: (Int) -> Unit = {},
        onError: (WebLoadError) -> Unit = {},
        onRenderProcessGone: () -> Unit = {}
    ) {
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onProgressChanged(newProgress.coerceIn(0, 100))
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val targetUrl = view?.hitTestResult?.extra
                if (!targetUrl.isNullOrBlank() && (targetUrl.startsWith("http://") || targetUrl.startsWith("https://"))) {
                    view.loadUrl(targetUrl)
                    return true
                }
                return false
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                return !(url.startsWith("http://") || url.startsWith("https://") || url == "about:blank")
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                onPageStarted(url.orEmpty())
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                onPageFinished(url.orEmpty())
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    val url = request.url?.toString().orEmpty()
                    val code = error?.errorCode ?: -1
                    val desc = error?.description?.toString().orEmpty().ifBlank { "Connection failed" }
                    onError(WebLoadError(title = "Page Load Failed ($code)", detail = desc, url = url))
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                if (request?.isForMainFrame == true) {
                    val status = errorResponse?.statusCode ?: 0
                    if (status >= 400) {
                        val url = request.url?.toString().orEmpty()
                        val reason = errorResponse?.reasonPhrase.orEmpty().ifBlank { "HTTP error" }
                        onError(WebLoadError(title = "HTTP $status", detail = reason, url = url))
                    }
                }
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                // Fail-closed: never silently ignore broken TLS certificates
                handler?.cancel()
                val url = error?.url.orEmpty()
                onError(
                    WebLoadError(
                        title = "SSL Certificate Error",
                        detail = "TLS error (${error?.primaryError ?: -1}). Connection blocked for safety.",
                        url = url
                    )
                )
            }

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                onRenderProcessGone()
                return true
            }
        }
    }

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
