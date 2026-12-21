package com.iprnpay.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color as AColor
import android.util.Base64
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.ProfileStore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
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
    val tabs = remember { mutableStateListOf(1) }
    var selectedTab by remember { mutableIntStateOf(1) }
    val webViews = remember { mutableStateMapOf<Int, WebView>() }
    var navigationRevision by remember { mutableIntStateOf(0) }
    // Every tab receives a never-reused profile name. Closing a tab deletes that profile.
    val devicePresets = listOf("Android Phone")
    val tabProfiles = remember { mutableStateMapOf<Int, String>().apply {
        put(1, "iprn_ig_${UUID.randomUUID()}")
    } }
    val tabDevices = remember { mutableStateMapOf<Int, String>().apply { put(1, "Android Phone") } }
    val tabDetectedDevices = remember { mutableStateMapOf<Int, String>().apply {
        put(1, "Android Mobile")
    } }
    val multiProfileSupported = remember { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }

    fun applyDevicePreset(view: WebView, preset: String) {
        // Use a genuine responsive mobile viewport so sites such as Facebook render
        // their mobile layout instead of being laid out at WebView's legacy fixed width.
        view.settings.apply {
            userAgentString =
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            useWideViewPort = true
            loadWithOverviewMode = false
            textZoom = 100
            defaultTextEncodingName = "UTF-8"
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        android.webkit.CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, true)
        }
        view.setInitialScale(0)
    }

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
            webViews.values.toList().forEach { view -> view.stopLoading(); view.destroy() }
            webViews.clear()
            if (multiProfileSupported) tabProfiles.values.toSet().forEach { profile ->
                runCatching { ProfileStore.getInstance().deleteProfile(profile) }
            }
            tabProfiles.clear()
            tabDevices.clear()
            tabDetectedDevices.clear()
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
                    val data = root.optJSONArray("data") ?: org.json.JSONArray()
                    var match = ""
                    for (i in 0 until data.length()) {
                        val item = data.optJSONObject(i) ?: continue
                        fun field(vararg keys: String) = keys.firstNotNullOfOrNull { k ->
                            item.optString(k).takeIf { it.isNotBlank() && it != "null" }
                        }.orEmpty()
                        val candidates = listOf(field("sender", "from", "number", "phone", "recipient", "phone_number", "msisdn"))
                        if (candidates.none { it.filter(Char::isDigit).takeLast(7) == current.number.filter(Char::isDigit).takeLast(7) }) continue
                        val message = field("message", "body", "text", "content")
                        val code = Regex("(?<!\\d)\\d{4,8}(?!\\d)").find(message)?.value
                        if (code != null) { match = code; break }
                    }
                    otp = match
                } catch (_: Exception) { }
                delay(15000)
            }
        }
    }

    Column(Modifier.fillMaxSize().background(
        Brush.verticalGradient(listOf(Color(0xFF061B43), Color(0xFF124A82), Color(0xFF071A3D)))
    )) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF071A3D))
                .horizontalScroll(rememberScrollState()).padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tabs.forEach { tab ->
                val active = selectedTab == tab
                Surface(onClick = { selectedTab = tab }, color = if (active) Color(0xFF1C5792) else Color(0xFF102D5B),
                    shape = RoundedCornerShape(9.dp), border = androidx.compose.foundation.BorderStroke(1.dp,
                        if (active) Color(0xFFFFD36A) else Color(0xFF49688F))) {
                    Row(Modifier.padding(start = 11.dp, end = 4.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("TAB $tab", color = Color.White, fontSize = 12.sp)
                        if (tabs.size > 1) IconButton(onClick = {
                            webViews.remove(tab)?.let { it.stopLoading(); it.destroy() }
                            val oldProfile = tabProfiles.remove(tab)
                            if (oldProfile != null && multiProfileSupported) {
                                runCatching { ProfileStore.getInstance().deleteProfile(oldProfile) }
                            }
                            tabDevices.remove(tab)
                            tabDetectedDevices.remove(tab)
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
                tabDevices[next] = "Android Phone"
                tabDetectedDevices[next] = "Android Mobile"
                tabs.add(next); selectedTab = next
            }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.Add, "Add fresh tab", tint = Color(0xFFFFD36A))
            }
        }

        val activeWebView = webViews[selectedTab]
        // Consume Android Back only while IG CREATE is the selected app section.
        // Each IG tab navigates its own isolated WebView history.
        BackHandler(enabled = isActive) {
            activeWebView?.let { web -> if (web.canGoBack()) web.goBack() }
            navigationRevision++
        }
        // Compact navigation controls are intentionally placed above the webpage only.
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF0B2448)).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            IconButton(
                onClick = { activeWebView?.let { if (it.canGoBack()) it.goBack() }; navigationRevision++ },
                enabled = navigationRevision >= 0 && activeWebView?.canGoBack() == true,
                modifier = Modifier.size(28.dp)
            ) { Icon(Icons.Default.ArrowBack, "Previous page", tint = Color.White, modifier = Modifier.size(15.dp)) }
            IconButton(
                onClick = { activeWebView?.let { if (it.canGoForward()) it.goForward() }; navigationRevision++ },
                enabled = navigationRevision >= 0 && activeWebView?.canGoForward() == true,
                modifier = Modifier.size(28.dp)
            ) { Icon(Icons.Default.ArrowForward, "Forward page", tint = Color.White, modifier = Modifier.size(15.dp)) }
            IconButton(
                onClick = { activeWebView?.reload() },
                enabled = activeWebView != null,
                modifier = Modifier.size(28.dp)
            ) { Icon(Icons.Default.Refresh, "Refresh page", tint = Color.White, modifier = Modifier.size(15.dp)) }
            Spacer(Modifier.weight(1f))
            Text(
                "PROFILE: " + (tabProfiles[selectedTab]?.removePrefix("iprn_ig_")?.takeLast(8)?.uppercase() ?: "--"),
                color = Color(0xFFFFD36A), fontSize = 9.sp, fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "DEVICE: " + (tabDetectedDevices[selectedTab] ?: "Detecting"),
                color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
        if (!multiProfileSupported) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                Text("Separate browser profiles are not supported by the Android System WebView installed on this device. Update Android System WebView or Chrome to use isolated tabs.",
                    color = Color(0xFF071A3D), fontSize = 14.sp)
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                tabs.forEach { tab ->
                    key(tab) {
                        AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                            WebView(ctx).apply {
                                val profileName = tabProfiles[tab] ?: "iprn_ig_${UUID.randomUUID()}".also { tabProfiles[tab] = it }
                                WebViewCompat.setProfile(this, profileName)
                                setBackgroundColor(AColor.WHITE)
                                settings.loadsImagesAutomatically = true
                                applyDevicePreset(this, tabDevices[tab] ?: "Android Phone")
                                settings.javaScriptCanOpenWindowsAutomatically = false
                                settings.setSupportMultipleWindows(false)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView, url: String?) {
                                        super.onPageFinished(view, url)
                                        view.evaluateJavascript("(function(){return navigator.userAgent;})()") { raw ->
                                            val userAgent = runCatching {
                                                org.json.JSONTokener(raw).nextValue() as? String
                                            }.getOrNull().orEmpty()
                                            val androidVersion = Regex("Android\\s+([0-9.]+)", RegexOption.IGNORE_CASE)
                                                .find(userAgent)?.groupValues?.getOrNull(1)
                                            tabDetectedDevices[tab] = when {
                                                androidVersion != null -> "Android $androidVersion Mobile"
                                                userAgent.contains("Android", true) -> "Android Mobile"
                                                userAgent.contains("iPhone", true) -> "iPhone"
                                                userAgent.contains("iPad", true) -> "iPad"
                                                else -> "Mobile"
                                            }
                                        }
                                        navigationRevision++
                                    }
                                }
                                webViews[tab] = this
                                loadUrl(IG_CREATE_HOME)
                            }
                        }, update = { view -> view.visibility = if (selectedTab == tab) View.VISIBLE else View.GONE })
                    }
                }
                // Floating launcher over the bottom-right of the webpage.
                Button(
                    onClick = {
                        val launchIntent = context.packageManager.getLaunchIntentForPackage("com.realproxy.connect")
                        if (launchIntent != null) context.startActivity(launchIntent)
                        else Toast.makeText(context, "Real Proxy app is not installed.", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00A884), contentColor = Color.White),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                ) { Text("OPEN REAL PROXY", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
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
                Text(otp.ifBlank { "Waiting for OTP..." }, color = if (otp.isBlank()) Color(0xFF9CB4D4) else Color(0xFFFFD36A),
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
    }
}
