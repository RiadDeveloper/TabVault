package com.riaddeveloper.isolatedbrowser

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Developer & Power-User Tools Manager:
 * - Per-tab Console Log buffer
 * - Per-tab Network Request Log buffer
 * - QR Code Generator (ZXing)
 * - Element Picker / Ad-Element Hider JS
 */
object DevToolsManager {

    data class ConsoleEntry(
        val level: String,
        val message: String,
        val source: String,
        val time: String
    )

    data class NetworkEntry(
        val url: String,
        val blocked: Boolean,
        val resourceType: String,
        val time: String
    )

    private val consoleLogs = ConcurrentHashMap<String, MutableList<ConsoleEntry>>()
    private val networkLogs = ConcurrentHashMap<String, MutableList<NetworkEntry>>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun logConsole(profileName: String, level: String, message: String, source: String = "") {
        val list = consoleLogs.getOrPut(profileName) { mutableListOf() }
        synchronized(list) {
            if (list.size >= 250) list.removeAt(0)
            list.add(ConsoleEntry(level, message, source, timeFmt.format(Date())))
        }
    }

    fun getConsoleLogs(profileName: String): List<ConsoleEntry> {
        val list = consoleLogs[profileName] ?: return emptyList()
        synchronized(list) { return list.toList() }
    }

    fun clearConsole(profileName: String) {
        consoleLogs[profileName]?.let { synchronized(it) { it.clear() } }
    }

    fun logNetwork(profileName: String, url: String, blocked: Boolean) {
        val list = networkLogs.getOrPut(profileName) { mutableListOf() }
        val lower = url.lowercase()
        val type = when {
            lower.contains(".js") -> "JS"
            lower.contains(".css") -> "CSS"
            lower.contains(".png") || lower.contains(".jpg") || lower.contains(".webp") || lower.contains(".svg") -> "IMG"
            lower.contains(".woff") || lower.contains(".ttf") -> "FONT"
            lower.contains("/api") || lower.contains(".json") -> "XHR"
            else -> "REQ"
        }
        synchronized(list) {
            if (list.size >= 300) list.removeAt(0)
            list.add(NetworkEntry(url, blocked, type, timeFmt.format(Date())))
        }
    }

    fun getNetworkLogs(profileName: String): List<NetworkEntry> {
        val list = networkLogs[profileName] ?: return emptyList()
        synchronized(list) { return list.toList() }
    }

    fun clearNetwork(profileName: String) {
        networkLogs[profileName]?.let { synchronized(it) { it.clear() } }
    }

    fun clearTab(profileName: String) {
        consoleLogs.remove(profileName)
        networkLogs.remove(profileName)
    }

    fun generateQrBitmap(content: String, sizePx: Int = 560): Bitmap? {
        return runCatching {
            val hints = mapOf(EncodeHintType.MARGIN to 2)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        }.getOrNull()
    }

    fun elementPickerScript(): String = """
        (function(){
          if(window.__tvPickerActive){
            window.__tvPickerActive=false;
            document.removeEventListener('click', window.__tvPickerClick, true);
            var b=document.getElementById('__tv_picker_banner'); if(b)b.remove();
            return;
          }
          window.__tvPickerActive=true;
          var banner=document.createElement('div');
          banner.id='__tv_picker_banner';
          banner.textContent='Tap any element to hide it (Tap here to cancel)';
          banner.style.cssText='position:fixed;top:10px;left:50%;transform:translateX(-50%);z-index:2147483647;background:#48F5E2;color:#0D0F14;padding:8px 16px;border-radius:999px;font:bold 13px sans-serif;box-shadow:0 4px 16px rgba(0,0,0,0.4);';
          banner.onclick=function(e){e.stopPropagation();e.preventDefault();window.__tvPickerActive=false;document.removeEventListener('click',window.__tvPickerClick,true);banner.remove();};
          document.body.appendChild(banner);
          window.__tvPickerClick=function(e){
            if(!window.__tvPickerActive)return;
            if(e.target && e.target.id==='__tv_picker_banner')return;
            e.preventDefault(); e.stopPropagation();
            e.target.style.setProperty('display','none','important');
            window.__tvPickerActive=false;
            document.removeEventListener('click',window.__tvPickerClick,true);
            var b=document.getElementById('__tv_picker_banner'); if(b)b.remove();
          };
          document.addEventListener('click', window.__tvPickerClick, true);
        })();
    """.trimIndent()

    fun forceDarkCssFallback(): String = """
        (function(){
          if(document.getElementById('__tv_dark_css'))return;
          var s=document.createElement('style');
          s.id='__tv_dark_css';
          s.textContent='html{filter:invert(0.9) hue-rotate(180deg)!important;background:#111!important;}img,video,picture,canvas,svg,[style*="background-image"]{filter:invert(1) hue-rotate(180deg)!important;}';
          document.head.appendChild(s);
        })();
    """.trimIndent()
}
