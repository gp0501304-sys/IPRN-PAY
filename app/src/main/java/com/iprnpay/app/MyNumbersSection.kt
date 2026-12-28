package com.iprnpay.app

import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private data class IprnNumber(
    val number: String, val country: String, val range: String,
    val allocated: String, val lastSms: String, val smsReceived: Boolean
)
private data class SavedNumberFilter(val id: String, val name: String, val query: String, val country: String, val sms: String)

private val numbersNavy = Color(0xFF071A3D)
private val numbersBlue = Color(0xFF1459B2)
private val numbersMuted = Color(0xFF60738F)
private const val NUMBERS_API = "https://panel.phonyva.com/api/v1/"

private suspend fun fetchNumbersPage(token: String, page: Int): Pair<List<IprnNumber>, Boolean> =
    withContext(Dispatchers.IO) {
        val connection = (URL(NUMBERS_API + "numbers?limit=100&page=$page").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 25000
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("Phonyva API HTTP $code")
            val root = JSONObject(body)
            if (!root.optBoolean("success", true)) error(root.optString("message", "Phonyva rejected the request"))
            val data = root.optJSONArray("data") ?: org.json.JSONArray()
            val result = buildList {
                for (i in 0 until data.length()) {
                    val o = data.optJSONObject(i) ?: continue
                    fun field(vararg keys: String): String = keys.firstNotNullOfOrNull { k ->
                        o.optString(k).takeIf { it.isNotBlank() && it != "null" }
                    }.orEmpty()
                    val number = field("number", "phone_number", "phone", "mobile", "msisdn")
                    if (number.isBlank()) continue
                    val sms = field("last_sms_at", "lastSmsAt", "last_sms", "lastSms")
                    add(IprnNumber(number,
                        field("country", "country_name", "countryName", "country_code").ifBlank { "Unknown country" },
                        field("range").ifBlank { "—" },
                        field("allocated_at", "allocatedAt", "created_at").ifBlank { "—" },
                        sms.ifBlank { "No SMS received yet" }, sms.isNotBlank()))
                }
            }
            val pagination = root.optJSONObject("pagination") ?: root.optJSONObject("meta")
            val hasMore = pagination?.let {
                it.optBoolean("has_more", it.optBoolean("hasMore",
                    it.optInt("current_page", page) < it.optInt("last_page", page)))
            } ?: (data.length() >= 100)
            result to (hasMore && result.isNotEmpty())
        } finally { connection.disconnect() }
    }


private const val UNIX_NUMBERS_API = "https://agent-api.unixsms.com/v1/"
private suspend fun fetchUnixNumbersPage(token: String, page: Int): Pair<List<IprnNumber>, Boolean> =
    withContext(Dispatchers.IO) {
        val connection = (URL(UNIX_NUMBERS_API + "numbers?page=$page&page_size=100").openConnection() as HttpURLConnection)
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 25000
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) error("UnixSMS API HTTP $code")
            val root = JSONObject(body)
            if (!root.optBoolean("success", true)) error(root.optJSONObject("error")?.optString("message") ?: "UnixSMS rejected the request")
            val data = root.optJSONArray("data") ?: root.optJSONObject("data")?.optJSONArray("data") ?: org.json.JSONArray()
            val result = buildList {
                for (i in 0 until data.length()) {
                    val o = data.optJSONObject(i) ?: continue
                    fun field(vararg keys: String): String = keys.firstNotNullOfOrNull { k ->
                        o.optString(k).takeIf { it.isNotBlank() && it != "null" }
                    }.orEmpty()
                    val number = field("number", "phone_number", "msisdn")
                    if (number.isBlank()) continue
                    val status = field("status").ifBlank { "—" }
                    add(IprnNumber(number, field("country", "country_name").ifBlank { "Unknown country" },
                        field("range_name", "range").ifBlank { "—" },
                        field("assigned_at", "allocated_at", "created_at").ifBlank { "—" },
                        field("last_sms_at", "message_at").ifBlank { "No SMS received yet" },
                        field("last_sms_at", "message_at").isNotBlank()))
                }
            }
            val meta = root.optJSONObject("pagination") ?: root.optJSONObject("meta")
            val hasMore = meta?.let { it.optBoolean("has_more", it.optBoolean("hasMore",
                it.optInt("current_page", page) < it.optInt("last_page", page))) } ?: (data.length() >= 100)
            result to (hasMore && result.isNotEmpty())
        } finally { connection.disconnect() }
    }

