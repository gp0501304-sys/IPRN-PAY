package com.iprnpay.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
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
private val Blue = Color(0xFF0D4DA8)
private val Gold = Color(0xFFFFC857)
private val Pale = Color(0xFFF3F6FC)
private val Ink = Color(0xFF14284A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(7, 26, 61)
        window.navigationBarColor = android.graphics.Color.rgb(7, 26, 61)
        window.decorView.systemUiVisibility = 0
        setContent { IprnPayApp() }
    }
}

private enum class Page { HOME, USER, ADMIN, REQUEST }

@Composable
private fun IprnPayApp() {
    var page by remember { mutableStateOf(Page.HOME) }
    var mobile by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, secondary = Gold, background = Pale)) {
        Box(Modifier.fillMaxSize().background(Pale)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Header()
                Spacer(Modifier.height(22.dp))
                when (page) {
                    Page.HOME -> {
                        Text("WELCOME TO", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                        Text("IPRN PAY", color = Navy, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Simple • Secure • Smart Payments", color = Color(0xFF61718C), fontSize = 13.sp)
                        Spacer(Modifier.height(20.dp))
                        ActionButton("USER LOGIN", Icons.Default.Person, true) { page = Page.USER }
                        Spacer(Modifier.height(10.dp))
                        ActionButton("ADMIN LOGIN", Icons.Default.AdminPanelSettings, false) { page = Page.ADMIN }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { page = Page.REQUEST },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = androidx.compose.foundation.BorderStroke(1.5.dp, Blue)
                        ) {
                            Icon(Icons.Default.PersonAddAlt1, null, tint = Blue)
                            Spacer(Modifier.width(9.dp))
                            Text("REQUEST AN ACCOUNT", color = Blue, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(24.dp))
                        PaymentDashboard()
                        Spacer(Modifier.height(22.dp))
                        WhyChoose()
                    }
                    Page.USER -> {
                        ScreenTitle("USER LOGIN", "Sign in to your IPRN PAY account")
                        PayField("Mobile number", mobile, { mobile = it }, Icons.Default.Phone, KeyboardType.Phone)
                        PasswordField(password, { password = it }, showPassword) { showPassword = !showPassword }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Text("Forgot password?", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { notice = "Please contact the administrator for password assistance." }.padding(8.dp))
                        }
                        ActionButton("LOGIN", Icons.Default.LockOpen, true) {
                            notice = "Login service is not connected yet. Approved-account authentication will be added with the backend."
                        }
                        TextButton(onClick = { page = Page.REQUEST }) { Text("Need an account? Request access", color = Blue) }
                        TextButton(onClick = { page = Page.HOME }) { Text("Back to home", color = Color.Gray) }
                    }
                    Page.ADMIN -> {
                        ScreenTitle("ADMIN LOGIN", "Administrator access")
                        PayField("Admin username or email", mobile, { mobile = it }, Icons.Default.Person, KeyboardType.Email)
                        PasswordField(password, { password = it }, showPassword) { showPassword = !showPassword }
                        ActionButton("ADMIN LOGIN", Icons.Default.AdminPanelSettings, true) {
                            notice = "Admin authentication is not connected yet. No default admin credentials are configured."
                        }
                        TextButton(onClick = { page = Page.HOME }) { Text("Back to home", color = Color.Gray) }
                    }
                    Page.REQUEST -> {
                        ScreenTitle("REQUEST AN ACCOUNT", "Your account requires administrator approval")
                        PayField("Full name", name, { name = it }, Icons.Default.Badge)
                        PayField("Mobile number", mobile, { mobile = it }, Icons.Default.Phone, KeyboardType.Phone)
                        PayField("Email (optional)", email, { email = it }, Icons.Default.Email, KeyboardType.Email)
                        PayField("Message (optional)", message, { message = it }, Icons.Default.Message)
                        ActionButton("SEND ACCOUNT REQUEST", Icons.Default.Send, true) {
                            notice = if (name.isBlank() || mobile.isBlank()) "Please enter your name and mobile number."
                            else "Request preview ready. Submission will work after the secure backend is connected."
                        }
                        Text("Only administrator-approved accounts will be able to log in.", color = Color(0xFF687791), fontSize = 12.sp, textAlign = TextAlign.Center)
                        TextButton(onClick = { page = Page.HOME }) { Text("Back to home", color = Blue) }
                    }
                }
                if (notice.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE7EFFB)), shape = RoundedCornerShape(14.dp)) {
                        Text(notice, Modifier.padding(14.dp), color = Navy, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("© IPRN PAY  •  Secure access", color = Color(0xFF8A96AA), fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun Header() {
    Row(
        Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Navy, Blue)), RoundedCornerShape(22.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.Image(
            painter = painterResource(id = R.drawable.iprn_pay_icon),
            contentDescription = "IPRN PAY circular logo",
            modifier = Modifier.size(58.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("IPRN PAY", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
            Text("PAYMENTS • TRUST • SIMPLICITY", color = Color(0xFFD9E6FF), fontSize = 9.sp, letterSpacing = 1.sp)
        }
        Icon(Icons.Default.VerifiedUser, null, tint = Gold, modifier = Modifier.size(27.dp))
    }
}

@Composable
private fun ScreenTitle(title: String, subtitle: String) {
    Text(title, color = Navy, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
    Spacer(Modifier.height(5.dp))
    Text(subtitle, color = Color(0xFF697994), fontSize = 13.sp, textAlign = TextAlign.Center)
    Spacer(Modifier.height(22.dp))
}

@Composable
private fun PayField(label: String, value: String, onValue: (String) -> Unit, icon: androidx.compose.ui.graphics.vector.ImageVector, type: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value, onValueChange = onValue, label = { Text(label) },
        leadingIcon = { Icon(icon, null, tint = Blue) },
        keyboardOptions = KeyboardOptions(keyboardType = type),
        singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        shape = RoundedCornerShape(15.dp), colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Blue, unfocusedBorderColor = Color(0xFFD4DDEC), focusedLabelColor = Blue
        )
    )
}

@Composable
private fun PasswordField(value: String, onValue: (String) -> Unit, visible: Boolean, toggle: () -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onValue, label = { Text("Password") },
        leadingIcon = { Icon(Icons.Default.Lock, null, tint = Blue) },
        trailingIcon = { IconButton(onClick = toggle) { Icon(if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility, null) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = RoundedCornerShape(15.dp)
    )
}

@Composable
private fun ActionButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, primary: Boolean, action: () -> Unit) {
    Button(
        onClick = action, modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (primary) Blue else Navy)
    ) {
        Icon(icon, null, tint = if (primary) Gold else Gold)
        Spacer(Modifier.width(10.dp))
        Text(label, fontWeight = FontWeight.Bold, letterSpacing = .7.sp)
    }
}

@Composable
private fun PaymentDashboard() {
    Column(
        Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF0B2858), Color(0xFF061633))), RoundedCornerShape(24.dp)).padding(16.dp)
    ) {
        Text("PAYMENT DASHBOARD", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(5.dp))
        Text("DEMO PREVIEW • SAMPLE FIGURES, NOT LIVE PAYMENTS", color = Color(0xFFFFDFA0), fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("TOTAL PAYMENTS", "₹24,850", "Sample volume", Modifier.weight(1f), Icons.Default.Payments)
            StatCard("TOTAL USERS", "1,250+", "Sample accounts", Modifier.weight(1f), Icons.Default.Groups)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("SUCCESSFUL ORDERS", "8,450", "Sample orders", Modifier.weight(1f), Icons.Default.TaskAlt)
            StatCard("SUCCESS RATE", "99.8%", "Illustrative rate", Modifier.weight(1f), Icons.Default.TrendingUp)
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, note: String, modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Column(modifier.background(Color(0xFF15396D), RoundedCornerShape(16.dp)).border(1.dp, Color(0xFF315584), RoundedCornerShape(16.dp)).padding(11.dp)) {
        Icon(icon, null, tint = Gold, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(7.dp))
        Text(title, color = Color(0xFFBBD0F1), fontSize = 8.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
        Text(note, color = Color(0xFFB7C7E0), fontSize = 9.sp)
    }
}

@Composable
private fun WhyChoose() {
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(22.dp)).border(1.dp, Color(0xFFE2E9F4), RoundedCornerShape(22.dp)).padding(17.dp)) {
        Text("WHY CHOOSE IPRN PAY?", color = Navy, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(13.dp))
        listOf(
            Icons.Default.Security to ("SECURE ACCESS" to "Account access is approval-based."),
            Icons.Default.SupportAgent to ("ADMIN SUPPORT" to "Account requests are reviewed by an admin."),
            Icons.Default.Speed to ("SIMPLE EXPERIENCE" to "A clean and easy-to-use payment interface.")
        ).forEach { (icon, copy) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                Box(Modifier.size(38.dp).background(Color(0xFFFFF2D5), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = Blue)
                }
                Spacer(Modifier.width(11.dp))
                Column {
                    Text(copy.first, color = Ink, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text(copy.second, color = Color(0xFF77859A), fontSize = 11.sp)
                }
            }
        }
    }
}
