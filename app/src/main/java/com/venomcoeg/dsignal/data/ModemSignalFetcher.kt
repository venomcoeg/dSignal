package com.venomcoeg.dsignal.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.util.Base64
import android.util.Log
import com.venomcoeg.dsignal.model.ModemBrand
import com.venomcoeg.dsignal.model.ModemConnStatus
import com.venomcoeg.dsignal.model.ModemLoginEvent
import com.venomcoeg.dsignal.model.ModemState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Local-LAN modem signal fetcher.
 *
 * Talks directly to a home / mobile broadband CPE over the Wi-Fi LAN (no root, no
 * internet dependency for the radio read):
 *  - ZTE CPE (MyRepublic Air / MC8501 / MC801A ...):
 *      * OpenWrt JSON-RPC ubus (`/ubus/?t=...`) — primary for MC8501.
 *      * `goform_get_cmd_process` JSON — legacy fallback.
 *      * optional local admin login (`goform_set_cmd_process` LOGIN) with cookie session,
 *        plus an `index.html` regex fallback for guest mode.
 *  - Huawei / Orbit: minimal brand detection through `/api/monitoring/status`.
 *  - Plain Wi-Fi gateway with no modem API: [ModemBrand.WIFI_ONLY].
 *
 * The class owns an IO [CoroutineScope] and a short polling loop. Every network call
 * has a ~2.5s timeout. The admin password is only kept in private SharedPreferences
 * and memory, is never logged, and is only ever sent to the local gateway IP.
 */
