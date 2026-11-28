package com.perch.claude

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.log.PerchLog
import kotlinx.coroutines.delay
import java.net.URI

/** Settings block owned by this feature; hosted by the app's SettingsScreen. */
@Composable
fun ClaudeSettingsSection() {
    val vm: ClaudeViewModel = hiltViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settingsState.collectAsStateWithLifecycle()
    val connected = settings.connected
    var showLogin by rememberSaveable { mutableStateOf(false) }
    var focusKey by remember { mutableIntStateOf(0) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(connected) { if (connected) vm.loadOrgs() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(statusLine(state), style = MaterialTheme.typography.bodyLarge, color = muted)

        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                value = settings.enabled, enabled = connected, role = Role.Switch, onValueChange = { vm.setEnabled(it) },
            ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Show Claude usage", style = MaterialTheme.typography.bodyLarge)
            Switch(checked = settings.enabled, enabled = connected, onCheckedChange = null)
        }

        if (settings.orgs.size > 1) {
            Text("Organization", style = MaterialTheme.typography.titleSmall)
            settings.orgs.forEach { org ->
                Row(
                    // UX12: the whole row is the radio, at least 48 dp tall.
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                        selected = org.uuid == settings.orgUuid, role = Role.RadioButton, onClick = { vm.selectOrg(org) },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = org.uuid == settings.orgUuid, onClick = null, modifier = Modifier.padding(end = 12.dp))

                    Text(listOfNotNull(org.name, org.plan).joinToString(" · "), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        PasteKey(onSubmit = vm::connect, reconnect = connected, focusSignal = focusKey)

        Text(
            "No computer? Sign in by email inside Perch. Google sign-in is blocked by Google inside apps.",
            style = MaterialTheme.typography.bodyMedium,
            color = muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { showLogin = true }) { Text("Sign in with email") }
            if (connected) TextButton(onClick = { vm.disconnect() }) { Text("Disconnect") }
        }
        NotAffiliated()
    }

    if (showLogin) {
        LoginDialog(
            onKey = { key, onFail ->
                vm.connect(key) { r -> if (r == ConnectResult.OK) showLogin = false else onFail() }
            },
            onUsePasteKey = {
                showLogin = false
                focusKey++
            },
            onDismiss = { showLogin = false },
        )
    }
}

private fun statusLine(state: ClaudeUiState): String = when (state) {
    ClaudeUiState.Loading -> "Checking…"
    ClaudeUiState.NotConnected -> "Not connected."
    ClaudeUiState.Disabled -> "Connected. Usage page is turned off."
    ClaudeUiState.KeyRejected -> "Claude didn't accept this sign-in code. Paste it again, making sure it's complete."
    ClaudeUiState.Reconnect -> "Signed out of Claude. Paste a new sign-in code or sign in again."
    ClaudeUiState.Unavailable -> "Connected, but Claude didn't send usage yet. Perch will try again."

    is ClaudeUiState.Shown -> "Connected" + (state.plan?.let { " · $it" } ?: "") + "."
}

/** Clears the clipboard if it still holds the key that was just pasted. */
private fun clearClipIfKey(context: Context, submitted: String) {
    runCatching {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
        if (clipHoldsKey(clip, submitted)) cm.clearPrimaryClip()
    }
}

/** True if [clip] contains the session key in [submitted] (the raw text that was connected). */
internal fun clipHoldsKey(clip: CharSequence?, submitted: String): Boolean {
    val key = normalizeSessionKey(submitted) ?: return false
    return clip?.contains(key) == true
}

@Composable
private fun PasteKey(onSubmit: (String, (ConnectResult) -> Unit) -> Unit, reconnect: Boolean, focusSignal: Int) {
    var value by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val context = LocalContext.current
    LaunchedEffect(focusSignal) { if (focusSignal > 0) focus.requestFocus() }
    val submit = {
        val submitted = value
        onSubmit(submitted) { r ->
            error = when (r) {
                ConnectResult.OK -> null
                ConnectResult.INVALID -> "That isn't a sign-in code: it has spaces or unusual characters. Copy it again."
                ConnectResult.STORE_FAILED -> "Couldn't save the sign-in code on this phone. Try again."
            }
            value = "" // don't keep the key in Compose state, on failure either
            if (r == ConnectResult.OK) clearClipIfKey(context, submitted)
        }
    }
    // UX9: plain label on screen; the technical steps (DevTools, the sessionKey cookie) live only in the how-to.
    var howTo by rememberSaveable { mutableStateOf(false) }
    Text("Claude sign-in code (works with Google accounts)", style = MaterialTheme.typography.titleSmall)
    TextButton(onClick = { howTo = !howTo }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(if (howTo) "Hide steps" else "How do I get this?")
    }
    if (howTo) Text(
        "1. On a computer, open claude.ai in Chrome and sign in (Google is fine).\n" +
            "2. Open DevTools (F12) > Application > Cookies > https://claude.ai.\n" +
            "3. Click sessionKey and copy its Value. That is your sign-in code.\n" +
            "4. Send it to this phone, paste it below and tap Connect.\n" +
            "Send it privately (to yourself, not a group chat): anyone with it can use your account. " +
            "Don't sign out of claude.ai on the computer afterwards, that ends the code.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it; error = null },
            label = { Text("Claude sign-in code") },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { msg -> { Text(msg) } },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (value.isNotBlank()) submit() }),
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        Button(onClick = submit, enabled = value.isNotBlank()) { Text(if (reconnect) "Replace code" else "Connect") }
    }
}

