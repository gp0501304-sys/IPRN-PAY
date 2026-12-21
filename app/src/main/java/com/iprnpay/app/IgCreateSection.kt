package com.iprnpay.app

import android.graphics.Color as AColor
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val IG_CREATE_HOME = "https://business.facebook.com/"
private const val IG_CREATE_MAX_TABS = 10
private const val IG_PHONYVA_API_BASE = "https://panel.phonyva.com/api/v1/"
private data class IgCreateNumber(val number: String, val country: String)
private data class IgCreateSms(val body: String, val time: String, val otp: String)
private fun igCountryCode(value: String): String {
    val raw = value.trim()
    if (raw.matches(Regex("(?i)^[a-z]{2}$"))) return raw.uppercase(Locale.ROOT)
    return Locale.getISOCountries().firstOrNull { Locale("", it).displayCountry.equals(raw, true) }
        ?: raw.take(2).uppercase(Locale.ROOT).ifBlank { "??" }
}
private fun igNumberDocId(number: String): String = Base64.encodeToString(
    number.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
)
private suspend fun igApiGet(token: String, path: String): JSONObject = withContext(Dispatchers.IO) {
    val c = URL(IG_PHONYVA_API_BASE + path).openConnection() as HttpURLConnection
    try {
        c.requestMethod = "GET"; c.connectTimeout = 15000; c.readTimeout = 25000
        c.setRequestProperty("Authorization", "Bearer " + token)
        c.setRequestProperty("Accept", "application/json")
        val code = c.responseCode
        val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) error("Phonyva API HTTP " + code)
        JSONObject(body)
    } finally { c.disconnect() }
}

