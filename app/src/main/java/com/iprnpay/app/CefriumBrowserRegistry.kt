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

/** Tracks embedded Chromium instances so Activity lifecycle and tab visibility reach each browser. */
internal object CefriumBrowserRegistry {
    private val browsers = Collections.newSetFromMap(WeakHashMap<CefriumBrowser, Boolean>())
    private val visibility = WeakHashMap<CefriumBrowser, Boolean>()
    private var activityResumed = true

    @Synchronized fun register(browser: CefriumBrowser) {
        browsers.add(browser)
        visibility[browser] = true
    }

    @Synchronized fun setVisible(browser: CefriumBrowser, visible: Boolean) {
        if (browser.isClosed()) return
        val previous = visibility[browser]
        if (previous == visible) return
        visibility[browser] = visible
        val shouldShow = visible && activityResumed
        browser.setPageVisible(shouldShow)
        browser.setFocus(shouldShow)
        if (shouldShow) browser.onResume() else browser.suspendMedia()
    }

    @Synchronized fun release(browser: CefriumBrowser) {
        browsers.remove(browser)
        visibility.remove(browser)
        if (!browser.isClosed()) browser.close()
    }

    @Synchronized fun onPause() {
        activityResumed = false
        browsers.toList().forEach { if (!it.isClosed()) it.onPause() }
    }

    @Synchronized fun onResume() {
        activityResumed = true
        browsers.toList().forEach { browser ->
            if (!browser.isClosed()) {
                if (visibility[browser] == false) browser.setPageVisible(false)
                else browser.onResume()
            }
        }
    }
}