/**
 * Secondary path: claude.ai email login in a WebView. Everything has to happen in this WebView so the
 * sessionKey lands in the app's cookie store: http(s) navigation stays here, other schemes (intent:,
 * market:) are dropped instead of opening the Claude app or Chrome. The email link opens in the
 * phone's mail app/browser if tapped, so the user copies it and pastes it here instead. Google
 * sign-in is refused by Google in WebViews (disallowed_useragent); we only point to the paste path.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginDialog(onKey: (String, onFail: () -> Unit) -> Unit, onUsePasteKey: () -> Unit, onDismiss: () -> Unit) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var popup by remember { mutableStateOf<WebView?>(null) }
    var keyRejected by remember { mutableStateOf(false) }
    var onGoogle by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val capture = {
        if (!done) {
            readSessionKey()?.let {
                done = true
                onKey(it) { keyRejected = true }
                // Don't leave the sessionKey in WebView's plaintext cookie store.
                clearWebLogin(webView)
            }
        }
    }
    // Start clean (no stale sessionKey from an earlier attempt) and wipe again on every exit.
    DisposableEffect(Unit) {
        clearWebLogin(null)
        onDispose { clearWebLogin(webView) }
    }
    LaunchedEffect(Unit) {
        while (!done) {
            capture()
            delay(1_000)
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Enter your email. Don't tap the link in the email: long-press it, copy it, paste it below. " +
                        "If you get a code, enter it on the page.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text("Close") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it; linkError = false },
                    label = { Text("Login link from email") },
                    singleLine = true,
                    isError = linkError,
                    supportingText = if (linkError) ({ Text("Paste the claude.ai link from the email.") }) else null,
                    // Password type so the keyboard doesn't learn or suggest the one-time link.
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Go),
                    modifier = Modifier.weight(1f),
                )
                Button(enabled = link.isNotBlank(), onClick = {
                    val url = loginLinkFrom(link)
                    linkError = url == null
                    if (url != null) webView?.loadUrl(url)
                }) { Text("Open") }
            }
            if (keyRejected) {
                Text(
                    "Signed in, but Perch couldn't use the sign-in code it got. Close this and paste the code instead.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (onGoogle) {
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Google sign-in doesn't work inside apps. Paste a Claude sign-in code instead.",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = onUsePasteKey) { Text("Paste sign-in code") }
                }
            }
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewCall { CookieManager.getInstance().setAcceptCookie(true) }
                        webViewClient = object : WebViewClient() {
                            // false = load here; true = drop it. Never hand off to another app or site.
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val url = request.url.toString()
                                return !isWebUrl(url) || (request.isForMainFrame && !isAllowedLoginUrl(url))
                            }

                            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                onGoogle = isGoogleSignIn(url)
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                onGoogle = isGoogleSignIn(url)
                                capture()
                            }
                        }
                        // Popups (window.open / target=_blank) load in this same WebView.
                        settings.setSupportMultipleWindows(true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                                if (!isUserGesture) return false
                                popup?.destroy()
                                val p = WebView(view.context)
                                p.webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                                        val url = request.url.toString()
                                        if (!isWebUrl(url)) return true // e.g. about:blank before the real URL
                                        if (isAllowedLoginUrl(url)) view.loadUrl(url)
                                        v.post { v.destroy(); if (popup === v) popup = null }
                                        return true
                                    }
                                }
                                popup = p
                                (resultMsg.obj as WebView.WebViewTransport).webView = p
                                resultMsg.sendToTarget()
                                return true
                            }

                            override fun onCloseWindow(window: WebView) {
                                if (window === popup) popup = null
                                window.destroy()
                            }
                        }
                        loadUrl("$CLAUDE_URL/login")
                        webView = this
                    }
                },
                onRelease = {
                    popup?.destroy()
                    popup = null
                    clearWebLogin(it)
                    it.destroy()
                    webView = null
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

private const val CLAUDE_URL = "https://claude.ai"
private val CLAUDE_COOKIE_URLS = listOf(CLAUDE_URL, "https://www.claude.ai")

/**
 * Wipes everything the login WebView keeps on disk: cookies (incl. sessionKey), web storage, cache.
 * CookieManager and WebStorage throw while the WebView package is updating, so each step is guarded.
 */
