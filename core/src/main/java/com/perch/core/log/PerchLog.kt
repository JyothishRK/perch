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
 */
object PerchLog {
    private const val MAX_ENTRIES = 500
    private const val MAX_FILE_BYTES = 256 * 1024L

    private val buffer = ArrayDeque<String>()
    private val io = Executors.newSingleThreadExecutor()
    private var file: File? = null
    private val stamp = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")

    fun init(filesDir: File) {
        val f = File(filesDir, "perch.log")
        io.execute {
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
        io.execute { file?.delete() }
    }

    private fun log(priority: Int, level: String, tag: String, msg: String, t: Throwable?) {
        // Throwable messages can carry URLs/headers too, so only the class name + sanitized message is kept.
        val text = sanitize(if (t == null) msg else "$msg (${t.javaClass.simpleName}: ${t.message})")
        runCatching { Log.println(priority, "Perch/$tag", text) } // no-op stub in JVM unit tests
        val line = "${LocalDateTime.now().format(stamp)} $level $tag: $text"
        val target = synchronized(buffer) {
            buffer.addLast(line)
            while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
            file
        } ?: return
        io.execute {
            target.appendText(line + "\n")
            if (target.length() > MAX_FILE_BYTES) target.writeText(entries().joinToString("\n", postfix = "\n"))
        }
    }

    private val cookieHeader = Regex("""(?i)\b((?:set-)?cookie\s*[:=]).*""")
    private val bearer = Regex("""(?i)\b(bearer|basic)\s+\S+""")
    private val keyValue = Regex(
        """(?i)\b(session[_-]?key|access[_-]?token|refresh[_-]?token|id[_-]?token|token|authorization|api[_-]?key|secret|password)("?\s*[:=]\s*)("[^"]*"|[^\s,;&]+)""",
    )
    private val anthropicKey = Regex("""sk-ant-[A-Za-z0-9_\-]+""")
    private val longRun = Regex("""[A-Za-z0-9_\-+/=]{32,}""")

    /** Redacts cookie/header/token values and any long token-like run of characters. */
    fun sanitize(msg: String): String = msg
        .replace(cookieHeader) { "${it.groupValues[1]} [redacted]" }
        .replace(bearer) { "${it.groupValues[1]} [redacted]" }
        .replace(keyValue) { "${it.groupValues[1]}${it.groupValues[2]}[redacted]" }
        .replace(anthropicKey, "[redacted]")
        .replace(longRun, "[redacted]")
}
