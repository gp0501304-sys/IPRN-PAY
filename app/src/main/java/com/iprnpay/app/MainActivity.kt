package com.iprnpay.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

private val Navy = Color(0xFF071A3D)
private val DeepBlue = Color(0xFF0A2858)
private val Blue = Color(0xFF1459B2)
private val Gold = Color(0xFFFFC857)
private val Pale = Color(0xFFF2F5FB)
private val Muted = Color(0xFF71809A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 26, 61)
        window.navigationBarColor = android.graphics.Color.rgb(7, 26, 61)
        window.decorView.systemUiVisibility = 0
        setContent { IprnPayApp() }
    }
}

private enum class Screen { LOGIN, REQUEST, DASHBOARD }

private data class TabInfo(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val heading: String,
    val description: String
)

@Composable
private fun IprnPayApp() {
    var screen by remember { mutableStateOf(Screen.LOGIN) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var requestedPassword by remember { mutableStateOf("") }
    var requestMessage by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var requestPasswordVisible by remember { mutableStateOf(false) }
    var isAdmin by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var notice by remember { mutableStateOf("") }

    BackHandler(enabled = screen != Screen.LOGIN) {
        if (screen == Screen.REQUEST) {
            screen = Screen.LOGIN
            notice = ""
        } else {
            screen = Screen.LOGIN
            selectedTab = 0
            notice = ""
        }
    }

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Blue,
            secondary = Gold,
            background = Pale,
            surface = Color.White
        )
    ) {
        when (screen) {
            Screen.LOGIN -> LoginScreen(
                username = username,
                onUsername = { username = it },
                password = password,
                onPassword = { password = it },
                passwordVisible = passwordVisible,
                onTogglePassword = { passwordVisible = !passwordVisible },
                notice = notice,
                onSignIn = {
                    notice = "Secure sign-in is not connected yet. Connect the approved-account authentication service before using real accounts."
                },
                onRequest = { notice = ""; screen = Screen.REQUEST },
                onPreview = { admin ->
                    isAdmin = admin
                    selectedTab = 0
                    notice = ""
                    screen = Screen.DASHBOARD
                }
            )
            Screen.REQUEST -> RequestScreen(
                fullName = fullName, onFullName = { fullName = it },
                mobile = mobile, onMobile = { mobile = it },
                email = email, onEmail = { email = it },
                requestedPassword = requestedPassword,
                onRequestedPassword = { requestedPassword = it },
                passwordVisible = requestPasswordVisible,
                onTogglePassword = { requestPasswordVisible = !requestPasswordVisible },
                message = requestMessage, onMessage = { requestMessage = it },
                onBack = { screen = Screen.LOGIN },
                onSubmit = {
                    notice = if (fullName.isBlank() || mobile.isBlank() || requestedPassword.isBlank()) {
                        "Please enter your name, mobile number and requested password."
                    } else {
                        "Your request is ready. Secure request submission will work after the backend is connected."
                    }
                },
                notice = notice
            )
            Screen.DASHBOARD -> DashboardScreen(
                isAdmin = isAdmin,
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                onLogout = {
                    screen = Screen.LOGIN
                    username = ""
                    password = ""
                    selectedTab = 0
                }
            )
        }
    }
}

