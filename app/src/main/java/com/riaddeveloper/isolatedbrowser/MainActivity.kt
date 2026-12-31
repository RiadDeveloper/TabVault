package com.riaddeveloper.isolatedbrowser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Rational
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.riaddeveloper.isolatedbrowser.VaultTheme.animateEntrance
import com.riaddeveloper.isolatedbrowser.VaultTheme.attachBounce
import com.riaddeveloper.isolatedbrowser.VaultTheme.shakeError
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream

class MainActivity : Activity() {

    private lateinit var rootFrame: FrameLayout
    private lateinit var topChrome: LinearLayout
    private lateinit var bottomChrome: LinearLayout
    private lateinit var addressBarRow: LinearLayout
    private lateinit var addressPill: LinearLayout
    private lateinit var tabStrip: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var addressBar: EditText
    private lateinit var btnSiteInfo: TextView
    private lateinit var btnClearUrl: TextView
    private lateinit var btnVoice: TextView
    private lateinit var adBlockBadge: TextView
    private lateinit var btnReload: TextView
    private lateinit var btnBack: TextView
    private lateinit var btnForward: TextView
    private lateinit var btnTabs: TextView
    private lateinit var progress: ProgressBar

    private lateinit var webContainer: FrameLayout
    private lateinit var splitDivider: LinearLayout
    private lateinit var splitLabel: TextView
    private lateinit var webContainerSecondary: FrameLayout

    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView

    private lateinit var autocompletePanel: ScrollView
    private lateinit var autocompleteList: LinearLayout

    private lateinit var ttsBar: LinearLayout
    private lateinit var ttsStatus: TextView
    private lateinit var btnTtsSpeed: TextView
    private lateinit var btnExitFullscreen: TextView
    private lateinit var nightLightOverlay: View

    private val tabs = mutableListOf<BrowserTab>()
    private val recentlyClosed = mutableListOf<JSONObject>()
    private var currentIndex = -1
    private var splitTabIndex = -1
    private var isFullscreen = false
    private var appUnlocked = false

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

        VaultTheme.currentAccent = VaultTheme.Accent.fromId(prefString("accent_theme", "teal"))

        bindViews()
        setupListeners()
        applyChromeTheme()
        applyAddressBarPosition()
        applyNightLight(prefInt("night_light", 0))

