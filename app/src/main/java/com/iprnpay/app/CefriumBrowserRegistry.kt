package com.iprnpay.app

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.cefrium.CefriumBrowser
import java.util.Collections
import java.util.WeakHashMap

internal fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

/** Tracks embedded Chromium instances so Activity pause/resume reaches every live browser. */
internal object CefriumBrowserRegistry {
    private val browsers = Collections.newSetFromMap(WeakHashMap<CefriumBrowser, Boolean>())

    @Synchronized fun register(browser: CefriumBrowser) {
        browsers.add(browser)
    }

    @Synchronized fun release(browser: CefriumBrowser) {
        browsers.remove(browser)
        if (!browser.isClosed()) browser.close()
    }

    @Synchronized fun onPause() {
        browsers.toList().forEach { if (!it.isClosed()) it.onPause() }
    }

    @Synchronized fun onResume() {
        browsers.toList().forEach { if (!it.isClosed()) it.onResume() }
    }
}
