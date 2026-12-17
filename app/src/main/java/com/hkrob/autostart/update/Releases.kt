package com.hkrob.autostart.update

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** One GitHub release with an APK attached. [sha256] is GitHub's own digest of the asset, when it gives one. */
data class Release(val version: String, val apkUrl: String, val sizeBytes: Long, val sha256: String?, val notes: String)

/**
 * Reads this repo's latest GitHub release and downloads its APK. The API allows 60 unauthenticated calls an hour per
 * IP, which a tablet checking twice a day never comes near.
 */
object Releases {
    private const val LATEST = "https://api.github.com/repos/hkrob/androidAutoStart/releases/latest"
    private const val TIMEOUT_MS = 20_000

    fun installedVersion(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    /** The latest release, or null when none is published yet (GitHub answers 404). */
    fun latest(): Release? {
        val conn = (URL(LATEST).openConnection() as HttpURLConnection).apply {
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "AutoStart")
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
        }
        try {
            if (conn.responseCode == 404) return null
            if (conn.responseCode != 200) throw IOException("GitHub answered ${conn.responseCode}")
            return parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    internal fun parse(json: String): Release? {
        val o = JSONObject(json)
        val tag = o.optString("tag_name").removePrefix("v").ifBlank { return null }
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk") } ?: return null
        val digest = apk.optString("digest").removePrefix("sha256:").lowercase().takeIf { it.length == 64 }
        return Release(tag, apk.getString("browser_download_url"), apk.optLong("size"), digest, o.optString("body"))
    }

    /** Numeric, part by part: "1.10.0" is newer than "1.9.2". */
    fun isNewer(latest: String, current: String): Boolean {
        fun parts(v: String) = v.split('.').map { p -> p.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Downloads the APK into the cache, checking GitHub's SHA-256 of it when there is one. */
    fun download(context: Context, release: Release, onProgress: (Int) -> Unit = {}): File {
        val dir = File(context.cacheDir, "update").apply { listFiles()?.forEach { it.delete() }; mkdirs() }
        val out = File(dir, "AutoStart-${release.version}.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        val conn = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AutoStart")
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
        }
        try {
            if (conn.responseCode != 200) throw IOException("Download failed (HTTP ${conn.responseCode})")
            val total = release.sizeBytes.takeIf { it > 0 } ?: conn.contentLengthLong
            var done = 0L
            var last = -1
            conn.inputStream.use { input ->
                out.outputStream().use { sink ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        sink.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != last) { last = pct; onProgress(pct) }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (release.sha256 != null && release.sha256 != sha) throw IOException("Download failed its checksum")
        return out
    }
}
