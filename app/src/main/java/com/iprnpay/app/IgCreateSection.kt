package com.iprnpay.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color as AndroidColor
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.webkit.CustomHeader
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private const val IG_CREATE_HOME = "https://www.instagram.com/accounts/signup/phone/"
private const val IG_CREATE_MAX_TABS = 10
private const val IG_API_BASE = "https://panel.phonyva.com/api/v1/"

private data class IgNumber(
    val number: String, val country: String, val countryCode: String, val smsReceived: Boolean
)

private data class IgWebPreset(
    val title: String,
    val userAgent: String,
    val language: String,
    val languageLabel: String,
    val viewportWidthDp: Int,
    val viewportHeightDp: Int
)

private data class IgPrivacySettings(val blockThirdPartyCookies: Boolean = true)

private fun buildIgWebPresets(context: Context): List<IgWebPreset> {
    val actualUa = WebSettings.getDefaultUserAgent(context)
    val devices = listOf(
        "Samsung Galaxy S26 Ultra" to (412 to 915), "Samsung Galaxy S26+" to (412 to 915),
        "Samsung Galaxy S26" to (384 to 854), "Samsung Galaxy S25 Ultra" to (412 to 915),
        "Samsung Galaxy S25+" to (412 to 915), "Samsung Galaxy S25" to (384 to 854),
        "Samsung Galaxy S24 Ultra" to (412 to 915), "Samsung Galaxy S24+" to (412 to 915),
        "Samsung Galaxy S24" to (384 to 854), "Samsung Galaxy S23 Ultra" to (412 to 915),
        "Samsung Galaxy S23+" to (412 to 915), "Samsung Galaxy S23" to (384 to 854),
        "Samsung Galaxy S22 Ultra" to (384 to 854), "Samsung Galaxy S22+" to (384 to 854),
        "Samsung Galaxy S22" to (360 to 780), "Samsung Galaxy A56" to (384 to 854),
        "Samsung Galaxy A55" to (384 to 854), "Samsung Galaxy A54" to (384 to 854),
        "Samsung Galaxy A36" to (384 to 854), "Samsung Galaxy A35" to (384 to 854),
        "Samsung Galaxy A26" to (384 to 854), "Samsung Galaxy A25" to (360 to 800),
        "Samsung Galaxy A16" to (360 to 800), "Samsung Galaxy A15" to (360 to 800),
        "Google Pixel 10 Pro XL" to (448 to 998), "Google Pixel 10 Pro" to (402 to 894),
        "Google Pixel 10" to (402 to 894), "Google Pixel 9 Pro XL" to (448 to 998),
        "Google Pixel 9 Pro" to (402 to 874), "Google Pixel 9" to (402 to 874),
        "Google Pixel 8 Pro" to (448 to 998), "Google Pixel 8" to (412 to 915),
        "Google Pixel 7 Pro" to (412 to 892), "Google Pixel 7" to (412 to 915),
        "OnePlus 13" to (412 to 919), "OnePlus 12" to (412 to 919),
        "OnePlus 12R" to (412 to 919), "OnePlus 11" to (412 to 919),
        "OnePlus Nord 4" to (412 to 919), "OnePlus Nord CE4" to (384 to 854),
        "Xiaomi 15 Ultra" to (393 to 873), "Xiaomi 15" to (393 to 873),
        "Xiaomi 14 Ultra" to (393 to 873), "Xiaomi 14" to (393 to 873),
        "Redmi Note 14 Pro+" to (393 to 873), "Redmi Note 14 Pro" to (393 to 873),
        "Redmi Note 13 Pro+" to (393 to 873), "Redmi Note 13 Pro" to (393 to 873),
        "POCO F7 Pro" to (393 to 873), "POCO X7 Pro" to (393 to 873),
        "Motorola Edge 60 Pro" to (412 to 915), "Motorola Edge 50 Pro" to (412 to 915),
        "Motorola Moto G85" to (393 to 873), "Nothing Phone (3)" to (412 to 915),
        "Nothing Phone (2a)" to (412 to 915), "Vivo X200 Pro" to (393 to 873),
        "Vivo V50" to (393 to 873), "OPPO Find X8 Pro" to (412 to 915),
        "OPPO Reno 13 Pro" to (393 to 873), "Realme GT 7 Pro" to (393 to 873),
        "Realme 14 Pro+" to (393 to 873)
    )
    val devicePresets = devices.map { (name, size) ->
        val token = name.replace(Regex("[^A-Za-z0-9 ]"), "").trim().replace(Regex("\\s+"), "_")
        val androidSlot = Regex("Android\\s+[0-9.]+;\\s*").find(actualUa)
        val ua = if (androidSlot != null) actualUa.replaceRange(androidSlot.range, androidSlot.value + token + "; ") else actualUa
        IgWebPreset(name, ua, "en-US,en;q=0.9", "English (US)", size.first, size.second)
    }
    return devicePresets + listOf(
        IgWebPreset("Android Phone • Compact", actualUa, "en-US,en;q=0.9", "English (US)", 360, 800),
        IgWebPreset("Android Phone • Standard", actualUa, "en-US,en;q=0.9", "English (US)", 390, 844),
        IgWebPreset("Android Phone • Large", actualUa, "en-US,en;q=0.9", "English (US)", 430, 932),
        IgWebPreset("Android Tablet • 7 inch", actualUa, "en-US,en;q=0.9", "English (US)", 600, 960),
        IgWebPreset("Android Tablet • 10 inch", actualUa, "en-US,en;q=0.9", "English (US)", 800, 1280),
        IgWebPreset("Android Tablet • Landscape", actualUa, "en-US,en;q=0.9", "English (US)", 1280, 800),
        IgWebPreset("Desktop Responsive • 1024", actualUa, "en-US,en;q=0.9", "English (US)", 1024, 800),
        IgWebPreset("Desktop Responsive • 1366", actualUa, "en-US,en;q=0.9", "English (US)", 1366, 900),
        IgWebPreset("Desktop Responsive • 1440", actualUa, "en-US,en;q=0.9", "English (US)", 1440, 900),
        IgWebPreset("Language Test • Hindi", actualUa, "hi-IN,hi;q=0.9,en;q=0.8", "Hindi", 390, 844),
        IgWebPreset("Language Test • English UK", actualUa, "en-GB,en;q=0.9", "English (UK)", 390, 844),
        IgWebPreset("Language Test • English US", actualUa, "en-US,en;q=0.9", "English (US)", 390, 844)
    )
}

