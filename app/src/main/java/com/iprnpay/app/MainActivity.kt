package com.iprnpay.app

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.FirebaseApp
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Navy = Color(0xFF071A3D)
private val DeepBlue = Color(0xFF0A2858)
private val Blue = Color(0xFF1459B2)
private val Gold = Color(0xFFFFC857)
private val Pale = Color(0xFFF2F5FB)
private val Muted = Color(0xFF71809A)
private const val DESKTOP_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"

private fun configurePanelWebView(view: WebView, desktopMode: Boolean) {
    val mobileUserAgent = WebSettings.getDefaultUserAgent(view.context)
    val chromeVersion = Regex("Chrome/[0-9.]+").find(mobileUserAgent)?.value ?: "Chrome/120.0.0.0"
    val desktopUserAgent = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chromeVersion Safari/537.36"
    view.setBackgroundColor(android.graphics.Color.WHITE)
    view.isFocusable = true
    view.isFocusableInTouchMode = true
    view.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
    view.overScrollMode = android.view.View.OVER_SCROLL_NEVER
    view.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        databaseEnabled = true
        loadsImagesAutomatically = true
        useWideViewPort = true
        loadWithOverviewMode = true
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        if (android.os.Build.VERSION.SDK_INT >= 26) safeBrowsingEnabled = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        textZoom = 100
        userAgentString = if (desktopMode) desktopUserAgent else mobileUserAgent
    }
}
private val auth by lazy { FirebaseAuth.getInstance() }
// Firestore Android keeps a persistent on-device disk cache by default.
// Cache-first screens use Source.CACHE; manual refreshes use Source.SERVER.
private val db by lazy { FirebaseFirestore.getInstance() }

private var lastPresenceState: Pair<String, Boolean>? = null

private fun updatePresence(online: Boolean) {
    val uid = auth.currentUser?.uid ?: return
    val nextState = uid to online
    if (lastPresenceState == nextState) return
    lastPresenceState = nextState
    db.collection("presence").document(uid).set(
        mapOf("online" to online, "lastSeen" to FieldValue.serverTimestamp())
    )
}

class MainActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        updatePresence(true)
    }

    override fun onStop() {
        updatePresence(false)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = android.graphics.Color.rgb(7, 26, 61)
        window.navigationBarColor = android.graphics.Color.rgb(7, 26, 61)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContent { IprnPayApp() }
    }
}

private enum class Screen { LOGIN, REQUEST, DASHBOARD, USERS }
private data class PanelSite(val id: String, val name: String, val url: String, val locked: Boolean, val isDefault: Boolean)
private data class PanelUser(val uid: String, val name: String, val email: String)
private data class AccountRequest(val id: String, val name: String, val mobile: String, val email: String, val message: String, val status: String)
private data class WithdrawalRecord(val id: String, val userId: String, val userName: String, val amount: Double, val currency: String, val paymentAddress: String, val status: String, val createdAt: com.google.firebase.Timestamp?)

@Composable
private fun IprnPayApp() {
    val appContext = LocalContext.current
    val appPrefs = remember { appContext.getSharedPreferences("iprn_pay_app", android.content.Context.MODE_PRIVATE) }
    var screen by remember { mutableStateOf(Screen.LOGIN) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var requestEmail by remember { mutableStateOf("") }
    var requestMessage by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isAdmin by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var desktopMode by remember { mutableStateOf(appPrefs.getBoolean("panel_desktop_mode", false)) }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var accountName by remember { mutableStateOf("") }
    var currentUid by remember { mutableStateOf("") }
    var warningText by remember { mutableStateOf<Pair<String, String>?>(null) }
    var warningExpiresAt by remember { mutableStateOf<Long?>(null) }
    var warningListener by remember { mutableStateOf<ListenerRegistration?>(null) }
    var appUpdateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateCheckComplete by remember { mutableStateOf(false) }
    var dismissedOptionalUpdateVersion by remember { mutableLongStateOf(-1L) }

    DisposableEffect(currentUid) {
        if (currentUid.isBlank()) {
            appUpdateInfo = null
            updateCheckComplete = false
            onDispose { }
        } else {
            updateCheckComplete = false
            val registration = db.collection("appSettings").document("panel")
                .addSnapshotListener { snapshot, error ->
                    updateCheckComplete = true
                    if (error == null && snapshot != null && snapshot.exists()) {
                        val publishedVersionCode = snapshot.getLong("updateVersionCode")
                        appUpdateInfo = if (publishedVersionCode != null) AppUpdateInfo(
                            versionCode = publishedVersionCode,
                            versionName = snapshot.getString("updateVersionName") ?: "New version",
                            apkUrl = snapshot.getString("updateApkUrl") ?: "",
                            releaseNotes = snapshot.getString("updateReleaseNotes") ?: "",
                            mandatory = snapshot.getBoolean("updateMandatory") == true,
                            enabled = snapshot.getBoolean("updateEnabled") == true
                        ) else null
                    } else if (snapshot == null || !snapshot.exists()) {
                        appUpdateInfo = null
                    }
                }
            onDispose { registration.remove() }
        }
    }

    fun signOut() {
        warningListener?.remove(); warningListener = null; warningText = null; warningExpiresAt = null
        updatePresence(false)
        auth.signOut()
        currentUid = ""
        screen = Screen.LOGIN
        selectedTab = 0
        isAdmin = false
        email = ""
        password = ""
        notice = ""
    }

    LaunchedEffect(Unit) {
        val existingUser = auth.currentUser
        if (existingUser != null) {
            busy = true
            db.collection("users").document(existingUser.uid).get()
                .addOnSuccessListener { doc ->
                    busy = false
                    val role = doc.getString("role")?.lowercase()
                    val status = doc.getString("status")?.lowercase()
                    if (doc.exists() && status == "active" && (role == "admin" || role == "user" || role == "client")) {
                        currentUid = existingUser.uid
                        isAdmin = role == "admin"
                        accountName = doc.getString("fullName") ?: doc.getString("name") ?: existingUser.email.orEmpty()
                        updatePresence(true)
                        warningListener?.remove()
                        warningListener = db.collection("userWarnings").document(existingUser.uid).addSnapshotListener { warning, _ ->
                            val active = warning?.getBoolean("enabled") == true
                            val expiry = warning?.getLong("expiresAt")
                            if (active && (expiry == null || expiry > System.currentTimeMillis())) {
                                warningText = (warning?.getString("title") ?: "ADMIN WARNING") to (warning?.getString("message") ?: "")
                                warningExpiresAt = expiry
                            } else { warningText = null; warningExpiresAt = null }
                        }
                        selectedTab = 0
                        screen = Screen.DASHBOARD
                    } else { auth.signOut(); notice = "This account is not active or has no valid access role. Contact the administrator." }
                }
                .addOnFailureListener { error -> busy = false; notice = error.localizedMessage ?: "Could not verify the saved account session." }
        }
    }
    BackHandler(enabled = screen != Screen.LOGIN) {
        when (screen) {
            Screen.USERS -> screen = Screen.DASHBOARD
            Screen.REQUEST -> screen = Screen.LOGIN
            // Android Back must never sign the user out from the dashboard.
            // WebView sections handle their own page history in their composables; other dashboard tabs stay put.
            Screen.DASHBOARD, Screen.LOGIN -> Unit
        }
        notice = ""
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, secondary = Gold, background = Pale, surface = Color.White)) {
        if (currentUid.isNotBlank() && !isAdmin && !updateCheckComplete) {
            UpdateCheckingScreen()
        } else if (currentUid.isNotBlank() && !isAdmin && appUpdateInfo?.let { it.enabled && it.mandatory && it.versionCode > BuildConfig.VERSION_CODE } == true) {
            MandatoryUpdateScreen(requireNotNull(appUpdateInfo))
        } else when (screen) {
            Screen.LOGIN -> LoginScreen(
                email, { email = it }, password, { password = it }, passwordVisible,
                { passwordVisible = !passwordVisible }, notice, busy,
                onSignIn = {
                    val normalizedEmail = email.trim().lowercase()
                    if (normalizedEmail.isBlank() || password.isBlank()) {
                        notice = "Enter your email address and password."
                    } else if (!android.util.Patterns.EMAIL_ADDRESS.matcher(normalizedEmail).matches()) {
                        notice = "Enter a valid email address, for example name@example.com."
                    } else {
                        email = normalizedEmail
                        busy = true
                        notice = ""
                        auth.signInWithEmailAndPassword(normalizedEmail, password)
                            .addOnCompleteListener { task ->
                                if (!task.isSuccessful) {
                                    busy = false
                                    notice = task.exception?.localizedMessage ?: "Sign-in failed."
                                } else {
                                    val user = auth.currentUser
                                    if (user == null) {
                                        busy = false
                                        notice = "Authentication session was not found."
                                    } else {
                                        db.collection("users").document(user.uid).get()
                                            .addOnSuccessListener { doc ->
                                                busy = false
                                                val role = doc.getString("role")?.lowercase()
                                                val status = doc.getString("status")?.lowercase()
                                                if (!doc.exists() || status != "active" || (role != "admin" && role != "user" && role != "client")) {
                                                    auth.signOut()
                                                    notice = "This account is not active or has no valid access role. Contact the administrator."
                                                } else {
                                                    isAdmin = role == "admin"
                                                    currentUid = user.uid
                                                    accountName = doc.getString("fullName") ?: doc.getString("name") ?: user.email.orEmpty()
                                                    updatePresence(true)
                                                    warningListener?.remove()
                                                    warningListener = db.collection("userWarnings").document(user.uid).addSnapshotListener { warning, _ ->
                                                        val active = warning?.getBoolean("enabled") == true
                                                        val expiry = warning?.getLong("expiresAt")
                                                        if (active && (expiry == null || expiry > System.currentTimeMillis())) {
                                                            warningText = (warning?.getString("title") ?: "ADMIN WARNING") to (warning?.getString("message") ?: "")
                                                            warningExpiresAt = expiry
                                                        } else { warningText = null; warningExpiresAt = null }
                                                    }
                                                    selectedTab = 0
                                                    screen = Screen.DASHBOARD
                                                }
                                            }
                                            .addOnFailureListener { e ->
                                                busy = false
                                                auth.signOut()
                                                notice = e.localizedMessage ?: "Could not verify your account role."
                                            }
                                    }
                                }
                            }
                    }
                },
                onRequest = { notice = ""; screen = Screen.REQUEST },
                onForgot = {
                    if (email.isBlank()) notice = "Enter your email address first, then tap Forgot password."
                    else {
                        busy = true
                        auth.sendPasswordResetEmail(email.trim().lowercase()).addOnCompleteListener { task ->
                            busy = false
                            notice = if (task.isSuccessful) "Password reset email sent. Check your inbox." else (task.exception?.localizedMessage ?: "Could not send reset email.")
                        }
                    }
                }
            )
            Screen.REQUEST -> RequestScreen(
                fullName, { fullName = it }, mobile, { mobile = it },
                requestEmail, { requestEmail = it }, requestMessage, { requestMessage = it },
                notice, busy,
                onBack = { screen = Screen.LOGIN; notice = "" },
                onSubmit = {
                    if (fullName.isBlank() || mobile.isBlank()) {
                        notice = "Enter your full name and mobile number."
                    } else {
                        busy = true
                        val data = hashMapOf(
                            "fullName" to fullName.trim(),
                            "mobile" to mobile.trim(),
                            "email" to requestEmail.trim(),
                            "message" to requestMessage.trim(),
                            "status" to "pending",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                        db.collection("accountRequests").add(data)
                            .addOnSuccessListener {
                                busy = false
                                notice = "Your account request was submitted. The administrator will review it."
                                fullName = ""; mobile = ""; requestEmail = ""; requestMessage = ""
                            }
                            .addOnFailureListener { e ->
                                busy = false
                                notice = e.localizedMessage ?: "Could not submit your request. Please try again."
                            }
                    }
                }
            )
            Screen.DASHBOARD -> DashboardScreen(
                isAdmin = isAdmin, selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                onOpenUsers = { screen = Screen.USERS },
                onLogout = { signOut() },
                accountName = accountName, currentUid = currentUid,
                desktopMode = desktopMode, onDesktopModeChange = { desktopMode = it; appPrefs.edit().putBoolean("panel_desktop_mode", it).apply() },
                appUpdateInfo = appUpdateInfo
            )
            Screen.USERS -> UsersScreen(onBack = { screen = Screen.DASHBOARD })
        }
        LaunchedEffect(warningText, warningExpiresAt) {
            val expiry = warningExpiresAt
            if (warningText != null && expiry != null) {
                val remaining = (expiry - System.currentTimeMillis()).coerceAtLeast(0L)
                delay(remaining)
                warningText = null
            }
        }
        if (warningText != null && screen == Screen.DASHBOARD) {
            AlertDialog(onDismissRequest = { }, title = { Text(warningText!!.first) },
                text = { Text(warningText!!.second) },
                confirmButton = { TextButton(onClick = { warningText = null }) { Text("OK") } })
        }
        val optionalUpdate = appUpdateInfo?.takeIf {
            currentUid.isNotBlank() && !isAdmin && it.enabled && !it.mandatory &&
                it.versionCode > BuildConfig.VERSION_CODE && dismissedOptionalUpdateVersion != it.versionCode
        }
        if (optionalUpdate != null && screen == Screen.DASHBOARD) {
            AlertDialog(
                onDismissRequest = { dismissedOptionalUpdateVersion = optionalUpdate.versionCode },
                title = { Text("IPRN PAY UPDATE AVAILABLE") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Version ${optionalUpdate.versionName} is available. You can update now or continue using the app.")
                        if (optionalUpdate.releaseNotes.isNotBlank()) Text(optionalUpdate.releaseNotes, color = Muted, fontSize = 12.sp)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        dismissedOptionalUpdateVersion = optionalUpdate.versionCode
                        runCatching {
                            appContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(optionalUpdate.apkUrl)))
                        }
                    }) { Text("UPDATE NOW") }
                },
                dismissButton = {
                    TextButton(onClick = { dismissedOptionalUpdateVersion = optionalUpdate.versionCode }) { Text("LATER") }
                }
            )
        }
    }
}