@Composable
internal fun MyNumbersSection(uid: String, isActive: Boolean = true) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { FirebaseFirestore.getInstance() }
    val prefs = remember(uid) { context.getSharedPreferences("iprn_my_numbers_$uid", Context.MODE_PRIVATE) }
    val userNumbers = remember(uid) { db.collection("users").document(uid).collection("myNumbersData") }
    val savedFiltersRef = remember(uid) { db.collection("users").document(uid).collection("myNumbersFilters") }

    var token by remember(uid) { mutableStateOf("") }
    var unixToken by remember(uid) { mutableStateOf("") }
    var provider by remember(uid) { mutableStateOf(prefs.getString("numberProvider", "Phonyva") ?: "Phonyva") }
    var tokenReady by remember(uid) { mutableStateOf(false) }
    var numbers by remember(uid) { mutableStateOf<List<IprnNumber>>(emptyList()) }
    var settings by remember(uid) { mutableStateOf<Map<String, Map<String, Any>>>(emptyMap()) }
    var identifiedOverrides by remember(uid) { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var savedFilters by remember(uid) { mutableStateOf<List<SavedNumberFilter>>(emptyList()) }
    var country by remember(uid) { mutableStateOf(prefs.getString("country", "All countries") ?: "All countries") }
    var smsFilter by remember(uid) { mutableStateOf(prefs.getString("sms", "All numbers") ?: "All numbers") }
    var autoRefresh by remember(uid) { mutableStateOf(prefs.getBoolean("autoRefresh", false)) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var showCountries by remember { mutableStateOf(false) }
    var showSms by remember { mutableStateOf(false) }
    var showSavedFilters by remember { mutableStateOf(false) }
    var showSaveFilter by remember { mutableStateOf(false) }
    var filterName by remember { mutableStateOf("") }
    var showFilterMenu by remember { mutableStateOf(false) }
    var showSaveFilterMenu by remember { mutableStateOf(false) }
    var noteTarget by remember { mutableStateOf<IprnNumber?>(null) }
    var noteText by remember { mutableStateOf("") }
    var settingsListener by remember { mutableStateOf<ListenerRegistration?>(null) }
    var filtersListener by remember { mutableStateOf<ListenerRegistration?>(null) }

    fun cacheNumbers(list: List<IprnNumber>) {
        val arr = org.json.JSONArray()
        list.forEach { n -> arr.put(JSONObject().put("number", n.number).put("country", n.country)
            .put("range", n.range).put("allocated", n.allocated).put("lastSms", n.lastSms).put("smsReceived", n.smsReceived)) }
        prefs.edit().putString("numbers_$provider", arr.toString()).apply()
    }
    fun readCache(): List<IprnNumber> = try {
        val arr = org.json.JSONArray(prefs.getString("numbers_$provider", "[]"))
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { o ->
            IprnNumber(o.optString("number"), o.optString("country"), o.optString("range"),
                o.optString("allocated"), o.optString("lastSms"), o.optBoolean("smsReceived"))
        } }
    } catch (_: Exception) { emptyList() }

    fun numberDoc(number: String) = userNumbers.document((if (provider == "UnixSMS") "unix_" else "") + Base64.encodeToString(
        number.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP))

    fun refreshNumbers() {
        val activeToken = if (provider == "UnixSMS") unixToken else token
        if (activeToken.isBlank()) { message = "Connect the $provider API in MY BALANCE > API SETTINGS."; numbers = emptyList(); return }
        if (loading) return
        loading = true
        message = "Fetching $provider numbers from API…"
        scope.launch {
            try {
                val all = linkedMapOf<String, IprnNumber>()
                var apiPage = 1
                var more = true
                while (more && apiPage <= 500) {
                    val (batch, hasMore) = if (provider == "UnixSMS")
                        fetchUnixNumbersPage(activeToken, apiPage) else fetchNumbersPage(activeToken, apiPage)
                    batch.forEach { all[it.number] = it }
                    more = hasMore
                    apiPage++
                }
                numbers = all.values.toList()
                cacheNumbers(numbers)
                message = "${all.size} $provider numbers fetched from API."
            } catch (e: Exception) {
                message = e.localizedMessage ?: "Could not load $provider numbers."
                numbers = readCache()
            } finally { loading = false }
        }
    }

    LaunchedEffect(uid) {
        numbers = readCache()
        val configRef = db.collection("privateClientApiConfigs").document(uid)
        fun applyConfig(doc: com.google.firebase.firestore.DocumentSnapshot) {
            token = if (doc.getBoolean("enabled") == true) doc.getString("token").orEmpty() else ""
            unixToken = if (doc.getBoolean("unixsmsEnabled") == true) doc.getString("unixsmsToken").orEmpty() else ""
            tokenReady = true
            if ((if (provider == "UnixSMS") unixToken else token).isNotBlank() && numbers.isEmpty()) refreshNumbers()
        }
        configRef.get(Source.CACHE).addOnSuccessListener { cached ->
            if (cached.exists()) applyConfig(cached)
            else configRef.get(Source.SERVER).addOnSuccessListener { applyConfig(it) }
                .addOnFailureListener { tokenReady = true; message = it.localizedMessage ?: "Could not load API settings." }
        }.addOnFailureListener {
            configRef.get(Source.SERVER).addOnSuccessListener { applyConfig(it) }
                .addOnFailureListener { tokenReady = true; message = it.localizedMessage ?: "Could not load API settings." }
        }
        settingsListener?.remove()
        settingsListener = userNumbers.addSnapshotListener { snap, error ->
            if (error != null) { message = error.localizedMessage ?: "Settings sync unavailable."; return@addSnapshotListener }
            if (snap != null) settings = snap.documents.associate { d -> d.id to (d.data ?: emptyMap()) }
        }
        filtersListener?.remove()
        filtersListener = savedFiltersRef.addSnapshotListener { snap, error ->
            if (error != null) { message = error.localizedMessage ?: "Saved filters sync unavailable."; return@addSnapshotListener }
            if (snap != null) savedFilters = snap.documents.mapNotNull { d ->
                val data = d.data ?: return@mapNotNull null
                SavedNumberFilter(d.id, data["name"] as? String ?: return@mapNotNull null,
                    data["query"] as? String ?: "", data["country"] as? String ?: "All countries",
                    data["sms"] as? String ?: "All numbers")
            }.sortedBy { it.name.lowercase() }
        }
    }
    DisposableEffect(uid) { onDispose { settingsListener?.remove(); filtersListener?.remove(); settingsListener = null; filtersListener = null } }
    LaunchedEffect(isActive) {
        if (isActive) {
            val savedProvider = prefs.getString("numberProvider", "Phonyva") ?: "Phonyva"
            if (savedProvider != provider) {
                provider = savedProvider
                numbers = readCache()
                if (tokenReady) refreshNumbers()
            }
        }
    }


    LaunchedEffect(autoRefresh, tokenReady, token, unixToken, provider) {
        if (autoRefresh && tokenReady && (if (provider == "UnixSMS") unixToken else token).isNotBlank()) {
            while (true) { delay(5 * 60 * 1000L); refreshNumbers() }
        }
    }
    LaunchedEffect(country, smsFilter) {
        prefs.edit().putString("country", country).putString("sms", smsFilter).apply()
    }

    // Include hidden Firebase records even if the current Phonyva API page/cache omits them.
    // Older records may not contain a number field, so recover it from the shared Base64 document ID.
    val hiddenRecords = settings.mapNotNull { (storedId, state) ->
        val isUnixRecord = storedId.startsWith("unix_")
        if ((provider == "UnixSMS") != isUnixRecord || state["hidden"] != true) return@mapNotNull null
        val id = storedId.removePrefix("unix_")
        val number = (state["number"] as? String)?.takeIf { it.isNotBlank() }
            ?: runCatching { String(Base64.decode(id, Base64.URL_SAFE), Charsets.UTF_8) }.getOrNull().orEmpty()
        if (number.isBlank()) return@mapNotNull null
        numbers.firstOrNull { it.number == number } ?: IprnNumber(
            number, state["country"] as? String ?: "Unknown country",
            state["range"] as? String ?: "—", state["allocated"] as? String ?: "—",
            state["lastSms"] as? String ?: "No SMS received yet", state["smsReceived"] as? Boolean ?: false
        )
    }
    val combinedNumbers = (numbers + hiddenRecords).distinctBy { it.number }
    val countries = listOf("All countries") + combinedNumbers.map { it.country }.distinct().sorted()
    val filtered = combinedNumbers.filter { n ->
        val hidden = settings[numberDoc(n.number).id]?.get("hidden") == true
        val docId = numberDoc(n.number).id
        val identified = identifiedOverrides[docId] ?: (settings[docId]?.get("identified") == true || prefs.getBoolean("identified_$docId", false))
        val matchesCountry = country == "All countries" || n.country == country
        // Hidden allocations are shown only when the Hidden numbers filter is selected.
        val matchesStatus = if (smsFilter == "Hidden numbers") hidden else !hidden
        val matchesSms = when (smsFilter) {
            "SMS received" -> n.smsReceived
            "No SMS yet" -> !n.smsReceived
            "Identified" -> identified
            else -> true
        }
        matchesCountry && matchesStatus && matchesSms
    }

    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp))
        .border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(20.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("NUMBER PROVIDER", color = numbersMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("Phonyva", "UnixSMS").forEach { source ->
                        FilterChip(selected = provider == source, onClick = {
                            provider = source; prefs.edit().putString("numberProvider", source).apply()
                            numbers = readCache(); message = "Ready to fetch $source numbers."
                            if (tokenReady) refreshNumbers()
                        }, label = { Text(source, fontSize = 10.sp) })
                    }
                }
            }
            Text("${combinedNumbers.size} loaded", color = numbersBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = { showCountries = true },
                modifier = Modifier.weight(1f).height(32.dp).border(1.dp, Color.Gray, RoundedCornerShape(20.dp)),
                color = Color.White, shape = RoundedCornerShape(20.dp)
            ) {
                Box(Modifier.fillMaxSize().padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text(if (country == "All countries") "COUNTRY" else country,
                        maxLines = 1, fontSize = 9.sp, color = numbersBlue)
                }
            }
            Box(Modifier.weight(0.75f)) {
                Surface(onClick = { showSaveFilterMenu = true },
                    modifier = Modifier.fillMaxWidth().height(32.dp).border(1.dp, Color.Gray, RoundedCornerShape(20.dp)),
                    color = Color.White, shape = RoundedCornerShape(20.dp)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("SAVE", fontSize = 9.sp, color = numbersBlue) }
                }
                DropdownMenu(expanded = showSaveFilterMenu, onDismissRequest = { showSaveFilterMenu = false }) {
                    DropdownMenuItem(text = { Text("Save current filter") }, onClick = { showSaveFilterMenu = false; showSaveFilter = true })
                    DropdownMenuItem(text = { Text("Saved filters") }, onClick = { showSaveFilterMenu = false; showSavedFilters = true })
                }
            }
            Box(Modifier.weight(1f)) {
                Surface(
                    onClick = { showFilterMenu = true },
                    modifier = Modifier.fillMaxWidth().height(32.dp).border(1.dp, Color.Gray, RoundedCornerShape(20.dp)),
                    color = Color.White, shape = RoundedCornerShape(20.dp)
                ) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
                        Text(smsFilter.uppercase(), fontSize = 9.sp, color = numbersBlue, maxLines = 1)
                    }
                }
                DropdownMenu(expanded = showFilterMenu, onDismissRequest = { showFilterMenu = false }) {
                    listOf("All numbers", "Normal numbers", "Hidden numbers", "SMS received", "No SMS yet", "Identified").forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { smsFilter = option; showFilterMenu = false })
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(autoRefresh, { autoRefresh = it; prefs.edit().putBoolean("autoRefresh", it).apply() },
                    modifier = Modifier.size(30.dp))
                Text("Auto refresh (5 min)", fontSize = 10.sp, color = numbersNavy)
            }
            TextButton(onClick = { refreshNumbers() }, enabled = !loading && tokenReady && (if (provider == "UnixSMS") unixToken else token).isNotBlank(),
                contentPadding = PaddingValues(horizontal = 6.dp)) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(15.dp))
                Text("REFRESH", fontSize = 9.sp)
            }
        }
        if (!tokenReady || loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = numbersMuted, fontSize = 10.sp)
        Text("${smsFilter} • ${filtered.size} matching",
            color = numbersBlue, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(filtered, key = { it.number }) { n ->
                val docId = numberDoc(n.number).id
                val state = settings[docId].orEmpty()
                val hidden = state["hidden"] == true
                val identified = identifiedOverrides[docId] ?: (state["identified"] == true || prefs.getBoolean("identified_$docId", false))
                val note = state["note"] as? String ?: ""
                Column(Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(Color(0xFF091A35), Color(0xFF123D70), Color(0xFF174F78))), RoundedCornerShape(17.dp))
                    .border(1.dp, Color(0xFF66B8E8), RoundedCornerShape(17.dp)).padding(13.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.number, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                        if (identified) Text("✓", color = Color(0xFF7DFFB0), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        IconButton(onClick = {
                            val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clip.setPrimaryClip(ClipData.newPlainText("Phone number", n.number))
                            message = "Number copied."
                        }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.ContentCopy, "Copy number", tint = Color.White) }
                    }
                    Text("${n.country} • Range: ${n.range}", color = Color(0xFFE0EEFF), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("Allocated: ${n.allocated.replace("T", " ").substringBefore(".")} • Last SMS: ${n.lastSms.replace("T", " ").substringBefore(".")}",
                        color = Color(0xFFD7E6FF), fontSize = 11.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = identified, onCheckedChange = { checked ->
                            // Keep this personal marker local; no unapproved Firebase write.
                            identifiedOverrides = identifiedOverrides + (docId to checked)
                            prefs.edit().putBoolean("identified_$docId", checked).apply()
                        }, modifier = Modifier.size(30.dp))
                        Text("Identified", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            val nextHidden = !hidden
                            settings = settings + (docId to (state + ("hidden" to nextHidden)))
                            message = if (nextHidden) "Number moved to Hidden Numbers." else "Number restored to Normal Numbers."
                            numberDoc(n.number).set(mapOf("number" to n.number, "country" to n.country, "range" to n.range, "allocated" to n.allocated, "lastSms" to n.lastSms, "smsReceived" to n.smsReceived, "hidden" to nextHidden, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                                .addOnFailureListener {
                                    settings = settings + (docId to state)
                                    message = it.localizedMessage ?: "Could not update hidden status."
                                }
                        }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text(if (hidden) "RESTORE" else "HIDE", color = Color(0xFFFFD77A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (note.isBlank()) "No personal note" else note, color = Color(0xFFFFD77A), fontSize = 12.sp,
                            maxLines = 2, modifier = Modifier.weight(1f))
                        TextButton(onClick = { noteTarget = n; noteText = note }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text(if (note.isBlank()) "ADD NOTE" else "EDIT NOTE", color = Color.White, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
    }

    if (showCountries) AlertDialog(onDismissRequest = { showCountries = false }, title = { Text("Filter by country") },
        text = { LazyColumn(Modifier.heightIn(max = 360.dp)) { items(countries) { c ->
            TextButton(onClick = { country = c; showCountries = false }, modifier = Modifier.fillMaxWidth()) { Text(c) }
        } } }, confirmButton = { TextButton(onClick = { showCountries = false }) { Text("CLOSE") } })

    if (showSaveFilter) AlertDialog(onDismissRequest = { showSaveFilter = false }, title = { Text("Save current filter") },
        text = { OutlinedTextField(filterName, { filterName = it }, label = { Text("Filter name") }, singleLine = true) },
        confirmButton = { TextButton(onClick = {
            val name = filterName.trim()
            if (name.isBlank()) message = "Enter a name for this filter."
            else {
                val id = Base64.encodeToString(name.lowercase().toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
                savedFiltersRef.document(id).set(mapOf("name" to name, "query" to "", "country" to country,
                    "sms" to smsFilter, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                    .addOnSuccessListener { message = "Filter saved to Firebase."; showSaveFilter = false; filterName = "" }
                    .addOnFailureListener { message = it.localizedMessage ?: "Could not save filter." }
            }
        }) { Text("SAVE") } }, dismissButton = { TextButton(onClick = { showSaveFilter = false }) { Text("CANCEL") } })

    if (showSavedFilters) AlertDialog(onDismissRequest = { showSavedFilters = false }, title = { Text("Saved filters") },
        text = {
            if (savedFilters.isEmpty()) Text("No saved filters yet.")
            else LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(savedFilters, key = { it.id }) { saved ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            country = saved.country; smsFilter = saved.sms
                            showSavedFilters = false
                        }, modifier = Modifier.weight(1f)) { Text(saved.name) }
                        TextButton(onClick = {
                            savedFiltersRef.document(saved.id).delete()
                                .addOnFailureListener { message = it.localizedMessage ?: "Could not delete saved filter." }
                        }) { Text("DELETE") }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { showSavedFilters = false }) { Text("CLOSE") } })

    noteTarget?.let { target ->
        AlertDialog(onDismissRequest = { noteTarget = null }, title = { Text("Note for ${target.number}") },
            text = { OutlinedTextField(noteText, { noteText = it }, label = { Text("Personal note") }, minLines = 3) },
            confirmButton = { TextButton(onClick = {
                val value = noteText.trim()
                val update = if (value.isBlank()) mapOf("note" to FieldValue.delete(), "updatedAt" to FieldValue.serverTimestamp())
                    else mapOf("note" to value, "updatedAt" to FieldValue.serverTimestamp())
                val docId = numberDoc(target.number).id
                val previous = settings[docId].orEmpty()
                val optimistic = if (value.isBlank()) previous - "note" else previous + ("note" to value)
                settings = settings + (docId to optimistic)
                numberDoc(target.number).set(update, SetOptions.merge())
                    .addOnSuccessListener { message = "Note saved to Firebase."; noteTarget = null }
                    .addOnFailureListener {
                        settings = settings + (docId to previous)
                        message = it.localizedMessage ?: "Could not save note."
                    }
            }) { Text("SAVE") } },
            dismissButton = { Row {
                if (settings[numberDoc(target.number).id]?.get("note") != null) TextButton(onClick = {
                    numberDoc(target.number).update("note", FieldValue.delete(), "updatedAt", FieldValue.serverTimestamp())
                        .addOnSuccessListener { message = "Note deleted."; noteTarget = null }
                        .addOnFailureListener { message = it.localizedMessage ?: "Could not delete note." }
                }) { Text("DELETE") }
                TextButton(onClick = { noteTarget = null }) { Text("CANCEL") }
            } })
    }
}