@Composable
private fun LoginScreen(
    username: String,
    onUsername: (String) -> Unit,
    password: String,
    onPassword: (String) -> Unit,
    passwordVisible: Boolean,
    onTogglePassword: () -> Unit,
    notice: String,
    onSignIn: () -> Unit,
    onRequest: () -> Unit,
    onPreview: (Boolean) -> Unit
) {
    Box(Modifier.fillMaxSize().background(Pale)) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandHeader()
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(26.dp))
                    .border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(26.dp)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(62.dp).background(Color(0xFFFFF2D4), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.LockPerson, null, tint = Blue, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("WELCOME BACK", color = Navy, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold)
                Text("Sign in to continue to IPRN PAY", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(22.dp))
                PayField("Email / Username", username, onUsername, Icons.Default.Person, KeyboardType.Email)
                SecurePasswordField(password, onPassword, passwordVisible, onTogglePassword)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text(
                        "Forgot password?",
                        color = Blue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { }.padding(vertical = 5.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                GoldBlueButton("SIGN IN", Icons.Default.Login, onSignIn)
                Spacer(Modifier.height(17.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HorizontalDivider(Modifier.weight(1f), color = Color(0xFFE2E8F2))
                    Text("  NEW HERE?  ", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    HorizontalDivider(Modifier.weight(1f), color = Color(0xFFE2E8F2))
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onRequest,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(15.dp),
                    border = androidx.compose.foundation.BorderStroke(1.4.dp, Blue)
                ) {
                    Icon(Icons.Default.PersonAddAlt1, null, tint = Blue)
                    Spacer(Modifier.width(8.dp))
                    Text("REQUEST AN ACCOUNT", color = Blue, fontWeight = FontWeight.Bold, letterSpacing = .4.sp)
                }
                if (notice.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    NoticeCard(notice)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("DASHBOARD DESIGN PREVIEW", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { onPreview(false) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Default.Person, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("CLIENT PREVIEW", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { onPreview(true) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp)) {
                    Icon(Icons.Default.AdminPanelSettings, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("ADMIN PREVIEW", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("© IPRN PAY  •  SIMPLE  •  SECURE  •  SMART", color = Color(0xFF8A96AA), fontSize = 9.sp, letterSpacing = .6.sp)
        }
    }
}

@Composable
private fun RequestScreen(
    fullName: String, onFullName: (String) -> Unit,
    mobile: String, onMobile: (String) -> Unit,
    email: String, onEmail: (String) -> Unit,
    requestedPassword: String, onRequestedPassword: (String) -> Unit,
    passwordVisible: Boolean, onTogglePassword: () -> Unit,
    message: String, onMessage: (String) -> Unit,
    onBack: () -> Unit, onSubmit: () -> Unit, notice: String
) {
    Column(
        Modifier.fillMaxSize().background(Pale).verticalScroll(rememberScrollState()).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BrandHeader()
        Spacer(Modifier.height(18.dp))
        Column(
            Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(24.dp))
                .border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(24.dp)).padding(18.dp)
        ) {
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
            SecurePasswordField(requestedPassword, onRequestedPassword, passwordVisible, onTogglePassword, "Requested password")
            OutlinedTextField(
                value = message, onValueChange = onMessage,
                label = { Text("Message (optional)") },
                leadingIcon = { Icon(Icons.Default.Message, null, tint = Blue) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                shape = RoundedCornerShape(15.dp), minLines = 2
            )
            GoldBlueButton("SUBMIT ACCOUNT REQUEST", Icons.Default.Send, onSubmit)
            if (notice.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                NoticeCard(notice)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Your email option is retained. Only administrator-approved accounts can sign in.",
                color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun DashboardScreen(
    isAdmin: Boolean,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onLogout: () -> Unit
) {
    val clientTabs = listOf(
        TabInfo("ME", Icons.Default.Person, "ME", "Your account and profile overview."),
        TabInfo("PANAL", Icons.Default.Dashboard, "PANAL", "Your panel workspace will appear here."),
        TabInfo("IG CREATE", Icons.Default.Instagram, "IG CREATE", "Instagram creation tools will appear here."),
        TabInfo("MY NUMBERS", Icons.Default.PhoneAndroid, "MY NUMBERS", "Your saved and assigned numbers will appear here."),
        TabInfo("MY MESSEGES", Icons.Default.Markunread, "MY MESSEGES", "Your messages will appear here.")
    )
    val adminTabs = clientTabs.toMutableList().also {
        it[4] = TabInfo("MESSEGES", Icons.Default.Markunread, "MESSEGES", "Administrator message management will appear here.")
        it.add(TabInfo("ADMIN", Icons.Default.AdminPanelSettings, "ADMIN", "Administrator controls and account management."))
    }
    val tabs = if (isAdmin) adminTabs else clientTabs
    val current = tabs[selectedTab.coerceIn(0, tabs.lastIndex)]

    Scaffold(
        containerColor = Pale,
        topBar = {
            Row(
                Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Navy, DeepBlue))).padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.foundation.Image(
                    painter = painterResource(R.drawable.iprn_pay_icon),
                    contentDescription = "IPRN PAY logo",
                    modifier = Modifier.size(42.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("IPRN PAY", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, letterSpacing = .7.sp)
                    Text(if (isAdmin) "ADMINISTRATOR WORKSPACE" else "CLIENT WORKSPACE", color = Color(0xFFD8E5FA), fontSize = 8.sp, letterSpacing = 1.sp)
                }
                Surface(color = Color(0x22FFFFFF), shape = RoundedCornerShape(50)) {
                    Text(if (isAdmin) "ADMIN" else "CLIENT", color = Gold, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp))
                }
            }
        },
        bottomBar = {
            Row(
                Modifier.fillMaxWidth().background(Navy).navigationBarsPadding().padding(top = 5.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, tab ->
                    val active = selectedTab == index
                    Column(
                        Modifier.weight(1f).padding(horizontal = 1.dp).background(
                            if (active) Color(0xFF244777) else Color.Transparent,
                            RoundedCornerShape(12.dp)
                        ).clickable { onSelectTab(index) }.padding(horizontal = 1.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(tab.icon, contentDescription = tab.label, tint = if (active) Gold else Color(0xFFB8C8E0), modifier = Modifier.size(if (isAdmin) 19.dp else 21.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            tab.label, color = if (active) Gold else Color.White,
                            fontSize = if (isAdmin) 7.sp else 8.sp,
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                            textAlign = TextAlign.Center, maxLines = 2, lineHeight = 9.sp
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.fillMaxWidth().background(
                    Brush.linearGradient(listOf(Color(0xFF164D98), Color(0xFF071A3D))),
                    RoundedCornerShape(24.dp)
                ).padding(19.dp)
            ) {
                Column {
                    Text(if (isAdmin) "ADMIN DASHBOARD" else "WELCOME TO YOUR SPACE", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
                    Spacer(Modifier.height(7.dp))
                    Text(current.heading, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(5.dp))
                    Text(current.description, color = Color(0xFFD4E2F8), fontSize = 12.sp)
                }
            }
            if (selectedTab == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MiniMetric("ACCOUNT", if (isAdmin) "ADMIN" else "CLIENT", Icons.Default.VerifiedUser, Modifier.weight(1f))
                    MiniMetric("ACCESS", "PREVIEW", Icons.Default.Visibility, Modifier.weight(1f))
                }
            }
            Column(
                Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(21.dp))
                    .border(1.dp, Color(0xFFE1E8F2), RoundedCornerShape(21.dp)).padding(17.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(Color(0xFFFFF1D1), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(current.icon, null, tint = Blue, modifier = Modifier.size(23.dp))
                    }
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(current.heading, color = Navy, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text(if (isAdmin && selectedTab == 5) "Admin-only section" else "Your selected section", color = Muted, fontSize = 10.sp)
                    }
                }
                Spacer(Modifier.height(15.dp))
                Text(current.description, color = Color(0xFF53647E), fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                Text(
                    "This section is ready for its features to be added in a later step.",
                    color = Muted, fontSize = 11.sp
                )
            }
            if (isAdmin && selectedTab == 5) {
                InfoTile(Icons.Default.AdminPanelSettings, "ADMIN ACCESS", "Only verified administrator accounts should be allowed to open this section.")
                InfoTile(Icons.Default.ManageAccounts, "ACCOUNT CONTROL", "Administrator tools and account approvals can be added here.")
            }
            InfoTile(Icons.Default.AutoAwesome, "IPRN PAY", "A polished workspace with dedicated navigation for each section.")
            OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Default.Logout, null)
                Spacer(Modifier.width(8.dp))
                Text("LOG OUT", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    Row(
        Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Navy, Blue)), RoundedCornerShape(22.dp)).padding(15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.iprn_pay_icon),
            contentDescription = "IPRN PAY logo",
            modifier = Modifier.size(56.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("IPRN PAY", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            Text("PAYMENTS  •  TRUST  •  SIMPLICITY", color = Color(0xFFD9E6FF), fontSize = 8.sp, letterSpacing = .8.sp)
        }
        Icon(Icons.Default.VerifiedUser, null, tint = Gold, modifier = Modifier.size(25.dp))
    }
}

@Composable
private fun PayField(
    label: String, value: String, onValue: (String) -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    type: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value, onValueChange = onValue, label = { Text(label) },
        leadingIcon = { Icon(icon, null, tint = Blue) },
        keyboardOptions = KeyboardOptions(keyboardType = type),
        singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        shape = RoundedCornerShape(15.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFFD4DDEC),
            focusedLabelColor = Blue, cursorColor = Blue
        )
    )
}

@Composable
private fun SecurePasswordField(
    value: String, onValue: (String) -> Unit,
    visible: Boolean, onToggle: () -> Unit,
    label: String = "Password"
) {
    OutlinedTextField(
        value = value, onValueChange = onValue, label = { Text(label) },
        leadingIcon = { Icon(Icons.Default.Lock, null, tint = Blue) },
        trailingIcon = {
            IconButton(onClick = onToggle) {
                Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = if (visible) "Hide password" else "Show password", tint = Muted)
            }
        },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = RoundedCornerShape(15.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFFD4DDEC))
    )
}

@Composable
private fun GoldBlueButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, action: () -> Unit) {
    Button(
        onClick = action, modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Blue)
    ) {
        Icon(icon, null, tint = Gold)
        Spacer(Modifier.width(10.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.ExtraBold, letterSpacing = .8.sp)
    }
}

@Composable
private fun NoticeCard(text: String) {
    Surface(color = Color(0xFFEAF1FC), shape = RoundedCornerShape(13.dp)) {
        Text(text, color = Navy, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(12.dp))
    }
}

@Composable
private fun MiniMetric(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier) {
    Column(modifier.background(Color.White, RoundedCornerShape(17.dp)).border(1.dp, Color(0xFFE1E8F2), RoundedCornerShape(17.dp)).padding(13.dp)) {
        Icon(icon, null, tint = Blue, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(7.dp))
        Text(title, color = Muted, fontSize = 8.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Navy, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun InfoTile(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(17.dp))
            .border(1.dp, Color(0xFFE1E8F2), RoundedCornerShape(17.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(38.dp).background(Color(0xFFFFF2D5), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Blue)
        }
        Spacer(Modifier.width(11.dp))
        Column {
            Text(title, color = Navy, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            Text(detail, color = Muted, fontSize = 10.sp)
        }
    }
}
