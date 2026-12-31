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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Fast parallel downloader with live queue tracking, speed calculation,
 * pause/cancel/resume, and MediaStore integration.
 */
object FastDownloader {

    enum class Status { DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED }

    data class DownloadItem(
        val id: Int,
        val url: String,
        val fileName: String,
        val cookie: String?,
        val userAgent: String?,
        val connections: Int,
        @Volatile var status: Status = Status.DOWNLOADING,
        @Volatile var progress: Int = 0,
        @Volatile var downloadedBytes: Long = 0L,
        @Volatile var totalBytes: Long = -1L,
        @Volatile var speedBps: Long = 0L,
        @Volatile var savedUri: Uri? = null,
        @Volatile var errorMessage: String = "",
        val cancelFlag: AtomicBoolean = AtomicBoolean(false),
        val createdAt: Long = System.currentTimeMillis()
    )

    val items = CopyOnWriteArrayList<DownloadItem>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(l: () -> Unit) {
        listeners.addIfAbsent(l)
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
    }

    private fun notifyListeners() {
        listeners.forEach { runCatching { it() } }
    }

    fun download(
        context: Context,
        url: String,
        fileName: String,
        cookie: String?,
        userAgent: String?,
        connections: Int,
        onDone: (Boolean, String) -> Unit
    ): DownloadItem {
        val id = (System.currentTimeMillis() % 1000000).toInt()
        val item = DownloadItem(
            id = id,
            url = url,
            fileName = fileName,
            cookie = cookie,
            userAgent = userAgent,
            connections = connections
        )
        items.add(0, item)
        notifyListeners()
        startWorker(context.applicationContext, item, onDone)
        return item
    }

    fun pauseOrCancel(item: DownloadItem) {
        item.cancelFlag.set(true)
        item.status = Status.PAUSED
        notifyListeners()
    }

    fun resume(context: Context, item: DownloadItem, onDone: (Boolean, String) -> Unit = { _, _ -> }) {
        if (item.status == Status.DOWNLOADING) return
        item.cancelFlag.set(false)
        item.status = Status.DOWNLOADING
        item.errorMessage = ""
        notifyListeners()
        startWorker(context.applicationContext, item, onDone)
    }

    fun removeItem(context: Context, item: DownloadItem) {
        item.cancelFlag.set(true)
        items.remove(item)
        val part = File(File(context.cacheDir, "downloads"), item.fileName + ".part")
        if (part.exists()) part.delete()
        notifyListeners()
    }

