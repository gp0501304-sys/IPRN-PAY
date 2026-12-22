package com.iprnpay.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.SetOptions

private val ChatNavy = Color(0xFF071A3D)
private val ChatBlue = Color(0xFF1459B2)
private val ChatMuted = Color(0xFF71809A)

private data class ChatClient(val uid: String, val name: String, val email: String)
private data class PrivateChatMessage(
    val id: String, val senderUid: String, val senderName: String, val text: String, val createdAt: Timestamp?
)

@Composable
private fun ChatIncomingIndicator() {
    val motion = rememberInfiniteTransition(label = "incoming-chat-motion")
    val angle by motion.animateFloat(-13f, 13f, infiniteRepeatable(tween(170), RepeatMode.Reverse), label = "shake")
    val scale by motion.animateFloat(0.88f, 1.12f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "pulse")
    Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.NotificationsActive, contentDescription = "New incoming message", tint = Color(0xFFFF6B35),
            modifier = Modifier.size(23.dp).graphicsLayer(rotationZ = angle, scaleX = scale, scaleY = scale))
    }
}

@Composable
fun AdminClientChatSection(uid: String, isAdmin: Boolean) {
    var expanded by rememberSaveable(uid) { mutableStateOf(false) }
    var clients by remember { mutableStateOf<List<ChatClient>>(emptyList()) }
    var selected by remember { mutableStateOf<ChatClient?>(null) }
    var admin by remember { mutableStateOf<ChatClient?>(null) }
    var loading by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    var hasUnread by remember(uid) { mutableStateOf(false) }
    var unreadClients by remember(uid) { mutableStateOf<Set<String>>(emptySet()) }
    val firestore = remember { FirebaseFirestore.getInstance() }

    LaunchedEffect(uid, isAdmin) {
        val supportDoc = firestore.collection("appSettings").document("support")
        if (isAdmin) {
            supportDoc.get(Source.CACHE).addOnSuccessListener { cached ->
                if (!cached.exists() || cached.getString("adminUid") != uid) {
                    supportDoc.set(mapOf("adminUid" to uid, "adminName" to "IPRN PAY ADMIN", "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
                }
            }.addOnFailureListener {
                supportDoc.set(mapOf("adminUid" to uid, "adminName" to "IPRN PAY ADMIN", "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
            }
        } else {
            loading = true
            supportDoc.get(Source.CACHE).addOnSuccessListener { cached ->
                val adminUid = cached.getString("adminUid").orEmpty()
                if (adminUid.isNotBlank()) {
                    admin = ChatClient(adminUid, cached.getString("adminName") ?: "IPRN PAY ADMIN", "")
                    loading = false
                } else {
                    supportDoc.get(Source.SERVER).addOnSuccessListener { fresh ->
                        val freshUid = fresh.getString("adminUid").orEmpty()
                        admin = if (freshUid.isNotBlank()) ChatClient(freshUid, fresh.getString("adminName") ?: "IPRN PAY ADMIN", "") else null
                        loading = false
                        if (admin == null) notice = "Admin support is not configured yet."
                    }.addOnFailureListener { loading = false; notice = it.localizedMessage ?: "Could not connect to admin support." }
                }
            }.addOnFailureListener {
                supportDoc.get(Source.SERVER).addOnSuccessListener { fresh ->
                    val freshUid = fresh.getString("adminUid").orEmpty()
                    admin = if (freshUid.isNotBlank()) ChatClient(freshUid, fresh.getString("adminName") ?: "IPRN PAY ADMIN", "") else null
                    loading = false
                    if (admin == null) notice = "Admin support is not configured yet."
                }.addOnFailureListener { loading = false; notice = it.localizedMessage ?: "Could not connect to admin support." }
            }
        }
    }

    DisposableEffect(uid, isAdmin, admin?.uid) {
        if (isAdmin) {
            val registration = firestore.collection("privateChats").whereArrayContains("participants", uid)
                .addSnapshotListener { snapshot, error ->
                    if (error == null) {
                        val unread = snapshot?.documents.orEmpty().filter { doc ->
                            (doc.get("unreadFor") as? List<*>)?.contains(uid) == true
                        }.mapNotNull { doc ->
                            (doc.get("participants") as? List<*>)?.filterIsInstance<String>()?.firstOrNull { it != uid }
                        }.toSet()
                        unreadClients = unread
                        hasUnread = unread.isNotEmpty()
                    }
                }
            onDispose { registration.remove() }
        } else {
            val adminUid = admin?.uid
            if (adminUid.isNullOrBlank()) {
                hasUnread = false
                onDispose { }
            } else {
                val threadId = listOf(uid, adminUid).sorted().joinToString("_")
                val registration = firestore.collection("privateChats").document(threadId)
                    .addSnapshotListener { snapshot, error ->
                        if (error == null) hasUnread = (snapshot?.get("unreadFor") as? List<*>)?.contains(uid) == true
                    }
                onDispose { registration.remove() }
            }
        }
    }

    fun loadClients() {
        loading = true
        firestore.collection("users").limit(100).get(Source.CACHE)
            .addOnSuccessListener { cached ->
                clients = cached.documents.filter { it.getString("role")?.equals("admin", true) != true }
                    .map { ChatClient(it.id, it.getString("fullName") ?: it.getString("name") ?: it.getString("email") ?: "USER", it.getString("email") ?: "") }
                if (cached.isEmpty) {
                    firestore.collection("users").limit(100).get(Source.SERVER)
                        .addOnSuccessListener { fresh ->
                            clients = fresh.documents.filter { it.getString("role")?.equals("admin", true) != true }
                                .map { ChatClient(it.id, it.getString("fullName") ?: it.getString("name") ?: it.getString("email") ?: "USER", it.getString("email") ?: "") }
                            loading = false
                        }.addOnFailureListener { loading = false; notice = it.localizedMessage ?: "Could not load clients." }
                } else loading = false
            }.addOnFailureListener {
                firestore.collection("users").limit(100).get(Source.SERVER)
                    .addOnSuccessListener { fresh ->
                        clients = fresh.documents.filter { it.getString("role")?.equals("admin", true) != true }
                            .map { ChatClient(it.id, it.getString("fullName") ?: it.getString("name") ?: it.getString("email") ?: "USER", it.getString("email") ?: "") }
                        loading = false
                    }.addOnFailureListener { loading = false; notice = it.localizedMessage ?: "Could not load clients." }
            }
    }

    Column(
        Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp))
            .border(1.dp, Color(0xFFE1E8F3), RoundedCornerShape(20.dp)).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.size(45.dp).background(Brush.linearGradient(listOf(Color(0xFF173D77), Color(0xFF2879C7))), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Chat, null, tint = Color.White, modifier = Modifier.size(23.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(if (isAdmin) "CLIENT SUPPORT" else "PRIVATE SUPPORT", color = ChatNavy, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text(if (isAdmin) "Start or continue a private client conversation" else "Chat privately with the IPRN PAY admin", color = ChatMuted, fontSize = 11.sp)
            }
            if (hasUnread) ChatIncomingIndicator()
        }
        if (!isAdmin) {
            Button(
                onClick = { expanded = true },
                enabled = !loading && admin != null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = ChatBlue),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text(if (loading) "CONNECTING…" else "MESSAGE ADMIN", fontWeight = FontWeight.Bold)
                    if (hasUnread) { Spacer(Modifier.width(8.dp)); ChatIncomingIndicator() }
                }
            }
            if (loading && admin == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            Button(
                onClick = { expanded = !expanded; if (expanded && clients.isEmpty()) loadClients() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = ChatBlue),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text("ADD CLIENT MESSAGES", fontWeight = FontWeight.Bold)
                    if (hasUnread) { Spacer(Modifier.width(8.dp)); ChatIncomingIndicator() }
                }
            }

        }
        if (notice.isNotBlank()) Text(notice, color = Color(0xFFB3261E), fontSize = 11.sp)
    }

    // Render either support conversation in a compact floating dialog above the current dashboard.
    if (expanded) {
        Dialog(
            onDismissRequest = { expanded = false; selected = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true)
        ) {
            Column(
                Modifier.fillMaxWidth(0.94f).heightIn(max = 620.dp)
                    .background(Color.White, RoundedCornerShape(22.dp))
                    .border(1.dp, Color(0xFFDCE5F2), RoundedCornerShape(22.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (isAdmin) "CLIENT CHAT" else "AGENT CHAT", color = ChatNavy, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        Text(if (selected == null && isAdmin) "Choose a client to start chatting" else "Floating private conversation", color = ChatMuted, fontSize = 10.sp)
                    }
                    IconButton(onClick = { expanded = false; selected = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Close chat", tint = ChatNavy)
                    }
                }
                val peer = selected ?: if (!isAdmin) admin else null
                if (peer != null) {
                    PrivateChatConversation(uid, peer, if (isAdmin) "ADMIN" else "YOU") {
                        if (isAdmin) selected = null else { expanded = false; selected = null }
                    }
                } else if (isAdmin) {
                    OutlinedTextField(value = filter, onValueChange = { filter = it }, modifier = Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text("Search client name or email") })
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        clients.filter { it.name.contains(filter, true) || it.email.contains(filter, true) }
                            .take(100).forEach { client ->
                                Row(
                                    Modifier.fillMaxWidth().background(Color(0xFFF1F5FC), RoundedCornerShape(12.dp))
                                        .clickable { selected = client }.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(client.name, color = ChatNavy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text(client.email.ifBlank { client.uid }, color = ChatMuted, fontSize = 10.sp)
                                    }
                                    if (client.uid in unreadClients) ChatIncomingIndicator()
                                    Text("OPEN CHAT  ›", color = ChatBlue, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                }
                            }
                        if (!loading && clients.isEmpty()) Text("No client accounts found.", color = ChatMuted, fontSize = 12.sp)
                    }
                } else {
                    Text(if (loading) "Connecting to agent…" else "Agent support is unavailable.", color = ChatMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun PrivateChatConversation(currentUid: String, peer: ChatClient, currentLabel: String, onBack: () -> Unit) {
    val firestore = remember { FirebaseFirestore.getInstance() }
    val participants = remember(currentUid, peer.uid) { listOf(currentUid, peer.uid).sorted() }
    val threadId = remember(participants) { participants.joinToString("_") }
    var messages by remember(threadId) { mutableStateOf<List<PrivateChatMessage>>(emptyList()) }
    var draft by remember(threadId) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    DisposableEffect(threadId) {
        firestore.collection("privateChats").document(threadId)
            .update("unreadFor", com.google.firebase.firestore.FieldValue.arrayRemove(currentUid))
        val registration: ListenerRegistration = firestore.collection("privateChats").document(threadId)
            .collection("messages").orderBy("createdAt").limit(100)
            .addSnapshotListener { snapshot, issue ->
                if (issue != null) { error = issue.localizedMessage ?: "Chat sync failed."; return@addSnapshotListener }
                messages = snapshot?.documents.orEmpty().map { doc ->
                    PrivateChatMessage(doc.id, doc.getString("senderUid") ?: "",
                        doc.getString("senderName") ?: "USER", doc.getString("text") ?: "",
                        doc.getTimestamp("createdAt"))
                }
            }
        onDispose { registration.remove() }
    }

    Column(Modifier.fillMaxWidth().background(Color(0xFFF4F7FC), RoundedCornerShape(16.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text("BACK", color = ChatBlue, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Text(peer.name, color = ChatNavy, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                Text("PRIVATE CHAT • MESSAGES SYNC LIVE", color = ChatMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Surface(color = Color(0xFFE1F4EA), shape = RoundedCornerShape(20.dp)) {
                Text("PRIVATE", color = Color(0xFF167348), fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
            }
        }
        if (messages.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(110.dp), contentAlignment = Alignment.Center) {
                Text("No messages yet. Start the conversation below.", color = ChatMuted, fontSize = 11.sp)
            }
        } else {
            Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                messages.forEach { item ->
                    val mine = item.senderUid == currentUid
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                        Surface(color = if (mine) Color(0xFF1459B2) else Color.White,
                            shape = RoundedCornerShape(15.dp),
                            shadowElevation = 1.dp) {
                            Column(Modifier.widthIn(max = 280.dp).padding(horizontal = 11.dp, vertical = 8.dp)) {
                                if (!mine) Text(item.senderName, color = ChatBlue, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Text(item.text, color = if (mine) Color.White else ChatNavy, fontSize = 13.sp)
                                item.createdAt?.let { stamp ->
                                    Text(java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault()).format(stamp.toDate()),
                                        color = if (mine) Color(0xFFDDEAFF) else ChatMuted, fontSize = 8.sp,
                                        modifier = Modifier.align(Alignment.End))
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            OutlinedTextField(value = draft, onValueChange = { draft = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Write a message…", fontSize = 12.sp) }, maxLines = 4,
                shape = RoundedCornerShape(15.dp))
            IconButton(onClick = {
                val body = draft.trim()
                if (body.isNotEmpty() && !sending) {
                    sending = true; error = ""
                    val chat = firestore.collection("privateChats").document(threadId)
                    chat.set(mapOf("participants" to participants, "updatedAt" to FieldValue.serverTimestamp(),
                        "lastMessage" to body, "lastSenderUid" to currentUid, "unreadFor" to listOf(peer.uid)),
                        com.google.firebase.firestore.SetOptions.merge())
                        .addOnSuccessListener {
                            chat.collection("messages").add(mapOf("senderUid" to currentUid,
                                "senderName" to currentLabel, "text" to body,
                                "createdAt" to FieldValue.serverTimestamp()))
                                .addOnSuccessListener { draft = ""; sending = false }
                                .addOnFailureListener { error = it.localizedMessage ?: "Message could not be sent."; sending = false }
                        }.addOnFailureListener { error = it.localizedMessage ?: "Message could not be sent."; sending = false }
                }
            }, enabled = draft.isNotBlank() && !sending) {
                Icon(Icons.Default.Send, contentDescription = "Send message", tint = ChatBlue)
            }
        }
        if (error.isNotBlank()) Text(error, color = Color(0xFFB3261E), fontSize = 10.sp)
    }
}
