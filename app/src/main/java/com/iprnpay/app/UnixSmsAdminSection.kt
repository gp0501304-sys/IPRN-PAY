package com.iprnpay.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private const val UNIXSMS_ADMIN_BASE = "https://agent-api.unixsms.com/v1/"

private suspend fun unixAdminRequest(token: String, path: String, method: String = "GET", payload: JSONObject? = null): JSONObject =
    withContext(Dispatchers.IO) {
        val conn = (URL(UNIXSMS_ADMIN_BASE + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 25000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            if (payload != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Idempotency-Key", UUID.randomUUID().toString())
            }
        }
        try {
            if (payload != null) conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(body)
            if (code !in 200..299 || !json.optBoolean("success", false)) {
                val error = json.optJSONObject("error")
                error(error?.optString("message")?.takeIf { it.isNotBlank() } ?: "UnixSMS HTTP $code")
            }
            json
        } finally { conn.disconnect() }
    }

@Composable
internal fun UnixSmsAdminSection(uid: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val prefs = remember(uid) { context.getSharedPreferences("iprn_unixsms_admin_$uid", Context.MODE_PRIVATE) }
    val db = remember { FirebaseFirestore.getInstance() }
    var token by remember(uid) { mutableStateOf(prefs.getString("token", "").orEmpty()) }
    var loaded by remember(uid) { mutableStateOf(token.isNotBlank()) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("Choose a UnixSMS management section.") }
    var selected by remember { mutableStateOf("RANGES") }
    var page by remember { mutableIntStateOf(1) }
    var result by remember { mutableStateOf("") }
    var clientId by remember { mutableStateOf("") }
    var numberIds by remember { mutableStateOf("") }
    var rangeIds by remember { mutableStateOf("") }
    var paymentTerm by remember { mutableStateOf("7/1") }
    var quantity by remember { mutableStateOf("10") }
    var price by remember { mutableStateOf("0.018") }
    var assignmentIds by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    LaunchedEffect(uid) {
        if (token.isNotBlank()) { loaded = true; return@LaunchedEffect }
        val configRef = db.collection("privateClientApiConfigs").document(uid)
        configRef.get(Source.CACHE)
            .addOnSuccessListener { cached ->
                if (cached.exists()) {
                    token = if (cached.getBoolean("unixsmsEnabled") == true) cached.getString("unixsmsToken").orEmpty() else ""
                    if (token.isNotBlank()) prefs.edit().putString("token", token).apply()
                    loaded = true
                } else {
                    configRef.get(Source.SERVER).addOnSuccessListener { fresh ->
                        token = if (fresh.getBoolean("unixsmsEnabled") == true) fresh.getString("unixsmsToken").orEmpty() else ""
                        if (token.isNotBlank()) prefs.edit().putString("token", token).apply()
                        loaded = true
                    }.addOnFailureListener { loaded = true; notice = it.localizedMessage ?: "Could not load UnixSMS configuration." }
                }
            }.addOnFailureListener {
                configRef.get(Source.SERVER).addOnSuccessListener { fresh ->
                    token = if (fresh.getBoolean("unixsmsEnabled") == true) fresh.getString("unixsmsToken").orEmpty() else ""
                    if (token.isNotBlank()) prefs.edit().putString("token", token).apply()
                    loaded = true
                }.addOnFailureListener { loaded = true; notice = it.localizedMessage ?: "Could not load UnixSMS configuration." }
            }
    }

    fun load(path: String) {
        if (token.isBlank()) { notice = "Add and verify the UnixSMS key in ME > MY BALANCE."; return }
        if (busy) return
        busy = true
        notice = "Loading $selected…"
        scope.launch {
            try {
                val json = unixAdminRequest(token, path)
                result = json.toString(2)
                notice = "UnixSMS $selected loaded successfully."
            } catch (e: Exception) { notice = e.localizedMessage ?: "UnixSMS request failed." }
            finally { busy = false }
        }
    }

    fun write(path: String, body: JSONObject) {
        if (token.isBlank()) { notice = "UnixSMS API key is not connected."; return }
        if (busy) return
        busy = true
        scope.launch {
            try {
                val json = unixAdminRequest(token, path, "POST", body)
                result = json.toString(2)
                notice = "UnixSMS request completed."
            } catch (e: Exception) { notice = e.localizedMessage ?: "UnixSMS request failed." }
            finally { busy = false }
        }
    }

    val sections = listOf("RANGES", "NUMBERS", "CLIENTS", "ALLOCATE", "BULK ALLOCATE", "REVOKE", "CDR", "BALANCE", "ACCOUNTS", "LEDGER", "PAYOUTS", "INVOICES")
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp))
        .border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(20.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("UNIXSMS AGENT MANAGEMENT", color = Color(0xFF071A3D), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(if (!loaded) "Loading saved provider key…" else if (token.isBlank()) "NOT CONNECTED — add key from ME > MY BALANCE" else "CONNECTED • UnixSMS Agent API", color = if (token.isBlank()) Color(0xFFB05B00) else Color(0xFF14804A), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text("AGENT OPERATIONS & REPORTS", color = Color(0xFF526783), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            sections.forEach { section ->
                FilterChip(selected == section, onClick = { selected = section; result = ""; page = 1 }, label = { Text(section, fontSize = 10.sp) })
            }
        }
        if (selected in listOf("RANGES", "NUMBERS", "CLIENTS", "CDR", "LEDGER", "PAYOUTS", "INVOICES")) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { page = (page - 1).coerceAtLeast(1); load(when(selected) {
                    "RANGES" -> "ranges?page=$page&page_size=25"; "NUMBERS" -> "numbers?page=$page&page_size=25"
                    "CLIENTS" -> "clients?page=$page&page_size=25"; "CDR" -> "cdr?page=$page&page_size=25"
                    "LEDGER" -> "billing/ledger?page=$page&page_size=25"; "PAYOUTS" -> "billing/payouts?page=$page&page_size=25"
                    else -> "billing/invoices?page=$page&page_size=25"
                }) }, enabled = !busy && page > 1) { Text("PREVIOUS") }
                OutlinedButton(onClick = { load(when(selected) {
                    "RANGES" -> "ranges?page=$page&page_size=25"; "NUMBERS" -> "numbers?page=$page&page_size=25"
                    "CLIENTS" -> "clients?page=$page&page_size=25"; "CDR" -> "cdr?page=$page&page_size=25"
                    "LEDGER" -> "billing/ledger?page=$page&page_size=25"; "PAYOUTS" -> "billing/payouts?page=$page&page_size=25"
                    else -> "billing/invoices?page=$page&page_size=25"
                }) }, enabled = !busy) { Text("LOAD PAGE $page") }
                OutlinedButton(onClick = {
                    val nextPage = page + 1
                    page = nextPage
                    load(when(selected) {
                        "RANGES" -> "ranges?page=$nextPage&page_size=25"; "NUMBERS" -> "numbers?page=$nextPage&page_size=25"
                        "CLIENTS" -> "clients?page=$nextPage&page_size=25"; "CDR" -> "cdr?page=$nextPage&page_size=25"
                        "LEDGER" -> "billing/ledger?page=$nextPage&page_size=25"; "PAYOUTS" -> "billing/payouts?page=$nextPage&page_size=25"
                        else -> "billing/invoices?page=$nextPage&page_size=25"
                    })
                }, enabled = !busy) { Text("NEXT") }
                OutlinedButton(onClick = { page = 1; load(when(selected) {
                    "RANGES" -> "ranges?page=1&page_size=25"; "NUMBERS" -> "numbers?page=1&page_size=25"
                    "CLIENTS" -> "clients?page=1&page_size=25"; "CDR" -> "cdr?page=1&page_size=25"
                    "LEDGER" -> "billing/ledger?page=1&page_size=25"; "PAYOUTS" -> "billing/payouts?page=1&page_size=25"
                    else -> "billing/invoices?page=1&page_size=25"
                }) }, enabled = !busy) { Text("REFRESH") }
            }
        } else if (selected == "BALANCE" || selected == "ACCOUNTS") {
            Button(onClick = { load(if (selected == "BALANCE") "billing/summary" else "billing/accounts") }, enabled = !busy) { Text("LOAD $selected") }
        }

        if (selected == "ALLOCATE") {
            OutlinedTextField(clientId, { clientId = it }, label = { Text("CLIENT ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(numberIds, { numberIds = it }, label = { Text("NUMBER IDS (comma separated)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(paymentTerm, { paymentTerm = it }, label = { Text("PAYMENT TERM") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(price, { price = it }, label = { Text("CLIENT PRICE PER SMS") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(notes, { notes = it }, label = { Text("NOTES") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val ids = numberIds.split(",").mapNotNull { it.trim().toIntOrNull() }
                val id = clientId.toIntOrNull()
                if (id == null || ids.isEmpty()) notice = "Enter a valid client ID and at least one number ID."
                else write("allocations", JSONObject().put("client_id", id).put("number_ids", JSONArray(ids))
                    .put("payment_term", paymentTerm).put("client_price_per_sms", price.toDoubleOrNull() ?: 0.018).put("notes", notes))
            }, enabled = !busy) { Text("ALLOCATE NUMBERS") }
        } else if (selected == "BULK ALLOCATE") {
            OutlinedTextField(clientId, { clientId = it }, label = { Text("CLIENT IDS (comma separated)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(rangeIds, { rangeIds = it }, label = { Text("RANGE IDS (comma separated)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(quantity, { quantity = it }, label = { Text("QUANTITY PER RANGE") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(paymentTerm, { paymentTerm = it }, label = { Text("PAYMENT TERM") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(price, { price = it }, label = { Text("CLIENT PRICE PER SMS") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val clients = clientId.split(",").mapNotNull { it.trim().toIntOrNull() }
                val ranges = rangeIds.split(",").mapNotNull { it.trim().toIntOrNull() }
                if (clients.isEmpty() || ranges.isEmpty()) notice = "Enter client IDs and range IDs."
                else write("allocations/bulk", JSONObject().put("client_ids", JSONArray(clients)).put("range_ids", JSONArray(ranges))
                    .put("qty_each_range", quantity.toIntOrNull() ?: 1).put("payment_term", paymentTerm)
                    .put("client_price_per_sms", price.toDoubleOrNull() ?: 0.018).put("notes", notes))
            }, enabled = !busy) { Text("RUN BULK ALLOCATION") }
        } else if (selected == "REVOKE") {
            OutlinedTextField(assignmentIds, { assignmentIds = it }, label = { Text("ASSIGNMENT IDS (comma separated)") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val ids = assignmentIds.split(",").mapNotNull { it.trim().toIntOrNull() }
                if (ids.isEmpty()) notice = "Enter assignment IDs."
                else write("allocations/revoke", JSONObject().put("assignment_ids", JSONArray(ids)))
            }, enabled = !busy) { Text("REVOKE ASSIGNMENTS") }
        }
        if (selected in listOf("RANGES", "NUMBERS", "CLIENTS", "CDR", "LEDGER", "PAYOUTS", "INVOICES", "BALANCE", "ACCOUNTS")) {
            Button(onClick = { selected = "ALLOCATE"; result = "" }, enabled = !busy) { Text("SINGLE ALLOCATION") }
            Button(onClick = { selected = "BULK ALLOCATE"; result = "" }, enabled = !busy) { Text("BULK ALLOCATION") }
            Button(onClick = { selected = "REVOKE"; result = "" }, enabled = !busy) { Text("REVOKE ASSIGNMENTS") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(notice, color = Color(0xFF526783), fontSize = 11.sp)
        if (result.isNotBlank()) {
            Text("API RESPONSE", color = Color(0xFF071A3D), fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text(result, color = Color(0xFF233A5C), fontSize = 10.sp, lineHeight = 14.sp)
        }
    }
}