    private fun startWorker(
        app: Context,
        item: DownloadItem,
        onDone: (Boolean, String) -> Unit
    ) {
        Thread {
            notify(app, item.id, item.fileName, item.progress, true)
            val result = runCatching {
                val dir = File(app.cacheDir, "downloads").apply { mkdirs() }
                val part = File(dir, item.fileName + ".part")
                val total = probe(item.url, item.cookie, item.userAgent)
                item.totalBytes = total

                if (total > 0 && item.connections > 1 && !part.exists()) {
                    parallel(app, item, part, total)
                } else {
                    single(app, item, part)
                }

                if (item.cancelFlag.get()) {
                    error("Paused by user")
                }

                val savedUri = saveToDownloads(app, part, item.fileName)
                item.savedUri = savedUri
                part.delete()
            }

            if (result.isSuccess && !item.cancelFlag.get()) {
                item.status = Status.COMPLETED
                item.progress = 100
                item.speedBps = 0L
                notify(app, item.id, item.fileName, 100, false, "Download complete")
                notifyListeners()
                onDone(true, item.fileName)
            } else {
                val cancelled = item.cancelFlag.get()
                item.status = if (cancelled) Status.PAUSED else Status.FAILED
                item.speedBps = 0L
                item.errorMessage = if (cancelled) "Paused" else (result.exceptionOrNull()?.message ?: "Failed")
                notify(
                    app, item.id, item.fileName, item.progress, false,
                    if (cancelled) "Download paused" else "Download failed, tap to retry"
                )
                notifyListeners()
                onDone(false, item.errorMessage)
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

    private fun parallel(app: Context, item: DownloadItem, part: File, total: Long) {
        if (!part.exists() || part.length() != total) {
            RandomAccessFile(part, "rw").use { it.setLength(total) }
        }
        val done = AtomicLong(0)
        val lastTick = AtomicLong(System.currentTimeMillis())
        val lastBytes = AtomicLong(0)
        val chunk = total / item.connections
        val pool = Executors.newFixedThreadPool(item.connections)
        val futures = (0 until item.connections).map { i ->
            pool.submit<Unit> {
                val start = i * chunk
                val end = if (i == item.connections - 1) total - 1 else start + chunk - 1
                val conn = open(item.url, item.cookie, item.userAgent)
                conn.setRequestProperty("Range", "bytes=$start-$end")
                conn.inputStream.use { input ->
                    RandomAccessFile(part, "rw").use { raf ->
                        raf.seek(start)
                        val buf = ByteArray(64 * 1024)
                        while (!item.cancelFlag.get()) {
                            val n = input.read(buf)
                            if (n < 0) break
                            raf.write(buf, 0, n)
                            val d = done.addAndGet(n.toLong())
                            item.downloadedBytes = d
                            val pct = ((d * 100) / total).toInt().coerceIn(0, 100)
                            val now = System.currentTimeMillis()
                            val prev = lastTick.get()
                            if (now - prev >= 450 && lastTick.compareAndSet(prev, now)) {
                                val deltaBytes = d - lastBytes.getAndSet(d)
                                val elapsedMs = (now - prev).coerceAtLeast(1)
                                item.speedBps = (deltaBytes * 1000L) / elapsedMs
                                item.progress = pct
                                notify(app, item.id, item.fileName, pct, true)
                                notifyListeners()
                            }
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

    private fun single(app: Context, item: DownloadItem, part: File) {
        val have = if (part.exists()) part.length() else 0
        val conn = open(item.url, item.cookie, item.userAgent)
        if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
        val resume = have > 0 && conn.responseCode == 206
        val total = if (conn.contentLengthLong > 0) {
            conn.contentLengthLong + if (resume) have else 0
        } else -1
        item.totalBytes = total
        var lastTick = System.currentTimeMillis()
        var lastBytes = if (resume) have else 0L

        conn.inputStream.use { input ->
            RandomAccessFile(part, "rw").use { raf ->
                if (resume) raf.seek(have) else raf.setLength(0)
                var written = if (resume) have else 0L
                val buf = ByteArray(64 * 1024)
                while (!item.cancelFlag.get()) {
                    val n = input.read(buf)
                    if (n < 0) break
                    raf.write(buf, 0, n)
                    written += n
                    item.downloadedBytes = written
                    val now = System.currentTimeMillis()
                    if (now - lastTick >= 450) {
                        val elapsedMs = (now - lastTick).coerceAtLeast(1)
                        item.speedBps = ((written - lastBytes) * 1000L) / elapsedMs
                        lastBytes = written
                        lastTick = now
                        val pct = if (total > 0) ((written * 100) / total).toInt().coerceIn(0, 100) else 0
                        item.progress = pct
                        notify(app, item.id, item.fileName, pct, true)
                        notifyListeners()
                    }
                }
            }
        }
        conn.disconnect()
    }

    private fun saveToDownloads(context: Context, part: File, fileName: String): Uri? {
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
            return uri
        } else {
            val target = File(
                Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                ), fileName
            )
            part.copyTo(target, overwrite = true)
            return Uri.fromFile(target)
        }
    }

    private fun notify(
        context: Context, id: Int, name: String, pct: Int,
        ongoing: Boolean, text: String = "Downloading… $pct%"
    ) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    "downloads", "Downloads",
                    NotificationManager.IMPORTANCE_LOW
                )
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

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "Unknown"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.2f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }
}
