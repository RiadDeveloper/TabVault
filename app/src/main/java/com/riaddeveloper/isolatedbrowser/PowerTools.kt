package com.riaddeveloper.isolatedbrowser

import android.util.Base64
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.pow
import kotlin.random.Random

/**
 * The 100 advanced tools added in 1.0.6. Every entry is real: page and media
 * tools run JavaScript in the current tab, text and math tools transform
 * input on the phone, browser tools act on tabs and settings.
 */
data class PowerTool(val id: String, val title: String, val sub: String, val category: String)

object PowerTools {

    val all: List<PowerTool> = listOf(
        // ---- Page tools (25)
        PowerTool("word-count", "Word Count", "Count words on this page", "Page"),
        PowerTool("reading-time", "Reading Time", "How long this page takes to read", "Page"),
        PowerTool("extract-links", "Extract All Links", "List every link on the page", "Page"),
        PowerTool("extract-images", "Extract All Images", "List every image URL", "Page"),
        PowerTool("extract-emails", "Extract Emails", "Find email addresses on the page", "Page"),
        PowerTool("extract-phones", "Extract Phone Numbers", "Find phone numbers on the page", "Page"),
        PowerTool("headings-outline", "Headings Outline", "Page structure from H1 to H6", "Page"),
        PowerTool("meta-tags", "Meta Tags Viewer", "Title, description and Open Graph tags", "Page"),
        PowerTool("remove-images", "Remove Images", "Hide all images, save data", "Page"),
        PowerTool("grayscale", "Grayscale Page", "Black and white reading", "Page"),
        PowerTool("invert", "Invert Colors", "Flip page colors", "Page"),
        PowerTool("sepia", "Sepia Mode", "Warm paper-like colors", "Page"),
        PowerTool("high-contrast", "High Contrast", "Stronger text contrast", "Page"),
        PowerTool("text-bigger", "Bigger Text", "Increase page font size", "Page"),
        PowerTool("text-smaller", "Smaller Text", "Decrease page font size", "Page"),
        PowerTool("line-spacing", "Wider Line Spacing", "Easier long reading", "Page"),
        PowerTool("hide-sticky", "Hide Sticky Bars", "Remove fixed headers and footers", "Page"),
        PowerTool("remove-overlays", "Remove Popups", "Kill overlay popups and modals", "Page"),
        PowerTool("unblock-copy", "Unblock Copy", "Allow selecting and copying text", "Page"),
        PowerTool("stop-animations", "Stop Animations", "Freeze page animations", "Page"),
        PowerTool("show-link-urls", "Show Link URLs", "Print the address after every link", "Page"),
        PowerTool("highlight-links", "Highlight Links", "Make every link stand out", "Page"),
        PowerTool("table-csv", "Table to CSV", "Copy the first table as CSV", "Page"),
        PowerTool("scroll-top", "Scroll to Top", "Jump to the page start", "Page"),
        PowerTool("scroll-bottom", "Scroll to Bottom", "Jump to the page end", "Page"),

        // ---- Media tools (10)
        PowerTool("video-05", "Video Speed 0.5x", "Slow every video down", "Media"),
        PowerTool("video-15", "Video Speed 1.5x", "Faster playback", "Media"),
        PowerTool("video-2", "Video Speed 2x", "Double speed playback", "Media"),
        PowerTool("video-loop", "Loop Videos", "Repeat videos automatically", "Media"),
        PowerTool("mute-media", "Mute All Media", "Silence videos and audio", "Media"),
        PowerTool("pause-media", "Pause All Media", "Stop everything playing", "Media"),
        PowerTool("play-media", "Play All Media", "Start videos and audio", "Media"),
        PowerTool("video-pip", "Video Picture-in-Picture", "Float the video in a mini window", "Media"),
        PowerTool("dim-images", "Dim Images", "Softer images for night reading", "Media"),
        PowerTool("blur-images", "Blur Images", "Hide image content", "Media"),

        // ---- Text and code tools (25)
        PowerTool("char-count", "Character Counter", "Characters, words and lines", "Text & Code"),
        PowerTool("upper", "UPPERCASE", "Convert text to capitals", "Text & Code"),
        PowerTool("lower", "lowercase", "Convert text to small letters", "Text & Code"),
        PowerTool("title-case", "Title Case", "Capitalize Every Word", "Text & Code"),
        PowerTool("sentence-case", "Sentence case", "Capitalize sentence starts", "Text & Code"),
        PowerTool("reverse-text", "Reverse Text", "Flip text backwards", "Text & Code"),
        PowerTool("dedupe-lines", "Remove Duplicate Lines", "Keep each line once", "Text & Code"),
        PowerTool("sort-lines", "Sort Lines A-Z", "Alphabetical line order", "Text & Code"),
        PowerTool("remove-empty-lines", "Remove Empty Lines", "Compact the text", "Text & Code"),
        PowerTool("json-format", "JSON Formatter", "Pretty-print JSON", "Text & Code"),
        PowerTool("json-minify", "JSON Minifier", "Compress JSON to one line", "Text & Code"),
        PowerTool("base64-enc", "Base64 Encode", "Text to Base64", "Text & Code"),
        PowerTool("base64-dec", "Base64 Decode", "Base64 back to text", "Text & Code"),
        PowerTool("url-enc", "URL Encode", "Escape text for URLs", "Text & Code"),
        PowerTool("url-dec", "URL Decode", "Unescape URL text", "Text & Code"),
        PowerTool("html-escape", "HTML Escape", "Escape < > & for HTML", "Text & Code"),
        PowerTool("slugify", "Slug Maker", "Text to url-friendly slug", "Text & Code"),
        PowerTool("md5", "MD5 Hash", "MD5 fingerprint of text", "Text & Code"),
        PowerTool("sha256", "SHA-256 Hash", "SHA-256 fingerprint of text", "Text & Code"),
        PowerTool("uuid", "UUID Generator", "Random unique ID", "Text & Code"),
        PowerTool("password-gen", "Password Generator", "Strong random password", "Text & Code"),
        PowerTool("qr-text", "QR Code from Text", "Make a QR code of any text", "Text & Code"),
        PowerTool("hex-rgb", "HEX to RGB", "Convert a color code", "Text & Code"),
        PowerTool("lorem", "Lorem Ipsum", "Placeholder text generator", "Text & Code"),
        PowerTool("word-frequency", "Word Frequency", "Most used words in text", "Text & Code"),

        // ---- Math and time tools (15)
        PowerTool("percentage", "Percentage Calculator", "What is X% of Y", "Math & Time"),
        PowerTool("bmi", "BMI Calculator", "Body mass index", "Math & Time"),
        PowerTool("km-mile", "KM to Mile", "Distance converter", "Math & Time"),
        PowerTool("c-f", "Celsius to Fahrenheit", "Temperature converter", "Math & Time"),
        PowerTool("kg-lb", "KG to Pound", "Weight converter", "Math & Time"),
        PowerTool("age", "Age Calculator", "Age from birth year", "Math & Time"),
        PowerTool("date-diff", "Days Between Dates", "Count days between two dates", "Math & Time"),
        PowerTool("stopwatch", "Stopwatch", "Time anything", "Math & Time"),
        PowerTool("countdown", "Countdown Timer", "Minutes countdown with alert", "Math & Time"),
        PowerTool("random-number", "Random Number", "Pick a number in a range", "Math & Time"),
        PowerTool("dice", "Dice Roller", "Roll a six-sided dice", "Math & Time"),
        PowerTool("coin", "Coin Flip", "Heads or tails", "Math & Time"),
        PowerTool("tip-calc", "Tip Calculator", "Bill plus tip, split fairly", "Math & Time"),
        PowerTool("discount-calc", "Discount Calculator", "Price after discount", "Math & Time"),
        PowerTool("loan-emi", "Loan EMI Calculator", "Monthly loan payment", "Math & Time"),

        // ---- Browser tools (25)
        PowerTool("clear-cache", "Clear Browser Cache", "Free cached page data", "Browser"),
        PowerTool("clear-cookies-tab", "Clear This Tab's Cookies", "Log out of sites in this tab", "Browser"),
        PowerTool("clear-history", "Clear History", "Delete browsing history", "Browser"),
        PowerTool("tab-stats", "Tab Statistics", "Tabs, pinned, sleeping, blocked ads", "Browser"),
        PowerTool("copy-tab-urls", "Copy All Tab URLs", "Every open tab address", "Browser"),
        PowerTool("close-other-tabs", "Close Other Tabs", "Keep only this tab", "Browser"),
        PowerTool("close-right-tabs", "Close Tabs to the Right", "Close tabs after this one", "Browser"),
        PowerTool("duplicate-tab", "Duplicate Tab", "Copy of this tab, isolated", "Browser"),
        PowerTool("bookmark-all", "Bookmark All Tabs", "Save every tab at once", "Browser"),
        PowerTool("sort-tabs", "Sort Tabs by Name", "Alphabetical tab order", "Browser"),
        PowerTool("storage-usage", "Storage Usage", "How much space TabVault uses", "Browser"),
        PowerTool("page-info", "Page Information", "URL, title and security", "Browser"),
        PowerTool("copy-page-url", "Copy Page URL", "Current address to clipboard", "Browser"),
        PowerTool("copy-page-title", "Copy Page Title", "Current title to clipboard", "Browser"),
        PowerTool("share-page", "Share Page", "Send this page to another app", "Browser"),
        PowerTool("find-in-page", "Find in Page", "Search text on this page", "Browser"),
        PowerTool("desktop-toggle", "Desktop Site Toggle", "Desktop or mobile layout", "Browser"),
        PowerTool("adblock-toggle", "Ad Blocker Toggle", "Turn ad blocking on or off", "Browser"),
        PowerTool("https-toggle", "HTTPS-Only Toggle", "Force secure connections", "Browser"),
        PowerTool("force-dark-toggle", "Force Dark Toggle", "Darken every website", "Browser"),
        PowerTool("reader", "Reader Mode", "Clean article view", "Browser"),
        PowerTool("translate", "Translate Page", "Translate into another language", "Browser"),
        PowerTool("screenshot", "Screenshot Page", "Capture and share the page", "Browser"),
        PowerTool("save-pdf", "Save as PDF", "Export the page to PDF", "Browser"),
        PowerTool("offline-save", "Save Page Offline", "Read without internet later", "Browser")
    )