        isolationSupported = runCatching {
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        }.getOrDefault(false)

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

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIF)
        }

        val appPin = prefString("app_pin", "")
        if (appPin.length == 4 && !appUnlocked) {
            VaultDialogs.showPinDialog(
                this,
                title = "TabVault Locked",
                subtitle = "Enter your 4-digit Vault PIN to unlock",
                expectedPin = appPin,
                cancelable = false
            ) { appUnlocked = true }
        } else {
            appUnlocked = true
        }
    }

    private fun bindViews() {
        rootFrame = findViewById(R.id.rootFrame)
        topChrome = findViewById(R.id.topChrome)
        bottomChrome = findViewById(R.id.bottomChrome)
        addressBarRow = findViewById(R.id.addressBarRow)
        addressPill = findViewById(R.id.addressPill)
        tabStrip = findViewById(R.id.tabStrip)
        tabScroll = findViewById(R.id.tabScroll)
        addressBar = findViewById(R.id.addressBar)
        btnSiteInfo = findViewById(R.id.btnSiteInfo)
        btnClearUrl = findViewById(R.id.btnClearUrl)
        btnVoice = findViewById(R.id.btnVoice)
        adBlockBadge = findViewById(R.id.adBlockBadge)
        btnReload = findViewById(R.id.btnReload)
        btnBack = findViewById(R.id.btnBack)
        btnForward = findViewById(R.id.btnForward)
        btnTabs = findViewById(R.id.btnTabs)
        progress = findViewById(R.id.progress)

        webContainer = findViewById(R.id.webContainer)
        splitDivider = findViewById(R.id.splitDivider)
        splitLabel = findViewById(R.id.splitLabel)
        webContainerSecondary = findViewById(R.id.webContainerSecondary)

        findBar = findViewById(R.id.findBar)
        findInput = findViewById(R.id.findInput)
        findCount = findViewById(R.id.findCount)

        autocompletePanel = findViewById(R.id.autocompletePanel)
        autocompleteList = findViewById(R.id.autocompleteList)

        ttsBar = findViewById(R.id.ttsBar)
        ttsStatus = findViewById(R.id.ttsStatus)
        btnTtsSpeed = findViewById(R.id.btnTtsSpeed)
        btnExitFullscreen = findViewById(R.id.btnExitFullscreen)
        nightLightOverlay = findViewById(R.id.nightLightOverlay)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupListeners() {
        btnBack.attachBounce()
        btnForward.attachBounce()
        findViewById<View>(R.id.btnHome).attachBounce()
        findViewById<View>(R.id.btnTabsWrap).attachBounce()
        findViewById<View>(R.id.btnScripts).attachBounce()
        findViewById<View>(R.id.btnNewTab).attachBounce()
        findViewById<View>(R.id.btnMenu).attachBounce()
        findViewById<View>(R.id.btnSettings).attachBounce()
        btnReload.attachBounce()
        btnSiteInfo.attachBounce()

        btnBack.setOnClickListener {
            currentTab?.webView?.let { if (it.canGoBack()) it.goBack() }
        }
        btnForward.setOnClickListener {
            currentTab?.webView?.let { if (it.canGoForward()) it.goForward() }
        }
        btnReload.setOnClickListener {
            val tab = currentTab ?: return@setOnClickListener
            if (tab.isLoading) {
                tab.webView?.stopLoading()
                tab.isLoading = false
                updateReloadIcon(false)
            } else {
                btnReload.animate().rotationBy(360f).setDuration(380)
                    .setInterpolator(DecelerateInterpolator()).start()
                tab.webView?.reload()
            }
        }
        findViewById<View>(R.id.btnHome).setOnClickListener {
            currentTab?.let { loadInTab(it, BrowserTab.HOME_URL) }
        }
        findViewById<View>(R.id.btnTabsWrap).setOnClickListener { showTabOverview() }
        findViewById<View>(R.id.btnNewTab).setOnClickListener { promptNewTab() }
        findViewById<View>(R.id.btnScripts).setOnClickListener { showScripts() }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showSettings() }
        findViewById<View>(R.id.btnMenu).setOnClickListener { showMenu() }
        btnSiteInfo.setOnClickListener { openSiteInfo() }
        adBlockBadge.setOnClickListener { openSiteInfo() }

        btnClearUrl.setOnClickListener {
            addressBar.setText("")
            addressBar.requestFocus()
        }

        btnVoice.setOnClickListener { startVoiceSearch() }

        addressBar.setOnEditorActionListener { _, actionId, event ->
            val go = actionId == EditorInfo.IME_ACTION_GO ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (go) {
                autocompletePanel.visibility = View.GONE
                openAddress(addressBar.text.toString())
                true
            } else false
        }

        addressBar.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                btnClearUrl.visibility = if (addressBar.text.isNotEmpty()) View.VISIBLE else View.GONE
                updateAutocomplete(addressBar.text.toString())
            } else {
                btnClearUrl.visibility = View.GONE
                autocompletePanel.visibility = View.GONE
                showCurrentUrl()
            }
        }

        addressBar.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (addressBar.hasFocus()) {
                    val q = s?.toString() ?: ""
                    btnClearUrl.visibility = if (q.isNotEmpty()) View.VISIBLE else View.GONE
                    updateAutocomplete(q)
                }
            }
        })

        // Find-in-page bar controls
        findInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString() ?: ""
                if (q.isEmpty()) {
                    currentTab?.webView?.clearMatches()
                    findCount.text = "0/0"
                } else {
                    currentTab?.webView?.findAllAsync(q)
                }
            }
        })
        findViewById<View>(R.id.btnFindPrev).setOnClickListener {
            currentTab?.webView?.findNext(false)
        }
        findViewById<View>(R.id.btnFindNext).setOnClickListener {
            currentTab?.webView?.findNext(true)
        }
        findViewById<View>(R.id.btnFindClose).setOnClickListener {
            closeFindBar()
        }

        // Split screen controls
        findViewById<View>(R.id.btnSwapSplit).setOnClickListener {
            if (splitTabIndex in tabs.indices && currentIndex in tabs.indices) {
                val tmp = currentIndex
                splitTabIndex = tmp
                selectTab(tabs.indexOf(tabs[splitTabIndex]).takeIf { it >= 0 } ?: 0)
                // Swap actual containers
                val primary = currentTab
                val secondary = tabs.getOrNull(splitTabIndex)
                if (primary != null && secondary != null) {
                    val pIdx = tabs.indexOf(primary)
                    val sIdx = tabs.indexOf(secondary)
                    splitTabIndex = pIdx
                    selectTab(sIdx)
                }
            }
        }
        findViewById<View>(R.id.btnCloseSplit).setOnClickListener { closeSplitScreen() }

        // TTS controls
        btnTtsSpeed.setOnClickListener {
            val next = when (TtsReaderManager.speechRate) {
                1.0f -> 1.25f
                1.25f -> 1.5f
                1.5f -> 2.0f
                else -> 1.0f
            }
            TtsReaderManager.setRate(next)
            btnTtsSpeed.text = "${next}x"
        }
        findViewById<View>(R.id.btnTtsStop).setOnClickListener {
            TtsReaderManager.stop()
            ttsBar.visibility = View.GONE
        }
        TtsReaderManager.setStateListener { speaking ->
            runOnUiThread {
                ttsBar.visibility = if (speaking) View.VISIBLE else View.GONE
            }
        }

        btnExitFullscreen.setOnClickListener { toggleFullscreen(false) }

        // Swipe left/right on bottom bar to switch tabs smoothly
        val swipeDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x
                if (kotlin.math.abs(dx) > dp(48) && kotlin.math.abs(vx) > 250) {
                    if (dx < 0 && currentIndex < tabs.lastIndex) selectTab(currentIndex + 1)
                    else if (dx > 0 && currentIndex > 0) selectTab(currentIndex - 1)
                    return true
                }
                return false
            }
        })
        findViewById<View>(R.id.bottomBar).setOnTouchListener { _, ev ->
            swipeDetector.onTouchEvent(ev)
            false
        }
    }

    private fun applyChromeTheme() {
        val accent = VaultTheme.accentColor()
        btnReload.setTextColor(accent)
        findViewById<TextView>(R.id.btnNewTab).setTextColor(accent)
        adBlockBadge.setTextColor(accent)
        adBlockBadge.background = VaultTheme.pillDrawable(this, VaultTheme.accentDim())
        btnTabs.background = VaultTheme.roundedBg(this, VaultTheme.SURFACE_LIGHT, 8, accent, 1)
        addressPill.background = VaultTheme.roundedBg(this, VaultTheme.SURFACE_LIGHT, 20, VaultTheme.BORDER, 1)
        window.statusBarColor = VaultTheme.SURFACE
        window.navigationBarColor = VaultTheme.SURFACE
    }

    private fun applyAddressBarPosition() {
        val bottomMode = prefBool("bottom_address_bar", false)
        (addressBarRow.parent as? ViewGroup)?.removeView(addressBarRow)
        if (bottomMode) {
            bottomChrome.addView(addressBarRow, 0)
        } else {
            topChrome.addView(addressBarRow)
        }
    }

    private fun applyNightLight(alpha: Int) {
        if (alpha <= 0) {
            nightLightOverlay.visibility = View.GONE
        } else {
            nightLightOverlay.visibility = View.VISIBLE
            val color = android.graphics.Color.argb(alpha.coerceIn(0, 150), 255, 145, 0)
            nightLightOverlay.setBackgroundColor(color)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { newTab(it) }
    }

    // ------------------------------------------------------------------ Autocomplete & Clipboard

    private fun updateAutocomplete(query: String) {
        autocompleteList.removeAllViews()
        val q = query.trim().lowercase()

        // 1. Clipboard URL detector when empty or focused
        val cbText = runCatching {
            val cb = getSystemService(ClipboardManager::class.java)
            cb.primaryClip?.getItemAt(0)?.text?.toString()?.trim()
        }.getOrNull()
        if (!cbText.isNullOrBlank() && (cbText.startsWith("http://") || cbText.startsWith("https://")) && q.isEmpty()) {
            autocompleteList.addView(makeSuggestionRow("📋", "Paste & Go", cbText, highlight = true) {
                autocompletePanel.visibility = View.GONE
                openAddress(cbText)
            })
        }

        if (q.isEmpty()) {
            // Show top bookmarks
            val bm = jsonList(KEY_BOOKMARKS)
            for (i in 0 until minOf(bm.length(), 4)) {
                val obj = bm.optJSONObject(i) ?: continue
                val u = obj.optString("url")
                val t = obj.optString("title", u)
                autocompleteList.addView(makeSuggestionRow("★", t, u) {
                    autocompletePanel.visibility = View.GONE
                    openAddress(u)
                })
            }
        } else {
            // Match open tabs
            tabs.forEachIndexed { idx, tab ->
                if (displayName(tab).lowercase().contains(q) || tab.url.lowercase().contains(q)) {
                    autocompleteList.addView(makeSuggestionRow("⇄", "Switch to: ${displayName(tab)}", tab.url, highlight = true) {
                        autocompletePanel.visibility = View.GONE
                        hideKeyboard()
                        selectTab(idx)
                    })
                }
            }
            // Match bookmarks & history
            val seen = mutableSetOf<String>()
            val combined = listOf(jsonList(KEY_BOOKMARKS) to "★", jsonList(KEY_HISTORY) to "🕒")
            for ((arr, icon) in combined) {
                for (i in 0 until arr.length()) {
                    if (seen.size >= 6) break
                    val obj = arr.optJSONObject(i) ?: continue
                    val u = obj.optString("url")
                    val t = obj.optString("title", u)
                    if (u.isNotBlank() && seen.add(u) &&
                        (u.lowercase().contains(q) || t.lowercase().contains(q))
                    ) {
                        autocompleteList.addView(makeSuggestionRow(icon, t, u) {
                            autocompletePanel.visibility = View.GONE
                            openAddress(u)
                        })
                    }
                }
            }
            // Direct search chip
            autocompleteList.addView(makeSuggestionRow("🔍", "Search \"$query\" on ${prefString("search_engine", "Google")}", "") {
                autocompletePanel.visibility = View.GONE
                openAddress(query)
            })
        }

        if (autocompleteList.childCount > 0) {
            autocompletePanel.visibility = View.VISIBLE
            autocompletePanel.alpha = 0f
            autocompletePanel.animate().alpha(1f).setDuration(140).start()
        } else {
            autocompletePanel.visibility = View.GONE
        }
    }

    private fun makeSuggestionRow(
        icon: String,
        title: String,
        subtitle: String,
        highlight: Boolean = false,
        onClick: () -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = VaultTheme.rippleRoundedBg(
                this@MainActivity,
                if (highlight) VaultTheme.accentDim() else VaultTheme.SURFACE_LIGHT,
                10
            )
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
            setOnClickListener { onClick() }
        }
        row.addView(TextView(this).apply {
            text = icon; textSize = 14f; setPadding(0, 0, dp(10), 0)
            if (highlight) setTextColor(VaultTheme.accentColor())
        })
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply {
            text = title.ifBlank { subtitle }
            textSize = 13.5f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(VaultTheme.TEXT)
        })
        if (subtitle.isNotBlank() && subtitle != title) {
            texts.addView(TextView(this).apply {
                text = subtitle
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(VaultTheme.TEXT_DIM)
            })
        }
        row.addView(texts)
        return row
    }

    // ------------------------------------------------------------------ Tabs

    private fun displayName(tab: BrowserTab): String =
        tab.name.ifBlank { tab.title.ifBlank { "New tab" } }

    private fun promptNewTab() {
        VaultTheme.showCenterDialog(
            this,
            title = "New Isolated Tab",
            subtitle = "Each tab gets its own encrypted cookie & storage profile."
        ) { container, dialog ->
            val nameInput = VaultTheme.styledInput(this, "Tab name (optional), e.g. Work Gmail")
                .apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(12) }
                }
            container.addView(nameInput)

            var selectedColor = 0
            var selectedCat = "General"
            val burnBox = CheckBox(this).apply {
                text = "🔥 Burn-after-close (ephemeral, never saved)"
                setTextColor(VaultTheme.TEXT)
                textSize = 13.5f
                setPadding(0, dp(4), 0, dp(8))
            }

            // Color Tag Picker
            container.addView(TextView(this).apply {
                text = "COLOR TAG"
                textSize = 11f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(VaultTheme.TEXT_DIM)
                setPadding(0, 0, 0, dp(6))
            })
            val colorRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }
            fun renderColors() {
                colorRow.removeAllViews()
                BrowserTab.TAG_COLORS.forEachIndexed { idx, col ->
                    val dot = TextView(this).apply {
                        text = if (idx == 0) "○" else "●"
                        textSize = 20f
                        gravity = Gravity.CENTER
                        setTextColor(if (idx == 0) VaultTheme.TEXT_DIM else col)
                        background = if (selectedColor == idx) {
                            VaultTheme.roundedBg(this@MainActivity, VaultTheme.SURFACE_ELEVATED, 999, VaultTheme.accentColor(), 2)
                        } else {
                            VaultTheme.roundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 999)
                        }
                        val sz = dp(34)
                        layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = dp(8) }
                        setOnClickListener { selectedColor = idx; renderColors() }
                    }
                    colorRow.addView(dot)
                }
            }
            renderColors()
            container.addView(colorRow)

            // Category chips
            val catScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun renderCats() {
                catRow.removeAllViews()
                for (cat in BrowserTab.CATEGORIES) {
                    catRow.addView(VaultTheme.chipButton(this, cat, selectedCat == cat) {
                        selectedCat = cat
                        renderCats()
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = dp(6) }
                    })
                }
            }
            renderCats()
            catScroll.addView(catRow)
            container.addView(catScroll)
            container.addView(burnBox)

            // Google login belongs to the browser, not to a tab: every tab
            // gets it automatically, no tick needed. Other sites stay
            // isolated unless the share tick below is used.
            container.addView(TextView(this).apply {
                text = "👤 Google accounts are saved in the browser and work in every tab"
                setTextColor(VaultTheme.TEXT_DIM)
                textSize = 13f
                setPadding(0, dp(4), 0, dp(4))
            })

            // Tick to carry this site's login into the new tab.
            val fromTab = currentTab
            val fromHost = fromTab?.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }
            val shareBox = CheckBox(this).apply {
                text = "✓ Share this site's login ($fromHost) with the new tab"
                setTextColor(VaultTheme.TEXT)
                textSize = 13.5f
                setPadding(0, dp(4), 0, dp(8))
            }
            if (fromTab != null && !fromHost.isNullOrBlank() && fromTab.url.startsWith("http")) {
                container.addView(shareBox)
            }

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(10), 0, 0)
            }
            btnRow.addView(VaultTheme.actionButton(this, "Cancel") { dialog.dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            })
            btnRow.addView(VaultTheme.actionButton(this, "Create Tab", primary = true) {
                dialog.dismiss()
                val shareSite = shareBox.isChecked && fromTab != null &&
                    fromTab.url.startsWith("http")
                newTab(
                    url = if (shareSite) shareTargetUrl(fromTab!!.url) else BrowserTab.HOME_URL,
                    name = nameInput.text.toString().trim(),
                    colorTag = selectedColor,
                    category = selectedCat,
                    burnAfterClose = burnBox.isChecked,
                    shareSiteFrom = if (shareSite) fromTab else null
                )
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(btnRow)
        }
    }

    private fun renameTab(index: Int, after: () -> Unit = {}) {
        val tab = tabs.getOrNull(index) ?: return
        VaultTheme.showCenterDialog(this, title = "Edit Tab", subtitle = "Customize name, tag & behavior") { container, dialog ->
            val input = VaultTheme.styledInput(this, "Tab name", tab.name).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }
            container.addView(input)

            var selColor = tab.colorTag
            val colorRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            fun renderColors() {
                colorRow.removeAllViews()
                BrowserTab.TAG_COLORS.forEachIndexed { idx, col ->
                    colorRow.addView(TextView(this).apply {
                        text = if (idx == 0) "○" else "●"
                        textSize = 20f
                        gravity = Gravity.CENTER
                        setTextColor(if (idx == 0) VaultTheme.TEXT_DIM else col)
                        background = if (selColor == idx) {
                            VaultTheme.roundedBg(this@MainActivity, VaultTheme.SURFACE_ELEVATED, 999, VaultTheme.accentColor(), 2)
                        } else {
                            VaultTheme.roundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 999)
                        }
                        val sz = dp(34)
                        layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = dp(8) }
                        setOnClickListener { selColor = idx; renderColors() }
                    })
                }
            }
            renderColors()
            container.addView(colorRow)

            val pinBox = CheckBox(this).apply {
                text = "📌 Pin tab to front"
                isChecked = tab.isPinned
                setTextColor(VaultTheme.TEXT)
            }
            container.addView(pinBox)

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(12), 0, 0)
            }
            row.addView(VaultTheme.actionButton(this, "Cancel") { dialog.dismiss(); after() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            })
            row.addView(VaultTheme.actionButton(this, "Save", primary = true) {
                tab.name = input.text.toString().trim()
                tab.colorTag = selColor
                tab.isPinned = pinBox.isChecked
                reorderPinnedTabs(tab)
                renderTabStrip()
                saveTabs()
                dialog.dismiss()
                after()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    private fun reorderPinnedTabs(focusTab: BrowserTab? = currentTab) {
        val pinned = tabs.filter { it.isPinned }
        val unpinned = tabs.filter { !it.isPinned }
        tabs.clear()
        tabs.addAll(pinned)
        tabs.addAll(unpinned)
        if (focusTab != null) {
            currentIndex = tabs.indexOf(focusTab).coerceAtLeast(0)
        }
    }

    private fun confirmCloseTab(index: Int) {
        val tab = tabs.getOrNull(index) ?: return
        if (tab.isPinned) {
            Toast.makeText(this, "Unpin tab first to delete it", Toast.LENGTH_SHORT).show()
            return
        }
        // Burn-after-close tabs close immediately without typing DELETE
        if (tab.isBurnAfterClose) {
            closeTab(index)
            return
        }

        VaultTheme.showCenterDialog(
            this,
            title = "Delete Isolated Tab?",
            subtitle = "\"${displayName(tab)}\" and all its cookies, logins & local data will be permanently wiped."
        ) { container, dialog ->
            val input = VaultTheme.styledInput(this, "Type DELETE to confirm").apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14) }
            }
            container.addView(input)

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(VaultTheme.actionButton(this, "Cancel") { dialog.dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            })
            val deleteBtn = VaultTheme.actionButton(this, "Delete Forever", danger = true) {
                if (input.text.toString().trim().equals("DELETE", ignoreCase = true)) {
                    dialog.dismiss()
                    val at = tabs.indexOf(tab)
                    if (at >= 0) closeTab(at)
                } else {
                    input.shakeError()
                    Toast.makeText(this, "Please type DELETE to confirm", Toast.LENGTH_SHORT).show()
                }
            }.apply {
                alpha = 0.45f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun afterTextChanged(e: Editable?) {
                    val ok = e?.toString()?.trim()?.equals("DELETE", ignoreCase = true) == true
                    deleteBtn.alpha = if (ok) 1f else 0.45f
                }
            })
            row.addView(deleteBtn)
            container.addView(row)
        }
    }

    /** Where a shared-login tab should open. A sign-in form URL would show
     *  the form again even with a good session, so open the site root. */
    private fun shareTargetUrl(url: String): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        val host = uri.host ?: return url
        return if (url.contains("/signin") || url.contains("ServiceLogin")) {
            "https://$host/"
        } else url
    }

    private fun isGoogleHost(host: String?): Boolean {
        if (host.isNullOrBlank()) return false
        val h = host.lowercase()
        return h == "google.com" || h.endsWith(".google.com") ||
            h == "youtube.com" || h.endsWith(".youtube.com")
    }

    private fun profileCookies(profileName: String): CookieManager? =
        if (isolationSupported) {
            runCatching {
                ProfileStore.getInstance().getOrCreateProfile(profileName).cookieManager
            }.getOrNull()
        } else null

    /**
     * Google login is browser-level. Pick the session up from any tab that
     * has one (the user may have logged in in a normal tab, not the vault
     * tab) and save it into the encrypted browser vault.
     */
    private fun harvestGoogleFromAllTabs() {
        if (!isolationSupported) return
        for (tab in tabs) {
            val cookies = profileCookies(tab.profileName) ?: continue
            AccountVault.harvestGoogleSession(this, cookies)
        }
        vaultCookieManager()?.let { AccountVault.harvestGoogleSession(this, it) }
    }

    /** Give the browser's Google session to every tab profile. */
    private fun syncGoogleToAllTabs() {
        if (!isolationSupported || !AccountVault.hasGoogleAccounts(this)) return
        for (tab in tabs) {
            val target = profileCookies(tab.profileName) ?: continue
            target.setAcceptCookie(true)
            AccountVault.injectGoogleSession(this, target)
        }
    }

    private fun newTab(
        url: String = BrowserTab.HOME_URL,
        name: String = "",
        colorTag: Int = 0,
        category: String = "General",
        burnAfterClose: Boolean = false,
        shareSiteFrom: BrowserTab? = null
    ) {
        if (!isolationSupported && tabs.isNotEmpty()) {
            showIsolationWarning()
            return
        }
        val tab = BrowserTab(
            profileName = "tab_" + UUID.randomUUID().toString().replace("-", ""),
            name = name,
            url = url,
            colorTag = colorTag,
            category = category,
            isBurnAfterClose = burnAfterClose
        )
        tabs.add(tab)
        if (isolationSupported) {
            // Bind the WebView to its profile first: cookies set on a
            // profile before any WebView uses it can be dropped when the
            // profile really starts, which is why shared logins vanished.
            ensureWebView(tab)
            // Google accounts live in the browser: refresh the vault from
            // any logged-in tab, then hand the session to the new tab.
            // Always, no tick. Other sites stay isolated.
            harvestGoogleFromAllTabs()
            val target = profileCookies(tab.profileName)
            if (target != null) {
                target.setAcceptCookie(true)
                AccountVault.injectGoogleSession(this, target)
                if (shareSiteFrom != null) {
                    val from = profileCookies(shareSiteFrom.profileName)
                    val copied = if (from != null) {
                        CookieShare.copySiteLogin(from, target, shareSiteFrom.url)
                    } else 0
                    if (copied == 0 && !isGoogleHost(
                            runCatching { Uri.parse(shareSiteFrom.url).host }.getOrNull()
                        )
                    ) {
                        Toast.makeText(
                            this,
                            "No login found on that site in the other tab yet",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        selectTab(tabs.lastIndex)
        saveTabs()
    }

    private fun selectTab(index: Int) {
        if (index !in tabs.indices) return
        val tab = tabs[index]

        val appPin = prefString("app_pin", "")
        if (tab.isLocked && appPin.length == 4) {
            VaultDialogs.showPinDialog(
                this,
                title = "Locked Tab",
                subtitle = "Enter PIN to view \"${displayName(tab)}\"",
                expectedPin = appPin
            ) {
                tab.isLocked = false
                selectTab(index)
            }
            return
        }

        currentIndex = index
        tab.isSuspended = false
        tab.lastActiveAt = System.currentTimeMillis()
        val webView = ensureWebView(tab)

        webContainer.removeAllViews()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.alpha = 0f
        webContainer.addView(
            webView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        webView.animate().alpha(1f).setDuration(150).start()

        if (!tab.loaded) {
            tab.loaded = true
            loadInTab(tab, tab.url)
        }
        showCurrentUrl()
        updateNavButtons()
        updateReloadIcon(tab.isLoading)
        updateAdBlockBadge(tab)
        renderTabStrip()
        saveTabs()
    }

    private fun closeTab(index: Int) {
        if (index !in tabs.indices) return
        val tab = tabs.removeAt(index)

        if (!tab.isBurnAfterClose && tab.url != BrowserTab.HOME_URL) {
            recentlyClosed.add(
                0,
                JSONObject()
                    .put("title", displayName(tab))
                    .put("url", tab.url)
                    .put("time", System.currentTimeMillis())
            )
            if (recentlyClosed.size > 20) recentlyClosed.removeAt(recentlyClosed.lastIndex)
        }

        if (splitTabIndex == index) closeSplitScreen()
        else if (splitTabIndex > index) splitTabIndex--

        tab.webView?.let { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.destroy()
        }
        tab.webView = null
        DevToolsManager.clearTab(tab.profileName)

        if (isolationSupported && !tab.isVaultTab &&
            tabs.none { it.profileName == tab.profileName }
        ) {
            runCatching { ProfileStore.getInstance().deleteProfile(tab.profileName) }
        }

        if (tabs.isEmpty()) {
            currentIndex = -1
            newTab()
            return
        }
        selectTab(currentIndex.coerceIn(0, tabs.lastIndex))
    }

    private fun suspendTab(index: Int) {
        val tab = tabs.getOrNull(index) ?: return
        if (index == currentIndex || index == splitTabIndex) return
        tab.webView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        }
        tab.webView = null
        tab.loaded = false
        tab.isSuspended = true
        renderTabStrip()
    }

    private fun renderTabStrip() {
        tabStrip.removeAllViews()
        btnTabs.text = tabs.size.toString()
        btnTabs.animate().scaleX(1.16f).scaleY(1.16f).setDuration(90).withEndAction {
            btnTabs.animate().scaleX(1f).scaleY(1f).setDuration(140)
                .setInterpolator(OvershootInterpolator()).start()
        }.start()

        tabs.forEachIndexed { index, tab ->
            val isActive = index == currentIndex
            val tagCol = BrowserTab.TAG_COLORS.getOrElse(tab.colorTag) { 0 }
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(6), dp(6), dp(6))
                background = if (isActive) {
                    VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_ELEVATED, 12, VaultTheme.accentColor(), 1)
                } else {
                    VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
                attachBounce(0.96f)
                setOnClickListener { selectTab(index) }
                setOnLongClickListener { renameTab(index); true }
            }

            if (tagCol != 0) {
                chip.addView(View(this).apply {
                    background = VaultTheme.pillDrawable(this@MainActivity, tagCol)
                    val sz = dp(7)
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = dp(6) }
                })
            }

            val prefix = buildString {
                if (tab.isPinned) append("📌 ")
                if (tab.isBurnAfterClose) append("🔥 ")
                if (tab.isLocked) append("🔒 ")
                if (tab.isSuspended) append("💤 ")
            }

            chip.addView(TextView(this).apply {
                text = prefix + displayName(tab)
                maxLines = 1
                maxWidth = dp(130)
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (isActive) VaultTheme.TEXT else VaultTheme.TEXT_DIM)
                textSize = 12.5f
                if (isActive) setTypeface(typeface, Typeface.BOLD)
            })

            if (!tab.isPinned) {
                chip.addView(TextView(this).apply {
                    text = "×"
                    textSize = 16f
                    setTextColor(VaultTheme.TEXT_DIM)
                    setPadding(dp(8), 0, dp(3), 0)
                    setOnClickListener { confirmCloseTab(index) }
                })
            }

            chip.alpha = 0f
            tabStrip.addView(chip)
            chip.animate().alpha(1f).setDuration(150).start()
        }
    }

    // ------------------------------------------------------------------ Tab Overview (Search + Filters + Actions)

    private fun showTabOverview() {
        val root = findViewById<FrameLayout>(android.R.id.content)
        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(VaultTheme.BG)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isClickable = true
        }
        fun close() {
            overlay.animate().alpha(0f).translationY(dp(20).toFloat()).setDuration(160)
                .withEndAction { root.removeView(overlay) }.start()
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Vault Tabs (${tabs.size})"
            textSize = 21f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(VaultTheme.TEXT)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(VaultTheme.chipButton(this, "+ New", selected = true) {
            close(); promptNewTab()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
        })
        header.addView(VaultTheme.chipButton(this, "Done") { close() })
        overlay.addView(header)

        overlay.addView(TextView(this).apply {
            text = "Every tab is sandboxed. Long-press or tap actions to pin, lock, duplicate, or hibernate."
            textSize = 12.5f
            setTextColor(VaultTheme.TEXT_DIM)
            setPadding(0, dp(6), 0, dp(10))
        })

        val searchInput = VaultTheme.styledInput(this, "🔍 Filter tabs by name, URL, or category...").apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        overlay.addView(searchInput)

        var filterCat = "All"
        val filterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        filterScroll.addView(filterRow)
        overlay.addView(filterScroll)

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun renderCards() {
            filterRow.removeAllViews()
            listOf("All", "Pinned", *BrowserTab.CATEGORIES).forEach { cat ->
                filterRow.addView(VaultTheme.chipButton(this, cat, filterCat == cat) {
                    filterCat = cat
                    renderCards()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(6) }
                })
            }

            list.removeAllViews()
            val q = searchInput.text.toString().trim().lowercase()
            tabs.forEachIndexed { index, tab ->
                val matchesQuery = q.isEmpty() ||
                    displayName(tab).lowercase().contains(q) ||
                    tab.url.lowercase().contains(q) ||
                    tab.category.lowercase().contains(q)
                val matchesCat = when (filterCat) {
                    "All" -> true
                    "Pinned" -> tab.isPinned
                    else -> tab.category == filterCat
                }
                if (!matchesQuery || !matchesCat) return@forEachIndexed

                val isActive = index == currentIndex
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = if (isActive) {
                        VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_ELEVATED, 16, VaultTheme.accentColor(), 1)
                    } else {
                        VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE, 16, VaultTheme.BORDER, 1)
                    }
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(10) }
                    attachBounce(0.98f)
                    setOnClickListener { close(); selectTab(index) }
                }

                val titleRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val tagCol = BrowserTab.TAG_COLORS.getOrElse(tab.colorTag) { 0 }
                if (tagCol != 0) {
                    titleRow.addView(View(this).apply {
                        background = VaultTheme.pillDrawable(this@MainActivity, tagCol)
                        val sz = dp(9)
                        layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = dp(8) }
                    })
                }
                titleRow.addView(TextView(this).apply {
                    text = displayName(tab) +
                        (if (isActive) " • ACTIVE" else "") +
                        (if (tab.isSuspended) " • SLEEPING" else "")
                    textSize = 15.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(if (isActive) VaultTheme.accentColor() else VaultTheme.TEXT)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                titleRow.addView(TextView(this).apply {
                    text = tab.category
                    textSize = 11f
                    setTextColor(VaultTheme.TEXT_DIM)
                    background = VaultTheme.pillDrawable(this@MainActivity, VaultTheme.SURFACE_LIGHT)
                    setPadding(dp(8), dp(2), dp(8), dp(2))
                })
                card.addView(titleRow)

                card.addView(TextView(this).apply {
                    text = displayUrl(tab.url).ifBlank { "TabVault Home" }
                    textSize = 12f
                    setTextColor(VaultTheme.TEXT_DIM)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dp(4), 0, dp(8))
                })

                val actions = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
                val actRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

                fun miniBtn(label: String, color: Int = VaultTheme.TEXT, onTap: () -> Unit) {
                    actRow.addView(TextView(this).apply {
                        text = label
                        textSize = 12f
                        setTextColor(color)
                        background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 8)
                        setPadding(dp(10), dp(5), dp(10), dp(5))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = dp(6) }
                        setOnClickListener { onTap() }
                    })
                }

                miniBtn("Edit", VaultTheme.accentColor()) { close(); renameTab(index) { showTabOverview() } }
                miniBtn(if (tab.isPinned) "Unpin" else "Pin") {
                    tab.isPinned = !tab.isPinned
                    reorderPinnedTabs()
                    renderCards()
                    renderTabStrip()
                    saveTabs()
                }
                miniBtn("Duplicate") {
                    close()
                    newTab(url = tab.url, name = "${displayName(tab)} (Copy)", colorTag = tab.colorTag, category = tab.category)
                }
                if (!isActive) {
                    miniBtn(if (tab.isSuspended) "Wake" else "Sleep") {
                        if (tab.isSuspended) { close(); selectTab(index) }
                        else { suspendTab(index); renderCards() }
                    }
                    miniBtn("Split") {
                        close()
                        openSplitScreen(index)
                    }
                }
                if (prefString("app_pin", "").length == 4) {
                    miniBtn(if (tab.isLocked) "Unlock" else "Lock") {
                        tab.isLocked = !tab.isLocked
                        renderCards()
                        renderTabStrip()
                    }
                }
                if (!tab.isPinned) {
                    miniBtn("Delete", VaultTheme.DANGER) { close(); confirmCloseTab(index) }
                }

                actions.addView(actRow)
                card.addView(actions)
                card.animateEntrance(delayMs = (index * 25L).coerceAtMost(200L), slideDp = 12)
                list.addView(card)
            }
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { renderCards() }
        })

        renderCards()
        overlay.addView(ScrollView(this).apply {
            addView(list)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        })
        overlay.alpha = 0f
        overlay.translationY = dp(24).toFloat()
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
    }

    // ------------------------------------------------------------------ Split Screen
    private fun openSplitScreen(secondaryIndex: Int) {
        if (secondaryIndex !in tabs.indices || secondaryIndex == currentIndex) return
        val secTab = tabs[secondaryIndex]
        splitTabIndex = secondaryIndex
        val secView = ensureWebView(secTab)
        webContainerSecondary.removeAllViews()
        (secView.parent as? ViewGroup)?.removeView(secView)
        webContainerSecondary.addView(
            secView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        if (!secTab.loaded) {
            secTab.loaded = true
            loadInTab(secTab, secTab.url)
        }
        splitLabel.text = "Split: ${displayName(secTab)} (${secTab.profileName.take(10)})"
        splitDivider.visibility = View.VISIBLE
        webContainerSecondary.visibility = View.VISIBLE
    }

    private fun closeSplitScreen() {
        splitTabIndex = -1
        webContainerSecondary.removeAllViews()
        splitDivider.visibility = View.GONE
        webContainerSecondary.visibility = View.GONE
    }

    // ------------------------------------------------------------------ Main Menu & Tools

    private fun showMenu() {
        val tab = currentTab ?: return
        VaultTheme.showBottomSheet(
            this,
            title = displayName(tab),
            subtitle = displayUrl(tab.url).ifBlank { "TabVault Isolated Sandbox" }
        ) { container, dialog ->
            // Quick Icon Row
            val quickRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14) }
            }
            fun quickBtn(icon: String, label: String, onClick: () -> Unit) {
                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = dp(6)
                    }
                    attachBounce()
                    setOnClickListener { dialog.dismiss(); onClick() }
                }
                box.addView(TextView(this).apply { text = icon; textSize = 18f; gravity = Gravity.CENTER })
                box.addView(TextView(this).apply {
                    text = label; textSize = 11f; setTextColor(VaultTheme.TEXT_DIM); gravity = Gravity.CENTER
                })
                quickRow.addView(box)
            }

            quickBtn("★", "Bookmark") { addBookmark(tab) }
            quickBtn("🔍", "Find") { openFindBar() }
            quickBtn("📖", "Reader") { showReaderModeSheet() }
            quickBtn("🔊", "Read") { readAloud(tab) }
            quickBtn("📱", "QR") { VaultDialogs.showQrCodeDialog(this, displayName(tab), tab.url) }
            container.addView(quickRow)

            fun menuRow(icon: String, label: String, badge: String = "", danger: Boolean = false, onClick: () -> Unit) {
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(7) }
                    attachBounce()
                    setOnClickListener { dialog.dismiss(); onClick() }
                }
                r.addView(TextView(this).apply { text = icon; textSize = 16f; setPadding(0, 0, dp(12), 0) })
                r.addView(TextView(this).apply {
                    text = label; textSize = 14.5f
                    setTextColor(if (danger) VaultTheme.DANGER else VaultTheme.TEXT)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                if (badge.isNotEmpty()) {
                    r.addView(TextView(this).apply {
                        text = badge; textSize = 12f; setTextColor(VaultTheme.accentColor())
                    })
                }
                container.addView(r)
            }

            menuRow("🧩", "Extensions", loadExtensions().length().let { if (it > 0) "$it" else "" }) {
                showExtensions()
            }
            menuRow("📑", "Bookmarks", "${jsonList(KEY_BOOKMARKS).length()}") { showBookmarksManager() }
            menuRow(
                "👤", "Google Accounts",
                AccountVault.googleEmails(this).size.let { if (it > 0) "$it saved" else "" }
            ) { showGoogleAccounts() }
            menuRow(
                "🔑", "Passwords",
                AccountVault.passwords(this).size.let { if (it > 0) "$it saved" else "" }
            ) { showPasswords() }
            menuRow("🕒", "History", "${jsonList(KEY_HISTORY).length()}") { showHistoryManager() }
            menuRow("⬇", "Downloads", "${FastDownloader.items.size}") { VaultDialogs.showDownloadManagerSheet(this) }
            menuRow("🌐", "Translate Page") {
                VaultDialogs.showTranslateDialog(this) { lang ->
                    loadInTab(tab, "https://translate.google.com/translate?sl=auto&tl=$lang&u=" + URLEncoder.encode(tab.url, "UTF-8"))
                }
            }
            menuRow("💻", "Desktop Site", if (prefBool("desktop", false)) "ON" else "OFF") {
                setPref("desktop", !prefBool("desktop", false))
                tab.webView?.let { applySettings(it); it.reload() }
            }
            menuRow("⚡", "100 Power Tools", "New") { showPowerTools100() }
            menuRow("🛠", "Power Tools & Utilities", "Split, PDF, Night Light...") { showPowerToolsSheet(tab) }
            menuRow("🧪", "DevTools (Console & Network)", "Inspect") { VaultDialogs.showDevToolsSheet(this, tab) }
            menuRow("📤", "Share & Copy Link") { sharePage(tab) }
            menuRow("⤢", "Immersive Fullscreen") { toggleFullscreen(true) }
            menuRow("⚙", "Settings") { showSettings() }
            menuRow("🧹", "Clear This Tab's Data", danger = true) { clearTabData(tab) }
        }
    }

    // -------------------------------------------------- Google accounts & passwords

    /** Vault screens ask for the Vault PIN first when one is set. */
    private fun withVaultUnlocked(action: () -> Unit) {
        val pin = prefString("app_pin", "")
        if (pin.length == 4 && !appUnlocked) {
            VaultDialogs.showPinDialog(
                this, "Unlock Vault", "Enter your Vault PIN", expectedPin = pin
            ) {
                appUnlocked = true
                action()
            }
        } else action()
    }

    private fun vaultCookieManager(): CookieManager? =
        if (isolationSupported) {
            runCatching {
                ProfileStore.getInstance()
                    .getOrCreateProfile(AccountVault.GOOGLE_VAULT_PROFILE).cookieManager
            }.getOrNull()
        } else null

    private fun openGoogleVaultTab() {
        val existing = tabs.indexOfFirst { it.isVaultTab }
        if (existing >= 0) {
            selectTab(existing)
            return
        }
        val tab = BrowserTab(
            profileName = AccountVault.GOOGLE_VAULT_PROFILE,
            name = "Google Accounts",
            url = "https://accounts.google.com/",
            isVaultTab = true
        )
        tabs.add(tab)
        selectTab(tabs.lastIndex)
        Toast.makeText(
            this,
            "Log in with every Google account here. They stay saved in the browser.",
            Toast.LENGTH_LONG
        ).show()
    }

    /** Read the Google session out of any tab into the encrypted vault. */
    private fun harvestGoogleAccounts(silent: Boolean = false) {
        harvestGoogleFromAllTabs()
        syncGoogleToAllTabs()
        val saved = if (AccountVault.hasGoogleAccounts(this)) 1 else 0
        // Pick up the account emails shown on the Google page, for the list.
        tabs.firstOrNull { it.isVaultTab }?.webView?.evaluateJavascript(
            "document.body ? document.body.innerText : ''"
        ) { raw ->
            val text = runCatching { org.json.JSONTokener(raw).nextValue() as? String }
                .getOrNull() ?: ""
            val emails = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
                .findAll(text).map { it.value }.distinct().toList()
            if (emails.isNotEmpty()) AccountVault.saveGoogleEmails(this, emails)
        }
        if (!silent) {
            Toast.makeText(
                this,
                if (saved > 0) "Google accounts saved in the encrypted vault"
                else "No Google login found yet. Log in first, then save.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun showGoogleAccounts() {
        withVaultUnlocked {
            VaultTheme.showBottomSheet(
                this,
                title = "Google Accounts",
                subtitle = "Google login lives in the browser and works in every tab. Encrypted on this phone."
            ) { container, dialog ->
                harvestGoogleFromAllTabs()
                val emails = AccountVault.googleEmails(this)
                val has = AccountVault.hasGoogleAccounts(this)
                container.addView(TextView(this).apply {
                    text = when {
                        emails.isNotEmpty() -> emails.joinToString("\n") { "👤  $it" }
                        has -> "👤  Google account saved"
                        else -> "No Google account saved yet.\n" +
                            "Log in to Google once, in any tab or in the vault tab " +
                            "(use \"Use another account\" for more). After that every " +
                            "tab opens Google already logged in."
                    }
                    setTextColor(VaultTheme.TEXT)
                    textSize = 14f
                    setPadding(0, 0, 0, dp(12))
                })

                container.addView(TextView(this).apply {
                    text = "✓ Every tab gets these Google accounts automatically. " +
                        "Other websites stay isolated per tab."
                    setTextColor(VaultTheme.TEXT_DIM)
                    textSize = 13f
                    setPadding(0, 0, 0, dp(4))
                })

                fun row(label: String, primary: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
                    container.addView(
                        VaultTheme.actionButton(this, label, primary = primary, danger = danger) {
                            dialog.dismiss(); onClick()
                        }.apply {
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = dp(8) }
                        }
                    )
                }

                row("Add / manage Google accounts", primary = true) { openGoogleVaultTab() }
                row("Save accounts from my tabs") { harvestGoogleAccounts() }
                if (has) {
                    row("Sync Google accounts to all tabs now") {
                        harvestGoogleFromAllTabs()
                        syncGoogleToAllTabs()
                        currentTab?.webView?.reload()
                        Toast.makeText(
                            this,
                            "Google accounts synced to every tab",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    row("Remove saved Google accounts", danger = true) {
                        AccountVault.clearGoogleAccounts(this)
                        vaultCookieManager()?.removeAllCookies(null)
                        Toast.makeText(this, "Saved Google accounts removed", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun showPasswords() {
        withVaultUnlocked {
            VaultTheme.showBottomSheet(
                this,
                title = "Passwords",
                subtitle = "Saved encrypted on this phone, filled for you on login pages."
            ) { container, dialog ->
                val saveBox = CheckBox(this).apply {
                    text = "Offer to save passwords"
                    setTextColor(VaultTheme.TEXT)
                    textSize = 13.5f
                    isChecked = prefBool("save_passwords", true)
                    setOnCheckedChangeListener { _, c -> setPref("save_passwords", c) }
                }
                val fillBox = CheckBox(this).apply {
                    text = "Autofill saved passwords"
                    setTextColor(VaultTheme.TEXT)
                    textSize = 13.5f
                    isChecked = prefBool("autofill_passwords", true)
                    setOnCheckedChangeListener { _, c -> setPref("autofill_passwords", c) }
                }
                container.addView(saveBox)
                container.addView(fillBox)

                val entries = AccountVault.passwords(this)
                if (entries.isEmpty()) {
                    container.addView(TextView(this).apply {
                        text = "No password saved yet. Log in on a website and TabVault will ask to save it."
                        setTextColor(VaultTheme.TEXT_DIM)
                        textSize = 13.5f
                        setPadding(0, dp(10), 0, dp(4))
                    })
                }
                for (entry in entries) {
                    val r = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = VaultTheme.rippleRoundedBg(
                            this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1
                        )
                        setPadding(dp(14), dp(10), dp(14), dp(10))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(8) }
                        setOnClickListener { dialog.dismiss(); showPasswordEntry(entry) }
                    }
                    r.addView(TextView(this).apply {
                        text = "🔑  ${entry.host}"
                        setTextColor(VaultTheme.TEXT)
                        textSize = 14.5f
                    })
                    r.addView(TextView(this).apply {
                        text = entry.username.ifBlank { "(no username)" }
                        setTextColor(VaultTheme.TEXT_DIM)
                        textSize = 12.5f
                    })
                    container.addView(r)
                }

                container.addView(
                    VaultTheme.actionButton(this, "Add password manually", primary = true) {
                        dialog.dismiss(); addPasswordManually()
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(12) }
                    }
                )
            }
        }
    }

    private fun showPasswordEntry(entry: AccountVault.PasswordEntry) {
        VaultTheme.showCenterDialog(
            this, title = entry.host, subtitle = entry.username.ifBlank { "Saved password" }
        ) { container, dialog ->
            container.addView(TextView(this).apply {
                text = entry.password
                setTextColor(VaultTheme.TEXT)
                textSize = 16f
                typeface = Typeface.MONOSPACE
                setPadding(0, 0, 0, dp(12))
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(VaultTheme.actionButton(this, "Copy") {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("password", entry.password))
                Toast.makeText(this, "Password copied", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(8) }
            })
            row.addView(VaultTheme.actionButton(this, "Delete", danger = true) {
                AccountVault.deletePassword(this, entry.host, entry.username)
                Toast.makeText(this, "Password deleted", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    private fun addPasswordManually() {
        VaultTheme.showCenterDialog(
            this, title = "Add Password", subtitle = "Stored encrypted in the vault"
        ) { container, dialog ->
            val site = VaultTheme.styledInput(this, "Website, e.g. facebook.com").apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val user = VaultTheme.styledInput(this, "Username or email").apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            val pass = VaultTheme.styledInput(this, "Password")
            container.addView(site); container.addView(user); container.addView(pass)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(12), 0, 0)
            }
            row.addView(VaultTheme.actionButton(this, "Cancel") { dialog.dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(8) }
            })
            row.addView(VaultTheme.actionButton(this, "Save", primary = true) {
                val host = site.text.toString().trim()
                    .removePrefix("https://").removePrefix("http://")
                    .substringBefore('/').removePrefix("www.")
                if (host.isBlank() || pass.text.isEmpty()) {
                    Toast.makeText(this, "Website and password are needed", Toast.LENGTH_SHORT).show()
                } else {
                    AccountVault.savePassword(
                        this,
                        AccountVault.PasswordEntry(host, user.text.toString().trim(), pass.text.toString())
                    )
                    Toast.makeText(this, "Password saved", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    /** Called from the page when a login form is submitted. */
    inner class PasswordBridge {
        @JavascriptInterface
        fun onLogin(host: String, username: String, password: String) {
            if (host.isBlank() || password.isBlank()) return
            runOnUiThread { offerSavePassword(host, username, password) }
        }
    }

    private fun offerSavePassword(host: String, username: String, password: String) {
        if (!prefBool("save_passwords", true)) return
        if (AccountVault.isNeverSaveSite(this, host)) return
        val existing = AccountVault.passwordFor(this, host)
        if (existing != null && existing.username == username && existing.password == password) return
        VaultTheme.showCenterDialog(
            this,
            title = "Save password?",
            subtitle = "$host" + if (username.isNotBlank()) "\n$username" else ""
        ) { container, dialog ->
            container.addView(TextView(this).apply {
                text = "TabVault will keep it encrypted on this phone and fill it next time."
                setTextColor(VaultTheme.TEXT_DIM)
                textSize = 13.5f
                setPadding(0, 0, 0, dp(12))
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(VaultTheme.actionButton(this, "Never") {
                AccountVault.addNeverSaveSite(this, host)
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(6) }
            })
            row.addView(VaultTheme.actionButton(this, "Not now") { dialog.dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(6) }
            })
            row.addView(VaultTheme.actionButton(this, "Save", primary = true) {
                AccountVault.savePassword(
                    this, AccountVault.PasswordEntry(host, username, password)
                )
                Toast.makeText(this, "Password saved", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    /**
     * Watch login forms: report submits to the vault, and fill a saved
     * password when this site has one.
     */
    private fun injectPasswordScript(view: WebView, url: String) {
        if (!url.startsWith("http")) return
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return
        val saved = if (prefBool("autofill_passwords", true)) {
            AccountVault.passwordFor(this, host.removePrefix("www."))
                ?: AccountVault.passwordFor(this, host)
        } else null
        val fillUser = JSONObject.quote(saved?.username ?: "")
        val fillPass = JSONObject.quote(saved?.password ?: "")
        val js = """
            (function(){
              if (window.__tabVaultPw) return; window.__tabVaultPw = true;
              function userField(pw){
                var form = pw.form || document;
                var inputs = form.querySelectorAll('input');
                var found = null;
                for (var i=0;i<inputs.length;i++){
                  if (inputs[i] === pw) break;
                  var t = (inputs[i].type || '').toLowerCase();
                  if (t==='text'||t==='email'||t==='tel'||t==='') found = inputs[i];
                }
                return found;
              }
              function report(pw){
                try {
                  var u = userField(pw);
                  if (pw.value) TabVaultPasswords.onLogin(location.hostname, u ? u.value : '', pw.value);
                } catch(e){}
              }
              function hook(){
                var pws = document.querySelectorAll('input[type=password]');
                for (var i=0;i<pws.length;i++){
                  (function(pw){
                    if (pw.__tvHooked) return; pw.__tvHooked = true;
                    var form = pw.form;
                    if (form) form.addEventListener('submit', function(){ report(pw); }, true);
                    document.addEventListener('click', function(e){
                      var el = e.target;
                      if (el && (el.type==='submit' || (el.tagName==='BUTTON'))) report(pw);
                    }, true);
                    var savedUser = $fillUser, savedPass = $fillPass;
                    if (savedPass && !pw.value) {
                      var u = userField(pw);
                      if (u && savedUser && !u.value) {
                        u.value = savedUser;
                        u.dispatchEvent(new Event('input', {bubbles:true}));
                      }
                      pw.value = savedPass;
                      pw.dispatchEvent(new Event('input', {bubbles:true}));
                      pw.dispatchEvent(new Event('change', {bubbles:true}));
                    }
                  })(pws[i]);
                }
              }
              hook();
              new MutationObserver(hook).observe(document.documentElement, {childList:true, subtree:true});
            })();
        """.trimIndent()
        view.evaluateJavascript(js, null)
    }

    // -------------------------------------------------- 100 Power Tools (1.0.6)

    private fun showPowerTools100() {
        VaultTheme.showBottomSheet(
            this,
            title = "⚡ 100 Power Tools",
            subtitle = "Page, media, text, math and browser tools. All run on your phone."
        ) { container, dialog ->
            val search = VaultTheme.styledInput(this, "Search tools...")
            container.addView(search)
            val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            container.addView(listBox)

            fun render(query: String) {
                listBox.removeAllViews()
                var lastCategory = ""
                for (tool in PowerTools.all) {
                    if (query.isNotBlank() &&
                        !tool.title.contains(query, true) &&
                        !tool.category.contains(query, true)
                    ) continue
                    if (tool.category != lastCategory) {
                        lastCategory = tool.category
                        listBox.addView(TextView(this).apply {
                            text = lastCategory.uppercase()
                            textSize = 11f
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(VaultTheme.accentColor())
                            setPadding(0, dp(14), 0, dp(6))
                        })
                    }
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = VaultTheme.rippleRoundedBg(
                            this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1
                        )
                        setPadding(dp(14), dp(9), dp(14), dp(9))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(6) }
                        setOnClickListener {
                            dialog.dismiss()
                            runPowerTool(tool)
                        }
                    }
                    row.addView(TextView(this).apply {
                        text = tool.title
                        textSize = 14.5f
                        setTextColor(VaultTheme.TEXT)
                    })
                    row.addView(TextView(this).apply {
                        text = tool.sub
                        textSize = 12f
                        setTextColor(VaultTheme.TEXT_DIM)
                    })
                    listBox.addView(row)
                }
                if (listBox.childCount == 0) {
                    listBox.addView(TextView(this).apply {
                        text = "No tool matches \"$query\""
                        setTextColor(VaultTheme.TEXT_DIM)
                        setPadding(0, dp(16), 0, dp(16))
                    })
                }
            }
            render("")
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun afterTextChanged(e: Editable?) {
                    render(e?.toString()?.trim() ?: "")
                }
            })
        }
    }

    private fun showToolResult(title: String, result: String) {
        VaultTheme.showCenterDialog(this, title = title, subtitle = "") { container, dialog ->
            container.addView(TextView(this).apply {
                text = result.ifBlank { "(empty)" }
                setTextColor(VaultTheme.TEXT)
                textSize = 13.5f
                setTextIsSelectable(true)
                setPadding(0, 0, 0, dp(12))
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(VaultTheme.actionButton(this, "Copy") {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(title, result))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(8) }
            })
            row.addView(VaultTheme.actionButton(this, "Close", primary = true) {
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    private fun runPowerTool(tool: PowerTool) {
        val tab = currentTab
        // Page and media JavaScript tools.
        PowerTools.jsActions[tool.id]?.let { js ->
            tab?.webView?.evaluateJavascript("(function(){try{$js}catch(e){}})();", null)
            Toast.makeText(this, tool.title + " applied", Toast.LENGTH_SHORT).show()
            return
        }
        PowerTools.jsResults[tool.id]?.let { js ->
            val webView = tab?.webView
            if (webView == null) {
                Toast.makeText(this, "Open a page first", Toast.LENGTH_SHORT).show()
                return
            }
            webView.evaluateJavascript(js) { raw ->
                val text = runCatching {
                    org.json.JSONTokener(raw).nextValue() as? String
                }.getOrNull() ?: raw ?: ""
                showToolResult(tool.title, text)
            }
            return
        }
        // Text tools: input dialog, transform, result.
        if (tool.category == "Text & Code") {
            if (tool.id == "uuid" || tool.id == "password-gen") {
                showToolResult(tool.title, PowerTools.transformText(tool.id, "") ?: "")
                return
            }
            VaultTheme.showCenterDialog(this, title = tool.title, subtitle = tool.sub) { container, dialog ->
                val input = VaultTheme.styledInput(
                    this,
                    if (tool.id == "lorem") "How many sentences? (e.g. 3)" else "Type or paste text",
                    singleLine = false
                ).apply { minLines = 4; gravity = Gravity.TOP or Gravity.START }
                container.addView(input)
                container.addView(VaultTheme.actionButton(this, "Run", primary = true) {
                    val text = input.text.toString()
                    dialog.dismiss()
                    if (tool.id == "qr-text") {
                        VaultDialogs.showQrCodeDialog(this, "QR Code", text)
                    } else {
                        val result = PowerTools.transformText(tool.id, text)
                        if (result == null) {
                            Toast.makeText(this, "That input does not fit this tool", Toast.LENGTH_LONG).show()
                        } else showToolResult(tool.title, result)
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(10) }
                })
            }
            return
        }
        // Math and time tools.
        if (tool.category == "Math & Time") {
            when (tool.id) {
                "dice", "coin" -> {
                    showToolResult(tool.title, PowerTools.computeMath(tool.id, "") ?: "")
                    return
                }
                "stopwatch" -> { showStopwatch(); return }
                "countdown" -> { showCountdown(); return }
            }
            VaultTheme.showCenterDialog(
                this, title = tool.title, subtitle = PowerTools.mathHint(tool.id)
            ) { container, dialog ->
                val input = VaultTheme.styledInput(this, PowerTools.mathHint(tool.id))
                container.addView(input)
                container.addView(VaultTheme.actionButton(this, "Calculate", primary = true) {
                    val result = PowerTools.computeMath(tool.id, input.text.toString())
                    dialog.dismiss()
                    if (result == null) {
                        Toast.makeText(
                            this, "Check the format: " + PowerTools.mathHint(tool.id),
                            Toast.LENGTH_LONG
                        ).show()
                    } else showToolResult(tool.title, result)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(10) }
                })
            }
            return
        }
        // Browser tools.
        runBrowserTool(tool, tab)
    }

    private fun showStopwatch() {
        VaultTheme.showCenterDialog(this, title = "Stopwatch", subtitle = "") { container, dialog ->
            val display = TextView(this).apply {
                text = "00:00.0"
                textSize = 34f
                gravity = Gravity.CENTER
                setTextColor(VaultTheme.TEXT)
                setPadding(0, dp(8), 0, dp(12))
            }
            container.addView(display)
            var startAt = 0L
            var running = false
            val handler = android.os.Handler(mainLooper)
            val tick = object : Runnable {
                override fun run() {
                    if (!running) return
                    val ms = System.currentTimeMillis() - startAt
                    display.text = String.format(
                        Locale.US, "%02d:%02d.%d",
                        ms / 60000, (ms / 1000) % 60, (ms / 100) % 10
                    )
                    handler.postDelayed(this, 100)
                }
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(VaultTheme.actionButton(this, "Start / Stop", primary = true) {
                running = !running
                if (running) {
                    startAt = System.currentTimeMillis()
                    handler.post(tick)
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(8) }
            })
            row.addView(VaultTheme.actionButton(this, "Close") {
                running = false
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    private fun showCountdown() {
        VaultTheme.showCenterDialog(
            this, title = "Countdown Timer", subtitle = "Minutes, e.g. 5"
        ) { container, dialog ->
            val input = VaultTheme.styledInput(this, "Minutes")
            container.addView(input)
            val display = TextView(this).apply {
                textSize = 28f
                gravity = Gravity.CENTER
                setTextColor(VaultTheme.TEXT)
                setPadding(0, dp(10), 0, dp(4))
            }
            container.addView(display)
            container.addView(VaultTheme.actionButton(this, "Start", primary = true) {
                val minutes = input.text.toString().toDoubleOrNull() ?: 0.0
                if (minutes <= 0) {
                    Toast.makeText(this, "Enter minutes first", Toast.LENGTH_SHORT).show()
                    return@actionButton
                }
                var left = (minutes * 60).toLong()
                val handler = android.os.Handler(mainLooper)
                val tick = object : Runnable {
                    override fun run() {
                        if (left <= 0) {
                            display.text = "⏰ Time up!"
                            Toast.makeText(
                                this@MainActivity, "Countdown finished", Toast.LENGTH_LONG
                            ).show()
                            return
                        }
                        display.text = String.format(
                            Locale.US, "%02d:%02d", left / 60, left % 60
                        )
                        left--
                        handler.postDelayed(this, 1000)
                    }
                }
                handler.post(tick)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            })
        }
    }

    private fun runBrowserTool(tool: PowerTool, tab: BrowserTab?) {
        fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
        when (tool.id) {
            "clear-cache" -> {
                tabs.forEach { it.webView?.clearCache(true) }
                toast("Browser cache cleared")
            }
            "clear-cookies-tab" -> {
                if (tab != null && isolationSupported) {
                    runCatching {
                        ProfileStore.getInstance().getProfile(tab.profileName)
                            ?.cookieManager?.removeAllCookies(null)
                    }
                    tab.webView?.reload()
                    toast("This tab's cookies cleared")
                }
            }
            "clear-history" -> {
                setPref(KEY_HISTORY, "[]")
                toast("History cleared")
            }
            "tab-stats" -> showToolResult(
                tool.title,
                "Open tabs: ${tabs.size}\n" +
                    "Pinned: ${tabs.count { it.isPinned }}\n" +
                    "Sleeping: ${tabs.count { it.isSuspended }}\n" +
                    "Burn-after-close: ${tabs.count { it.isBurnAfterClose }}\n" +
                    "Ads blocked this tab: ${tab?.blockedAdsCount ?: 0}\n" +
                    "Extensions: ${loadExtensions().length()}\n" +
                    "Saved passwords: ${AccountVault.passwords(this).size}"
            )
            "copy-tab-urls" -> {
                val urls = tabs.joinToString("\n") { it.url }
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("tab urls", urls))
                toast("${tabs.size} tab URLs copied")
            }
            "close-other-tabs" -> {
                val keep = tab ?: return
                tabs.filter { it !== keep && !it.isPinned }.toList().forEach { victim ->
                    val at = tabs.indexOf(victim)
                    if (at >= 0) closeTab(at)
                }
                toast("Other tabs closed")
            }
            "close-right-tabs" -> {
                val at = currentIndex
                while (tabs.size > at + 1) {
                    val victim = tabs.last()
                    if (victim.isPinned) break
                    closeTab(tabs.lastIndex)
                }
                toast("Tabs to the right closed")
            }
            "duplicate-tab" -> tab?.let {
                newTab(url = it.url, name = displayName(it) + " (Copy)",
                    colorTag = it.colorTag, category = it.category)
            }
            "bookmark-all" -> {
                var count = 0
                for (t in tabs) {
                    if (t.url.startsWith("http")) {
                        addBookmarkQuiet(t)
                        count++
                    }
                }
                toast("$count tabs bookmarked")
            }
            "sort-tabs" -> {
                val current = tab
                tabs.sortBy { displayName(it).lowercase() }
                currentIndex = tabs.indexOf(current).coerceAtLeast(0)
                renderTabStrip()
                saveTabs()
                toast("Tabs sorted by name")
            }
            "storage-usage" -> {
                val dir = filesDir.parentFile
                val bytes = dir?.walkTopDown()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
                showToolResult(
                    tool.title,
                    "TabVault data: ${FastDownloader.formatBytes(bytes)}\n" +
                        "History entries: ${jsonList(KEY_HISTORY).length()}\n" +
                        "Bookmarks: ${jsonList(KEY_BOOKMARKS).length()}"
                )
            }
            "page-info" -> tab?.let {
                showToolResult(
                    tool.title,
                    "Title: ${displayName(it)}\nURL: ${it.url}\n" +
                        "Secure: ${if (it.url.startsWith("https")) "Yes (HTTPS)" else "No"}\n" +
                        "Ads blocked: ${it.blockedAdsCount}"
                )
            }
            "copy-page-url" -> tab?.let {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("url", it.url))
                toast("URL copied")
            }
            "copy-page-title" -> tab?.let {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("title", displayName(it)))
                toast("Title copied")
            }
            "share-page" -> tab?.let { sharePage(it) }
            "find-in-page" -> openFindBar()
            "desktop-toggle" -> {
                setPref("desktop", !prefBool("desktop", false))
                tab?.webView?.let { applySettings(it); it.reload() }
                toast("Desktop site " + if (prefBool("desktop", false)) "ON" else "OFF")
            }
            "adblock-toggle" -> {
                setPref("ad_block", !prefBool("ad_block", true))
                tab?.webView?.reload()
                toast("Ad blocker " + if (prefBool("ad_block", true)) "ON" else "OFF")
            }
            "https-toggle" -> {
                setPref("https_only", !prefBool("https_only", true))
                toast("HTTPS-only " + if (prefBool("https_only", true)) "ON" else "OFF")
            }
            "force-dark-toggle" -> {
                setPref("force_dark", !prefBool("force_dark", false))
                tab?.webView?.reload()
                toast("Force dark " + if (prefBool("force_dark", false)) "ON" else "OFF")
            }
            "reader" -> showReaderModeSheet()
            "translate" -> tab?.let { t ->
                VaultDialogs.showTranslateDialog(this) { lang ->
                    loadInTab(t, "https://translate.google.com/translate?sl=auto&tl=$lang&u=" +
                        URLEncoder.encode(t.url, "UTF-8"))
                }
            }
            "screenshot" -> tab?.webView?.let {
                VaultDialogs.captureScreenshot(this, it, displayName(tab))
            }
            "save-pdf" -> tab?.webView?.let {
                VaultDialogs.savePageAsPdf(this, it, displayName(tab))
            }
            "offline-save" -> tab?.let { saveOfflinePage(it) }
            else -> toast(tool.title)
        }
    }

    private fun addBookmarkQuiet(tab: BrowserTab) {
        val bookmarks = jsonList(KEY_BOOKMARKS)
        bookmarks.put(
            JSONObject()
                .put("title", displayName(tab))
                .put("url", tab.url)
                .put("folder", tab.category)
                .put("time", System.currentTimeMillis())
        )
        setPref(KEY_BOOKMARKS, bookmarks.toString())
    }

    private fun showPowerToolsSheet(tab: BrowserTab) {
        VaultTheme.showBottomSheet(
            this,
            title = "Vault Power Tools",
            subtitle = "Professional browsing utilities"
        ) { container, dialog ->
            fun tool(icon: String, title: String, sub: String, onClick: () -> Unit) {
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(14), dp(11), dp(14), dp(11))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                    attachBounce()
                    setOnClickListener { dialog.dismiss(); onClick() }
                }
                r.addView(TextView(this).apply { text = icon; textSize = 18f; setPadding(0, 0, dp(12), 0) })
                val tx = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                tx.addView(TextView(this).apply { text = title; textSize = 14.5f; setTextColor(VaultTheme.TEXT) })
                tx.addView(TextView(this).apply { text = sub; textSize = 12f; setTextColor(VaultTheme.TEXT_DIM) })
                r.addView(tx)
                container.addView(r)
            }

            tool("◫", "Split-Screen Dual Tab", "View two isolated tabs simultaneously") {
                if (tabs.size < 2) {
                    Toast.makeText(this, "Open at least 2 tabs to use Split-Screen", Toast.LENGTH_SHORT).show()
                } else {
                    pickTabForSplit()
                }
            }
            tool("📺", "Picture-in-Picture (PiP)", "Float video or page in mini window") { enterPipMode() }
            tool("📸", "Capture Screenshot", "Save & share current webpage view") {
                tab.webView?.let { VaultDialogs.captureScreenshot(this, it, displayName(tab)) }
            }
            tool("📄", "Save Page as PDF", "Export clean PDF via Android Print") {
                tab.webView?.let { VaultDialogs.savePageAsPdf(this, it, displayName(tab)) }
            }
            tool("💾", "Save Page Offline", "Archive page as .mht for offline reading") { saveOfflinePage(tab) }
            tool("📂", "Offline Saved Pages", "Open archived pages without internet") { showOfflinePagesDialog() }
            tool("🌙", "Night Light Filter", "Warm amber eye-care overlay") {
                VaultDialogs.showNightLightDialog(this, prefInt("night_light", 0)) { alpha ->
                    setPref("night_light", alpha)
                    applyNightLight(alpha)
                }
            }
            tool("🧮", "Vault Calculator", "Quick calculator while browsing") { VaultDialogs.showCalculatorDialog(this) }
            tool("📝", "Quick Scratchpad", "Private local notes") { VaultDialogs.showScratchpadDialog(this) }
            tool("↩", "Recently Closed Tabs", "${recentlyClosed.size} available to reopen") { showRecentlyClosedDialog() }
            tool("📦", "Backup / Restore Data (JSON)", "Export or import bookmarks & scripts") { showBackupDialog() }
        }
    }

    private fun pickTabForSplit() {
        VaultTheme.showBottomSheet(this, title = "Choose Second Tab", subtitle = "Select a tab for bottom split view") { container, dialog ->
            tabs.forEachIndexed { idx, t ->
                if (idx == currentIndex) return@forEachIndexed
                container.addView(TextView(this).apply {
                    text = "${displayName(t)}\n${displayUrl(t.url).ifBlank { "Home" }}"
                    textSize = 14f
                    setTextColor(VaultTheme.TEXT)
                    background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                    setOnClickListener { dialog.dismiss(); openSplitScreen(idx) }
                })
            }
        }
    }

    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= 26) {
            runCatching {
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .build()
                enterPictureInPictureMode(params)
            }.onFailure {
                Toast.makeText(this, "PiP not supported on this device", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "PiP requires Android 8.0+", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleFullscreen(enable: Boolean) {
        isFullscreen = enable
        topChrome.visibility = if (enable) View.GONE else View.VISIBLE
        bottomChrome.visibility = if (enable) View.GONE else View.VISIBLE
        btnExitFullscreen.visibility = if (enable) View.VISIBLE else View.GONE
        if (enable) {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
    }

    // ------------------------------------------------------------------ Find in Page

    private fun openFindBar() {
        findBar.visibility = View.VISIBLE
        findBar.alpha = 0f
        findBar.translationY = -dp(20).toFloat()
        findBar.animate().alpha(1f).translationY(0f).setDuration(180).start()
        findInput.requestFocus()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(findInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeFindBar() {
        currentTab?.webView?.clearMatches()
        findInput.setText("")
        findBar.animate().alpha(0f).setDuration(140).withEndAction {
            findBar.visibility = View.GONE
        }.start()
        hideKeyboard()
    }

    // ------------------------------------------------------------------ Reader Mode & TTS

    private fun showReaderModeSheet() {
        val tab = currentTab ?: return
        VaultTheme.showCenterDialog(this, title = "Reader Mode", subtitle = "Distraction-free article view") { container, dialog ->
            var fontSize = 18
            var fontFamily = "Georgia, serif"
            var themeBg = "#111317"
            var themeFg = "#F2F4F6"

            val themeRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }
            themeRow.addView(VaultTheme.chipButton(this, "🌙 Dark", true) { themeBg = "#111317"; themeFg = "#F2F4F6" }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            })
            themeRow.addView(VaultTheme.chipButton(this, "📜 Sepia") { themeBg = "#F4ECD8"; themeFg = "#3B2F2F" }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            })
            themeRow.addView(VaultTheme.chipButton(this, "☀ Light") { themeBg = "#FFFFFF"; themeFg = "#1A1A1A" }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(themeRow)

            val fontRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(14) }
            }
            fontRow.addView(VaultTheme.chipButton(this, "Serif") { fontFamily = "Georgia, serif" }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            })
            fontRow.addView(VaultTheme.chipButton(this, "Sans") { fontFamily = "system-ui, sans-serif" }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            })
            fontRow.addView(VaultTheme.chipButton(this, "Large 22px") { fontSize = 22 }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(fontRow)

            container.addView(VaultTheme.actionButton(this, "Enable Reader Mode", primary = true) {
                dialog.dismiss()
                val js = """
                    (function(){
                      var t = document.body.innerText || '';
                      var words = t.trim().split(/\s+/).length;
                      var mins = Math.max(1, Math.round(words / 200));
                      var header = '<div style="font-size:13px;opacity:0.65;margin-bottom:18px;">📖 ~' + mins + ' min read (' + words + ' words)</div>';
                      document.body.innerHTML = '<div style="max-width:680px;margin:auto;padding:26px;font-family:$fontFamily;font-size:${fontSize}px;line-height:1.75;white-space:pre-wrap">' + header + t.replace(/</g,'&lt;') + '</div>';
                      document.body.style.background = '$themeBg';
                      document.body.style.color = '$themeFg';
                    })();
                """.trimIndent()
                tab.webView?.evaluateJavascript(js, null)
            })
        }
    }

    private fun readAloud(tab: BrowserTab) {
        val wv = tab.webView ?: return
        wv.evaluateJavascript("document.body.innerText") { raw ->
            val text = raw?.removeSurrounding("\"")
                ?.replace("\\n", "\n")
                ?.replace("\\\"", "\"") ?: ""
            if (text.isBlank()) {
                Toast.makeText(this, "No readable text found", Toast.LENGTH_SHORT).show()
            } else {
                btnTtsSpeed.text = "${TtsReaderManager.speechRate}x"
                ttsBar.visibility = View.VISIBLE
                TtsReaderManager.speak(this, text)
            }
        }
    }

    // ------------------------------------------------------------------ Offline, Bookmarks, History, Backup

    private fun saveOfflinePage(tab: BrowserTab) {
        val wv = tab.webView ?: return
        val dir = File(filesDir, "offline").apply { mkdirs() }
        val safeTitle = displayName(tab).replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28)
        val file = File(dir, "${safeTitle}_${System.currentTimeMillis()}.mht")
        wv.saveWebArchive(file.absolutePath, false) { path ->
            Toast.makeText(
                this,
                if (path != null) "Saved offline: ${displayName(tab)}" else "Offline save failed",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun showOfflinePagesDialog() {
        val dir = File(filesDir, "offline")
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        VaultTheme.showBottomSheet(this, title = "Offline Pages", subtitle = "Saved .mht archives") { container, dialog ->
            if (files.isEmpty()) {
                container.addView(TextView(this).apply {
                    text = "No offline pages saved yet."
                    setTextColor(VaultTheme.TEXT_DIM)
                    setPadding(0, dp(16), 0, dp(16))
                })
                return@showBottomSheet
            }
            for (f in files) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(14), dp(10), dp(10), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                    setOnClickListener {
                        dialog.dismiss()
                        currentTab?.let { loadInTab(it, "file://${f.absolutePath}") }
                    }
                }
                row.addView(TextView(this).apply {
                    text = "${f.nameWithoutExtension} (${FastDownloader.formatBytes(f.length())})"
                    textSize = 13.5f
                    setTextColor(VaultTheme.TEXT)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(this).apply {
                    text = "🗑"
                    setPadding(dp(10), dp(4), dp(4), dp(4))
                    setOnClickListener {
                        f.delete()
                        dialog.dismiss()
                        showOfflinePagesDialog()
                    }
                })
                container.addView(row)
            }
        }
    }

    private fun showRecentlyClosedDialog() {
        VaultTheme.showBottomSheet(this, title = "Recently Closed Tabs", subtitle = "Tap to reopen in a new isolated tab") { container, dialog ->
            if (recentlyClosed.isEmpty()) {
                container.addView(TextView(this).apply {
                    text = "No recently closed tabs."
                    setTextColor(VaultTheme.TEXT_DIM)
                    setPadding(0, dp(16), 0, dp(16))
                })
                return@showBottomSheet
            }
            for (item in recentlyClosed) {
                val u = item.optString("url")
                val t = item.optString("title", u)
                container.addView(TextView(this).apply {
                    text = "$t\n$u"
                    textSize = 13.5f
                    setTextColor(VaultTheme.TEXT)
                    background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                    setOnClickListener {
                        dialog.dismiss()
                        newTab(url = u, name = t)
                    }
                })
            }
        }
    }

    private fun showBackupDialog() {
        VaultTheme.showCenterDialog(this, title = "Backup & Restore", subtitle = "Export or import Bookmarks, Scripts & Quick Dial as JSON") { container, dialog ->
            val jsonBox = VaultTheme.styledInput(this, "Paste JSON backup here to restore...", singleLine = false).apply {
                minLines = 5
                gravity = Gravity.TOP or Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }
            container.addView(jsonBox)

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(VaultTheme.actionButton(this, "Copy Export", primary = true) {
                val export = JSONObject()
                    .put("bookmarks", jsonList(KEY_BOOKMARKS))
                    .put("scripts", loadScripts())
                    .put("speed_dial", jsonList(KEY_SPEED_DIAL))
                val cb = getSystemService(ClipboardManager::class.java)
                cb.setPrimaryClip(ClipData.newPlainText("tabvault_backup", export.toString(2)))
                Toast.makeText(this, "Backup JSON copied to clipboard", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
            })
            row.addView(VaultTheme.actionButton(this, "Import JSON") {
                val raw = jsonBox.text.toString().trim()
                runCatching {
                    val obj = JSONObject(raw)
                    obj.optJSONArray("bookmarks")?.let { setPref(KEY_BOOKMARKS, it.toString()) }
                    obj.optJSONArray("scripts")?.let { saveScripts(it) }
                    obj.optJSONArray("speed_dial")?.let { setPref(KEY_SPEED_DIAL, it.toString()) }
                }.onSuccess {
                    Toast.makeText(this, "Backup restored!", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }.onFailure {
                    jsonBox.shakeError()
                    Toast.makeText(this, "Invalid JSON", Toast.LENGTH_SHORT).show()
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    private fun addBookmark(tab: BrowserTab) {
        val bookmarks = jsonList(KEY_BOOKMARKS)
        bookmarks.put(
            JSONObject()
                .put("title", displayName(tab))
                .put("url", tab.url)
                .put("folder", tab.category)
                .put("time", System.currentTimeMillis())
        )
        setPref(KEY_BOOKMARKS, bookmarks.toString())
        Toast.makeText(this, "Bookmarked ★", Toast.LENGTH_SHORT).show()
    }

    private fun showBookmarksManager() {
        VaultTheme.showBottomSheet(this, title = "Bookmarks", subtitle = "Tap to open • Long-press for new isolated tab") { container, dialog ->
            val search = VaultTheme.styledInput(this, "🔍 Search bookmarks...").apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            container.addView(search)
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            container.addView(list)

            fun render() {
                list.removeAllViews()
                val arr = jsonList(KEY_BOOKMARKS)
                val q = search.text.toString().trim().lowercase()
                if (arr.length() == 0) {
                    list.addView(TextView(this).apply {
                        text = "No bookmarks yet."
                        setTextColor(VaultTheme.TEXT_DIM)
                        setPadding(0, dp(16), 0, dp(16))
                    })
                    return
                }
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val t = item.optString("title", "Page")
                    val u = item.optString("url", "")
                    if (q.isNotEmpty() && !t.lowercase().contains(q) && !u.lowercase().contains(q)) continue

                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                        setPadding(dp(12), dp(10), dp(8), dp(10))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(8) }
                        setOnClickListener {
                            dialog.dismiss()
                            currentTab?.let { loadInTab(it, u) }
                        }
                        setOnLongClickListener {
                            dialog.dismiss()
                            newTab(url = u, name = t)
                            true
                        }
                    }
                    val texts = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    texts.addView(TextView(this).apply {
                        text = t; textSize = 14f; setTypeface(typeface, Typeface.BOLD); setTextColor(VaultTheme.TEXT)
                        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    })
                    texts.addView(TextView(this).apply {
                        text = u; textSize = 11.5f; setTextColor(VaultTheme.TEXT_DIM)
                        maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    })
                    row.addView(texts)
                    row.addView(TextView(this).apply {
                        text = "🗑"
                        setPadding(dp(10), dp(4), dp(6), dp(4))
                        setOnClickListener {
                            arr.remove(i)
                            setPref(KEY_BOOKMARKS, arr.toString())
                            render()
                        }
                    })
                    list.addView(row)
                }
            }
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { render() }
            })
            render()
        }
    }

    private fun showHistoryManager() {
        VaultTheme.showBottomSheet(this, title = "Browsing History", subtitle = "Search or clear visited pages") { container, dialog ->
            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            val search = VaultTheme.styledInput(this, "🔍 Search history...").apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) }
            }
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

            fun render() {
                list.removeAllViews()
                val arr = jsonList(KEY_HISTORY)
                val q = search.text.toString().trim().lowercase()
                if (arr.length() == 0) {
                    list.addView(TextView(this).apply {
                        text = "History is empty."
                        setTextColor(VaultTheme.TEXT_DIM)
                        setPadding(0, dp(16), 0, dp(16))
                    })
                    return
                }
                val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val t = item.optString("title", "Page")
                    val u = item.optString("url", "")
                    val tm = item.optLong("time", 0L)
                    if (q.isNotEmpty() && !t.lowercase().contains(q) && !u.lowercase().contains(q)) continue

                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                        setPadding(dp(12), dp(9), dp(8), dp(9))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(7) }
                        setOnClickListener {
                            dialog.dismiss()
                            currentTab?.let { loadInTab(it, u) }
                        }
                    }
                    val texts = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    texts.addView(TextView(this).apply {
                        text = t.ifBlank { u }
                        textSize = 13.5f; setTextColor(VaultTheme.TEXT); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    })
                    texts.addView(TextView(this).apply {
                        val dateStr = if (tm > 0) "${fmt.format(Date(tm))} • " else ""
                        text = "$dateStr$u"
                        textSize = 11.5f; setTextColor(VaultTheme.TEXT_DIM); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    })
                    row.addView(texts)
                    row.addView(TextView(this).apply {
                        text = "✕"
                        setTextColor(VaultTheme.TEXT_DIM)
                        setPadding(dp(10), dp(4), dp(6), dp(4))
                        setOnClickListener {
                            arr.remove(i)
                            setPref(KEY_HISTORY, arr.toString())
                            render()
                        }
                    })
                    list.addView(row)
                }
            }

            topRow.addView(search)
            topRow.addView(VaultTheme.actionButton(this, "Clear All", danger = true) {
                setPref(KEY_HISTORY, "[]")
                render()
            })
            container.addView(topRow)
            container.addView(list)

            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { render() }
            })
            render()
        }
    }

    private fun openSiteInfo() {
        val tab = currentTab ?: return
        VaultDialogs.showSiteInfoSheet(
            activity = this,
            tab = tab,
            isolationSupported = isolationSupported,
            adBlockEnabled = prefBool("ad_block", true),
            onToggleDesktop = {
                setPref("desktop", !prefBool("desktop", false))
                tab.webView?.let { applySettings(it); it.reload() }
            },
            onToggleWhitelist = { host ->
                val h = host.lowercase()
                if (PrivacyEngine.whitelistedHosts.contains(h)) {
                    PrivacyEngine.whitelistedHosts.remove(h)
                    Toast.makeText(this, "Ad-Block enabled on $host", Toast.LENGTH_SHORT).show()
                } else {
                    PrivacyEngine.whitelistedHosts.add(h)
                    Toast.makeText(this, "Ad-Block paused on $host", Toast.LENGTH_SHORT).show()
                }
                tab.webView?.reload()
            },
            onSelectUserAgent = { showUserAgentPicker(tab) },
            onEditCustomCss = { showCustomCssDialog(tab) },
            onClearTabData = { clearTabData(tab) },
            onOpenCookieInspector = { VaultDialogs.showCookieStorageInspector(this, tab, isolationSupported) }
        )
    }

    private fun showUserAgentPicker(tab: BrowserTab) {
        VaultTheme.showBottomSheet(this, title = "User-Agent Profile", subtitle = "Spoof browser identity for this tab") { container, dialog ->
            for (mode in PrivacyEngine.USER_AGENT_MODES) {
                container.addView(VaultTheme.chipButton(this, mode, tab.userAgentMode == mode) {
                    tab.userAgentMode = mode
                    dialog.dismiss()
                    if (mode == "Custom") {
                        VaultTheme.showCenterDialog(this, title = "Custom User-Agent") { c, d ->
                            val input = VaultTheme.styledInput(this, "Mozilla/5.0 ...", prefString("custom_ua", ""))
                            c.addView(input)
                            c.addView(VaultTheme.actionButton(this, "Apply", primary = true) {
                                setPref("custom_ua", input.text.toString().trim())
                                d.dismiss()
                                tab.webView?.let { applySettings(it); it.reload() }
                            }.apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { topMargin = dp(12) }
                            })
                        }
                    } else {
                        tab.webView?.let { applySettings(it); it.reload() }
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                })
            }
        }
    }

    private fun showCustomCssDialog(tab: BrowserTab) {
        VaultTheme.showCenterDialog(this, title = "Custom CSS Injector", subtitle = "Runs on every page in this tab") { container, dialog ->
            val input = VaultTheme.styledInput(this, "e.g. body { font-size: 18px !important; }", tab.customCss, singleLine = false).apply {
                minLines = 5
                gravity = Gravity.TOP or Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }
            container.addView(input)
            container.addView(VaultTheme.actionButton(this, "Apply & Reload", primary = true) {
                tab.customCss = input.text.toString()
                dialog.dismiss()
                tab.webView?.reload()
            })
        }
    }

    private fun sharePage(tab: BrowserTab) {
        VaultTheme.showCenterDialog(this, title = "Share Page", subtitle = displayName(tab)) { container, dialog ->
            container.addView(VaultTheme.actionButton(this, "📤 Share via App", primary = true) {
                dialog.dismiss()
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, displayName(tab))
                    putExtra(Intent.EXTRA_TEXT, tab.url)
                }
                runCatching { startActivity(Intent.createChooser(intent, "Share page")) }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
            })
            container.addView(VaultTheme.actionButton(this, "📋 Copy Clean Link") {
                dialog.dismiss()
                copyLink(tab)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
            })
            container.addView(VaultTheme.actionButton(this, "📱 Show QR Code") {
                dialog.dismiss()
                VaultDialogs.showQrCodeDialog(this, displayName(tab), tab.url)
            })
        }
    }

    private fun copyLink(tab: BrowserTab) {
        val clean = PrivacyEngine.stripTrackingParams(tab.url)
        val clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("link", clean))
        Toast.makeText(this, "Clean link copied", Toast.LENGTH_SHORT).show()
    }

    private fun clearTabData(tab: BrowserTab) {
        tab.webView?.apply {
            clearCache(true)
            clearHistory()
            clearFormData()
            evaluateJavascript("try{localStorage.clear();sessionStorage.clear();}catch(e){}", null)
        }
        if (isolationSupported) {
            runCatching {
                ProfileStore.getInstance().getProfile(tab.profileName)
                    ?.cookieManager?.removeAllCookies(null)
            }
        }
        Toast.makeText(this, "This tab's data wiped", Toast.LENGTH_SHORT).show()
        tab.webView?.reload()
    }

    // ------------------------------------------------------------------ Settings

    private fun prefBool(key: String, def: Boolean): Boolean =
        getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(key, def)

    private fun prefInt(key: String, def: Int): Int =
        getSharedPreferences(PREFS, MODE_PRIVATE).getInt(key, def)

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

    private fun applySettings(webView: WebView, tab: BrowserTab? = null) {
        webView.settings.javaScriptEnabled = prefBool("js", true)
        val blockImg = prefBool("block_images", false) || prefBool("data_saver", false)
        webView.settings.loadsImagesAutomatically = !blockImg
        webView.settings.mediaPlaybackRequiresUserGesture = !prefBool("autoplay", true)
        webView.settings.setSupportMultipleWindows(!prefBool("block_popups", false))
        webView.settings.textZoom = prefString("text_zoom", "100").toIntOrNull() ?: 100
        if (Build.VERSION.SDK_INT >= 26) {
            webView.settings.safeBrowsingEnabled = prefBool("safe_browsing", true)
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            runCatching {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, prefBool("force_dark", false))
            }
        }

        if (!isolationSupported) {
            runCatching {
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, prefBool("third_party", true))
            }
        }

        if (prefBool("keep_awake", false)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val uaMode = when {
            tab != null && tab.userAgentMode != "Default" -> tab.userAgentMode
            prefBool("desktop", false) -> "Desktop Chrome"
            else -> "Default"
        }
        webView.settings.userAgentString = PrivacyEngine.userAgentFor(
            uaMode, webView.settings.userAgentString, prefString("custom_ua", "")
        )
        if (uaMode == "Desktop Chrome") {
            webView.settings.loadWithOverviewMode = true
            webView.settings.useWideViewPort = true
        }
    }

    private fun showSettings() {
        VaultTheme.showBottomSheet(
            this,
            title = "TabVault Settings",
            subtitle = "Privacy, Appearance, Engine & Security",
            maxHeightFraction = 0.90f
        ) { list, dialog ->
            fun section(name: String) {
                list.addView(TextView(this).apply {
                    text = name
                    textSize = 11.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(VaultTheme.accentColor())
                    setPadding(dp(2), dp(12), 0, dp(6))
                })
            }

            fun toggle(title: String, sub: String, key: String, def: Boolean, onChanged: (Boolean) -> Unit = {}) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = VaultTheme.roundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(12), dp(10), dp(10), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(7) }
                }
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                texts.addView(TextView(this).apply { text = title; textSize = 14.5f; setTextColor(VaultTheme.TEXT) })
                texts.addView(TextView(this).apply { text = sub; textSize = 12f; setTextColor(VaultTheme.TEXT_DIM) })
                row.addView(texts)
                row.addView(CheckBox(this).apply {
                    isChecked = prefBool(key, def)
                    setOnCheckedChangeListener { _, checked ->
                        setPref(key, checked)
                        tabs.forEach { t -> t.webView?.let { w -> applySettings(w, t) } }
                        onChanged(checked)
                    }
                })
                list.addView(row)
            }

            fun choice(title: String, key: String, options: List<String>, def: String, onPicked: (String) -> Unit = {}) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(7) }
                    setOnClickListener {
                        VaultTheme.showCenterDialog(this@MainActivity, title = title) { c, d ->
                            for (opt in options) {
                                c.addView(VaultTheme.chipButton(this@MainActivity, opt, prefString(key, def) == opt) {
                                    setPref(key, opt)
                                    d.dismiss()
                                    dialog.dismiss()
                                    onPicked(opt)
                                    showSettings()
                                }.apply {
                                    layoutParams = LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                                    ).apply { bottomMargin = dp(8) }
                                })
                            }
                        }
                    }
                }
                row.addView(TextView(this).apply {
                    text = title; textSize = 14.5f; setTextColor(VaultTheme.TEXT)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(this).apply {
                    text = prefString(key, def)
                    textSize = 13f
                    setTextColor(VaultTheme.accentColor())
                })
                list.addView(row)
            }

            section("PRIVACY & SHIELD")
            toggle("Ad & Tracker Blocker", "Blocks ad networks & analytics trackers", "ad_block", true)
            toggle("HTTPS-Only Mode", "Auto-upgrade HTTP links to HTTPS", "https_only", true)
            toggle("Strip Tracking Params", "Remove utm_*, fbclid, gclid from URLs", "strip_params", true)
            toggle("Anti-Fingerprint Shield", "Canvas noise & DoNotTrack protection", "anti_fp", true)
            toggle("Safe Browsing", "Warn about dangerous & phishing sites", "safe_browsing", true)
            toggle("Third-party cookies", "Allow cookies from embedded domains", "third_party", true)
            toggle("Clear history on exit", "Wipe history when app closes", "clear_history_exit", false)

            // App PIN Lock
            val hasPin = prefString("app_pin", "").length == 4
            list.addView(VaultTheme.actionButton(
                this,
                if (hasPin) "🔐 Change / Remove Vault PIN" else "🔐 Set 4-Digit Vault PIN"
            ) {
                dialog.dismiss()
                if (hasPin) {
                    VaultDialogs.showPinDialog(this, "Verify Current PIN", "Enter current PIN to remove it", expectedPin = prefString("app_pin", "")) {
                        setPref("app_pin", "")
                        Toast.makeText(this, "Vault PIN removed", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    VaultDialogs.showPinDialog(this, "Set Vault PIN", "Choose a 4-digit PIN") { newPin ->
                        setPref("app_pin", newPin)
                        Toast.makeText(this, "Vault PIN enabled", Toast.LENGTH_SHORT).show()
                    }
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            })

            section("APPEARANCE & LAYOUT")
            choice("Accent Theme", "accent_theme", VaultTheme.Accent.values().map { it.id }, "teal") { id ->
                VaultTheme.currentAccent = VaultTheme.Accent.fromId(id)
                applyChromeTheme()
                renderTabStrip()
            }
            toggle("Bottom Address Bar", "One-handed mode: move URL bar to bottom", "bottom_address_bar", false) {
                applyAddressBarPosition()
            }
            toggle("Force Dark Web Pages", "Darken bright websites automatically", "force_dark", false)

            section("BROWSING & ENGINE")
            toggle("Desktop site", "Request desktop pages globally", "desktop", false)
            toggle("JavaScript", "Allow sites to run JavaScript", "js", true)
            toggle("Data Saver Mode", "Block heavy images & save bandwidth", "data_saver", false)
            toggle("Block images", "Faster loading, less data", "block_images", false)
            toggle("Autoplay media", "Video and audio can start automatically", "autoplay", true)
            toggle("Block popups", "Stop sites opening new windows", "block_popups", false)
            toggle("Keep screen on", "Screen stays awake while browsing", "keep_awake", false)
            choice("Search engine", "search_engine", listOf("Google", "DuckDuckGo", "Bing", "Brave", "Wikipedia", "GitHub"), "Google")
            choice("Text size %", "text_zoom", listOf("80", "90", "100", "110", "125", "150"), "100")
            choice("Download connections", "dl_connections", listOf("1", "2", "4", "8"), "4")

            section("DEVELOPER & STORAGE")
            toggle("Developer mode", "Enable .zip / .crx extension import in ⚡", "dev_mode", false)
            list.addView(VaultTheme.actionButton(this, "Clear Browsing History", danger = true) {
                setPref(KEY_HISTORY, "[]")
                Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4); bottomMargin = dp(12) }
            })

            list.addView(TextView(this).apply {
                text = "TabVault v2.0 • Developed by Riad Developer"
                textSize = 12.5f
                gravity = Gravity.CENTER
                setTextColor(VaultTheme.TEXT_DIM)
                setPadding(0, dp(8), 0, dp(8))
            })
        }
    }

    // ------------------------------------------------------------------ Scripts & Extensions

    private fun loadScripts(): JSONArray {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SCRIPTS, "[]")
        return runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
    }

    private fun saveScripts(array: JSONArray) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_SCRIPTS, array.toString()).apply()
    }

    // -------------------------------------------------- Chrome extensions

    private fun loadExtensions(): JSONArray {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_EXTENSIONS, "[]")
        return runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
    }

    private fun saveExtensions(array: JSONArray) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(KEY_EXTENSIONS, array.toString()).apply()
    }

    /**
     * Chrome-style extension manager: cards with name, version, description,
     * on/off switch and Remove, plus add-from-file. Content scripts really
     * run on matching pages; background pages, popups and chrome.* APIs
     * cannot run inside a WebView, and the screen says so plainly.
     */
    private fun showExtensions() {
        VaultTheme.showBottomSheet(
            this,
            title = "Extensions",
            subtitle = "Add any Chrome extension (.zip / .crx). Content scripts run on pages."
        ) { container, dialog ->
            val devRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            devRow.addView(TextView(this).apply {
                text = "Developer mode"
                setTextColor(VaultTheme.TEXT)
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            devRow.addView(CheckBox(this).apply {
                isChecked = prefBool("dev_mode", true)
                setOnCheckedChangeListener { _, c -> setPref("dev_mode", c) }
            })
            container.addView(devRow)

            container.addView(
                VaultTheme.actionButton(this, "＋  Add extension from file", primary = true) {
                    dialog.dismiss(); pickExtensionFile()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(12) }
                }
            )

            val extensions = loadExtensions()
            if (extensions.length() == 0) {
                container.addView(TextView(this).apply {
                    text = "No extensions yet.\n\n" +
                        "Tap \"Add extension from file\" and pick a Chrome extension " +
                        ".zip or .crx file. It will appear here like in Chrome, " +
                        "with an on/off switch and Remove."
                    setTextColor(VaultTheme.TEXT_DIM)
                    textSize = 13.5f
                    setPadding(0, dp(8), 0, dp(8))
                })
            }

            for (i in 0 until extensions.length()) {
                val item = extensions.optJSONObject(i) ?: continue
                val enabled = item.optBoolean("enabled", true)
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = VaultTheme.rippleRoundedBg(
                        this@MainActivity, VaultTheme.SURFACE_LIGHT, 14, VaultTheme.BORDER, 1
                    )
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(10) }
                    alpha = if (enabled) 1f else 0.55f
                }
                val head = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                // Letter avatar, like Chrome's extension icon slot.
                head.addView(TextView(this).apply {
                    text = item.optString("name", "E").take(1).uppercase()
                    textSize = 18f
                    gravity = Gravity.CENTER
                    setTextColor(VaultTheme.TEXT)
                    background = VaultTheme.roundedBg(
                        this@MainActivity, VaultTheme.SURFACE_ELEVATED, 10,
                        VaultTheme.accentColor(), 1
                    )
                    val sz = dp(42)
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply { marginEnd = dp(12) }
                })
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                texts.addView(TextView(this).apply {
                    text = item.optString("name", "Extension")
                    textSize = 15f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(VaultTheme.TEXT)
                })
                texts.addView(TextView(this).apply {
                    val version = item.optString("version", "")
                    val match = item.optString("match", "*")
                    text = (if (version.isNotBlank()) "Version $version  •  " else "") +
                        if (match == "*") "All sites" else match
                    textSize = 12f
                    setTextColor(VaultTheme.TEXT_DIM)
                })
                head.addView(texts)
                head.addView(CheckBox(this).apply {
                    isChecked = enabled
                    setOnCheckedChangeListener { _, checked ->
                        item.put("enabled", checked)
                        extensions.put(i, item)
                        saveExtensions(extensions)
                        card.alpha = if (checked) 1f else 0.55f
                        currentTab?.webView?.reload()
                    }
                })
                card.addView(head)

                val description = item.optString("description", "")
                if (description.isNotBlank() && !description.startsWith("__MSG_")) {
                    card.addView(TextView(this).apply {
                        text = description
                        textSize = 12.5f
                        setTextColor(VaultTheme.TEXT_DIM)
                        setPadding(0, dp(8), 0, 0)
                    })
                }

                val actions = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(10), 0, 0)
                }
                actions.addView(VaultTheme.actionButton(this, "Details") {
                    dialog.dismiss(); showExtensionDetails(item)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { marginEnd = dp(8) }
                })
                actions.addView(VaultTheme.actionButton(this, "Remove", danger = true) {
                    val next = JSONArray()
                    for (j in 0 until extensions.length()) {
                        if (j != i) next.put(extensions.get(j))
                    }
                    saveExtensions(next)
                    Toast.makeText(
                        this, "${item.optString("name", "Extension")} removed",
                        Toast.LENGTH_SHORT
                    ).show()
                    dialog.dismiss()
                    currentTab?.webView?.reload()
                    showExtensions()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                card.addView(actions)
                container.addView(card)
            }

            container.addView(TextView(this).apply {
                text = "Honest limit: Android WebView can run an extension's content " +
                    "scripts and styles, but not its background page, popup, or " +
                    "chrome.* APIs. Extensions built on content scripts work; " +
                    "others will only partly work."
                setTextColor(VaultTheme.TEXT_DIM)
                textSize = 12f
                setPadding(0, dp(6), 0, dp(4))
            })
        }
    }

    private fun showExtensionDetails(item: JSONObject) {
        VaultTheme.showCenterDialog(
            this,
            title = item.optString("name", "Extension"),
            subtitle = "Version ${item.optString("version", "-")}"
        ) { container, dialog ->
            val lines = buildString {
                val description = item.optString("description", "")
                if (description.isNotBlank() && !description.startsWith("__MSG_")) {
                    append(description).append("\n\n")
                }
                append("Runs on: ")
                append(if (item.optString("match", "*") == "*") "all sites" else item.optString("match"))
                append("\nStatus: ")
                append(if (item.optBoolean("enabled", true)) "On" else "Off")
                append("\nContent script: ")
                append(item.optString("code").length / 1024).append(" KB")
                if (item.optString("css").isNotBlank()) {
                    append("\nStyles: ").append(item.optString("css").length / 1024).append(" KB")
                }
            }
            container.addView(TextView(this).apply {
                text = lines
                setTextColor(VaultTheme.TEXT)
                textSize = 13.5f
                setPadding(0, 0, 0, dp(12))
            })
            container.addView(VaultTheme.actionButton(this, "Close", primary = true) {
                dialog.dismiss(); showExtensions()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
        }
    }

    private fun showScripts() {
        VaultTheme.showBottomSheet(
            this,
            title = "Userscripts & Extensions",
            subtitle = "Tampermonkey-style JS + content script importer"
        ) { container, dialog ->
            val topActions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }
            topActions.addView(VaultTheme.actionButton(this, "+ New Script", primary = true) {
                dialog.dismiss(); editScript(-1)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            })
            topActions.addView(VaultTheme.actionButton(this, "📚 Templates") {
                dialog.dismiss(); showScriptTemplates()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            if (prefBool("dev_mode", false)) {
                topActions.addView(VaultTheme.actionButton(this, "📦 .zip/.crx") {
                    dialog.dismiss(); pickExtensionFile()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) }
                })
            }
            container.addView(topActions)

            val scripts = loadScripts()
            if (scripts.length() == 0) {
                container.addView(TextView(this).apply {
                    text = "No userscripts yet. Tap '+ New Script' or browse 'Templates'!"
                    setTextColor(VaultTheme.TEXT_DIM)
                    textSize = 13.5f
                    setPadding(0, dp(16), 0, dp(16))
                })
                return@showBottomSheet
            }

            for (i in 0 until scripts.length()) {
                val item = scripts.optJSONObject(i) ?: continue
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = VaultTheme.rippleRoundedBg(this@MainActivity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(12), dp(10), dp(10), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                    setOnClickListener { dialog.dismiss(); editScript(i) }
                }
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                texts.addView(TextView(this).apply {
                    text = item.optString("name", "Script")
                    textSize = 14.5f; setTypeface(typeface, Typeface.BOLD); setTextColor(VaultTheme.TEXT)
                })
                texts.addView(TextView(this).apply {
                    text = "Match: ${item.optString("match", "*")}"
                    textSize = 12f; setTextColor(VaultTheme.TEXT_DIM)
                })
                row.addView(texts)
                row.addView(CheckBox(this).apply {
                    isChecked = item.optBoolean("enabled", true)
                    setOnCheckedChangeListener { _, checked ->
                        item.put("enabled", checked)
                        scripts.put(i, item)
                        saveScripts(scripts)
                        currentTab?.webView?.reload()
                    }
                })
                container.addView(row)
            }
        }
    }

    private fun showScriptTemplates() {
        val templates = listOf(
            Triple("Auto-Dark Mode", "*", "GM_addStyle('html{filter:invert(0.9) hue-rotate(180deg);}img,video{filter:invert(1) hue-rotate(180deg);}');"),
            Triple("YouTube 2x Speed Toggle", "youtube.com", "document.addEventListener('dblclick',function(){var v=document.querySelector('video');if(v)v.playbackRate=v.playbackRate===1?2:1;});"),
            Triple("Enable Right-Click & Copy", "*", "document.oncontextmenu=null;document.onselectstart=null;document.oncopy=null;")
        )
        VaultTheme.showBottomSheet(this, title = "Script Templates", subtitle = "One-tap useful userscripts") { container, dialog ->
            for ((name, match, code) in templates) {
                container.addView(VaultTheme.actionButton(this, "+ Add: $name ($match)") {
                    val scripts = loadScripts()
                    scripts.put(JSONObject().put("name", name).put("match", match).put("code", code).put("enabled", true))
                    saveScripts(scripts)
                    dialog.dismiss()
                    Toast.makeText(this, "Added $name", Toast.LENGTH_SHORT).show()
                    currentTab?.webView?.reload()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                })
            }
        }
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

    private fun importExtension(uri: Uri) {
        Thread {
            val result = runCatching {
                val bytes = contentResolver.openInputStream(uri)?.readBytes()
                    ?: error("Could not read file")
                var offset = 0
                for (i in 0 until bytes.size - 3) {
                    if (bytes[i] == 'P'.code.toByte() && bytes[i + 1] == 'K'.code.toByte()) {
                        offset = i; break
                    }
                }
                val files = mutableMapOf<String, String>()
                ZipInputStream(ByteArrayInputStream(bytes, offset, bytes.size - offset)).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory &&
                            (entry.name.endsWith(".json") || entry.name.endsWith(".js") ||
                                entry.name.endsWith(".css"))
                        ) {
                            files[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                        }
                        entry = zip.nextEntry
                    }
                }
                val manifestText = files["manifest.json"]
                    ?: files.entries.firstOrNull { it.key.endsWith("manifest.json") }?.value
                    ?: error("No manifest.json in this file, not a Chrome extension")
                val manifest = JSONObject(manifestText)
                fun clean(value: String, fallback: String): String =
                    if (value.isBlank() || value.startsWith("__MSG_")) fallback else value
                val extName = clean(manifest.optString("name"), "Extension")
                val extVersion = manifest.optString("version", "")
                val extDescription = clean(manifest.optString("description"), "")

                fun fileText(path: String): String? = files[path]
                    ?: files.entries.firstOrNull { it.key.endsWith("/$path") }?.value

                val code = StringBuilder()
                val css = StringBuilder()
                var match = "*"
                val contentScripts = manifest.optJSONArray("content_scripts")
                if (contentScripts != null) {
                    for (i in 0 until contentScripts.length()) {
                        val cs = contentScripts.optJSONObject(i) ?: continue
                        val matches = cs.optJSONArray("matches")
                        if (matches != null && matches.length() > 0 && match == "*") {
                            match = matches.optString(0).substringAfter("://")
                                .substringBefore("/").removePrefix("*.")
                                .removePrefix("*").ifBlank { "*" }
                        }
                        val jsFiles = cs.optJSONArray("js")
                        if (jsFiles != null) {
                            for (j in 0 until jsFiles.length()) {
                                fileText(jsFiles.optString(j))
                                    ?.let { code.append(it).append("\n") }
                            }
                        }
                        val cssFiles = cs.optJSONArray("css")
                        if (cssFiles != null) {
                            for (j in 0 until cssFiles.length()) {
                                fileText(cssFiles.optString(j))
                                    ?.let { css.append(it).append("\n") }
                            }
                        }
                    }
                }
                if (code.isBlank() && css.isBlank()) {
                    error("$extName has no content scripts, so WebView cannot run it")
                }
                val extensions = loadExtensions()
                // Re-adding the same extension replaces the old copy.
                val next = JSONArray()
                for (i in 0 until extensions.length()) {
                    val old = extensions.optJSONObject(i) ?: continue
                    if (!old.optString("name").equals(extName, true)) next.put(old)
                }
                next.put(
                    JSONObject()
                        .put("name", extName)
                        .put("version", extVersion)
                        .put("description", extDescription)
                        .put("match", match)
                        .put("code", code.toString())
                        .put("css", css.toString())
                        .put("enabled", true)
                        .put("added", System.currentTimeMillis())
                )
                saveExtensions(next)
                "$extName added. It runs on " +
                    if (match == "*") "all sites." else "$match."
            }
            runOnUiThread {
                Toast.makeText(
                    this, result.getOrElse { it.message ?: "Import failed" },
                    Toast.LENGTH_LONG
                ).show()
                if (result.isSuccess) {
                    currentTab?.webView?.reload()
                    showExtensions()
                }
            }
        }.start()
    }

    private fun editScript(index: Int) {
        val scripts = loadScripts()
        val existing = if (index >= 0) scripts.optJSONObject(index) else null
        VaultTheme.showCenterDialog(
            this,
            title = if (index >= 0) "Edit Userscript" else "New Userscript",
            subtitle = "Supports GM_addStyle(css) & GM_log(msg)"
        ) { container, dialog ->
            val nameInput = VaultTheme.styledInput(this, "Script name", existing?.optString("name", "") ?: "").apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
            }
            val matchInput = VaultTheme.styledInput(this, "Match domain (* = all sites)", existing?.optString("match", "*") ?: "*").apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
            }
            val codeInput = VaultTheme.styledInput(this, "JavaScript code", existing?.optString("code", "") ?: "", singleLine = false).apply {
                minLines = 6; gravity = Gravity.TOP or Gravity.START; typeface = Typeface.MONOSPACE
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) }
            }
            val enabledBox = CheckBox(this).apply {
                text = "Enabled"; isChecked = existing?.optBoolean("enabled", true) ?: true; setTextColor(VaultTheme.TEXT)
            }
            container.addView(nameInput); container.addView(matchInput); container.addView(codeInput); container.addView(enabledBox)

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
            if (index >= 0) {
                row.addView(VaultTheme.actionButton(this, "Delete", danger = true) {
                    scripts.remove(index); saveScripts(scripts); dialog.dismiss()
                }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) } })
            }
            row.addView(VaultTheme.actionButton(this, "Cancel") { dialog.dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
            })
            row.addView(VaultTheme.actionButton(this, "Save", primary = true) {
                val item = JSONObject()
                    .put("name", nameInput.text.toString().trim().ifBlank { "Script" })
                    .put("match", matchInput.text.toString().trim().ifBlank { "*" })
                    .put("code", codeInput.text.toString())
                    .put("enabled", enabledBox.isChecked)
                if (index >= 0) scripts.put(index, item) else scripts.put(item)
                saveScripts(scripts)
                dialog.dismiss()
                Toast.makeText(this, "Script saved", Toast.LENGTH_SHORT).show()
                currentTab?.webView?.reload()
            }.apply { layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
            container.addView(row)
        }
    }

    private fun runScripts(view: WebView, tab: BrowserTab, url: String) {
        if (prefBool("anti_fp", true) && url.startsWith("http")) {
            view.evaluateJavascript(PrivacyEngine.antiFingerprintScript(), null)
        }
        if (prefBool("force_dark", false) && !WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            view.evaluateJavascript(DevToolsManager.forceDarkCssFallback(), null)
        }
        if (tab.customCss.isNotBlank() && url.startsWith("http")) {
            val escaped = tab.customCss.replace("\\", "\\\\").replace("'", "\\'").replace("\n", " ")
            view.evaluateJavascript("(function(){var s=document.createElement('style');s.textContent='$escaped';document.head.appendChild(s);})();", null)
        }
        val scripts = loadScripts()
        for (i in 0 until scripts.length()) {
            val item = scripts.optJSONObject(i) ?: continue
            if (!item.optBoolean("enabled", true)) continue
            val match = item.optString("match", "*")
            if (match != "*" && !url.contains(match, ignoreCase = true)) continue
            val code = item.optString("code", "")
            if (code.isBlank()) continue
            val wrapped = "(function(){try{" +
                "window.GM_addStyle=function(css){var s=document.createElement('style');" +
                "s.textContent=css;document.head.appendChild(s);};" +
                "window.GM_log=function(m){console.log(m);};" +
                code + "}catch(e){console.error(e);}})();"
            view.evaluateJavascript(wrapped, null)
        }
        // Enabled Chrome extensions: content script + styles on matching pages.
        if (url.startsWith("http")) {
            val extensions = loadExtensions()
            for (i in 0 until extensions.length()) {
                val item = extensions.optJSONObject(i) ?: continue
                if (!item.optBoolean("enabled", true)) continue
                val match = item.optString("match", "*")
                if (match != "*" && !url.contains(match, ignoreCase = true)) continue
                val css = item.optString("css", "")
                if (css.isNotBlank()) {
                    view.evaluateJavascript(
                        "(function(){var s=document.createElement('style');" +
                            "s.textContent=${JSONObject.quote(css)};" +
                            "(document.head||document.documentElement).appendChild(s);})();",
                        null
                    )
                }
                val code = item.optString("code", "")
                if (code.isNotBlank()) {
                    view.evaluateJavascript(
                        "(function(){try{" + code + "}catch(e){console.error(e);}})();",
                        null
                    )
                }
            }
        }
    }

    // ------------------------------------------------------------------ WebView

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(tab: BrowserTab): WebView {
        tab.webView?.let { return it }

        val webView = WebView(this)

        if (isolationSupported) {
            val bound = runCatching {
                val profile = ProfileStore.getInstance().getOrCreateProfile(tab.profileName)
                WebViewCompat.setProfile(webView, tab.profileName)
                profile.cookieManager.setAcceptCookie(true)
                profile.cookieManager.setAcceptThirdPartyCookies(webView, prefBool("third_party", true))
            }.isSuccess
            if (!bound) isolationSupported = false
        }
        if (!isolationSupported) {
            runCatching {
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, prefBool("third_party", true))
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
        }
        applySettings(webView, tab)
        webView.addJavascriptInterface(PasswordBridge(), "TabVaultPasswords")

        webView.setFindListener { activeMatchOrdinal, numberOfMatches, isDoneCounting ->
            if (isDoneCounting) {
                findCount.text = if (numberOfMatches == 0) "0/0" else "${activeMatchOrdinal + 1}/$numberOfMatches"
            }
        }

        // Long-press link context menu
        webView.setOnLongClickListener {
            val hit = webView.hitTestResult
            val linkUrl = hit.extra
            if (!linkUrl.isNullOrBlank() && (hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                    hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
                    hit.type == WebView.HitTestResult.IMAGE_TYPE)
            ) {
                showLinkContextMenu(tab, linkUrl)
                true
            } else false
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                val pageHost = runCatching { Uri.parse(tab.url).host }.getOrNull()
                val blocked = prefBool("ad_block", true) && PrivacyEngine.isBlockedRequest(reqUrl, pageHost)
                DevToolsManager.logNetwork(tab.profileName, reqUrl, blocked)
                if (blocked) {
                    tab.blockedAdsCount++
                    tab.savedBytesEstimate += 18_000L
                    if (tab == currentTab) runOnUiThread { updateAdBlockBadge(tab) }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                var url = request.url.toString()
                if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("about:") || url.startsWith("file://")) {
                    if (prefBool("strip_params", true)) url = PrivacyEngine.stripTrackingParams(url)
                    if (prefBool("https_only", true) && url.startsWith("http://")) {
                        url = PrivacyEngine.upgradeToHttps(url)
                    }
                    if (url != request.url.toString()) {
                        view.loadUrl(url)
                        return true
                    }
                    return false
                }
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                tab.isLoading = true
                tab.url = url
                if (tab == currentTab) {
                    updateReloadIcon(true)
                    showCurrentUrl()
                    updateNavButtons()
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                tab.isLoading = false
                tab.url = url
                runScripts(view, tab, url)
                injectPasswordScript(view, url)
                // Google login belongs to the browser: a login in any tab
                // is saved to the vault and given to every other tab.
                val finishedHost = runCatching { Uri.parse(url).host }.getOrNull()
                if (isGoogleHost(finishedHost)) {
                    val cookies = profileCookies(tab.profileName)
                    if (cookies != null &&
                        AccountVault.harvestGoogleSession(this@MainActivity, cookies) > 0
                    ) {
                        syncGoogleToAllTabs()
                    }
                }
                if (url.startsWith("http") && !tab.isBurnAfterClose) recordHistory(tab.title, url)
                if (tab == currentTab) {
                    updateReloadIcon(false)
                    showCurrentUrl()
                    updateNavButtons()
                    updateAdBlockBadge(tab)
                }
                saveTabs()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                tab.loadProgress = newProgress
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

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                if (consoleMessage != null) {
                    DevToolsManager.logConsole(
                        tab.profileName,
                        consoleMessage.messageLevel().name,
                        consoleMessage.message() ?: "",
                        "${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}"
                    )
                }
                return super.onConsoleMessage(consoleMessage)
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val needed = mutableListOf<String>()
                for (resource in request.resources) {
                    when (resource) {
                        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> needed.add(Manifest.permission.RECORD_AUDIO)
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> needed.add(Manifest.permission.CAMERA)
                    }
                }
                val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                if (missing.isEmpty()) request.grant(request.resources)
                else {
                    pendingWebPermission = request
                    requestPermissions(missing.toTypedArray(), REQUEST_WEB)
                }
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                if (pendingWebPermission == request) pendingWebPermission = null
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    callback.invoke(origin, true, false)
                } else {
                    pendingGeoOrigin = origin
                    pendingGeoCallback = callback
                    requestPermissions(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                        REQUEST_GEO
                    )
                }
            }

            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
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
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(params.createIntent(), REQUEST_FILE)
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
                    ProfileStore.getInstance().getProfile(tab.profileName)?.cookieManager?.getCookie(url)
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
                        if (ok) "Download complete: $msg" else "Download paused: $msg",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        tab.webView = webView
        return webView
    }

    private fun showLinkContextMenu(tab: BrowserTab, url: String) {
        VaultTheme.showBottomSheet(this, title = "Link Options", subtitle = url) { container, dialog ->
            fun opt(icon: String, label: String, onClick: () -> Unit) {
                container.addView(VaultTheme.actionButton(this, "$icon  $label") {
                    dialog.dismiss(); onClick()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                })
            }
            opt("🛡", "Open in New Isolated Tab") { newTab(url = url) }
            opt("↗", "Open in Current Tab") { loadInTab(tab, url) }
            opt("📋", "Copy Link Address") {
                val cb = getSystemService(ClipboardManager::class.java)
                cb.setPrimaryClip(ClipData.newPlainText("url", PrivacyEngine.stripTrackingParams(url)))
                Toast.makeText(this, "Link copied", Toast.LENGTH_SHORT).show()
            }
            opt("⬇", "Download Link") {
                val fileName = URLUtil.guessFileName(url, null, null)
                FastDownloader.download(this, url, fileName, null, null, prefString("dl_connections", "4").toIntOrNull() ?: 4) { _, _ -> }
                Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun loadInTab(tab: BrowserTab, rawUrl: String) {
        val webView = ensureWebView(tab)
        applySettings(webView, tab)
        var url = rawUrl
        if (url != BrowserTab.HOME_URL && !url.startsWith("file://")) {
            if (prefBool("strip_params", true)) url = PrivacyEngine.stripTrackingParams(url)
            if (prefBool("https_only", true) && url.startsWith("http://")) url = PrivacyEngine.upgradeToHttps(url)
        }
        tab.url = url
        // Opening a Google page in any tab: hand it the browser's Google
        // session first, so it opens logged in without a fresh login.
        if (isolationSupported && isGoogleHost(
                runCatching { Uri.parse(url).host }.getOrNull()
            )
        ) {
            harvestGoogleFromAllTabs()
            profileCookies(tab.profileName)?.let { target ->
                target.setAcceptCookie(true)
                AccountVault.injectGoogleSession(this, target)
            }
        }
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
        if (tab == currentTab) {
            showCurrentUrl()
            updateNavButtons()
        }
        renderTabStrip()
    }

    private fun openAddress(input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        val url = when {
            text.startsWith("http://") || text.startsWith("https://") || text.startsWith("file://") -> text
            text.contains(".") && !text.contains(" ") -> "https://$text"
            else -> {
                val q = URLEncoder.encode(text, "UTF-8")
                when (prefString("search_engine", "Google")) {
                    "DuckDuckGo" -> "https://duckduckgo.com/?q=$q"
                    "Bing" -> "https://www.bing.com/search?q=$q"
                    "Brave" -> "https://search.brave.com/search?q=$q"
                    "Wikipedia" -> "https://en.wikipedia.org/wiki/Special:Search?search=$q"
                    "GitHub" -> "https://github.com/search?q=$q"
                    else -> "https://www.google.com/search?q=$q"
                }
            }
        }
        hideKeyboard()
        currentTab?.let { loadInTab(it, url) }
    }

    private fun showCurrentUrl() {
        val tab = currentTab ?: return
        val u = tab.webView?.url ?: tab.url
        val isHome = u == BrowserTab.HOME_URL || u.startsWith("https://home.isolated.browser")
        btnSiteInfo.text = when {
            isHome -> "🛡"
            u.startsWith("https://") -> "🔒"
            else -> "⚠"
        }
        if (addressBar.hasFocus()) return
        addressBar.setText(displayUrl(u))
    }

    private fun updateNavButtons() {
        val wv = currentTab?.webView
        btnBack.alpha = if (wv?.canGoBack() == true) 1f else 0.35f
        btnForward.alpha = if (wv?.canGoForward() == true) 1f else 0.35f
    }

    private fun updateReloadIcon(loading: Boolean) {
        btnReload.text = if (loading) "✕" else "↻"
        btnReload.setTextColor(if (loading) VaultTheme.DANGER else VaultTheme.accentColor())
    }

    private fun updateAdBlockBadge(tab: BrowserTab) {
        if (tab.blockedAdsCount > 0 && prefBool("ad_block", true)) {
            adBlockBadge.visibility = View.VISIBLE
            adBlockBadge.text = "🛡 ${tab.blockedAdsCount}"
        } else {
            adBlockBadge.visibility = View.GONE
        }
    }

    private fun displayUrl(url: String): String =
        if (url == BrowserTab.HOME_URL || url.startsWith("https://home.isolated.browser")) "" else url

    // ------------------------------------------------------------------ Persistence

    private fun jsonList(key: String): JSONArray {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(key, "[]")
        return runCatching { JSONArray(raw) }.getOrDefault(JSONArray())
    }

    private fun recordHistory(title: String, url: String) {
        val history = jsonList(KEY_HISTORY)
        if (history.length() > 0 && history.optJSONObject(0)?.optString("url") == url) return
        val next = JSONArray()
        next.put(JSONObject().put("title", title).put("url", url).put("time", System.currentTimeMillis()))
        for (i in 0 until minOf(history.length(), 299)) next.put(history.get(i))
        setPref(KEY_HISTORY, next.toString())
    }

    private fun saveTabs() {
        val array = JSONArray()
        for (tab in tabs) {
            if (tab.sharedProfile || tab.isBurnAfterClose || tab.isVaultTab) continue
            array.put(
                JSONObject()
                    .put("profile", tab.profileName)
                    .put("title", tab.title)
                    .put("name", tab.name)
                    .put("url", tab.url)
                    .put("pinned", tab.isPinned)
                    .put("colorTag", tab.colorTag)
                    .put("category", tab.category)
                    .put("ua", tab.userAgentMode)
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
                val tab = BrowserTab(
                    profileName = item.getString("profile"),
                    title = item.optString("title", "New tab"),
                    name = item.optString("name", ""),
                    url = item.optString("url", BrowserTab.HOME_URL),
                    isPinned = item.optBoolean("pinned", false),
                    colorTag = item.optInt("colorTag", 0),
                    category = item.optString("category", "General"),
                    userAgentMode = item.optString("ua", "Default")
                )
                tabs.add(tab)
            }
            currentIndex = prefs.getInt(KEY_CURRENT, 0)
        }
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

    // ------------------------------------------------------------------ Interactive Vault Home Page

    private fun homePageHtml(): String {
        val accentHex = String.format("#%06X", 0xFFFFFF and VaultTheme.accentColor())
        val searchAction = when (prefString("search_engine", "Google")) {
            "DuckDuckGo" -> "https://duckduckgo.com/"
            "Bing" -> "https://www.bing.com/search"
            "Brave" -> "https://search.brave.com/search"
            else -> "https://www.google.com/search"
        }
        return """
        <!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1">
        <style>
          :root{--acc:$accentHex;}
          *{box-sizing:border-box}
          body{background:radial-gradient(120% 90% at 50% 0%,#17303A 0%,#0D0F14 55%);color:#F2F5F9;font-family:-apple-system,BlinkMacSystemFont,sans-serif;
               margin:0;padding:36px 20px;text-align:center;animation:fadeIn .35s ease}
          @keyframes fadeIn{from{opacity:0;transform:translateY(10px)}to{opacity:1;transform:none}}
          .badge{display:inline-block;padding:5px 12px;border-radius:999px;background:#161922;
                 border:1px solid #2E3548;color:var(--acc);font-size:11px;font-weight:700;letter-spacing:.6px;margin-bottom:14px}
          h1{font-size:38px;margin:0 0 6px;letter-spacing:-1px;background:linear-gradient(90deg,#F2F5F9,var(--acc));-webkit-background-clip:text;background-clip:text;color:transparent}
          #clock{font-size:13px;color:#8E99AA;margin-bottom:22px}
          form{margin:0 auto 26px;max-width:480px;display:flex;background:#161922;border:1px solid #2E3548;border-radius:999px;padding:4px}
          input{flex:1;padding:11px 16px;border:0;background:transparent;color:#F2F5F9;font-size:15px;outline:none}
          button{padding:10px 20px;border:0;border-radius:999px;background:var(--acc);color:#0D0F14;font-size:14px;font-weight:700}
          .grid{display:grid;grid-template-columns:repeat(4,1fr);gap:10px;max-width:480px;margin:0 auto}
          .tile{display:flex;flex-direction:column;align-items:center;padding:16px 6px;background:rgba(32,37,50,.72);backdrop-filter:blur(8px);
                border:1px solid rgba(72,245,226,.22);border-radius:18px;box-shadow:0 8px 24px rgba(0,0,0,.35);text-decoration:none;color:#F2F5F9;font-size:12px;
                transition:transform .15s}
          .tile:active{transform:scale(.94)}
          .ico{font-size:20px;margin-bottom:6px}
          .foot{margin-top:34px;font-size:11.5px;color:#8E99AA}
        </style></head><body>
        <div class="badge">🛡 ISOLATED VAULT SANDBOX</div>
        <h1>TabVault</h1>
        <div id="clock"></div>
        <form action="$searchAction">
          <input name="q" placeholder="Search ${prefString("search_engine", "Google")}..." autocomplete="off">
          <button type="submit">Go</button>
        </form>
        <div class="grid">
          <a class="tile" href="https://www.google.com"><span class="ico">🔍</span>Google</a>
          <a class="tile" href="https://accounts.google.com"><span class="ico">👤</span>Account</a>
          <a class="tile" href="https://www.youtube.com"><span class="ico">▶</span>YouTube</a>
          <a class="tile" href="https://github.com"><span class="ico">💻</span>GitHub</a>
          <a class="tile" href="https://mail.google.com"><span class="ico">✉</span>Gmail</a>
          <a class="tile" href="https://en.wikipedia.org"><span class="ico">📚</span>Wiki</a>
          <a class="tile" href="https://duckduckgo.com"><span class="ico">🦆</span>DDG</a>
          <a class="tile" href="https://news.ycombinator.com"><span class="ico">⚡</span>HN</a>
        </div>
        <div class="foot">Every tab isolated. Google accounts and passwords safe in your vault.<br>TabVault 1.0.6 &bull; Riad Developer</div>
        <script>
          function tick(){var d=new Date();document.getElementById('clock').textContent=d.toLocaleTimeString([],{hour:'2-digit',minute:'2-digit'})+' • '+d.toDateString();}
          tick();setInterval(tick,15000);
        </script>
        </body></html>
        """.trimIndent()
    }

    // ------------------------------------------------------------------ Misc & Lifecycle

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search...")
        }
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_VOICE)
        }.onFailure {
            Toast.makeText(this, "Voice input unavailable on this device", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showIsolationWarning() {
        if (isFinishing || isDestroyed) return
        VaultTheme.showCenterDialog(
            this,
            title = "Tab Isolation Unavailable",
            subtitle = "This device's Android System WebView is too old for separate tab profiles. Only one tab is allowed until WebView is updated."
        ) { container, dialog ->
            container.addView(VaultTheme.actionButton(this, "Understood", primary = true) { dialog.dismiss() })
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(addressBar.windowToken, 0)
        addressBar.clearFocus()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }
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
        if (requestCode == REQUEST_VOICE) {
            if (resultCode == RESULT_OK) {
                val matches = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                val query = matches?.firstOrNull()
                if (!query.isNullOrBlank()) openAddress(query)
            }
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
        if (autocompletePanel.visibility == View.VISIBLE) {
            autocompletePanel.visibility = View.GONE
            return
        }
        if (findBar.visibility == View.VISIBLE) {
            closeFindBar()
            return
        }
        if (isFullscreen) {
            toggleFullscreen(false)
            return
        }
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
        TtsReaderManager.shutdown()
        saveTabs()
        tabs.forEach { it.webView?.destroy() }
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "browser"
        private const val KEY_TABS = "tabs"
        private const val KEY_CURRENT = "current"
        private const val KEY_SCRIPTS = "scripts"
        private const val KEY_EXTENSIONS = "extensions"
        private const val KEY_HISTORY = "history"
        private const val KEY_BOOKMARKS = "bookmarks"
        private const val KEY_SPEED_DIAL = "speed_dial"
        private const val REQUEST_FILE = 1001
        private const val REQUEST_WEB = 1002
        private const val REQUEST_GEO = 1003
        private const val REQUEST_NOTIF = 1004
        private const val REQUEST_EXT = 1005
        private const val REQUEST_VOICE = 1006
    }
}
