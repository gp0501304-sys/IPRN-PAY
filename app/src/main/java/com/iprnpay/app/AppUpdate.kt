package com.iprnpay.app

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class AppUpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String,
    val mandatory: Boolean,
    val enabled: Boolean
)

private val UpdateNavy = Color(0xFF071A3D)
private val UpdateBlue = Color(0xFF1459B2)
private val UpdateMuted = Color(0xFF71809A)

@Composable
fun UpdateCheckingScreen() {
    Box(Modifier.fillMaxSize().background(Color(0xFFF2F5FB)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(color = UpdateBlue)
            Text("CHECKING REQUIRED UPDATES", color = UpdateNavy, fontWeight = FontWeight.ExtraBold)
            Text("Please wait while we verify the app version.", color = UpdateMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun MandatoryUpdateScreen(info: AppUpdateInfo) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("iprn_pay_updates", Context.MODE_PRIVATE) }
    val manager = remember { context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager }
    val savedTarget = prefs.getLong("target_version_code", -1L)
    var downloadId by remember(info.versionCode) {
        mutableLongStateOf(if (savedTarget == info.versionCode) prefs.getLong("download_id", -1L) else -1L)
    }
    var downloaded by remember(info.versionCode) {
        mutableStateOf(savedTarget == info.versionCode && prefs.getBoolean("download_complete", false))
    }
    var downloading by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(info.versionCode, downloadId) {
        if (downloadId > 0L && !downloaded) {
            downloading = true
            while (true) {
                val status = withContext(Dispatchers.IO) {
                    val query = DownloadManager.Query().setFilterById(downloadId)
                    manager.query(query).use { cursor ->
                        if (cursor != null && cursor.moveToFirst()) cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        else DownloadManager.STATUS_FAILED
                    }
                }
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        downloaded = true
                        downloading = false
                        prefs.edit().putBoolean("download_complete", true).apply()
                        notice = "Update downloaded. Install it to continue."
                        break
                    }
                    DownloadManager.STATUS_FAILED -> {
                        downloading = false
                        notice = "Download failed. Please try again."
                        break
                    }
                    else -> {
                        downloading = true
                        delay(1000)
                    }
                }
            }
        }
    }

    fun installDownloadedApk() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            notice = "Allow installs from this app, return here, then tap INSTALL UPDATE again."
            return
        }
        val apkUri = manager.getUriForDownloadedFile(downloadId)
        if (apkUri == null) {
            downloaded = false
            prefs.edit().putBoolean("download_complete", false).apply()
            notice = "Downloaded APK could not be opened. Download it again."
            return
        }
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(installIntent)
    }

    fun startDownload() {
        if (!info.apkUrl.startsWith("https://")) {
            notice = "The administrator has not configured a valid secure APK download link."
            return
        }
        try {
            val request = DownloadManager.Request(Uri.parse(info.apkUrl))
                .setTitle("IPRN PAY update ${info.versionName}")
                .setDescription("Downloading the required IPRN PAY update")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, "IPRN-PAY-update-${info.versionCode}.apk")
            val id = manager.enqueue(request)
            downloadId = id
            downloaded = false
            downloading = true
            notice = "Download started. Keep this screen open until it finishes."
            prefs.edit().putLong("target_version_code", info.versionCode)
                .putLong("download_id", id).putBoolean("download_complete", false).apply()
        } catch (e: Exception) {
            notice = e.localizedMessage ?: "Could not start the update download."
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFFF2F5FB)).padding(22.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(25.dp))
            .border(1.dp, Color(0xFFDCE5F2), RoundedCornerShape(25.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Text("IPRN PAY UPDATE REQUIRED", color = UpdateNavy, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("Version ${info.versionName}", color = UpdateBlue, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
            Text("Your administrator has required this update. Install it before continuing to use IPRN PAY.",
                color = UpdateMuted, fontSize = 13.sp)
            if (info.releaseNotes.isNotBlank()) {
                Text("WHAT'S NEW", color = UpdateNavy, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.Start))
                Text(info.releaseNotes, color = UpdateMuted, fontSize = 12.sp, modifier = Modifier.align(Alignment.Start))
            }
            if (downloading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (notice.isNotBlank()) Text(notice, color = UpdateMuted, fontSize = 11.sp)
            Button(onClick = { if (downloaded) installDownloadedApk() else if (!downloading) startDownload() },
                enabled = !downloading, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = UpdateBlue)) {
                Text(when { downloading -> "DOWNLOADING…"; downloaded -> "INSTALL UPDATE"; else -> "DOWNLOAD UPDATE" })
            }
            if (downloadId > 0L && !downloaded && !downloading) {
                TextButton(onClick = { startDownload() }) { Text("RETRY DOWNLOAD") }
            }
            Text("Your account and Firebase data will remain on your device and in your account.",
                color = UpdateMuted, fontSize = 10.sp)
        }
    }
}