    // Page/media tools that just run and finish.
    val jsActions: Map<String, String> = mapOf(
        "remove-images" to "document.querySelectorAll('img,picture,svg').forEach(e=>e.style.display='none')",
        "grayscale" to "document.documentElement.style.filter='grayscale(1)'",
        "invert" to "document.documentElement.style.filter='invert(1) hue-rotate(180deg)'",
        "sepia" to "document.documentElement.style.filter='sepia(0.7)'",
        "high-contrast" to "document.documentElement.style.filter='contrast(1.5)'",
        "text-bigger" to "document.querySelectorAll('body *').forEach(e=>{var s=parseFloat(getComputedStyle(e).fontSize);if(s)e.style.fontSize=(s*1.15)+'px'})",
        "text-smaller" to "document.querySelectorAll('body *').forEach(e=>{var s=parseFloat(getComputedStyle(e).fontSize);if(s)e.style.fontSize=(s*0.87)+'px'})",
        "line-spacing" to "var s=document.createElement('style');s.textContent='*{line-height:1.9 !important}';document.head.appendChild(s)",
        "hide-sticky" to "document.querySelectorAll('*').forEach(e=>{var p=getComputedStyle(e).position;if(p==='fixed'||p==='sticky')e.style.display='none'})",
        "remove-overlays" to "document.querySelectorAll('*').forEach(e=>{var st=getComputedStyle(e);if((st.position==='fixed')&&parseInt(st.zIndex||0)>999)e.remove()});document.body.style.overflow='auto'",
        "unblock-copy" to "var s=document.createElement('style');s.textContent='*{user-select:text !important;-webkit-user-select:text !important}';document.head.appendChild(s);document.oncontextmenu=null;document.onselectstart=null;document.oncopy=null",
        "stop-animations" to "var s=document.createElement('style');s.textContent='*{animation:none !important;transition:none !important}';document.head.appendChild(s)",
        "show-link-urls" to "document.querySelectorAll('a[href]').forEach(a=>{a.textContent+=' ['+a.href+']'})",
        "highlight-links" to "var s=document.createElement('style');s.textContent='a{background:#48F5E2 !important;color:#000 !important;padding:1px 3px}';document.head.appendChild(s)",
        "scroll-top" to "window.scrollTo({top:0,behavior:'smooth'})",
        "scroll-bottom" to "window.scrollTo({top:document.body.scrollHeight,behavior:'smooth'})",
        "video-05" to "document.querySelectorAll('video').forEach(v=>v.playbackRate=0.5)",
        "video-15" to "document.querySelectorAll('video').forEach(v=>v.playbackRate=1.5)",
        "video-2" to "document.querySelectorAll('video').forEach(v=>v.playbackRate=2)",
        "video-loop" to "document.querySelectorAll('video').forEach(v=>v.loop=true)",
        "mute-media" to "document.querySelectorAll('video,audio').forEach(v=>v.muted=true)",
        "pause-media" to "document.querySelectorAll('video,audio').forEach(v=>v.pause())",
        "play-media" to "document.querySelectorAll('video,audio').forEach(v=>v.play())",
        "video-pip" to "var v=document.querySelector('video');if(v&&document.pictureInPictureEnabled)v.requestPictureInPicture()",
        "dim-images" to "document.querySelectorAll('img').forEach(e=>e.style.filter='brightness(0.55)')",
        "blur-images" to "document.querySelectorAll('img').forEach(e=>e.style.filter='blur(10px)')"
    )

