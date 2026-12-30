package com.riaddeveloper.isolatedbrowser

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Fast downloader: parallel range connections when the server supports
 * them, and resume from the partial file when it does not finish.
 */
object FastDownloader {

    fun download(
        context: Context,
        url: String,
        fileName: String,
        cookie: String?,
        userAgent: String?,
        connections: Int,
        onDone: (Boolean, String) -> Unit
    ) {
        Thread {
            val app = context.applicationContext
            val id = (System.currentTimeMillis() % 100000).toInt()
            notify(app, id, fileName, 0, true)
            val result = runCatching {
                val dir = File(app.cacheDir, "downloads").apply { mkdirs() }
                val part = File(dir, fileName + ".part")
                val total = probe(url, cookie, userAgent)
                if (total > 0 && connections > 1) {
                    parallel(url, part, total, cookie, userAgent, connections) { pct ->
                        notify(app, id, fileName, pct, true)
                    }
                } else {
                    single(url, part, cookie, userAgent) { pct ->
                        notify(app, id, fileName, pct, true)
                    }
                }
                saveToDownloads(app, part, fileName)
                part.delete()
            }
            if (result.isSuccess) {
                notify(app, id, fileName, 100, false, "Download complete")
                onDone(true, fileName)
            } else {
                notify(app, id, fileName, 0, false, "Download paused, will resume")
                onDone(false, result.exceptionOrNull()?.message ?: "failed")
            }
        }.start()
    }

    private fun open(url: String, cookie: String?, ua: String?): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        if (!ua.isNullOrBlank()) conn.setRequestProperty("User-Agent", ua)
        if (!cookie.isNullOrBlank()) conn.setRequestProperty("Cookie", cookie)
        return conn
    }

    // Returns total size when range requests work, else -1.
    private fun probe(url: String, cookie: String?, ua: String?): Long {
        val conn = open(url, cookie, ua)
        conn.setRequestProperty("Range", "bytes=0-0")
        return try {
            if (conn.responseCode == 206) {
                conn.getHeaderField("Content-Range")
                    ?.substringAfter("/")?.toLongOrNull() ?: -1
            } else -1
        } finally {
            conn.disconnect()
        }
    }

    private fun parallel(
        url: String, part: File, total: Long, cookie: String?, ua: String?,
        connections: Int, progress: (Int) -> Unit
    ) {
        if (!part.exists() || part.length() != total) {
            RandomAccessFile(part, "rw").use { it.setLength(total) }
        }
        val done = AtomicLong(0)
        val chunk = total / connections
        val pool = Executors.newFixedThreadPool(connections)
        val futures = (0 until connections).map { i ->
            pool.submit<Unit> {
                val start = i * chunk
                val end = if (i == connections - 1) total - 1 else start + chunk - 1
                val conn = open(url, cookie, ua)
                conn.setRequestProperty("Range", "bytes=$start-$end")
                conn.inputStream.use { input ->
                    RandomAccessFile(part, "rw").use { raf ->
                        raf.seek(start)
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            val d = done.addAndGet(n.toLong())
                            progress((d * 100 / total).toInt())
                        }
                    }
                }
                conn.disconnect()
            }
        }
        try {
            futures.forEach { it.get() }
        } finally {
            pool.shutdown()
        }
    }

    private fun single(
        url: String, part: File, cookie: String?, ua: String?,
        progress: (Int) -> Unit
    ) {
        val have = if (part.exists()) part.length() else 0
        val conn = open(url, cookie, ua)
        if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
        val resume = have > 0 && conn.responseCode == 206
        val total = if (conn.contentLengthLong > 0) {
            conn.contentLengthLong + if (resume) have else 0
        } else -1
        conn.inputStream.use { input ->
            RandomAccessFile(part, "rw").use { raf ->
                if (resume) raf.seek(have) else raf.setLength(0)
                var written = if (resume) have else 0
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    raf.write(buf, 0, n)
                    written += n
                    if (total > 0) progress((written * 100 / total).toInt())
                }
            }
        }
        conn.disconnect()
    }

    private fun saveToDownloads(context: Context, part: File, fileName: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri: Uri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
            ) ?: error("Could not create download file")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                part.inputStream().use { it.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        } else {
            val target = File(
                Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                ), fileName
            )
            part.copyTo(target, overwrite = true)
        }
    }

    private fun notify(
        context: Context, id: Int, name: String, pct: Int,
        ongoing: Boolean, text: String = "Downloading… $pct%"
    ) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel("downloads", "Downloads",
                    NotificationManager.IMPORTANCE_LOW)
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            android.app.Notification.Builder(context, "downloads")
        } else {
            @Suppress("DEPRECATION")
            android.app.Notification.Builder(context)
        }
        builder.setContentTitle(name)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
        if (ongoing) builder.setProgress(100, pct, pct == 0)
        runCatching { manager.notify(id, builder.build()) }
    }
}
