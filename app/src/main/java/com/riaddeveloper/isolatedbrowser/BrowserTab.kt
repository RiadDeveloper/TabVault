package com.riaddeveloper.isolatedbrowser

import android.webkit.WebView

/**
 * One tab = one WebView + one WebView profile.
 * The profile owns the cookies, localStorage, cache and logins of this tab,
 * so nothing from this tab is visible in any other tab.
 */
class BrowserTab(
    val profileName: String,
    var title: String = "New tab",
    // Name the user gave this tab, shown in the strip and overview.
    var name: String = "",
    var url: String = HOME_URL,
    // True when this tab was opened as a popup of another tab.
    // It shares that tab's profile, like a popup window in a desktop browser.
    val sharedProfile: Boolean = false
) {
    var webView: WebView? = null
    var loaded: Boolean = false

    companion object {
        const val HOME_URL = "about:home"
    }
}