    // Page tools that return text to show the user.
    val jsResults: Map<String, String> = mapOf(
        "word-count" to "(function(){var t=document.body.innerText||'';var w=t.trim()?t.trim().split(/\\s+/).length:0;return 'Words: '+w+'\\nCharacters: '+t.length})()",
        "reading-time" to "(function(){var t=document.body.innerText||'';var w=t.trim()?t.trim().split(/\\s+/).length:0;return 'About '+Math.max(1,Math.round(w/200))+' minute(s) to read ('+w+' words)'})()",
        "extract-links" to "Array.from(document.querySelectorAll('a[href]')).map(a=>a.href).filter((v,i,a)=>a.indexOf(v)===i).join('\\n')||'No links found'",
        "extract-images" to "Array.from(document.images).map(i=>i.src).filter(Boolean).join('\\n')||'No images found'",
        "extract-emails" to "((document.body.innerText.match(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}/g)||[]).filter((v,i,a)=>a.indexOf(v)===i).join('\\n'))||'No emails found'",
        "extract-phones" to "((document.body.innerText.match(/(\\+?\\d[\\d\\s-]{7,}\\d)/g)||[]).filter((v,i,a)=>a.indexOf(v)===i).slice(0,50).join('\\n'))||'No phone numbers found'",
        "headings-outline" to "Array.from(document.querySelectorAll('h1,h2,h3,h4,h5,h6')).map(h=>h.tagName+': '+h.innerText.trim()).join('\\n')||'No headings found'",
        "meta-tags" to "Array.from(document.querySelectorAll('meta')).map(m=>(m.getAttribute('name')||m.getAttribute('property')||'')+': '+(m.getAttribute('content')||'')).filter(s=>s.length>3).join('\\n')||'No meta tags'",
        "table-csv" to "(function(){var t=document.querySelector('table');if(!t)return 'No table on this page';return Array.from(t.rows).map(r=>Array.from(r.cells).map(c=>'\"'+c.innerText.replace(/\"/g,'\"\"')+'\"').join(',')).join('\\n')})()"
    )