private suspend fun igGet(token: String, path: String): JSONObject = withContext(Dispatchers.IO) {
    val connection = (URL(IG_API_BASE + path).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 20000
        setRequestProperty("Authorization", "Bearer $token")
        setRequestProperty("Accept", "application/json")
    }
    try {
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Phonyva API HTTP $code")
        JSONObject(body)
    } finally { connection.disconnect() }
}

private fun igCountryIso(country: String, rawCode: String, number: String): String {
    val raw = rawCode.trim().uppercase().removePrefix("+")
    if (raw.matches(Regex("[A-Z]{2}")) && raw in java.util.Locale.getISOCountries()) return raw

    val name = country.trim()
    val aliases = mapOf(
        "usa" to "US", "u.s.a." to "US", "united states of america" to "US",
        "uk" to "GB", "england" to "GB", "great britain" to "GB",
        "russia" to "RU", "south korea" to "KR", "north korea" to "KP",
        "ivory coast" to "CI", "cote d'ivoire" to "CI", "uae" to "AE",
        "united arab emirates" to "AE", "palestine" to "PS", "taiwan" to "TW",
        "syria" to "SY", "iran" to "IR", "bolivia" to "BO", "venezuela" to "VE",
        "tanzania" to "TZ", "moldova" to "MD", "brunei" to "BN",
        "cape verde" to "CV", "curacao" to "CW", "macau" to "MO"
    )
    val normalized = name.lowercase().replace(Regex("\\s+"), " ").trim()
    aliases[normalized]?.let { return it }
    if (normalized.matches(Regex("[a-z]{2}")) &&
        normalized.uppercase() in java.util.Locale.getISOCountries()) return normalized.uppercase()

    java.util.Locale.getISOCountries().firstOrNull { code ->
        java.util.Locale("", code).displayCountry.equals(name, ignoreCase = true)
    }?.let { return it }

    // Some Phonyva responses put the international calling prefix in country_code.
    val dial = raw.filter(Char::isDigit).ifBlank {
        Regex("^\\+?(\\d{1,4})").find(number.filter { it.isDigit() })?.groupValues?.get(1).orEmpty()
    }
    val dialToIso = mapOf(
        "1" to "US", "7" to "RU", "20" to "EG", "27" to "ZA", "30" to "GR",
        "31" to "NL", "32" to "BE", "33" to "FR", "34" to "ES", "39" to "IT",
        "44" to "GB", "49" to "DE", "52" to "MX", "55" to "BR", "60" to "MY",
        "61" to "AU", "62" to "ID", "63" to "PH", "64" to "NZ", "65" to "SG",
        "66" to "TH", "81" to "JP", "82" to "KR", "84" to "VN", "86" to "CN",
        "90" to "TR", "91" to "IN", "92" to "PK", "94" to "LK", "98" to "IR",
        "212" to "MA", "213" to "DZ", "216" to "TN", "234" to "NG",
        "254" to "KE", "255" to "TZ", "256" to "UG", "351" to "PT",
        "353" to "IE", "358" to "FI", "380" to "UA", "420" to "CZ",
        "852" to "HK", "880" to "BD", "886" to "TW", "966" to "SA",
        "971" to "AE", "977" to "NP"
    )
    return dialToIso[dial] ?: ""
}

private fun igDialCode(number: String, country: String): String {
    val normalized = number.filter { it.isDigit() }
    val known = listOf(
        "United States" to "1", "USA" to "1", "Canada" to "1",
        "United Kingdom" to "44", "UK" to "44", "India" to "91",
        "Pakistan" to "92", "Bangladesh" to "880", "Indonesia" to "62",
        "Philippines" to "63", "Vietnam" to "84", "Germany" to "49",
        "France" to "33", "Spain" to "34", "Italy" to "39",
        "Netherlands" to "31", "Australia" to "61", "Brazil" to "55",
        "Mexico" to "52", "Nigeria" to "234", "South Africa" to "27",
        "Thailand" to "66", "Malaysia" to "60", "Turkey" to "90",
        "Ukraine" to "380", "Russia" to "7", "Sweden" to "46"
    )
    val code = known.firstOrNull { country.contains(it.first, true) }?.second
        ?: listOf("880","380","234","971","966","972","351","353","358","420","421","852","886","855","856","977","94","93","98","90","91","92","93","94","95","60","61","62","63","64","65","66","81","82","84","86","7","20","27","30","31","32","33","34","36","39","40","41","43","44","45","46","47","48","49","1").firstOrNull { normalized.startsWith(it) }.orEmpty()
    return if (code.isBlank()) "" else "+$code"
}

