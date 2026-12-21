package com.iprnpay.app

import android.content.Context
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import android.util.Base64
import java.util.Locale

private data class IprnNumber(
    val number: String, val country: String, val range: String,
    val allocated: String, val lastSms: String, val smsReceived: Boolean
)

private val numbersNavy = Color(0xFF071A3D)
private val numbersBlue = Color(0xFF1459B2)
private val numbersMuted = Color(0xFF71809A)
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
            if (root.optBoolean("success", true).not()) error(root.optString("message", "Phonyva rejected the request"))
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

@Composable
internal fun MyNumbersSection(uid: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { FirebaseFirestore.getInstance() }
    val prefs = remember(uid) { context.getSharedPreferences("iprn_my_numbers_$uid", Context.MODE_PRIVATE) }
    var token by remember(uid) { mutableStateOf("") }
    var tokenReady by remember(uid) { mutableStateOf(false) }
    var numbers by remember(uid) { mutableStateOf<List<IprnNumber>>(emptyList()) }
    var settings by remember(uid) { mutableStateOf<Map<String, Map<String, Any>>>(emptyMap()) }
    var query by remember(uid) { mutableStateOf(prefs.getString("query", "").orEmpty()) }
    var country by remember(uid) { mutableStateOf(prefs.getString("country", "All countries") ?: "All countries") }
    var smsFilter by remember(uid) { mutableStateOf(prefs.getString("sms", "All numbers") ?: "All numbers") }
    var autoRefresh by remember(uid) { mutableStateOf(prefs.getBoolean("autoRefresh", false)) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var loadedCount by remember { mutableIntStateOf(0) }
    var showCountries by remember { mutableStateOf(false) }
    var noteTarget by remember { mutableStateOf<IprnNumber?>(null) }
    var noteText by remember { mutableStateOf("") }
    var listener by remember { mutableStateOf<ListenerRegistration?>(null) }

    fun cacheNumbers(list: List<IprnNumber>) {
        val arr = org.json.JSONArray()
        list.forEach { n -> arr.put(JSONObject().put("number",n.number).put("country",n.country)
            .put("range",n.range).put("allocated",n.allocated).put("lastSms",n.lastSms).put("smsReceived",n.smsReceived)) }
        prefs.edit().putString("numbers", arr.toString()).apply()
    }
    fun readCache(): List<IprnNumber> = try {
        val arr = org.json.JSONArray(prefs.getString("numbers", "[]"))
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { o ->
            IprnNumber(o.optString("number"),o.optString("country"),o.optString("range"),
                o.optString("allocated"),o.optString("lastSms"),o.optBoolean("smsReceived"))
        } }
    } catch (_: Exception) { emptyList() }

    fun numberDoc(number: String) = db.collection("users").document(uid)
        .collection("myNumbersData").document(android.util.Base64.encodeToString(number.toByteArray(Charsets.UTF_8),
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP))

    fun refreshNumbers() {
        if (token.isBlank()) { message = "Your Phonyva API token is not connected. Add it from MY BALANCE > ADD API."; return }
        if (loading) return
        loading = true
        message = "Loading allotted numbers…"
        scope.launch {
            try {
                val all = linkedMapOf<String, IprnNumber>()
                var page = 1
                var more = true
                while (more && page <= 500) {
                    val (batch, hasMore) = fetchNumbersPage(token, page)
                    batch.forEach { all[it.number] = it }
                    more = hasMore
                    page++
                    numbers = all.values.toList()
                    loadedCount = numbers.size
                    cacheNumbers(numbers)
                }
                message = "${all.size} numbers loaded."
            } catch (e: Exception) {
                message = e.localizedMessage ?: "Could not load numbers."
                if (numbers.isEmpty()) numbers = readCache()
            } finally { loading = false }
        }
    }

    LaunchedEffect(uid) {
        numbers = readCache()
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
                    }.addOnFailureListener { tokenReady = true; message = it.localizedMessage ?: "Could not load API settings." }
            }
        listener?.remove()
        listener = db.collection("users").document(uid).collection("myNumbersData")
            .addSnapshotListener { snap, error ->
                if (error != null) { message = error.localizedMessage ?: "Settings sync unavailable."; return@addSnapshotListener }
                if (snap != null) {
                    settings = snap.documents.associate { d -> d.id to (d.data ?: emptyMap()) }
                }
            }
    }
    DisposableEffect(uid) { onDispose { listener?.remove(); listener = null } }

    LaunchedEffect(autoRefresh, tokenReady, token) {
        if (autoRefresh && tokenReady && token.isNotBlank()) {
            while (true) { delay(5 * 60 * 1000L); refreshNumbers() }
        }
    }
    LaunchedEffect(query, country, smsFilter) {
        prefs.edit().putString("query", query).putString("country", country)
            .putString("sms", smsFilter).apply()
    }

    val countries = listOf("All countries") + numbers.map { it.country }.distinct().sorted()
    val visible = numbers.filter { n ->
        val s = settings[numberDoc(n.number).id]?.get("hidden") == true
        val identified = settings[numberDoc(n.number).id]?.get("identified") == true
        val matchesQuery = query.isBlank() || n.number.contains(query, true) || n.country.contains(query, true)
        val matchesCountry = country == "All countries" || n.country == country
        val matchesSms = when (smsFilter) {
            "SMS received" -> n.smsReceived
            "No SMS yet" -> !n.smsReceived
            "Hidden numbers" -> s
            "Identified" -> identified
            else -> !s
        }
        matchesQuery && matchesCountry && matchesSms
    }

    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp))
        .border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(20.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("MY NUMBERS", color = numbersNavy, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                Text("YOUR PHONYVA ALLOCATIONS", color = numbersMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Text("${numbers.size} loaded", color = numbersBlue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(query, { query = it }, label = { Text("Search number or country") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { showCountries = true }, modifier = Modifier.weight(1f)) {
                Text(if (country == "All countries") "COUNTRY" else country, maxLines = 1, fontSize = 10.sp)
            }
            var showSms by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { showSms = true }) { Text(smsFilter.uppercase(), fontSize = 9.sp) }
                DropdownMenu(expanded = showSms, onDismissRequest = { showSms = false }) {
                    listOf("All numbers","SMS received","No SMS yet","Hidden numbers","Identified").forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { smsFilter = option; showSms = false })
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(autoRefresh, { autoRefresh = it; prefs.edit().putBoolean("autoRefresh",it).apply() })
                Text("Auto refresh (5 min)", fontSize = 10.sp, color = numbersNavy)
            }
            TextButton(onClick = { refreshNumbers() }, enabled = !loading && token.isNotBlank()) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                Text("REFRESH", fontSize = 10.sp)
            }
        }
        if (!tokenReady) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = numbersMuted, fontSize = 10.sp)
        Text("${visible.size} matching numbers", color = numbersBlue, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(visible, key = { it.number }) { n ->
                val docId = numberDoc(n.number).id
                val state = settings[docId].orEmpty()
                val hidden = state["hidden"] == true
                val identified = state["identified"] == true
                val note = state["note"] as? String ?: ""
                Column(Modifier.fillMaxWidth().background(Color(0xFF102D5B), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFFB7D5FF), RoundedCornerShape(14.dp)).padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(n.number, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clip.setPrimaryClip(ClipData.newPlainText("Phone number", n.number))
                            message = "Number copied."
                        }) { Icon(Icons.Default.ContentCopy, "Copy number", tint = Color.White) }
                    }
                    Text("${n.country} • Range: ${n.range}", color = Color(0xFFD7E6FF), fontSize = 10.sp)
                    Text("Allocated: ${n.allocated.replace("T"," ").substringBefore(".")}  •  Last SMS: ${n.lastSms.replace("T"," ").substringBefore(".")}", color = Color(0xFFD7E6FF), fontSize = 9.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(identified, { checked ->
                            numberDoc(n.number).set(mapOf("identified" to checked, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                        })
                        Text("Identified", color = Color.White, fontSize = 10.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            numberDoc(n.number).set(mapOf("hidden" to !hidden, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                        }) { Text(if (hidden) "UNHIDE" else "HIDE", color = Color(0xFFFFD77A), fontSize = 10.sp) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (note.isBlank()) "No personal note" else note, color = Color(0xFFFFD77A), fontSize = 10.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { noteTarget = n; noteText = note }) { Text(if (note.isBlank()) "ADD NOTE" else "EDIT NOTE", color = Color.White, fontSize = 10.sp) }
                    }
                }
            }
        }
    }
    if (showCountries) AlertDialog(onDismissRequest = { showCountries = false }, title = { Text("Filter by country") },
        text = { LazyColumn(Modifier.heightIn(max = 360.dp)) { items(countries) { c ->
            TextButton(onClick = { country = c; showCountries = false }, modifier = Modifier.fillMaxWidth()) { Text(c) }
        } } }, confirmButton = { TextButton(onClick = { showCountries = false }) { Text("CLOSE") } })
    noteTarget?.let { target ->
        AlertDialog(onDismissRequest = { noteTarget = null }, title = { Text("Note for ${target.number}") },
            text = { OutlinedTextField(noteText, { noteText = it }, label = { Text("Personal note") }, minLines = 3) },
            confirmButton = { TextButton(onClick = {
                val value = noteText.trim()
                val update = if (value.isBlank()) mapOf("note" to FieldValue.delete(), "updatedAt" to FieldValue.serverTimestamp())
                    else mapOf("note" to value, "updatedAt" to FieldValue.serverTimestamp())
                numberDoc(target.number).set(update, SetOptions.merge())
                noteTarget = null
            }) { Text("SAVE") } },
            dismissButton = { Row {
                if (settings[numberDoc(target.number).id]?.get("note") != null) TextButton(onClick = {
                    numberDoc(target.number).update("note", FieldValue.delete(), "updatedAt", FieldValue.serverTimestamp())
                    noteTarget = null
                }) { Text("DELETE") }
                TextButton(onClick = { noteTarget = null }) { Text("CANCEL") }
            } })
    }
}
