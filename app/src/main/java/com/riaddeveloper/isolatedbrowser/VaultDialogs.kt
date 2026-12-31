package com.riaddeveloper.isolatedbrowser

import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.print.PrintAttributes
import android.print.PrintManager
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.ProfileStore
import com.riaddeveloper.isolatedbrowser.VaultTheme.animateEntrance
import com.riaddeveloper.isolatedbrowser.VaultTheme.attachBounce
import com.riaddeveloper.isolatedbrowser.VaultTheme.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * All custom-styled, animated Vault dialogs and bottom sheets.
 */
object VaultDialogs {

    // ------------------------------------------------------------------ Site Info & Vault Inspector
    fun showSiteInfoSheet(
        activity: Activity,
        tab: BrowserTab,
        isolationSupported: Boolean,
        adBlockEnabled: Boolean,
        onToggleDesktop: () -> Unit,
        onToggleWhitelist: (String) -> Unit,
        onSelectUserAgent: () -> Unit,
        onEditCustomCss: () -> Unit,
        onClearTabData: () -> Unit,
        onOpenCookieInspector: () -> Unit
    ) {
        val host = runCatching { Uri.parse(tab.url).host ?: "" }.getOrDefault("")
        val isHttps = tab.url.startsWith("https://")
        val isHome = tab.url == BrowserTab.HOME_URL || tab.url.startsWith("https://home.isolated.browser")

        VaultTheme.showBottomSheet(
            activity,
            title = if (isHome) "TabVault Home" else host.ifBlank { "Page Info" },
            subtitle = "Profile: ${tab.profileName} • ${if (isolationSupported) "Isolated Vault" else "Shared"}"
        ) { container, dialog ->
            // Security badge card
            val statusCard = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = VaultTheme.roundedBg(activity, VaultTheme.SURFACE_LIGHT, 14, VaultTheme.BORDER, 1)
                setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 12) }
            }
            statusCard.addView(TextView(activity).apply {
                text = when {
                    isHome -> "🛡"
                    isHttps -> "🔒"
                    else -> "⚠"
                }
                textSize = 22f
                setPadding(0, 0, dp(activity, 12), 0)
            })
            val statusTexts = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            statusTexts.addView(TextView(activity).apply {
                text = when {
                    isHome -> "TabVault Local Sandbox"
                    isHttps -> "Connection is Encrypted (HTTPS)"
                    else -> "Unencrypted Connection (HTTP)"
                }
                textSize = 14.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(
                    when {
                        isHome || isHttps -> VaultTheme.SUCCESS
                        else -> VaultTheme.WARNING
                    }
                )
            })
            statusTexts.addView(TextView(activity).apply {
                text = "Blocked ${tab.blockedAdsCount} trackers • Saved ~${FastDownloader.formatBytes(tab.savedBytesEstimate)}"
                textSize = 12f
                setTextColor(VaultTheme.TEXT_DIM)
            })
            statusCard.addView(statusTexts)
            container.addView(statusCard)

            val suspicious = PrivacyEngine.suspiciousReason(tab.url)
            if (suspicious != null) {
                container.addView(TextView(activity).apply {
                    text = "⚠ Security Notice: $suspicious"
                    textSize = 12.5f
                    setTextColor(VaultTheme.WARNING)
                    background = VaultTheme.roundedBg(activity, 0x22FFB74D, 12, 0x55FFB74D, 1)
                    setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(activity, 12) }
                })
            }

            fun rowAction(icon: String, label: String, value: String = "", danger: Boolean = false, onClick: () -> Unit) {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = VaultTheme.rippleRoundedBg(activity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(activity, 8) }
                    attachBounce()
                    setOnClickListener { dialog.dismiss(); onClick() }
                }
                row.addView(TextView(activity).apply {
                    text = icon; textSize = 16f; setPadding(0, 0, dp(activity, 12), 0)
                })
                row.addView(TextView(activity).apply {
                    text = label; textSize = 14f
                    setTextColor(if (danger) VaultTheme.DANGER else VaultTheme.TEXT)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                if (value.isNotEmpty()) {
                    row.addView(TextView(activity).apply {
                        text = value; textSize = 12.5f; setTextColor(VaultTheme.accentColor())
                    })
                }
                container.addView(row)
            }

            if (host.isNotBlank() && adBlockEnabled) {
                val whitelisted = PrivacyEngine.whitelistedHosts.contains(host.lowercase())
                rowAction(
                    "🛡",
                    if (whitelisted) "Ad-Block paused on $host" else "Ad-Block active on $host",
                    if (whitelisted) "Enable" else "Pause"
                ) { onToggleWhitelist(host) }
            }
            rowAction("🖥", "User-Agent Profile", tab.userAgentMode) { onSelectUserAgent() }
            rowAction("💻", "Toggle Desktop Site", "") { onToggleDesktop() }
            rowAction("🎨", "Custom CSS for this Tab", if (tab.customCss.isNotBlank()) "Active" else "None") {
                onEditCustomCss()
            }
            rowAction("🍪", "Cookies & Storage Inspector", "Edit") { onOpenCookieInspector() }
            rowAction("🧹", "Wipe This Tab's Data", "Cookies & Cache", danger = true) { onClearTabData() }
        }
    }

    // ------------------------------------------------------------------ Cookie & Storage Inspector
    fun showCookieStorageInspector(
        activity: Activity,
        tab: BrowserTab,
        isolationSupported: Boolean
    ) {
        val url = tab.url
        val webView = tab.webView
        val cookieMgr = runCatching {
            if (isolationSupported) ProfileStore.getInstance().getProfile(tab.profileName)?.cookieManager
            else CookieManager.getInstance()
        }.getOrNull()

        VaultTheme.showBottomSheet(
            activity,
            title = "Cookies & Storage",
            subtitle = "Live session data inside ${tab.profileName}"
        ) { container, dialog ->
            // Cookies section
            container.addView(TextView(activity).apply {
                text = "COOKIES"
                textSize = 11.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(VaultTheme.accentColor())
                setPadding(0, 0, 0, dp(activity, 6))
            })

            val rawCookies = runCatching { cookieMgr?.getCookie(url) }.getOrNull().orEmpty()
            if (rawCookies.isBlank()) {
                container.addView(TextView(activity).apply {
                    text = "No cookies for this URL."
                    textSize = 13f
                    setTextColor(VaultTheme.TEXT_DIM)
                    setPadding(0, 0, 0, dp(activity, 12))
                })
            } else {
                val pairs = rawCookies.split(";").map { it.trim() }.filter { it.isNotEmpty() }
                for (pair in pairs.take(25)) {
                    val key = pair.substringBefore("=")
                    val value = pair.substringAfter("=", "")
                    val card = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = VaultTheme.roundedBg(activity, VaultTheme.SURFACE_LIGHT, 10, VaultTheme.BORDER, 1)
                        setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(activity, 6) }
                    }
                    card.addView(TextView(activity).apply {
                        text = key
                        textSize = 13f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(VaultTheme.TEXT)
                    })
                    card.addView(TextView(activity).apply {
                        text = value
                        textSize = 11.5f
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                        setTextColor(VaultTheme.TEXT_DIM)
                    })
                    container.addView(card)
                }
            }

            // LocalStorage live section
            container.addView(TextView(activity).apply {
                text = "LOCAL STORAGE"
                textSize = 11.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(VaultTheme.accentColor())
                setPadding(0, dp(activity, 10), 0, dp(activity, 6))
            })

            val lsContainer = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            container.addView(lsContainer)

            if (webView != null && url.startsWith("http")) {
                webView.evaluateJavascript(
                    "(function(){var o={};for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i);o[k]=localStorage.getItem(k);}return JSON.stringify(o);})();"
                ) { rawJson ->
                    val clean = rawJson?.removeSurrounding("\"")
                        ?.replace("\\\"", "\"")
                        ?.replace("\\\\", "\\") ?: "{}"
                    val obj = runCatching { JSONObject(clean) }.getOrNull()
                    if (obj == null || obj.length() == 0) {
                        lsContainer.addView(TextView(activity).apply {
                            text = "localStorage is empty."
                            textSize = 13f
                            setTextColor(VaultTheme.TEXT_DIM)
                        })
                    } else {
                        val keys = obj.keys()
                        var count = 0
                        while (keys.hasNext() && count < 25) {
                            val k = keys.next()
                            val v = obj.optString(k)
                            count++
                            val row = LinearLayout(activity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                background = VaultTheme.roundedBg(activity, VaultTheme.SURFACE_LIGHT, 10, VaultTheme.BORDER, 1)
                                setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 10), dp(activity, 8))
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { bottomMargin = dp(activity, 6) }
                            }
                            val texts = LinearLayout(activity).apply {
                                orientation = LinearLayout.VERTICAL
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            }
                            texts.addView(TextView(activity).apply {
                                text = k; textSize = 13f; setTypeface(typeface, Typeface.BOLD); setTextColor(VaultTheme.TEXT)
                            })
                            texts.addView(TextView(activity).apply {
                                text = v; textSize = 11.5f; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                                setTextColor(VaultTheme.TEXT_DIM)
                            })
                            row.addView(texts)
                            row.addView(TextView(activity).apply {
                                text = "🗑"
                                textSize = 14f
                                setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 4), dp(activity, 4))
                                setOnClickListener {
                                    val safeKey = k.replace("'", "\\'")
                                    webView.evaluateJavascript("localStorage.removeItem('$safeKey');", null)
                                    lsContainer.removeView(row)
                                    Toast.makeText(activity, "Removed $k", Toast.LENGTH_SHORT).show()
                                }
                            })
                            lsContainer.addView(row)
                        }
                    }
                }
            }

            val btnRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(activity, 14), 0, 0)
            }
            btnRow.addView(VaultTheme.actionButton(activity, "Clear Cookies", danger = true) {
                cookieMgr?.removeAllCookies(null)
                cookieMgr?.flush()
                Toast.makeText(activity, "Cookies cleared for this tab", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(activity, 8)
                }
            })
            btnRow.addView(VaultTheme.actionButton(activity, "Clear LocalStorage", danger = true) {
                webView?.evaluateJavascript("localStorage.clear();sessionStorage.clear();", null)
                Toast.makeText(activity, "Storage cleared", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(btnRow)
        }
    }

    // ------------------------------------------------------------------ DevTools Suite
    fun showDevToolsSheet(activity: Activity, tab: BrowserTab) {
        val webView = tab.webView ?: return
        var activeSection = 0 // 0=Console, 1=Network, 2=Source

        VaultTheme.showBottomSheet(
            activity,
            title = "DevTools",
            subtitle = "Console REPL • Network Logger • DOM Source",
            maxHeightFraction = 0.88f
        ) { container, dialog ->
            val tabRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 12) }
            }
            val body = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

            fun renderSection() {
                body.removeAllViews()
                tabRow.removeAllViews()
                listOf("Console", "Network", "Source").forEachIndexed { idx, label ->
                    tabRow.addView(VaultTheme.chipButton(activity, label, activeSection == idx) {
                        activeSection = idx
                        renderSection()
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = dp(activity, 8) }
                    })
                }

                when (activeSection) {
                    0 -> {
                        // Interactive JS REPL
                        val replRow = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(activity, 10) }
                        }
                        val jsInput = VaultTheme.styledInput(activity, "Run JS (e.g. document.title)").apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                marginEnd = dp(activity, 8)
                            }
                        }
                        replRow.addView(jsInput)
                        replRow.addView(VaultTheme.actionButton(activity, "Run", primary = true) {
                            val code = jsInput.text.toString().trim()
                            if (code.isNotEmpty()) {
                                DevToolsManager.logConsole(tab.profileName, "IN", "> $code")
                                webView.evaluateJavascript(code) { res ->
                                    DevToolsManager.logConsole(tab.profileName, "OUT", res ?: "undefined")
                                    renderSection()
                                }
                            }
                        })
                        body.addView(replRow)

                        val logs = DevToolsManager.getConsoleLogs(tab.profileName).reversed()
                        if (logs.isEmpty()) {
                            body.addView(TextView(activity).apply {
                                text = "No console output yet."
                                setTextColor(VaultTheme.TEXT_DIM)
                                textSize = 13f
                            })
                        } else {
                            body.addView(VaultTheme.actionButton(activity, "Clear Console") {
                                DevToolsManager.clearConsole(tab.profileName)
                                renderSection()
                            }.apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { bottomMargin = dp(activity, 8) }
                            })
                            for (entry in logs.take(60)) {
                                val color = when (entry.level) {
                                    "ERROR" -> VaultTheme.DANGER
                                    "WARN" -> VaultTheme.WARNING
                                    "OUT" -> VaultTheme.accentColor()
                                    else -> VaultTheme.TEXT
                                }
                                body.addView(TextView(activity).apply {
                                    text = "[${entry.time}] ${entry.level}: ${entry.message}"
                                    textSize = 12f
                                    typeface = Typeface.MONOSPACE
                                    setTextColor(color)
                                    background = VaultTheme.roundedBg(activity, VaultTheme.SURFACE_LIGHT, 8)
                                    setPadding(dp(activity, 10), dp(activity, 6), dp(activity, 10), dp(activity, 6))
                                    layoutParams = LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                                    ).apply { bottomMargin = dp(activity, 5) }
                                })
                            }
                        }
                    }
                    1 -> {
                        val reqs = DevToolsManager.getNetworkLogs(tab.profileName).reversed()
                        if (reqs.isEmpty()) {
                            body.addView(TextView(activity).apply {
                                text = "No network requests captured yet."
                                setTextColor(VaultTheme.TEXT_DIM)
                                textSize = 13f
                            })
                        } else {
                            body.addView(VaultTheme.actionButton(activity, "Clear Network Log") {
                                DevToolsManager.clearNetwork(tab.profileName)
                                renderSection()
                            }.apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { bottomMargin = dp(activity, 8) }
                            })
                            for (req in reqs.take(80)) {
                                body.addView(TextView(activity).apply {
                                    val tag = if (req.blocked) "BLOCKED" else req.resourceType
                                    text = "[$tag] ${req.url}"
                                    textSize = 11.5f
                                    maxLines = 2
                                    ellipsize = TextUtils.TruncateAt.END
                                    setTextColor(if (req.blocked) VaultTheme.DANGER else VaultTheme.TEXT)
                                    background = VaultTheme.roundedBg(activity, VaultTheme.SURFACE_LIGHT, 8)
                                    setPadding(dp(activity, 10), dp(activity, 6), dp(activity, 10), dp(activity, 6))
                                    layoutParams = LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                                    ).apply { bottomMargin = dp(activity, 5) }
                                })
                            }
                        }
                    }
                    2 -> {
                        val toolsRow = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(activity, 10) }
                        }
                        toolsRow.addView(VaultTheme.actionButton(activity, "🎯 Element Hider", primary = true) {
                            dialog.dismiss()
                            webView.evaluateJavascript(DevToolsManager.elementPickerScript(), null)
                            Toast.makeText(activity, "Tap any element on page to hide it", Toast.LENGTH_SHORT).show()
                        }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                marginEnd = dp(activity, 8)
                            }
                        })
                        val srcView = TextView(activity).apply {
                            text = "Loading HTML source..."
                            textSize = 11.5f
                            typeface = Typeface.MONOSPACE
                            setTextColor(VaultTheme.TEXT)
                            setTextIsSelectable(true)
                            background = VaultTheme.roundedBg(activity, VaultTheme.SURFACE_LIGHT, 10)
                            setPadding(dp(activity, 10), dp(activity, 10), dp(activity, 10), dp(activity, 10))
                        }
                        toolsRow.addView(VaultTheme.actionButton(activity, "📋 Copy HTML") {
                            val cb = activity.getSystemService(ClipboardManager::class.java)
                            cb.setPrimaryClip(ClipData.newPlainText("html", srcView.text))
                            Toast.makeText(activity, "HTML copied", Toast.LENGTH_SHORT).show()
                        }.apply {
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        body.addView(toolsRow)
                        body.addView(srcView)

                        webView.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                            val html = raw?.removeSurrounding("\"")
                                ?.replace("\\u003C", "<")
                                ?.replace("\\u003E", ">")
                                ?.replace("\\n", "\n")
                                ?.replace("\\t", "  ")
                                ?.replace("\\\"", "\"")
                                ?.take(20000) ?: ""
                            srcView.text = html.ifBlank { "(Empty document)" }
                        }
                    }
                }
            }

            container.addView(tabRow)
            container.addView(body)
            renderSection()
        }
    }

    // ------------------------------------------------------------------ Download Manager
    fun showDownloadManagerSheet(activity: Activity) {
        lateinit var containerRef: LinearLayout
        lateinit var listener: () -> Unit

        val dialog = VaultTheme.showBottomSheet(
            activity,
            title = "Downloads",
            subtitle = "Parallel multi-connection engine with resume"
        ) { container, _ ->
            containerRef = container
        }

        fun render() {
            if (!dialog.isShowing) return
            containerRef.removeAllViews()
            val list = FastDownloader.items
            if (list.isEmpty()) {
                containerRef.addView(TextView(activity).apply {
                    text = "No downloads yet.\nFiles you download will appear here with live speed & resume controls."
                    textSize = 13.5f
                    setTextColor(VaultTheme.TEXT_DIM)
                    gravity = Gravity.CENTER
                    setPadding(dp(activity, 12), dp(activity, 28), dp(activity, 12), dp(activity, 28))
                })
                return
            }

            for (item in list) {
                val card = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = VaultTheme.roundedBg(activity, VaultTheme.SURFACE_LIGHT, 14, VaultTheme.BORDER, 1)
                    setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(activity, 10) }
                }
                card.addView(TextView(activity).apply {
                    text = item.fileName
                    textSize = 14.5f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(VaultTheme.TEXT)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })

                val statusText = when (item.status) {
                    FastDownloader.Status.DOWNLOADING ->
                        "${item.progress}% • ${FastDownloader.formatBytes(item.downloadedBytes)}" +
                            (if (item.totalBytes > 0) " / ${FastDownloader.formatBytes(item.totalBytes)}" else "") +
                            " • ${FastDownloader.formatBytes(item.speedBps)}/s"
                    FastDownloader.Status.PAUSED -> "Paused at ${item.progress}%"
                    FastDownloader.Status.COMPLETED -> "Completed • ${FastDownloader.formatBytes(item.downloadedBytes)}"
                    FastDownloader.Status.FAILED -> "Failed: ${item.errorMessage}"
                    FastDownloader.Status.CANCELLED -> "Cancelled"
                }
                card.addView(TextView(activity).apply {
                    text = statusText
                    textSize = 12f
                    setTextColor(
                        when (item.status) {
                            FastDownloader.Status.COMPLETED -> VaultTheme.SUCCESS
                            FastDownloader.Status.FAILED -> VaultTheme.DANGER
                            else -> VaultTheme.TEXT_DIM
                        }
                    )
                    setPadding(0, dp(activity, 4), 0, dp(activity, 8))
                })

                if (item.status == FastDownloader.Status.DOWNLOADING || item.status == FastDownloader.Status.PAUSED) {
                    val pb = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                        max = 100
                        progress = item.progress
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 6)
                        ).apply { bottomMargin = dp(activity, 8) }
                    }
                    card.addView(pb)
                }

                val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                when (item.status) {
                    FastDownloader.Status.DOWNLOADING -> {
                        actions.addView(VaultTheme.chipButton(activity, "Pause") {
                            FastDownloader.pauseOrCancel(item)
                        }.apply {
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { marginEnd = dp(activity, 8) }
                        })
                    }
                    FastDownloader.Status.PAUSED, FastDownloader.Status.FAILED -> {
                        actions.addView(VaultTheme.chipButton(activity, "Resume", selected = true) {
                            FastDownloader.resume(activity, item)
                        }.apply {
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { marginEnd = dp(activity, 8) }
                        })
                    }
                    FastDownloader.Status.COMPLETED -> {
                        if (item.savedUri != null) {
                            actions.addView(VaultTheme.chipButton(activity, "Open", selected = true) {
                                runCatching {
                                    val i = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(item.savedUri, "*/*")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    activity.startActivity(Intent.createChooser(i, "Open file"))
                                }.onFailure {
                                    Toast.makeText(activity, "Saved in Downloads/${item.fileName}", Toast.LENGTH_SHORT).show()
                                }
                            }.apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply { marginEnd = dp(activity, 8) }
                            })
                        }
                    }
                    else -> {}
                }
                actions.addView(VaultTheme.chipButton(activity, "Remove") {
                    FastDownloader.removeItem(activity, item)
                })
                card.addView(actions)
                containerRef.addView(card)
            }
        }

        listener = { activity.runOnUiThread { render() } }
        FastDownloader.addListener(listener)
        dialog.setOnDismissListener { FastDownloader.removeListener(listener) }
        render()
    }

    // ------------------------------------------------------------------ QR Code Share Dialog
    fun showQrCodeDialog(activity: Activity, title: String, url: String) {
        val bmp: Bitmap? = DevToolsManager.generateQrBitmap(url, 520)
        VaultTheme.showCenterDialog(
            activity,
            title = "QR Code",
            subtitle = title.ifBlank { url }
        ) { container, dialog ->
            if (bmp != null) {
                val img = ImageView(activity).apply {
                    setImageBitmap(bmp)
                    setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12))
                    background = VaultTheme.roundedBg(activity, 0xFFFFFFFF.toInt(), 16)
                    layoutParams = LinearLayout.LayoutParams(dp(activity, 220), dp(activity, 220)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        bottomMargin = dp(activity, 14)
                    }
                }
                container.addView(img)
            }
            container.addView(TextView(activity).apply {
                text = url
                textSize = 12f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setTextColor(VaultTheme.TEXT_DIM)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 14) }
            })
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(VaultTheme.actionButton(activity, "Copy URL", primary = true) {
                val cb = activity.getSystemService(ClipboardManager::class.java)
                cb.setPrimaryClip(ClipData.newPlainText("url", url))
                Toast.makeText(activity, "URL copied", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(activity, 8)
                }
            })
            row.addView(VaultTheme.actionButton(activity, "Close") { dialog.dismiss() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    // ------------------------------------------------------------------ Calculator Tool
    fun showCalculatorDialog(activity: Activity) {
        VaultTheme.showCenterDialog(activity, title = "Vault Calculator", subtitle = "Quick math while browsing") { container, _ ->
            var expr = ""
            val display = TextView(activity).apply {
                text = "0"
                textSize = 28f
                gravity = Gravity.END
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(VaultTheme.TEXT)
                background = VaultTheme.roundedBg(activity, VaultTheme.SURFACE_ELEVATED, 12, VaultTheme.BORDER, 1)
                setPadding(dp(activity, 14), dp(activity, 14), dp(activity, 14), dp(activity, 14))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 12) }
            }
            container.addView(display)

            fun evalSimple(s: String): String {
                return runCatching {
                    val clean = s.replace("×", "*").replace("÷", "/")
                    val tokens = Regex("(?<=[+\\-*/])|(?=[+\\-*/])").split(clean).filter { it.isNotBlank() }
                    if (tokens.isEmpty()) return "0"
                    var acc = tokens[0].toDouble()
                    var i = 1
                    while (i + 1 < tokens.size) {
                        val op = tokens[i]
                        val rhs = tokens[i + 1].toDouble()
                        acc = when (op) {
                            "+" -> acc + rhs
                            "-" -> acc - rhs
                            "*" -> acc * rhs
                            "/" -> if (rhs == 0.0) Double.NaN else acc / rhs
                            else -> acc
                        }
                        i += 2
                    }
                    if (acc.isNaN()) "Error"
                    else if (acc == acc.toLong().toDouble()) acc.toLong().toString()
                    else String.format(Locale.US, "%.4f", acc).trimEnd('0').trimEnd('.')
                }.getOrDefault("Error")
            }

            val rows = listOf(
                listOf("C", "⌫", "÷", "×"),
                listOf("7", "8", "9", "-"),
                listOf("4", "5", "6", "+"),
                listOf("1", "2", "3", "="),
                listOf("0", ".", "00", "Copy")
            )
            for (r in rows) {
                val line = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(activity, 6) }
                }
                for (key in r) {
                    val isOp = key in listOf("÷", "×", "-", "+", "=")
                    val btn = VaultTheme.actionButton(
                        activity,
                        key,
                        primary = key == "=",
                        danger = key == "C"
                    ) {
                        when (key) {
                            "C" -> { expr = ""; display.text = "0" }
                            "⌫" -> { expr = expr.dropLast(1); display.text = expr.ifEmpty { "0" } }
                            "=" -> { expr = evalSimple(expr); display.text = expr }
                            "Copy" -> {
                                val cb = activity.getSystemService(ClipboardManager::class.java)
                                cb.setPrimaryClip(ClipData.newPlainText("calc", display.text))
                                Toast.makeText(activity, "Copied ${display.text}", Toast.LENGTH_SHORT).show()
                            }
                            else -> {
                                expr += key
                                display.text = expr
                            }
                        }
                    }.apply {
                        if (isOp && key != "=") setTextColor(VaultTheme.accentColor())
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = dp(activity, 4)
                        }
                    }
                    line.addView(btn)
                }
                container.addView(line)
            }
        }
    }

    // ------------------------------------------------------------------ Scratchpad Notes
    fun showScratchpadDialog(activity: Activity, prefsKey: String = "vault_notes") {
        val prefs = activity.getSharedPreferences("browser", Context.MODE_PRIVATE)
        val saved = prefs.getString(prefsKey, "") ?: ""
        VaultTheme.showCenterDialog(activity, title = "Quick Scratchpad", subtitle = "Private local notes (auto-saved)") { container, dialog ->
            val input = VaultTheme.styledInput(activity, "Write links, ideas, or snippets...", saved, singleLine = false).apply {
                minLines = 7
                gravity = Gravity.TOP or Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 12) }
            }
            container.addView(input)
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(VaultTheme.actionButton(activity, "Save", primary = true) {
                prefs.edit().putString(prefsKey, input.text.toString()).apply()
                Toast.makeText(activity, "Notes saved", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(activity, 8)
                }
            })
            row.addView(VaultTheme.actionButton(activity, "Copy All") {
                val cb = activity.getSystemService(ClipboardManager::class.java)
                cb.setPrimaryClip(ClipData.newPlainText("notes", input.text))
                Toast.makeText(activity, "Copied", Toast.LENGTH_SHORT).show()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            container.addView(row)
        }
    }

    // ------------------------------------------------------------------ Night Light Slider
    fun showNightLightDialog(activity: Activity, currentAlpha: Int, onChange: (Int) -> Unit) {
        VaultTheme.showCenterDialog(activity, title = "Night Light Filter", subtitle = "Reduces blue light for comfortable night reading") { container, dialog ->
            val label = TextView(activity).apply {
                text = if (currentAlpha == 0) "Off" else "Warmth: ${(currentAlpha * 100 / 140)}%"
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(VaultTheme.accentColor())
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 10) }
            }
            container.addView(label)
            val seek = SeekBar(activity).apply {
                max = 140
                progress = currentAlpha
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                        label.text = if (p == 0) "Off" else "Warmth: ${(p * 100 / 140)}%"
                        onChange(p)
                    }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 14) }
            }
            container.addView(seek)
            container.addView(VaultTheme.actionButton(activity, "Done", primary = true) { dialog.dismiss() })
        }
    }

    // ------------------------------------------------------------------ Translate Language Picker
    fun showTranslateDialog(activity: Activity, onSelectLang: (String) -> Unit) {
        val langs = listOf(
            "bn" to "Bengali (বাংলা)",
            "en" to "English",
            "hi" to "Hindi (हिन्दी)",
            "ar" to "Arabic (العربية)",
            "es" to "Spanish (Español)",
            "fr" to "French (Français)",
            "de" to "German (Deutsch)",
            "ja" to "Japanese (日本語)",
            "zh-CN" to "Chinese (中文)"
        )
        VaultTheme.showBottomSheet(activity, title = "Translate Page", subtitle = "Choose target language") { container, dialog ->
            for ((code, name) in langs) {
                container.addView(TextView(activity).apply {
                    text = name
                    textSize = 15f
                    setTextColor(VaultTheme.TEXT)
                    background = VaultTheme.rippleRoundedBg(activity, VaultTheme.SURFACE_LIGHT, 12, VaultTheme.BORDER, 1)
                    setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 12))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(activity, 8) }
                    attachBounce()
                    setOnClickListener { dialog.dismiss(); onSelectLang(code) }
                })
            }
        }
    }

    // ------------------------------------------------------------------ Save PDF & Screenshot
    fun savePageAsPdf(activity: Activity, webView: WebView, title: String) {
        runCatching {
            val printManager = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val jobName = "TabVault_${title.replace(Regex("[^a-zA-Z0-9_]"), "_").take(30)}"
            val adapter = webView.createPrintDocumentAdapter(jobName)
            printManager.print(jobName, adapter, PrintAttributes.Builder().build())
        }.onFailure {
            Toast.makeText(activity, "PDF export unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    fun captureScreenshot(activity: Activity, webView: WebView, title: String) {
        runCatching {
            val w = webView.width.coerceAtLeast(1)
            val h = webView.height.coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            webView.draw(canvas)
            val file = File(activity.cacheDir, "screenshot_${System.currentTimeMillis()}.png")
            file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                activity, "${activity.packageName}.fileprovider", file
            )
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(Intent.createChooser(share, "Save or Share Screenshot"))
        }.onFailure {
            Toast.makeText(activity, "Screenshot failed: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------------ PIN Lock Keypad
    fun showPinDialog(
        activity: Activity,
        title: String,
        subtitle: String,
        expectedPin: String? = null, // null = setting a new PIN
        cancelable: Boolean = true,
        onSuccess: (String) -> Unit
    ): Dialog {
        var entered = ""
        val dialog = VaultTheme.showCenterDialog(activity, title = title, subtitle = subtitle) { container, dlg ->
            dlg.setCancelable(cancelable)
            dlg.setCanceledOnTouchOutside(cancelable)

            val dotsRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 18) }
            }
            val dots = (0 until 4).map {
                View(activity).apply {
                    background = VaultTheme.pillDrawable(activity, VaultTheme.SURFACE_ELEVATED, VaultTheme.BORDER)
                    val sz = dp(activity, 16)
                    layoutParams = LinearLayout.LayoutParams(sz, sz).apply {
                        marginStart = dp(activity, 8); marginEnd = dp(activity, 8)
                    }
                }
            }
            dots.forEach { dotsRow.addView(it) }
            container.addView(dotsRow)

            fun refreshDots() {
                dots.forEachIndexed { idx, v ->
                    v.background = if (idx < entered.length) {
                        VaultTheme.pillDrawable(activity, VaultTheme.accentColor())
                    } else {
                        VaultTheme.pillDrawable(activity, VaultTheme.SURFACE_ELEVATED, VaultTheme.BORDER)
                    }
                }
            }

            val keys = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("✕", "0", "⌫")
            )
            for (rowKeys in keys) {
                val r = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(activity, 8) }
                }
                for (k in rowKeys) {
                    r.addView(VaultTheme.actionButton(activity, k) {
                        when (k) {
                            "✕" -> if (cancelable) dlg.dismiss()
                            "⌫" -> { entered = entered.dropLast(1); refreshDots() }
                            else -> if (entered.length < 4) {
                                entered += k
                                refreshDots()
                                if (entered.length == 4) {
                                    if (expectedPin == null || entered == expectedPin) {
                                        dlg.dismiss()
                                        onSuccess(entered)
                                    } else {
                                        entered = ""
                                        refreshDots()
                                        dotsRow.let { with(VaultTheme) { it.shakeError() } }
                                        Toast.makeText(activity, "Incorrect PIN", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                    }.apply {
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginEnd = dp(activity, 6)
                        }
                    })
                }
                container.addView(r)
            }
        }
        return dialog
    }
}