@Composable
internal fun IgCreateSection(uid: String, isAdmin: Boolean, isActive: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { FirebaseFirestore.getInstance() }
    val prefs = remember(uid) { context.getSharedPreferences("iprn_my_numbers_$uid", Context.MODE_PRIVATE) }
    val igUrlPrefs = remember(uid) { context.getSharedPreferences("iprn_ig_create_url_$uid", Context.MODE_PRIVATE) }
    val proxyAppPrefs = remember(uid) { context.getSharedPreferences("iprn_ig_proxy_app_$uid", Context.MODE_PRIVATE) }
    var proxyPackageName by remember(uid) { mutableStateOf(proxyAppPrefs.getString("package_name", "com.hproxy.app") ?: "com.hproxy.app") }
    var proxyPackageInput by remember(uid) { mutableStateOf(proxyPackageName) }
    var showProxyAppSettings by remember { mutableStateOf(false) }
    var defaultIgUrl by remember(uid) {
        mutableStateOf(igUrlPrefs.getString("default_url", IG_CREATE_HOME) ?: IG_CREATE_HOME)
    }
    var urlInput by remember { mutableStateOf(defaultIgUrl) }
    val savedIgUrls = remember(uid) {
        val stored = runCatching {
            val array = org.json.JSONArray(igUrlPrefs.getString("saved_urls", "[]") ?: "[]")
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
        mutableStateListOf<String>().apply {
            (listOf(defaultIgUrl) + stored).distinct().forEach { add(it) }
        }
    }
    var showUrlManager by remember { mutableStateOf(false) }
    var showChangeUrl by remember { mutableStateOf(false) }
    val tabs = remember { mutableStateListOf(1) }
    var selectedTab by remember { mutableIntStateOf(1) }
    val webViews = remember { mutableStateMapOf<Int, WebView>() }
    val tabContainers = remember { mutableStateMapOf<Int, FrameLayout>() }
    var navigationRevision by remember { mutableIntStateOf(0) }
    val webPresets = remember { buildIgWebPresets(context) }
    val tabProfiles = remember { mutableStateMapOf<Int, String>().apply {
        put(1, "iprn_ig_${UUID.randomUUID()}")
    } }
    val tabPresets = remember { mutableStateMapOf<Int, IgWebPreset>().apply {
        put(1, webPresets.first())
    } }
    val tabLastUrls = remember { mutableStateMapOf<Int, String>().apply {
        put(1, defaultIgUrl)
    } }
    val tabDetectedDevices = remember { mutableStateMapOf<Int, String>().apply {
        put(1, "Detecting")
    } }
    val tabPrivacy = remember { mutableStateMapOf<Int, IgPrivacySettings>().apply { put(1, IgPrivacySettings()) } }
    var showProfilePicker by remember { mutableStateOf(false) }
    var showPrivacyPanel by remember { mutableStateOf(false) }
    var showToolsMenu by remember { mutableStateOf(false) }
    var detectReport by remember { mutableStateOf("") }

    var token by remember(uid) { mutableStateOf("") }
    var numbers by remember(uid) { mutableStateOf<List<IgNumber>>(emptyList()) }
    var hidden by remember(uid) { mutableStateOf<Set<String>>(emptySet()) }
    var selectedNumber by remember(uid) { mutableIntStateOf(0) }
    var filter by remember(uid) { mutableStateOf("All numbers") }
    var selectedCountry by remember(uid) { mutableStateOf("") }
    var otp by remember(uid) { mutableStateOf("") }
    var apiMessage by remember(uid) { mutableStateOf("") }
    var loading by remember(uid) { mutableStateOf(false) }
    var filterMenu by remember { mutableStateOf(false) }
    var hiddenListener by remember { mutableStateOf<ListenerRegistration?>(null) }

    fun docId(number: String) = Base64.encodeToString(number.toByteArray(Charsets.UTF_8),
        Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    fun copy(value: String, label: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    fun applyViewport(tab: Int, view: WebView) {
        // Device presets describe the website's browser identity, not the physical
        // AndroidView size. The WebView must always occupy the complete Compose
        // viewport; centering a preset-sized native view can crop the page after
        // switching tabs when the parent is remeasured.
        val params = view.layoutParams as? FrameLayout.LayoutParams
        if (params == null) {
            view.layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        } else {
            params.width = ViewGroup.LayoutParams.MATCH_PARENT
            params.height = ViewGroup.LayoutParams.MATCH_PARENT
            params.gravity = Gravity.TOP or Gravity.START
            view.layoutParams = params
        }
        view.requestLayout()
    }

    fun applyTabPrivacy(tab: Int, view: WebView) {
        val profileName = tabProfiles[tab] ?: return
        val profile = ProfileStore.getInstance().getOrCreateProfile(profileName)
        val privacy = tabPrivacy[tab] ?: IgPrivacySettings()
        profile.cookieManager.setAcceptCookie(true)
        profile.cookieManager.setAcceptThirdPartyCookies(view, !privacy.blockThirdPartyCookies)
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        if (android.os.Build.VERSION.SDK_INT >= 26) view.settings.safeBrowsingEnabled = true
    }

    fun createIgWebView(ctx: Context, tab: Int, profileName: String, preset: IgWebPreset, startUrl: String): WebView {
        check(WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            "This Android System WebView does not support isolated browser profiles. Update Android System WebView."
        }
        val profile = ProfileStore.getInstance().getOrCreateProfile(profileName)
        val view = WebView(ctx)
        try {
            WebViewCompat.setProfile(view, profileName)
        } catch (error: Throwable) {
            view.destroy()
            throw IllegalStateException("Could not attach this tab's isolated browser profile", error)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.CUSTOM_REQUEST_HEADERS)) {
            runCatching {
                profile.clearCustomHeader("Accept-Language")
                profile.addCustomHeader(CustomHeader(
                    "Accept-Language", preset.language, setOf("https://*/*", "http://*/*")
                ))
            }
        }
        view.apply {
            setBackgroundColor(AndroidColor.WHITE)
            isFocusable = true
            isFocusableInTouchMode = true
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.loadsImagesAutomatically = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.userAgentString = preset.userAgent
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (android.os.Build.VERSION.SDK_INT >= 26) settings.safeBrowsingEnabled = true
            profile.cookieManager.setAcceptCookie(true)
            val privacy = tabPrivacy[tab] ?: IgPrivacySettings()
            profile.cookieManager.setAcceptThirdPartyCookies(this, !privacy.blockThirdPartyCookies)
            var touchDownAt = 0L
            setOnTouchListener { touchedView, event ->
                val browser = touchedView as WebView
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        touchDownAt = event.eventTime
                        browser.requestFocus()
                    }
                    MotionEvent.ACTION_UP -> {
                        val longPress = event.eventTime - touchDownAt >=
                            android.view.ViewConfiguration.getLongPressTimeout()
                        if (!longPress) browser.postDelayed({
                            if (!browser.isAttachedToWindow) return@postDelayed
                            browser.evaluateJavascript(
                                "(function(){var e=document.activeElement;return !!e && (e.tagName==='INPUT'||e.tagName==='TEXTAREA'||e.tagName==='SELECT'||e.isContentEditable||e.getAttribute('role')==='textbox');})()"
                            ) { focused ->
                                if (focused == "true") {
                                    browser.requestFocus()
                                    (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                                        ?.showSoftInput(browser, InputMethodManager.SHOW_IMPLICIT)
                                }
                            }
                        }, 100)
                    }
                    MotionEvent.ACTION_CANCEL -> touchDownAt = 0L
                }
                false
            }
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: android.webkit.PermissionRequest) { request.deny() }
                override fun onGeolocationPermissionsShowPrompt(
                    origin: String, callback: android.webkit.GeolocationPermissions.Callback
                ) { callback.invoke(origin, false, false) }
            }
            webViewClient = object : WebViewClient() {
                private fun allowed(raw: String?): Boolean = runCatching {
                    val uri = android.net.Uri.parse(raw.orEmpty())
                    (uri.scheme.equals("https", true) || uri.scheme.equals("http", true)) && !uri.host.isNullOrBlank()
                }.getOrDefault(false)

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (allowed(request.url.toString())) return false
                    Toast.makeText(ctx, "Only HTTP and HTTPS web addresses are supported", Toast.LENGTH_SHORT).show()
                    return true
                }

                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                    if (allowed(url)) return false
                    Toast.makeText(ctx, "Only HTTP and HTTPS web addresses are supported", Toast.LENGTH_SHORT).show()
                    return true
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                    if (!allowed(url)) view.stopLoading() else if (!url.isNullOrBlank()) tabLastUrls[tab] = url
                    navigationRevision++
                    super.onPageStarted(view, url, favicon)
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    if (!url.isNullOrBlank() && allowed(url)) tabLastUrls[tab] = url
                    view.postDelayed({
                        if (!view.isAttachedToWindow) return@postDelayed
                        // Do not force the document to scroll to the top after every
                        // navigation; preserve the website's own scroll and focus state.
                        view.clearFocus()
                        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                            ?.hideSoftInputFromWindow(view.windowToken, 0)
                    }, 180)
                    view.evaluateJavascript("(function(){return navigator.userAgent;})()") { raw ->
                        val ua = runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull().orEmpty()
                        val modelToken = Regex("Android\\s+[0-9.]+;\\s*([^;]+)", RegexOption.IGNORE_CASE)
                            .find(ua)?.groupValues?.getOrNull(1)?.trim()
                        tabDetectedDevices[tab] = when {
                            !modelToken.isNullOrBlank() && modelToken != "wv" && !modelToken.startsWith("Linux", true) ->
                                modelToken.replace('_', ' ')
                            ua.contains("iPhone", true) -> "iPhone"
                            ua.contains("iPad", true) -> "iPad"
                            ua.contains("Android", true) -> "Android Mobile"
                            else -> "Mobile"
                        }
                    }
                    navigationRevision++
                }

                override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                    val container = view.parent as? FrameLayout
                    val params = view.layoutParams
                    val restoreUrl = tabLastUrls[tab]?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                        ?: IG_CREATE_HOME
                    try {
                        view.stopLoading()
                        container?.removeView(view)
                        view.destroy()
                    } catch (_: Throwable) { }
                    if (container != null && tabs.contains(tab)) {
                        try {
                            val replacement = createIgWebView(view.context, tab, profileName, preset, restoreUrl)
                            container.addView(replacement, params ?: FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                            ))
                            webViews[tab] = replacement
                            replacement.visibility = if (selectedTab == tab) View.VISIBLE else View.INVISIBLE
                            applyViewport(tab, replacement)
                            Toast.makeText(ctx, "IG CREATE browser recovered and restored the previous page", Toast.LENGTH_SHORT).show()
                        } catch (error: Throwable) {
                            Toast.makeText(ctx, "IG CREATE browser could not restart: ${error.message ?: "WebView error"}", Toast.LENGTH_LONG).show()
                        }
                    }
                    navigationRevision++
                    return true
                }
            }
            loadUrl(startUrl)
        }
        return view
    }

    fun replaceSelectedWebView(newPreset: IgWebPreset) {
        val tab = selectedTab
        val old = webViews[tab] ?: return
        val container = tabContainers[tab] ?: return
        val profileName = tabProfiles[tab] ?: return
        val url = tabLastUrls[tab] ?: IG_CREATE_HOME
        val params = old.layoutParams
        container.removeView(old)
        old.stopLoading()
        old.destroy()
        tabPresets[tab] = newPreset
        val replacement = createIgWebView(container.context, tab, profileName, newPreset, url)
        container.addView(replacement, params ?: FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        webViews[tab] = replacement
        applyViewport(tab, replacement)
        navigationRevision++
    }

    fun loadNumbers() {
        if (token.isBlank() || loading) return
        loading = true
        scope.launch {
            try {
                val all = mutableListOf<IgNumber>()
                var page = 1
                var more = true
                while (more && page <= 100) {
                    val root = igGet(token, "numbers?limit=100&page=$page")
                    val data = root.optJSONArray("data") ?: org.json.JSONArray()
                    for (i in 0 until data.length()) {
                        val item = data.optJSONObject(i) ?: continue
                        fun field(vararg keys: String) = keys.firstNotNullOfOrNull { k ->
                            item.optString(k).takeIf { it.isNotBlank() && it != "null" }
                        }.orEmpty()
                        val number = field("number", "phone_number", "phone", "mobile", "msisdn")
                        val country = field("country", "country_name", "countryName")
                        val rawCode = field("country_code", "countryCode", "iso2", "country_iso", "country_iso2")
                        val code = igCountryIso(country, rawCode, number)
                        if (number.isNotBlank()) all.add(IgNumber(number, country, code,
                            field("last_sms_at", "lastSmsAt", "last_sms", "lastSms").isNotBlank()))
                    }
                    val meta = root.optJSONObject("pagination") ?: root.optJSONObject("meta")
                    more = meta?.let { it.optBoolean("has_more", it.optBoolean("hasMore", it.optInt("current_page", page) < it.optInt("last_page", page))) }
                        ?: (data.length() >= 100)
                    page++
                    if (data.length() == 0) more = false
                }
                numbers = all.distinctBy { it.number }
                val cache = org.json.JSONArray()
                numbers.forEach { cache.put(JSONObject().put("number", it.number).put("country", it.country).put("countryCode", it.countryCode).put("smsReceived", it.smsReceived)) }
                prefs.edit().putString("ig_numbers", cache.toString()).apply()
                if (selectedNumber >= numbers.size) selectedNumber = 0
                apiMessage = if (numbers.isEmpty()) "No allotted numbers found." else ""
            } catch (e: Exception) {
                apiMessage = e.localizedMessage ?: "Could not load numbers."
            } finally { loading = false }
        }
    }

    LaunchedEffect(uid) {
        try {
            val cache = org.json.JSONArray(prefs.getString("ig_numbers", prefs.getString("numbers", "[]")))
            numbers = (0 until cache.length()).mapNotNull { i -> cache.optJSONObject(i)?.let {
                IgNumber(it.optString("number"), it.optString("country"), it.optString("countryCode"), it.optBoolean("smsReceived"))
            } }
        } catch (_: Exception) { }
        db.collection("privateClientApiConfigs").document(uid).get()
            .addOnSuccessListener { doc ->
                token = if (doc.getBoolean("enabled") == true) doc.getString("token").orEmpty() else ""
                if (token.isNotBlank()) loadNumbers()
                else apiMessage = "Connect the Phonyva API in MY BALANCE first."
            }
            .addOnFailureListener { apiMessage = it.localizedMessage ?: "Could not load API connection." }
        val numbersRef = db.collection("users").document(uid).collection("myNumbersData")
        hiddenListener = numbersRef.addSnapshotListener { snap, _ ->
            if (snap != null) hidden = snap.documents.filter { it.getBoolean("hidden") == true }.map { it.id }.toSet()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            hiddenListener?.remove()
            webViews.values.toList().forEach { view ->
                runCatching { view.stopLoading(); (view.parent as? ViewGroup)?.removeView(view); view.destroy() }
            }
            webViews.clear()
            tabContainers.clear()
            tabProfiles.clear()
            tabPresets.clear()
            tabLastUrls.clear()
            tabDetectedDevices.clear()
            tabPrivacy.clear()
        }
    }

    // Include every country present in the complete allocated-number list, even when its ISO code is unknown.
    val availableCountries = numbers.filter { it.country.isNotBlank() || it.countryCode.isNotBlank() }
        .distinctBy { it.country.trim().lowercase().ifBlank { it.countryCode.uppercase() } }
        .sortedBy { it.country.ifBlank { it.countryCode } }
    val visibleNumbers = numbers.filter { n ->
        docId(n.number) !in hidden &&
            (selectedCountry.isBlank() || n.country.equals(selectedCountry, ignoreCase = true) ||
                n.countryCode.equals(selectedCountry, ignoreCase = true)) &&
            when (filter) {
                "SMS received" -> n.smsReceived
                "No SMS yet" -> !n.smsReceived
                else -> true
            }
    }
    val current = visibleNumbers.getOrNull(selectedNumber)
    LaunchedEffect(current?.number, token) {
        otp = ""
        if (current != null && token.isNotBlank()) {
            while (true) {
                try {
                    val root = igGet(token, "sms?limit=100")
                    val data = root.optJSONArray("data")
                        ?: root.optJSONObject("data")?.optJSONArray("data")
                        ?: org.json.JSONArray()
                    var match = ""
                    val targetDigits = current.number.filter(Char::isDigit)
                    val targetSuffix = targetDigits.takeLast(7)
                    for (i in 0 until data.length()) {
                        val item = data.optJSONObject(i) ?: continue
                        val nested = item.optJSONObject("data")
                        fun values(vararg keys: String): List<String> = keys.mapNotNull { key ->
                            sequenceOf(item, nested).filterNotNull()
                                .map { it.optString(key) }
                                .firstOrNull { it.isNotBlank() && it != "null" }
                        }
                        val phoneCandidates = values(
                            "recipient", "to", "phone_number", "phone", "number",
                            "mobile", "msisdn", "receiver", "destination"
                        )
                        val matchesNumber = targetSuffix.length >= 7 && phoneCandidates.any { candidate ->
                            val digits = candidate.filter(Char::isDigit)
                            digits.length >= 7 && (digits.takeLast(7) == targetSuffix || targetDigits.endsWith(digits.takeLast(7)))
                        }
                        if (!matchesNumber) continue
                        val message = values("message", "body", "text", "content", "sms", "message_text").joinToString(" ")
                        val explicitCode = values("otp", "code", "verification_code", "verificationCode", "sms_code")
                            .firstNotNullOfOrNull { Regex("(?<!\\d)\\d{4,8}(?!\\d)").find(it)?.value }
                        val code = explicitCode ?: Regex("(?<!\\d)\\d{4,8}(?!\\d)").find(message)?.value
                        if (code != null) { match = code; break }
                    }
                    otp = match
                } catch (_: Exception) { }
                delay(3000)
            }
        }
    }

    Column(Modifier.fillMaxSize().clipToBounds().background(
        Brush.verticalGradient(listOf(Color(0xFF061B43), Color(0xFF124A82), Color(0xFF071A3D)))
    )) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF071A3D))
                .horizontalScroll(rememberScrollState()).padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tabs.forEach { tab ->
                val active = selectedTab == tab
                Surface(onClick = {
                    selectedTab = tab
                    webViews[tab]?.let { browser ->
                        browser.post {
                            browser.requestLayout()
                            browser.bringToFront()
                            (browser.parent as? View)?.let { container ->
                                container.requestLayout()
                                container.bringToFront()
                            }
                        }
                    }
                }, color = if (active) Color(0xFF1C5792) else Color(0xFF102D5B),
                    shape = RoundedCornerShape(9.dp), border = androidx.compose.foundation.BorderStroke(1.dp,
                        if (active) Color(0xFFFFD36A) else Color(0xFF49688F))) {
                    Row(Modifier.padding(start = 11.dp, end = 4.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("TAB $tab", color = Color.White, fontSize = 12.sp)
                        if (tabs.size > 1) IconButton(onClick = {
                            webViews.remove(tab)?.let { view ->
                                runCatching { view.stopLoading(); (view.parent as? ViewGroup)?.removeView(view); view.destroy() }
                            }
                            tabContainers.remove(tab)
                            tabProfiles.remove(tab)
                            tabPresets.remove(tab)
                            tabLastUrls.remove(tab)
                            tabDetectedDevices.remove(tab)
                            tabPrivacy.remove(tab)
                            tabs.remove(tab)
                            if (selectedTab == tab) selectedTab = tabs.lastOrNull() ?: 1
                        }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Close, "Close TAB $tab", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            if (tabs.size < IG_CREATE_MAX_TABS) IconButton(onClick = {
                val next = (1..IG_CREATE_MAX_TABS).firstOrNull { it !in tabs } ?: return@IconButton
                tabProfiles[next] = "iprn_ig_${UUID.randomUUID()}"
                tabPresets[next] = webPresets.first()
                tabLastUrls[next] = defaultIgUrl
                tabDetectedDevices[next] = "Detecting"
                tabPrivacy[next] = IgPrivacySettings()
                tabs.add(next); selectedTab = next
            }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Add, "Add fresh tab", tint = Color(0xFFFFD36A))
            }
        }

        val activeWebView = webViews[selectedTab]
        BackHandler(enabled = isActive) {
            activeWebView?.let { if (it.canGoBack()) it.goBack() }
            navigationRevision++
        }
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF0B2448)).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            IconButton(onClick = { activeWebView?.let { if (it.canGoBack()) it.goBack() }; navigationRevision++ },
                enabled = navigationRevision >= 0 && activeWebView?.canGoBack() == true, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.ArrowBack, "Previous page", tint = Color.White, modifier = Modifier.size(15.dp))
            }
            IconButton(onClick = { activeWebView?.let { if (it.canGoForward()) it.goForward() }; navigationRevision++ },
                enabled = navigationRevision >= 0 && activeWebView?.canGoForward() == true, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.ArrowForward, "Forward page", tint = Color.White, modifier = Modifier.size(15.dp))
            }
            IconButton(onClick = { activeWebView?.reload() }, enabled = activeWebView != null, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Refresh, "Refresh page", tint = Color.White, modifier = Modifier.size(15.dp))
            }
            TextButton(
                onClick = { urlInput = ""; showUrlManager = true },
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("URLS", color = Color(0xFFFFD36A), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            TextButton(
                onClick = { proxyPackageInput = proxyPackageName; showProxyAppSettings = true },
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("PROXY APP", color = Color(0xFF7DE7C2), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Box {
                TextButton(onClick = { showToolsMenu = true },
                    contentPadding = PaddingValues(horizontal = 7.dp, vertical = 0.dp)) {
                    Text("PROFILE • PRIVACY • COMPAT", color = Color(0xFFFFD36A),
                        fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                DropdownMenu(expanded = showToolsMenu, onDismissRequest = { showToolsMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("PROFILE") },
                        onClick = { showToolsMenu = false; showProfilePicker = true }
                    )
                    DropdownMenuItem(
                        text = { Text("PRIVACY") },
                        onClick = { showToolsMenu = false; showPrivacyPanel = true }
                    )
                    DropdownMenuItem(
                        text = { Text("COMPAT") },
                        onClick = {
                            showToolsMenu = false
                            activeWebView?.evaluateJavascript(
                                "(function(){var n=navigator,s=screen,v=document.querySelector('meta[name=viewport]');return JSON.stringify({userAgent:n.userAgent,platform:n.platform,language:n.language,languages:Array.from(n.languages||[]),screenWidth:s.width,screenHeight:s.height,viewportWidth:innerWidth,viewportHeight:innerHeight,devicePixelRatio:devicePixelRatio,maxTouchPoints:n.maxTouchPoints||0,cookieEnabled:n.cookieEnabled,localStorage:(function(){try{return !!window.localStorage}catch(e){return false}})(),indexedDB:!!window.indexedDB,serviceWorker:!!n.serviceWorker,fetch:typeof window.fetch==='function',secureContext:window.isSecureContext,viewportMeta:v?v.content:'missing'});})()"
                            ) { raw ->
                                detectReport = runCatching {
                                    val json = org.json.JSONTokener(raw).nextValue() as? String ?: raw
                                    val obj = JSONObject(json)
                                    val preset = tabPresets[selectedTab] ?: webPresets.first()
                                    listOf("Selected profile: " + preset.title, "Expected language: " + preset.languageLabel,
                                        "Browser language: " + obj.optString("language"), "User-Agent: " + obj.optString("userAgent"),
                                        "Platform: " + obj.optString("platform"),
                                        "Screen: " + obj.optInt("screenWidth") + " × " + obj.optInt("screenHeight"),
                                        "Viewport: " + obj.optInt("viewportWidth") + " × " + obj.optInt("viewportHeight"),
                                        "Pixel ratio: " + obj.optDouble("devicePixelRatio"), "Touch points: " + obj.optInt("maxTouchPoints"),
                                        "Cookies enabled: " + obj.optBoolean("cookieEnabled"), "Local storage: " + obj.optBoolean("localStorage"),
                                        "IndexedDB: " + obj.optBoolean("indexedDB"), "Service worker: " + obj.optBoolean("serviceWorker"),
                                        "Fetch API: " + obj.optBoolean("fetch"), "Secure context: " + obj.optBoolean("secureContext"),
                                        "Viewport meta: " + obj.optString("viewportMeta"),
                                        "Note: compatibility diagnostics only; values are not altered to evade site checks.").joinToString("\\n")
                                }.getOrElse { "Could not run compatibility test: $raw" }
                            }
                        }
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            tabs.forEach { tab ->
                key(tab) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize().clipToBounds(),
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                clipChildren = true
                                clipToPadding = true
                                setBackgroundColor(AndroidColor.WHITE)
                                val profileName = tabProfiles[tab] ?: "iprn_ig_${UUID.randomUUID()}".also { tabProfiles[tab] = it }
                                val preset = tabPresets[tab] ?: webPresets.first().also { tabPresets[tab] = it }
                                tabContainers[tab] = this
                                val initialUrl = tabLastUrls[tab] ?: IG_CREATE_HOME
                                val browser = createIgWebView(ctx, tab, profileName, preset, initialUrl)
                                addView(browser, FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER
                                ))
                                webViews[tab] = browser
                            }
                        },
                        update = { container ->
                            val visible = selectedTab == tab
                            container.visibility = if (visible) View.VISIBLE else View.GONE
                            tabContainers[tab] = container
                            webViews[tab]?.let { browser ->
                                browser.visibility = if (visible) View.VISIBLE else View.GONE
                                if (visible) {
                                    applyViewport(tab, browser)
                                    browser.bringToFront()
                                    container.bringToFront()
                                }
                            }
                        }
                    )
                }
            }
                // Floating launcher over the bottom-right of the webpage.
                Button(
                    onClick = {
                        val packageName = proxyPackageName.trim()
                        val launchIntent = runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
                        if (launchIntent != null) {
                            runCatching { context.startActivity(launchIntent) }
                                .onFailure { Toast.makeText(context, "Could not open $packageName.", Toast.LENGTH_SHORT).show() }
                        } else Toast.makeText(context, "Proxy app ($packageName) is not installed or has no launcher activity.", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00A884), contentColor = Color.White),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                ) { Text("OPEN PROXY", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }

        Column(Modifier.fillMaxWidth().background(
            Brush.verticalGradient(listOf(Color(0xFF102D58), Color(0xFF071A3D)))
        ).border(1.dp, Color(0xFF315B91), RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    Surface(onClick = { filterMenu = true }, color = Color(0xFF214879), shape = RoundedCornerShape(7.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF5279A8))) {
                        Row(Modifier.padding(horizontal = 7.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FilterList, null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text(selectedCountry.ifBlank { "FILTER" }, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                        Text("SMS FILTER", modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        listOf("All numbers", "SMS received", "No SMS yet").forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = {
                                filter = option; selectedNumber = 0; filterMenu = false
                            })
                        }
                        if (availableCountries.isNotEmpty()) {
                            Divider()
                            Text("COUNTRY", modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                color = MaterialTheme.colorScheme.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            availableCountries.forEach { country ->
                                DropdownMenuItem(text = {
                                    Text(country.country.ifBlank { country.countryCode })
                                }, onClick = {
                                    selectedCountry = country.country.ifBlank { country.countryCode }
                                    selectedNumber = 0
                                    filterMenu = false
                                })
                            }
                        }
                    }
                }
                Text(current?.let { (if (it.countryCode.isNotBlank()) "${it.countryCode} " else "") + it.number } ?: "No matching number",
                    color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                    maxLines = 1, modifier = Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { current?.let { copy(it.number, "Phone number") } }, enabled = current != null,
                    modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFF087F8C), contentColor = Color.White,
                        disabledContainerColor = Color(0xFF34536B), disabledContentColor = Color(0xFFB8C7D8)),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                    Text("COPY", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                }
                OutlinedButton(onClick = {
                    current?.let { n ->
                        val id = docId(n.number)
                        hidden = hidden + id
                        selectedNumber = 0
                        db.collection("users").document(uid).collection("myNumbersData").document(id)
                            .set(mapOf("number" to n.number, "hidden" to true, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                            .addOnFailureListener {
                                hidden = hidden - id
                                apiMessage = it.localizedMessage ?: "Could not hide number."
                            }
                    }
                }, enabled = current != null && docId(current.number) !in hidden,
                    modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFFB3261E), contentColor = Color.White,
                        disabledContainerColor = Color(0xFF59434A), disabledContentColor = Color(0xFFD5C6C8)),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                    Icon(Icons.Default.VisibilityOff, null, modifier = Modifier.size(12.dp))
                    Text("HIDE", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                }
                OutlinedButton(onClick = { if (visibleNumbers.isNotEmpty()) selectedNumber = (selectedNumber + 1) % visibleNumbers.size },
                    enabled = visibleNumbers.size > 1, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF2456B5),
                        contentColor = Color.White, disabledContainerColor = Color(0xFF34445E),
                        disabledContentColor = Color(0xFFB8C7D8)),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                    Text("NEXT", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (otp.isBlank()) "WAITING FOR OTP..." else "YOUR OTP: $otp", color = if (otp.isBlank()) Color(0xFF9CB4D4) else Color(0xFFFFD36A),
                    fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f), maxLines = 1)
                OutlinedButton(onClick = { if (otp.isNotBlank()) copy(otp, "OTP") }, enabled = otp.isNotBlank(),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFFFFC247),
                        contentColor = Color(0xFF17243A), disabledContainerColor = Color(0xFF46536A),
                        disabledContentColor = Color(0xFFB8C2D1)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 1.dp)) {
                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(13.dp))
                    Text("COPY OTP", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            if (apiMessage.isNotBlank()) Text(apiMessage, color = Color(0xFF9CB4D4), fontSize = 9.sp, maxLines = 1)
        }

    if (showUrlManager) {
        AlertDialog(
            onDismissRequest = { showUrlManager = false },
            title = { Text("IG CREATE WEBSITE URLS") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Add websites, open any saved URL, or choose which one opens by default.",
                        fontSize = 11.sp, color = Color(0xFF60738D))
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Website URL") },
                        placeholder = { Text("https://example.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val entered = urlInput.trim()
                            val normalized = if (entered.startsWith("http://", true) || entered.startsWith("https://", true))
                                entered else "https://$entered"
                            val valid = runCatching {
                                val parsed = android.net.Uri.parse(normalized)
                                !parsed.host.isNullOrBlank() && parsed.scheme in listOf("http", "https")
                            }.getOrDefault(false)
                            if (!valid) {
                                Toast.makeText(context, "Enter a valid website URL", Toast.LENGTH_SHORT).show()
                            } else {
                                if (normalized !in savedIgUrls) savedIgUrls.add(normalized)
                                igUrlPrefs.edit().putString("saved_urls",
                                    org.json.JSONArray(savedIgUrls.toList()).toString()).apply()
                                urlInput = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("ADD URL") }
                    Divider()
                    savedIgUrls.toList().forEach { savedUrl ->
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                .background(Color(0xFFEAF1FA), RoundedCornerShape(9.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(savedUrl, color = Color(0xFF17365E), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    defaultIgUrl = savedUrl
                                    igUrlPrefs.edit().putString("default_url", savedUrl)
                                        .putString("saved_urls", org.json.JSONArray(savedIgUrls.toList()).toString()).apply()
                                    tabLastUrls[selectedTab] = savedUrl
                                    webViews[selectedTab]?.loadUrl(savedUrl)
                                    navigationRevision++
                                    showUrlManager = false
                                }) { Text("OPEN") }
                                TextButton(onClick = {
                                    defaultIgUrl = savedUrl
                                    igUrlPrefs.edit().putString("default_url", savedUrl)
                                        .putString("saved_urls", org.json.JSONArray(savedIgUrls.toList()).toString()).apply()
                                }) { Text(if (defaultIgUrl == savedUrl) "DEFAULT ✓" else "SET DEFAULT") }
                                TextButton(
                                    enabled = savedIgUrls.size > 1,
                                    onClick = {
                                        savedIgUrls.remove(savedUrl)
                                        igUrlPrefs.edit().putString("saved_urls",
                                            org.json.JSONArray(savedIgUrls.toList()).toString()).apply()
                                        if (defaultIgUrl == savedUrl) {
                                            defaultIgUrl = savedIgUrls.first()
                                            igUrlPrefs.edit().putString("default_url", defaultIgUrl).apply()
                                        }
                                    }
                                ) { Text("DELETE", color = Color(0xFFB3261E)) }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showUrlManager = false }) { Text("DONE") }
            }
        )
    }
    if (showProxyAppSettings) {
        AlertDialog(
            onDismissRequest = { showProxyAppSettings = false },
            title = { Text("PROXY APP PACKAGE") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter the Android package name of the app launched by OPEN PROXY.",
                        fontSize = 11.sp, color = Color(0xFF60738D))
                    OutlinedTextField(
                        value = proxyPackageInput,
                        onValueChange = { proxyPackageInput = it.trim() },
                        label = { Text("App package name") },
                        placeholder = { Text("com.hproxy.app") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Default: com.hproxy.app", fontSize = 10.sp, color = Color(0xFF60738D))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val candidate = proxyPackageInput.trim()
                    val valid = candidate.matches(Regex("[A-Za-z][A-Za-z0-9_]*([.][A-Za-z][A-Za-z0-9_]*)+"))
                    if (!valid) {
                        Toast.makeText(context, "Enter a valid Android package name.", Toast.LENGTH_SHORT).show()
                    } else {
                        proxyPackageName = candidate
                        proxyAppPrefs.edit().putString("package_name", candidate).apply()
                        showProxyAppSettings = false
                        Toast.makeText(context, "Proxy app saved.", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("SAVE") }
            },
            dismissButton = {
                TextButton(onClick = { showProxyAppSettings = false }) { Text("CANCEL") }
            }
        )
    }
    if (showProfilePicker) {
        AlertDialog(
            onDismissRequest = { showProfilePicker = false },
            title = { Text("SELECT DEVICE / LANGUAGE PROFILE") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    webPresets.forEach { preset ->
                        TextButton(onClick = {
                            showProfilePicker = false
                            replaceSelectedWebView(preset)
                        }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(preset.title, color = Color(0xFF17365E), fontWeight = FontWeight.Bold)
                                Text("${preset.languageLabel} • ${preset.viewportWidthDp} × ${preset.viewportHeightDp}",
                                    color = Color(0xFF60738D), fontSize = 10.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showProfilePicker = false }) { Text("CLOSE") } }
        )
    }
    if (showPrivacyPanel) {
        val privacy = tabPrivacy[selectedTab] ?: IgPrivacySettings()
        AlertDialog(
            onDismissRequest = { showPrivacyPanel = false },
            title = { Text("IG CREATE PRIVACY") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = privacy.blockThirdPartyCookies, onCheckedChange = { checked ->
                            tabPrivacy[selectedTab] = privacy.copy(blockThirdPartyCookies = checked)
                            webViews[selectedTab]?.let { applyTabPrivacy(selectedTab, it) }
                        })
                        Column {
                            Text("Block third-party cookies", fontWeight = FontWeight.SemiBold)
                            Text("Improves cross-site privacy. Some sign-in or embedded flows may require this to be turned off.", fontSize = 11.sp)
                        }
                    }
                    Divider()
                    Text("Camera and microphone requests are denied.", fontSize = 12.sp)
                    Text("Location requests are denied.", fontSize = 12.sp)
                    Text("Safe Browsing is enabled where supported.", fontSize = 12.sp)
                    Text("Mixed-content loading is blocked; local file and content access remain disabled.", fontSize = 12.sp)
                    Text("These protections reduce unnecessary access but cannot make a browser invisible to websites.", fontSize = 11.sp, color = Color.Gray)
                }
            },
            confirmButton = { TextButton(onClick = { showPrivacyPanel = false }) { Text("DONE") } }
        )
    }
    if (detectReport.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { detectReport = "" },
            title = { Text("BROWSER DETECTION REPORT") },
            text = { Text(detectReport, fontSize = 11.sp) },
            confirmButton = { TextButton(onClick = { detectReport = "" }) { Text("CLOSE") } }
        )
    }
    }
}