@Composable
fun AdminUpdateSection(currentUid: String, currentUpdate: AppUpdateInfo?) {
    val db = remember { FirebaseFirestore.getInstance() }
    var versionCode by remember { mutableStateOf((currentUpdate?.versionCode ?: BuildConfig.VERSION_CODE.toLong()).toString()) }
    var versionName by remember { mutableStateOf(currentUpdate?.versionName ?: BuildConfig.VERSION_NAME) }
    var apkUrl by remember { mutableStateOf(currentUpdate?.apkUrl.orEmpty()) }
    var notes by remember { mutableStateOf(currentUpdate?.releaseNotes.orEmpty()) }
    var mandatory by remember { mutableStateOf(currentUpdate?.mandatory ?: false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    LaunchedEffect(currentUpdate?.versionCode, currentUpdate?.versionName, currentUpdate?.apkUrl, currentUpdate?.releaseNotes) {
        currentUpdate?.let {
            versionCode = it.versionCode.toString()
            versionName = it.versionName
            apkUrl = it.apkUrl
            notes = it.releaseNotes
            mandatory = it.mandatory
        }
    }

    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp))
        .border(1.dp, Color(0xFFDCE5F2), RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("APP UPDATE MANAGEMENT", color = UpdateNavy, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        Text("Upload the signed APK to a GitHub Release first, then paste its direct APK asset link here.",
            color = UpdateMuted, fontSize = 11.sp)
        OutlinedTextField(value = versionName, onValueChange = { versionName = it }, label = { Text("Release version name") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = versionCode, onValueChange = { versionCode = it.filter(Char::isDigit) },
            label = { Text("Android version code") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = apkUrl, onValueChange = { apkUrl = it.trim() }, label = { Text("GitHub release APK asset URL") },
            modifier = Modifier.fillMaxWidth(), minLines = 2)
        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Release notes (optional)") },
            modifier = Modifier.fillMaxWidth(), minLines = 2)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Require update to continue", color = UpdateNavy, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("OFF = optional; users can tap LATER and keep using the app.", color = UpdateMuted, fontSize = 10.sp)
            }
            Switch(checked = mandatory, onCheckedChange = { mandatory = it })
        }
        Button(onClick = {
            val code = versionCode.toLongOrNull()
            val uri = runCatching { Uri.parse(apkUrl) }.getOrNull()
            if (code == null || code < BuildConfig.VERSION_CODE || versionName.isBlank()) {
                notice = "Enter a version code at least this app's installed build (${BuildConfig.VERSION_CODE}) and a version name."
            } else if (uri?.scheme != "https" || uri.host.isNullOrBlank()) {
                notice = "Enter the direct HTTPS APK asset URL from GitHub Releases."
            } else {
                busy = true
                notice = ""
                db.collection("appSettings").document("panel").set(mapOf(
                    "updateVersionCode" to code,
                    "updateVersionName" to versionName.trim(),
                    "updateApkUrl" to apkUrl.trim(),
                    "updateReleaseNotes" to notes.trim(),
                    "updateMandatory" to mandatory,
                    "updateEnabled" to true,
                    "updatePublishedBy" to currentUid,
                    "updatePublishedAt" to FieldValue.serverTimestamp()
                ), SetOptions.merge()).addOnSuccessListener {
                    busy = false
                    notice = if (mandatory) "Mandatory update published. Users must install version ${versionName.trim()}." else "Optional update published. Users can choose UPDATE NOW or LATER."
                }.addOnFailureListener { error ->
                    busy = false
                    notice = error.localizedMessage ?: "Could not publish the update."
                }
            }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = UpdateBlue)) {
            Text(if (busy) "PUBLISHING…" else if (mandatory) "SEND MANDATORY UPDATE" else "PUBLISH OPTIONAL UPDATE")
        }
        OutlinedButton(onClick = {
            busy = true
            db.collection("appSettings").document("panel").update("updateEnabled", false)
                .addOnSuccessListener { busy = false; notice = "Mandatory update disabled." }
                .addOnFailureListener { busy = false; notice = it.localizedMessage ?: "Could not disable the update." }
        }, enabled = !busy && currentUpdate?.enabled == true, modifier = Modifier.fillMaxWidth()) {
            Text("STOP / CANCEL UPDATE")
        }
        if (currentUpdate != null) {
            Text("Current setting: ${currentUpdate.versionName} • code ${currentUpdate.versionCode} • ${if (currentUpdate.enabled) "ACTIVE" else "DISABLED"}",
                color = UpdateMuted, fontSize = 10.sp)
        }
        if (notice.isNotBlank()) Text(notice, color = if (notice.contains("could not", true) || notice.contains("enter", true)) Color(0xFFB3261E) else UpdateMuted, fontSize = 11.sp)
    }
}
