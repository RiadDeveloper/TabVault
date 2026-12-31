package com.riaddeveloper.isolatedbrowser

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypted account vault.
 *
 * Google account sessions and saved passwords live in one JSON document that
 * is encrypted with AES-GCM. The key is generated inside the Android
 * Keystore and never leaves it, so the stored file is useless if copied off
 * the phone. There is no cloud sync: everything stays on this device.
 * When the user has set a Vault PIN, the vault screens ask for it first.
 */
object AccountVault {

    const val GOOGLE_VAULT_PROFILE = "google_vault"

    // Pages whose cookies carry the Google sign-in session.
    val GOOGLE_URLS = listOf(
        "https://accounts.google.com",
        "https://www.google.com",
        "https://myaccount.google.com",
        "https://mail.google.com",
        "https://drive.google.com",
        "https://www.youtube.com"
    )

    private const val PREFS = "tabvault_vault"
    private const val KEY_DATA = "vault_data"
    private const val KEY_ALIAS = "tabvault_vault_key"

    // ------------------------------------------------------------ encryption

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + body, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String? = runCatching {
        val raw = Base64.decode(stored, Base64.NO_WRAP)
        val iv = raw.copyOfRange(0, 12)
        val body = raw.copyOfRange(12, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        String(cipher.doFinal(body), Charsets.UTF_8)
    }.getOrNull()

    // ------------------------------------------------------------ storage

    @Synchronized
    fun load(ctx: Context): JSONObject {
        val stored = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_DATA, null) ?: return JSONObject()
        val plain = decrypt(stored) ?: return JSONObject()
        return runCatching { JSONObject(plain) }.getOrDefault(JSONObject())
    }

    @Synchronized
    fun save(ctx: Context, data: JSONObject) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_DATA, encrypt(data.toString()))
            .apply()
    }

    // ------------------------------------------------------------ passwords

    data class PasswordEntry(val host: String, val username: String, val password: String)

    fun passwords(ctx: Context): List<PasswordEntry> {
        val array = load(ctx).optJSONArray("passwords") ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            PasswordEntry(
                item.optString("host"),
                item.optString("username"),
                item.optString("password")
            )
        }.filter { it.host.isNotBlank() }
    }

    fun passwordFor(ctx: Context, host: String): PasswordEntry? =
        passwords(ctx).firstOrNull { it.host.equals(host, ignoreCase = true) }

    fun savePassword(ctx: Context, entry: PasswordEntry) {
        val data = load(ctx)
        val array = data.optJSONArray("passwords") ?: JSONArray()
        val next = JSONArray()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val same = item.optString("host").equals(entry.host, true) &&
                item.optString("username").equals(entry.username, true)
            if (!same) next.put(item)
        }
        next.put(
            JSONObject()
                .put("host", entry.host)
                .put("username", entry.username)
                .put("password", entry.password)
                .put("updated", System.currentTimeMillis())
        )
        data.put("passwords", next)
        save(ctx, data)
    }

    fun deletePassword(ctx: Context, host: String, username: String) {
        val data = load(ctx)
        val array = data.optJSONArray("passwords") ?: return
        val next = JSONArray()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val same = item.optString("host").equals(host, true) &&
                item.optString("username").equals(username, true)
            if (!same) next.put(item)
        }
        data.put("passwords", next)
        save(ctx, data)
    }

    fun isNeverSaveSite(ctx: Context, host: String): Boolean {
        val array = load(ctx).optJSONArray("never_save") ?: return false
        return (0 until array.length()).any { array.optString(it).equals(host, true) }
    }

    fun addNeverSaveSite(ctx: Context, host: String) {
        val data = load(ctx)
        val array = data.optJSONArray("never_save") ?: JSONArray()
        array.put(host)
        data.put("never_save", array)
        save(ctx, data)
    }

    // ------------------------------------------------------------ Google accounts

    /** True when a Google session has been saved into the vault. */
    fun hasGoogleAccounts(ctx: Context): Boolean {
        val cookies = load(ctx).optJSONObject("google_cookies") ?: return false
        return cookies.length() > 0
    }

    fun googleEmails(ctx: Context): List<String> {
        val array = load(ctx).optJSONArray("google_emails") ?: return emptyList()
        return (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
    }

    /** True when a cookie header carries a real Google sign-in session. */
    fun hasSessionCookie(cookieHeader: String?): Boolean {
        if (cookieHeader.isNullOrBlank()) return false
        val names = cookieHeader.split(";").map { it.trim().substringBefore('=').trim() }
        return names.any { it == "SID" || it == "__Secure-1PSID" || it == "__Secure-3PSID" }
    }

    /**
     * Read the Google session cookies out of a tab profile and store them
     * encrypted in the browser vault. Google login is browser-level: a
     * login in any tab becomes the browser's Google login for every tab.
     * A logged-out profile never overwrites a saved session.
     * Returns how many cookie sets were saved.
     */
    fun harvestGoogleSession(ctx: Context, vaultCookies: CookieManager): Int {
        val data = load(ctx)
        val collected = data.optJSONObject("google_cookies") ?: JSONObject()
        var saved = 0
        for (url in GOOGLE_URLS) {
            val cookie = runCatching { vaultCookies.getCookie(url) }.getOrNull()
            if (cookie.isNullOrBlank()) continue
            val old = collected.optString(url)
            // Only a real session may replace a saved one.
            if (hasSessionCookie(cookie) || !hasSessionCookie(old)) {
                collected.put(url, cookie)
                saved++
            }
        }
        if (saved == 0) return 0
        data.put("google_cookies", collected)
        data.put("google_updated", System.currentTimeMillis())
        save(ctx, data)
        return saved
    }

    fun saveGoogleEmails(ctx: Context, emails: List<String>) {
        if (emails.isEmpty()) return
        val data = load(ctx)
        val merged = (googleEmails(ctx) + emails).distinct()
        data.put("google_emails", JSONArray(merged))
        save(ctx, data)
    }

    /** Give the saved Google session to a tab profile. Returns cookies set. */
    fun injectGoogleSession(ctx: Context, target: CookieManager): Int {
        val cookies = load(ctx).optJSONObject("google_cookies") ?: return 0
        var count = 0
        val keys = cookies.keys()
        while (keys.hasNext()) {
            val url = keys.next()
            count += CookieShare.setCookiePairs(target, url, cookies.optString(url))
        }
        if (count > 0) runCatching { target.flush() }
        return count
    }

    fun clearGoogleAccounts(ctx: Context) {
        val data = load(ctx)
        data.remove("google_cookies")
        data.remove("google_emails")
        data.remove("google_updated")
        save(ctx, data)
    }
}