private fun clearWebLogin(view: WebView?) {
    webViewCall { CookieManager.getInstance().apply { removeAllCookies(null); flush() } }
    webViewCall { WebStorage.getInstance().deleteAllData() }
    webViewCall { view?.clearCache(true) }
}

// Polled every second, so a failure is not logged here.
private fun readSessionKey(): String? = runCatching {
    val cm = CookieManager.getInstance()
    CLAUDE_COOKIE_URLS.firstNotNullOfOrNull { sessionKeyFrom(cm.getCookie(it)) }
}.getOrNull()

private fun <T> webViewCall(block: () -> T): T? = runCatching(block)
    .onFailure { PerchLog.w("Claude", "WebView call failed: ${it.javaClass.simpleName}") }
    .getOrNull()

/** Extracts sessionKey from a "a=1; sessionKey=...; b=2" cookie header string. */
internal fun sessionKeyFrom(cookies: String?): String? = cookies?.split(';')
    ?.map { it.trim() }
    ?.firstOrNull { it.startsWith("sessionKey=") }
    ?.removePrefix("sessionKey=")
    ?.takeIf { it.isNotBlank() }

private val LOGIN_LINK_HOSTS = listOf("claude.ai", "anthropic.com")

/** Exact hosts, no subdomain wildcard: claude.ai, Anthropic's site (legal links) and Google's sign-in page. */
private val NAV_HOSTS = setOf("claude.ai", "www.claude.ai", "anthropic.com", "www.anthropic.com", "accounts.google.com")

private fun hostIn(host: String?, hosts: List<String>): Boolean =
    host != null && hosts.any { host == it || host.endsWith(".$it") }

/**
 * Top-level navigation the login WebView may follow: https on the exact [NAV_HOSTS]. Google's
 * sign-in host is there so the "Google doesn't work here" banner can show. Everything else is dropped.
 */
internal fun isAllowedLoginUrl(url: String?): Boolean {
    val uri = runCatching { URI(url?.trim()) }.getOrNull() ?: return false
    return uri.scheme.equals("https", true) && uri.host?.lowercase() in NAV_HOSTS
}

private fun hostOf(url: String?): String? = runCatching { URI(url?.trim()).host?.lowercase() }.getOrNull()

internal fun isWebUrl(url: String?): Boolean =
    runCatching { URI(url?.trim()).scheme?.lowercase() }.getOrNull() in setOf("http", "https")

/** Google's account pages, where WebView sign-in is refused. */
internal fun isGoogleSignIn(url: String?): Boolean = hostOf(url)?.let { it == "accounts.google.com" } ?: false

/**
 * The pasted email link, if it is an https link to claude.ai or anthropic.com (or a subdomain, in
 * case the mail wraps it in a click-tracking redirect there). Anything else is refused so a pasted
 * link can't steer the login WebView to another site. Tolerates surrounding text/space.
 */
internal fun loginLinkFrom(pasted: String): String? {
    val url = pasted.trim().split(Regex("\\s+")).firstOrNull { it.startsWith("https://", ignoreCase = true) } ?: return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    return url.takeIf { uri.scheme.equals("https", true) && hostIn(host, LOGIN_LINK_HOSTS) }
}
