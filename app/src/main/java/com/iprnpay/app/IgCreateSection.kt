package com.iprnpay.app

import android.content.Context
import android.graphics.Color as AColor
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.RenderProcessGoneDetail
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.webkit.ProfileStore
import androidx.webkit.CustomHeader
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

private val IgNavy = Color(0xFF071A3D)
private val IgBlue = Color(0xFF1459B2)
private val IgGold = Color(0xFFFFC857)
private val IgMuted = Color(0xFF71809A)
private const val IG_HOME = "https://business.facebook.com/"
private const val IG_API = "https://panel.phonyva.com/api/v1/"

private data class IgPreset(val title: String, val ua: String, val language: String, val label: String, val width: Int, val height: Int)
private data class IgTab(val id: String, val profile: String, val preset: IgPreset, val web: WebView)

@Composable
internal fun IgCreateSection(uid: String, isAdmin: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { FirebaseFirestore.getInstance() }
    val prefs = remember(uid) { context.getSharedPreferences("iprn_my_numbers_" + uid, Context.MODE_PRIVATE) }
    val tabs = remember { mutableStateListOf<IgTab>() }
    var active by remember { mutableIntStateOf(0) }
    var presetDialog by remember { mutableStateOf(false) }
    var adminDialog by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf(IG_HOME) }
    var announcement by remember { mutableStateOf("") }
    var numberRows by remember { mutableStateOf<List<Pair<String,String>>>(emptyList()) }
    var selectedNumber by remember { mutableIntStateOf(0) }
    var apiToken by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var smsBody by remember { mutableStateOf("") }
    var loadingNumbers by remember { mutableStateOf(true) }
    var noteDialog by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var hiddenRows by remember { mutableStateOf<List<Pair<String,String>>>(emptyList()) }
    var adminUsers by remember { mutableStateOf<List<Pair<String,String>>>(emptyList()) }
    var urlTargetUid by remember { mutableStateOf<String?>(null) }
    var urlTargetLabel by remember { mutableStateOf("DEFAULT FOR ALL USERS") }
    var urlEditor by remember { mutableStateOf(false) }
    var announcementEditor by remember { mutableStateOf(false) }
    var announcementDraft by remember { mutableStateOf("") }
    var announcementEnabled by remember { mutableStateOf(false) }
    var profileInfo by remember { mutableStateOf("ANDROID PHONE • ENGLISH (US)") }
    var initialUrl by remember(uid) { mutableStateOf(IG_HOME) }
    var urlReady by remember(uid) { mutableStateOf(false) }
    var countryFilter by remember { mutableStateOf("All countries") }
    var countryMenu by remember { mutableStateOf(false) }

    val presets = remember {
        val actual = android.webkit.WebSettings.getDefaultUserAgent(context)
        val targets = listOf(
            "Samsung Galaxy S26 Ultra" to (412 to 915), "Samsung Galaxy S26+" to (412 to 915), "Samsung Galaxy S26" to (384 to 854),
            "Samsung Galaxy S25 Ultra" to (412 to 915), "Samsung Galaxy S25+" to (412 to 915), "Samsung Galaxy S25" to (384 to 854),
            "Samsung Galaxy S24 Ultra" to (412 to 915), "Samsung Galaxy S24+" to (412 to 915), "Samsung Galaxy S24" to (384 to 854),
            "Samsung Galaxy S23 Ultra" to (412 to 915), "Samsung Galaxy S23+" to (412 to 915), "Samsung Galaxy S23" to (384 to 854),
            "Samsung Galaxy S22 Ultra" to (384 to 854), "Samsung Galaxy S22+" to (384 to 854), "Samsung Galaxy S22" to (360 to 780),
            "Samsung Galaxy A56" to (384 to 854), "Samsung Galaxy A55" to (384 to 854), "Samsung Galaxy A54" to (384 to 854),
            "Samsung Galaxy A36" to (384 to 854), "Samsung Galaxy A35" to (384 to 854), "Samsung Galaxy A26" to (384 to 854),
            "Samsung Galaxy A25" to (360 to 800), "Samsung Galaxy A16" to (360 to 800), "Samsung Galaxy A15" to (360 to 800),
            "Google Pixel 10 Pro XL" to (448 to 998), "Google Pixel 10 Pro" to (402 to 894), "Google Pixel 10" to (402 to 894),
            "Google Pixel 9 Pro XL" to (448 to 998), "Google Pixel 9 Pro" to (402 to 874), "Google Pixel 9" to (402 to 874),
            "Google Pixel 8 Pro" to (448 to 998), "Google Pixel 8" to (412 to 915), "Google Pixel 7 Pro" to (412 to 892), "Google Pixel 7" to (412 to 915),
            "OnePlus 13" to (412 to 919), "OnePlus 12" to (412 to 919), "OnePlus 12R" to (412 to 919), "OnePlus 11" to (412 to 919),
            "OnePlus Nord 4" to (412 to 919), "OnePlus Nord CE4" to (384 to 854),
            "Xiaomi 15 Ultra" to (393 to 873), "Xiaomi 15" to (393 to 873), "Xiaomi 14 Ultra" to (393 to 873), "Xiaomi 14" to (393 to 873),
            "Redmi Note 14 Pro+" to (393 to 873), "Redmi Note 14 Pro" to (393 to 873), "Redmi Note 13 Pro+" to (393 to 873),
            "Redmi Note 13 Pro" to (393 to 873), "POCO F7 Pro" to (393 to 873), "POCO X7 Pro" to (393 to 873),
            "Motorola Edge 60 Pro" to (412 to 915), "Motorola Edge 50 Pro" to (412 to 915), "Motorola Moto G85" to (393 to 873),
            "Nothing Phone (3)" to (412 to 915), "Nothing Phone (2a)" to (412 to 915), "Vivo X200 Pro" to (393 to 873),
            "Vivo V50" to (393 to 873), "OPPO Find X8 Pro" to (412 to 915), "OPPO Reno 13 Pro" to (393 to 873),
            "Realme GT 7 Pro" to (393 to 873), "Realme 14 Pro+" to (393 to 873)
        )
        val devices = targets.map { (name,size) ->
            val model = name.replace(Regex("[^A-Za-z0-9 ]"), "").trim().replace(Regex("\\s+"), "_")
            val match = Regex("Android\\s+[0-9.]+;\\s*").find(actual)
            val ua = if(match != null) actual.replaceRange(match.range,match.value+model+"; ") else actual
            IgPreset(name,ua,"en-US,en;q=0.9","English (US)",size.first,size.second)
        }
        devices + listOf(
            IgPreset("Android Phone • Compact",actual,"en-US,en;q=0.9","English (US)",360,800),
            IgPreset("Android Phone • Standard",actual,"en-US,en;q=0.9","English (US)",390,844),
            IgPreset("Android Phone • Large",actual,"en-US,en;q=0.9","English (US)",430,932),
            IgPreset("Android Tablet • 7 inch",actual,"en-US,en;q=0.9","English (US)",600,960),
            IgPreset("Android Tablet • 10 inch",actual,"en-US,en;q=0.9","English (US)",800,1280),
            IgPreset("Android Tablet • Landscape",actual,"en-US,en;q=0.9","English (US)",1280,800),
            IgPreset("Desktop Responsive • 1024",actual,"en-US,en;q=0.9","English (US)",1024,800),
            IgPreset("Desktop Responsive • 1366",actual,"en-US,en;q=0.9","English (US)",1366,900),
            IgPreset("Language Test • Hindi",actual,"hi-IN,hi;q=0.9,en;q=0.8","Hindi",390,844),
            IgPreset("Language Test • English UK",actual,"en-GB,en;q=0.9","English (UK)",390,844),
            IgPreset("Language Test • English US",actual,"en-US,en;q=0.9","English (US)",390,844)
        )
    }

    fun createWeb(profileName: String, p: IgPreset, url: String = IG_HOME): WebView {
        val view = WebView(context)
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            view.destroy()
            throw IllegalStateException("Update Android System WebView to support isolated profiles.")
        }
        ProfileStore.getInstance().getOrCreateProfile(profileName)
        WebViewCompat.setProfile(view, profileName)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.CUSTOM_REQUEST_HEADERS)) {
            try {
                val profile = ProfileStore.getInstance().getProfile(profileName)
                profile?.clearCustomHeader("Accept-Language")
                profile?.addCustomHeader(CustomHeader("Accept-Language",p.language,setOf("https://*/*","http://*/*")))
            } catch (_: Exception) { }
        }
        view.setBackgroundColor(AColor.WHITE)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.databaseEnabled = true
        view.settings.loadsImagesAutomatically = true
        view.settings.javaScriptCanOpenWindowsAutomatically = false
        view.settings.setSupportMultipleWindows(false)
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.userAgentString = p.ua
        view.webChromeClient = WebChromeClient()
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme.orEmpty()
                return !(scheme.equals("https",true) || scheme.equals("http",true)) || request.url.host.isNullOrBlank()
            }
            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(v: WebView, raw: String): Boolean =
                !(raw.startsWith("https://",true) || raw.startsWith("http://",true))
            override fun onRenderProcessGone(v: WebView, detail: RenderProcessGoneDetail): Boolean {
                val index = tabs.indexOfFirst { it.web === v }
                if (index >= 0) {
                    val old = tabs[index]
                    try {
                        val replacement = createWeb(old.profile, old.preset, IG_HOME)
                        tabs[index] = old.copy(web = replacement)
                        notice = "Browser tab recovered after a WebView error."
                    } catch (e: Exception) { notice = e.localizedMessage ?: "Browser recovery failed." }
                }
                return true
            }
        }
        view.loadUrl(url)
        return view
    }

    fun addTab() {
        if (tabs.size >= 10) { notice = "Maximum 10 tabs reached."; return }
        try {
            val p = presets.first()
            val profile = "ipr_ig_" + UUID.randomUUID().toString()
            val id = UUID.randomUUID().toString()
            tabs.add(IgTab(id,profile,p,createWeb(profile,p,initialUrl)))
            active = tabs.lastIndex
            notice = ""
        } catch (e: Exception) { notice = e.localizedMessage ?: "Could not create browser tab." }
    }

    fun loadNumbers() {
        loadingNumbers = true
        val cached = try {
            val arr = org.json.JSONArray(prefs.getString("numbers","[]"))
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val n = o.optString("number")
                if (n.isBlank()) null else Pair(o.optString("country"),n)
            }
        } catch (_: Exception) { emptyList() }
        scope.launch {
            var hidden = emptySet<String>()
            try {
                val snap = db.collection("users").document(uid).collection("myNumbersData").get(Source.CACHE).awaitQueryCompat()
                hidden = snap.documents.filter { it.getBoolean("hidden") == true }.map { it.id }.toSet()
            } catch (_: Exception) { }
            numberRows = cached.filter { pair ->
                val id = android.util.Base64.encodeToString(pair.second.toByteArray(Charsets.UTF_8),android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
                id !in hidden
            }
            try {
                val config = db.collection("privateClientApiConfigs").document(uid).get(Source.CACHE).awaitCompat()
                apiToken = if (config.getBoolean("enabled") == true) config.getString("token").orEmpty() else ""
            } catch (_: Exception) { }
            if (apiToken.isBlank()) {
                try {
                    val config = db.collection("privateClientApiConfigs").document(uid).get().awaitCompat()
                    apiToken = if (config.getBoolean("enabled") == true) config.getString("token").orEmpty() else ""
                } catch (_: Exception) { }
            }
            if (apiToken.isNotBlank()) {
                try {
                    val fresh = fetchIgNumbers(apiToken)
                    val all = (cached + fresh).distinctBy { it.second }
                    numberRows = all.filter { numberDocId(it.second) !in hidden }
                    hiddenRows = all.filter { numberDocId(it.second) in hidden }
                    val arr = org.json.JSONArray()
                    all.forEach { pair -> arr.put(org.json.JSONObject().put("country",pair.first).put("number",pair.second)) }
                    prefs.edit().putString("numbers",arr.toString()).apply()
                } catch (e: Exception) { notice = e.localizedMessage ?: "Could not load numbers." }
            }
            selectedNumber = selectedNumber.coerceIn(0,(numberRows.size-1).coerceAtLeast(0))
            loadingNumbers = false
        }
    }

    fun fetchOtp() {
        val number = numberRows.getOrNull(selectedNumber)?.second ?: return
        if (apiToken.isBlank()) return
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val c = (URL(IG_API + "sms?limit=50").openConnection() as HttpURLConnection).apply {
                        connectTimeout=10000; readTimeout=15000
                        setRequestProperty("Authorization","Bearer " + apiToken)
                        setRequestProperty("Accept","application/json")
                    }
                    try {
                        val code=c.responseCode
                        val body=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
                        if(code !in 200..299) throw IllegalStateException("Messages API HTTP " + code)
                        val data=org.json.JSONObject(body).optJSONArray("data") ?: org.json.JSONArray()
                        val digits=number.filter { it.isDigit() }
                        var found: Pair<String,String>? = null
                        for(i in 0 until data.length()) {
                            val o=data.optJSONObject(i) ?: continue
                            val sender=listOf("sender","from","number","phone","phone_number","to").firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotBlank() && it!="null" } }.orEmpty()
                            val msg=listOf("message","body","text","content","sms").firstNotNullOfOrNull { k -> o.optString(k).takeIf { it.isNotBlank() && it!="null" } }.orEmpty()
                            val senderDigits=sender.filter { it.isDigit() }
                            if(senderDigits.isNotBlank() && !senderDigits.endsWith(digits.takeLast(8)) && !digits.endsWith(senderDigits.takeLast(8))) continue
                            val codeOtp=Regex("(?<!\\d)\\d{4,8}(?!\\d)").find(msg)?.value ?: continue
                            found=Pair(codeOtp,msg); break
                        }
                        found
                    } finally { c.disconnect() }
                }
                if(result!=null) { otp=result.first; smsBody=result.second }
                else { otp=""; smsBody="Waiting for a new message…" }
            } catch(e:Exception) { if(smsBody.isBlank()) smsBody=e.localizedMessage ?: "Waiting for message API…" }
        }
    }

    LaunchedEffect(uid) {
        loadNumbers()
        try {
            val user = db.collection("users").document(uid).get(Source.CACHE).awaitCompat()
            val personal = user.getString("igCreateUrl").orEmpty()
            if (personal.isNotBlank()) initialUrl = personal
            else {
                val global = db.collection("appConfig").document("igCreateUrl").get(Source.CACHE).awaitCompat()
                initialUrl = global.getString("url")?.takeIf { it.isNotBlank() } ?: IG_HOME
            }
        } catch (_: Exception) {
            try {
                val user = db.collection("users").document(uid).get().awaitCompat()
                val personal = user.getString("igCreateUrl").orEmpty()
                if (personal.isNotBlank()) initialUrl = personal
                else {
                    val global = db.collection("appConfig").document("igCreateUrl").get().awaitCompat()
                    initialUrl = global.getString("url")?.takeIf { it.isNotBlank() } ?: IG_HOME
                }
            } catch (_: Exception) { initialUrl = IG_HOME }
        }
        try {
            val c=db.collection("appConfig").document("igCreateAnnouncement").get(Source.CACHE).awaitCompat()
            announcementEnabled = c.getBoolean("enabled") == true
            if(announcementEnabled) announcement=c.getString("message").orEmpty()
        } catch (_:Exception) { }
    }
    LaunchedEffect(numberRows,selectedNumber,apiToken) {
        if(numberRows.isNotEmpty() && apiToken.isNotBlank()) {
            fetchOtp()
            while(isActive) { delay(12000); fetchOtp() }
        }
    }
    LaunchedEffect(urlReady) { if(urlReady && tabs.isEmpty()) addTab() }
    DisposableEffect(Unit) { onDispose { tabs.forEach { it.web.stopLoading(); it.web.destroy() } } }

    Column(Modifier.fillMaxSize().background(Color(0xFFF2F5FB))) {
        Row(Modifier.fillMaxWidth().background(IgNavy).padding(horizontal=10.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("GORU IG CREATE",color=Color.White,fontWeight=FontWeight.ExtraBold,fontSize=15.sp,modifier=Modifier.weight(1f))
            Text("10 TABS",color=IgGold,fontWeight=FontWeight.Bold,fontSize=9.sp)
            Box {
                IconButton(onClick={menuOpen=true},modifier=Modifier.size(34.dp)) { Icon(Icons.Default.MoreVert,"More options",tint=Color.White) }
                DropdownMenu(expanded=menuOpen,onDismissRequest={menuOpen=false}) {
                    DropdownMenuItem(text={Text("Browser profile")},onClick={menuOpen=false; presetDialog=true})
                    DropdownMenuItem(text={Text("Rotate viewport")},onClick={
                        menuOpen=false
                        tabs.getOrNull(active)?.let { t ->
                            val p=t.preset.copy(width=t.preset.height,height=t.preset.width)
                            val nw=createWeb(t.profile,p,t.web.url ?: IG_HOME)
                            t.web.destroy(); tabs[active]=t.copy(preset=p,web=nw)
                            profileInfo=p.title+" • "+p.label+" • ID "+t.profile.takeLast(8)
                        }
                    })
                    DropdownMenuItem(text={Text("Reset this tab's data")},onClick={
                        menuOpen=false
                        tabs.getOrNull(active)?.let { t ->
                            try {
                                val profile=ProfileStore.getInstance().getProfile(t.profile)
                                profile?.cookieManager?.removeAllCookies(null); profile?.cookieManager?.flush()
                                profile?.webStorage?.deleteAllData()
                                t.web.clearCache(true); t.web.clearHistory(); t.web.clearFormData(); t.web.loadUrl(IG_HOME)
                            } catch(e:Exception) { notice=e.localizedMessage ?: "Reset failed." }
                        }
                    })
                    DropdownMenuItem(text={Text("Device detection report")},onClick={
                        menuOpen=false
                        tabs.getOrNull(active)?.web?.evaluateJavascript("(function(){return JSON.stringify({userAgent:navigator.userAgent,language:navigator.language,screen:[screen.width,screen.height],viewport:[innerWidth,innerHeight],timezone:Intl.DateTimeFormat().resolvedOptions().timeZone})})()") { notice=it ?: "No report returned." }
                    })
                    DropdownMenuItem(text={Text("Open REAL PROXY")},onClick={
                        menuOpen=false
                        try {
                            val intent=context.packageManager.getLaunchIntentForPackage("com.realproxy.connect")
                            if(intent!=null) context.startActivity(intent) else notice="REAL PROXY is not installed."
                        } catch (_:Exception) { notice="Could not open REAL PROXY." }
                    })
                    if(isAdmin) {
                        DropdownMenuItem(text={Text("Manage webpage URLs")},onClick={
                            menuOpen=false
                            scope.launch {
                                try {
                                    val docs=db.collection("users").get().awaitQueryCompat().documents
                                    adminUsers=docs.filter { it.id!=uid && it.getString("role")!="admin" }
                                        .map { it.id to (it.getString("name") ?: it.getString("displayName") ?: it.getString("email") ?: it.id) }
                                    urlTargetUid=null; urlTargetLabel="DEFAULT FOR ALL USERS"; urlInput=IG_HOME; urlEditor=true
                                } catch(e:Exception) { notice=e.localizedMessage ?: "Could not load users." }
                            }
                        })
                        DropdownMenuItem(text={Text("Announcement settings")},onClick={
                            menuOpen=false
                            scope.launch {
                                try {
                                    val doc=db.collection("appConfig").document("igCreateAnnouncement").get().awaitCompat()
                                    announcementDraft=doc.getString("message").orEmpty()
                                    announcementEnabled=doc.getBoolean("enabled")==true
                                } catch (_:Exception) { announcementDraft=""; announcementEnabled=false }
                                announcementEditor=true
                            }
                        })
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF49318A)).padding(horizontal=9.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("PROXY FOR RECEIVE OTP",color=Color.White,fontSize=10.sp,fontWeight=FontWeight.ExtraBold,modifier=Modifier.weight(1f))
            Text("BUY PROXY FROM",color=IgGold,fontSize=9.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://play.google.com/store/search?q=proxy&c=apps"))) } catch (_:Exception) { notice="Could not open proxy options." }
            }.padding(horizontal=5.dp,vertical=4.dp))
            Text("🧰",fontSize=15.sp)
        }
        if(announcementEnabled && announcement.isNotBlank()) Text(announcement,color=Color.White,fontSize=10.sp,fontWeight=FontWeight.SemiBold,
            modifier=Modifier.fillMaxWidth().background(Color(0xFF583A91)).padding(horizontal=9.dp,vertical=4.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
        Text(profileInfo,color=Color(0xFFDAE9FF),fontSize=8.sp,fontWeight=FontWeight.Bold,
            modifier=Modifier.fillMaxWidth().background(Color(0xFF123B77)).padding(horizontal=9.dp,vertical=3.dp),maxLines=1,overflow=TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth().background(Color(0xFF102C57)).horizontalScroll(rememberScrollState()).padding(3.dp),verticalAlignment=Alignment.CenterVertically) {
            tabs.forEachIndexed { i,t ->
                Row(Modifier.padding(end=4.dp).background(if(i==active) Color(0xFF168BC8) else Color(0xFF354E78),RoundedCornerShape(6.dp)),verticalAlignment=Alignment.CenterVertically) {
                    Text("TAB "+(i+1),color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable { active=i }.padding(horizontal=8.dp,vertical=6.dp))
                    Text("×",color=Color(0xFFFFB6C1),fontSize=14.sp,modifier=Modifier.clickable {
                        if(tabs.size>1) { t.web.destroy(); tabs.removeAt(i); active=active.coerceAtMost(tabs.lastIndex) }
                    }.padding(horizontal=5.dp))
                }
            }
            Text("+",color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable { addTab() }.padding(horizontal=9.dp,vertical=1.dp))
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF123B77)).padding(horizontal=5.dp,vertical=0.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick={tabs.getOrNull(active)?.web?.let { if(it.canGoBack()) it.goBack() }},modifier=Modifier.size(34.dp)) { Icon(Icons.Default.ArrowBack,null,tint=Color.White) }
            IconButton(onClick={tabs.getOrNull(active)?.web?.let { if(it.canGoForward()) it.goForward() }},modifier=Modifier.size(34.dp)) { Icon(Icons.Default.ArrowForward,null,tint=Color.White) }
            IconButton(onClick={tabs.getOrNull(active)?.web?.reload()},modifier=Modifier.size(34.dp)) { Icon(Icons.Default.Refresh,null,tint=Color.White) }
            Spacer(Modifier.weight(1f))
        }
        Box(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
            tabs.getOrNull(active)?.let { selected -> key(selected.id) { AndroidView(factory={selected.web},modifier=Modifier.fillMaxSize()) } }
            if(tabs.isEmpty()) Text("Opening browser…",modifier=Modifier.align(Alignment.Center),color=IgMuted)
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF0D2D58)).padding(horizontal=5.dp,vertical=4.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f).background(Color(0xFF155B9D),RoundedCornerShape(7.dp)).padding(horizontal=7.dp,vertical=5.dp)) {
                Text("PHONE NUMBER",color=Color(0xFFDAE9FF),fontSize=8.sp,fontWeight=FontWeight.Bold)
                Text(numberRows.getOrNull(selectedNumber)?.second ?: if(loadingNumbers) "Loading…" else "No visible number",color=Color.White,fontSize=11.sp,fontWeight=FontWeight.ExtraBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("NEXT",color=IgGold,fontSize=9.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                        val filtered=numberRows.filter { countryFilter=="All countries" || it.first.equals(countryFilter,true) }
                        if(filtered.isNotEmpty()) {
                            val next=filtered.indexOfFirst { it.second==numberRows.getOrNull(selectedNumber)?.second }
                            val target=filtered[(next+1).mod(filtered.size)]
                            selectedNumber=numberRows.indexOfFirst { it.second==target.second }.coerceAtLeast(0)
                        }
                    })
                    Spacer(Modifier.width(10.dp))
                    Text("COPY",color=Color.White,fontSize=9.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                        numberRows.getOrNull(selectedNumber)?.second?.let { n -> val cm=context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager; cm.setPrimaryClip(android.content.ClipData.newPlainText("Phone number",n)) }
                    })
                    Spacer(Modifier.width(10.dp))
                    Text("HIDE",color=Color(0xFFFFC0C0),fontSize=9.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                        val n=numberRows.getOrNull(selectedNumber)?.second
                        if(n!=null) db.collection("users").document(uid).collection("myNumbersData").document(numberDocId(n))
                            .set(mapOf("hidden" to true,"updatedAt" to FieldValue.serverTimestamp()),SetOptions.merge())
                            .addOnSuccessListener {
                                hiddenRows=hiddenRows+numberRows[selectedNumber]
                                numberRows=numberRows.filterNot { it.second==n }
                                selectedNumber=selectedNumber.coerceIn(0,(numberRows.size-1).coerceAtLeast(0))
                                notice="Number hidden."
                            }.addOnFailureListener { notice=it.localizedMessage ?: "Could not hide number." }
                    })
                }
            }
            Column(Modifier.weight(1f).background(Color(0xFF513A91),RoundedCornerShape(7.dp)).padding(horizontal=7.dp,vertical=5.dp)) {
                Text("LIVE OTP",color=Color(0xFFE9DCFF),fontSize=8.sp,fontWeight=FontWeight.Bold)
                Text(otp.ifBlank { "WAITING…" },color=if(otp.isBlank()) Color(0xFFFFD77A) else Color(0xFF8CFFC1),fontSize=12.sp,fontWeight=FontWeight.ExtraBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("AUTO TRACK",color=Color.White,fontSize=8.sp,fontWeight=FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text("COPY",color=IgGold,fontSize=9.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                        if(otp.isNotBlank()) { val cm=context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager; cm.setPrimaryClip(android.content.ClipData.newPlainText("OTP",otp)) }
                    })
                }
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF0D2D58)).padding(horizontal=5.dp,vertical=2.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            Text(if(showHidden) "HIDDEN NUMBERS ("+hiddenRows.size+")" else "VISIBLE NUMBERS ("+numberRows.size+")",color=Color.White,fontSize=9.sp,fontWeight=FontWeight.Bold,
                modifier=Modifier.clickable { showHidden=!showHidden }.padding(4.dp))
            Box {
                Text("COUNTRY ▾",color=IgGold,fontSize=9.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable { countryMenu=true }.padding(4.dp))
                DropdownMenu(expanded=countryMenu,onDismissRequest={countryMenu=false}) {
                    val countries=numberRows.map { it.first }.filter { it.isNotBlank() }.distinct().sorted()
                    DropdownMenuItem(text={Text("All countries")},onClick={countryFilter="All countries";countryMenu=false})
                    countries.forEach { country -> DropdownMenuItem(text={Text(country)},onClick={
                        countryFilter=country
                        val first=numberRows.indexOfFirst { it.first.equals(country,true) }
                        if(first>=0) selectedNumber=first
                        countryMenu=false
                    }) }
                }
            }
            Text("REFRESH",color=IgGold,fontSize=9.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable { loadNumbers() }.padding(4.dp))
        }
        Row(Modifier.fillMaxWidth().background(Color(0xFF075B8C)).padding(horizontal=3.dp,vertical=3.dp),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
            Text("PROFILE",color=Color.White,fontSize=8.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable { presetDialog=true }.padding(horizontal=3.dp,vertical=5.dp))
            Text("RESET DATA",color=Color.White,fontSize=8.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                tabs.getOrNull(active)?.let { t ->
                    try {
                        val profile=ProfileStore.getInstance().getProfile(t.profile)
                        profile?.cookieManager?.removeAllCookies(null); profile?.cookieManager?.flush()
                        profile?.webStorage?.deleteAllData()
                        t.web.clearCache(true); t.web.clearHistory(); t.web.clearFormData(); t.web.loadUrl(IG_HOME)
                        notice="This tab's browser data reset."
                    } catch(e:Exception) { notice=e.localizedMessage ?: "Reset failed." }
                }
            }.padding(horizontal=3.dp,vertical=5.dp))
            Text("ZOOM",color=IgGold,fontSize=8.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                tabs.getOrNull(active)?.web?.let { it.settings.textZoom=if(it.settings.textZoom>=125) 100 else 125; notice="Page text zoom: "+it.settings.textZoom+"%." }
            }.padding(horizontal=3.dp,vertical=5.dp))
            Text("ROTATE",color=Color.White,fontSize=8.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                tabs.getOrNull(active)?.let { t ->
                    val p=t.preset.copy(width=t.preset.height,height=t.preset.width)
                    val nw=createWeb(t.profile,p,t.web.url ?: IG_HOME)
                    t.web.destroy(); tabs[active]=t.copy(preset=p,web=nw)
                    profileInfo=p.title+" • "+p.label+" • ID "+t.profile.takeLast(8)
                }
            }.padding(horizontal=3.dp,vertical=5.dp))
            Text("DETECT",color=Color.White,fontSize=8.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                tabs.getOrNull(active)?.web?.evaluateJavascript("(function(){return JSON.stringify({userAgent:navigator.userAgent,language:navigator.language,screen:[screen.width,screen.height],viewport:[innerWidth,innerHeight],timezone:Intl.DateTimeFormat().resolvedOptions().timeZone})})()") { notice=it ?: "No report returned." }
            }.padding(horizontal=3.dp,vertical=5.dp))
            Text("PROXY",color=IgGold,fontSize=8.sp,fontWeight=FontWeight.Bold,modifier=Modifier.clickable {
                try {
                    val intent=context.packageManager.getLaunchIntentForPackage("com.realproxy.connect")
                    if(intent!=null) context.startActivity(intent) else notice="REAL PROXY is not installed."
                } catch (_:Exception) { notice="Could not open REAL PROXY." }
            }.padding(horizontal=3.dp,vertical=5.dp))
        }
        if(notice.isNotBlank()) Text(notice,color=IgMuted,fontSize=9.sp,modifier=Modifier.fillMaxWidth().background(Color.White).padding(4.dp),maxLines=2)
    }

    if(presetDialog) AlertDialog(onDismissRequest={presetDialog=false},title={Text("DEVICE & LANGUAGE PROFILE")},
        text={Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState())) {
            presets.forEach { p -> Text(p.title + " • " + p.label + " • " + p.width + "×" + p.height,modifier=Modifier.fillMaxWidth().clickable {
                val t=tabs.getOrNull(active)
                if(t!=null) {
                    val nw=createWeb(t.profile,p,t.web.url ?: IG_HOME)
                    t.web.destroy(); tabs[active]=t.copy(preset=p,web=nw)
                    profileInfo=p.title+" • "+p.label+" • ID "+t.profile.takeLast(8)
                }
                presetDialog=false
            }.padding(vertical=9.dp),color=IgNavy,fontSize=13.sp) }
        }},confirmButton={TextButton(onClick={presetDialog=false}){Text("CLOSE")}})

    if(noteDialog) AlertDialog(onDismissRequest={noteDialog=false},title={Text("NUMBER NOTE")},
        text={OutlinedTextField(noteText,{noteText=it},label={Text("Personal note")},minLines=3)},
        confirmButton={TextButton(onClick={
            val n=numberRows.getOrNull(selectedNumber)?.second
            if(n!=null) {
                val id=android.util.Base64.encodeToString(n.toByteArray(Charsets.UTF_8),android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
                val ref=db.collection("users").document(uid).collection("myNumbersData").document(id)
                val v=noteText.trim()
                val update=if(v.isBlank()) mapOf("note" to FieldValue.delete(),"updatedAt" to FieldValue.serverTimestamp()) else mapOf("note" to v,"updatedAt" to FieldValue.serverTimestamp())
                ref.set(update,SetOptions.merge()).addOnFailureListener { notice=it.localizedMessage ?: "Could not save note." }
            }
            noteDialog=false
        }){Text("SAVE")}},dismissButton={TextButton(onClick={noteDialog=false}){Text("CANCEL")}})

    if(urlEditor) AlertDialog(onDismissRequest={urlEditor=false},title={Text("IG CREATE URL MANAGER")},
        text={Column(Modifier.heightIn(max=360.dp).verticalScroll(rememberScrollState())) {
            Text(urlTargetLabel,color=IgBlue,fontWeight=FontWeight.Bold)
            OutlinedTextField(urlInput,{urlInput=it},label={Text("HTTP / HTTPS webpage URL")},singleLine=true,modifier=Modifier.fillMaxWidth())
            Text("Select a user to set an individual webpage:",fontSize=11.sp,color=IgMuted)
            adminUsers.forEach { (id,name) -> Text(name,modifier=Modifier.fillMaxWidth().clickable {
                urlTargetUid=id; urlTargetLabel=name
                scope.launch { try { urlInput=db.collection("users").document(id).get().awaitCompat().getString("igCreateUrl").orEmpty() } catch (_:Exception) { urlInput="" } }
            }.padding(vertical=7.dp),color=IgNavy,fontSize=12.sp) }
        }},
        confirmButton={TextButton(onClick={
            val u=urlInput.trim()
            if(!u.startsWith("https://") && !u.startsWith("http://")) notice="Enter a valid HTTP or HTTPS URL."
            else {
                val ref=if(urlTargetUid==null) db.collection("appConfig").document("igCreateUrl") else db.collection("users").document(urlTargetUid!!)
                val data=if(urlTargetUid==null) mapOf("url" to u,"updatedAt" to FieldValue.serverTimestamp()) else mapOf("igCreateUrl" to u,"igCreateUrlUpdatedAt" to FieldValue.serverTimestamp())
                ref.set(data,SetOptions.merge()).addOnSuccessListener { notice="Webpage saved for "+urlTargetLabel }
                    .addOnFailureListener { notice=it.localizedMessage ?: "Could not save webpage." }
            }
            urlEditor=false
        }){Text("SAVE URL")}},
        dismissButton={Row {
            TextButton(onClick={
                val id=urlTargetUid
                if(id==null) notice="Choose a user to reset their URL."
                else db.collection("users").document(id).update("igCreateUrl",FieldValue.delete(),"igCreateUrlUpdatedAt",FieldValue.serverTimestamp())
                    .addOnSuccessListener { notice="User reset to global default." }
                    .addOnFailureListener { notice=it.localizedMessage ?: "Could not reset URL." }
                urlEditor=false
            }){Text("RESET USER")}
            TextButton(onClick={urlEditor=false}){Text("CLOSE")}
        }})
    if(announcementEditor) AlertDialog(onDismissRequest={announcementEditor=false},title={Text("IG CREATE ANNOUNCEMENT")},
        text={Column {
            OutlinedTextField(announcementDraft,{announcementDraft=it},label={Text("Announcement text")},minLines=2,maxLines=4)
            Row(verticalAlignment=Alignment.CenterVertically) {
                Checkbox(checked=announcementEnabled,onCheckedChange={announcementEnabled=it})
                Text("Announcement belt enabled")
            }
        }},
        confirmButton={TextButton(onClick={
            val msg=announcementDraft.trim()
            if(announcementEnabled && msg.isBlank()) notice="Enter announcement text."
            else db.collection("appConfig").document("igCreateAnnouncement").set(mapOf("message" to msg,"enabled" to announcementEnabled,"updatedAt" to FieldValue.serverTimestamp()),SetOptions.merge())
                .addOnSuccessListener { announcement=msg; notice="Announcement settings saved." }
                .addOnFailureListener { notice=it.localizedMessage ?: "Announcement save failed." }
            announcementEditor=false
        }){Text("PUBLISH / SAVE")}},
        dismissButton={TextButton(onClick={
            db.collection("appConfig").document("igCreateAnnouncement").set(mapOf("enabled" to false,"updatedAt" to FieldValue.serverTimestamp()),SetOptions.merge())
                .addOnSuccessListener { announcementEnabled=false; announcement=""; notice="Announcement unpublished." }
            announcementEditor=false
        }){Text("UNPUBLISH")}})
    if(adminDialog) AlertDialog(onDismissRequest={adminDialog=false},title={Text("DEFAULT IG CREATE WEBPAGE")},
        text={OutlinedTextField(urlInput,{urlInput=it},label={Text("HTTPS webpage URL")},singleLine=true)},
        confirmButton={TextButton(onClick={
            val u=urlInput.trim()
            if(u.startsWith("https://") || u.startsWith("http://")) db.collection("appConfig").document("igCreateUrl").set(mapOf("url" to u,"updatedAt" to FieldValue.serverTimestamp()),SetOptions.merge()).addOnSuccessListener { notice="Default webpage saved." }
            else notice="Enter a valid HTTP or HTTPS URL."
            adminDialog=false
        }){Text("SAVE")}},dismissButton={TextButton(onClick={adminDialog=false}){Text("CANCEL")}})
}

