package com.perch.core.log

import android.util.Log
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

/**
 * Local diagnostic log: in-memory ring buffer mirrored to a small file, shown in the settings
 * log viewer. Every message passes through [sanitize]; still, never pass secrets on purpose.
 * Call [init] once from Application.onCreate; before that, entries are kept in memory only.
 *
 * The file lives in device-protected storage so alarm receivers that run before the first unlock
 * can log too. That is safe because only sanitized lines (no secrets, no URI paths) ever reach it.
 * Logcat is readable by anyone with adb, so it is mirrored there only in debuggable builds.
 */
object PerchLog {
    private const val MAX_ENTRIES = 500
    private const val MAX_FILE_BYTES = 256 * 1024L

    private val buffer = ArrayDeque<String>()
    private val io = Executors.newSingleThreadExecutor()
    private var file: File? = null
    @Volatile private var logcat = false
    private val stamp = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")

    /** [logcat]: also mirror to logcat; pass true only for debuggable builds. */
    fun init(filesDir: File, logcat: Boolean) {
        this.logcat = logcat
        val f = File(filesDir, "perch.log")
        safely {
            val old = if (f.exists()) f.readLines().takeLast(MAX_ENTRIES) else emptyList()
            synchronized(buffer) {
                val fresh = buffer.toList()
                buffer.clear()
                (old + fresh).takeLast(MAX_ENTRIES).forEach(buffer::addLast)
                file = f
            }
        }
    }

    fun d(tag: String, msg: String) = log(Log.DEBUG, "D", tag, msg, null)
    fun i(tag: String, msg: String) = log(Log.INFO, "I", tag, msg, null)
    fun w(tag: String, msg: String, t: Throwable? = null) = log(Log.WARN, "W", tag, msg, t)
    fun e(tag: String, msg: String, t: Throwable? = null) = log(Log.ERROR, "E", tag, msg, t)

    /** Oldest first. */
    fun entries(): List<String> = synchronized(buffer) { buffer.toList() }

    fun clear() {
        synchronized(buffer) { buffer.clear() }
        safely { file?.delete() }
    }

    private fun log(priority: Int, level: String, tag: String, msg: String, t: Throwable?) {
        // Throwable messages can carry URLs/headers too, so only the class name + sanitized message is kept.
        val text = sanitize(if (t == null) msg else "$msg (${t.javaClass.simpleName}: ${t.message})")
        if (logcat) runCatching { Log.println(priority, "Perch/$tag", text) } // no-op stub in JVM unit tests
        val line = "${LocalDateTime.now().format(stamp)} $level $tag: $text"
        val target = synchronized(buffer) {
            buffer.addLast(line)
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
            file
        } ?: return
        safely {
            target.appendText(line + "\n")
            if (target.length() > MAX_FILE_BYTES) target.writeText(entries().joinToString("\n", postfix = "\n"))
        }
    }

    /** Logging must never take the app down: a full disk or unreadable file just loses lines. */
    private fun safely(block: () -> Unit) = io.execute { runCatching(block) }

    private val cookieHeader = Regex("""(?i)\b((?:set-)?cookie\s*[:=]).*""")
    private val bearer = Regex("""(?i)\b(bearer|basic)\s+\S+""")
    private val keyValue = Regex(
        """(?i)\b(session[_-]?key|access[_-]?token|refresh[_-]?token|id[_-]?token|token|authorization|api[_-]?key|secret|password)("?\s*[:=]\s*)("[^"]*"|[^\s,;&]+)""",
    )
    private val anthropicKey = Regex("""sk-ant-[A-Za-z0-9_\-]+""")
    // Keep scheme and host for debugging; paths and queries can name files, photos or accounts.
    private val uri = Regex("""(?i)\b([a-z][a-z0-9+.\-]*://[^/\s?#]*)[/?#]\S*""")
    private val longRun = Regex("""[A-Za-z0-9_\-+/=]{32,}""")

    /** Redacts cookie/header/token values, URI paths and any long token-like run of characters. */
    fun sanitize(msg: String): String = msg
        .replace(uri) { "${it.groupValues[1]}/[redacted]" }
        .replace(cookieHeader) { "${it.groupValues[1]} [redacted]" }
        .replace(bearer) { "${it.groupValues[1]} [redacted]" }
        .replace(keyValue) { "${it.groupValues[1]}${it.groupValues[2]}[redacted]" }
        .replace(anthropicKey, "[redacted]")
        .replace(longRun, "[redacted]")
}
