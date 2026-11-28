package com.perch.photos

import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import androidx.core.content.edit
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.perch.core.log.PerchLog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google Photos via the Picker API: the user picks photos in Google's picker, we download them into
 * filesDir/gphotos (baseUrls expire, files don't), encrypted with a Keystore key (PhotoCrypto.kt). Runs in its own
 * scope so leaving the screen doesn't stop it.
 * Tokens stay in memory only and are never logged.
 */
@Singleton
class GooglePhotosRepository @Inject constructor(@ApplicationContext private val app: Context) {
    data class Status(val running: Boolean = false, val message: String? = null, val isError: Boolean = false)
    data class Library(val count: Int = 0, val bytes: Long = 0)

    sealed interface Auth {
        data object Granted : Auth
        class NeedsConsent(val intent: PendingIntent) : Auth
        class Failed(val message: String) : Auth
    }

    private class ImportError(message: String, val code: Int? = null) : Exception(message)

    /** A download link was refused (403): picker baseUrls expire after about 60 min. */
    private class LinkExpired : Exception()

    internal val dir = File(app.filesDir, "gphotos")
    private val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> PerchLog.w(TAG, "background work failed", e) },
    )
    private val nudge = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null
    @Volatile private var token: String? = null
    @Volatile private var tokenAt = 0L

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()
    private val _library = MutableStateFlow(Library())
    val library: StateFlow<Library> = _library.asStateFlow()

    // The picker session id outlives the process: if Perch is killed mid-import, the next start resumes it.
    private val prefs = app.getSharedPreferences("gphotos_import", Context.MODE_PRIVATE)

    init {
        val pending = prefs.getString(KEY_SESSION, null)
        job = scope.launch {
            cleanStale(keepOrphans = pending != null)
            secureCopies()
            refreshLibrary()
            if (pending != null) runImport(pending)
        }
    }

    /** Leftovers of a killed import: partial downloads, a half-written index, and (unless resuming) unindexed files. */
    private fun cleanStale(keepOrphans: Boolean) {
        val index = readIndexOrNull(dir)
        val ids = index.orEmpty().map { safeId(it.id) }.toSet()
        dir.listFiles().orEmpty().forEach { f ->
            val stale = f.extension == "part" || f.name == "index.json.tmp" ||
                (!keepOrphans && index != null && f.extension == "jpg" && f.nameWithoutExtension !in ids)
            if (stale) f.delete()
        }
    }

    /**
     * Checks the Keystore key still reads the copies, then encrypts any plaintext copies an older version left
     * (in place: a .part, then a rename, so a kill midway loses nothing). A lost key drops the copies: they can never
     * be shown again. Never throws: this runs in a scope with no handler.
     */
    private suspend fun secureCopies() {
        if (!dir.isDirectory) return
        try {
            val key = PhotoKeystore.key()
            val check = File(dir, KEY_CHECK)
            if (check.exists()) {
                val ok = DecryptingInputStream(check.inputStream(), key).use { it.readBytes() }.contentEquals(KEY_CHECK_BYTES)
                if (!ok) throw javax.crypto.AEADBadTagException("key check mismatch")
            } else writeKeyCheck(key)
            dir.listFiles().orEmpty().filter { it.extension == "jpg" && !isEncryptedPhoto(it) }.forEach { f ->
                currentCoroutineContext().ensureActive()
                val tmp = File(dir, "${f.nameWithoutExtension}.part")
                f.inputStream().use { encryptFile(it, tmp, key) }
                if (!tmp.renameTo(f)) tmp.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isKeyLost(e)) {
                PerchLog.w(TAG, "photo key lost, removing the downloaded copies", e)
                dir.deleteRecursively()
                PhotoKeystore.delete()
                _status.value = Status(message = KEY_LOST, isError = true)
            } else {
                PerchLog.w(TAG, "couldn't encrypt the downloaded photos yet", e) // e.g. a full disk: try again next start
                dir.listFiles().orEmpty().filter { it.extension == "part" }.forEach { it.delete() }
            }
        }
    }

    /** A tiny file encrypted with the current key, so a later start can tell a lost key from one broken photo. */
    private fun writeKeyCheck(key: javax.crypto.SecretKey) {
        val tmp = File(dir, "$KEY_CHECK.part")
        encryptFile(KEY_CHECK_BYTES.inputStream(), tmp, key)
        tmp.renameTo(File(dir, KEY_CHECK))
    }

    /** Interactive step, called from the UI: returns a consent PendingIntent when Google needs to ask. */
    suspend fun authorize(): Auth {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(app) != ConnectionResult.SUCCESS) {
            return Auth.Failed("Google Photos needs Google Play services. Update it from the Play Store, then try again.")
        }
        return try {
            val r = requestAuthorization()
            val pi = r.pendingIntent
            if (r.hasResolution() && pi != null) Auth.NeedsConsent(pi) else { remember(r); Auth.Granted }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PerchLog.w(TAG, "authorize failed", e)
            Auth.Failed(authMessage(e))
        }
    }

    fun startImport() {
        if (_status.value.running) return // an import is already going
        status("Opening Google Photos…") // shows at once, even while waiting on a Remove all
        val previous = job // a Remove all or the startup clean-up finishes first, instead of the tap being ignored
        job = scope.launch { previous?.join(); runImport() }
            .apply { invokeOnCompletion { if (_status.value.running) _status.value = Status() } } // stopped before it began
    }

    fun cancelImport() { job?.cancel() }

    fun reportError(message: String) { _status.value = Status(message = message, isError = true) }

    /** Called when the app comes back to the foreground: polls the picker session right away. */
    fun onResumed() { nudge.trySend(Unit) }

    fun removeAll() {
        val previous = job
        // The delete becomes the current job, so startImport can't begin until it's done.
        job = scope.launch {
            previous?.cancelAndJoin()
            dir.deleteRecursively()
            refreshLibrary()
            _status.value = Status(message = "Removed all downloaded photos.")
        }
    }

    /** A new import, or with [resumeId] the picker session a killed process left behind. */
    /** True for a photo this repository downloaded, which [removePhoto] can delete. */
    fun owns(uri: String): Boolean = uri.startsWith("file://${dir.absolutePath}/")

    /** Deletes one downloaded photo and its index entry; null while an import runs, since it rewrites the index. */
    fun removePhoto(uri: String): Job? {
        if (_status.value.running || !owns(uri)) return null
        val name = uri.substringAfterLast('/').removeSuffix(".jpg")
        val previous = job
        return scope.launch {
            previous?.join()
            try {
                writeIndex(dir, readIndex(dir).filterNot { safeId(it.id) == name })
                File(dir, "$name.jpg").delete()
            } catch (e: IOException) {
                PerchLog.w(TAG, "remove failed", e) // the scope has no handler: an escape would crash the app
                _status.value = Status(message = if (isDiskFull(e)) STORAGE_FULL else "Couldn't remove that photo.", isError = true)
            }
            refreshLibrary()
        }.also { job = it }
    }

    private suspend fun runImport(resumeId: String? = null) {
        val have = readIndex(dir).toMutableList()
        var added = 0
        var failed = 0
        var sessionId: String? = resumeId
        try {
            val session = if (resumeId != null) {
                status("Resuming your Google Photos import…")
                try {
                    parseSession(call("GET", "$API/sessions/$resumeId"))
                } catch (e: ImportError) {
                    if (!isSessionGone(e.code)) throw e
                    sessionId = null
                    _status.value = Status() // the session expired meanwhile: nothing to resume
                    return
                }
            } else {
                status("Opening Google Photos…")
                parseSession(call("POST", "$API/sessions", "{}".toRequestBody(JSON))).also {
                    sessionId = it.id
                    prefs.edit { putString(KEY_SESSION, it.id) }
                    openPicker(it.pickerUri ?: throw ImportError(COULD_NOT_OPEN))
                }
            }
            waitForPick(session)

            status("Getting the list of picked photos…")
            val todo = itemsToDownload(listPicked(session.id), have.map { it.id }.toSet())
            var urls = todo.associate { it.id to it.baseUrl.orEmpty() }
            dir.mkdirs()
            todo.forEachIndexed { i, item ->
                currentCoroutineContext().ensureActive()
                status("Downloading ${i + 1} of ${todo.size}")
                val ok = try {
                    download(item.id, urls[item.id])
                } catch (e: LinkExpired) {
                    // Links expire after about an hour: list the session again for fresh ones, then retry this photo once.
                    urls = listPicked(session.id).associate { it.id to it.baseUrl.orEmpty() }
                    try { download(item.id, urls[item.id]) } catch (e: LinkExpired) { throw ImportError(LINKS_REFUSED) }
                }
                if (ok) {
                    have += GPhoto(item.id, item.createTime, item.filename)
                    added++
                    if (added % 20 == 0) { writeIndex(dir, have); refreshLibrary() }
                } else failed++
            }
            val skip = if (failed > 0) " $failed couldn't be downloaded." else ""
            _status.value = Status(message = if (todo.isEmpty()) "No new photos to add." else "Added $added photos.$skip")
        } catch (e: CancellationException) {
            stopped(added)
            throw e
        } catch (e: ImportError) {
            fail(e.message.orEmpty(), added)
        } catch (e: IOException) {
            // Stop cancels the in-flight call, which surfaces here as an IOException.
            if (isDiskFull(e)) fail(STORAGE_FULL, added)
            else if (currentCoroutineContext().isActive) fail(NO_CONNECTION, added) else stopped(added)
        } catch (e: Exception) {
            PerchLog.w(TAG, "import failed", e)
            fail("Something went wrong while adding photos. Tap Add photos to try again.", added)
        } finally {
            // Each step on its own: a full disk (ENOSPC) or any other failure here must not crash the app.
            withContext(NonCancellable) {
                val failure = listOf(
                    runCatching { if (added > 0) writeIndex(dir, have) },
                    runCatching { refreshLibrary() },
                    runCatching { prefs.edit { remove(KEY_SESSION) } },
                    runCatching { sessionId?.let { id -> call("DELETE", "$API/sessions/$id") } },
                ).firstNotNullOfOrNull { it.exceptionOrNull() }
                if (failure != null) {
                    PerchLog.w(TAG, "import clean-up failed", failure)
                    if (isDiskFull(failure)) fail(STORAGE_FULL, 0)
                }
            }
        }
    }

    private suspend fun waitForPick(first: PickerSession) {
        var s = first
        var deadline = System.currentTimeMillis() + (s.timeoutInMs ?: DEFAULT_TIMEOUT_MS)
        var failures = 0
        while (!s.mediaItemsSet) {
            val left = deadline - System.currentTimeMillis()
            if (left <= 0 || s.timeoutInMs == 0L) {
                throw ImportError("Timed out waiting for your pick. Tap Add photos to try again.")
            }
            status(pickWaitMessage(left))
            // ponytail: polls while backgrounded too (the user is in the browser); a resume nudge polls at once.
            withTimeoutOrNull(if (failures == 0) s.pollIntervalMs ?: DEFAULT_POLL_MS else pollBackoffMs(failures)) { nudge.receive() }
            // A network blip or a 5xx/429 while the user is in the picker must not lose the pick: back off and poll again.
            s = try {
                parseSession(call("GET", "$API/sessions/${s.id}")).also { failures = 0 }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                failures++
                continue
            } catch (e: ImportError) {
                if (isSessionGone(e.code)) throw ImportError(PICKER_CLOSED)
                if (!isTransient(e.code)) throw e
                failures++
                continue
            }
            s.timeoutInMs?.let { deadline = System.currentTimeMillis() + it }
        }
    }

    private suspend fun listPicked(sessionId: String): List<PickedItem> {
        val out = ArrayList<PickedItem>()
        var page: String? = null
        do {
            val url = "$API/mediaItems?sessionId=${Uri.encode(sessionId)}&pageSize=100" + (page?.let { "&pageToken=${Uri.encode(it)}" } ?: "")
            val (items, next) = parseMediaItems(call("GET", url))
            out += items
            page = next
        } while (page != null)
        return out
    }

    /** False for a per-item failure (skipped); throws for auth/network problems that stop the import. */
    private suspend fun download(id: String, baseUrl: String?): Boolean {
        val target = File(dir, "${safeId(id)}.jpg")
        if (target.exists()) return true
        if (baseUrl.isNullOrEmpty()) return false
        if (!isPhotosContentUrl(baseUrl)) { PerchLog.w(TAG, "skipped a download link on an unexpected host"); return false }
        if (StatFs(dir.path).availableBytes < MIN_FREE_BYTES) throw ImportError(LOW_SPACE)
        send { t -> Request.Builder().url("$baseUrl=w$MAX_PX-h$MAX_PX").header("Authorization", "Bearer $t").build() }.use { r ->
            if (r.code == 401) throw ImportError(httpMessage(r.code))
            if (r.code == 403) throw LinkExpired() // not the Cloud-setup 403: session calls already worked
            if (!r.isSuccessful) { PerchLog.w(TAG, "download HTTP ${r.code}"); return false }
            val tmp = File(dir, "${safeId(id)}.part")
            try {
                val key = PhotoKeystore.key()
                if (!File(dir, KEY_CHECK).exists()) try { writeKeyCheck(key) } catch (e: IOException) { throw ImportError(STORAGE_FULL) }
                val out = try { FileOutputStream(tmp) } catch (e: IOException) { throw ImportError(STORAGE_FULL) }
                out.use {
                    // Encrypted as it streams in: the plaintext never touches the disk.
                    val enc = EncryptingOutputStream(out, key)
                    val input = r.body.byteStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf) // network errors stay IOExceptions
                        if (n < 0) break
                        try { enc.write(buf, 0, n) } catch (e: IOException) { throw ImportError(STORAGE_FULL) }
                    }
                    try { enc.finish(); out.fd.sync() } catch (e: IOException) { throw ImportError(STORAGE_FULL) }
                }
                return tmp.renameTo(target)
            } finally {
                tmp.delete() // no-op after a successful rename
            }
        }
    }

    private suspend fun call(method: String, url: String, body: RequestBody? = null): String {
        send { t -> Request.Builder().url(url).header("Authorization", "Bearer $t").method(method, body).build() }.use { r ->
            if (!r.isSuccessful) {
                PerchLog.w(TAG, "$method ${url.substringBefore('?').substringAfter(API)} HTTP ${r.code}")
                throw ImportError(httpMessage(r.code), r.code)
            }
            return r.body.string()
        }
    }

    /** Sends with a Bearer token; on 401 clears the cached token and retries once. Cancellation cancels the call. */
    private suspend fun send(build: (String) -> Request): Response {
        val first = await(client.newCall(build(token())))
        if (first.code != 401) return first
        first.close()
        clearToken()
        return await(client.newCall(build(token())))
    }

    private suspend fun await(call: Call): Response = suspendCancellableCoroutine { c ->
        c.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { c.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) { c.resume(response) { _, r, _ -> r.close() } }
        })
    }

    private suspend fun clearToken() {
        val t = token ?: return
        token = null
        try {
            withContext(Dispatchers.Main) { Identity.getAuthorizationClient(app).clearToken(ClearTokenRequest.builder().setToken(t).build()).await() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PerchLog.w(TAG, "clearToken failed: ${e.javaClass.simpleName}")
        }
    }

    private fun httpMessage(code: Int) = when (code) {
        401 -> SIGN_IN_EXPIRED
        // 403: the Picker API is off or the account isn't a test user on the consent screen; call() logs the code.
        403 -> "Google Photos isn't letting Perch in right now. Try again later."
        429 -> "Google Photos is busy. Try again in a few minutes."
        else -> "Google Photos had a problem. Try again in a few minutes."
    }

    /** Silent re-authorization; GMS hands back a fresh access token once consent was given. */
    private suspend fun token(): String {
        token?.takeIf { System.currentTimeMillis() - tokenAt < TOKEN_REUSE_MS }?.let { return it }
        val r = try {
            requestAuthorization()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PerchLog.w(TAG, "token refresh failed", e)
            throw ImportError(authMessage(e))
        }
        if (r.hasResolution()) throw ImportError(SIGN_IN_EXPIRED)
        remember(r)
        return token ?: throw ImportError(SIGN_IN_EXPIRED)
    }

    private fun remember(r: AuthorizationResult) {
        r.accessToken?.let { token = it; tokenAt = System.currentTimeMillis() }
    }

    private suspend fun requestAuthorization(): AuthorizationResult = withContext(Dispatchers.Main) {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()
        Identity.getAuthorizationClient(app).authorize(request).await()
    }

    private fun openPicker(uri: String) {
        if (!isPickerUri(uri)) throw ImportError(COULD_NOT_OPEN)
        try {
            app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$uri/autoclose")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            throw ImportError("Picking photos needs a web browser. Install or turn one on, then try again.")
        }
    }

    private fun status(message: String) { _status.value = Status(running = true, message = message) }

    private fun stopped(kept: Int) { _status.value = Status(message = if (kept > 0) "Stopped. Kept $kept photos." else null) }

    private fun fail(message: String, kept: Int) {
        _status.value = Status(message = message + if (kept > 0) " Kept $kept photos." else "", isError = true)
    }

    private fun refreshLibrary() {
        val ids = readIndex(dir).map { safeId(it.id) }.toSet()
        val files = dir.listFiles().orEmpty().filter { it.extension == "jpg" && it.nameWithoutExtension in ids }
        _library.value = Library(files.size, files.sumOf { it.length() })
    }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/photospicker.mediaitems.readonly"
        private const val API = "https://photospicker.googleapis.com/v1"
        private const val TAG = "GooglePhotos"
        private const val KEY_SESSION = "session_id"
        private const val DEFAULT_POLL_MS = 5_000L
        private const val DEFAULT_TIMEOUT_MS = 30 * 60_000L
        private const val TOKEN_REUSE_MS = 10 * 60_000L
        private const val PICKER_CLOSED = "The Google Photos picker was closed or expired. Tap Add photos to try again."
        private const val LINKS_REFUSED = "Google Photos stopped sharing the picked photos. Tap Add photos to pick them again."
        /** One message for every flavour of lapsed consent (Testing-mode consent screens lapse after 7 days). */
        private const val SIGN_IN_EXPIRED = "Google sign-in expired. Tap Add photos to sign in again."
        private const val MAX_PX = 1920 // a phone screen; owner decision Q10
        private const val MIN_FREE_BYTES = 500L * 1024 * 1024
        private const val LOW_SPACE = "Less than 500 MB is free on this phone, so Perch stopped downloading. Free up space, then tap Add photos."
        private const val KEY_CHECK = "key.check"
        private val KEY_CHECK_BYTES = "perch-gphotos".toByteArray()
        private const val KEY_LOST = "Perch could no longer open its downloaded photos, so it removed them. Tap Add photos to add them again."
        private const val COULD_NOT_OPEN = "Couldn't open Google Photos. Tap Add photos to try again."
        private const val NO_CONNECTION = "Couldn't reach Google Photos. Check your connection and try again."
        private const val STORAGE_FULL = "Phone storage is full. Free up space, then tap Add photos to continue."
        private val JSON = "application/json".toMediaType()

        internal fun authMessage(e: Exception): String = when ((e as? ApiException)?.statusCode) {
            // DEVELOPER_ERROR: no Android OAuth client for this package and signing key. The caller logs the exception.
            CommonStatusCodes.DEVELOPER_ERROR -> "Google sign-in isn't available in this copy of Perch."
            CommonStatusCodes.SIGN_IN_REQUIRED -> SIGN_IN_EXPIRED
            CommonStatusCodes.NETWORK_ERROR -> "Couldn't reach Google. Check your connection and try again."
            CommonStatusCodes.CANCELED -> "Google sign-in was cancelled."
            else -> "Couldn't sign in to Google. Tap Add photos to try again."

        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}