private fun numberDocId(number: String): String =
    android.util.Base64.encodeToString(number.toByteArray(Charsets.UTF_8),
        android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)

private suspend fun fetchIgNumbers(token: String): List<Pair<String,String>> = withContext(Dispatchers.IO) {
    val out=linkedMapOf<String,String>()
    var page=1
    while(page<=5) {
        val c=(URL(IG_API+"numbers?limit=100&page="+page).openConnection() as HttpURLConnection).apply {
            connectTimeout=12000;readTimeout=18000;setRequestProperty("Authorization","Bearer "+token);setRequestProperty("Accept","application/json")
        }
        val body=try {
            val code=c.responseCode
            val text=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
            if(code !in 200..299) throw IllegalStateException("Numbers API HTTP "+code)
            text
        } finally { c.disconnect() }
        val data=org.json.JSONObject(body).optJSONArray("data") ?: org.json.JSONArray()
        if(data.length()==0) break
        for(i in 0 until data.length()) {
            val o=data.optJSONObject(i) ?: continue
            val n=listOf("number","phone_number","phone","mobile","msisdn").firstNotNullOfOrNull { k->o.optString(k).takeIf{it.isNotBlank()&&it!="null"} } ?: continue
            val country=listOf("country","country_name","country_code").firstNotNullOfOrNull { k->o.optString(k).takeIf{it.isNotBlank()&&it!="null"} }.orEmpty()
            out[n]=country
        }
        if(data.length()<100) break
        page++
    }
    out.map { (n,country)->Pair(country,n) }
}

private suspend fun com.google.android.gms.tasks.Task<com.google.firebase.firestore.DocumentSnapshot>.awaitCompat(): com.google.firebase.firestore.DocumentSnapshot =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if(cont.isActive) cont.resume(it, null) }
        addOnFailureListener { if(cont.isActive) cont.resumeWith(Result.failure(it)) }
    }

private suspend fun com.google.android.gms.tasks.Task<com.google.firebase.firestore.QuerySnapshot>.awaitQueryCompat(): com.google.firebase.firestore.QuerySnapshot =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addOnSuccessListener { if(cont.isActive) cont.resume(it, null) }
        addOnFailureListener { if(cont.isActive) cont.resumeWith(Result.failure(it)) }
    }
