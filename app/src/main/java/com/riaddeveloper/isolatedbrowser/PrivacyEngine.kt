package com.riaddeveloper.isolatedbrowser

import android.net.Uri
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Privacy & Security Engine:
 * - Ad & tracker domain blocking with per-site whitelist
 * - Tracking parameter stripping (utm_*, fbclid, gclid, etc.)
 * - HTTPS-only upgrade
 * - Suspicious URL / IDN homograph check
 * - Anti-fingerprinting JavaScript shield
 * - Multi-profile User-Agent switcher
 */
object PrivacyEngine {

    val whitelistedHosts = CopyOnWriteArraySet<String>()
    val customBlockedHosts = CopyOnWriteArraySet<String>()

    private val trackerHosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "google-analytics.com", "googletagmanager.com", "googletagservices.com",
        "adservice.google.com", "pagead2.googlesyndication.com",
        "facebook.net", "connect.facebook.net", "pixel.facebook.com",
        "ads.twitter.com", "analytics.twitter.com", "static.ads-twitter.com",
        "amazon-adsystem.com", "adnxs.com", "adsrvr.org", "criteo.com",
        "criteo.net", "taboola.com", "outbrain.com", "pubmatic.com",
        "rubiconproject.com", "openx.net", "casalemedia.com", "moatads.com",
        "scorecardresearch.com", "quantserve.com", "hotjar.com", "mixpanel.com",
        "segment.io", "segment.com", "amplitude.com", "clarity.ms",
        "yandex.ru/metrika", "mc.yandex.ru", "ads.yahoo.com", "advertising.com",
        "admob.com", "appnexus.com", "bidswitch.net", "chartbeat.com",
        "demdex.net", "krxd.net", "omtrdc.net", "bluekai.com", "exelator.com",
        "revcontent.com", "mgid.com", "zedo.com", "propellerads.com",
        "popads.net", "popcash.net", "adsterra.com", "juicyads.com",
        "branch.io", "appsflyer.com", "adjust.com", "kochava.com",
        "sentry.io", "bugsnag.com", "newrelic.com", "nr-data.net"
    )

    private val trackingParams = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "utm_id", "fbclid", "gclid", "dclid", "gbraid", "wbraid", "yclid",
        "mc_cid", "mc_eid", "igshid", "igsh", "_hsenc", "_hsmi", "vero_id",
        "spm", "scm", "si", "ref_src", "ref_url"
    )

    fun isBlockedRequest(requestUrl: String, pageHost: String?): Boolean {
        val uri = runCatching { Uri.parse(requestUrl) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (pageHost != null && whitelistedHosts.contains(pageHost.lowercase())) return false
        if (pageHost != null && host == pageHost.lowercase()) return false

        for (blocked in customBlockedHosts) {
            if (host == blocked || host.endsWith(".$blocked")) return true
        }
        for (tracker in trackerHosts) {
            if (host == tracker || host.endsWith(".$tracker")) return true
        }
        val path = uri.path?.lowercase() ?: ""
        if ((path.contains("/ads/") || path.contains("adserver") || path.contains("pixel.")) &&
            (host.contains("ad") || host.contains("track") || host.contains("stat"))
        ) {
            return true
        }
        return false
    }

    fun stripTrackingParams(url: String): String {
        if (!url.startsWith("http")) return url
        return runCatching {
            val uri = Uri.parse(url)
            val names = uri.queryParameterNames
            if (names.isEmpty() || names.none { it.lowercase() in trackingParams }) return url
            val builder = uri.buildUpon().clearQuery()
            for (name in names) {
                if (name.lowercase() !in trackingParams) {
                    for (value in uri.getQueryParameters(name)) {
                        builder.appendQueryParameter(name, value)
                    }
                }
            }
            builder.build().toString()
        }.getOrDefault(url)
    }

    fun upgradeToHttps(url: String): String {
        if (!url.startsWith("http://")) return url
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return url
        // Don't upgrade localhost or private LAN IPs
        if (host == "localhost" || host.startsWith("127.") ||
            host.startsWith("192.168.") || host.startsWith("10.")
        ) return url
        return "https://" + url.removePrefix("http://")
    }

    fun suspiciousReason(url: String): String? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host.contains("xn--")) {
            return "This domain uses internationalized punycode ($host), which can mimic legitimate sites."
        }
        if (Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(host) &&
            !host.startsWith("192.168.") && !host.startsWith("10.") && !host.startsWith("127.")
        ) {
            return "This site is accessed via a raw IP address ($host) instead of a verified domain."
        }
        return null
    }

    fun userAgentFor(mode: String, defaultUa: String, customUa: String = ""): String {
        val cleanDefault = defaultUa.replace("; wv", "").replace("Version/4.0 ", "")
        return when (mode) {
            "Desktop Chrome" ->
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            "iPhone Safari" ->
                "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1"
            "Firefox Linux" ->
                "Mozilla/5.0 (X11; Ubuntu; Linux x86_64; rv:128.0) Gecko/20100101 Firefox/128.0"
            "Googlebot" ->
                "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)"
            "Custom" -> customUa.ifBlank { cleanDefault }
            else -> cleanDefault
        }
    }

    val USER_AGENT_MODES = listOf(
        "Default", "Desktop Chrome", "iPhone Safari", "Firefox Linux", "Googlebot", "Custom"
    )

    fun antiFingerprintScript(): String = """
        (function(){
          if(window.__tvShield)return; window.__tvShield=true;
          try{
            Object.defineProperty(navigator,'doNotTrack',{get:function(){return '1';}});
            Object.defineProperty(navigator,'hardwareConcurrency',{get:function(){return 4;}});
            Object.defineProperty(navigator,'deviceMemory',{get:function(){return 4;}});
            var origToDataURL=HTMLCanvasElement.prototype.toDataURL;
            HTMLCanvasElement.prototype.toDataURL=function(){
              try{
                var ctx=this.getContext('2d');
                if(ctx && this.width>0 && this.height>0){
                  var d=ctx.getImageData(0,0,1,1);
                  d.data[0]=d.data[0]^1;
                  ctx.putImageData(d,0,0);
                }
              }catch(e){}
              return origToDataURL.apply(this,arguments);
            };
          }catch(e){}
        })();
    """.trimIndent()
}