@Composable
private fun LoginScreen(
    email: String, onEmail: (String) -> Unit, password: String, onPassword: (String) -> Unit,
    passwordVisible: Boolean, onTogglePassword: () -> Unit, notice: String, busy: Boolean,
    onSignIn: () -> Unit, onRequest: () -> Unit, onForgot: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(Pale).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BrandHeader()
            Spacer(Modifier.height(24.dp))
            Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(26.dp)).border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(26.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(62.dp).background(Color(0xFFFFF2D4), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Lock, null, tint = Blue, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("WELCOME BACK", color = Navy, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                Text("Sign in to continue to IPRN PAY", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(22.dp))
                PayField("Email address", email, onEmail, Icons.Default.Person, KeyboardType.Email)
                SecurePasswordField(password, onPassword, passwordVisible, onTogglePassword)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text("Forgot password?", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable(onClick = onForgot).padding(vertical = 5.dp))
                }
                Spacer(Modifier.height(12.dp))
                GoldBlueButton(if (busy) "PLEASE WAIT..." else "SIGN IN", Icons.Default.Login, onSignIn, enabled = !busy)
                Spacer(Modifier.height(17.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HorizontalDivider(Modifier.weight(1f), color = Color(0xFFE2E8F2))
                    Text("  NEW HERE?  ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    HorizontalDivider(Modifier.weight(1f), color = Color(0xFFE2E8F2))
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onRequest, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(15.dp), border = androidx.compose.foundation.BorderStroke(1.4.dp, Blue)) {
                    Icon(Icons.Default.PersonAddAlt1, null, tint = Blue)
                    Spacer(Modifier.width(8.dp))
                    Text("REQUEST AN ACCOUNT", color = Blue, fontWeight = FontWeight.Bold, letterSpacing = .4.sp)
                }
                if (notice.isNotBlank()) { Spacer(Modifier.height(14.dp)); NoticeCard(notice) }
            }
            Spacer(Modifier.height(18.dp))
            PaymentDashboardPreview()
            Spacer(Modifier.height(18.dp))
            Text("SECURE ACCOUNT ACCESS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(18.dp))
            Text("© IPRN PAY  •  SIMPLE  •  SECURE  •  SMART", color = Color(0xFF8A96AA), fontSize = 9.sp, letterSpacing = .6.sp)
        }
    }
}

@Composable
private fun PaymentDashboardPreview() {
    val samples = listOf(
        Triple("TOTAL PAYMENTS", "₹24,850", "Sample volume"),
        Triple("TOTAL USERS", "1,250+", "Sample accounts"),
        Triple("SUCCESSFUL ORDERS", "8,450", "Sample orders"),
        Triple("SUCCESS RATE", "99.8%", "Illustrative rate")
    )
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(22.dp)).border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(22.dp)).padding(16.dp)) {
        Text("PAYMENT DASHBOARD", color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(4.dp))
        Text("DEMO PREVIEW SAMPLE FIGURES, NOT LIVE PAYMENTS", color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(13.dp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            samples.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    pair.forEach { item ->
                        Column(Modifier.weight(1f).background(Color(0xFFEAF1FC), RoundedCornerShape(14.dp)).padding(11.dp)) {
                            Text(item.first, color = Blue, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(5.dp))
                            Text(item.second, color = Navy, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                            Text(item.third, color = Muted, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("WHY CHOOSE IPRN PAY?", color = Navy, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun RequestScreen(
    fullName: String, onFullName: (String) -> Unit, mobile: String, onMobile: (String) -> Unit,
    email: String, onEmail: (String) -> Unit, message: String, onMessage: (String) -> Unit,
    notice: String, busy: Boolean, onBack: () -> Unit, onSubmit: () -> Unit
) {
    Column(Modifier.fillMaxSize().background(Pale).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BrandHeader()
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(24.dp)).border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(24.dp)).padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back", tint = Blue) }
                Column {
                    Text("REQUEST AN ACCOUNT", color = Navy, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Admin approval is required", color = Muted, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            PayField("Full name", fullName, onFullName, Icons.Default.Badge)
            PayField("Mobile number", mobile, onMobile, Icons.Default.Phone, KeyboardType.Phone)
            PayField("Email address (optional)", email, onEmail, Icons.Default.Email, KeyboardType.Email)
            OutlinedTextField(value = message, onValueChange = onMessage, label = { Text("Message (optional)") }, leadingIcon = { Icon(Icons.Default.Message, null, tint = Blue) }, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = RoundedCornerShape(15.dp), minLines = 2)
            GoldBlueButton(if (busy) "SUBMITTING..." else "SUBMIT ACCOUNT REQUEST", Icons.Default.Send, onSubmit, enabled = !busy)
            if (notice.isNotBlank()) { Spacer(Modifier.height(12.dp)); NoticeCard(notice) }
            Spacer(Modifier.height(10.dp))
            Text("After approval, the administrator will arrange your secure sign-in account. Passwords are never collected or stored in account requests.", color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DashboardScreen(
    isAdmin: Boolean, selectedTab: Int, onSelectTab: (Int) -> Unit,
    onOpenUsers: () -> Unit, onLogout: () -> Unit, accountName: String, currentUid: String,
    desktopMode: Boolean, onDesktopModeChange: (Boolean) -> Unit,
    appUpdateInfo: AppUpdateInfo?
) {
    var showAppUpdateManagement by rememberSaveable { mutableStateOf(false) }
    var showPaymentsManagement by rememberSaveable { mutableStateOf(false) }
    var showReferralManagement by rememberSaveable { mutableStateOf(false) }
    val clientTabs = listOf("ME", "PANAL", "IG CREATE", "MY NUMBERS", "MY MESSEGES")
    val adminTabs = listOf("ME", "PANAL", "IG CREATE", "MY NUMBERS", "MESSEGES", "ADMIN")
    val tabs = if (isAdmin) adminTabs else clientTabs
    val icons = listOf(Icons.Default.Person, Icons.Default.Dashboard, Icons.Default.CameraAlt, Icons.Default.PhoneAndroid, Icons.Default.Markunread, Icons.Default.AdminPanelSettings)
    Scaffold(containerColor = Pale, topBar = {
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Navy, DeepBlue))).statusBarsPadding().padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(painter = painterResource(R.drawable.iprn_pay_icon), contentDescription = "IPRN PAY logo", modifier = Modifier.size(39.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text("WELCOME", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text(accountName.ifBlank { "ACCOUNT" }.uppercase(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            TextButton(onClick = onLogout, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp)) {
                Icon(Icons.Default.Logout, null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("LOGOUT", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }, bottomBar = {
        Row(Modifier.fillMaxWidth().background(Navy).navigationBarsPadding().padding(top = 5.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { index, tab ->
                val active = selectedTab == index
                Column(Modifier.weight(1f).padding(horizontal = 1.dp).background(if (active) Color(0xFF244777) else Color.Transparent, RoundedCornerShape(12.dp)).clickable { onSelectTab(index) }.padding(horizontal = 1.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icons[index], contentDescription = tab, tint = if (active) Gold else Color(0xFFB8C8E0), modifier = Modifier.size(if (isAdmin) 19.dp else 21.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(tab, color = if (active) Gold else Color.White, fontSize = if (isAdmin) 7.sp else 8.sp, fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, lineHeight = 9.sp)
                }
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            // Keep each major section composed while another section is selected.
            // Moving inactive sections off-screen preserves WebView instances and screen state.
            Box(Modifier.fillMaxSize().offset(x = if (selectedTab == 1) 0.dp else 10000.dp)) {
                PanelScreen(isAdmin = isAdmin, uid = currentUid, desktopMode = desktopMode,
                    selectedTab = selectedTab, onDesktopModeChange = onDesktopModeChange, modifier = Modifier.fillMaxSize())
            }
            Box(Modifier.fillMaxSize().offset(x = if (selectedTab == 2) 0.dp else 10000.dp)) {
                IgCreateSection(uid = currentUid, isAdmin = isAdmin, isActive = selectedTab == 2)
            }
            Box(Modifier.fillMaxSize().offset(x = if (selectedTab == 3) 0.dp else 10000.dp)) {
                Column(Modifier.fillMaxSize().background(Pale).padding(16.dp)) {
                    MyNumbersSection(uid = currentUid, isActive = selectedTab == 3)
                }
            }
            Box(Modifier.fillMaxSize().offset(x = if (selectedTab == 0 || selectedTab == 4) 0.dp else 10000.dp)) {
                Column(Modifier.fillMaxSize().background(Pale).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (selectedTab == 0 || selectedTab == 4) PhonyvaApiSection(uid = currentUid, selectedTab = selectedTab)
                    if (selectedTab == 0) { AdminClientChatSection(uid = currentUid, isAdmin = isAdmin); ReferralEarningSection(uid = currentUid, isAdmin = false) }
                    if (selectedTab == 0 && isAdmin && showPaymentsManagement) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showPaymentsManagement = false }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back to ME", tint = Blue)
                            }
                            Column {
                                Text("PAYMENTS", color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                Text("Review and update client withdrawal requests", color = Muted, fontSize = 10.sp)
                            }
                        }
                        WithdrawalSection(uid = currentUid, userName = accountName, isAdmin = true)
                    } else if (selectedTab == 0 && isAdmin) {
                        Row(Modifier.fillMaxWidth().clickable { showPaymentsManagement = true }
                            .background(Brush.linearGradient(listOf(Color(0xFF102C59), Color(0xFF246FC0))), RoundedCornerShape(16.dp))
                            .padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).background(Color(0x33FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Payments, null, tint = Gold, modifier = Modifier.size(25.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("PAYMENTS", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                Text("Withdrawal requests, approvals and paid status", color = Color(0xFFD9E6FF), fontSize = 10.sp)
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = Color.White)
                        }
                    } else if (selectedTab == 0 && !isAdmin) {
                        WithdrawalSection(uid = currentUid, userName = accountName, isAdmin = false)
                    }
                }
            }
            if (isAdmin) {
                Box(Modifier.fillMaxSize().offset(x = if (selectedTab == 5) 0.dp else 10000.dp)) {
                    Column(Modifier.fillMaxSize().background(Pale).verticalScroll(rememberScrollState()).padding(16.dp)) {
                        if (showAppUpdateManagement) {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { showAppUpdateManagement = false }) {
                                        Icon(Icons.Default.ArrowBack, contentDescription = "Back to admin tools", tint = Blue)
                                    }
                                    Column {
                                        Text("APP UPDATE", color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Publish and manage app versions", color = Muted, fontSize = 10.sp)
                                    }
                                }
                                AdminUpdateSection(currentUid = currentUid, currentUpdate = appUpdateInfo)
                            }
                        } else {
                            Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(21.dp)).border(1.dp, Color(0xFFE1E8F2), RoundedCornerShape(21.dp)).padding(17.dp)) {
                                Text("ADMIN", color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                Text("Administrator tools", color = Muted, fontSize = 11.sp)
                                Spacer(Modifier.height(14.dp))
                                Row(Modifier.fillMaxWidth().clickable { showReferralManagement = true }
                                    .background(Brush.linearGradient(listOf(Color(0xFFFFF3D2), Color(0xFFFFD978))), RoundedCornerShape(16.dp))
                                    .border(1.dp, Color(0xFFEAC15D), RoundedCornerShape(16.dp))
                                    .padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(44.dp).background(Color(0x66FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.AccountBalanceWallet, null, tint = Color(0xFF8A5700), modifier = Modifier.size(25.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("MANAGE REFERRAL", color = Color(0xFF754700), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Assignments, API details, commissions and global earnings", color = Color(0xFF805D25), fontSize = 10.sp)
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9A6200))
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(Modifier.fillMaxWidth().clickable(onClick = onOpenUsers).background(Color(0xFFF1F5FC), RoundedCornerShape(16.dp)).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(44.dp).background(Color(0xFFFFF1D1), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Default.Groups, null, tint = Blue, modifier = Modifier.size(25.dp)) }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("USERS", color = Navy, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Account requests, approvals and user list", color = Muted, fontSize = 10.sp)
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = Blue)
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(Modifier.fillMaxWidth().clickable { showAppUpdateManagement = true }
                                    .background(Color(0xFFEAF1FC), RoundedCornerShape(16.dp))
                                    .border(1.dp, Color(0xFFD5E2F4), RoundedCornerShape(16.dp))
                                    .padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(44.dp).background(Color(0xFFFFF1D1), CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.SystemUpdate, null, tint = Blue, modifier = Modifier.size(25.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("APP UPDATE", color = Navy, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Publish APK, version details and update settings", color = Muted, fontSize = 10.sp)
                                    }
                                    Icon(Icons.Default.ChevronRight, null, tint = Blue)
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            UnixSmsAdminSection(uid = currentUid)
                        }
                    }
                }
            }
        }
    }
    if (showReferralManagement && isAdmin) {
        ReferralEarningDialog(uid = currentUid, isAdmin = true, onClose = { showReferralManagement = false })
    }
}


@Composable
private fun ReferralEarningSection(uid: String, isAdmin: Boolean) {
    var opened by remember { mutableStateOf(false) }
    val transition = rememberInfiniteTransition(label = "referralGlow")
    val glow by transition.animateFloat(0.25f, 0.9f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "glow")
    Card(modifier = Modifier.fillMaxWidth().clickable { opened = true }.border(2.dp, Gold.copy(alpha = glow), RoundedCornerShape(18.dp)), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4D6))) {
        Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFFFFF8E7), Color(0xFFFFD978), Color(0xFFFFF0C2)))).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.AccountBalanceWallet, null, tint = Color(0xFF9A6200), modifier = Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("REFER EARNING", color = Color(0xFF754700), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text("View your referral earnings", color = Color(0xFF805D25), fontSize = 10.sp)
            }
            Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF9A6200))
        }
    }
    if (opened) ReferralEarningDialog(uid, false) { opened = false }
}

private data class ReferralLine(val id: String, val referrerUid: String, val referrerName: String, val referredUid: String, val referredName: String, val currency: String, val balance: Double, val percent: Double, val earning: Double)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReferralEarningDialog(uid: String, isAdmin: Boolean, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<ReferralLine>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var refreshedAt by remember { mutableStateOf("") }
    var referredUid by remember { mutableStateOf("") }
    var referrerUid by remember { mutableStateOf(uid) }
    var availableUsers by remember { mutableStateOf<List<PanelUser>>(emptyList()) }
    // Keep API configuration snapshots for this dialog session; refresh balance data without re-reading unchanged configs.
    val apiConfigCache = remember { mutableMapOf<String, DocumentSnapshot>() }
    var referrerMenu by remember { mutableStateOf(false) }
    var referredMenu by remember { mutableStateOf(false) }
    LaunchedEffect(isAdmin) {
        if (isAdmin) try {
            var docs = withContext(Dispatchers.IO) { com.google.android.gms.tasks.Tasks.await(db.collection("users").get(Source.CACHE)) }.documents
            if (docs.isEmpty()) docs = withContext(Dispatchers.IO) { com.google.android.gms.tasks.Tasks.await(db.collection("users").get(Source.SERVER)) }.documents
            availableUsers = docs.filter { it.exists() && it.getString("status")?.lowercase() == "active" }.map { doc ->
                PanelUser(doc.id, doc.getString("fullName") ?: doc.getString("name") ?: doc.getString("email") ?: "User", doc.getString("email") ?: "")
            }.sortedBy { it.name.lowercase() }
        } catch (error: Exception) { notice = error.localizedMessage ?: "Could not load registered users." }
    }
    var percent by remember { mutableStateOf("5") }
    var referredApiToken by remember { mutableStateOf("") }
    var apiSaving by remember { mutableStateOf(false) }
    LaunchedEffect(referredUid, isAdmin) {
        if (isAdmin && referredUid.isNotBlank()) {
            referredApiToken = ""
            try {
                val configRef = db.collection("privateClientApiConfigs").document(referredUid)
                val cached = withContext(Dispatchers.IO) {
                    try { com.google.android.gms.tasks.Tasks.await(configRef.get(Source.CACHE)) }
                    catch (_: Exception) { null }
                }
                val config = if (cached != null && cached.exists()) cached else withContext(Dispatchers.IO) {
                    com.google.android.gms.tasks.Tasks.await(configRef.get(Source.SERVER))
                }
                referredApiToken = config.getString("token").orEmpty()
            } catch (_: Exception) { notice = "Could not load the selected client's API configuration." }
        } else referredApiToken = ""
    }

    fun saveReferredApiConfig() {
        val targetUid = referredUid.trim()
        val token = referredApiToken.trim()
        if (!isAdmin || targetUid.isBlank() || token.isBlank() || apiSaving) {
            notice = "Select a referred client and enter their Phonyva API token."
            return
        }
        apiSaving = true
        notice = "Verifying referred client's Phonyva API token…"
        scope.launch {
            try {
                val balance = phonyvaApiGet(token, "balance")
                val numbers = phonyvaApiGet(token, "numbers?limit=1")
                val sms = phonyvaApiGet(token, "sms?limit=1")
                require(balance.optJSONArray("data") != null && numbers.optJSONArray("data") != null && sms.optJSONArray("data") != null) {
                    "Unexpected response format from a Phonyva endpoint."
                }
                withContext(Dispatchers.IO) {
                    com.google.android.gms.tasks.Tasks.await(
                        db.collection("privateClientApiConfigs").document(targetUid).set(
                            mapOf("token" to token, "enabled" to true, "provider" to "phonyva",
                                "baseUrl" to PHONYVA_API_BASE, "updatedAt" to FieldValue.serverTimestamp()),
                            SetOptions.merge()
                        )
                    )
                }
                apiConfigCache.remove(targetUid)
                notice = "Referred client's Phonyva API connected and saved. Tap REFRESH to update balances."
            } catch (error: Exception) {
                notice = error.localizedMessage ?: "Could not verify or save the referred client's API token."
            } finally { apiSaving = false }
        }
    }

    fun refresh() {
        loading = true
        notice = ""
        scope.launch {
            try {
                val assignments = withContext(Dispatchers.IO) {
                    val query = if (isAdmin) {
                        db.collection("referralAssignments").get(Source.SERVER)
                    } else {
                        db.collection("referralAssignments").whereEqualTo("referrerUid", uid).get(Source.SERVER)
                    }
                    com.google.android.gms.tasks.Tasks.await(query)
                }
                val refreshed = mutableListOf<ReferralLine>()
                for (assignment in assignments.documents) {
                    val refUid = assignment.getString("referrerUid").orEmpty()
                    val targetUid = assignment.getString("referredUid").orEmpty()
                    if (refUid.isBlank() || targetUid.isBlank()) continue
                    val percentValue = assignment.getDouble("commissionPercent") ?: 0.0
                    val config = apiConfigCache[targetUid] ?: withContext(Dispatchers.IO) {
                        val ref = db.collection("privateClientApiConfigs").document(targetUid)
                        val cached = try {
                            com.google.android.gms.tasks.Tasks.await(ref.get(Source.CACHE))
                        } catch (_: Exception) { null }
                        if (cached != null && cached.exists()) cached
                        else com.google.android.gms.tasks.Tasks.await(ref.get(Source.SERVER))
                    }.also { apiConfigCache[targetUid] = it }
                    val token = config.getString("token").orEmpty()
                    if (token.isBlank() || config.getBoolean("enabled") == false) continue
                    val json = phonyvaApiGet(token, "balance")
                    val data = json.optJSONArray("data") ?: org.json.JSONArray()
                    val refName = assignment.getString("referrerName").orEmpty().ifBlank { refUid }
                    val targetName = assignment.getString("referredName").orEmpty().ifBlank { targetUid }
                    for (i in 0 until data.length()) {
                        val item = data.optJSONObject(i) ?: continue
                        val currency = item.optString("currency", "USD").uppercase()
                        if (currency != "USD" && currency != "INR") continue
                        val available = item.optDouble("available", item.optString("available").toDoubleOrNull() ?: 0.0)
                        val processing = item.optDouble("processing", item.optString("processing").toDoubleOrNull() ?: 0.0)
                        val balance = available + processing
                        refreshed.add(
                            ReferralLine(
                                assignment.id, refUid, refName, targetUid, targetName,
                                currency, balance, percentValue, balance * percentValue / 100.0
                            )
                        )
                    }
                }
                rows = refreshed
                refreshedAt = java.text.SimpleDateFormat("dd MMM yyyy, hh:mm a", java.util.Locale.getDefault()).format(java.util.Date())
            } catch (error: Exception) {
                notice = error.localizedMessage ?: "Could not refresh referral balances. Check Firestore Rules and API access."
            } finally {
                loading = false
            }
        }
    }

    fun saveAssignment() {
        val refUid = referrerUid.trim()
        val targetUid = referredUid.trim()
        val rate = percent.toDoubleOrNull()
        if (refUid.isBlank() || targetUid.isBlank() || refUid == targetUid || rate == null || rate !in 0.0..100.0) {
            notice = "Choose two different registered users and enter commission from 0 to 100."
            return
        }
        saving = true
        notice = ""
        scope.launch {
            try {
                val refDoc = withContext(Dispatchers.IO) {
                    com.google.android.gms.tasks.Tasks.await(db.collection("users").document(refUid).get(Source.SERVER))
                }
                val targetDoc = withContext(Dispatchers.IO) {
                    com.google.android.gms.tasks.Tasks.await(db.collection("users").document(targetUid).get(Source.SERVER))
                }
                require(refDoc.exists() && targetDoc.exists()) { "Both user accounts must exist." }
                val refName = refDoc.getString("fullName") ?: refDoc.getString("name") ?: refDoc.getString("email") ?: refUid
                val targetName = targetDoc.getString("fullName") ?: targetDoc.getString("name") ?: targetDoc.getString("email") ?: targetUid
                withContext(Dispatchers.IO) {
                    com.google.android.gms.tasks.Tasks.await(
                        db.collection("referralAssignments").document("${refUid}_${targetUid}").set(
                            mapOf(
                                "referrerUid" to refUid,
                                "referredUid" to targetUid,
                                "referrerName" to refName,
                                "referredName" to targetName,
                                "commissionPercent" to rate,
                                "updatedAt" to FieldValue.serverTimestamp()
                            ),
                            SetOptions.merge()
                        )
                    )
                }
                referredUid = ""
                notice = "Referral assignment saved."
                refresh()
            } catch (error: Exception) {
                notice = error.localizedMessage ?: "Could not save referral assignment."
            } finally {
                saving = false
            }
        }
    }

    fun removeAssignment(assignmentId: String) {
        if (!isAdmin || saving) return
        saving = true
        notice = ""
        db.collection("referralAssignments").document(assignmentId).delete()
            .addOnSuccessListener {
                rows = rows.filterNot { it.id == assignmentId }
                notice = "Referred user removed from this referral list."
                saving = false
            }
            .addOnFailureListener { error ->
                notice = error.localizedMessage ?: "Could not remove referral assignment."
                saving = false
            }
    }

    LaunchedEffect(uid, isAdmin) { refresh() }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            Modifier.fillMaxWidth(0.99f).fillMaxHeight(0.94f),
            shape = RoundedCornerShape(28.dp),
            color = Pale
        ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("REFER EARNING", color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text(if (isAdmin) "Global referral overview" else "Your referral overview", color = Muted, fontSize = 10.sp)
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Current API balance × commission percentage", color = Muted, fontSize = 9.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { refresh() }, enabled = !loading) {
                        Icon(Icons.Default.Refresh, null); Text("REFRESH", fontSize = 10.sp)
                    }
                }
                val totals = rows.groupBy { it.currency }.mapValues { entry -> entry.value.sumOf { it.earning } }
                Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.Transparent)) {
                    Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF172B65), Color(0xFF7137A8), Color(0xFF087E8B))), RoundedCornerShape(22.dp)).padding(18.dp)) {
                        Text(if (isAdmin) "GLOBAL REFERRAL EARNINGS" else "YOUR TOTAL REFERRAL EARNINGS", color = Color.White, fontSize = 10.sp)
                        totals.forEach { (currency, amount) ->
                            Text("$currency " + String.format(java.util.Locale.US, "%.2f", amount), color = Color(0xFFFFE27A), fontSize = 29.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        if (totals.isEmpty()) Text("No balance data", color = Color.White, fontSize = 13.sp)
                    }
                }
                if (isAdmin) {
                    Spacer(Modifier.height(8.dp))
                    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("ADD / UPDATE REFERRAL", color = Navy, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            ExposedDropdownMenuBox(expanded = referrerMenu, onExpandedChange = { referrerMenu = !referrerMenu }) {
                                OutlinedTextField(value = availableUsers.firstOrNull { it.uid == referrerUid }?.let { it.name + " • " + it.email } ?: "", onValueChange = {}, readOnly = true, label = { Text("Select referring user") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = referrerMenu) }, modifier = Modifier.menuAnchor().fillMaxWidth(), singleLine = true)
                                ExposedDropdownMenu(expanded = referrerMenu, onDismissRequest = { referrerMenu = false }) {
                                    availableUsers.forEach { user -> DropdownMenuItem(text = { Column { Text(user.name); Text(user.email, fontSize = 10.sp, color = Muted) } }, onClick = { referrerUid = user.uid; referrerMenu = false }) }
                                }
                            }
                            ExposedDropdownMenuBox(expanded = referredMenu, onExpandedChange = { referredMenu = !referredMenu }) {
                                OutlinedTextField(value = availableUsers.firstOrNull { it.uid == referredUid }?.let { it.name + " • " + it.email } ?: "", onValueChange = {}, readOnly = true, label = { Text("Select referred client") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = referredMenu) }, modifier = Modifier.menuAnchor().fillMaxWidth(), singleLine = true)
                                ExposedDropdownMenu(expanded = referredMenu, onDismissRequest = { referredMenu = false }) {
                                    availableUsers.filter { it.uid != referrerUid }.forEach { user -> DropdownMenuItem(text = { Column { Text(user.name); Text(user.email, fontSize = 10.sp, color = Muted) } }, onClick = { referredUid = user.uid; referredMenu = false }) }
                                }
                            }
                            OutlinedTextField(
                                value = referredApiToken, onValueChange = { referredApiToken = it },
                                label = { Text("Referred client's Phonyva API token") },
                                modifier = Modifier.fillMaxWidth(), singleLine = true,
                                visualTransformation = PasswordVisualTransformation()
                            )
                            OutlinedButton(onClick = { saveReferredApiConfig() }, enabled = !apiSaving && referredUid.isNotBlank()) {
                                Text(if (apiSaving) "VERIFYING & SAVING API…" else "VERIFY & SAVE CLIENT API")
                            }
                            OutlinedTextField(percent, { percent = it }, label = { Text("Commission %") }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            Button(onClick = { saveAssignment() }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                                Text(if (saving) "SAVING..." else "SAVE REFERRAL")
                            }
                        }
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("REFERRAL DETAILS", color = Navy, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (rows.isEmpty() && !loading) Text("No referral balance data found. Check assignments and API tokens.", color = Muted, fontSize = 11.sp)
                    rows.forEachIndexed { index, item ->
                        val cardPalette = listOf(
                            listOf(Color(0xFF123B70), Color(0xFF2879B8)),
                            listOf(Color(0xFF48236F), Color(0xFF9555B5)),
                            listOf(Color(0xFF07594F), Color(0xFF159B83)),
                            listOf(Color(0xFF743A27), Color(0xFFC8793C))
                        )[index % 4]
                        Card(shape = RoundedCornerShape(23.dp), colors = CardDefaults.cardColors(containerColor = Color.Transparent), elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)) {
                            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(cardPalette), RoundedCornerShape(23.dp)).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(23.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(46.dp).background(Color(0x33FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                                        Text(item.referredName.firstOrNull()?.uppercase() ?: "U", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                    Spacer(Modifier.width(11.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.referredName, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, maxLines = 2)
                                        if (isAdmin) Text("Referrer: " + item.referrerName, color = Color(0xFFDDEBFF), fontSize = 11.sp)
                                    }
                                    if (isAdmin) TextButton(onClick = { removeAssignment(item.id) }, enabled = !saving) {
                                        Icon(Icons.Default.DeleteOutline, null, tint = Color.White)
                                        Text("REMOVE", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                    }
                                }
                                Column(Modifier.fillMaxWidth().background(Color(0x33000000), RoundedCornerShape(16.dp)).padding(13.dp)) {
                                    Text("CURRENT PHONYVA API BALANCE", color = Color(0xFFD9FBEF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    Text(item.currency + " " + String.format(java.util.Locale.US, "%.2f", item.balance), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(Modifier.weight(1f).background(Color(0x26FFFFFF), RoundedCornerShape(13.dp)).padding(11.dp)) {
                                        Text("COMMISSION", color = Color(0xFFE2E9FF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                        Text(item.percent.toString() + "%", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                    Column(Modifier.weight(1f).background(Color(0x26FFFFFF), RoundedCornerShape(13.dp)).padding(11.dp)) {
                                        Text("CURRENT EARNING", color = Color(0xFFE2E9FF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                        Text(item.currency + " " + String.format(java.util.Locale.US, "%.2f", item.earning), color = Color(0xFFFFE27A), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            }
                        }
                    }
                    if (isAdmin) rows.groupBy { it.referrerName }.forEach { (name, entries) ->
                        Text(name + " total: " + entries.groupBy { it.currency }.entries.joinToString(" • ") { (currency, values) ->
                            currency + " " + String.format(java.util.Locale.US, "%.2f", values.sumOf { it.earning })
                        }, color = Blue, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                    }
                }
                if (refreshedAt.isNotBlank()) Text("Last refreshed: " + refreshedAt, color = Muted, fontSize = 9.sp)
                if (notice.isNotBlank()) Text(notice, color = Color(0xFFB42318), fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun PanelScreen(
    isAdmin: Boolean, uid: String, desktopMode: Boolean, selectedTab: Int,
    onDesktopModeChange: (Boolean) -> Unit, modifier: Modifier = Modifier
) {
    var sites by remember { mutableStateOf<List<PanelSite>>(emptyList()) }
    var panelUsers by remember { mutableStateOf<List<PanelUser>>(emptyList()) }
    var selectedPanelUserUid by remember { mutableStateOf("") }
    var showUserPicker by remember { mutableStateOf(false) }
    var makeDefaultOnAdd by remember { mutableStateOf(false) }
    var currentUrl by remember { mutableStateOf("https://panel.phonyva.com/") }
    var defaultUrl by remember { mutableStateOf("https://panel.phonyva.com/") }
    var siteName by remember { mutableStateOf("") }
    var siteUrl by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var showAdmin by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var panelWebViewRef by remember { mutableStateOf<WebView?>(null) }
    var panelWebViewGeneration by remember(uid) { mutableIntStateOf(0) }
    val effectiveDesktopMode = isAdmin && desktopMode
    val latestDesktopMode = rememberUpdatedState(effectiveDesktopMode)
    val latestSelectedTab = rememberUpdatedState(selectedTab)

    // Consume Android Back while this browser tab is active so it never exits
    // to Login. Navigate only this WebView's own history when one exists.
    BackHandler(enabled = selectedTab == 1) {
        panelWebViewRef?.let { browser -> if (browser.canGoBack()) browser.goBack() }
    }

    var assignedUrl by remember { mutableStateOf<String?>(null) }

    fun loadSites(source: Source) {
        db.collection("panelWebsites").get(source)
            .addOnSuccessListener { snap ->
                sites = snap.documents.map { d ->
                    PanelSite(d.id, d.getString("name") ?: "WEBSITE", d.getString("url") ?: "",
                        d.getBoolean("locked") == true, d.getBoolean("isDefault") == true)
                }
                if (source == Source.CACHE && snap.isEmpty()) loadSites(Source.SERVER)
            }
            .addOnFailureListener { error ->
                if (source == Source.CACHE) loadSites(Source.SERVER)
                else notice = error.localizedMessage ?: "COULD NOT LOAD WEBSITES"
            }
    }

    fun loadDefault(source: Source) {
        db.collection("appSettings").document("panel").get(source)
            .addOnSuccessListener { snap ->
                defaultUrl = snap.getString("defaultUrl")?.takeIf { it.isNotBlank() }
                    ?: "https://panel.phonyva.com/"
                if (assignedUrl.isNullOrBlank()) currentUrl = defaultUrl
                if (source == Source.CACHE && !snap.exists()) loadDefault(Source.SERVER)
            }
            .addOnFailureListener { error ->
                if (source == Source.CACHE) loadDefault(Source.SERVER)
                else notice = error.localizedMessage ?: "COULD NOT LOAD DEFAULT WEBSITE"
            }
    }

    fun loadUserPanel(source: Source) {
        db.collection("users").document(uid).get(source)
            .addOnSuccessListener { snap ->
                assignedUrl = snap.getString("panelUrl")?.takeIf { it.isNotBlank() }
                currentUrl = assignedUrl ?: defaultUrl
                if (source == Source.CACHE && !snap.exists()) loadUserPanel(Source.SERVER)
            }
            .addOnFailureListener { error ->
                if (source == Source.CACHE) loadUserPanel(Source.SERVER)
                else notice = error.localizedMessage ?: "COULD NOT LOAD YOUR WEBSITE"
            }
    }

    fun loadPanelData(source: Source) {
        loadSites(source)
        loadDefault(source)
        loadUserPanel(source)
    }

    fun loadAssignableUsers(source: Source) {
        db.collection("users").limit(100).get(source)
            .addOnSuccessListener { snapshot ->
                panelUsers = snapshot.documents.filter { it.getString("role")?.lowercase() != "admin" }
                    .map { doc -> PanelUser(doc.id, doc.getString("fullName") ?: doc.getString("name") ?: doc.getString("email") ?: "USER", doc.getString("email") ?: "") }
                if (source == Source.CACHE && snapshot.isEmpty()) loadAssignableUsers(Source.SERVER)
            }
            .addOnFailureListener { error ->
                if (source == Source.CACHE) loadAssignableUsers(Source.SERVER)
                else notice = error.localizedMessage ?: "COULD NOT LOAD CLIENT LIST"
            }
    }

    LaunchedEffect(uid) {
        // Open cached website settings immediately; sync from the server on manual refresh.
        loadPanelData(Source.CACHE)
    }

    LaunchedEffect(notice) {
        if (notice.isNotBlank()) {
            delay(4000)
            notice = ""
        }
    }

    var appliedDesktopMode by remember { mutableStateOf(effectiveDesktopMode) }
    // Track the URL requested by the app, not WebView.url: authenticated websites
    // commonly redirect after login, and those redirects must not be overwritten
    // by an unrelated Compose recomposition.
    var lastRequestedUrl by remember { mutableStateOf<String?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, panelWebViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (latestSelectedTab.value == 1) panelWebViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> panelWebViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(Unit) {
        onDispose {
            panelWebViewRef?.let { view ->
                runCatching { view.stopLoading(); (view.parent as? android.view.ViewGroup)?.removeView(view); view.destroy() }
            }
            panelWebViewRef = null
        }
    }

    // Give the browser a stable, full-size parent. Some authenticated sites replace
    // their document after login; explicitly re-apply the measured Android view bounds
    // so the WebView cannot remain at the height of its initial login page.
    Box(modifier.fillMaxSize().clipToBounds().background(Color.White)) {
        key(panelWebViewGeneration) {
        AndroidView(
            factory = { ctx ->
                val profileName = "iprn_panel_" + uid.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(48)
                check(WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                    "This Android System WebView does not support isolated browser profiles. Update Android System WebView."
                }
                ProfileStore.getInstance().getOrCreateProfile(profileName)
                WebView(ctx).apply {
                    layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    minimumHeight = 0
                    minimumWidth = 0
                    WebViewCompat.setProfile(this, profileName)
                    configurePanelWebView(this, effectiveDesktopMode)
                    val profileCookies = WebViewCompat.getProfile(this).cookieManager
                    profileCookies.setAcceptCookie(true)
                    profileCookies.setAcceptThirdPartyCookies(this, true)
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            if (newProgress >= 100) {
                                view.post { view.invalidate(); view.requestLayout() }
                            }
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageCommitVisible(view: WebView, url: String?) {
                            super.onPageCommitVisible(view, url)
                            view.setBackgroundColor(android.graphics.Color.WHITE)
                            view.visibility = android.view.View.VISIBLE
                            // Re-measure after redirects/document replacement (notably after
                            // authentication), while leaving the site's DOM and session intact.
                            view.post {
                                // Keep WebView rendering inside its Compose-hosted viewport.
                                // Compose owns the AndroidView bounds; do not rewrite native
                                // layoutParams after page redirects or DOM tab changes.
                                view.requestLayout()
                                view.invalidate()
                                (view.parent as? android.view.View)?.requestLayout()
                            }
                        }

                        override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                            runCatching {
                                view.stopLoading()
                                (view.parent as? android.view.ViewGroup)?.removeView(view)
                                view.destroy()
                            }
                            if (panelWebViewRef === view) panelWebViewRef = null
                            notice = "PANEL PAGE RESTARTED — RESTORING YOUR SESSION"
                            panelWebViewGeneration += 1
                            return true
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            super.onPageFinished(view, url)
                            // Login flows often swap the page shell without changing the
                            // native WebView. Notify responsive layouts after the final page
                            // has settled, then refresh the native measurement.
                            view.evaluateJavascript("""
                                (function() {
                                    window.dispatchEvent(new Event('resize'));
                                    if (window.visualViewport) {
                                        window.visualViewport.dispatchEvent(new Event('resize'));
                                    }
                                    requestAnimationFrame(function() {
                                        window.dispatchEvent(new Event('resize'));
                                    });
                                })();
                            """.trimIndent(), null)
                            view.post {
                                view.requestLayout()
                                view.invalidate()
                                (view.parent as? android.view.View)?.requestLayout()
                            }
                            if (latestDesktopMode.value) {
                                val desktopViewportScript = """
                                    (function() {
                                        var meta = document.querySelector('meta[name="viewport"]');
                                        if (!meta && document.head) {
                                            meta = document.createElement('meta');
                                            meta.name = 'viewport';
                                            document.head.appendChild(meta);
                                        }
                                        if (meta) {
                                            meta.setAttribute('data-iprn-desktop-viewport', 'true');
                                            meta.setAttribute('content', 'width=1280, initial-scale=1.0, minimum-scale=0.25, maximum-scale=5.0, user-scalable=yes');
                                        }
                                        document.documentElement.style.minWidth = '1280px';
                                        if (document.body) document.body.style.minWidth = '1280px';
                                        window.dispatchEvent(new Event('resize'));
                                    })();
                                """.trimIndent()
                                view.evaluateJavascript(desktopViewportScript, null)
                            }
                        }
                    }
                    panelWebViewRef = this
                    lastRequestedUrl = currentUrl
                    loadUrl(currentUrl)
                }
            },
            update = { browser ->
                browser.visibility = if (selectedTab == 1) android.view.View.VISIBLE else android.view.View.GONE
                if (selectedTab == 1) browser.onResume() else browser.onPause()
                // AndroidView is measured by Compose. Avoid forcing native MATCH_PARENT
                // params during tab switches, which can let WebView draw over app navigation.
                configurePanelWebView(browser, effectiveDesktopMode)
                if (selectedTab == 1) {
                    browser.post {
                        browser.requestLayout()
                        browser.invalidate()
                        (browser.parent as? android.view.View)?.requestLayout()
                    }
                }
                if (appliedDesktopMode != effectiveDesktopMode) {
                    appliedDesktopMode = effectiveDesktopMode
                    val activeUrl = browser.url?.takeIf { it.isNotBlank() } ?: currentUrl
                    lastRequestedUrl = activeUrl
                    browser.loadUrl(activeUrl)
                } else if (lastRequestedUrl != currentUrl) {
                    lastRequestedUrl = currentUrl
                    browser.loadUrl(currentUrl)
                }
            },
            modifier = Modifier.fillMaxSize().clipToBounds()
        )
        }

        if (isAdmin) {
            FilledTonalIconButton(
                onClick = {
                    val openingSettings = !showAdmin
                    showAdmin = openingSettings
                    if (openingSettings) loadAssignableUsers(Source.CACHE)
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(42.dp)
            ) { Icon(Icons.Default.Settings, contentDescription = "WEBSITE SETTINGS", tint = Blue) }
        }

        if (isAdmin && showAdmin) {
            Column(
                Modifier.align(Alignment.TopEnd).padding(top = 58.dp, end = 10.dp, start = 18.dp)
                    .widthIn(max = 350.dp).heightIn(max = 300.dp)
                    .background(Color(0xFFF1F5FC), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0xFFD7E2F2), RoundedCornerShape(16.dp))
                    .verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("WEBSITE MANAGEMENT", color = Navy, fontWeight = FontWeight.ExtraBold)
                OutlinedTextField(siteName, { siteName = it }, label = { Text("WEBSITE NAME") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(siteUrl, { siteUrl = it }, label = { Text("HTTPS WEBSITE URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = makeDefaultOnAdd, onCheckedChange = { makeDefaultOnAdd = it })
                    Text("SET AS DEFAULT WEBSITE", color = Navy, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Button(onClick = {
                    val clean = siteUrl.trim()
                    val parsed = android.net.Uri.parse(clean)
                    if (siteName.isBlank() || parsed.scheme != "https" || parsed.host.isNullOrBlank()) {
                        notice = "ENTER A NAME AND VALID HTTPS URL"
                    } else {
                        val newSite = mapOf("name" to siteName.trim().uppercase(), "url" to clean, "locked" to false, "isDefault" to makeDefaultOnAdd, "createdAt" to FieldValue.serverTimestamp())
                        db.collection("panelWebsites").add(newSite)
                            .addOnSuccessListener { created ->
                                if (makeDefaultOnAdd) {
                                    val batch = db.batch()
                                    sites.forEach { old -> batch.update(db.collection("panelWebsites").document(old.id), "isDefault", false) }
                                    batch.set(db.collection("appSettings").document("panel"), mapOf("defaultUrl" to clean, "defaultName" to siteName.trim().uppercase()), SetOptions.merge())
                                    batch.update(created, "isDefault", true)
                                    batch.commit().addOnSuccessListener {
                                        notice = "WEBSITE ADDED AND SET AS DEFAULT"
                                        siteName = ""; siteUrl = ""; makeDefaultOnAdd = false
                                        loadPanelData(Source.SERVER)
                                    }.addOnFailureListener { error -> notice = error.localizedMessage ?: "WEBSITE ADDED, BUT DEFAULT UPDATE FAILED"; loadPanelData(Source.SERVER) }
                                } else {
                                    notice = "WEBSITE ADDED"
                                    siteName = ""; siteUrl = ""
                                    loadPanelData(Source.SERVER)
                                }
                            }
                            .addOnFailureListener { notice = it.localizedMessage ?: "COULD NOT ADD WEBSITE" }
                    }
                }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Blue)) {
                    Icon(Icons.Default.Add, null); Text(" ADD WEBSITE")
                }
                Box {
                    OutlinedButton(onClick = { showUserPicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(panelUsers.firstOrNull { it.uid == selectedPanelUserUid }?.let { if (it.email.isBlank()) it.name else "${it.name} • ${it.email}" } ?: "SELECT CLIENT", modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Select client")
                    }
                    DropdownMenu(expanded = showUserPicker, onDismissRequest = { showUserPicker = false }) {
                        panelUsers.forEach { client ->
                            DropdownMenuItem(
                                text = { Column { Text(client.name); if (client.email.isNotBlank()) Text(client.email, fontSize = 10.sp, color = Muted) } },
                                onClick = { selectedPanelUserUid = client.uid; showUserPicker = false }
                            )
                        }
                        if (panelUsers.isEmpty()) DropdownMenuItem(text = { Text("NO CLIENTS FOUND") }, onClick = { showUserPicker = false }, enabled = false)
                    }
                }
                sites.forEach { site ->
                    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).padding(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(site.name, color = Navy, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                Text(if (site.isDefault) "DEFAULT FOR ALL USERS" else if (site.locked) "LOCKED" else "AVAILABLE", color = Muted, fontSize = 9.sp)
                            }
                            IconButton(onClick = {
                                db.collection("panelWebsites").document(site.id).update("locked", !site.locked)
                                    .addOnSuccessListener { notice = if (site.locked) "WEBSITE UNLOCKED" else "WEBSITE LOCKED"; loadPanelData(Source.SERVER) }
                                    .addOnFailureListener { notice = it.localizedMessage ?: "UPDATE FAILED" }
                            }) { Icon(if (site.locked) Icons.Default.LockOpen else Icons.Default.Lock, "LOCK", tint = Blue) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(onClick = {
                                val batch = db.batch()
                                sites.forEach { item -> batch.update(db.collection("panelWebsites").document(item.id), "isDefault", item.id == site.id) }
                                batch.set(db.collection("appSettings").document("panel"), mapOf("defaultUrl" to site.url, "defaultName" to site.name), SetOptions.merge())
                                batch.commit().addOnSuccessListener { notice = "DEFAULT WEBSITE UPDATED"; loadPanelData(Source.SERVER) }
                                    .addOnFailureListener { notice = it.localizedMessage ?: "UPDATE FAILED" }
                            }) { Text("MAKE DEFAULT", fontSize = 9.sp) }
                            TextButton(onClick = {
                                val selectedClient = panelUsers.firstOrNull { it.uid == selectedPanelUserUid }
                                if (selectedClient == null) notice = "SELECT A CLIENT FIRST"
                                else db.collection("users").document(selectedClient.uid).update("panelUrl", site.url)
                                    .addOnSuccessListener { notice = "WEBSITE ASSIGNED TO ${selectedClient.name.uppercase()}"; loadPanelData(Source.SERVER) }
                                    .addOnFailureListener { notice = it.localizedMessage ?: "ASSIGNMENT FAILED" }
                            }) { Text("SET FOR USER", fontSize = 9.sp) }
                            TextButton(onClick = {
                                db.collection("panelWebsites").document(site.id).delete()
                                    .addOnSuccessListener { notice = "WEBSITE REMOVED"; loadPanelData(Source.SERVER) }
                                    .addOnFailureListener { notice = it.localizedMessage ?: "REMOVE FAILED" }
                            }) { Text("REMOVE", color = Color.Red, fontSize = 9.sp) }
                        }
                    }
                }
                if (sites.isEmpty()) Text("NO WEBSITES ADDED YET", color = Muted, fontSize = 10.sp)
            }
        }

        if (showPicker) {
            Column(
                Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 62.dp)
                    .widthIn(max = 290.dp).heightIn(max = 260.dp)
                    .background(Color(0xFFF1F5FC), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0xFFD7E2F2), RoundedCornerShape(16.dp))
                    .verticalScroll(rememberScrollState()).padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("AVAILABLE WEBSITES", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 11.sp, modifier = Modifier.padding(7.dp))
                sites.filter { !it.locked || isAdmin }.forEach { site ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(Color.White).clickable {
                                currentUrl = site.url
                                assignedUrl = site.url
                                if (!isAdmin) db.collection("users").document(uid).update("panelUrl", site.url)
                                showPicker = false
                            }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Language, null, tint = Blue, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(site.name, Modifier.weight(1f), color = Navy, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        if (site.url == defaultUrl) Text("DEFAULT", color = Color(0xFF16834A), fontSize = 8.sp)
                        if (site.locked) Icon(Icons.Default.Lock, null, tint = Muted, modifier = Modifier.size(13.dp))
                    }
                }
                if (sites.isEmpty()) Text("NO OTHER WEBSITES HAVE BEEN ADDED", color = Muted, fontSize = 9.sp, modifier = Modifier.padding(8.dp))
            }
        }

        if (notice.isNotBlank()) {
            Surface(Modifier.align(Alignment.TopCenter).padding(top = 10.dp, start = 12.dp, end = 60.dp), color = Color(0xFFEAF1FC), shape = RoundedCornerShape(12.dp)) {
                Text(notice.uppercase(), color = Navy, fontSize = 10.sp, modifier = Modifier.padding(10.dp))
            }
        }

        Row(
            Modifier.align(Alignment.BottomEnd).padding(12.dp)
                .background(Color(0xF20A2858), RoundedCornerShape(28.dp))
                .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(28.dp))
                .padding(horizontal = 5.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = { loadPanelData(Source.SERVER); panelWebViewRef?.reload() },
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                modifier = Modifier.height(36.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFE8EFFB), contentColor = Blue)
            ) { Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp)); Text("REFRESH", fontSize = 9.sp) }

            if (isAdmin) {
                FilledTonalButton(
                    onClick = {
                        val nextMode = !desktopMode
                        onDesktopModeChange(nextMode)
                        panelWebViewRef?.let { browser ->
                            configurePanelWebView(browser, nextMode)
                            // AndroidView.update reloads the active page once after the setting changes.
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                    modifier = Modifier.height(36.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = if (desktopMode) Gold else Color(0xFFE8EFFB), contentColor = Blue)
                ) { Icon(Icons.Default.Computer, null, modifier = Modifier.size(16.dp)); Text(if (desktopMode) "DESKTOP ON" else "DESKTOP", fontSize = 9.sp) }
            }

            FilledTonalButton(
                onClick = { showPicker = !showPicker; showAdmin = false },
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
                modifier = Modifier.height(36.dp),
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFE8EFFB), contentColor = Blue)
            ) { Icon(Icons.Default.SwapHoriz, null, modifier = Modifier.size(16.dp)); Text("CHANGE PANAL", fontSize = 9.sp) }
        }
    }
}

@Composable
private fun UsersScreen(onBack: () -> Unit) {
    data class U(val uid:String,val name:String,val email:String,val status:String)
    var users by remember { mutableStateOf<List<U>>(emptyList()) }
    var requests by remember { mutableStateOf<List<AccountRequest>>(emptyList()) }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var nm by remember { mutableStateOf("") }; var em by remember { mutableStateOf("") }; var pw by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<U?>(null) }; var edit by remember { mutableStateOf("") }
    var warn by remember { mutableStateOf<U?>(null) }; var wt by remember { mutableStateOf("") }; var wm by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(true) }; var mode by remember { mutableStateOf("temporary") }; var mins by remember { mutableStateOf("60") }
    var online by remember { mutableStateOf<Set<String>>(emptySet()) }
    val context = LocalContext.current
    var lastRequestDoc by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var lastUserDoc by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var hasMoreRequests by remember { mutableStateOf(false) }
    var hasMoreUsers by remember { mutableStateOf(false) }
    var apiTarget by remember { mutableStateOf<U?>(null) }
    var apiToken by remember { mutableStateOf("") }
    var apiLoaded by remember { mutableStateOf(false) }
    var apiBusy by remember { mutableStateOf(false) }
    var apiMessage by remember { mutableStateOf("") }
    var apiShowToken by remember { mutableStateOf(false) }
    var apiConnected by remember { mutableStateOf(false) }
    val apiScope = rememberCoroutineScope()

    fun openApiManagement(user: U) {
        apiTarget = user
        apiToken = ""
        apiLoaded = false
        apiBusy = false
        apiMessage = ""
        apiShowToken = false
        apiConnected = false
        val ref = db.collection("privateClientApiConfigs").document(user.uid)
        fun applyApiConfig(doc: DocumentSnapshot) {
            apiToken = doc.getString("token").orEmpty()
            apiConnected = doc.getBoolean("enabled") == true && apiToken.isNotBlank()
            apiLoaded = true
        }
        ref.get(Source.CACHE).addOnSuccessListener { cached ->
            if (cached.exists()) applyApiConfig(cached)
            else ref.get(Source.SERVER).addOnSuccessListener(::applyApiConfig)
                .addOnFailureListener { apiLoaded = true; apiMessage = it.localizedMessage ?: "Could not load API settings." }
        }.addOnFailureListener {
            ref.get(Source.SERVER).addOnSuccessListener(::applyApiConfig)
                .addOnFailureListener { error -> apiLoaded = true; apiMessage = error.localizedMessage ?: "Could not load API settings." }
        }
    }

    fun verifyAndSaveUserApi(user: U) {
        val value = apiToken.trim()
        if (value.isBlank()) { apiMessage = "Enter this user's Phonyva API token."; return }
        apiBusy = true
        apiMessage = "Verifying Balance, Numbers and Messages endpoints…"
        apiScope.launch {
            try {
                val balance = phonyvaApiGet(value, "balance")
                val numbers = phonyvaApiGet(value, "numbers?limit=1")
                val sms = phonyvaApiGet(value, "sms?limit=1")
                if (balance.optJSONArray("data") == null || numbers.optJSONArray("data") == null || sms.optJSONArray("data") == null) {
                    throw IllegalStateException("Unexpected response format from Phonyva.")
                }
                db.collection("privateClientApiConfigs").document(user.uid).set(mapOf(
                    "token" to value, "enabled" to true, "provider" to "phonyva",
                    "baseUrl" to PHONYVA_API_BASE, "updatedAt" to FieldValue.serverTimestamp()
                )).addOnSuccessListener {
                    apiToken = value
                    apiConnected = true
                    apiBusy = false
                    apiMessage = "API verified and connected for ${user.name}."
                }.addOnFailureListener { error ->
                    apiBusy = false
                    apiMessage = error.localizedMessage ?: "Could not save this user's API settings."
                }
            } catch (error: Exception) {
                apiBusy = false
                apiMessage = error.localizedMessage ?: "API verification failed. Check the token."
            }
        }
    }

    fun disconnectUserApi(user: U) {
        apiBusy = true
        db.collection("privateClientApiConfigs").document(user.uid)
            .update(mapOf("enabled" to false, "updatedAt" to FieldValue.serverTimestamp()))
            .addOnSuccessListener {
                apiConnected = false
                apiBusy = false
                apiMessage = "API disconnected. Saved token retained."
            }.addOnFailureListener { error ->
                apiBusy = false
                apiMessage = error.localizedMessage ?: "Could not disconnect API."
            }
    }

    fun loadRequests(source: Source, append: Boolean = false) {
        val base = db.collection("accountRequests")
        val query = if (append && lastRequestDoc != null) base.startAfter(lastRequestDoc!!).limit(20) else base.limit(20)
        query.get(source).addOnSuccessListener { page ->
            val mapped = page.documents.map { d ->
                AccountRequest(d.id, d.getString("fullName") ?: "Unnamed",
                    d.getString("mobile") ?: "", d.getString("email") ?: "",
                    d.getString("message") ?: "", d.getString("status") ?: "pending")
            }
            requests = if (append) requests + mapped else mapped
            lastRequestDoc = page.documents.lastOrNull() ?: if (append) lastRequestDoc else null
            hasMoreRequests = page.documents.size >= 20
            if (source == Source.CACHE && page.isEmpty()) loadRequests(Source.SERVER)
        }.addOnFailureListener { error ->
            if (source == Source.CACHE) loadRequests(Source.SERVER)
            else notice = error.localizedMessage ?: "Could not load requests"
        }
    }

    fun loadUsers(source: Source, append: Boolean = false) {
        val base = db.collection("users")
        val query = if (append && lastUserDoc != null) base.startAfter(lastUserDoc!!).limit(20) else base.limit(20)
        query.get(source).addOnSuccessListener { page ->
            val mapped = page.documents.filter { d -> d.getString("role")?.lowercase() != "admin" }
                .map { d -> U(d.id, d.getString("fullName") ?: d.getString("email") ?: d.id,
                    d.getString("email") ?: "", d.getString("status") ?: "active") }
            users = if (append) users + mapped else mapped
            lastUserDoc = page.documents.lastOrNull() ?: if (append) lastUserDoc else null
            hasMoreUsers = page.documents.size >= 20
            if (source == Source.CACHE && page.isEmpty()) loadUsers(Source.SERVER)
        }.addOnFailureListener { error ->
            if (source == Source.CACHE) loadUsers(Source.SERVER)
            else notice = error.localizedMessage ?: "Could not load users"
        }
    }

    fun refresh() {
        // Explicit refresh checks the server; ordinary screen entry is cache-first.
        loadRequests(Source.SERVER)
        loadUsers(Source.SERVER)
    }

    fun loadMoreRequests() { if (hasMoreRequests) loadRequests(Source.SERVER, append = true) }
    fun loadMoreUsers() { if (hasMoreUsers) loadUsers(Source.SERVER, append = true) }
    fun saveUserChange(uid: String, fields: Map<String, Any>, message: String, after: () -> Unit = {}) {
        val current = users.firstOrNull { it.uid == uid }
        val hasChanges = fields.any { (key, value) ->
            when (key) {
                "status" -> current?.status != value
                "fullName" -> current?.name != value
                else -> true
            }
        }
        if (!hasChanges) {
            notice = "No changes to save."
            after()
            return
        }
        busy = true
        db.collection("users").document(uid).update(fields)
            .addOnSuccessListener {
                busy = false
                val newStatus = fields["status"] as? String
                val newName = fields["fullName"] as? String
                users = users.map { user ->
                    if (user.uid == uid) user.copy(
                        name = newName ?: user.name,
                        status = newStatus ?: user.status
                    ) else user
                }
                notice = message
                after()
            }
            .addOnFailureListener { busy = false; notice = it.localizedMessage ?: "Could not update user." }
    }
    LaunchedEffect(Unit) { loadRequests(Source.CACHE); loadUsers(Source.CACHE) }
    LaunchedEffect(notice) {
        if (notice.isNotBlank()) {
            delay(4000)
            notice = ""
        }
    }
    DisposableEffect(Unit) {
        // One shared query listener replaces one listener per registered user.
        // Only online presence documents are downloaded and tracked.
        val registration = db.collection("presence")
            .whereEqualTo("online", true)
            .addSnapshotListener { snapshot, error ->
                if (error == null) online = snapshot?.documents?.map { it.id }?.toSet().orEmpty()
            }
        onDispose { registration.remove() }
    }
    Column(Modifier.fillMaxSize().background(Pale).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconButton(onClick=onBack){Icon(Icons.Default.ArrowBack,"Back",tint=Blue)}
            Column(Modifier.weight(1f)){Text("USERS",color=Navy,fontSize=22.sp,fontWeight=FontWeight.ExtraBold);Text("Manage accounts and access",color=Muted,fontSize=11.sp)}
            IconButton(onClick={refresh()}){Icon(Icons.Default.Refresh,"Refresh",tint=Blue)}
        }
        Button(onClick={add=true},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Blue)){Icon(Icons.Default.PersonAdd,null);Text(" ADD USER")}
        if(notice.isNotBlank()) NoticeCard(notice)
        SectionHeading("ACCOUNT REQUESTS",requests.count { it.status=="pending" }.toString()+" PENDING")
        requests.forEach { q ->
            Column(Modifier.fillMaxWidth().padding(bottom=8.dp).background(Color.White,RoundedCornerShape(15.dp)).padding(12.dp)) {
                Text(q.name,color=Navy,fontWeight=FontWeight.Bold);Text(q.email+"  "+q.mobile,color=Muted,fontSize=10.sp);StatusPill(q.status)
                if(q.status=="pending") Row {
                    TextButton(onClick={
                        db.collection("accountRequests").document(q.id).update("status","approved")
                            .addOnSuccessListener {
                                requests = requests.map { item -> if (item.id == q.id) item.copy(status = "approved") else item }
                                notice = "Approved. Use ADD USER to create login."
                            }
                    }){Text("APPROVE")}
                    TextButton(onClick={
                        db.collection("accountRequests").document(q.id).update("status","rejected")
                            .addOnSuccessListener {
                                requests = requests.map { item -> if (item.id == q.id) item.copy(status = "rejected") else item }
                            }
                    }){Text("REJECT")}
                }
            }
        }
        if (hasMoreRequests) OutlinedButton(onClick = { loadMoreRequests() }, modifier = Modifier.fillMaxWidth()) { Text("LOAD MORE REQUESTS") }
        SectionHeading("REGISTERED USERS",users.size.toString()+" LOADED")
        users.forEach { u ->
            Column(Modifier.fillMaxWidth().padding(bottom=9.dp).background(Color(0xFF101A2D),RoundedCornerShape(18.dp)).border(1.dp,listOf(Color(0xFF2878C8),Color(0xFF7956C8),Color(0xFF168C88),Color(0xFFB77932))[users.indexOf(u)%4],RoundedCornerShape(18.dp)).padding(14.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)){Text(u.name,color=Color(0xFFF1F6FF),fontWeight=FontWeight.ExtraBold,fontSize=15.sp);Text(u.email,color=Color(0xFF9CB4D2),fontSize=10.sp)}
                    Text(if(u.uid in online) "● ONLINE" else "○ OFFLINE",color=if(u.uid in online) Color(0xFF5BE3A0) else Color(0xFF9BAAC0),fontSize=9.sp,fontWeight=FontWeight.Bold)
                }
                StatusPill(u.status)
                OutlinedButton(
                    onClick = { openApiManagement(u) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF8BC5FF)),
                    border = BorderStroke(1.dp, Color(0xFF2878C8)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.VpnKey, null, tint = Color(0xFF8BC5FF))
                    Spacer(Modifier.width(8.dp))
                    Text("API MANAGEMENT", fontWeight = FontWeight.ExtraBold, letterSpacing = .7.sp)
                }
                Row {
                    TextButton(onClick = {
                        val userEmail = u.email.trim()
                        if (userEmail.isBlank()) notice = "THIS USER HAS NO REGISTERED EMAIL ADDRESS"
                        else {
                            busy = true
                            auth.sendPasswordResetEmail(userEmail).addOnCompleteListener { task ->
                                busy = false
                                notice = if (task.isSuccessful) "PASSWORD RESET EMAIL SENT TO $userEmail" else (task.exception?.localizedMessage ?: "COULD NOT SEND PASSWORD RESET EMAIL")
                            }
                        }
                    }) { Text("RESET PASSWORD") }
                    TextButton(onClick={target=u;edit=u.name}){Text("EDIT NAME")}
                    TextButton(onClick={
                        warn=u;wt="";wm="";enabled=true;mode="temporary";mins="60"
                        val warningRef = db.collection("userWarnings").document(u.uid)
                        fun applySavedWarning(saved: DocumentSnapshot) {
                            wt=saved.getString("title")?:""
                            wm=saved.getString("message")?:""
                            enabled=saved.getBoolean("enabled")?:true
                            mode=saved.getString("mode")?:"temporary"
                            val expiry=saved.getLong("expiresAt")
                            if(expiry!=null) mins=(((expiry-System.currentTimeMillis()).coerceAtLeast(60000L))/60000L).toString()
                        }
                        warningRef.get(Source.CACHE).addOnSuccessListener { cached ->
                            if (cached.exists()) applySavedWarning(cached)
                            else warningRef.get(Source.SERVER).addOnSuccessListener { applySavedWarning(it) }
                        }.addOnFailureListener {
                            warningRef.get(Source.SERVER).addOnSuccessListener(::applySavedWarning)
                        }
                    }){Text("WARNING ⚠️")}
                }
                Row {
                    TextButton(onClick={saveUserChange(u.uid,mapOf("status" to if(u.status=="active") "blocked" else "active"),"Access status updated.")}){Text(if(u.status=="active") "BLOCK ACCESS" else "UNBLOCK")}
                    TextButton(onClick={saveUserChange(u.uid,mapOf("status" to if(u.status=="suspended") "active" else "suspended"),"Suspension status updated.")}){Text(if(u.status=="suspended") "UNSUSPEND" else "SUSPEND")}
                }
                TextButton(onClick={saveUserChange(u.uid,mapOf("status" to "deleted"),"Profile removed. Firebase Authentication account still exists; app access is denied.")}){Text("DELETE PROFILE / REVOKE APP ACCESS",color=Color.Red)}
            }
        }
        if (hasMoreUsers) OutlinedButton(onClick = { loadMoreUsers() }, modifier = Modifier.fillMaxWidth()) { Text("LOAD MORE USERS") }
    }
    if(add) AlertDialog(onDismissRequest={if(!busy)add=false},title={Text("ADD USER")},text={Column {
        PayField("Full name",nm,{nm=it},Icons.Default.Person)
        PayField("Email",em,{em=it},Icons.Default.Email,KeyboardType.Email)
        SecurePasswordField(pw,{pw=it},false,{},"Password (6+ characters)")
    }},confirmButton={TextButton(enabled=!busy,onClick={
        if(nm.isBlank()||em.isBlank()||pw.length<6) notice="Enter name, email and password (minimum 6 characters)."
        else {
            busy = true
            val secondaryApp = try {
                FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, "IPRN_PAY_USER_CREATOR")
                    ?: FirebaseApp.getInstance("IPRN_PAY_USER_CREATOR")
            } catch (e: Exception) {
                busy = false
                notice = e.localizedMessage ?: "Could not initialize secure account creation."
                null
            }
            if (secondaryApp != null) {
                val secondaryAuth = FirebaseAuth.getInstance(secondaryApp)
                secondaryAuth.createUserWithEmailAndPassword(em.trim(), pw)
                    .addOnSuccessListener { result ->
                        val newUid = result.user?.uid
                        if (newUid == null) {
                            secondaryAuth.signOut(); secondaryApp.delete()
                            busy = false; notice = "Account was created but its user ID was not returned."
                        } else {
                            db.collection("users").document(newUid).set(mapOf(
                                "fullName" to nm.trim(), "email" to em.trim(), "role" to "user",
                                "status" to "active", "createdAt" to FieldValue.serverTimestamp()
                            )).addOnSuccessListener {
                                secondaryAuth.signOut(); secondaryApp.delete()
                                busy = false; notice = "User account created."
                                add = false; nm = ""; em = ""; pw = ""; loadUsers(Source.SERVER)
                            }.addOnFailureListener { error ->
                                result.user?.delete()?.addOnCompleteListener {
                                    secondaryAuth.signOut(); secondaryApp.delete()
                                    busy = false
                                    notice = error.localizedMessage ?: "Could not save the user profile. The new login was rolled back."
                                }
                            }
                        }
                    }
                    .addOnFailureListener { error ->
                        secondaryApp.delete()
                        busy = false
                        notice = error.localizedMessage ?: "Could not create the user account."
                    }
            }
        }
    }){Text("CREATE")}},dismissButton={TextButton(onClick={add=false}){Text("CANCEL")}})
    target?.let { u -> AlertDialog(onDismissRequest={target=null},title={Text("EDIT NAME")},text={OutlinedTextField(value=edit,onValueChange={edit=it},label={Text("Full name")})},confirmButton={TextButton(onClick={saveUserChange(u.uid,mapOf("fullName" to edit.trim()),"Name updated."){target=null}}){Text("SAVE")}},dismissButton={TextButton(onClick={target=null}){Text("CANCEL")}}) }
    apiTarget?.let { user ->
        AlertDialog(
            onDismissRequest = { if (!apiBusy) apiTarget = null },
            title = {
                Column {
                    Text("API MANAGEMENT", color = Navy, fontWeight = FontWeight.ExtraBold)
                    Text(user.name + "  •  " + user.email, color = Muted, fontSize = 10.sp)
                }
            },
            text = {
                Column {
                    if (!apiLoaded) {
                        CircularProgressIndicator(color = Blue, modifier = Modifier.size(28.dp))
                        Text("Loading saved API settings…", color = Muted, fontSize = 11.sp)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("PHONYVA API STATUS", modifier = Modifier.weight(1f), color = Navy, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            StatusPill(if (apiConnected) "CONNECTED" else "DISCONNECTED")
                        }
                        OutlinedTextField(
                            value = apiToken,
                            onValueChange = { apiToken = it },
                            label = { Text("User's Phonyva API token") },
                            singleLine = true,
                            visualTransformation = if (apiShowToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { apiShowToken = !apiShowToken }) {
                                    Text(if (apiShowToken) "HIDE" else "SHOW", fontSize = 9.sp)
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                        )
                        Text("Changes affect only this user's saved API configuration.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                    if (apiMessage.isNotBlank()) Text(apiMessage, color = if (apiMessage.contains("failed", true) || apiMessage.contains("could not", true)) Color(0xFFB3261E) else Blue, fontSize = 10.sp, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(enabled = apiLoaded && !apiBusy && apiToken.isNotBlank(), onClick = { verifyAndSaveUserApi(user) }) {
                        Text(if (apiConnected) "SAVE & CONNECT" else "CONNECT & VERIFY")
                    }
                    if (apiConnected) TextButton(enabled = !apiBusy, onClick = { disconnectUserApi(user) }) {
                        Text("DISCONNECT", color = Color(0xFFB3261E))
                    }
                    TextButton(enabled = !apiBusy, onClick = { apiTarget = null }) { Text("CLOSE") }
                }
            }
        )
    }
    warn?.let { u -> AlertDialog(onDismissRequest={warn=null},title={Text("WARNING ⚠️")},text={Column {
        Row(verticalAlignment=Alignment.CenterVertically){Text("Warning ON",Modifier.weight(1f));Switch(checked=enabled,onCheckedChange={enabled=it})}
        OutlinedTextField(value=wt,onValueChange={wt=it},label={Text("Title")})
        OutlinedTextField(value=wm,onValueChange={wm=it},label={Text("Message")},minLines=3)
        Row(verticalAlignment=Alignment.CenterVertically){RadioButton(selected=mode=="permanent",onClick={mode="permanent"});Text("Permanent");RadioButton(selected=mode=="temporary",onClick={mode="temporary"});Text("Temporary")}
        if(mode=="temporary") OutlinedTextField(value=mins,onValueChange={mins=it.filter(Char::isDigit)},label={Text("Duration (minutes)")},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
    }},confirmButton={TextButton(onClick={
        val duration=mins.toLongOrNull()?:60L
        if(enabled&&(wt.isBlank()||wm.isBlank()||(mode=="temporary"&&duration<1))) notice="Complete warning details."
        else {
            val expiry: Any? = if (enabled && mode == "temporary") System.currentTimeMillis() + duration * 60000L else null
            busy = true
            db.collection("userWarnings").document(u.uid).set(mapOf(
                "enabled" to enabled, "title" to wt, "message" to wm, "mode" to mode,
                "expiresAt" to expiry, "updatedAt" to FieldValue.serverTimestamp()
            )).addOnSuccessListener {
                busy = false; notice = "Warning settings saved."; warn = null
            }.addOnFailureListener {
                busy = false; notice = it.localizedMessage ?: "Could not save warning."
            }
        }
    }){Text("SAVE")}},dismissButton={TextButton(onClick={warn=null}){Text("CANCEL")}}) }
}
@Composable
private fun SectionHeading(title: String, trailing: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Navy, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.weight(1f))
        Text(trailing, color = Blue, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StatusPill(value: String) {
    Surface(color = if (value.lowercase() == "pending") Color(0xFFFFF1D1) else if (value.lowercase() == "approved" || value.lowercase() == "active" || value.lowercase() == "admin" || value.lowercase() == "user") Color(0xFFE4F5EC) else Color(0xFFFCE9E9), shape = RoundedCornerShape(30.dp)) {
        Text(value.uppercase(), color = Navy, fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
    }
}

@Composable
private fun EmptyCard(text: String) {
    Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) { Text(text, color = Muted, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(15.dp)) }
}

@Composable
private fun BrandHeader() {
    Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Navy, Blue)), RoundedCornerShape(22.dp)).padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(painter = painterResource(R.drawable.iprn_pay_icon), contentDescription = "IPRN PAY logo", modifier = Modifier.size(56.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("IPRN PAY", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            Text("PAYMENTS  •  TRUST  •  SIMPLICITY", color = Color(0xFFD9E6FF), fontSize = 8.sp, letterSpacing = .8.sp)
        }
        Icon(Icons.Default.VerifiedUser, null, tint = Gold, modifier = Modifier.size(25.dp))
    }
}

@Composable
private fun PayField(label: String, value: String, onValue: (String) -> Unit, icon: androidx.compose.ui.graphics.vector.ImageVector, type: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(value = value, onValueChange = onValue, label = { Text(label) }, leadingIcon = { Icon(icon, null, tint = Blue) }, keyboardOptions = KeyboardOptions(keyboardType = type), singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), shape = RoundedCornerShape(15.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFFD4DDEC), focusedLabelColor = Blue, cursorColor = Blue))
}

@Composable
private fun SecurePasswordField(value: String, onValue: (String) -> Unit, visible: Boolean, onToggle: () -> Unit, label: String = "Password") {
    OutlinedTextField(value = value, onValueChange = onValue, label = { Text(label) }, leadingIcon = { Icon(Icons.Default.Lock, null, tint = Blue) }, trailingIcon = {
        IconButton(onClick = onToggle) { Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = if (visible) "Hide password" else "Show password", tint = Muted) }
    }, visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = RoundedCornerShape(15.dp), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFFD4DDEC)))
}

@Composable
private fun GoldBlueButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit, enabled: Boolean = true) {
    Button(onClick = action, enabled = enabled, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.buttonColors(containerColor = Blue)) {
        Icon(icon, null, tint = Gold); Spacer(Modifier.width(10.dp)); Text(label, color = Color.White, fontWeight = FontWeight.ExtraBold, letterSpacing = .8.sp)
    }
}

@Composable
private fun NoticeCard(text: String) {
    Surface(color = Color(0xFFEAF1FC), shape = RoundedCornerShape(13.dp)) { Text(text, color = Navy, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(12.dp)) }
}


private const val PHONYVA_API_BASE = "https://panel.phonyva.com/api/v1/"
private const val UNIXSMS_API_BASE = "https://agent-api.unixsms.com/v1/"

private suspend fun unixSmsApiRequest(token: String, path: String, method: String = "GET", body: org.json.JSONObject? = null): org.json.JSONObject =
    withContext(Dispatchers.IO) {
        val connection = (java.net.URL(UNIXSMS_API_BASE + path).openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Idempotency-Key", java.util.UUID.randomUUID().toString())
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val response = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = org.json.JSONObject(response)
            if (code !in 200..299 || !json.optBoolean("success", false)) {
                val error = json.optJSONObject("error")
                throw IllegalStateException(error?.optString("message")?.takeIf { !it.isNullOrBlank() }
                    ?: "UnixSMS API HTTP $code")
            }
            json
        } finally { connection.disconnect() }
    }

private suspend fun phonyvaApiGet(token: String, path: String): org.json.JSONObject =
    withContext(Dispatchers.IO) {
        val connection = (java.net.URL(PHONYVA_API_BASE + path).openConnection() as java.net.HttpURLConnection).apply {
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
            if (code !in 200..299) throw IllegalStateException("Phonyva API HTTP $code")
            org.json.JSONObject(body)
        } finally { connection.disconnect() }
    }

@Composable
private fun PhonyvaApiSection(uid: String, selectedTab: Int) {
    val scope = rememberCoroutineScope()
    var token by remember(uid) { mutableStateOf("") }
    var unixSmsToken by remember(uid) { mutableStateOf("") }
    var loaded by remember(uid) { mutableStateOf(false) }
    var showAddApi by remember { mutableStateOf(false) }
    var tokenInput by remember { mutableStateOf("") }
    var unixSmsTokenInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var balanceRows by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var records by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var fetchedTab by remember { mutableIntStateOf(-1) }
    var copiedCodeRecord by remember { mutableIntStateOf(-1) }
    val context = LocalContext.current

    LaunchedEffect(uid) {
        fun applyConfig(doc: DocumentSnapshot) {
            token = if (doc.getBoolean("enabled") == true && doc.getString("provider") == "phonyva") doc.getString("token").orEmpty() else ""
            unixSmsToken = if (doc.getBoolean("unixsmsEnabled") == true) doc.getString("unixsmsToken").orEmpty() else ""
            loaded = true
        }
        db.collection("privateClientApiConfigs").document(uid).get(Source.CACHE)
            .addOnSuccessListener { cached ->
                if (cached.exists()) applyConfig(cached)
                else db.collection("privateClientApiConfigs").document(uid).get(Source.SERVER)
                    .addOnSuccessListener { applyConfig(it) }
                    .addOnFailureListener {
                        loaded = true
                        message = it.localizedMessage ?: "Could not load saved API configuration."
                    }
            }
            .addOnFailureListener {
                db.collection("privateClientApiConfigs").document(uid).get(Source.SERVER)
                    .addOnSuccessListener { applyConfig(it) }
                    .addOnFailureListener { error ->
                        loaded = true
                        message = error.localizedMessage ?: "Could not load saved API configuration."
                    }
            }
    }

    fun connectApi(value: String) {
        if (value.isBlank()) { message = "Enter your Phonyva API token."; return }
        busy = true
        message = "Testing one token against Balance, Numbers and Messages…"
        scope.launch {
            try {
                val balance = phonyvaApiGet(value, "balance")
                val numbers = phonyvaApiGet(value, "numbers?limit=1")
                val sms = phonyvaApiGet(value, "sms?limit=1")
                if (balance.optJSONArray("data") == null || numbers.optJSONArray("data") == null || sms.optJSONArray("data") == null) {
                    throw IllegalStateException("Unexpected response format from one of the Phonyva endpoints.")
                }
                if (value == token && token.isNotBlank()) {
                    busy = false; showAddApi = false; tokenInput = ""
                    message = "Phonyva API token verified. No settings change was needed."
                    return@launch
                }
                db.collection("privateClientApiConfigs").document(uid).set(mapOf(
                    "token" to value, "enabled" to true, "provider" to "phonyva",
                    "baseUrl" to PHONYVA_API_BASE, "updatedAt" to FieldValue.serverTimestamp()
                )).addOnSuccessListener {
                    token = value; busy = false; showAddApi = false; tokenInput = ""
                    fetchedTab = -1
                    message = "Phonyva API connected. One token is active for all three sections."
                }.addOnFailureListener { error ->
                    busy = false; message = error.localizedMessage ?: "Could not save API configuration."
                }
            } catch (error: Exception) {
                busy = false
                message = error.localizedMessage ?: "API connection failed. Check the token."
            }
        }
    }

    fun connectUnixSms(value: String) {
        if (value.isBlank()) { message = "Enter your UnixSMS Agent API key."; return }
        busy = true
        message = "Testing UnixSMS access to ranges, inventory and billing…"
        scope.launch {
            try {
                unixSmsApiRequest(value, "ranges?page=1&page_size=1")
                unixSmsApiRequest(value, "numbers?page=1&page_size=1")
                unixSmsApiRequest(value, "billing/summary")
                db.collection("privateClientApiConfigs").document(uid).set(
                    mapOf("unixsmsToken" to value, "unixsmsEnabled" to true,
                        "unixsmsBaseUrl" to UNIXSMS_API_BASE, "unixsmsUpdatedAt" to FieldValue.serverTimestamp()),
                    SetOptions.merge()
                ).addOnSuccessListener {
                    unixSmsToken = value
                    unixSmsTokenInput = ""
                    showAddApi = false
                    busy = false
                    fetchedTab = -1
                    message = "UnixSMS API verified and saved. Phonyva settings were left unchanged."
                }.addOnFailureListener { error ->
                    busy = false
                    message = error.localizedMessage ?: "Could not save UnixSMS API settings."
                }
            } catch (error: Exception) {
                busy = false
                message = error.localizedMessage ?: "UnixSMS connection failed. Check the API key and permissions."
            }
        }
    }

    fun refreshCurrent() {
        if (token.isBlank() && unixSmsToken.isBlank()) { message = "Connect Phonyva or UnixSMS from the ME tab first."; return }
        busy = true
        message = when (selectedTab) { 0 -> "Fetching live balance…"; 3 -> "Fetching your numbers…"; else -> "Fetching your messages…" }
        scope.launch {
            try {
                if (selectedTab == 0) {
                    val parsed = mutableListOf<Pair<String, String>>()
                    if (token.isNotBlank()) {
                    val json = phonyvaApiGet(token, "balance")
                    val data = json.optJSONArray("data") ?: org.json.JSONArray()
                    for (i in 0 until data.length()) {
                        val item = data.optJSONObject(i) ?: continue
                        val currency = item.optString("currency", "UNKNOWN").uppercase()
                        if (currency != "USD" && currency != "INR") continue
                        val available = item.optDouble("available", item.optString("available").toDoubleOrNull() ?: 0.0)
                        val processing = item.optDouble("processing", item.optString("processing").toDoubleOrNull() ?: 0.0)
                        val symbol = if (currency == "INR") "₹" else "$"
                        parsed.add(currency to (symbol + String.format(java.util.Locale.US, "%.2f", available + processing) +
                            "  •  Available " + String.format(java.util.Locale.US, "%.2f", available) +
                            "  •  Processing " + String.format(java.util.Locale.US, "%.2f", processing)))
                    }
                    }
                    if (unixSmsToken.isNotBlank()) {
                        val unix = unixSmsApiRequest(unixSmsToken, "billing/summary")
                        val data = unix.optJSONObject("data")
                        val balances = data?.optJSONArray("balances") ?: org.json.JSONArray()
                        for (i in 0 until balances.length()) {
                            val item = balances.optJSONObject(i) ?: continue
                            val currency = item.optString("currency", "USD").uppercase()
                            val amount = item.optDouble("amount", 0.0)
                            parsed.add("UNIXSMS $currency" to (String.format(java.util.Locale.US, "%.2f", amount) + "  •  Agent balance"))
                        }
                        val month = data?.optJSONArray("current_month") ?: org.json.JSONArray()
                        for (i in 0 until month.length()) {
                            val item = month.optJSONObject(i) ?: continue
                            val currency = item.optString("currency", "USD").uppercase()
                            parsed.add("UNIXSMS $currency MONTH" to (String.format(java.util.Locale.US, "%.2f", item.optDouble("amount", 0.0)) + "  •  Current month"))
                        }
                    }
                    balanceRows = parsed
                    message = if (parsed.isEmpty()) "Connected, but no provider balance was returned." else "Balances updated from connected providers."
                } else {
                    val parsed = mutableListOf<Pair<String, String>>()
                    if (token.isNotBlank()) {
                    val endpoint = if (selectedTab == 3) "numbers?limit=50" else "sms?limit=50"
                    val json = phonyvaApiGet(token, endpoint)
                    val data = json.optJSONArray("data") ?: org.json.JSONArray()
                    for (i in 0 until data.length()) {
                        val item = data.optJSONObject(i) ?: continue
                        fun field(vararg keys: String): String = keys.firstNotNullOfOrNull { key ->
                            item.optString(key).takeIf { it.isNotBlank() && it != "null" }
                        }.orEmpty()
                        val title = if (selectedTab == 3)
                            field("number", "phone_number", "phone", "mobile", "msisdn").ifBlank { "Number record ${i + 1}" }
                        else field("recipient", "to", "phone_number", "number", "phone", "mobile", "msisdn", "sender", "from")
                            .ifBlank { "Message ${i + 1}" }
                        val detail = if (selectedTab == 3)
                            listOf(field("country", "country_name"), field("service", "name"), field("status")).filter { it.isNotBlank() }.joinToString(" • ")
                        else listOf(
                            field("message", "body", "text", "content"),
                            field("created_at", "date", "received_at"),
                            field("sender", "from").takeIf { it.isNotBlank() && it != title }?.let { "From: $it" }.orEmpty()
                        ).filter { it.isNotBlank() }.joinToString(" • ")
                        parsed.add(title to detail)
                    }
                    }
                    if (selectedTab == 4 && unixSmsToken.isNotBlank()) {
                        val unix = unixSmsApiRequest(unixSmsToken, "cdr?page=1&page_size=50")
                        val items = unix.optJSONObject("data")?.optJSONArray("items") ?: org.json.JSONArray()
                        val seen = parsed.map { it.first + "|" + it.second }.toMutableSet()
                        for (i in 0 until items.length()) {
                            val item = items.optJSONObject(i) ?: continue
                            val number = item.optString("number")
                            val service = item.optString("cli")
                            val body = item.optString("message_text")
                            val time = item.optString("message_at")
                            val title = "UNIXSMS • " + number.ifBlank { "MESSAGE ${i + 1}" }
                            val detail = listOf(service, body, time).filter { it.isNotBlank() }.joinToString(" • ")
                            if (seen.add(title + "|" + detail)) parsed.add(title to detail)
                        }
                    }
                    records = parsed
                    message = if (parsed.isEmpty()) "No records returned by connected providers." else "${parsed.size} records loaded from connected providers."
                }
                fetchedTab = selectedTab
            } catch (error: Exception) {
                message = error.localizedMessage ?: "Could not fetch data from Phonyva."
            } finally { busy = false }
        }
    }

    LaunchedEffect(uid, selectedTab, loaded, token) {
        if (loaded && token.isNotBlank() && fetchedTab != selectedTab && selectedTab in listOf(0, 3, 4)) refreshCurrent()
    }

    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp))
        .border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(20.dp)).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (selectedTab == 0) {
            Text("MY BALANCE", color = Navy, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            if (!loaded) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (token.isBlank() && unixSmsToken.isBlank()) Text("Connect Phonyva or UnixSMS to view your live balance.", color = Muted, fontSize = 12.sp)
            else if (balanceRows.isEmpty()) Text(if (busy) "Fetching live balance…" else "Balance will appear here after refresh.", color = Muted, fontSize = 12.sp)
            else balanceRows.forEach { row ->
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(listOf(Color(0xFF071A3D), Color(0xFF1459B2), Color(0xFFB87916))), RoundedCornerShape(23.dp))
                        .border(1.dp, Color(0xFFFFD77A), RoundedCornerShape(23.dp))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("MY BALANCE", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text("LIVE PHONYVA ACCOUNT", color = Color(0xFFD9E6FF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                        Surface(color = Color(0x33FFFFFF), shape = RoundedCornerShape(20.dp)) {
                            Text(row.first, color = Gold, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                        }
                    }
                    Text(row.second.substringBefore("  •"), color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
                    HorizontalDivider(color = Color(0x66FFFFFF))
                    Text(row.second.substringAfter("  •", ""), color = Color(0xFFEAF1FC), fontSize = 11.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    TextButton(onClick = { showAddApi = true }) {
                    Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                    Text(if (token.isBlank()) "ADD PHONYVA" else "CHANGE PHONYVA", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { showAddApi = true; unixSmsTokenInput = unixSmsToken }) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Text(if (unixSmsToken.isBlank()) "ADD UNIXSMS" else "CHANGE UNIXSMS", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = { refreshCurrent() }, enabled = (token.isNotBlank() || unixSmsToken.isNotBlank()) && !busy) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(15.dp)); Text("REFRESH", fontSize = 10.sp)
                }
            }
        } else {
            Text(if (selectedTab == 3) "MY NUMBERS" else "MY MESSAGES", color = Navy, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            if (token.isBlank() && loaded) Text("Connect your Phonyva API in the ME tab to load this section.", color = Muted, fontSize = 13.sp)
            else if (busy && records.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (records.isEmpty()) Text("No records loaded yet.", color = Muted, fontSize = 13.sp)
            else records.forEachIndexed { index, item ->
                val cardColors = if (selectedTab == 3) {
                    listOf(Color(0xFF081B38), Color(0xFF124A80), Color(0xFF176078))
                } else when (index % 3) {
                    0 -> listOf(Color(0xFF21143D), Color(0xFF49306D), Color(0xFF263B70))
                    1 -> listOf(Color(0xFF102A46), Color(0xFF174F69), Color(0xFF245078))
                    else -> listOf(Color(0xFF302044), Color(0xFF56345D), Color(0xFF263D68))
                }
                Column(
                    Modifier.fillMaxWidth()
                        .background(Brush.linearGradient(cardColors), RoundedCornerShape(17.dp))
                        .border(1.dp, if (selectedTab == 3) Color(0xFF69C4E8) else Color(0xFF9B80D4), RoundedCornerShape(17.dp))
                        .padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(item.first, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    if (item.second.isNotBlank()) Text(item.second, color = Color(0xFFE4E8FF), fontSize = 13.sp, lineHeight = 19.sp)
                    if (selectedTab == 4) {
                        val messageText = item.second.substringBefore(" • ")
                        val verificationCode = Regex("(?<![\\d-])\\d{4,8}(?![\\d-])").find(messageText)?.value
                        if (verificationCode != null) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = {
                                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Verification code", verificationCode))
                                    copiedCodeRecord = index
                                }) {
                                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(if (copiedCodeRecord == index) "COPIED!" else "COPY CODE", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { fetchedTab = -1; refreshCurrent() }, enabled = token.isNotBlank() && !busy) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(15.dp)); Text("REFRESH")
                }
            }
        }
        if (message.isNotBlank()) Text(message, color = if (message.contains("failed", true) || message.contains("could not", true) || message.contains("error", true)) Color(0xFFB3261E) else Muted, fontSize = 10.sp)
    }

    if (showAddApi) AlertDialog(
        onDismissRequest = { if (!busy) showAddApi = false },
        title = { Text("CONNECT PHONYVA API") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Provider keys are saved independently. Connecting UnixSMS does not replace Phonyva.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(value = tokenInput, onValueChange = { tokenInput = it }, label = { Text("Phonyva API token") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = unixSmsTokenInput, onValueChange = { unixSmsTokenInput = it },
                label = { Text("UnixSMS Agent API key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        } },
        confirmButton = { Column(horizontalAlignment = Alignment.End) {
            TextButton(onClick = { connectApi(tokenInput.trim()) }, enabled = !busy && tokenInput.isNotBlank()) { Text("SAVE PHONYVA") }
            TextButton(onClick = { connectUnixSms(unixSmsTokenInput.trim()) }, enabled = !busy && unixSmsTokenInput.isNotBlank()) { Text(if (busy) "TESTING…" else "TEST & SAVE UNIXSMS") }
        } },
        dismissButton = { TextButton(onClick = { showAddApi = false }, enabled = !busy) { Text("CANCEL") } }
    )
}


@Composable
private fun WithdrawalSection(uid: String, userName: String, isAdmin: Boolean) {
    var amount by remember(uid) { mutableStateOf("") }
    var paymentAddress by remember(uid) { mutableStateOf("") }
    var notice by remember(uid) { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var requests by remember(uid, isAdmin) { mutableStateOf<List<WithdrawalRecord>>(emptyList()) }
    var notifications by remember(uid) { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    DisposableEffect(uid, isAdmin) {
        val requestsQuery = if (isAdmin) {
            db.collection("withdrawalRequests").limit(100)
        } else {
            db.collection("withdrawalRequests").whereEqualTo("userId", uid).limit(50)
        }
        val requestListener = requestsQuery.addSnapshotListener { snapshot, error ->
            if (error == null) {
                requests = snapshot?.documents.orEmpty().map { doc ->
                    WithdrawalRecord(
                        id = doc.id,
                        userId = doc.getString("userId").orEmpty(),
                        userName = doc.getString("userName") ?: "IPRN PAY USER",
                        amount = doc.getDouble("amount") ?: doc.getLong("amount")?.toDouble() ?: 0.0,
                        currency = doc.getString("currency") ?: "INR",
                        paymentAddress = doc.getString("paymentAddress").orEmpty(),
                        status = doc.getString("status") ?: "pending",
                        createdAt = doc.getTimestamp("createdAt")
                    )
                }.sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
            } else {
                notice = error.localizedMessage ?: "Could not load withdrawal requests."
            }
        }
        val notificationListener = if (!isAdmin) {
            db.collection("userNotifications").document(uid).collection("items")
                .limit(10).addSnapshotListener { snapshot, error ->
                    if (error == null) {
                        notifications = snapshot?.documents.orEmpty().map {
                            (it.getString("title") ?: "IPRN PAY") to it.getString("message").orEmpty()
                        }.filter { it.second.isNotBlank() }
                    }
                }
        } else null
        onDispose {
            requestListener.remove()
            notificationListener?.remove()
        }
    }

    Column(
        Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(22.dp))
            .border(1.dp, Color(0xFFDCE6F4), RoundedCornerShape(22.dp)).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(43.dp).background(Brush.linearGradient(listOf(Color(0xFF12315F), Color(0xFF2878C9))), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.AccountBalanceWallet, null, tint = Color.White, modifier = Modifier.size(23.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (isAdmin) "WITHDRAWAL PAYMENTS" else "REQUEST WITHDRAWAL", color = Navy, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(if (isAdmin) "Manage client payment requests" else "Submit and track your payment request", color = Muted, fontSize = 10.sp)
            }
            Surface(color = Color(0xFFE7F7EF), shape = RoundedCornerShape(20.dp)) {
                Text("RECORD ONLY", color = Color(0xFF167348), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
            }
        }

        if (isAdmin) {
            AdminClientPaymentsDashboard(requests = requests, onNotice = { notice = it })
        } else {
            var withdrawalFormExpanded by remember(uid) { mutableStateOf(false) }
            Button(
                onClick = { withdrawalFormExpanded = !withdrawalFormExpanded },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1766AE), contentColor = Color.White),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(if (withdrawalFormExpanded) "HIDE WITHDRAWAL FORM" else "REQUEST WITHDRAWAL",
                    fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.width(8.dp))
                Icon(if (withdrawalFormExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null)
            }
            if (withdrawalFormExpanded) {
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF0A234A), Color(0xFF1766AE), Color(0xFF3B4B91))),
                RoundedCornerShape(18.dp)).padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("NEW WITHDRAWAL REQUEST", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                Text("Your Phonyva balance will not be changed. This section only records your request and payment status.",
                    color = Color(0xFFDCEAFF), fontSize = 10.sp, lineHeight = 15.sp)
                OutlinedTextField(value = amount, onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Withdrawal amount (INR)") },
                    leadingIcon = { Text("₹", color = Blue, fontWeight = FontWeight.Bold) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(13.dp), colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedLabelColor = Color(0xFFDCEAFF), unfocusedLabelColor = Color(0xFFDCEAFF),
                        focusedBorderColor = Color(0xFFB9D8FF), unfocusedBorderColor = Color(0x668DB8E8),
                        cursorColor = Color.White))
                OutlinedTextField(value = paymentAddress, onValueChange = { paymentAddress = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("UPI ID / Wallet address") },
                    leadingIcon = { Icon(Icons.Default.AccountBalance, null, tint = Blue) },
                    shape = RoundedCornerShape(13.dp), colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                        focusedLabelColor = Color(0xFFDCEAFF), unfocusedLabelColor = Color(0xFFDCEAFF),
                        focusedBorderColor = Color(0xFFB9D8FF), unfocusedBorderColor = Color(0x668DB8E8),
                        cursorColor = Color.White))
                Button(onClick = {
                    val parsedAmount = amount.toDoubleOrNull()
                    if (parsedAmount == null || parsedAmount <= 0.0) notice = "Enter a valid withdrawal amount."
                    else if (paymentAddress.isBlank()) notice = "Enter your UPI ID or wallet address."
                    else {
                        submitting = true
                        notice = ""
                        db.collection("withdrawalRequests").add(mapOf(
                            "userId" to uid,
                            "userName" to userName.ifBlank { "IPRN PAY USER" },
                            "amount" to parsedAmount,
                            "currency" to "INR",
                            "paymentAddress" to paymentAddress.trim(),
                            "status" to "pending",
                            "createdAt" to FieldValue.serverTimestamp()
                        )).addOnSuccessListener {
                            submitting = false
                            amount = ""
                            paymentAddress = ""
                            notice = "Withdrawal request submitted successfully."
                        }.addOnFailureListener {
                            submitting = false
                            notice = it.localizedMessage ?: "Could not submit withdrawal request."
                        }
                    }
                }, enabled = !submitting, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFC857), contentColor = Navy),
                    shape = RoundedCornerShape(13.dp)) {
                    if (submitting) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = Navy)
                    else Text("SUBMIT WITHDRAWAL REQUEST", fontWeight = FontWeight.ExtraBold)
                }
            }
            }
            if (notice.isNotBlank()) Text(notice, color = if (notice.contains("could not", true) || notice.contains("valid", true) || notice.contains("enter", true)) Color(0xFFB3261E) else Color(0xFF16804A), fontSize = 11.sp)
            Text("MY WITHDRAWAL HISTORY", color = Navy, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            if (requests.isEmpty()) Text("Your withdrawal requests will appear here.", color = Muted, fontSize = 11.sp)
            requests.forEach { item ->
                Row(Modifier.fillMaxWidth().background(Color(0xFFF4F7FC), RoundedCornerShape(13.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("₹" + String.format(java.util.Locale.US, "%.2f", item.amount), color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text(item.paymentAddress, color = Muted, fontSize = 10.sp, maxLines = 1)
                    }
                    val statusColor = when (item.status.lowercase()) {
                        "paid" -> Color(0xFF16804A)
                        "approved" -> Color(0xFF1767B1)
                        else -> Color(0xFFB87916)
                    }
                    Surface(color = statusColor.copy(alpha = .12f), shape = RoundedCornerShape(20.dp)) {
                        Text(item.status.uppercase(), color = statusColor, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
                    }
                }
            }
            if (notifications.isNotEmpty()) {
                Text("ADMIN NOTIFICATIONS", color = Navy, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                notifications.forEach { item ->
                    Row(Modifier.fillMaxWidth().background(Color(0xFFEAF7F0), RoundedCornerShape(12.dp)).padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.NotificationsActive, null, tint = Color(0xFF16804A))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(item.first, color = Navy, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(item.second, color = Color(0xFF167348), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        if (isAdmin && notice.isNotBlank()) Text(notice, color = if (notice.contains("could not", true)) Color(0xFFB3261E) else Color(0xFF16804A), fontSize = 10.sp)
    }
}



private data class AdminPaymentClient(
    val uid: String,
    val name: String,
    val email: String,
    val records: List<WithdrawalRecord>
)

@Composable
private fun AdminClientPaymentsDashboard(requests: List<WithdrawalRecord>, onNotice: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var clients by remember { mutableStateOf<List<AdminPaymentClient>>(emptyList()) }
    var selectedUid by remember { mutableStateOf("") }
    var balances by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf("") }

    fun refreshBalances(targets: List<AdminPaymentClient>, source: Source = Source.CACHE) {
        if (refreshing) return
        refreshing = true
        if (targets.isEmpty()) { refreshing = false; return }
        var completed = 0
        targets.forEach { client ->
            balances = balances + (client.uid to "FETCHING SAVED CLIENT API…")
            fun applyConfig(config: DocumentSnapshot) {
                    val token = if (config.getBoolean("enabled") == true) config.getString("token").orEmpty() else ""
                    if (token.isBlank()) {
                        balances = balances + (client.uid to "API NOT CONNECTED")
                        completed += 1
                        if (completed == targets.size) refreshing = false
                    } else {
                        scope.launch {
                            val result = try {
                                val json = phonyvaApiGet(token, "balance")
                                val data = json.optJSONArray("data") ?: org.json.JSONArray()
                                val values = mutableListOf<String>()
                                for (i in 0 until data.length()) {
                                    val item = data.optJSONObject(i) ?: continue
                                    val currency = item.optString("currency", "").uppercase()
                                    if (currency != "INR" && currency != "USD") continue
                                    val available = item.optDouble("available", item.optString("available").toDoubleOrNull() ?: 0.0)
                                    val processing = item.optDouble("processing", item.optString("processing").toDoubleOrNull() ?: 0.0)
                                    val symbol = if (currency == "INR") "₹" else "$"
                                    values.add(currency + " " + symbol + String.format(java.util.Locale.US, "%.2f", available + processing))
                                }
                                values.joinToString("  •  ").ifBlank { "NO BALANCE DATA" }
                            } catch (error: Exception) {
                                "BALANCE UNAVAILABLE"
                            }
                            balances = balances + (client.uid to result)
                            completed += 1
                            if (completed == targets.size) refreshing = false
                        }
                    }
                }
                val configRef = db.collection("privateClientApiConfigs").document(client.uid)
                if (source == Source.SERVER) {
                    configRef.get(Source.SERVER).addOnSuccessListener { applyConfig(it) }
                        .addOnFailureListener {
                            balances = balances + (client.uid to "API CONFIG UNAVAILABLE")
                            completed += 1
                            if (completed == targets.size) refreshing = false
                        }
                } else {
                    configRef.get(Source.CACHE).addOnSuccessListener { cached ->
                        if (cached.exists()) applyConfig(cached)
                        else configRef.get(Source.SERVER).addOnSuccessListener { applyConfig(it) }
                            .addOnFailureListener {
                                balances = balances + (client.uid to "API CONFIG UNAVAILABLE")
                                completed += 1
                                if (completed == targets.size) refreshing = false
                            }
                    }.addOnFailureListener {
                        configRef.get(Source.SERVER).addOnSuccessListener { applyConfig(it) }
                            .addOnFailureListener {
                                balances = balances + (client.uid to "API CONFIG UNAVAILABLE")
                                completed += 1
                                if (completed == targets.size) refreshing = false
                            }
                    }
                }
        }
    }

    fun loadClients(source: Source) {
        loading = true
        db.collection("users").limit(200).get(source)
            .addOnSuccessListener { snapshot ->
                val loaded = snapshot.documents
                    .filter { it.getString("role")?.lowercase() == "user" || it.getString("role")?.lowercase() == "client" }
                    .map { doc ->
                        AdminPaymentClient(
                            doc.id,
                            doc.getString("fullName") ?: doc.getString("name") ?: doc.getString("email") ?: "CLIENT",
                            doc.getString("email").orEmpty(),
                            emptyList()
                        )
                    }
                clients = loaded
                loading = false
                if (source == Source.CACHE && snapshot.isEmpty()) loadClients(Source.SERVER)
                else refreshBalances(loaded, source)
            }
            .addOnFailureListener { error ->
                loading = false
                if (source == Source.CACHE) loadClients(Source.SERVER)
                else loadError = error.localizedMessage ?: "Could not load client accounts."
            }
    }

    LaunchedEffect(Unit) { loadClients(Source.CACHE) }

    val clientRows = clients.map { client ->
        client.copy(records = requests.filter { it.userId == client.uid })
    }
    val selectedClient = clientRows.firstOrNull { it.uid == selectedUid }
    val totalWithdrawn = requests.sumOf { it.amount }
    val totalPaid = requests.filter { it.status.equals("paid", true) }.sumOf { it.amount }
    val pendingCount = requests.count { it.status.equals("pending", true) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (selectedClient == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("CLIENT PAYMENT CENTRE", color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Client-wise payment records and live Phonyva balances", color = Muted, fontSize = 10.sp)
                }
                IconButton(onClick = { loadClients(Source.SERVER) }, enabled = !loading) {
                    Icon(Icons.Default.Refresh, "Refresh clients", tint = Blue)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf(
                    "CLIENTS" to clients.size.toString(),
                    "WITHDRAWALS" to requests.size.toString(),
                    "PENDING" to pendingCount.toString(),
                    "PAID" to ("₹" + String.format(java.util.Locale.US, "%.0f", totalPaid))
                ).forEachIndexed { index, item ->
                    val colors = listOf(Color(0xFFEAF1FF), Color(0xFFFFF3DC), Color(0xFFF5EAFE), Color(0xFFE4F7EE))
                    Column(Modifier.weight(1f).background(colors[index], RoundedCornerShape(12.dp)).padding(8.dp)) {
                        Text(item.first, color = Muted, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                        Text(item.second, color = Navy, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
            }
            Text("TOTAL WITHDRAWAL AMOUNT  •  ₹" + String.format(java.util.Locale.US, "%.2f", totalWithdrawn), color = Blue, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
            if (loading || refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (loadError.isNotBlank()) Text(loadError, color = Color(0xFFB3261E), fontSize = 11.sp)
            if (!loading && clientRows.isEmpty()) EmptyCard("No client accounts found.")
            clientRows.forEachIndexed { index, client ->
                val withdrawn = client.records.sumOf { it.amount }
                val paid = client.records.filter { it.status.equals("paid", true) }.sumOf { it.amount }
                val pending = client.records.count { it.status.equals("pending", true) }
                val palette = listOf(
                    listOf(Color(0xFF102B58), Color(0xFF246FC0)),
                    listOf(Color(0xFF35205F), Color(0xFF7651A8)),
                    listOf(Color(0xFF07544D), Color(0xFF168B80)),
                    listOf(Color(0xFF6B351D), Color(0xFFB86C32))
                )[index % 4]
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(21.dp))
                        .background(Brush.linearGradient(palette))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(21.dp))
                        .clickable { selectedUid = client.uid }.padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(42.dp).background(Color(0x33FFFFFF), CircleShape), contentAlignment = Alignment.Center) {
                            Text(client.name.firstOrNull()?.uppercase() ?: "C", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(client.name, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            Text(client.email.ifBlank { client.uid }, color = Color(0xFFDCE8FF), fontSize = 9.sp, maxLines = 1)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = Color.White)
                    }
                    Column(Modifier.fillMaxWidth().background(Color(0x33000000), RoundedCornerShape(14.dp)).padding(12.dp)) {
                        Text("PHONYVA BALANCE", color = Color(0xFFD5FBEA), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(balances[client.uid] ?: "LOADING CLIENT API…", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Read-only • fetched using the API saved by this client", color = Color(0xFFDCE8FF), fontSize = 8.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "TRANSACTIONS" to client.records.size.toString(),
                            "WITHDRAWN" to ("₹" + String.format(java.util.Locale.US, "%.0f", withdrawn)),
                            "PENDING" to pending.toString(),
                            "TOTAL PAID" to ("₹" + String.format(java.util.Locale.US, "%.0f", paid))
                        ).forEachIndexed { tile, item ->
                            Column(Modifier.weight(1f).background(Color(0x26FFFFFF), RoundedCornerShape(10.dp)).padding(7.dp)) {
                                Text(item.first, color = Color(0xFFDCE8FF), fontSize = 6.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(item.second, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                            }
                        }
                    }
                    Text("TAP TO VIEW ALL TRANSACTIONS & WITHDRAWALS  →", color = Color(0xFFFFD77A), fontSize = 8.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            if (clients.isNotEmpty()) {
                TextButton(onClick = { refreshBalances(clientRows) }, enabled = !refreshing) {
                    Icon(Icons.Default.Refresh, null); Text("REFRESH ALL CLIENT PHONYVA BALANCES")
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selectedUid = "" }) { Icon(Icons.Default.ArrowBack, "Back", tint = Blue) }
                Column(Modifier.weight(1f)) {
                    Text(selectedClient.name, color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("CLIENT PAYMENT HISTORY", color = Muted, fontSize = 9.sp)
                }
            }
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF064E3B), Color(0xFF0F766E))), RoundedCornerShape(18.dp)).padding(16.dp)) {
                Text("LIVE PHONYVA BALANCE", color = Color(0xFFC7F9E7), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(balances[selectedClient.uid] ?: "NOT LOADED", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text("ALL TRANSACTIONS & WITHDRAWALS  •  " + selectedClient.records.size, color = Navy, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            if (selectedClient.records.isEmpty()) EmptyCard("This client has no withdrawal/payment records yet.")
            selectedClient.records.forEach { item ->
                Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(15.dp)).border(1.dp, Color(0xFFE0E8F2), RoundedCornerShape(15.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("₹" + String.format(java.util.Locale.US, "%.2f", item.amount), color = Navy, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                            Text(item.createdAt?.toDate()?.let { java.text.DateFormat.getDateTimeInstance().format(it) } ?: "Date pending", color = Muted, fontSize = 9.sp)
                        }
                        StatusPill(item.status)
                    }
                    Text("PAY TO  •  " + item.paymentAddress, color = Muted, fontSize = 10.sp)
                    if (item.status.equals("pending", true)) {
                        Button(onClick = {
                            db.collection("withdrawalRequests").document(item.id)
                                .update("status", "approved", "approvedAt", FieldValue.serverTimestamp())
                                .addOnSuccessListener { onNotice("Withdrawal request approved.") }
                                .addOnFailureListener { onNotice(it.localizedMessage ?: "Could not approve request.") }
                        }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Blue), shape = RoundedCornerShape(11.dp)) {
                            Text("APPROVE REQUEST", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (!item.status.equals("paid", true)) {
                        Button(onClick = {
                            db.collection("withdrawalRequests").document(item.id)
                                .update("status", "paid", "paidAt", FieldValue.serverTimestamp())
                                .addOnSuccessListener {
                                    db.collection("userNotifications").document(item.userId).collection("items").document().set(mapOf(
                                        "title" to "WITHDRAWAL PAID", "message" to "You got paid.", "type" to "withdrawal_paid",
                                        "withdrawalId" to item.id, "createdAt" to FieldValue.serverTimestamp()
                                    )).addOnSuccessListener { onNotice("Marked as paid. User notification sent.") }
                                        .addOnFailureListener { onNotice("Marked paid, but notification could not be sent.") }
                                }.addOnFailureListener { onNotice(it.localizedMessage ?: "Could not mark request as paid.") }
                        }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16804A)), shape = RoundedCornerShape(11.dp)) {
                            Text("MARK AS PAID  •  SEND “YOU GOT PAID.”", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
