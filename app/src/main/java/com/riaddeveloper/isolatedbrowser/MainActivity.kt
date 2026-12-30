package com.riaddeveloper.isolatedbrowser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLEncoder
import java.util.zip.ZipInputStream
import java.util.UUID

class MainActivity : Activity() {

    private lateinit var tabStrip: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var addressBar: EditText
    private lateinit var progress: ProgressBar
    private lateinit var webContainer: FrameLayout

    private val tabs = mutableListOf<BrowserTab>()
    private var currentIndex = -1

    // True when the device WebView supports separate profiles per tab.
    private var isolationSupported = false

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingWebPermission: PermissionRequest? = null
    private var pendingGeoOrigin: String? = null
    private var pendingGeoCallback: GeolocationPermissions.Callback? = null

    private val currentTab: BrowserTab?
        get() = tabs.getOrNull(currentIndex)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tabStrip = findViewById(R.id.tabStrip)
        tabScroll = findViewById(R.id.tabScroll)
        addressBar = findViewById(R.id.addressBar)
        progress = findViewById(R.id.progress)
        webContainer = findViewById(R.id.webContainer)

        isolationSupported = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        }.getOrDefault(false)

        findViewById<TextView>(R.id.btnBack).setOnClickListener {
            currentTab?.webView?.let { if (it.canGoBack()) it.goBack() }
        }
        findViewById<TextView>(R.id.btnForward).setOnClickListener {
            currentTab?.webView?.let { if (it.canGoForward()) it.goForward() }
        }
        findViewById<TextView>(R.id.btnReload).setOnClickListener {
            currentTab?.webView?.reload()
        }
        findViewById<TextView>(R.id.btnHome).setOnClickListener {
            currentTab?.let { loadInTab(it, BrowserTab.HOME_URL) }
        }
        findViewById<TextView>(R.id.btnTabs).setOnClickListener { showTabOverview() }
        findViewById<TextView>(R.id.btnNewTab).setOnClickListener { promptNewTab() }
        findViewById<TextView>(R.id.btnScripts).setOnClickListener { showScripts() }
        findViewById<TextView>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<TextView>(R.id.btnMenu).setOnClickListener { showMenu() }

        addressBar.setOnEditorActionListener { _, actionId, event ->
            val go = actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER &&
                    event.action == KeyEvent.ACTION_DOWN)
            if (go) {
                openAddress(addressBar.text.toString())
                true
            } else false
        }
        addressBar.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) showCurrentUrl()
        }

        restoreTabs()

        val startUrl = intent?.dataString
        if (startUrl != null) {
            newTab(startUrl)
        } else if (tabs.isEmpty()) {
            newTab()
        } else {
            selectTab(currentIndex.coerceIn(0, tabs.lastIndex))
        }

        if (!isolationSupported) showIsolationWarning()
        // Ask once so site notifications and downloads can notify.
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIF)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { newTab(it) }
    }

    // ------------------------------------------------------------------ tabs

    private fun displayName(tab: BrowserTab): String =
        tab.name.ifBlank { tab.title.ifBlank { "New tab" } }

    private fun promptNewTab() {
        val input = EditText(this).apply {
            hint = "Tab name (optional), e.g. Work Gmail"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("New isolated tab")
            .setMessage("This tab gets its own login and data. Nothing comes from other tabs.")
            .setView(input)
            .setPositiveButton("Create tab") { _, _ ->
                newTab(name = input.text.toString().trim())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renameTab(index: Int, after: () -> Unit = {}) {
        val tab = tabs.getOrNull(index) ?: return
        val input = EditText(this).apply {
            hint = "Tab name"
            setSingleLine(true)
            setText(tab.name)
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Rename tab")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                tab.name = input.text.toString().trim()
                renderTabStrip()
                saveTabs()
                after()
            }
            .setNegativeButton("Cancel") { _, _ -> after() }
            .show()
    }

    // Closing a tab deletes its whole profile, so make it deliberate:
    // the user must type DELETE before the Delete button works.
    private fun confirmCloseTab(index: Int) {
        val tab = tabs.getOrNull(index) ?: return
        val input = EditText(this).apply {
            hint = "Type DELETE"
            setSingleLine(true)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Delete this tab?")
            .setMessage(
                "\"${displayName(tab)}\" will be deleted.\n\n" +
                    "Its login, cookies and all data in this tab will be removed. " +
                    "This cannot be undone.\n\nType DELETE to confirm."
            )
            .setView(input)
            .setPositiveButton("Delete", null)
            .setNegativeButton("Cancel", null)
            .create()
        dialog.setOnShowListener {
            val delete = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            delete.isEnabled = false
            delete.setTextColor(getColor(R.color.text_dim))
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun afterTextChanged(e: Editable?) {
                    val ok = e?.toString()?.trim() == "DELETE"
                    delete.isEnabled = ok
                    delete.setTextColor(
                        if (ok) 0xFFFF5252.toInt() else getColor(R.color.text_dim)
                    )
                }
            })
            delete.setOnClickListener {
                dialog.dismiss()
                // Index may have moved while the dialog was open.
                val at = tabs.indexOf(tab)
                if (at >= 0) closeTab(at)
            }
        }
        dialog.show()
    }

    private fun newTab(url: String = BrowserTab.HOME_URL, name: String = "") {
        if (!isolationSupported && tabs.isNotEmpty()) {
            // Without profile support every tab would share one login session.
            // Refuse a second tab instead of silently breaking isolation.
            showIsolationWarning()
            return
        }
        val tab = BrowserTab(profileName = "tab_" + UUID.randomUUID().toString().replace("-", ""))
        tab.url = url
        tab.name = name
        tabs.add(tab)
        selectTab(tabs.lastIndex)
        saveTabs()
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        currentIndex = index
        val tab = tabs[index]
        val webView = ensureWebView(tab)

        webContainer.removeAllViews()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webContainer.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        if (!tab.loaded) {
            tab.loaded = true
            loadInTab(tab, tab.url)
        }
        showCurrentUrl()
        renderTabStrip()
        saveTabs()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val tab = tabs.removeAt(index)

        tab.webView?.let { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        tab.webView = null

        // Closing a tab wipes its profile: cookies, storage and logins go with it.
        // A popup tab shares its parent profile, so only delete when nobody uses it.
        if (isolationSupported && tabs.none { it.profileName == tab.profileName }) {
            runCatching { ProfileStore.getInstance().deleteProfile(tab.profileName) }
        }

        if (tabs.isEmpty()) {
            currentIndex = -1
            newTab()
            return
        }
        selectTab(currentIndex.coerceIn(0, tabs.lastIndex))
    }

    private fun renderTabStrip() {
        tabStrip.removeAllViews()
        tabs.forEachIndexed { index, tab ->
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(6), dp(6), dp(6))
                setBackgroundResource(
                    if (index == currentIndex) R.drawable.bg_tab_active
                    else R.drawable.bg_tab
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                setOnClickListener { selectTab(index) }
            }
            val label = TextView(this).apply {
                text = displayName(tab)
                maxLines = 1
                maxWidth = dp(120)
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(getColor(if (index == currentIndex) R.color.text else R.color.text_dim))
                textSize = 13f
                if (index == currentIndex) setTypeface(typeface, Typeface.BOLD)
            }
            val close = TextView(this).apply {
                text = "×"
                textSize = 18f
                setTextColor(getColor(R.color.text_dim))
                setPadding(dp(8), 0, dp(4), 0)
                setOnClickListener { confirmCloseTab(index) }
            }
            chip.addView(label)
            chip.addView(close)
            chip.alpha = 0f
            tabStrip.addView(chip)
            chip.animate().alpha(1f).setDuration(160).start()
        }
        tabScroll.post { tabScroll.fullScroll(View.FOCUS_RIGHT) }
    }

    // Full-screen overview of every tab: open, rename or delete from here.
    private fun showTabOverview() {
        val root = findViewById<FrameLayout>(android.R.id.content)
        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        fun close() { root.removeView(overlay) }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "All tabs (${tabs.size})"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(this).apply {
            text = "+ New"
            textSize = 15f
            setTextColor(getColor(R.color.teal))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { close(); promptNewTab() }
        })
        header.addView(TextView(this).apply {
            text = "Done"
            textSize = 15f
            setTextColor(getColor(R.color.text))
            setPadding(dp(12), dp(8), dp(4), dp(8))
            setOnClickListener { close() }
        })
        overlay.addView(header)
        overlay.addView(TextView(this).apply {
            text = "Every tab has its own login and data. Deleting a tab removes them."
            textSize = 13f
            setTextColor(getColor(R.color.text_dim))
            setPadding(0, dp(4), 0, dp(14))
        })

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tabs.forEachIndexed { index, tab ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setBackgroundResource(
                    if (index == currentIndex) R.drawable.bg_tab_active else R.drawable.bg_tab
                )
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
                setOnClickListener { close(); selectTab(index) }
            }
            card.addView(TextView(this).apply {
                text = displayName(tab) + if (index == currentIndex) "  •  open" else ""
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(getColor(R.color.text))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            if (tab.name.isNotBlank() && tab.title.isNotBlank() && tab.title != tab.name) {
                card.addView(TextView(this).apply {
                    text = tab.title
                    textSize = 13f
                    setTextColor(getColor(R.color.text_dim))
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                })
            }
            card.addView(TextView(this).apply {
                text = displayUrl(tab.url).ifBlank { "Home" }
                textSize = 12f
                setTextColor(getColor(R.color.text_dim))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            }
            actions.addView(TextView(this).apply {
                text = "Rename"
                textSize = 14f
                setTextColor(getColor(R.color.teal))
                setPadding(0, dp(6), dp(20), dp(6))
                setOnClickListener {
                    close()
                    renameTab(index) { showTabOverview() }
                }
            })
            actions.addView(TextView(this).apply {
                text = "Delete tab"
                textSize = 14f
                setTextColor(0xFFFF5252.toInt())
                setPadding(0, dp(6), dp(6), dp(6))
                setOnClickListener { close(); confirmCloseTab(index) }
            })
            card.addView(actions)
            list.addView(card)
        }
        overlay.addView(ScrollView(this).apply {
            addView(list)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        })
        overlay.alpha = 0f
        overlay.translationY = dp(24).toFloat()
        root.addView(
            overlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        overlay.animate().alpha(1f).translationY(0f).setDuration(220).start()
    }

    // ------------------------------------------------------------ advanced
    private fun jsonList(key: String): JSONArray {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(key, "[]")
        return runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
    }

    private fun recordHistory(title: String, url: String) {
        val history = jsonList(KEY_HISTORY)
        if (history.length() > 0 &&
            history.optJSONObject(0)?.optString("url") == url) return
        val next = JSONArray()
        next.put(JSONObject().put("title", title).put("url", url)
            .put("time", System.currentTimeMillis()))
        for (i in 0 until minOf(history.length(), 199)) next.put(history.get(i))
        setPref(KEY_HISTORY, next.toString())
    }

    private fun showMenu() {
        val tab = currentTab ?: return
        val items = arrayOf(
            "Bookmark this page", "Bookmarks", "History", "Find in page",
            "Reader mode", "Translate page", "Share page", "Copy link",
            "Desktop site: " + if (prefBool("desktop", false)) "on" else "off",
            "Clear this tab's data", "Settings"
        )
        AlertDialog.Builder(this)
            .setTitle(displayName(tab))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> addBookmark(tab)
                    1 -> showSavedList("Bookmarks", KEY_BOOKMARKS)
                    2 -> showSavedList("History", KEY_HISTORY)
                    3 -> findInPage()
                    4 -> readerMode()
                    5 -> currentTab?.let {
                        loadInTab(it, "https://translate.google.com/translate?sl=auto&tl=bn&u=" +
                            URLEncoder.encode(it.url, "UTF-8"))
                    }
                    6 -> sharePage(tab)
                    7 -> copyLink(tab)
                    8 -> {
                        setPref("desktop", !prefBool("desktop", false))
                        tab.webView?.let { applySettings(it); it.reload() }
                    }
                    9 -> clearTabData(tab)
                    10 -> showSettings()
                }
            }
            .show()
    }

    private fun addBookmark(tab: BrowserTab) {
        val bookmarks = jsonList(KEY_BOOKMARKS)
        bookmarks.put(JSONObject().put("title", displayName(tab)).put("url", tab.url))
        setPref(KEY_BOOKMARKS, bookmarks.toString())
        Toast.makeText(this, "Bookmarked", Toast.LENGTH_SHORT).show()
    }

    private fun showSavedList(title: String, key: String) {
        val items = jsonList(key)
        if (items.length() == 0) {
            Toast.makeText(this, "Nothing here yet", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = Array(items.length()) { i ->
            val item = items.optJSONObject(i)
            (item?.optString("title")?.ifBlank { "Page" } ?: "Page") +
                "\n" + (item?.optString("url") ?: "")
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setItems(labels) { _, which ->
                val url = items.optJSONObject(which)?.optString("url") ?: return@setItems
                currentTab?.let { loadInTab(it, url) }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun findInPage() {
        val input = EditText(this).apply { hint = "Find text"; setSingleLine(true) }
        AlertDialog.Builder(this)
            .setTitle("Find in page")
            .setView(input)
            .setPositiveButton("Find") { _, _ ->
                currentTab?.webView?.findAllAsync(input.text.toString())
            }
            .setNeutralButton("Next") { _, _ -> currentTab?.webView?.findNext(true) }
            .setNegativeButton("Close") { _, _ -> currentTab?.webView?.clearMatches() }
            .show()
    }

    private fun readerMode() {
        currentTab?.webView?.evaluateJavascript(
            "(function(){var t=document.body.innerText;" +
                "document.body.innerHTML='<div style=\"max-width:680px;margin:auto;" +
                "padding:24px;font-family:serif;font-size:18px;line-height:1.7;" +
                "white-space:pre-wrap\">'+t.replace(/</g,'&lt;')+'</div>';" +
                "document.body.style.background='#111317';" +
                "document.body.style.color='#F2F4F6';})();", null)
    }

    private fun sharePage(tab: BrowserTab) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, displayName(tab))
            putExtra(Intent.EXTRA_TEXT, tab.url)
        }
        runCatching { startActivity(Intent.createChooser(intent, "Share page")) }
    }

    private fun copyLink(tab: BrowserTab) {
        val clipboard = getSystemService(android.content.ClipboardManager::class.java)
        clipboard.setPrimaryClip(
            android.content.ClipData.newPlainText("link", tab.url))
        Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show()
    }

    private fun clearTabData(tab: BrowserTab) {
        tab.webView?.apply {
            clearCache(true)
            clearHistory()
            clearFormData()
        }
        if (isolationSupported) {
            runCatching {
                ProfileStore.getInstance().getProfile(tab.profileName)
                    ?.cookieManager?.removeAllCookies(null)
            }
        }
        Toast.makeText(this, "This tab's data cleared", Toast.LENGTH_SHORT).show()
        tab.webView?.reload()
    }

    // ------------------------------------------------------------- settings
    private fun prefBool(key: String, def: Boolean): Boolean =
        getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(key, def)

    private fun prefString(key: String, def: String): String =
        getSharedPreferences(PREFS, MODE_PRIVATE).getString(key, def) ?: def

    private fun setPref(key: String, value: Any) {
        val edit = getSharedPreferences(PREFS, MODE_PRIVATE).edit()
        when (value) {
            is Boolean -> edit.putBoolean(key, value)
            is Int -> edit.putInt(key, value)
            else -> edit.putString(key, value.toString())
        }
        edit.apply()
    }

    private fun applySettings(webView: WebView) {
        webView.settings.javaScriptEnabled = prefBool("js", true)
        webView.settings.loadsImagesAutomatically = !prefBool("block_images", false)
        webView.settings.mediaPlaybackRequiresUserGesture =
            !prefBool("autoplay", true)
        webView.settings.setSupportMultipleWindows(!prefBool("block_popups", false))
        webView.settings.textZoom = prefString("text_zoom", "100").toIntOrNull() ?: 100
        webView.settings.safeBrowsingEnabled = prefBool("safe_browsing", true)
        runCatching {
            if (isolationSupported) {
                // profile cookie manager is per tab
            } else {
                CookieManager.getInstance().setAcceptThirdPartyCookies(
                    webView, prefBool("third_party", true))
            }
        }
        if (prefBool("keep_awake", false)) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        if (prefBool("desktop", false)) {
            webView.settings.userAgentString =
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/120.0 Safari/537.36"
            webView.settings.loadWithOverviewMode = true
            webView.settings.useWideViewPort = true
        }
    }

    private fun showSettings() {
        val root = findViewById<FrameLayout>(android.R.id.content)
        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            alpha = 0f
        }
        fun close() { root.removeView(overlay) }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Settings"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(getColor(R.color.text))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(this).apply {
            text = "Done"
            textSize = 15f
            setTextColor(getColor(R.color.teal))
            setPadding(dp(12), dp(8), dp(4), dp(8))
            setOnClickListener { close() }
        })
        overlay.addView(header)

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun toggle(title: String, sub: String, key: String, def: Boolean) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(12), dp(4), dp(12))
            }
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            texts.addView(TextView(this).apply {
                text = title; textSize = 15f; setTextColor(getColor(R.color.text))
            })
            texts.addView(TextView(this).apply {
                text = sub; textSize = 12f; setTextColor(getColor(R.color.text_dim))
            })
            row.addView(texts)
            row.addView(CheckBox(this).apply {
                isChecked = prefBool(key, def)
                setOnCheckedChangeListener { _, checked ->
                    setPref(key, checked)
                    tabs.forEach { it.webView?.let { w -> applySettings(w) } }
                }
            })
            list.addView(row)
        }
        fun choice(title: String, key: String, options: List<String>, def: String) {
            list.addView(TextView(this).apply {
                text = "$title: ${prefString(key, def)}"
                textSize = 15f
                setTextColor(getColor(R.color.text))
                setPadding(dp(4), dp(14), dp(4), dp(14))
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(title)
                        .setItems(options.toTypedArray()) { _, which ->
                            setPref(key, options[which])
                            close(); showSettings()
                        }
                        .show()
                }
            })
        }

        toggle("Developer mode", "Load extension files in Ext", "dev_mode", false)
        toggle("Desktop site", "Request desktop pages", "desktop", false)
        toggle("JavaScript", "Allow sites to run JavaScript", "js", true)
        toggle("Block images", "Faster, less data", "block_images", false)
        toggle("Autoplay media", "Video and audio can start alone", "autoplay", true)
        toggle("Block popups", "Stop sites opening new windows", "block_popups", false)
        toggle("Third-party cookies", "Allow cookies from other sites", "third_party", true)
        toggle("Safe Browsing", "Warn about dangerous sites", "safe_browsing", true)
        toggle("Clear history on exit", "History is wiped when app closes", "clear_history_exit", false)
        toggle("Keep screen on", "Screen stays awake while browsing", "keep_awake", false)
        choice("Search engine", "search_engine",
            listOf("Google", "DuckDuckGo", "Bing"), "Google")
        choice("Text size %", "text_zoom",
            listOf("80", "90", "100", "110", "125", "150"), "100")
        choice("Download connections", "dl_connections",
            listOf("1", "2", "4", "8"), "4")
        list.addView(TextView(this).apply {
            text = "Clear browsing history"
            textSize = 15f
            setTextColor(0xFFFF5252.toInt())
            setPadding(dp(4), dp(14), dp(4), dp(14))
            setOnClickListener {
                setPref(KEY_HISTORY, "[]")
                Toast.makeText(this@MainActivity, "History cleared", Toast.LENGTH_SHORT).show()
            }
        })
        list.addView(TextView(this).apply {
            text = "TabVault  •  Developed by Riad Developer"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(getColor(R.color.text_dim))
            setPadding(0, dp(24), 0, dp(8))
        })
        overlay.addView(ScrollView(this).apply {
            addView(list)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        })
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay.animate().alpha(1f).setDuration(180).start()
    }

    // ------------------------------------------------- scripts (extensions)
    // Real Chrome extensions (.crx) cannot run inside Android WebView.
    // The honest alternative is userscripts: your own JavaScript, run on
    // pages you choose, like Tampermonkey scripts.
    private fun loadScripts(): JSONArray {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SCRIPTS, "[]")
        return runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
    }

    private fun saveScripts(array: JSONArray) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_SCRIPTS, array.toString()).apply()
    }

    private fun showScripts() {
        val scripts = loadScripts()
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Scripts")
            .setMessage(
                "Chrome extensions cannot fully run inside Android WebView. " +
                    "Content scripts from an extension file can run here. " +
                    "Background, popup and chrome.* APIs cannot."
            )
            .setView(ScrollView(this).apply { addView(list) })
            .setPositiveButton("Add script") { _, _ -> editScript(-1) }
            .setNeutralButton(
                if (prefBool("dev_mode", false)) "Load extension file" else null
            ) { _, _ -> pickExtensionFile() }
            .setNegativeButton("Close", null)
            .create()
        if (scripts.length() == 0) {
            list.addView(TextView(this).apply {
                text = "No scripts yet."
                setTextColor(getColor(R.color.text_dim))
                setPadding(dp(8), dp(8), dp(8), dp(8))
            })
        }
        for (i in 0 until scripts.length()) {
            val item = scripts.optJSONObject(i) ?: continue
            list.addView(TextView(this).apply {
                val on = item.optBoolean("enabled", true)
                text = (if (on) "● " else "○ ") + item.optString("name", "Script") +
                    "\n" + item.optString("match", "*")
                textSize = 14f
                setTextColor(getColor(R.color.text))
                setPadding(dp(10), dp(12), dp(10), dp(12))
                setBackgroundResource(R.drawable.bg_tab)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                setOnClickListener { dialog.dismiss(); editScript(i) }
            })
        }
        dialog.show()
    }

    private fun pickExtensionFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_EXT)
        }
    }

    // Load a .zip or .crx extension: read manifest.json, take its
    // content scripts, and run them like userscripts on matching sites.
    private fun importExtension(uri: Uri) {
        Thread {
            val result = runCatching {
                val bytes = contentResolver.openInputStream(uri)?.readBytes()
                    ?: error("Could not read file")
                // .crx has a header before the zip data.
                var offset = 0
                for (i in 0 until bytes.size - 3) {
                    if (bytes[i] == 'P'.code.toByte() && bytes[i + 1] == 'K'.code.toByte()) {
                        offset = i; break
                    }
                }
                val files = mutableMapOf<String, String>()
                ZipInputStream(ByteArrayInputStream(bytes, offset, bytes.size - offset))
                    .use { zip ->
                        var entry = zip.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory &&
                                (entry.name.endsWith(".json") || entry.name.endsWith(".js"))
                            ) {
                                files[entry.name] =
                                    zip.readBytes().toString(Charsets.UTF_8)
                            }
                            entry = zip.nextEntry
                        }
                    }
                val manifestText = files["manifest.json"]
                    ?: files.entries.firstOrNull { it.key.endsWith("manifest.json") }?.value
                    ?: error("No manifest.json in this file")
                val manifest = JSONObject(manifestText)
                val extName = manifest.optString("name", "Extension")
                val scripts = loadScripts()
                var added = 0
                val contentScripts = manifest.optJSONArray("content_scripts")
                if (contentScripts != null) {
                    for (i in 0 until contentScripts.length()) {
                        val cs = contentScripts.optJSONObject(i) ?: continue
                        val matches = cs.optJSONArray("matches")
                        var match = "*"
                        if (matches != null && matches.length() > 0) {
                            // *://*.example.com/* -> example.com
                            match = matches.optString(0)
                                .substringAfter("://").substringBefore("/")
                                .removePrefix("*.").removePrefix("*")
                                .ifBlank { "*" }
                        }
                        val jsFiles = cs.optJSONArray("js") ?: continue
                        val code = StringBuilder()
                        for (j in 0 until jsFiles.length()) {
                            val path = jsFiles.optString(j)
                            files[path]?.let { code.append(it).append("\n") }
                                ?: files.entries.firstOrNull {
                                    it.key.endsWith("/$path") || it.key == path
                                }?.value?.let { code.append(it).append("\n") }
                        }
                        if (code.isNotBlank()) {
                            scripts.put(
                                JSONObject()
                                    .put("name", "$extName (content script)")
                                    .put("match", match)
                                    .put("code", code.toString())
                                    .put("enabled", true)
                            )
                            added++
                        }
                    }
                }
                if (added == 0) error("No content scripts found in $extName")
                saveScripts(scripts)
                "$extName: $added content script(s) added"
            }
            runOnUiThread {
                Toast.makeText(
                    this,
                    result.getOrElse { it.message ?: "Import failed" },
                    Toast.LENGTH_LONG
                ).show()
                if (result.isSuccess) currentTab?.webView?.reload()
            }
        }.start()
    }

    private fun editScript(index: Int) {
        val scripts = loadScripts()
        val existing = if (index >= 0) scripts.optJSONObject(index) else null
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val nameInput = EditText(this).apply {
            hint = "Script name"
            setSingleLine(true)
            setText(existing?.optString("name", "") ?: "")
        }
        val matchInput = EditText(this).apply {
            hint = "Runs on site containing…  (* = every site)"
            setSingleLine(true)
            setText(existing?.optString("match", "*") ?: "*")
        }
        val codeInput = EditText(this).apply {
            hint = "JavaScript code"
            minLines = 6
            gravity = Gravity.TOP
            setText(existing?.optString("code", "") ?: "")
        }
        val enabledBox = CheckBox(this).apply {
            text = "Enabled"
            isChecked = existing?.optBoolean("enabled", true) ?: true
        }
        box.addView(nameInput); box.addView(matchInput)
        box.addView(codeInput); box.addView(enabledBox)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (index >= 0) "Edit script" else "Add script")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Save") { _, _ ->
                val item = JSONObject()
                    .put("name", nameInput.text.toString().trim().ifBlank { "Script" })
                    .put("match", matchInput.text.toString().trim().ifBlank { "*" })
                    .put("code", codeInput.text.toString())
                    .put("enabled", enabledBox.isChecked)
                if (index >= 0) scripts.put(index, item) else scripts.put(item)
                saveScripts(scripts)
                Toast.makeText(this, "Script saved", Toast.LENGTH_SHORT).show()
                currentTab?.webView?.reload()
            }
            .setNegativeButton("Cancel", null)
        if (index >= 0) {
            builder.setNeutralButton("Delete") { _, _ ->
                scripts.remove(index)
                saveScripts(scripts)
            }
        }
        builder.show()
    }

    private fun runScripts(view: WebView, url: String) {
        val scripts = loadScripts()
        for (i in 0 until scripts.length()) {
            val item = scripts.optJSONObject(i) ?: continue
            if (!item.optBoolean("enabled", true)) continue
            val match = item.optString("match", "*")
            if (match != "*" && !url.contains(match, ignoreCase = true)) continue
            val code = item.optString("code", "")
            if (code.isBlank()) continue
            // Small Tampermonkey-style helpers, then the user's code.
            val wrapped = "(function(){try{" +
                "window.GM_addStyle=function(css){var s=document.createElement('style');" +
                "s.textContent=css;document.head.appendChild(s);};" +
                "window.GM_log=function(m){console.log(m);};" +
                code +
                "}catch(e){console.error(e);}})();"
            view.evaluateJavascript(wrapped, null)
        }
    }

    // -------------------------------------------------------------- WebView

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(tab: BrowserTab): WebView {
        tab.webView?.let { return it }

        val webView = WebView(this)

        // This is the isolation: bind the WebView to the tab's own profile
        // before anything loads. Cookies, localStorage, cache, service
        // workers and logins then live only inside this profile.
        if (isolationSupported) {
            // Some WebView builds report support but still fail here.
            // Fall back to the default profile instead of crashing.
            val bound = runCatching {
                val profile =
                    ProfileStore.getInstance().getOrCreateProfile(tab.profileName)
                WebViewCompat.setProfile(webView, tab.profileName)
                profile.cookieManager.setAcceptCookie(true)
                profile.cookieManager.setAcceptThirdPartyCookies(webView, true)
            }.isSuccess
            if (!bound) isolationSupported = false
        }
        if (!isolationSupported) {
            runCatching {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
            }
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            mediaPlaybackRequiresUserGesture = false
            setGeolocationEnabled(true)
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            // Drop the WebView marker so Google sign-in pages accept the browser.
            userAgentString = userAgentString
                .replace("; wv", "")
                .replace("Version/4.0 ", "")
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                if (url.startsWith("http://") || url.startsWith("https://") ||
                    url.startsWith("about:")
                ) return false
                // tel:, mailto:, intent: and friends go to their own apps.
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                tab.url = url
                runScripts(view, url)
                if (url.startsWith("http")) recordHistory(tab.title, url)
                if (tab == currentTab) showCurrentUrl()
                saveTabs()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (tab != currentTab) return
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                progress.progress = newProgress
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                if (!title.isNullOrBlank()) {
                    tab.title = title
                    renderTabStrip()
                    saveTabs()
                }
            }

            // Voice, camera and protected-media requests from the page.
            override fun onPermissionRequest(request: PermissionRequest) {
                val needed = mutableListOf<String>()
                for (resource in request.resources) {
                    when (resource) {
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                            needed.add(Manifest.permission.RECORD_AUDIO)
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                            needed.add(Manifest.permission.CAMERA)
                    }
                }
                val missing = needed.filter {
                    checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) {
                    request.grant(request.resources)
                } else {
                    pendingWebPermission = request
                    requestPermissions(missing.toTypedArray(), REQUEST_WEB)
                }
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                if (pendingWebPermission == request) pendingWebPermission = null
            }

            // Location requests from the page.
            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback
            ) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback
                    requestPermissions(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        ),
                        REQUEST_GEO
                    )
                }
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message
            ): Boolean {
                // Popup of this tab: new tab, same profile, so a login popup
                // still sees this tab's session and no other tab's.
                val popup = BrowserTab(tab.profileName, sharedProfile = true)
                val popupView = ensureWebView(popup)
                popup.loaded = true
                tabs.add(popup)
                val transport = resultMsg.obj as WebView.WebViewTransport
                transport.webView = popupView
                resultMsg.sendToTarget()
                selectTab(tabs.lastIndex)
                return true
            }

            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val intent = params.createIntent()
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(intent, REQUEST_FILE)
                    true
                } catch (e: Exception) {
                    fileCallback = null
                    false
                }
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val cookies = runCatching {
                if (isolationSupported) {
                    ProfileStore.getInstance()
                        .getProfile(tab.profileName)?.cookieManager?.getCookie(url)
                } else CookieManager.getInstance().getCookie(url)
            }.getOrNull()
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            Toast.makeText(this, "Downloading $fileName…", Toast.LENGTH_SHORT).show()
            FastDownloader.download(
                this, url, fileName, cookies, userAgent,
                prefString("dl_connections", "4").toIntOrNull() ?: 4
            ) { ok, msg ->
                runOnUiThread {
                    Toast.makeText(
                        this,
                        if (ok) "Download complete: $msg"
                        else "Download paused, tap again to resume",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            if (false) runCatching {
                val request = DownloadManager.Request(Uri.parse(url)).apply {
                    setMimeType(mimeType)
                    addRequestHeader("User-Agent", userAgent)
                    // Send this tab's cookies only, never another tab's.
                    val cookies = if (isolationSupported) {
                        ProfileStore.getInstance()
                            .getProfile(tab.profileName)?.cookieManager?.getCookie(url)
                    } else {
                        CookieManager.getInstance().getCookie(url)
                    }
                    if (!cookies.isNullOrBlank()) addRequestHeader("Cookie", cookies)
                    setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                    )
                    setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS,
                        URLUtil.guessFileName(url, contentDisposition, mimeType)
                    )
                }
                (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                Toast.makeText(this, "Downloading…", Toast.LENGTH_SHORT).show()
            }
        }

        tab.webView = webView
        return webView
    }

    private fun loadInTab(tab: BrowserTab, url: String) {
        val webView = ensureWebView(tab)
        applySettings(webView)
        tab.url = url
        if (url == BrowserTab.HOME_URL) {
            tab.title = "New tab"
            webView.loadDataWithBaseURL(
                "https://home.isolated.browser/",
                homePageHtml(),
                "text/html",
                "UTF-8",
                null
            )
        } else {
            webView.loadUrl(url)
        }
        if (tab == currentTab) showCurrentUrl()
        renderTabStrip()
    }

    private fun openAddress(input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        val url = when {
            text.startsWith("http://") || text.startsWith("https://") -> text
            text.contains(".") && !text.contains(" ") -> "https://$text"
            else -> {
                val q = URLEncoder.encode(text, "UTF-8")
                when (prefString("search_engine", "Google")) {
                    "DuckDuckGo" -> "https://duckduckgo.com/?q=$q"
                    "Bing" -> "https://www.bing.com/search?q=$q"
                    else -> "https://www.google.com/search?q=$q"
                }
            }
        }
        hideKeyboard()
        currentTab?.let { loadInTab(it, url) }
    }

    private fun showCurrentUrl() {
        val tab = currentTab ?: return
        if (addressBar.hasFocus()) return
        addressBar.setText(displayUrl(tab.webView?.url ?: tab.url))
    }

    private fun displayUrl(url: String): String =
        if (url == BrowserTab.HOME_URL || url.startsWith("https://home.isolated.browser")) ""
        else url

    // ------------------------------------------------------------ persistence

    private fun saveTabs() {
        val array = JSONArray()
        for (tab in tabs) {
            if (tab.sharedProfile) continue
            array.put(
                JSONObject()
                    .put("profile", tab.profileName)
                    .put("title", tab.title)
                    .put("name", tab.name)
                    .put("url", tab.url)
            )
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_TABS, array.toString())
            .putInt(KEY_CURRENT, currentIndex)
            .apply()
    }

    private fun restoreTabs() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val raw = prefs.getString(KEY_TABS, null) ?: return
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val tab = BrowserTab(item.getString("profile"))
                tab.title = item.optString("title", "New tab")
                tab.name = item.optString("name", "")
                tab.url = item.optString("url", BrowserTab.HOME_URL)
                tabs.add(tab)
            }
            currentIndex = prefs.getInt(KEY_CURRENT, 0)
        }
        // Profiles of tabs that no longer exist are wiped, so old logins
        // never linger on the device.
        if (isolationSupported) {
            val keep = tabs.map { it.profileName }.toSet()
            runCatching {
                for (name in ProfileStore.getInstance().allProfileNames) {
                    if (name.startsWith("tab_") && name !in keep) {
                        ProfileStore.getInstance().deleteProfile(name)
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ misc

    private fun showIsolationWarning() {
        if (isFinishing || isDestroyed) return
        runCatching {
            AlertDialog.Builder(this)
            .setTitle("Tab isolation unavailable")
            .setMessage(
                "This device's Android System WebView is too old for separate " +
                    "tab profiles, so tabs would share one login session.\n\n" +
                    "To keep isolation safe, only one tab is allowed until you " +
                    "update Android System WebView (or Chrome) from the Play Store."
            )
            .setPositiveButton("OK", null)
            .show()
        }
    }

    private fun homePageHtml(): String = """
        <!doctype html><html><head><meta name="viewport"
        content="width=device-width, initial-scale=1">
        <style>
          body{background:#111317;color:#F2F4F6;font-family:sans-serif;
               margin:0;padding:48px 24px;text-align:center}
          h1{font-size:26px;margin:0 0 6px}
          p{color:#9AA3AD;font-size:14px;line-height:1.5}
          form{margin:28px auto;max-width:480px;display:flex}
          input{flex:1;padding:14px 18px;border:0;border-radius:24px 0 0 24px;
                background:#262B33;color:#F2F4F6;font-size:16px;outline:none}
          button{padding:14px 20px;border:0;border-radius:0 24px 24px 0;
                 background:#48F5E2;color:#111317;font-size:16px;font-weight:bold}
          .links{margin-top:26px}
          .links a{display:inline-block;margin:6px;padding:10px 18px;
                   background:#1B1E24;color:#F2F4F6;border-radius:18px;
                   text-decoration:none;font-size:14px}
        </style></head><body>
        <h1>TabVault</h1>
        <p>Every tab is fully separate.<br>
           Logins, cookies and data never cross between tabs.</p>
        <form action="https://www.google.com/search">
          <input name="q" placeholder="Search Google" autocomplete="off">
          <button type="submit">Go</button>
        </form>
        <div class="links">
          <a href="https://www.google.com">Google</a>
          <a href="https://accounts.google.com">Google Account</a>
          <a href="https://www.youtube.com">YouTube</a>
          <a href="https://github.com">GitHub</a>
        </div>
        <p style="margin-top:36px;font-size:12px">TabVault &bull; Developed by Riad Developer</p>
        </body></html>
    """.trimIndent()

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(addressBar.windowToken, 0)
        addressBar.clearFocus()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() &&
            grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        when (requestCode) {
            REQUEST_WEB -> {
                val request = pendingWebPermission
                pendingWebPermission = null
                if (request != null) {
                    if (granted) request.grant(request.resources) else request.deny()
                }
            }
            REQUEST_GEO -> {
                val callback = pendingGeoCallback
                val origin = pendingGeoOrigin
                pendingGeoCallback = null
                pendingGeoOrigin = null
                if (callback != null && origin != null) {
                    callback.invoke(origin, granted, false)
                }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_EXT) {
            if (resultCode == RESULT_OK) data?.data?.let { importExtension(it) }
            return
        }
        if (requestCode == REQUEST_FILE) {
            val result = if (resultCode == RESULT_OK && data != null) {
                WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            } else null
            fileCallback?.onReceiveValue(result)
            fileCallback = null
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val webView = currentTab?.webView
        if (webView != null && webView.canGoBack()) {
            webView.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onPause() {
        super.onPause()
        saveTabs()
        tabs.forEach { it.webView?.onPause() }
    }

    override fun onResume() {
        super.onResume()
        tabs.forEach { it.webView?.onResume() }
    }

    override fun onDestroy() {
        if (prefBool("clear_history_exit", false)) setPref(KEY_HISTORY, "[]")
        saveTabs()
        tabs.forEach { it.webView?.destroy() }
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "browser"
        private const val KEY_TABS = "tabs"
        private const val KEY_CURRENT = "current"
        private const val REQUEST_FILE = 1001
        private const val REQUEST_WEB = 1002
        private const val REQUEST_GEO = 1003
        private const val REQUEST_NOTIF = 1004
        private const val KEY_SCRIPTS = "scripts"
        private const val REQUEST_EXT = 1005
        private const val KEY_HISTORY = "history"
        private const val KEY_BOOKMARKS = "bookmarks"
    }
}
