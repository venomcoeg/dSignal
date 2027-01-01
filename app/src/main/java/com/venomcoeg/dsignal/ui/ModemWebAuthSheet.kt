package com.venomcoeg.dsignal.ui

import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.venomcoeg.dsignal.data.ModemSignalFetcher
import com.venomcoeg.dsignal.data.ModemWebIngestResult
import com.venomcoeg.dsignal.ui.theme.AccentCyan
import com.venomcoeg.dsignal.ui.theme.BadRed
import com.venomcoeg.dsignal.ui.theme.BorderDark
import com.venomcoeg.dsignal.ui.theme.CardDark
import com.venomcoeg.dsignal.ui.theme.OnAccentDark
import com.venomcoeg.dsignal.ui.theme.SignalGreen
import com.venomcoeg.dsignal.ui.theme.TextPrimary
import com.venomcoeg.dsignal.ui.theme.TextSecondary
import com.venomcoeg.dsignal.ui.theme.TrackDark
import com.venomcoeg.dsignal.ui.theme.WarnAmber
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Integrated mini-browser fallback for Tab 1 (Modem).
 *
 * When the native [com.venomcoeg.dsignal.data.ModemSignalFetcher] HTTP path fails
 * on the ZTE MC8501 (307/303 redirects, the LD/SHA-256 challenge, ...), this sheet
 * opens `http://<ip>/index.html` in a real Chromium [WebView] so the user can log
 * in exactly like in Chrome. After the page settles (or when the action button is
 * pressed) it:
 *  1. copies [CookieManager] cookies for the http/https origins into the fetcher,
 *  2. runs [READ_SIGNAL_JS] which reads `document.body.innerText` and performs a
 *     same-origin `goform_get_cmd_process` `fetch()` (carrying every browser
 *     cookie/header/session automatically),
 *  3. hands the raw payloads to the fetcher parser and closes on success.
 *
 * Self-signed SSL warnings are bypassed only for private LAN hosts so the
 * http -> https redirect keeps working like a desktop Chrome click-through.
 */
