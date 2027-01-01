package io.github.immaghzbad.aetherst.core

import android.content.Context
import io.github.immaghzbad.aetherst.shared.data.LogRepository
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * The ad and tracker list the tunnel enforces, kept out of the APK.
 *
 * The list is HaGeZi Multi PRO (GPL-3.0, https://github.com/hagezi/dns-blocklists). It is downloaded at run
 * time from its public mirror, so no GPL text is copied into this proprietary app. The file is checked before it
 * replaces the previous one: an error page or a truncated download never becomes the active list.
 *
 * [current] is read on every routing lookup, so a list that finishes downloading during a session is used
 * right away, with no cache to clear.
 */
object AdBlockLists {
    /**
     * HaGeZi Multi PRO, domains-only file (one domain per line). Path taken from the "Wildcard Domains" column of
     * https://github.com/hagezi/dns-blocklists (README), not yet fetched by the app itself.
     */
    const val SOURCE_URL = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro-onlydomains.txt"

    private const val FILE_NAME = "hagezi-pro.txt"
    private const val DIR_NAME = "adblock"
    /** Refuse anything larger than this; the list is a few MB. */
    private const val MAX_BYTES = 40L * 1024 * 1024
    /** A real list has tens of thousands of rules; fewer means an error page or a truncated file. */
    private const val MIN_RULES = 10_000
    /** Re-download after this long. */
    const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

    @Volatile private var active: AdBlockMatcher = AdBlockMatcher.EMPTY
    @Volatile private var enabled: Boolean = false
    @Volatile private var loadedStamp: Long = -1L

    /** Set from the saved configuration when the tunnel starts. */
    fun setEnabled(value: Boolean) {
        enabled = value
    }

    /** The matcher routing should use right now: empty when the feature is off or no list has loaded yet. */
    fun current(): AdBlockMatcher = if (enabled) active else AdBlockMatcher.EMPTY

    fun file(context: Context): File = File(File(context.filesDir, DIR_NAME), FILE_NAME)

    fun isStale(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val f = file(context)
        return !f.isFile || now - f.lastModified() > MAX_AGE_MS
    }

    /**
     * The matcher the connection should use, for a config with [enabled] set. Loads the saved list the first time,
     * and downloads it synchronously when nothing has been saved yet (first connection only). Blocking, so call it
     * from a background thread.
     */
    fun matcherFor(context: Context, enabled: Boolean): AdBlockMatcher {
        setEnabled(enabled)
        if (!enabled) return AdBlockMatcher.EMPTY
        val f = file(context)
        if (f.isFile && f.lastModified() != loadedStamp) loadFromDisk(context)
        if (!f.isFile) {
            refresh(context).onFailure {
                LogRepository.w("[AdBlock] first list download failed: ${it.javaClass.simpleName}", "AdBlock")
            }
        }
        return active
    }

    /** Loads the list already on disk, if any. Reads and parses the file, so call it off the main thread. */
    fun loadFromDisk(context: Context): Int {
        val f = file(context)
        if (!f.isFile) return 0
        loadedStamp = f.lastModified()
        val matcher = runCatching { f.bufferedReader().use { AdBlockMatcher.build(it.lineSequence()) } }
            .onFailure { LogRepository.w("[AdBlock] could not read the saved list (${it.javaClass.simpleName})", "AdBlock") }
            .getOrDefault(AdBlockMatcher.EMPTY)
        active = matcher
        return matcher.blockedCount
    }

    /**
     * Downloads the list, checks it, and makes it active. Call off the main thread. The app's own traffic is not
     * tunneled in whole-device mode (it is disallowed) or in selected-app mode (it is not selected), so this request
     * uses the real network.
     */
    fun refresh(context: Context): Result<Int> = runCatching {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val tmp = File(dir, "$FILE_NAME.tmp")
        val connection = URI(SOURCE_URL).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = true
            val code = connection.responseCode
            if (code !in 200..299) error("HTTP $code")
            connection.inputStream.use { input -> tmp.outputStream().use { output -> copyLimited(input, output) } }
        } finally {
            connection.disconnect()
        }
        val rules = tmp.bufferedReader().useLines { lines -> lines.count { AdBlockListParser.parseLine(it) != null } }
        if (rules < MIN_RULES) {
            tmp.delete()
            error("list too small ($rules rules)")
        }
        val target = file(context)
        if (!target.exists() || target.delete()) {
            check(tmp.renameTo(target)) { "could not replace the saved list" }
        } else {
            tmp.delete()
            error("could not replace the saved list")
        }
        active = target.bufferedReader().use { AdBlockMatcher.build(it.lineSequence()) }
        LogRepository.i("[AdBlock] list updated: $rules rules, ${active.blockedCount} blocked domains", "AdBlock")
        active.blockedCount
    }

    private fun copyLimited(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_BYTES) error("list exceeds $MAX_BYTES bytes")
            output.write(buffer, 0, read)
        }
    }
}