    /** Text transforms. Returns null when the input does not fit the tool. */
    fun transformText(id: String, input: String): String? = runCatching {
        when (id) {
            "char-count" -> "Characters: ${input.length}\n" +
                "Words: ${if (input.isBlank()) 0 else input.trim().split(Regex("\\s+")).size}\n" +
                "Lines: ${input.lines().size}"
            "upper" -> input.uppercase()
            "lower" -> input.lowercase()
            "title-case" -> input.lowercase().split(" ").joinToString(" ") {
                it.replaceFirstChar { c -> c.uppercase() }
            }
            "sentence-case" -> input.lowercase().replace(Regex("(^|[.!?]\\s+)([a-z])")) {
                it.groupValues[1] + it.groupValues[2].uppercase()
            }
            "reverse-text" -> input.reversed()
            "dedupe-lines" -> input.lines().distinct().joinToString("\n")
            "sort-lines" -> input.lines().sorted().joinToString("\n")
            "remove-empty-lines" -> input.lines().filter { it.isNotBlank() }.joinToString("\n")
            "json-format" -> JSONObject(input).toString(2)
            "json-minify" -> JSONObject(input).toString()
            "base64-enc" -> Base64.encodeToString(input.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            "base64-dec" -> String(Base64.decode(input.trim(), Base64.DEFAULT), Charsets.UTF_8)
            "url-enc" -> URLEncoder.encode(input, "UTF-8")
            "url-dec" -> URLDecoder.decode(input, "UTF-8")
            "html-escape" -> input.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;")
            "slugify" -> input.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            "md5" -> hash("MD5", input)
            "sha256" -> hash("SHA-256", input)
            "uuid" -> UUID.randomUUID().toString()
            "password-gen" -> generatePassword()
            "hex-rgb" -> hexToRgb(input)
            "lorem" -> lorem(input.toIntOrNull() ?: 3)
            "word-frequency" -> wordFrequency(input)
            else -> null
        }
    }.getOrNull()

    /** Math tools. Input format is explained in [mathHint]. */
    fun mathHint(id: String): String = when (id) {
        "percentage" -> "Percent and number, e.g. 15 200"
        "bmi" -> "Weight kg and height cm, e.g. 70 175"
        "km-mile" -> "Kilometers, e.g. 10"
        "c-f" -> "Celsius, e.g. 37"
        "kg-lb" -> "Kilograms, e.g. 70"
        "age" -> "Birth year, e.g. 2004"
        "date-diff" -> "Two dates, e.g. 2026-01-01 2026-12-31"
        "random-number" -> "Min and max, e.g. 1 100"
        "tip-calc" -> "Bill, tip %, people. e.g. 1000 10 4"
        "discount-calc" -> "Price and discount %, e.g. 2000 25"
        "loan-emi" -> "Amount, yearly %, months. e.g. 100000 12 24"
        else -> "Enter a number"
    }

    fun computeMath(id: String, input: String): String? = runCatching {
        val nums = input.trim().split(Regex("\\s+")).mapNotNull { it.toDoubleOrNull() }
        fun fmt(v: Double): String =
            if (v == v.toLong().toDouble()) v.toLong().toString()
            else String.format("%.2f", v)
        when (id) {
            "percentage" -> "${fmt(nums[0])}% of ${fmt(nums[1])} = ${fmt(nums[0] * nums[1] / 100)}"
            "bmi" -> {
                val bmi = nums[0] / (nums[1] / 100).pow(2)
                val label = when {
                    bmi < 18.5 -> "Underweight"
                    bmi < 25 -> "Healthy"
                    bmi < 30 -> "Overweight"
                    else -> "Obese"
                }
                "BMI: ${fmt(bmi)} ($label)"
            }
            "km-mile" -> "${fmt(nums[0])} km = ${fmt(nums[0] * 0.621371)} miles"
            "c-f" -> "${fmt(nums[0])}°C = ${fmt(nums[0] * 9 / 5 + 32)}°F"
            "kg-lb" -> "${fmt(nums[0])} kg = ${fmt(nums[0] * 2.20462)} lb"
            "age" -> {
                val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                "Age: ${year - nums[0].toInt()} years (turning this year)"
            }
            "date-diff" -> {
                val parts = input.trim().split(Regex("\\s+"))
                val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                val days = (format.parse(parts[1])!!.time - format.parse(parts[0])!!.time) / 86_400_000
                "$days days between ${parts[0]} and ${parts[1]}"
            }
            "random-number" -> "Random: ${Random.nextInt(nums[0].toInt(), nums[1].toInt() + 1)}"
            "dice" -> "🎲 You rolled ${Random.nextInt(1, 7)}"
            "coin" -> if (Random.nextBoolean()) "🪙 Heads" else "🪙 Tails"
            "tip-calc" -> {
                val total = nums[0] * (1 + nums[1] / 100)
                val people = if (nums.size > 2 && nums[2] > 0) nums[2] else 1.0
                "Total with tip: ${fmt(total)}\nPer person: ${fmt(total / people)}"
            }
            "discount-calc" -> {
                val price = nums[0] * (1 - nums[1] / 100)
                "You pay: ${fmt(price)}\nYou save: ${fmt(nums[0] - price)}"
            }
            "loan-emi" -> {
                val r = nums[1] / 1200
                val n = nums[2]
                val emi = if (r == 0.0) nums[0] / n
                else nums[0] * r * (1 + r).pow(n) / ((1 + r).pow(n) - 1)
                "Monthly EMI: ${fmt(emi)}\nTotal paid: ${fmt(emi * n)}"
            }
            else -> null
        }
    }.getOrNull()

    private fun hash(algorithm: String, input: String): String =
        MessageDigest.getInstance(algorithm)
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun generatePassword(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!@#\$%^&*"
        return (1..16).map { chars[Random.nextInt(chars.length)] }.joinToString("")
    }

    private fun hexToRgb(input: String): String {
        val hex = input.trim().removePrefix("#")
        require(hex.length == 6) { "Use a 6-digit hex color" }
        val r = hex.substring(0, 2).toInt(16)
        val g = hex.substring(2, 4).toInt(16)
        val b = hex.substring(4, 6).toInt(16)
        return "RGB: $r, $g, $b\nCSS: rgb($r, $g, $b)"
    }

    private fun lorem(sentences: Int): String {
        val pool = listOf(
            "Lorem ipsum dolor sit amet, consectetur adipiscing elit.",
            "Sed do eiusmod tempor incididunt ut labore et dolore magna aliqua.",
            "Ut enim ad minim veniam, quis nostrud exercitation ullamco laboris.",
            "Duis aute irure dolor in reprehenderit in voluptate velit esse cillum.",
            "Excepteur sint occaecat cupidatat non proident, sunt in culpa qui officia."
        )
        return (0 until sentences.coerceIn(1, 50)).joinToString(" ") { pool[it % pool.size] }
    }

    private fun wordFrequency(input: String): String =
        input.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
            .groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.take(20)
            .joinToString("\n") { "${it.key}: ${it.value}" }
            .ifBlank { "No words found" }
}