class ModemSignalFetcher(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fetchMutex = Mutex()

    // Concurrent because the integrated WebView JS bridge imports cookies from
    // binder threads while the IO poller reads the same jar.
    private val cookies = ConcurrentHashMap<String, String>()

    /** OpenWrt ubus session ID (from webtoken cookie / ubus login). Populated via
     * [importWebViewCookies] or [setUbusSessionId]. */
    private var ubusSessionId: String? = null

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<ModemState> = _state

    // ------------------------------------------------------------------ lifecycle

    private fun initialState(): ModemState {
        val savedIp = prefs.getString(KEY_IP, null)?.takeIf { it.isNotBlank() }
        return ModemState(
            gatewayIp = discoverGateway(),
            savedIp = savedIp,
            activeIp = savedIp,
            hasSavedPassword = prefs.getString(KEY_PASSWORD, null) != null,
        )
    }

    init {
        // Lightweight background refresh: known brands use a single endpoint, full
        // detection is only repeated while the brand is still unknown / Wi-Fi only.
        scope.launch {
            while (isActive) {
                try {
                    val current = _state.value
                    val ip = current.activeIp ?: current.savedIp ?: current.gatewayIp
                    if (!ip.isNullOrBlank() && fetchMutex.tryLock()) {
                        try {
                            when (current.brand) {
                                ModemBrand.ZTE -> {
                                    // Try OpenWrt ubus first for MC8501, fall back to goform.
                                    if (!queryUbus(ip)) {
                                        queryZte(ip)
                                    }
                                }
                                ModemBrand.HUAWEI -> queryHuawei(ip)
                                else -> fullDetect(ip, manual = false)
                            }
                        } finally {
                            fetchMutex.unlock()
                        }
                    }
                } catch (_: Throwable) {
                    // Background polling must never crash the app.
                }
                delay(AUTO_REFRESH_MS)
            }
        }
    }

    fun shutdown() {
        scope.cancel()
    }

    // ------------------------------------------------------------------ public API

    /** Manual "Deteksi" action: normalises the IP and runs full brand detection. */
    fun detectAndFetch(ipInput: String) {
        scope.launch {
            fetchMutex.withLock {
                val ip = normalizeIp(ipInput)
                _state.update {
                    it.copy(
                        isDetecting = true,
                        activeIp = ip,
                        message = null,
                        gatewayIp = it.gatewayIp ?: discoverGateway(),
                    )
                }
                try {
                    fullDetect(ip, manual = true)
                    val brand = _state.value.brand
                    if (brand != ModemBrand.UNKNOWN) {
                        prefs.edit().putString(KEY_IP, ip).apply()
                        _state.update { it.copy(savedIp = ip) }
                    }
                } catch (t: Throwable) {
                    _state.update {
                        it.copy(
                            status = ModemConnStatus.ERROR,
                            message = "Deteksi modem gagal: ${t.message ?: "kesalahan jaringan lokal"}",
                        )
                    }
                } finally {
                    _state.update { it.copy(isDetecting = false) }
                }
            }
        }
    }

    /** Persists the admin password, performs the ZTE login, then refreshes data. */
    fun saveAndLogin(ipInput: String, password: String) {
        val ip = normalizeIp(ipInput)
        prefs.edit().putString(KEY_PASSWORD, password).apply()
        _state.update {
            it.copy(
                activeIp = ip,
                hasSavedPassword = true,
                isLoggingIn = true,
                loginFailed = false,
                message = null,
            )
        }
        scope.launch {
            fetchMutex.withLock {
                val ok = try {
                    loginZte(ip, password)
                } catch (_: Throwable) {
                    false
                }
                if (ok) {
                    _state.update {
                        it.copy(
                            status = ModemConnStatus.LOGGED_IN,
                            isLoggingIn = false,
                            loginFailed = false,
                            loginEvent = ModemLoginEvent(
                                id = System.currentTimeMillis(),
                                success = true,
                                message = "Login modem berhasil",
                            ),
                        )
                    }
                    runCatching { queryZte(ip) }
                } else {
                    _state.update {
                        it.copy(
                            status = if (it.brand == ModemBrand.ZTE) {
                                ModemConnStatus.GUEST
                            } else {
                                it.status
                            },
                            isLoggingIn = false,
                            loginFailed = true,
                            loginEvent = ModemLoginEvent(
                                id = System.currentTimeMillis(),
                                success = false,
                                message = "Login gagal. ${it.lastHttpInfo ?: "Periksa password admin modem."}",
                            ),
                        )
                    }
                }
            }
        }
    }

    /** Sets the OpenWrt ubus session ID (e.g. extracted from WebView `webtoken` cookie
     * or from a ubus login response). Used by [queryUbus] for authenticated calls. */
    fun setUbusSessionId(sessionId: String?) {
        ubusSessionId = sessionId?.takeIf { it.isNotBlank() }
        Log.d("DSIGNAL_UBUS", "sessionId set: ${ubusSessionId?.take(12) ?: "(null)"}")
    }

    fun clearPassword() {
        prefs.edit().remove(KEY_PASSWORD).apply()
        cookies.clear()
        ubusSessionId = null
        _state.update { it.copy(hasSavedPassword = false, loginFailed = false, ubusSessionId = null) }
    }

    fun consumeLoginEvent() {
        _state.update { it.copy(loginEvent = null) }
    }

    // ------------------------------------------------- WebView fallback bridge

    /**
     * Copies session cookies captured by the integrated WebView
     * (`CookieManager.getCookie(...)` for the http/https origins) into this
     * fetcher's jar, so the native polling requests reuse the exact browser
     * session that passed the ZTE 307/LD redirect flow.
     *
     * Also extracts the `webtoken` cookie as the OpenWrt ubus session ID.
     */
    fun importWebViewCookies(vararg cookieHeaders: String?) {
        cookieHeaders.forEach { mergeCookieHeader(it) }
        // Extract webtoken as ubus session id.
        val token = cookies["webtoken"] ?: cookies["WebToken"] ?: cookies["WEBTOKEN"]
        if (token != null) {
            ubusSessionId = token
            Log.d("DSIGNAL_UBUS", "webtoken extracted from cookies: ${token.take(12)}...")
        }
    }

    /**
     * Parses a capture produced inside the WebView:
     *  1. the same-origin `goform_get_cmd_process` fetch JSON ([signalJson]),
     *  2. any JSON object embedded in the visible page text,
     *  3. label/number regexes over `document.body.innerText` ([pageText]).
     *
     * The winning map is applied through the same [applyZteMap] pipeline as a
     * native poll, and a successful browser-assisted read marks the session as
     * logged in (which turns the Login button into "Sukses").
     *
     * Safe to call from the JS bridge binder thread: state writes go through
     * [MutableStateFlow.update] and the cookie jar is concurrent.
     */
    fun ingestWebViewRead(
        ipInput: String?,
        cookieHeader: String?,
        signalJson: String?,
        pageText: String?,
    ): ModemWebIngestResult {
        val ip = normalizeIp(ipInput)
        mergeCookieHeader(cookieHeader)
        // Re-extract webtoken after merge.
        val token = cookies["webtoken"] ?: cookies["WebToken"] ?: cookies["WEBTOKEN"]
        if (token != null) ubusSessionId = token

        // 1) Direct goform JSON returned by the in-WebView fetch().
        var map = signalJson?.let { parseZteCommands(it) }
            ?.takeIf { parsed -> parsed.isNotEmpty() }

        // 2) JSON object embedded in the visible page text.
        if (map == null) {
            val text = pageText.orEmpty()
            val start = text.indexOf('{')
            val end = text.lastIndexOf('}')
            if (start in 0..end && end > start) {
                map = runCatching {
                    parseZteCommands(text.substring(start, end + 1))
                }.getOrNull()?.takeIf { it.isNotEmpty() }
            }
        }

        val dataMap = map
        val meaningful = dataMap?.filter { (key, value) ->
            key in ZTE_KEYS && value.isNotBlank() && value != "null"
        }.orEmpty()

        if (!dataMap.isNullOrEmpty() && meaningful.isNotEmpty()) {
            applyZteMap(
                ip = ip,
                m = dataMap,
                debugInfo = "WebView browser: JSON OK (${meaningful.size} field, sesi cookie tersinkron)",
            )
            markWebSessionLoggedIn(ip, meaningful.size, source = "JSON")
            return ModemWebIngestResult(
                success = true,
                loggedIn = true,
                fieldCount = meaningful.size,
                message = "Sinyal BTS terbaca dari browser (${meaningful.size} field).",
            )
        }

        // 3) Visible-text fallback for firmwares that render labels, not raw JSON.
        val textMetrics = extractVisibleTextMetrics(pageText)
        if (textMetrics.isNotEmpty()) {
            applyZteMap(
                ip = ip,
                m = textMetrics,
                debugInfo = "WebView browser: teks halaman OK (${textMetrics.size} metrik)",
            )
            markWebSessionLoggedIn(ip, textMetrics.size, source = "teks")
            return ModemWebIngestResult(
                success = true,
                loggedIn = true,
                fieldCount = textMetrics.size,
                message = "Metrik sinyal terbaca dari teks halaman (${textMetrics.size}).",
            )
        }

        // 4) Still on the login / error page: keep the sheet open for another try.
        _state.update {
            it.copy(
                activeIp = ip,
                lastHttpInfo = "WebView: data belum terbaca — login di halaman modem, lalu tekan Ambil Sinyal & Tutup.",
            )
        }
        return ModemWebIngestResult(
            success = false,
            loggedIn = _state.value.status == ModemConnStatus.LOGGED_IN,
            fieldCount = 0,
            message = "Data belum terbaca. Login dulu di halaman modem, lalu tekan tombol ini.",
        )
    }

    private fun mergeCookieHeader(header: String?) {
        if (header.isNullOrBlank()) return
        header.split(';').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = pair.substring(0, idx).trim()
                val value = pair.substring(idx + 1).trim()
                if (key.isNotEmpty()) cookies[key] = value
            }
        }
    }

    /**
     * Best-effort extraction from `document.body.innerText` for MC8501 firmware
     * variants that render the radio values as labelled text. Keys match
     * [applyZteMap] so the same state/card pipeline is reused.
     */
    private fun extractVisibleTextMetrics(text: String?): Map<String, String> {
        if (text.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, String>()

        fun put(key: String, value: String?) {
            val v = value?.trim()?.takeIf {
                it.isNotBlank() && it != "-" && !it.equals("null", ignoreCase = true)
            } ?: return
            out.putIfAbsent(key, v)
        }

        fun firstValue(pattern: Regex): String? =
            pattern.find(text)?.groupValues?.getOrNull(1)

        // Signed integer / decimal immediately following a label. The separator
        // class excludes digits and '-' so the negative sign stays in the capture.
        val num = """(-?\d{1,3}(?:\.\d+)?)"""

        firstValue(Regex("""LTE\s*RSRP[^0-9-]{0,16}$num""", RegexOption.IGNORE_CASE))
            ?.let { put("lte_rsrp", it) }
        firstValue(Regex("""NR(?:\s*5G)?\s*RSRP[^0-9-]{0,16}$num""", RegexOption.IGNORE_CASE))
            ?.let { put("nr_rsrp", it) }
        firstValue(Regex("""(?<![A-Za-z])RSRP[^0-9-]{0,16}$num""", RegexOption.IGNORE_CASE))
            ?.let { put("rsrp", it) }
        firstValue(Regex("""(?<![A-Za-z])RSSI[^0-9-]{0,16}$num""", RegexOption.IGNORE_CASE))
            ?.let { put("rssi", it) }
        firstValue(Regex("""(?<![A-Za-z])RSRQ[^0-9-]{0,16}$num""", RegexOption.IGNORE_CASE))
            ?.let { put("rsrq", it) }
        firstValue(Regex("""(?<![A-Za-z])SINR[^0-9-]{0,16}$num""", RegexOption.IGNORE_CASE))
            ?.let { put("sinr", it) }
        firstValue(Regex("""Cell\s*ID[^0-9]{0,16}(\d{4,})""", RegexOption.IGNORE_CASE))
            ?.let {
                put("cell_id", it)
                put("lte_cell_id", it)
            }
        firstValue(Regex("""(?<![A-Za-z])PCI[^0-9]{0,12}(\d{1,3})""", RegexOption.IGNORE_CASE))
            ?.let {
                put("pci", it)
                put("lte_pci", it)
            }
        firstValue(Regex("""eNB(?:\s*ID)?[^0-9]{0,12}(\d{1,})""", RegexOption.IGNORE_CASE))
            ?.let { put("enodeb_id", it) }
        firstValue(Regex("""EARFCN[^0-9]{0,12}(\d{1,6})""", RegexOption.IGNORE_CASE))
            ?.let { put("earfcn", it) }
        // TAC is rendered as a decimal integer on ZTE pages; keep the separator
        // limited to punctuation so hex letters inside words are not captured.
        firstValue(Regex("""(?<![A-Za-z])TAC[\s:=#\-]{0,8}(\d{1,10})""", RegexOption.IGNORE_CASE))
            ?.let { put("tac", it) }
        firstValue(Regex("""Band\s*(\d{1,3})""", RegexOption.IGNORE_CASE))
            ?.let { put("lte_band", it) }
        firstValue(
            Regex("""(NR5G|5G(?:\s*NR)?|LTE-A|LTE|WCDMA|HSPA\+?|GSM)""", RegexOption.IGNORE_CASE),
        )?.let { put("network_type", it.uppercase().replace(" ", "")) }
        firstValue(
            Regex(
                """(?:Network\s*Provider|Operator|Provider)[^A-Za-z0-9]{0,12}([A-Za-z0-9 ._\-]{2,30})""",
                RegexOption.IGNORE_CASE,
            ),
        )?.let { put("network_provider", it.trim()) }

        return out
    }

    /** Marks the browser-assisted session as logged in and raises a success event. */
    private fun markWebSessionLoggedIn(ip: String, fieldCount: Int, source: String) {
        _state.update {
            it.copy(
                brand = ModemBrand.ZTE,
                activeIp = ip,
                status = ModemConnStatus.LOGGED_IN,
                isLoggingIn = false,
                loginFailed = false,
                message = null,
                lastHttpInfo = "WebView fallback: sesi browser aktif via $source " +
                    "($fieldCount field, ${cookies.size} cookie tersinkron)",
                loginEvent = ModemLoginEvent(
                    id = System.currentTimeMillis(),
                    success = true,
                    message = "Login via browser berhasil, data BTS terbaca",
                ),
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    // ------------------------------------------------------------------ detection

    private suspend fun fullDetect(ip: String, manual: Boolean) {
        if (manual) {
            _state.update { it.copy(status = ModemConnStatus.DETECTING) }
        }

        // 1) Try OpenWrt ubus first (ZTE MC8501 primary path).
        val ubusResult = runCatching { queryUbus(ip) }.getOrNull()
        if (ubusResult == true) return

        // 2) ZTE JSON command endpoint (legacy fallback).
        val zteResult = runCatching { queryZte(ip) }.getOrNull()
        if (zteResult == true) return

        // 3) Fetch the web shell once; reuse for ZTE-HTML / Huawei hints.
        val base = baseUrl(ip)
        val index = httpRequest("GET", "$base/index.html", null)
        val root = index ?: httpRequest("GET", "$base/", null)
        val html = root?.body
        val server = root?.server.orEmpty()

        if (html != null && looksLikeZteHtml(html, server)) {
            applyZteHtmlFallback(
                ip = ip,
                html = html,
                debugInfo = "ZTE HTML: OK (HTTP ${root?.code ?: "-"})",
            )
            _state.update {
                it.copy(
                    brand = ModemBrand.ZTE,
                    brandName = null,
                    status = ModemConnStatus.GUEST,
                    activeIp = ip,
                    message = "ZTE CPE terdeteksi (mode tamu / HTML)",
                    updatedAt = System.currentTimeMillis(),
                )
            }
            return
        }

        // 4) Huawei / Orbit monitoring API.
        val huawei = runCatching { queryHuawei(ip) }.getOrNull()
        if (huawei == true) return

        if (html != null && (html.contains("huawei", ignoreCase = true) ||
                server.contains("huawei", ignoreCase = true))
        ) {
            _state.update {
                it.copy(
                    brand = ModemBrand.HUAWEI,
                    brandName = null,
                    status = ModemConnStatus.GUEST,
                    activeIp = ip,
                    message = "Huawei / Orbit terdeteksi (adapter dasar)",
                    updatedAt = System.currentTimeMillis(),
                )
            }
            return
        }

        // 5) Other CPE brands (TP-Link / Tenda / FiberHome / ...).
        val otherBrand = detectOtherBrand(html, server)
        if (otherBrand != null) {
            _state.update {
                it.copy(
                    brand = ModemBrand.UNKNOWN,
                    brandName = otherBrand,
                    status = ModemConnStatus.GUEST,
                    activeIp = ip,
                    message = "$otherBrand terdeteksi (adapter dasar)",
                    lastHttpInfo = "Brand $otherBrand (HTTP ${root?.code ?: "-"})",
                    updatedAt = System.currentTimeMillis(),
                )
            }
            return
        }

        // 6) Plain Wi-Fi gateway.
        _state.update {
            it.copy(
                brand = ModemBrand.WIFI_ONLY,
                brandName = null,
                status = ModemConnStatus.WIFI_ONLY,
                activeIp = ip,
                message = "Tidak ada API modem seluler di gateway ini (Wi-Fi standar).",
                lastHttpInfo = "Wi-Fi standar (HTTP ${root?.code ?: "-"})",
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    // ------------------------------------------------- OpenWrt ubus (ZTE MC8501 primary)

    /**
     * Reads modem signal via OpenWrt JSON-RPC ubus:
     *   POST http://<ip>/ubus/?t=<timestamp>
     *   Content-Type: application/json
     *   Cookie: webtoken=<session_id>
     *   Body: [{"jsonrpc":"2.0","id":1,"method":"call",
     *           params":["<session_id>","zte_nwinfo_api","nwinfo_get_netinfo",{}]}]
     *
     * Response is a JSON array; index 0 -> result[1] contains the netinfo fields.
     *
     * Returns true when data was successfully parsed and applied.
     */
    private suspend fun queryUbus(ip: String): Boolean {
        val base = baseUrl(ip)
        val url = "$base/ubus/?t=${System.currentTimeMillis()}"
        // Fallback ke sesi publik jika webtoken cookie belum tersedia.
        val sessionId = ubusSessionId ?: cookies["webtoken"] ?: cookies["WebToken"] ?: "00000000000000000000000000000000"

        val params = buildUbusParams(sessionId)
        val body = JSONArray()
        val call = JSONObject()
        call.put("jsonrpc", "2.0")
        call.put("id", 1)
        call.put("method", "call")
        call.put("params", params)
        body.put(call)

        Log.d("DSIGNAL_UBUS", "url=$url sessionId=${sessionId.take(12)}")

        val response = httpJsonRequest("POST", url, body.toString())
        Log.d(
            "DSIGNAL_UBUS",
            "code=${response?.code ?: "-"} body=${response?.body?.take(300) ?: "(null)"}"
        )

        if (response == null || response.code != 200 || response.body.isNullOrBlank()) {
            _state.update {
                it.copy(lastHttpInfo = "Ubus: kosong / ${httpCodeWithLocation(response?.code, response?.location)}")
            }
            return false
        }

        val bodyText = response.body

        // Cek JSON-RPC error code (result[0] != 0 berarti access denied / session expired).
        val rpcErrorCode = try {
            val arr = JSONArray(bodyText)
            if (arr.length() > 0) {
                val first = arr.getJSONObject(0)
                if (first.has("result")) {
                    val result = first.getJSONArray("result")
                    if (result.length() > 0) result.getInt(0) else -1
                } else if (first.has("error")) {
                    first.getJSONObject("error").getInt("code")
                } else -1
            } else -1
        } catch (e: Exception) {
            -1
        }

        if (rpcErrorCode != 0 && rpcErrorCode != -1) {
            _state.update {
                it.copy(
                    lastHttpInfo = "Ubus: error code=$rpcErrorCode — login ulang via ModemWebAuthSheet",
                    status = ModemConnStatus.GUEST,
                )
            }
            return false
        }

        // Cek session expired / access denied dalam teks body.
        if (bodyText.contains("session expired", ignoreCase = true) ||
            bodyText.contains("access denied", ignoreCase = true) ||
            bodyText.contains("code\":4", ignoreCase = true)
        ) {
            _state.update {
                it.copy(
                    lastHttpInfo = "Ubus: sesi habis / ditolak — login ulang via ModemWebAuthSheet",
                    status = ModemConnStatus.GUEST,
                )
            }
            return false
        }

        val map = parseUbusResponse(bodyText) ?: return false
        applyUbusMap(ip = ip, resultMap = map, debugInfo = "Ubus: OK (HTTP 200, ${map.size} field)")
        return true
    }

    /** Builds the ubus params array with the active session ID. */
    private fun buildUbusParams(sessionId: String): JSONArray {
        val params = JSONArray()
        params.put(sessionId)
        params.put("zte_nwinfo_api")
        params.put("nwinfo_get_netinfo")
        params.put(JSONObject())
        return params
    }

    /**
     * Parses the ubus JSON-RPC response array.
     * Returns the inner result map (index 0 -> result[1]) or null if unparseable.
     */
    private fun parseUbusResponse(body: String): Map<String, String>? {
        return try {
            val arr = JSONArray(body)
            if (arr.length() == 0) return null
            val first = arr.getJSONObject(0)
            if (!first.has("result")) return null
            val result = first.getJSONArray("result")
            if (result.length() < 2) return null
            val inner = result.getJSONObject(1)
            val out = HashMap<String, String>()
            val keys = inner.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = inner.opt(k)
                out[k] = v?.toString().orEmpty()
            }
            out
        } catch (e: Exception) {
            Log.d("DSIGNAL_UBUS", "parse error: ${e.message}")
            null
        }
    }

    /** Applies ubus netinfo fields to ModemState. Prioritises nr5g_* for 5G, falls back to lte_*. */
    private fun applyUbusMap(
        ip: String,
        resultMap: Map<String, String>,
        debugInfo: String? = null,
    ) {
        fun stripUnit(v: String?): String? = v?.trim()?.let {
            it.replace(Regex("(?i)\\s*(dBm|dB|MHz|GHz)\\s*$"), "")
        }?.takeIf { it.isNotBlank() && it != "null" && it != "-" && it != "N/A" }

        fun num(key: String): Float? = stripUnit(resultMap[key])?.toFloatOrNull()
        fun text(key: String): String? = stripUnit(resultMap[key])

        // Determine network type from ubus response.
        val netType = text("network_type") ?: resultMap["network_type"]

        // 5G prioritised when network_type is 5G or nr5g_rsrp valid (!= "0" and non-blank).
        val is5G = netType?.uppercase()?.contains("5G") == true ||
            (num("nr5g_rsrp") != null && num("nr5g_rsrp") != 0f)

        val rsrp = if (is5G) num("nr5g_rsrp") ?: num("lte_rsrp") else num("lte_rsrp") ?: num("nr5g_rsrp")
        val rsrq = if (is5G) num("nr5g_rsrq") ?: num("lte_rsrq") else num("lte_rsrq") ?: num("nr5g_rsrq")
        val sinr = if (is5G) num("nr5g_snr") ?: num("lte_snr") else num("lte_snr") ?: num("nr5g_snr")
        val rssi = if (is5G) num("nr5g_rssi") ?: num("lte_rssi") else num("lte_rssi") ?: num("nr5g_rssi")

        val cellId = text("nr5g_cell_id") ?: text("lte_cell_id") ?: text("cell_id")
        val pci = text("nr5g_pci") ?: text("lte_pci") ?: text("pci")
        val band = text("nr5g_action_band") ?: text("lte_ca_pcell_band") ?: text("lte_band")
        val earfcn = text("nr5g_action_channel")?.let {
            // NR channel — store as NR-ARFCN in earfcn field for UI compatibility.
            it
        } ?: text("lte_ca_pcell_freq") ?: text("earfcn")
        val tac = text("tac")

        // Calculate eNB/gNB from Cell ID if modem does not provide it directly.
        // LTE: eNB = Cell ID shr 8
        // 5G NR: gNB = Cell ID shr 14
        val calculatedEnodebId: String? = if (resultMap["enodeb_id"]?.isNotBlank() == true) {
            resultMap["enodeb_id"]?.clean()
        } else {
            val cid = cellId?.clean()
            if (cid != null) {
                val cidLong = cid.toLongOrNull()
                if (cidLong != null) {
                    if (is5G) {
                        (cidLong shr 14).toString()
                    } else {
                        (cidLong shr 8).toString()
                    }
                } else null
            } else null
        }

        val loggedIn = _state.value.status == ModemConnStatus.LOGGED_IN

        // Log raw operator value from ubus response for diagnosis of truncation.
        val rawOperator = resultMap["network_provider"]
        Log.d("DSIGNAL_UBUS", "raw operator from ubus: '${rawOperator ?: "(null)"}'")

        // Normalisasi nama operator jika ubus mengembalikan "MyRepubli" (kurang huruf 'c').
        val normalizedOperator = rawOperator?.let { op ->
            when {
                op.equals("MyRepubli", ignoreCase = true) -> "MyRepublic"
                else -> op
            }
        }?.takeIf { v -> v.isNotBlank() && v != "null" }

        _state.update {
            it.copy(
                brand = ModemBrand.ZTE,
                brandName = null,
                activeIp = ip,
                status = if (loggedIn) ModemConnStatus.LOGGED_IN else ModemConnStatus.GUEST,
                message = null,
                lastHttpInfo = debugInfo ?: it.lastHttpInfo,
                updatedAt = System.currentTimeMillis(),
                signalBar = resultMap["signalbar"]?.toIntOrNull() ?: it.signalBar,
                networkType = if (is5G) "5G NR" else netType ?: it.networkType,
                operator = normalizedOperator ?: it.operator,
                signalDbm = rsrp?.roundToInt() ?: rssi?.toInt() ?: it.signalDbm,
                rssi = rssi?.toInt()?.toFloat() ?: it.rssi,
                rsrp = rsrp ?: it.rsrp,
                rsrq = rsrq ?: it.rsrq,
                sinr = sinr ?: it.sinr,
                lteRsrp = num("lte_rsrp") ?: it.lteRsrp,
                nrRsrp = num("nr5g_rsrp") ?: it.nrRsrp,
                cellId = cellId?.clean() ?: it.cellId,
                lteCellId = text("lte_cell_id")?.clean() ?: it.lteCellId,
                nrCellId = text("nr5g_cell_id")?.clean() ?: it.nrCellId,
                pci = pci?.clean() ?: it.pci,
                ltePci = text("lte_pci")?.clean() ?: it.ltePci,
                nrPci = text("nr5g_pci")?.clean() ?: it.nrPci,
                enodebId = calculatedEnodebId ?: it.enodebId,
                lteBand = text("lte_band")?.clean() ?: it.lteBand,
                nrBand = text("nr5g_action_band")?.clean() ?: it.nrBand,
                earfcn = earfcn?.clean() ?: it.earfcn,
                arfcn = resultMap["arfcn"]?.clean() ?: it.arfcn,
                tac = tac?.clean() ?: it.tac,
                ubusSessionId = ubusSessionId,
            )
        }
    }

    // ------------------------------------------------- ZTE legacy goform

    /** Returns true when a ZTE JSON payload or HTML fallback was parsed and applied. */
    private suspend fun queryZte(ip: String): Boolean {
        val base = baseUrl(ip)
        val url = "$base/goform/goform_get_cmd_process?isTest=false&cmd=$ZTE_CMD&multi_data=1"
        var response = httpRequest("GET", url, null)

        // Log raw response for diagnosis when login sukses tapi metrik masih kosong.
        Log.d(
            "DSIGNAL_ZTE",
            "url=$url code=${response?.code ?: "-"} body=${response?.body?.take(200) ?: "(null)"}"
        )

        // ZTE MC8501 sering mengembalikan 307 redirect untuk memaksa sesi.
        // Ikuti Location header agar mencapai endpoint data asli.
        if (response?.code == 307 && response.location != null) {
            val redirectUrl = resolveRedirectUrl(base, response.location)
            Log.d(
                "DSIGNAL_ZTE",
                "redirect url=$redirectUrl"
            )
            response = httpRequest("GET", redirectUrl, null)
            Log.d(
                "DSIGNAL_ZTE",
                "redirect url=$redirectUrl code=${response?.code ?: "-"} body=${response?.body?.take(200) ?: "(null)"}"
            )
        }

        var map = response?.body?.let { parseZteCommands(it) }

        // Expired / missing session with a stored password -> one auto re-login retry.
        if ((map == null || map.none { it.value.isNotBlank() }) && hasSavedPassword()) {
            val password = prefs.getString(KEY_PASSWORD, null)
            if (!password.isNullOrBlank()) {
                val relogged = runCatching { loginZte(ip, password) }.getOrDefault(false)
                if (relogged) {
                    response = httpRequest("GET", url, null)
                    Log.d(
                        "DSIGNAL_ZTE",
                        "relogin url=$url code=${response?.code ?: "-"} body=${response?.body?.take(200) ?: "(null)"}"
                    )
                    map = response?.body?.let { parseZteCommands(it) }
                }
            }
        }

        if (map == null || map.isEmpty()) {
            // JSON empty / error -> read the front page (works even in guest mode).
            val htmlResponse = httpRequest("GET", "$base/index.html", null)
            val html = htmlResponse?.body
            if (html != null && looksLikeZteHtml(html, response?.server.orEmpty())) {
                applyZteHtmlFallback(
                    ip = ip,
                    html = html,
                    debugInfo = "JSON: kosong (HTTP ${response?.code ?: "-"}), fallback HTML (HTTP ${htmlResponse.code})",
                )
                _state.update {
                    it.copy(
                        brand = ModemBrand.ZTE,
                        activeIp = ip,
                        status = if (it.status == ModemConnStatus.LOGGED_IN) {
                            ModemConnStatus.LOGGED_IN
                        } else {
                            ModemConnStatus.GUEST
                        },
                        updatedAt = System.currentTimeMillis(),
                    )
                }
                return true
            }
            _state.update {
                it.copy(lastHttpInfo = "JSON: kosong / ${httpCodeWithLocation(response?.code, response?.location)} · cek login modem")
            }
            return false
        }

        applyZteMap(
            ip = ip,
            m = map,
            debugInfo = "JSON: OK (HTTP ${response?.code ?: 200}, ${map.size} field)",
        )
        return true
    }

    private fun applyZteMap(
        ip: String,
        m: Map<String, String>,
        debugInfo: String? = null,
    ) {
        // Strip satuan (dBm, dB, MHz, GHz) agar "-98 dBm" tetap terbaca sebagai angka -98.
        fun stripUnit(v: String?): String? = v?.trim()?.let {
            it.replace(Regex("(?i)\\s*(dBm|dB|MHz|GHz)\\s*$"), "")
        }?.takeIf { it.isNotBlank() && it != "null" && it != "-" && it != "N/A" }

        fun num(key: String): Float? = stripUnit(m[key])?.toFloatOrNull()

        fun text(key: String): String? = stripUnit(m[key])

        // 5G values diprioritaskan saat field LTE kosong / "--" / "N/A".
        val z5gRsrp = num("Z5g_rsrp") ?: num("z5g_rsrp")
        val nr5gRsrp = num("nr5g_rsrp")
        val lteRsrp = num("lte_rsrp") ?: num("rsrp")
        val rsrp = z5gRsrp ?: nr5gRsrp ?: lteRsrp

        val z5gRsrq = num("Z5g_rsrq") ?: num("z5g_rsrq")
        val nr5gRsrq = num("nr5g_rsrq")
        val lteRsrq = num("lte_rsrq") ?: num("rsrq")
        val rsrq = z5gRsrq ?: nr5gRsrq ?: lteRsrq

        val z5gSinr = num("Z5g_SINR") ?: num("z5g_sinr")
        val nr5gSinr = num("nr5g_snr")
        val lteSinr = num("lte_snr") ?: num("sinr")
        val sinr = z5gSinr ?: nr5gSinr ?: lteSinr

        val lteRssi = num("lte_rssi") ?: num("rssi")
        val rssi = lteRssi

        // Cell ID / PCI / Band / EARFCN: 5G dulu, baru LTE.
        val cellId = text("Z5g_CELL_ID") ?: text("z5g_cell_id") ?: text("nr5g_cell_id")
            ?: text("cell_id") ?: text("lte_cell_id")
        val pci = text("Z5g_PCI") ?: text("z5g_pci") ?: text("nr5g_pci")
            ?: text("lte_pci") ?: text("pci")
        val band = text("Z5g_band") ?: text("z5g_band") ?: text("nr5g_action_band")
            ?: text("nr_ca_pcell_band") ?: text("lte_ca_pcell_band") ?: text("lte_band")
        val earfcn = text("Z5g_dlEarfcn") ?: text("z5g_dl_earfcn") ?: text("nr5g_dl_earfcn")
            ?: text("lte_ca_pcell_freq") ?: text("lte_earfcn") ?: text("earfcn")
        val tac = text("tac")

        // Determine if 5G for eNB/gNB calculation from goform JSON.
        val is5GZte = z5gRsrp != null || nr5gRsrp != null || m["network_type"]?.uppercase()?.contains("5G") == true

        // Calculate eNB/gNB from Cell ID if modem does not provide it directly.
        // LTE: eNB = Cell ID shr 8
        // 5G NR: gNB = Cell ID shr 14
        val calculatedEnodebIdZte: String? = if (text("enodeb_id")?.isNotBlank() == true) {
            text("enodeb_id")?.clean()
        } else {
            val cid = cellId?.clean()
            if (cid != null) {
                val cidLong = cid.toLongOrNull()
                if (cidLong != null) {
                    if (is5GZte) {
                        (cidLong shr 14).toString()
                    } else {
                        (cidLong shr 8).toString()
                    }
                } else null
            } else null
        }

        val loggedIn = _state.value.status == ModemConnStatus.LOGGED_IN ||
            m["loginfo"]?.contains("ok", ignoreCase = true) == true

        // Raw JSON log: jika login sukses tapi rsrp/cell_id masih kosong, tampilkan
        // 120 karakter pertama ke Logcat dan lastHttpInfo untuk verifikasi.
        var finalHttpInfo = debugInfo ?: _state.value.lastHttpInfo
        if (loggedIn && rsrp == null && cellId == null) {
            val raw = m.entries.take(12).joinToString(", ") { "${it.key}=${it.value}" }
            val snippet = "Raw: {$raw}".take(120)
            Log.d("DSIGNAL_ZTE", snippet)
            finalHttpInfo = "$finalHttpInfo · $snippet"
        }

        _state.update {
            it.copy(
                brand = ModemBrand.ZTE,
                brandName = null,
                activeIp = ip,
                status = if (loggedIn) ModemConnStatus.LOGGED_IN else ModemConnStatus.GUEST,
                message = null,
                lastHttpInfo = finalHttpInfo,
                updatedAt = System.currentTimeMillis(),
                signalBar = m["signalbar"]?.toIntOrNull()
                    ?: m["network_signalbar"]?.toIntOrNull() ?: it.signalBar,
                networkType = m["network_type"]?.takeIf { v -> v.isNotBlank() && v != "null" }
                    ?: m["rmcc"]?.let { "5G (MCC $it)" } ?: it.networkType,
                operator = m["network_provider"]?.takeIf { v -> v.isNotBlank() && v != "null" }
                    ?: it.operator,
                // Hero dBm: prioritas RSRP, lalu RSSI.
                signalDbm = rsrp?.roundToInt() ?: rssi?.toInt() ?: it.signalDbm,
                rssi = rssi?.toInt()?.toFloat() ?: it.rssi,
                rsrp = rsrp ?: it.rsrp,
                rsrq = rsrq ?: it.rsrq,
                sinr = sinr ?: it.sinr,
                lteRsrp = lteRsrp ?: it.lteRsrp,
                nrRsrp = nr5gRsrp ?: it.nrRsrp,
                cellId = cellId?.clean() ?: it.cellId,
                lteCellId = text("lte_cell_id")?.clean() ?: it.lteCellId,
                nrCellId = text("nr5g_cell_id")?.clean() ?: it.nrCellId,
                pci = pci?.clean() ?: it.pci,
                ltePci = text("lte_pci")?.clean() ?: it.ltePci,
                nrPci = text("nr5g_pci")?.clean() ?: it.nrPci,
                enodebId = calculatedEnodebIdZte ?: it.enodebId,
                lteBand = text("lte_band")?.clean() ?: it.lteBand,
                nrBand = text("nr5g_action_band")?.clean() ?: text("nr_ca_pcell_band")?.clean()
                    ?: it.nrBand,
                earfcn = earfcn?.clean() ?: it.earfcn,
                arfcn = text("arfcn")?.clean() ?: it.arfcn,
                tac = tac?.clean() ?: it.tac,
            )
        }
    }

    private fun applyZteHtmlFallback(
        ip: String,
        html: String,
        debugInfo: String? = null,
    ) {
        val dbm = Regex("""Signal\s*strength[^-\d]{0,20}(-?\d{1,3})\s*dBm""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: Regex("""(-?\d{2,3})\s*dBm""").find(html)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val operator = Regex(
            """network_provider["']?\s*[:=]\s*["']([^"']{2,40})["']""",
            RegexOption.IGNORE_CASE,
        ).find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: Regex(
                """Operator[\s\S]{0,120}?>([A-Za-z0-9 ._\-]{2,40})<""",
                RegexOption.IGNORE_CASE,
            ).find(html)?.groupValues?.getOrNull(1)?.trim()

        // Many MC8501 builds embed the same cmd values in index.html's JS payload.
        val extracted = HashMap<String, String>()
        ZTE_KEYS.forEach { key ->
            val pattern = Regex(
                """["']?$key["']?\s*[:=]\s*["']([^"']*)["']""",
                RegexOption.IGNORE_CASE,
            )
            pattern.find(html)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotBlank() && it != "null" }?.let { extracted[key] = it }
        }
        if (dbm != null && listOf("rssi", "rsrp", "lte_rsrp", "nr_rsrp").none { extracted.containsKey(it) }) {
            extracted["rssi"] = dbm.toString()
        }
        if (operator != null && extracted["network_provider"] == null) {
            extracted["network_provider"] = operator
        }

        if (extracted.isNotEmpty()) {
            applyZteMap(ip, extracted, debugInfo)
        } else {
            _state.update {
                it.copy(
                    activeIp = ip,
                    signalDbm = dbm ?: it.signalDbm,
                    operator = operator ?: it.operator,
                    lastHttpInfo = debugInfo ?: it.lastHttpInfo,
                )
            }
        }
    }

    /** Minimal Huawei / Orbit adapter: detect the API and read a few headline fields. */
    private suspend fun queryHuawei(ip: String): Boolean {
        val result = httpRequest("GET", "${baseUrl(ip)}/api/monitoring/status", null) ?: return false
        val body = result.body ?: return false
        val looksHuawei = body.contains("<response>", ignoreCase = true) &&
            (body.contains("ConnectionStatus") || body.contains("SignalIcon") ||
                body.contains("CurrentNetworkType") || body.contains("SignalLevel")) ||
            body.contains("<code>100002</code>") || body.contains("<code>100003</code>") ||
            result.server.contains("huawei", ignoreCase = true)
        if (!looksHuawei) return false

        fun tag(name: String): String? =
            Regex("<$name>([^<]*)</$name>", RegexOption.IGNORE_CASE)
                .find(body)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }

        val icon = tag("SignalIcon")?.toIntOrNull() ?: tag("SignalLevel")?.toIntOrNull()
        val netType = tag("CurrentNetworkTypeEx") ?: tag("CurrentNetworkType")
        val provider = tag("NetworkName") ?: tag("OperatorName")

        _state.update {
            it.copy(
                brand = ModemBrand.HUAWEI,
                brandName = null,
                status = ModemConnStatus.GUEST,
                activeIp = ip,
                signalBar = icon ?: it.signalBar,
                networkType = netType ?: it.networkType,
                operator = provider ?: it.operator,
                message = "Huawei / Orbit terdeteksi — pembacaan BTS lanjutan belum didukung adapter ini.",
                lastHttpInfo = "Huawei API (HTTP ${result.code})",
                updatedAt = System.currentTimeMillis(),
            )
        }
        return true
    }

    // ------------------------------------------------------------------ ZTE login

    private fun loginZte(ip: String, password: String): Boolean {
        val base = baseUrl(ip)
        val loginUrl = "$base/goform/goform_set_cmd_process"

        // Attempt 1: Base64(password) — used by older / some MC8501 firmware.
        val encodedPassword = Base64.encodeToString(
            password.toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP,
        )
        val first = httpRequest(
            method = "POST",
            urlStr = loginUrl,
            formBody = "isTest=false&goformId=LOGIN&password=$encodedPassword",
        ) ?: run {
            _state.update { it.copy(lastHttpInfo = "Auth: gateway tidak merespons (POST LOGIN)") }
            return false
        }
        if (acceptZteLogin(first, ip, "Base64")) return true

        // Attempt 2: newer firmware expects SHA256(SHA256(password) + LD) uppercase hex.
        val ldResponse = httpRequest(
            method = "GET",
            urlStr = "$base/goform/goform_get_cmd_process?isTest=false&cmd=LD&multi_data=1",
            formBody = null,
        )
        val ld = Regex(""""LD"\s*:\s*"?([^",}]+)"?""")
            .find(ldResponse?.body.orEmpty())
            ?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("null", true) }

        if (!ld.isNullOrBlank()) {
            val innerSha = sha256Hex(password.toByteArray(Charsets.UTF_8))
            val hashed = sha256Hex((innerSha + ld).toByteArray(Charsets.UTF_8)).uppercase()
            val second = httpRequest(
                method = "POST",
                urlStr = loginUrl,
                formBody = "isTest=false&goformId=LOGIN&password=$hashed",
            )
            if (second != null && acceptZteLogin(second, ip, "LD/SHA256")) return true
            val snippet = shortBody(second?.body, second?.code ?: 0, second?.location)
            _state.update {
                it.copy(lastHttpInfo = "Auth: LD/SHA256 gagal · $snippet")
            }
            return false
        }

        val snippet = shortBody(first.body, first.code, first.location)
        _state.update {
            it.copy(lastHttpInfo = "Auth: Base64 gagal · $snippet (LD tidak tersedia)")
        }
        return false
    }

    /** Extracts a short, single-line raw response snippet for the login debug line. */
    private fun shortBody(body: String?, code: Int, location: String? = null): String {
        val clean = body?.trim()?.replace(Regex("\\s+"), " ")?.take(80).orEmpty()
        val redirectCodes = listOf(301, 302, 303, 307, 308)
        val loc = location?.takeIf { redirectCodes.contains(code) }
        return "HTTP $code${if (clean.isNotEmpty()) ": $clean" else ""}${if (loc != null) " -> $loc" else ""}"
    }

    /** Format kode HTTP dengan Location header bila terjadi redirect (3xx). */
    private fun httpCodeWithLocation(code: Int?, location: String?): String {
        val c = code ?: "-"
        val redirectCodes = listOf(301, 302, 303, 307, 308)
        val loc = location?.takeIf { redirectCodes.contains(c) }
        return if (loc != null) "HTTP $c -> $loc" else "HTTP $c"
    }

    /**
     * Accepts `result == "0"` (or "success") directly. On 302/303 the cookies from
     * Set-Cookie have already been stored by [httpRequest], so the session is
     * verified with `cmd=loginfo` before declaring success.
     */
    private fun acceptZteLogin(result: HttpResult, ip: String, scheme: String): Boolean {
        val code = Regex(""""result"\s*:\s*"?([^",}]+)"?""")
            .find(result.body.orEmpty())?.groupValues?.getOrNull(1)?.trim()
        val explicitOk = code == "0" || code.equals("success", true)
        val redirected = result.code == 302 || result.code == 303
        val sessionOk = if (!explicitOk && redirected) verifyZteSession(ip) else false
        val success = explicitOk || sessionOk
        _state.update {
            it.copy(
                lastHttpInfo = if (success) {
                    "Auth: $scheme sukses · ${shortBody(result.body, result.code, result.location)}"
                } else {
                    "Auth: $scheme · ${shortBody(result.body, result.code, result.location)}${if (redirected) " (loginfo belum ok)" else ""}"
                },
            )
        }
        return success
    }

    /** Public session check used after a 302/303 login redirect. */
    private fun verifyZteSession(ip: String): Boolean {
        val url = "${baseUrl(ip)}/goform/goform_get_cmd_process?isTest=false&cmd=loginfo&multi_data=1"
        val result = httpRequest("GET", url, null) ?: return false
        val body = result.body.orEmpty()
        val loginfoOk = body.contains("ok", ignoreCase = true)
        val hasSignal = runCatching { parseZteCommands(body) }.getOrNull()
            ?.any { (k, v) ->
                k in setOf("rssi", "rsrp", "lte_rsrp", "nr_rsrp", "signalbar") && v.isNotBlank()
            } == true
        val ok = loginfoOk || hasSignal
        if (ok) {
            _state.update { it.copy(lastHttpInfo = "Auth: sesi aktif (loginfo OK, HTTP ${result.code})") }
        }
        return ok
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    // ------------------------------------------------------------------ HTTP core

    private data class HttpResult(
        val code: Int,
        val body: String?,
        val server: String,
        val location: String? = null,
    )

    /** Sends a JSON body with Content-Type: application/json. Used by ubus. */
    private fun httpJsonRequest(method: String, urlStr: String, jsonBody: String): HttpResult? {
        val origin = originOf(urlStr)
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = method
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android; dSignal) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36",
                )
                setRequestProperty("Referer", "$origin/index.html")
                setRequestProperty("Origin", origin)
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
                val cookieHeader = buildCookieHeader()
                if (cookieHeader != null) setRequestProperty("Cookie", cookieHeader)
                if (method == "POST") {
                    doOutput = true
                    outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            captureCookies(conn)
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { it.readBytes() }?.toString(Charsets.UTF_8)
            HttpResult(
                code = code,
                body = body,
                server = conn.getHeaderField("Server").orEmpty(),
                location = conn.getHeaderField("Location"),
            )
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun httpRequest(method: String, urlStr: String, formBody: String?): HttpResult? {
        val origin = originOf(urlStr)
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = method
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/json, text/html, application/xml, */*")
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android; dSignal) AppleWebKit/537.36 Chrome/120 Mobile Safari/537.36",
                )
                // ZTE CPE firmware requires these on goform GET and POST calls.
                setRequestProperty("Referer", "$origin/index.html")
                setRequestProperty("Origin", origin)
                setRequestProperty("X-Requested-With", "XMLHttpRequest")
                if (method == "POST") {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                }
                buildCookieHeader()?.let { setRequestProperty("Cookie", it) }
            }
            if (method == "POST" && formBody != null) {
                conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
            }

            val code = conn.responseCode
            captureCookies(conn)
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { it.readBytes() }?.toString(Charsets.UTF_8)
            HttpResult(
                code = code,
                body = body,
                server = conn.getHeaderField("Server").orEmpty(),
                location = conn.getHeaderField("Location"),
            )
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /** Derives the local gateway origin (http://<ip>) from any request URL. */
    private fun originOf(urlStr: String): String {
        val scheme = urlStr.indexOf("://")
        val authority = if (scheme >= 0) {
            val rest = urlStr.substring(scheme + 3)
            rest.substringBefore('/')
        } else {
            urlStr.substringBefore('/')
        }
        return "http://$authority"
    }

    /** Resolves a possibly-relative redirect Location to an absolute URL under [base]. */
    private fun resolveRedirectUrl(base: String, location: String): String {
        return if (location.startsWith("http://") || location.startsWith("https://")) {
            location
        } else if (location.startsWith("/")) {
            "$base$location"
        } else {
            "$base/$location"
        }
    }

    private fun captureCookies(conn: HttpURLConnection) {
        try {
            conn.headerFields?.forEach { (key, values) ->
                if (key != null && key.equals("Set-Cookie", ignoreCase = true)) {
                    values.forEach { combined ->
                        // HttpURLConnection can merge multiple Set-Cookie lines with commas.
                        combined.split(Regex(",(?=\\s*[A-Za-z0-9_.-]+=)")).forEach { raw ->
                            val pair = raw.substringBefore(';').trim()
                            val idx = pair.indexOf('=')
                            if (idx > 0) {
                                cookies[pair.substring(0, idx)] = pair.substring(idx + 1)
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            // Cookie capture is best-effort.
        }
    }

    private fun buildCookieHeader(): String? {
        if (cookies.isEmpty()) return null
        return cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    // ------------------------------------------------------------------ gateway

    private fun discoverGateway(): String? {
        // 1) ConnectivityManager link properties (modern, no location needed).
        runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork
            val routes = network?.let { cm.getLinkProperties(it) }?.routes
            routes?.forEach { route ->
                val gw = route.gateway
                if (gw is Inet4Address) {
                    val host = gw.hostAddress
                    if (!host.isNullOrBlank() && host != "0.0.0.0") return host
                }
            }
        }

        // 2) Legacy DhcpInfo gateway (little-endian int).
        return runCatching {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val raw = wm?.dhcpInfo?.gateway ?: 0
            if (raw == 0) null else {
                "${raw and 0xFF}.${(raw shr 8) and 0xFF}.${(raw shr 16) and 0xFF}.${(raw shr 24) and 0xFF}"
            }
        }.getOrNull()
    }

    /** Ensures a bare gateway host becomes an absolute http(s) base URL. */
    private fun baseUrl(ip: String): String {
        val v = ip.trim().trimEnd('/')
        return if (v.startsWith("http://", ignoreCase = true) ||
            v.startsWith("https://", ignoreCase = true)
        ) {
            v
        } else {
            "http://$v"
        }
    }

    private fun normalizeIp(input: String?): String {
        val raw = input?.trim().orEmpty()
        if (raw.isBlank()) {
            return _state.value.savedIp ?: _state.value.gatewayIp ?: DEFAULT_GATEWAY
        }
        return normalizeHost(raw) ?: DEFAULT_GATEWAY
    }

    private fun hasSavedPassword(): Boolean =
        prefs.getString(KEY_PASSWORD, null)?.isNotBlank() == true

    private fun parseZteCommands(body: String): Map<String, String>? {
        val trimmed = body.trim()
        if (!trimmed.startsWith("{")) return null
        return try {
            val json = JSONObject(trimmed)
            val out = HashMap<String, String>(json.length())
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = json.opt(key)
                out[key] = value?.toString().orEmpty()
            }
            out
        } catch (_: Throwable) {
            // Some firmware wraps the JSON; try the first {...} block.
            val start = trimmed.indexOf('{')
            val end = trimmed.lastIndexOf('}')
            if (start >= 0 && end > start) {
                runCatching {
                    val json = JSONObject(trimmed.substring(start, end + 1))
                    val out = HashMap<String, String>(json.length())
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        out[key] = json.opt(key)?.toString().orEmpty()
                    }
                    out
                }.getOrNull()
            } else {
                null
            }
        }
    }

    private fun looksLikeZteHtml(html: String, server: String): Boolean {
        val h = html.lowercase()
        return h.contains("goform") || h.contains("zte") ||
            h.contains("mc8501") || h.contains("mc801") ||
            server.lowercase().contains("zte")
    }

    private fun detectOtherBrand(html: String?, server: String): String? {
        val text = (html.orEmpty() + " " + server).lowercase()
        return when {
            text.contains("tp-link") || text.contains("tplink") -> "TP-Link"
            text.contains("tenda") -> "Tenda"
            text.contains("fiberhome") -> "FiberHome"
            text.contains("d-link") || text.contains("dlink") -> "D-Link"
            text.contains("asus") -> "ASUS"
            text.contains("mikrotik") -> "MikroTik"
            else -> null
        }
    }

    private fun String.clean(): String? =
        trim().takeIf { it.isNotBlank() && it != "null" && it != "-" && it != "0" }

    companion object {
        private const val PREFS_NAME = "modem_prefs"
        private const val KEY_IP = "modem_gateway_ip"
        private const val KEY_PASSWORD = "modem_admin_password"
        private const val DEFAULT_GATEWAY = "192.168.0.1"

        /**
         * Strips scheme / path / port from a user-entered gateway string and returns
         * the bare host (e.g. `http://192.168.0.1:8080/index.html` -> `192.168.0.1`).
         * Returns null when the input is blank. Shared by the WebView sheet.
         */
        fun normalizeHost(input: String?): String? {
            val raw = input?.trim().orEmpty()
            if (raw.isBlank()) return null
            var v = raw
                .removePrefix("http://")
                .removePrefix("https://")
                .removePrefix("HTTP://")
                .removePrefix("HTTPS://")
            val slash = v.indexOf('/')
            if (slash >= 0) v = v.substring(0, slash)
            // Strip a possible port for the host part used in paths.
            val colon = v.indexOf(':')
            if (colon >= 0) v = v.substring(0, colon)
            return v.trim().ifBlank { null }
        }
        private const val CONNECT_TIMEOUT_MS = 1500
        private const val READ_TIMEOUT_MS = 2500
        private const val AUTO_REFRESH_MS = 6000L

        private val ZTE_KEYS = listOf(
            "signalbar", "network_signalbar", "network_type", "rssi", "rsrp", "rsrq", "sinr",
            "lte_rsrp", "lte_rsrq", "lte_snr", "lte_rssi", "lte_ca_pcell_band", "lte_ca_pcell_freq",
            "lte_pci", "lte_cell_id", "nr_rsrp", "nr5g_rsrp", "nr5g_rsrq", "nr5g_snr",
            "nr5g_cell_id", "nr5g_pci", "nr5g_action_band", "nr_ca_pcell_band",
            "cell_id", "lte_cell_id", "nr_cell_id",
            "lte_pci", "nr_pci", "enodeb_id", "lte_band", "nr_band",
            "earfcn", "arfcn", "tac", "network_provider",
            "Z5g_rsrp", "Z5g_rsrq", "Z5g_SINR", "Z5g_CELL_ID", "Z5g_dlEarfcn", "Z5g_band",
            "Z5g_PCI",
            "rmcc", "rmnc", "wan_ipaddr",
        )
        private val ZTE_CMD = ZTE_KEYS.joinToString(",")
    }
}

/**
 * Outcome of an integrated-WebView capture. The sheet renders [message] in its
 * status line and closes itself after a successful capture.
 */
data class ModemWebIngestResult(
    val success: Boolean,
    val loggedIn: Boolean,
    val fieldCount: Int,
    val message: String,
)