@Composable
fun ModemWebAuthSheet(
    initialIp: String,
    onDismiss: () -> Unit,
    onSyncCookies: (String?) -> Unit,
    onIngest: (
        ip: String,
        cookieHeader: String?,
        signalJson: String?,
        pageText: String?,
    ) -> ModemWebIngestResult,
) {
    val host = remember(initialIp) {
        ModemSignalFetcher.normalizeHost(initialIp) ?: DEFAULT_WEB_HOST
    }
    // Load the ZTE login page directly (#login fragment) so the password field
    // and signal strength are visible without an extra redirect.
    val targetUrl = remember(host) { "http://$host/index.html#login" }

    // Plain array ref: the WebView is created once by the AndroidView factory and
    // must not trigger snapshot-state writes during view construction.
    val webViewRef = remember { arrayOfNulls<WebView>(1) }
    val busy = remember { AtomicBoolean(false) }
    val closeOnSuccess = remember { AtomicBoolean(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var statusText by remember { mutableStateOf("Memuat halaman modem…") }
    var statusTone by remember { mutableStateOf(WebStatusTone.LOADING) }
    var progress by remember { mutableIntStateOf(0) }

    // Keep the one-shot WebView callbacks pointed at the latest parent lambdas.
    val syncCookiesRef = remember { mutableStateOf(onSyncCookies) }
    val ingestRef = remember { mutableStateOf(onIngest) }
    val dismissRef = remember { mutableStateOf(onDismiss) }
    SideEffect {
        syncCookiesRef.value = onSyncCookies
        ingestRef.value = onIngest
        dismissRef.value = onDismiss
    }

    val timeoutRunnable = remember {
        Runnable {
            if (busy.getAndSet(false)) {
                statusTone = WebStatusTone.ERROR
                statusText = "Halaman tidak mengembalikan data. Pastikan sudah login, lalu tekan " +
                    "\"Ambil Sinyal & Tutup\"."
            }
        }
    }

    val handleResult: (ModemWebIngestResult) -> Unit = remember {
        { result ->
            mainHandler.post {
                busy.set(false)
                mainHandler.removeCallbacks(timeoutRunnable)
                statusText = result.message
                statusTone = if (result.success) WebStatusTone.OK else WebStatusTone.ERROR
                if (result.success && closeOnSuccess.get()) {
                    mainHandler.postDelayed({ dismissRef.value.invoke() }, SUCCESS_CLOSE_DELAY_MS)
                }
            }
        }
    }

    val capture: (Boolean) -> Unit = remember(host) {
        { shouldClose ->
            val webView = webViewRef[0]
            if (webView == null) {
                statusTone = WebStatusTone.ERROR
                statusText = "WebView belum siap, coba lagi."
            } else if (busy.compareAndSet(false, true)) {
                closeOnSuccess.set(shouldClose)
                statusTone = WebStatusTone.LOADING
                statusText = "Mengambil cookie sesi & data BTS…"

                // Step 1: copy the WebView cookie jar into the native fetcher.
                CookieManager.getInstance().flush()
                runCatching { syncCookiesRef.value.invoke(collectCookieHeader(host)) }

                // Step 2: read innerText + run the authenticated goform fetch.
                mainHandler.removeCallbacks(timeoutRunnable)
                mainHandler.postDelayed(timeoutRunnable, CAPTURE_TIMEOUT_MS)
                val dispatched = runCatching {
                    webView.evaluateJavascript(READ_SIGNAL_JS, null)
                }.isSuccess
                if (!dispatched) {
                    busy.set(false)
                    mainHandler.removeCallbacks(timeoutRunnable)
                    statusTone = WebStatusTone.ERROR
                    statusText = "Gagal menjalankan skrip baca halaman."
                }
            }
        }
    }

    val modemWebViewClient = remember(host) {
        object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                progress = 100
                statusTone = WebStatusTone.LOADING
                statusText = "Halaman dimuat — siap untuk ambil sinyal."
                // Jangan auto-read segera: tunggu user menekan "Ambil Sinyal & Tutup"
                // agar halaman login/dashboard benar-benar selesai dirender dan cookie sesi tersimpan.
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?,
            ) {
                val suspect = error?.url ?: view?.url
                val hostOnly = suspect?.let { raw ->
                    runCatching { Uri.parse(raw).host }.getOrNull()
                        ?: raw.substringAfter("://", raw)
                            .substringBefore('/')
                            .substringBefore(':')
                }
                // Chrome-style click-through, but only for private LAN gateways.
                if (isLocalLanHost(hostOnly)) {
                    handler?.proceed()
                } else {
                    handler?.cancel()
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                val url = request?.url?.toString() ?: view?.url ?: "(unknown)"
                val desc = error?.description?.toString() ?: "(no description)"
                Log.d("DSIGNAL_WEB", "onReceivedError url=$url desc=$desc")
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                response: WebResourceResponse?,
            ) {
                val url = request?.url?.toString() ?: view?.url ?: "(unknown)"
                val code = response?.statusCode ?: -1
                val mime = response?.mimeType ?: "(no mime)"
                Log.d("DSIGNAL_WEB", "onReceivedHttpError url=$url code=$code mime=$mime")
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString() ?: view?.url ?: ""
                val hostOnly = runCatching { Uri.parse(url).host }.getOrNull()
                    ?: url.substringAfter("://", url).substringBefore('/').substringBefore(':')
                // Izinkan redirect 307/302 ke dalam LAN host agar sesi login ZTE tetap aliran.
                if (isLocalLanHost(hostOnly)) {
                    return false
                }
                Log.d("DSIGNAL_WEB", "shouldOverrideUrlLoading blocked url=$url host=$hostOnly")
                return true
            }
        }
    }

    val bridge = remember(host) {
        ModemWebBridge(
            host = host,
            ingest = { ip, cookie, json, text -> ingestRef.value(ip, cookie, json, text) },
            onResult = handleResult,
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacks(timeoutRunnable)
            mainHandler.removeCallbacksAndMessages(null)
            webViewRef[0]?.let { webView ->
                runCatching {
                    webView.stopLoading()
                    webView.removeJavascriptInterface(JS_BRIDGE_NAME)
                    (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                    webView.loadUrl("about:blank")
                    webView.destroy()
                }
            }
            webViewRef[0] = null
        }
    }

    Dialog(
        onDismissRequest = { dismissRef.value.invoke() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler {
            val webView = webViewRef[0]
            if (webView != null && webView.canGoBack()) {
                webView.goBack()
            } else {
                dismissRef.value.invoke()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(CardDark)
                .border(1.dp, AccentCyan.copy(alpha = 0.45f), RoundedCornerShape(20.dp)),
        ) {
            // ------------------------------------------------- thin top bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MINI-BROWSER MODEM",
                            color = AccentCyan.copy(alpha = 0.75f),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = targetUrl,
                            color = TextPrimary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    WebStatusDot(tone = statusTone)
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = { dismissRef.value.invoke() },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Tutup browser",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = when (statusTone) {
                            WebStatusTone.OK -> SignalGreen
                            WebStatusTone.ERROR -> BadRed
                            WebStatusTone.LOADING -> TextSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = {
                            CookieManager.getInstance().flush()
                            webViewRef[0]?.reload()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Muat ulang halaman",
                            tint = AccentCyan,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Button(
                        onClick = { capture(true) },
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(40.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan,
                            contentColor = OnAccentDark,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SignalCellularAlt,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Ambil Sinyal & Tutup",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            HorizontalDivider(color = BorderDark)

            // ------------------------------------------------- web surface
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.White),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            setBackgroundColor(android.graphics.Color.WHITE)
                            // Hardware layer untuk render yang lebih stabil pada CPE lama.
                            setLayerType(View.LAYER_TYPE_HARDWARE, null)
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                builtInZoomControls = true
                                displayZoomControls = false
                                cacheMode = WebSettings.LOAD_DEFAULT
                                // Local CPE pages sometimes mix http assets on https.
                                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                // Hapus "; wv" dari UA agar halaman modem tidak mengira browser tidak didukung.
                                userAgentString = "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                                javaScriptCanOpenWindowsAutomatically = true
                                mediaPlaybackRequiresUserGesture = false
                            }
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = modemWebViewClient
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                                override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                                    Log.d(
                                        "DSIGNAL_WEB",
                                        "JS ${consoleMessage.message()} (line ${consoleMessage.lineNumber()}, source ${consoleMessage.sourceId()})"
                                    )
                                    return true
                                }
                            }
                            addJavascriptInterface(bridge, JS_BRIDGE_NAME)
                            webViewRef[0] = this
                            loadUrl(targetUrl)
                        }
                    },
                )

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.TopCenter),
                        color = AccentCyan,
                        trackColor = TrackDark,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ internals

private enum class WebStatusTone { LOADING, OK, ERROR }

@Composable
private fun WebStatusDot(tone: WebStatusTone) {
    val color = when (tone) {
        WebStatusTone.OK -> SignalGreen
        WebStatusTone.ERROR -> BadRed
        WebStatusTone.LOADING -> WarnAmber
    }
    Box(
        modifier = Modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(color),
    )
}

/**
 * JS bridge target. [onSignal] is invoked on a WebView binder thread; the fetcher
 * is thread-safe and the result is posted back to the main thread by the caller.
 */
private class ModemWebBridge(
    private val host: String,
    private val ingest: (
        ip: String,
        cookieHeader: String?,
        signalJson: String?,
        pageText: String?,
    ) -> ModemWebIngestResult,
    private val onResult: (ModemWebIngestResult) -> Unit,
) {
    @JavascriptInterface
    fun onSignal(signalJson: String?, bodyText: String?) {
        val cookieHeader = collectCookieHeader(host)
        val result = try {
            ingest(host, cookieHeader, signalJson, bodyText)
        } catch (t: Throwable) {
            ModemWebIngestResult(
                success = false,
                loggedIn = false,
                fieldCount = 0,
                message = "Gagal memproses data browser: ${t.message ?: "kesalahan"}",
            )
        }
        onResult(result)
    }
}

/**
 * Merges the http and https CookieManager headers for [host] into one
 * `name=value; ...` string (the ZTE flow may bounce between schemes).
 */
private fun collectCookieHeader(host: String): String? {
    val manager = CookieManager.getInstance()
    val http = runCatching { manager.getCookie("http://$host") }.getOrNull()
    val https = runCatching { manager.getCookie("https://$host") }.getOrNull()
    val merged = LinkedHashMap<String, String>()
    listOf(http, https).forEach { header ->
        header?.split(';')?.forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (key.isNotEmpty()) merged[key] = value
            }
        }
    }
    return merged.entries
        .joinToString("; ") { "${it.key}=${it.value}" }
        .ifBlank { null }
}