@Composable
internal fun IgCreateSection(uid: String, isAdmin: Boolean) {
    val tabs = remember { mutableStateListOf(1) }
    var selectedTab by remember { mutableIntStateOf(1) }
    val webViews = remember { mutableStateMapOf<Int, WebView>() }
    val multiProfileSupported = remember {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViews.values.toList().forEach { view ->
                view.stopLoading()
                view.destroy()
            }
            webViews.clear()
        }
    }

    Column(Modifier.fillMaxSize().background(Color.White)) {
        Row(
            Modifier.fillMaxWidth()
                .background(Color(0xFF071A3D))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            tabs.forEach { tab ->
                val active = selectedTab == tab
                Surface(
                    onClick = { selectedTab = tab },
                    color = if (active) Color(0xFF1C5792) else Color(0xFF102D5B),
                    shape = RoundedCornerShape(9.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp, if (active) Color(0xFFFFD36A) else Color(0xFF49688F)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(start = 11.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("TAB $tab", color = Color.White, fontSize = 12.sp)
                        if (tabs.size > 1) {
                            IconButton(
                                onClick = {
                                    webViews.remove(tab)?.let { view ->
                                        view.stopLoading()
                                        view.destroy()
                                    }
                                    tabs.remove(tab)
                                    if (selectedTab == tab) selectedTab = tabs.lastOrNull() ?: 1
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Close TAB $tab",
                                    tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
            if (tabs.size < IG_CREATE_MAX_TABS) {
                IconButton(
                    onClick = {
                        val next = (1..IG_CREATE_MAX_TABS).firstOrNull { it !in tabs } ?: return@IconButton
                        tabs.add(next)
                        selectedTab = next
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add tab", tint = Color(0xFFFFD36A))
                }
            }
        }

        if (!multiProfileSupported) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Separate browser profiles are not supported by the Android System WebView installed on this device. Update Android System WebView or Chrome to use isolated tabs.",
                    color = Color(0xFF071A3D), fontSize = 14.sp
                )
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                tabs.forEach { tab ->
                    key(tab) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                WebView(context).apply {
                                    // Assign a dedicated persistent WebView profile before settings or navigation.
                                    WebViewCompat.setProfile(this, "iprn_ig_create_tab_$tab")
                                    setBackgroundColor(AColor.WHITE)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.loadsImagesAutomatically = true
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    settings.javaScriptCanOpenWindowsAutomatically = false
                                    settings.setSupportMultipleWindows(false)
                                    webViewClient = WebViewClient()
                                    webViews[tab] = this
                                    loadUrl(IG_CREATE_HOME)
                                }
                            },
                            update = { view ->
                                view.visibility = if (selectedTab == tab) View.VISIBLE else View.GONE
                            }
                        )
                    }
                }
            }
        }
        IgCreateBottomPanel(uid)
    }
}


@Composable
private fun IgCreateBottomPanel(uid: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { FirebaseFirestore.getInstance() }
    val prefs = remember(uid) { context.getSharedPreferences("iprn_my_numbers_" + uid, Context.MODE_PRIVATE) }
    val settingsRef = remember(uid) { db.collection("users").document(uid).collection("myNumbersData") }
    var token by remember(uid) { mutableStateOf("") }
    var tokenReady by remember(uid) { mutableStateOf(false) }
    var numbers by remember(uid) { mutableStateOf<List<IgCreateNumber>>(emptyList()) }
    var hidden by remember(uid) { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var hiddenLoaded by remember(uid) { mutableStateOf(false) }
    var selectedNumber by remember(uid) { mutableStateOf("") }
    var countryFilter by remember(uid) { mutableStateOf("ALL") }
    var activePane by remember { mutableStateOf("NUMBERS") }
    var showCountryMenu by remember { mutableStateOf(false) }
    var loadingNumbers by remember { mutableStateOf(false) }
    var loadingSms by remember { mutableStateOf(false) }
    var smsRows by remember { mutableStateOf<List<IgCreateSms>>(emptyList()) }
    var notice by remember { mutableStateOf("") }
    var listener by remember { mutableStateOf<ListenerRegistration?>(null) }

    fun readCache(): List<IgCreateNumber> = try {
        val array = org.json.JSONArray(prefs.getString("ig_create_numbers", prefs.getString("numbers", "[]")))
        (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val number = item.optString("number")
            if (number.isBlank()) null else IgCreateNumber(number, item.optString("country", "Unknown"))
        }
    } catch (_: Exception) { emptyList() }

    fun refreshNumbers() {
        if (token.isBlank() || loadingNumbers) return
        loadingNumbers = true
        scope.launch {
            try {
                val all = linkedMapOf<String, IgCreateNumber>()
                var page = 1
                var more = true
                while (more && page <= 500) {
                    val json = igApiGet(token, "numbers?limit=100&page=" + page)
                    val data = json.optJSONArray("data") ?: org.json.JSONArray()
                    for (i in 0 until data.length()) {
                        val item = data.optJSONObject(i) ?: continue
                        fun field(vararg keys: String): String = keys.firstNotNullOfOrNull { key ->
                            item.optString(key).takeIf { it.isNotBlank() && it != "null" }
                        }.orEmpty()
                        val number = field("number", "phone_number", "phone", "mobile", "msisdn")
                        if (number.isNotBlank()) all[number] = IgCreateNumber(number,
                            field("country", "country_name", "countryName", "country_code").ifBlank { "Unknown" })
                    }
                    val meta = json.optJSONObject("pagination") ?: json.optJSONObject("meta")
                    more = meta?.let { it.optBoolean("has_more", it.optBoolean("hasMore",
                        it.optInt("current_page", page) < it.optInt("last_page", page))) } ?: (data.length() >= 100)
                    page++
                }
                numbers = all.values.toList()
                val cache = org.json.JSONArray()
                numbers.forEach { n -> cache.put(JSONObject().put("number", n.number).put("country", n.country)
                    .put("range", "").put("allocated", "").put("lastSms", "").put("smsReceived", false)) }
                prefs.edit().putString("ig_create_numbers", cache.toString()).apply()
                if (selectedNumber.isBlank()) selectedNumber = numbers.firstOrNull()?.number.orEmpty()
                notice = "Loaded " + numbers.size + " allotted numbers."
            } catch (e: Exception) {
                notice = e.localizedMessage ?: "Could not load allotted numbers."
                if (numbers.isEmpty()) numbers = readCache()
            } finally { loadingNumbers = false }
        }
    }

    fun refreshSms(number: String) {
        if (token.isBlank() || number.isBlank() || loadingSms) return
        loadingSms = true
        scope.launch {
            try {
                val data = igApiGet(token, "sms?limit=50").optJSONArray("data") ?: org.json.JSONArray()
                val wanted = number.filter(Char::isDigit)
                smsRows = buildList {
                    for (i in 0 until data.length()) {
                        val item = data.optJSONObject(i) ?: continue
                        fun field(vararg keys: String): String = keys.firstNotNullOfOrNull { key ->
                            item.optString(key).takeIf { it.isNotBlank() && it != "null" }
                        }.orEmpty()
                        val linked = field("number", "phone", "phone_number", "mobile", "msisdn",
                            "recipient", "receiver", "to", "virtual_number").filter(Char::isDigit)
                        if (linked != wanted) continue
                        val body = field("message", "body", "text", "content")
                        if (body.isBlank()) continue
                        val otp = Regex("(?<!\\d)\\d{4,8}(?!\\d)").find(body)?.value.orEmpty()
                        add(IgCreateSms(body, field("created_at", "date", "received_at"), otp))
                    }
                }
                notice = if (smsRows.isEmpty()) "No messages found for this number." else "Messages loaded."
            } catch (e: Exception) { notice = e.localizedMessage ?: "Could not load OTP messages." }
            finally { loadingSms = false }
        }
    }

    fun copy(value: String, label: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, label + " copied", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(uid) {
        numbers = readCache()
        selectedNumber = numbers.firstOrNull()?.number.orEmpty()
        db.collection("privateClientApiConfigs").document(uid).get(Source.CACHE)
            .addOnSuccessListener { doc ->
                token = if (doc.getBoolean("enabled") == true) doc.getString("token").orEmpty() else ""
                tokenReady = true
                if (token.isNotBlank() && numbers.isEmpty()) refreshNumbers()
            }.addOnFailureListener {
                db.collection("privateClientApiConfigs").document(uid).get()
                    .addOnSuccessListener { doc ->
                        token = if (doc.getBoolean("enabled") == true) doc.getString("token").orEmpty() else ""
                        tokenReady = true
                        if (token.isNotBlank() && numbers.isEmpty()) refreshNumbers()
                    }.addOnFailureListener { tokenReady = true; notice = it.localizedMessage ?: "API settings unavailable." }
            }
        listener = settingsRef.addSnapshotListener { snapshot, error ->
            if (error != null) { notice = error.localizedMessage ?: "Hidden-number sync unavailable."; return@addSnapshotListener }
            if (snapshot != null) {
                hidden = snapshot.documents.associate { doc -> doc.id to (doc.getBoolean("hidden") == true) }
                hiddenLoaded = true
            }
        }
    }
    DisposableEffect(uid) { onDispose { listener?.remove(); listener = null } }

    val visibleNumbers = if (!hiddenLoaded) emptyList() else numbers.filter { hidden[igNumberDocId(it.number)] != true &&
        (countryFilter == "ALL" || igCountryCode(it.country) == countryFilter) }
    val countryCodes = numbers.map { igCountryCode(it.country) }.distinct().sorted()
    LaunchedEffect(visibleNumbers.map { it.number }) {
        if (visibleNumbers.none { it.number == selectedNumber }) selectedNumber = visibleNumbers.firstOrNull()?.number.orEmpty()
    }
    LaunchedEffect(activePane, selectedNumber, tokenReady, token) {
        if (activePane == "MESSAGES" && tokenReady && token.isNotBlank() && selectedNumber.isNotBlank()) refreshSms(selectedNumber)
    }

    Column(Modifier.fillMaxWidth().background(Color(0xFFF7F9FD))
        .border(1.dp, Color(0xFFDCE5F2), RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
        .padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("NUMBERS" to "MY NUMBERS", "MESSAGES" to "OTP MESSAGES").forEach { (key, label) ->
                Surface(onClick = { activePane = key }, modifier = Modifier.weight(1f),
                    color = if (activePane == key) Color(0xFF0D3973) else Color(0xFFE8EEF8),
                    shape = RoundedCornerShape(8.dp)) {
                    Text(label, Modifier.padding(vertical = 7.dp),
                        color = if (activePane == key) Color.White else Color(0xFF24466F),
                        fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        if (activePane == "NUMBERS") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton(onClick = { showCountryMenu = true },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                        Icon(Icons.Default.FilterList, null, modifier = Modifier.size(14.dp))
                        Text(if (countryFilter == "ALL") "ALL COUNTRIES" else countryFilter, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                    DropdownMenu(expanded = showCountryMenu, onDismissRequest = { showCountryMenu = false }) {
                        DropdownMenuItem(text = { Text("ALL COUNTRIES") }, onClick = { countryFilter = "ALL"; showCountryMenu = false })
                        countryCodes.forEach { code ->
                            DropdownMenuItem(text = { Text(code) }, onClick = { countryFilter = code; showCountryMenu = false })
                        }
                    }
                }
                Text(visibleNumbers.size.toString() + " visible", Modifier.weight(1f), color = Color(0xFF71809A), fontSize = 9.sp)
                IconButton(onClick = { refreshNumbers() }, enabled = token.isNotBlank() && !loadingNumbers, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Refresh, "Refresh numbers", tint = Color(0xFF1459B2), modifier = Modifier.size(16.dp))
                }
            }
            LazyColumn(Modifier.fillMaxWidth().height(105.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(visibleNumbers, key = { it.number }) { item ->
                    Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(8.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = Color(0xFFEAF1FC), shape = RoundedCornerShape(5.dp)) {
                            Text(igCountryCode(item.country), Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                                color = Color(0xFF1459B2), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Text(item.number, Modifier.weight(1f).padding(start = 6.dp).clickable {
                            selectedNumber = item.number; activePane = "MESSAGES"
                        }, color = Color(0xFF071A3D), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        IconButton(onClick = { copy(item.number, "Number") }, modifier = Modifier.size(27.dp)) {
                            Icon(Icons.Default.ContentCopy, "Copy number", tint = Color(0xFF1459B2), modifier = Modifier.size(14.dp))
                        }
                        IconButton(onClick = {
                            val id = igNumberDocId(item.number)
                            hidden = hidden + (id to true)
                            settingsRef.document(id).set(mapOf("hidden" to true, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                                .addOnFailureListener { hidden = hidden + (id to false); notice = it.localizedMessage ?: "Hide failed." }
                        }, modifier = Modifier.size(27.dp)) {
                            Icon(Icons.Default.VisibilityOff, "Hide number", tint = Color(0xFFB3261E), modifier = Modifier.size(15.dp))
                        }
                    }
                }
                if (visibleNumbers.isEmpty()) item {
                    Text(if (numbers.isEmpty()) {
                        if (!hiddenLoaded) "Checking hidden-number status…" else if (loadingNumbers) "Loading allotted numbers…" else if (!tokenReady) "Loading saved API…" else "No allotted numbers."
                    } else "No normal numbers match this country.", Modifier.padding(8.dp), color = Color(0xFF71809A), fontSize = 10.sp)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val code = igCountryCode(numbers.firstOrNull { it.number == selectedNumber }?.country.orEmpty())
                Text(if (selectedNumber.isBlank()) "SELECT A NORMAL NUMBER" else code + "  " + selectedNumber,
                    Modifier.weight(1f), color = Color(0xFF071A3D), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                TextButton(onClick = { refreshSms(selectedNumber) }, enabled = selectedNumber.isNotBlank() && !loadingSms,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(13.dp)); Text("REFRESH", fontSize = 9.sp)
                }
            }
            LazyColumn(Modifier.fillMaxWidth().height(105.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                items(smsRows) { message ->
                    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(8.dp)).padding(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(message.time, Modifier.weight(1f), color = Color(0xFF71809A), fontSize = 8.sp, maxLines = 1)
                            if (message.otp.isNotBlank()) {
                                Text(message.otp, color = Color(0xFF1459B2), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                TextButton(onClick = { copy(message.otp, "OTP") }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(12.dp)); Text("COPY OTP", fontSize = 8.sp)
                                }
                            }
                        }
                        Text(message.body, color = Color(0xFF071A3D), fontSize = 9.sp, maxLines = 2)
                    }
                }
                if (smsRows.isEmpty()) item {
                    Text(if (loadingSms) "Loading messages…" else "No OTP messages for this number.",
                        Modifier.padding(8.dp), color = Color(0xFF71809A), fontSize = 10.sp)
                }
            }
        }
        if (notice.isNotBlank()) Text(notice, color = Color(0xFF71809A), fontSize = 8.sp, maxLines = 1)
    }
}