/**
 * Copies login cookies from one tab profile to another. CookieManager only
 * exposes "name=value" pairs, so attributes are rebuilt: domain cookies get
 * the site domain, __Host- cookies stay host-only as the spec requires.
 */
object CookieShare {

    fun domainFor(host: String): String {
        val clean = host.removePrefix("www.")
        return when {
            clean == "google.com" || clean.endsWith(".google.com") -> ".google.com"
            clean == "youtube.com" || clean.endsWith(".youtube.com") -> ".youtube.com"
            else -> ".$clean"
        }
    }

    /** Set every "name=value" pair from a Cookie header string. Returns count. */
    fun setCookiePairs(target: CookieManager, url: String, cookieHeader: String): Int {
        if (cookieHeader.isBlank()) return 0
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return 0
        var count = 0
        // Far-future expiry: plain session cookies can be dropped when a
        // WebView profile is recreated, which made shared logins vanish.
        val expires = "Expires=Wed, 01 Jan 2031 00:00:00 GMT"
        for (pair in cookieHeader.split(";")) {
            val trimmed = pair.trim()
            val eq = trimmed.indexOf('=')
            if (eq <= 0) continue
            val name = trimmed.substring(0, eq).trim()
            val value = trimmed.substring(eq + 1).trim()
            val secure = url.startsWith("https://") ||
                name.startsWith("__Secure-") || name.startsWith("__Host-")
            // CookieManager hides the original attributes, so set both the
            // domain form (sent to every subdomain, like Google's SID) and
            // the host-only form. __Host- cookies must stay host-only.
            val variants = mutableListOf<String>()
            if (!name.startsWith("__Host-")) {
                variants.add("$name=$value; Path=/; Domain=${domainFor(host)}; $expires" +
                    if (secure) "; Secure; SameSite=None" else "")
            }
            variants.add("$name=$value; Path=/; $expires" +
                if (secure) "; Secure; SameSite=None" else "")
            for (cookie in variants) {
                val ok = runCatching {
                    target.setCookie(url, cookie)
                    true
                }.getOrDefault(false)
                if (ok) count++
            }
        }
        return count
    }

    /** Copy the login cookies of [url]'s site from one profile to another. */
    fun copySiteLogin(from: CookieManager, to: CookieManager, url: String): Int {
        val host = runCatching { Uri.parse(url).host }.getOrNull() ?: return 0
        val variants = linkedSetOf(
            url,
            "https://$host",
            "https://www.${host.removePrefix("www.")}"
        )
        var count = 0
        val seen = mutableSetOf<String>()
        for (variant in variants) {
            val cookie = runCatching { from.getCookie(variant) }.getOrNull() ?: continue
            // Same cookie can come back for several variants; set it once.
            val fresh = cookie.split(";").map { it.trim() }
                .filter { it.isNotBlank() && seen.add(it.substringBefore('=').trim()) }
                .joinToString("; ")
            if (fresh.isNotBlank()) count += setCookiePairs(to, variant, fresh)
        }
        if (count > 0) runCatching { to.flush() }
        return count
    }
}