/** True for loopback and RFC1918 LAN hosts (plus IPv6 ULA / link-local). */
private fun isLocalLanHost(host: String?): Boolean {
    val h = host?.lowercase()?.trim()?.substringBefore('%') ?: return false
    if (h == "localhost" || h == "127.0.0.1" || h == "::1") return true
    if (h.startsWith("192.168.")) return true
    if (h.startsWith("10.")) return true
    if (h.startsWith("172.")) {
        val secondOctet = h.removePrefix("172.").substringBefore('.').toIntOrNull()
        if (secondOctet != null && secondOctet in 16..31) return true
    }
    if (h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe80")) return true
    return false
}

private const val DEFAULT_WEB_HOST = "192.168.0.1"
private const val JS_BRIDGE_NAME = "DSignalWebBridge"
private const val CAPTURE_TIMEOUT_MS = 12_000L
private const val SUCCESS_CLOSE_DELAY_MS = 700L

/**
 * Reads the rendered page text and calls the ZTE command endpoint from inside the
 * page origin, so the browser attaches the full session (cookies + headers).
 * The result is delivered to [JS_BRIDGE_NAME].onSignal(json, innerText).
 */
private val READ_SIGNAL_JS = """
(function () {
  var CMD = 'signalbar,network_type,network_provider,rssi,rsrp,rsrq,sinr,lte_rsrp,' +
            'cell_id,lte_cell_id,lte_pci,enodeb_id,lte_band,earfcn,tac';

  function send(signalText, pageText) {
    try {
      window.$JS_BRIDGE_NAME.onSignal(
        String(signalText == null ? '' : signalText),
        String(pageText == null ? '' : pageText)
      );
    } catch (e) {}
  }

  function readBodyText() {
    try {
      return (document.body && document.body.innerText) ? document.body.innerText : '';
    } catch (e) {
      return '';
    }
  }

  try {
    var url = '/goform/goform_get_cmd_process?isTest=false&cmd=' + CMD + '&multi_data=1';

    if (window.fetch) {
      fetch(url, {
        credentials: 'include',
        cache: 'no-store',
        headers: { 'X-Requested-With': 'XMLHttpRequest' }
      })
        .then(function (r) { return r.text(); })
        .then(function (t) { send(t, readBodyText()); })
        .catch(function () { send('', readBodyText()); });
    } else {
      var xhr = new XMLHttpRequest();
      xhr.open('GET', url, true);
      xhr.withCredentials = true;
      xhr.setRequestHeader('X-Requested-With', 'XMLHttpRequest');
      xhr.onreadystatechange = function () {
        if (xhr.readyState === 4) { send(xhr.responseText || '', readBodyText()); }
      };
      xhr.onerror = function () { send('', readBodyText()); };
      xhr.send();
    }
  } catch (e) {
    send('', readBodyText());
  }
})();
""".trimIndent()
