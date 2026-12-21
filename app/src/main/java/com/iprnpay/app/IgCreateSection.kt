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

private const val IG_CREATE_HOME = "https://business.facebook.com/"
private const val IG_CREATE_MAX_TABS = 10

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
            Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Separate browser profiles are not supported by the Android System WebView installed on this device. Update Android System WebView or Chrome to use isolated tabs.",
                    color = Color(0xFF071A3D), fontSize = 14.sp
                )
            }
        } else {
            Box(Modifier.fillMaxSize()) {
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
    }
}
