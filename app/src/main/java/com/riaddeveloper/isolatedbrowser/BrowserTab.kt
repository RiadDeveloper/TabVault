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
    val sharedProfile: Boolean = false,
    var isPinned: Boolean = false,
    var colorTag: Int = 0, // 0=None, 1=Teal, 2=Violet, 3=Emerald, 4=Amber, 5=Rose
    var category: String = "General",
    var isBurnAfterClose: Boolean = false,
    var isLocked: Boolean = false,
    var isSuspended: Boolean = false,
    var userAgentMode: String = "Default",
    var customCss: String = "",
    // True for the Google Accounts vault tab. Its profile is kept forever,
    // closing the tab must not delete the saved Google logins.
    val isVaultTab: Boolean = false,
    var lastActiveAt: Long = System.currentTimeMillis()
) {
    var webView: WebView? = null
    var loaded: Boolean = false
    var blockedAdsCount: Int = 0
    var savedBytesEstimate: Long = 0L
    var isLoading: Boolean = false
    var loadProgress: Int = 0

    companion object {
        const val HOME_URL = "about:home"

        val TAG_COLORS = intArrayOf(
            0x00000000,          // 0: None
            0xFF48F5E2.toInt(),  // 1: Teal
            0xFFA78BFA.toInt(),  // 2: Violet
            0xFF4ADE80.toInt(),  // 3: Emerald
            0xFFFBBF24.toInt(),  // 4: Amber
            0xFFFF5C6C.toInt()   // 5: Rose
        )

        val TAG_NAMES = arrayOf("None", "Teal", "Violet", "Emerald", "Amber", "Rose")
        val CATEGORIES = arrayOf("General", "Work", "Personal", "Finance", "Dev", "Shopping")
    }
}
